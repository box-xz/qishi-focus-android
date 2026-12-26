package cn.qishi.focus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun GoalSheet(s:FocusState,store:FocusStore,close:()->Unit) {
    var value by rememberSaveable { mutableStateOf(s.dailyGoal.toString()) }
    Sheet("每日目标",close) {
        NumberBox("累计专注分钟",value,Modifier.fillMaxWidth()){value=it}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
            for(n in listOf(60,120,180,240)) TextButton({value=n.toString()},contentPadding=PaddingValues(2.dp)){Text("${n/60}小时")}
        }
        Text("只统计已保存的专注。历史达标天数也会按新目标计算。",fontSize=13.sp,color=Muted)
        Button({val n=value.toInt();store.update { it.copy(dailyGoal=n) };close()},Modifier.fillMaxWidth(),
            enabled=value.toIntOrNull() in 1..1440){Text("保存目标")}
    }
}

@Composable
fun TodayCard(h:Habits,stats:()->Unit,calendar:()->Unit,goal:()->Unit) {
    val sum=h.todayTotal
    Column(Modifier.widthIn(max=480.dp).fillMaxWidth().clip(Round).background(Paper.copy(.94f)).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("今日专注 "+duration(sum.seconds)+" · ${sum.count} 次",Modifier.weight(1f).clickable(onClick=stats),
                fontWeight=FontWeight.SemiBold,fontSize=13.sp)
            Text("目标 "+duration(h.goal),Modifier.clickable(onClick=goal),color=Accent,fontSize=13.sp)
        }
        LinearProgressIndicator(progress={h.percent(sum.seconds)/100f},modifier=Modifier.fillMaxWidth())
        Row {
            Text("${h.percent(sum.seconds)}% · "+if(sum.seconds>=h.goal)"已达成" else "还需 "+duration(h.goal-sum.seconds),
                Modifier.weight(1f),color=Muted,fontSize=12.sp)
            Text("连续达标 ${h.current} 天 ›",Modifier.clickable(onClick=calendar),fontSize=12.sp,color=Accent)
        }
    }
}

@Composable
private fun MonthGrid(month:YearMonth,h:Habits,mini:Boolean,chosen:LocalDate?,choose:(LocalDate)->Unit) {
    val offset=month.atDay(1).dayOfWeek.value-1
    val lines=if(mini) 6 else (month.lengthOfMonth()+offset+6)/7
    for(w in 0 until lines) Row(Modifier.fillMaxWidth()) {
        for(i in 0..6) {
            val number=w*7+i-offset+1
            val cell=Modifier.weight(1f).height(if(mini)10.dp else 40.dp).padding(if(mini)1.dp else 2.dp)
            if(number !in 1..month.lengthOfMonth()) Spacer(cell)
            else {
                val day=month.atDay(number)
                val seconds=h.days[day]?.seconds ?: 0
                val met=seconds>=h.goal
                val shape=RoundedCornerShape(if(mini) 2.dp else 10.dp)
                val color=when {
                    day>h.today -> Color.Transparent
                    met -> Color(0xFFD65D31)
                    seconds==0L -> Soft
                    else -> Accent.copy(alpha=.18f+.5f*h.percent(seconds)/100)
                }
                var mod=cell.clip(shape).background(color)
                if(!mini) {
                    if(chosen==day) mod=mod.border(2.dp,Ink,shape)
                    mod=mod.clickable(enabled=day<=h.today){choose(day)}
                }
                Box(mod,contentAlignment=Alignment.Center) {
                    if(!mini) Text("$number",fontSize=13.sp,color=if(met) Color.White else if(day>h.today) Muted.copy(.5f) else Ink)
                }
            }
        }
    }
}

@Composable
fun CalendarPage(h:Habits,goal:()->Unit,records:(LocalDate)->Unit) {
    var annual by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable(h.today) { mutableStateOf(h.today) }
    val selected=YearMonth.from(day)
    val summary=h.days[day] ?: DayTotal()
    Column(Modifier.panel().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("专注日历",Modifier.weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold)
            TextButton(goal){Text("目标 "+duration(h.goal))}
        }
        Text("连续 ${h.current} 天  ·  最长 ${h.best} 天  ·  本周 ${h.week}/7 天",fontSize=13.sp,color=Muted)
        Segments(listOf("月历","年度热力图"),if(annual)1 else 0){annual=it==1}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            IconButton({day=if(annual) day.minusYears(1) else day.minusMonths(1)}){Glyph(R.drawable.ic_chevron_left,"上一期")}
            TextButton({day=h.today}){Text(if(annual)"${day.year} 年" else "${day.year} 年 ${day.monthValue} 月",color=Ink)}
            IconButton({day=minOf(h.today,if(annual) day.plusYears(1) else day.plusMonths(1))},
                enabled=if(annual)day.year<h.today.year else selected<YearMonth.from(h.today)){Glyph(R.drawable.ic_chevron_right,"下一期")}
        }
        if(annual) {
            for(r in 0..3) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(m in 1..3) {
                    val month=YearMonth.of(day.year,r*3+m)
                    Column(Modifier.weight(1f).clickable(enabled=month<=YearMonth.from(h.today)) {
                        day=if(month==YearMonth.from(h.today)) h.today else month.atDay(1);annual=false
                    }) {
                        Text("${month.monthValue}月",fontSize=12.sp,color=Muted)
                        MonthGrid(month,h,true,null){}
                    }
                }
            }
            Text("颜色越深，用时越长。橙色代表达标，点击月份查看每天的记录。",fontSize=12.sp,color=Muted)
        } else {
            Row(Modifier.fillMaxWidth()) { for(d in "一二三四五六日") Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Text("$d",fontSize=12.sp,color=Muted)} }
            Column { MonthGrid(selected,h,false,day){day=it} }
            Text("${day.format(shortDate)} · ${summary.count} 次 · ${duration(summary.seconds)}",fontSize=14.sp)
            Text(if(summary.seconds>=h.goal)"当日已达标" else "距目标还差 "+duration(h.goal-summary.seconds),color=Muted,fontSize=13.sp)
            Button({records(day)},Modifier.fillMaxWidth()){Text(if(summary.count>0)"查看记录" else "查看或补录")}
        }
    }
}
