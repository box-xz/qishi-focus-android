package cn.qishi.focus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusQuote(store:QuoteStore,start:Long,zen:Boolean) {
    val p=store.prefs
    if(!p.enabled || (p.zenOnly && !zen) || p.session!=start) return
    val q=store.current ?: return
    val liked=q.id in p.stars
    Column(Modifier.widthIn(max=540.dp).fillMaxWidth().heightIn(min=44.dp)
        .combinedClickable(onClickLabel="换一句",onLongClickLabel=if(liked)"取消收藏" else "收藏寄语",
            onClick={store.select(start,true)},onLongClick={store.star(q.id)})
        .padding(horizontal=10.dp,vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.Center) {
        Text("「"+q.text+"」",textAlign=TextAlign.Center,
            fontSize=p.size.sp,lineHeight=(p.size*1.55f).sp,color=Ink.copy(alpha=p.opacity/100f),
            style=TextStyle(lineBreak=LineBreak.Paragraph,shadow=Shadow(color=Paper.copy(alpha=.75f),blurRadius=6f)))
        if(q.author.isNotEmpty() || liked) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            if(q.author.isNotEmpty()) Text("— "+q.author,fontSize=(p.size-2).sp,color=Ink.copy(alpha=p.opacity/100f))
            if(liked) Text("♥",fontSize=14.sp,color=Accent.copy(alpha=p.opacity/100f))
        }
    }
}

@Composable
private fun QuoteSwitch(title:String,checked:Boolean,change:(Boolean)->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),fontSize=15.sp)
        Switch(checked,change)
    }
}

@Composable
fun QuoteSettings(store:QuoteStore,start:Long?,close:()->Unit) {
    val p=store.prefs
    var page by rememberSaveable { mutableStateOf("栖时寄语") }
    var draft by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf(false) }
    val back={page="栖时寄语"}
    key(page) {
        Sheet(page,if(page=="栖时寄语") close else back) {
            if(page=="栖时寄语") {
                val preview=store.current ?: store.book.first()
                Column(Modifier.fillMaxWidth().background(Soft,Round).padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("「"+preview.text+"」",style=TextStyle(lineBreak=LineBreak.Paragraph),color=Ink.copy(alpha=p.opacity/100f),fontSize=p.size.sp,
                        lineHeight=(p.size*1.5f).sp,textAlign=TextAlign.Center)
                    if(preview.author.isNotBlank()) Text("— "+preview.author,color=Muted,fontSize=13.sp)
                }
                Text("专注时轻点换一句，长按收藏或取消收藏。",color=Muted,fontSize=13.sp)
                Column {
                    QuoteSwitch("显示专注寄语",p.enabled){ store.update(p.copy(enabled=it)) }
                    QuoteSwitch("仅在沉浸模式显示",p.zenOnly){ store.update(p.copy(zenOnly=it)) }
                    if(p.style=="全部") QuoteSwitch("自动匹配时段",p.automatic){ store.update(p.copy(automatic=it)) }
                }
                Box {
                    OutlinedButton({open=true},Modifier.fillMaxWidth()) {
                        Text("语录风格",Modifier.weight(1f))
                        Text(p.style)
                        Glyph(R.drawable.ic_chevron_down,null,17)
                    }
                    DropdownMenu(open,{open=false}) {
                        p.styles(store.book).forEach { name ->
                            DropdownMenuItem(text={Text(name)},onClick={
                                open=false
                                if(name!=p.style) {
                                    store.update(p.copy(style=name))
                                    if(start!=null) store.select(start,true)
                                }
                            })
                        }
                    }
                }
                Column {
                    Text("字号 · ${p.size} sp",fontSize=14.sp)
                    Slider(p.size.toFloat(),{store.update(store.prefs.copy(size=it.roundToInt()))},valueRange=12f..24f,steps=11)
                    Text("不透明度 · ${p.opacity}%",fontSize=14.sp)
                    Slider(p.opacity.toFloat(),{store.update(store.prefs.copy(opacity=it.roundToInt()))},valueRange=40f..100f,steps=11)
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({page="我的收藏"},Modifier.weight(1f),contentPadding=PaddingValues(6.dp)){Text("我的收藏 · ${p.stars.size}")}
                    OutlinedButton({page="自定义语录"},Modifier.weight(1f),contentPadding=PaddingValues(6.dp)){Text("自定义 · ${p.custom.size}")}
                }
                Text("内置 ${store.book.size} 句。收藏、个人语录和偏好仅保存在本机，不随专注备份迁移。",fontSize=12.sp,color=Muted)
            } else {
                val custom=page=="自定义语录"
                TextButton(back){Text("返回寄语设置")}
                if(custom) {
                    val text=draft.trim()
                    val duplicate=store.index.values.any { it.text==text }
                    OutlinedTextField(draft,{if(it.length<=60)draft=it},Modifier.fillMaxWidth(),
                        label={Text("写给自己 · ${draft.length}/60")},singleLine=true)
                    if(duplicate) Text("这句话已经在语录库里了",color=Muted)
                    Button({store.add(text);draft=""},Modifier.fillMaxWidth(),enabled=text.isNotBlank() && !duplicate) { Text("添加语录") }
                    Text("添加后可在「语录风格」中选择「自定义」。",fontSize=13.sp,color=Muted)
                }
                val items=if(custom) p.custom else p.stars.mapNotNull {store.index[it]}
                if(items.isEmpty() && !custom) Text("长按计时页上的寄语，就能把喜欢的句子留在这里。",color=Muted)
                items.forEach { q ->
                    HorizontalDivider()
                    Text(q.text+if(q.author.isNotBlank()) "  — "+q.author else "")
                    Row {
                        TextButton({store.star(q.id)}) { Text(if(q.id in p.stars) "取消收藏" else "收藏") }
                        if(custom) TextButton({deleting=q.id}) { Text("删除") }
                    }
                }
            }
        }
    }
    deleting?.let { id ->
        AlertDialog({deleting=null},title={Text("删除这条寄语？")},text={Text("同时从收藏中移除。")},
            confirmButton={TextButton({store.remove(id);deleting=null}){Text("确认删除")}},
            dismissButton={TextButton({deleting=null}){Text("取消")}})
    }
}
