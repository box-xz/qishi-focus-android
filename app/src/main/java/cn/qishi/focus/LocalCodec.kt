package cn.qishi.focus

import org.json.JSONArray
import org.json.JSONObject

// 手机外观、预设和运行中的循环仅保存在本机，不进入跨端备份。
object LocalCodec {
    private fun pack(p:Plan)=JSONArray(listOf(p.focus,p.shortRest,p.longRest,p.rounds,p.autoNext))
    private fun plan(a:JSONArray)=Plan(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3),a.getBoolean(4))
    private fun pack(s:Scene)=JSONArray(listOf(s.id,s.lightText ?: JSONObject.NULL,s.blur,s.transparency,s.fit))
    private fun scene(a:JSONArray):Scene {
        val id=a.getString(0)
        // 1.4.0 的第二、三项只对自选图片生效，内置图跟随主题。
        val legacyBuiltIn=a.length()==3 && id!="custom"
        val light=if(legacyBuiltIn || a.isNull(1)) null else a.getBoolean(1)
        return Scene(id,light,!legacyBuiltIn && a.getBoolean(2),
            a.optInt(3,Scene().transparency).coerceIn(0,100),a.optBoolean(4,true))
    }
    fun cycle(c:Cycle)=JSONObject().put("plan",pack(c.plan)).put("round",c.round)
        .put("phase",c.phase).put("last",c.lastId).toString()
    fun cycle(text:String)=JSONObject(text).let {
        Cycle(plan(it.getJSONArray("plan")),it.getInt("round"),it.getString("phase"),it.opt("last") as? String)
    }
    fun encode(d:Device):JSONObject {
        val list=JSONArray()
        for (p in d.presets) list.put(JSONObject().put("name",p.name).put("category",p.category)
            .put("down",p.down).put("minutes",p.minutes).put("cycle",p.pomodoro).put("plan",pack(p.plan))
            .put("scene",pack(p.scene)).put("sound",p.sound).put("volume",p.volume))
        return JSONObject().put("theme",d.theme).put("scene",pack(d.scene)).put("cycle",d.pomodoro)
            .put("plan",pack(d.plan)).put("presets",list).put("volume",d.volume)
            .put("size",d.clockSize).put("opacity",d.opacity).put("color",d.color)
            .put("today",d.showToday).put("awake",d.awake)
    }
    fun decode(o:JSONObject):Device {
        val list=o.getJSONArray("presets")
        val presets=List(list.length()) { i ->
            val p=list.getJSONObject(i)
            Preset(p.getString("name"),p.getString("category"),p.getBoolean("down"),p.getInt("minutes"),
                p.getBoolean("cycle"),plan(p.getJSONArray("plan")),scene(p.getJSONArray("scene")),p.getString("sound"),p.getInt("volume"))
        }
        return Device(o.getInt("theme"),scene(o.getJSONArray("scene")),o.getBoolean("cycle"),plan(o.getJSONArray("plan")),
            presets,o.getInt("volume"),o.getInt("size"),o.getInt("opacity"),o.getInt("color"),o.getBoolean("today"),o.getBoolean("awake"))
    }
}
