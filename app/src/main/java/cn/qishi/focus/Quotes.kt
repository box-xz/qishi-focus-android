package cn.qishi.focus

import android.content.Context
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.util.UUID
import kotlin.random.Random

data class Quote(val id:String,val text:String,val category:String,val author:String="")

fun readQuotes(context:Context):List<Quote> {
    val rows=JSONArray(context.assets.open("quotes.json").bufferedReader().use { it.readText() })
    return List(rows.length()) { i ->
        val r=rows.getJSONObject(i)
        Quote(r.getString("id"),r.getString("content"),r.getString("category"),r.getString("author"))
    }
}

fun timeStyles(hour:Int)=when(hour) {
    in 6..8 -> listOf("自律成长","极简短句")
    in 9..16 -> listOf("学习激励","清醒现实","自律成长")
    in 17..21 -> listOf("哲学思考","古诗词","自律成长")
    else -> listOf("温柔治愈")
}

data class QuotePrefs(
    val enabled:Boolean=true, val zenOnly:Boolean=false, val automatic:Boolean=true,
    val style:String="全部", val size:Int=16, val opacity:Int=80,
    val custom:List<Quote> = emptyList(), val stars:List<String> = emptyList(),
    val recent:List<String> = emptyList(), val session:Long=-1, val current:String=""
) {
    fun styles(book:List<Quote>) = listOf("全部")+book.map { it.category }.distinct()+
        listOfNotNull("我的收藏".takeIf { stars.isNotEmpty() },"自定义".takeIf { custom.isNotEmpty() })

    fun draw(book:List<Quote>,start:Long,hour:Int,random:Random=Random.Default):QuotePrefs {
        val all=book+custom
        val pool=when(style) {
            "全部" -> all
            "我的收藏" -> all.filter { it.id in stars }
            else -> all.filter { it.category==style }
        }.ifEmpty { all }
        val fresh=pool.filterNot { it.id in recent }
        // 小型自定义或收藏列表耗尽时，优先重用最早出现的一句。
        val choice=if(fresh.isEmpty()) pool.minBy { recent.indexOf(it.id) }
        else {
            val preferred=if(automatic && style=="全部" && random.nextInt(4)!=0) {
                val categories=timeStyles(hour)
                fresh.filter { it.category in categories || it.category=="自定义" }
            } else emptyList()
            preferred.ifEmpty { fresh }.random(random)
        }
        return copy(session=start,current=choice.id,recent=(recent.filterNot { it==choice.id }+choice.id).takeLast(50))
    }

    fun encode()=JSONObject().apply {
        put("enabled",enabled);put("zenOnly",zenOnly);put("automatic",automatic)
        put("style",style);put("size",size);put("opacity",opacity)
        put("custom",JSONArray().apply { custom.forEach { put(JSONObject().put("id",it.id).put("text",it.text)) } })
        put("stars",JSONArray(stars));put("recent",JSONArray(recent))
        put("session",session);put("current",current)
    }.toString()

    companion object {
        fun decode(raw:String):QuotePrefs {
            val json=JSONObject(raw)
            fun ids(key:String)=json.getJSONArray(key).let { a -> List(a.length()) { a.getString(it) } }
            val custom=json.getJSONArray("custom")
            return QuotePrefs(json.getBoolean("enabled"),json.getBoolean("zenOnly"),json.getBoolean("automatic"),
                json.getString("style"),json.getInt("size").coerceIn(12,24),json.getInt("opacity").coerceIn(40,100),
                List(custom.length()) { i ->
                    val item=custom.getJSONObject(i)
                    Quote(item.getString("id"),item.getString("text"),"自定义")
                },ids("stars"),ids("recent").takeLast(50),json.getLong("session"),json.getString("current"))
        }
    }
}

@Stable
class QuoteStore(context:Context,val book:List<Quote>) {
    private val disk=context.getSharedPreferences("qishi.quotes",Context.MODE_PRIVATE)
    var prefs by mutableStateOf(runCatching { disk.getString("v1",null)?.let(QuotePrefs::decode) }.getOrNull() ?: QuotePrefs())
        private set
    val index by derivedStateOf { (book+prefs.custom).associateBy { it.id } }
    val current get()=index[prefs.current]

    fun update(next:QuotePrefs) {
        if(next==prefs) return
        prefs=next
        disk.edit().putString("v1",next.encode()).apply()
    }
    fun select(start:Long,force:Boolean=false) {
        if(prefs.enabled && (force || prefs.session!=start || current==null))
            update(prefs.draw(book,start,LocalTime.now().hour))
    }
    fun star(id:String) {
        val stars=if(id in prefs.stars) prefs.stars-id else listOf(id)+prefs.stars
        update(prefs.copy(stars=stars,style=if(stars.isEmpty() && prefs.style=="我的收藏") "全部" else prefs.style))
    }
    fun add(text:String) {
        val q=Quote(UUID.randomUUID().toString(),text,"自定义")
        update(prefs.copy(custom=listOf(q)+prefs.custom))
    }
    fun remove(id:String) {
        val next=prefs.copy(custom=prefs.custom.filterNot { it.id==id },stars=prefs.stars-id,
            recent=prefs.recent-id,current=if(prefs.current==id) "" else prefs.current)
        update(if(next.style in next.styles(book)) next else next.copy(style="全部"))
    }
}
