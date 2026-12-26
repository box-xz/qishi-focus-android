package cn.qishi.focus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
fun AchievementGallery(book:Achievements, close:()->Unit, history:(LocalDate)->Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val medals=when(filter) {
        1 -> book.earned
        2 -> book.medals.filterNot { it.unlocked }
        else -> book.medals
    }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.padding(horizontal=10.dp,vertical=12.dp).widthIn(max=580.dp)
            .fillMaxSize().clip(Round).background(Paper)) {
            Row(Modifier.fillMaxWidth().padding(start=18.dp,end=6.dp,top=4.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text("我的成就",Modifier.weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold)
                IconButton(close){ Glyph(R.drawable.ic_x,"关闭成就") }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(start=14.dp,end=14.dp,bottom=24.dp)) {
                item {
                    AchievementHeader(book) { selected=it.id }
                    Spacer(Modifier.height(14.dp))
                    book.next?.let { medal ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Soft)
                            .clickable { selected=medal.id }.padding(horizontal=12.dp,vertical=12.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                Text("下一枚 · "+medal.name,fontSize=15.sp,fontWeight=FontWeight.Bold)
                                Text(medal.requirement+"  ·  还差 "+medal.remaining,color=Muted,fontSize=12.sp)
                                LinearProgressIndicator(progress={medal.progress.toFloat()},modifier=Modifier.fillMaxWidth(),
                                    color=Accent,trackColor=Muted.copy(.20f))
                            }
                            Spacer(Modifier.width(14.dp))
                            Glyph(R.drawable.ic_chevron_right,null,16)
                        }
                    } ?: Text("全部徽章已点亮",color=Accent,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Soft).padding(4.dp)) {
                        listOf("全部","已解锁","未解锁").forEachIndexed { index,label->
                            val chosen=filter==index
                            Box(Modifier.weight(1f).clip(CircleShape).background(if(chosen) Paper else Color.Transparent)
                                .semantics { this.selected=chosen }.clickable { filter=index }.padding(vertical=9.dp),
                                contentAlignment=Alignment.Center) {
                                Text(label,fontSize=14.sp,color=if(chosen) Accent else Muted,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                    if(medals.isEmpty()) Text(if(filter==1)"保存第一次专注，点亮「初见」。" else "已经收集全部徽章。",
                        Modifier.padding(vertical=28.dp),color=Muted,fontSize=14.sp)
                }
                Milestone.entries.forEach { type->
                    val row=medals.filter { it.type==type }.sortedBy { it.level }
                    if(row.isNotEmpty()) item(key=type.name) {
                        val sample=row.first()
                        val score=(if(type.streak)"最长 " else "")+type.display(sample.value)
                        Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=9.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(type.label,Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold)
                            Text(score,color=Muted,fontSize=13.sp)
                        }
                        val columns=if(LocalDensity.current.fontScale>1.2f) 2 else 4
                        for(chunk in row.chunked(columns)) {
                            Row(Modifier.fillMaxWidth()) {
                                for(medal in chunk) {
                                    Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                                        .clickable { selected=medal.id }.padding(vertical=6.dp),
                                        horizontalAlignment=Alignment.CenterHorizontally) {
                                        MedalArt(medal,Modifier.widthIn(max=70.dp).fillMaxWidth(.92f).aspectRatio(1f)
                                            .semantics { contentDescription=if(medal.unlocked)"已获得" else "尚未获得" })
                                        Text(medal.name,fontSize=13.sp,textAlign=TextAlign.Center,
                                            fontWeight=FontWeight.SemiBold,color=if(medal.unlocked) Ink else Muted)
                                        Text("${medal.target} ${type.unit}",fontSize=11.sp,color=Muted)
                                    }
                                }
                                repeat(columns-chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color=Soft)
                    }
                }
                item {
                    Text("按记录开始日期统计。补录、编辑、删除或恢复记录后，徽章和解锁日期会随历史记录更新。",
                        Modifier.padding(top=16.dp),color=Muted,fontSize=12.sp)
                }
            }
        }
    }
    book.medals.find { it.id==selected }?.let { medal ->
        MedalDetail(medal,book,{selected=null}) { day->selected=null; close(); history(day) }
    }
}

@Composable
private fun AchievementHeader(book:Achievements, select:(Medal)->Unit) {
    val recent=book.earned.firstOrNull()
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))) {
        DuskLandscape(Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text("已解锁徽章",color=Color.White,fontSize=13.sp)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("${book.earned.size}",color=Color.White,fontSize=36.sp,fontWeight=FontWeight.Bold)
                Text("  /  ${book.medals.size}",color=Color(0xFFFFE2C1),fontSize=17.sp)
            }
            if(recent!=null) {
                Text("最近解锁  ·  ${recent.name}  ›",Modifier.clip(CircleShape).background(Color(0x6631263E))
                    .clickable { select(recent) }.padding(horizontal=10.dp,vertical=6.dp),
                    color=Color.White,fontSize=12.sp)
            } else Text("从第一次专注开始",color=Color.White,fontSize=13.sp)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top=14.dp)) {
        for((label,value) in listOf("累计打卡" to book.activeDays,"连续打卡" to book.currentDays,"连续达标" to book.currentGoals)) {
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Text("$value 天",fontSize=18.sp,fontWeight=FontWeight.Bold)
                Text(label,fontSize=12.sp,color=Muted)
            }
        }
    }
}

@Composable
private fun MedalDetail(medal:Medal,book:Achievements,close:()->Unit,history:(LocalDate)->Unit) {
    Sheet("徽章详情",close) {
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(6.dp)) {
            MedalArt(medal,Modifier.size(120.dp))
            Text(medal.name,fontSize=23.sp,fontWeight=FontWeight.Bold)
            Text(medal.requirement,fontSize=15.sp,color=Accent)
            Text(medal.earned?.let { it.format(dateFormat)+" 解锁" } ?: "还差 "+medal.remaining,
                fontSize=14.sp,color=Muted)
        }
        val type=medal.type
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Soft).padding(14.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp)) {
            val caption=if(type.streak) (if(medal.unlocked)"历史最长" else "当前连续") else "累计"
            val value=if(medal.unlocked) medal.value else medal.current
            val progressLabel=if(medal.unlocked) " · 已达成" else " / ${medal.target} ${type.unit}"
            Text(caption+" "+type.display(value)+progressLabel,fontWeight=FontWeight.SemiBold)
            LinearProgressIndicator(progress={medal.progress.toFloat()},modifier=Modifier.fillMaxWidth(),
                color=Accent,trackColor=Muted.copy(.20f))
            if(type.streak && !medal.unlocked) Text("历史最长 "+type.display(medal.value),fontSize=13.sp)
            if(type==Milestone.DAILY_GOAL) Text("每日目标 "+duration(book.goal),fontSize=13.sp)
            Text(type.rule,color=Muted,fontSize=13.sp)
        }
        medal.earned?.let { date->
            Button({history(date)},Modifier.fillMaxWidth()) { Text("查看解锁当天的记录") }
        } ?: OutlinedButton(close,Modifier.fillMaxWidth()) { Text("返回成就") }
    }
}

@Composable
fun rememberAchievementNotice(book:Achievements,canShow:Boolean,open:Boolean):MutableState<List<Medal>> {
    // Initial load silently credits past activity. Only a transition after a saved change is announced.
    var previous by remember { mutableStateOf(book) }
    val notification=remember { mutableStateOf(emptyList<Medal>()) }
    var pending by notification
    LaunchedEffect(book,open) {
        pending=if(open || book.goal!=previous.goal) emptyList()
            else (book.newlyEarned(previous)+pending).distinctBy { it.id }.filter { m->book.earned.any { it.id==m.id } }
        previous=book
    }
    if(pending.isNotEmpty() && canShow && !open) LaunchedEffect(pending) {
        delay(4500)
        pending=emptyList()
    }
    return notification
}

@Composable
fun AchievementNotice(pending:List<Medal>,dismiss:()->Unit,show:()->Unit) {
    val first=pending.firstOrNull() ?: return
    Surface(Modifier.padding(bottom=10.dp).widthIn(max=480.dp).fillMaxWidth(),
        shape=RoundedCornerShape(20.dp),color=Paper,shadowElevation=5.dp) {
        Row(Modifier.clickable(onClick=show).padding(start=12.dp,top=6.dp,bottom=6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            MedalArt(first,Modifier.size(46.dp))
            Column(Modifier.weight(1f).padding(start=10.dp)) {
                Text(if(pending.size==1) "新徽章 · ${first.name}" else "解锁了 ${pending.size} 枚新徽章",
                    fontSize=15.sp,fontWeight=FontWeight.Bold,color=Ink)
                Text("查看我的成就  ›",color=Accent,fontSize=13.sp)
            }
            IconButton(dismiss) { Glyph(R.drawable.ic_x,"收起成就提示",16) }
        }
    }
}
