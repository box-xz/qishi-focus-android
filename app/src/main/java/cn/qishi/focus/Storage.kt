package cn.qishi.focus

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

// The portable subset mirrors the website's version 1 backups. Live sessions never leave the device.
object Backup {
    fun settings(s: FocusState): JSONObject = JSONObject()
        .put("version", 1).put("categories", JSONArray(s.categories)).put("category", s.category)
        .put("mode", if (s.down) "down" else "up").put("minutes", s.minutes)
        .put("goals",JSONArray().apply {
            for(g in s.goals) put(JSONObject().put("id",g.id).put("title",g.title).put("hours",g.hours).put("due",g.due))
        })
        .put("dailyGoal",s.dailyGoal).put("tasks",JSONArray().apply {
            for (t in s.tasks) put(JSONObject().put("id",t.id).put("title",t.title).put("category",t.category)
                .put("created",t.created).put("estimate",t.estimate).put("done",t.done)
                .put("goalId",t.goalId)
                .put("steps",if(t.steps.isEmpty()) null else JSONArray().apply {
                    for(step in t.steps) put(JSONObject().put("title",step.title).put("checked",step.checked))
                })
                .put("schedule",t.schedule?.let { p-> JSONObject().put("day",p.day).put("due",p.due)
                    .put("interval",p.interval).put("priority",p.priority).put("rank",p.rank)
                    .put("checked",p.checked).put("defer",p.defer) }))
        })
        .put("reminder", s.reminder).put("overtime", s.overtime).put("active", JSONObject.NULL)

    fun export(s: FocusState): String {
        val rows = JSONArray()
        for (r in s.records) rows.put(JSONObject().put("id", r.id).put("category", r.category)
            .put("start", r.start).put("seconds", r.seconds).put("target", r.target)
            .put("review",r.review?.let { JSONObject().put("taskId",it.taskId ?: JSONObject.NULL)
                .put("note",it.note).put("rating",it.rating) }))
        return settings(s).put("records", rows).toString(2)
    }

    private fun JSONObject.text(key: String) = get(key) as String
    private fun JSONObject.number(key: String, max: Long): Long {
        val value = get(key)
        require(value is Long || value is Int)
        return (value as Number).toLong().also { require(it in 0..max) }
    }
    private fun validName(n: String) = n.length <= 18 && n == n.trim() && n != "未分类"
    fun decodeSettings(json: JSONObject, fallbackGoal:Int=120): FocusState {
        require(json.number("version",1) == 1L && json.has("active") && json.isNull("active"))
        val array = json.getJSONArray("categories")
        val names = List(array.length()) { array.get(it) as String }
        val category = json.text("category")
        val mode = json.text("mode")
        val reminder = json.text("reminder")
        val minutes = json.number("minutes",1440).toInt()
        require(names.all { it.isNotEmpty() && validName(it) } && names.distinct().size == names.size)
        require(category.isEmpty() || category in names)
        require(mode in listOf("up","down") && reminder in reminders && minutes > 0)
        val goal=if(json.has("dailyGoal")) json.number("dailyGoal",1440).toInt() else fallbackGoal
        require(goal in 1..1440)
        val goalIds=mutableSetOf<String>()
        val goalList=if(json.has("goals")) json.getJSONArray("goals") else JSONArray()
        val goals=List(goalList.length()) { i ->
            val g=goalList.getJSONObject(i)
            require(goalIds.add(g.text("id")))
            Goal(g.text("id"),g.text("title"),g.number("hours",100000).toInt(),g.text("due"))
        }
        val taskList=if(json.has("tasks")) json.getJSONArray("tasks") else JSONArray()
        val ids=mutableSetOf<String>()
        val tasks=List(taskList.length()) { i ->
            val t=taskList.getJSONObject(i)
            val id=t.text("id")
            val title=t.text("title")
            val name=t.text("category")
            require(id.matches(Regex("[a-zA-Z0-9_-]{1,128}")) && ids.add(id))
            require(title.length in 1..100 && title==title.trim() && validName(name))
            val done=t.get("done") as Boolean
            val plan=if(t.has("schedule")) t.getJSONObject("schedule").let { p->
                require(p.length()==7)
                Schedule(p.text("day"),p.text("due"),p.number("interval",7).toInt(),p.number("priority",2).toInt(),
                    p.number("rank",Int.MAX_VALUE.toLong()).toInt(),p.text("checked"),p.text("defer"))
            } else null
            require(!done || (plan?.interval ?: 0)==0)
            val goalId=if(t.has("goalId")) t.text("goalId") else null
            require(goalId==null || goalId in goalIds)
            val list=if(t.has("steps")) t.getJSONArray("steps") else JSONArray()
            require(list.length()<=30)
            val steps=List(list.length()) { n ->
                val step=list.getJSONObject(n)
                Step(step.text("title"),step.text("checked"))
            }
            Task(id,title,name,t.number("estimate",60000).toInt(),done,t.number("created",8640000000000000L),plan,goalId,steps)
        }
        return FocusState(names, category, mode == "down", minutes, reminder, json.number("overtime",1440).toInt(),
            dailyGoal=goal,tasks=tasks,goals=goals)
    }

    fun parse(content: String, fallbackGoal:Int=120): FocusState {
        val json = JSONObject(content)
        val state = decodeSettings(json,fallbackGoal)
        val taskIds=state.tasks.map { it.id }.toSet()
        val array = json.getJSONArray("records")
        val seen = mutableSetOf<String>()
        val rows = List(array.length()) { i ->
            val row = array.getJSONObject(i)
            val id = row.text("id")
            val category = row.text("category")
            val goal = row.number("target",86400)
            val seconds = row.number("seconds", 9007199254740991L)
            require(id.isNotBlank() && id==id.trim() && id.length <= 128 && seen.add(id) && validName(category))
            require(seconds > 0 && goal % 60 == 0L)
            val review=if(!row.has("review")) null else row.getJSONObject("review").let {
                require(it.has("taskId"))
                val taskId=if(it.isNull("taskId")) null else it.text("taskId")
                val note=it.text("note")
                require((taskId==null || taskId in taskIds) && note.length<=500)
                Review(taskId,note,it.number("rating",5).toInt())
            }
            Record(id, row.number("start",8640000000000000L), seconds, goal, category,review)
        }
        return state.copy(records = rows.sortedByDescending { it.start })
    }
}

class FocusDatabase(context: Context, name:String="qishi.db") : SQLiteOpenHelper(context, name, null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, settings TEXT NOT NULL)")
        db.execSQL("""CREATE TABLE timer (id INTEGER PRIMARY KEY, started INTEGER, category TEXT,
            target INTEGER, wall INTEGER, uptime INTEGER, boot INTEGER, accrued INTEGER, notified INTEGER)""")
        db.execSQL("""CREATE TABLE records (id TEXT PRIMARY KEY, started INTEGER NOT NULL,
            duration INTEGER NOT NULL, target INTEGER NOT NULL, category TEXT NOT NULL)""")
        onUpgrade(db,1,2)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if(oldVersion<2) {
            db.execSQL("ALTER TABLE timer ADD COLUMN task_id TEXT")
            db.execSQL("ALTER TABLE timer ADD COLUMN cycle TEXT")
            db.execSQL("ALTER TABLE records ADD COLUMN task_id TEXT")
            db.execSQL("ALTER TABLE records ADD COLUMN note TEXT")
            db.execSQL("ALTER TABLE records ADD COLUMN rating INTEGER")
            db.execSQL("CREATE TABLE recovery (id INTEGER PRIMARY KEY, content TEXT NOT NULL)")
        }
    }
    // 任务和覆盖前备份可能超过 Android 单个 CursorWindow 的容量，按字符分段读取。
    private fun readJson(query:String):String? = readableDatabase.rawQuery("""
        WITH RECURSIVE source(data) AS ($query),
            parts(pos) AS (SELECT 1 UNION ALL SELECT pos+100000 FROM parts,source
                           WHERE pos+100000 <= length(data))
        SELECT substr(data,pos,100000) FROM source,parts ORDER BY pos
    """,null).use { cursor ->
        if(!cursor.moveToFirst()) null else buildString {
            do { append(cursor.getString(0)) } while(cursor.moveToNext())
        }
    }
    fun recovery()=readJson("SELECT content FROM recovery WHERE id=1")
    fun hasRecovery()=readableDatabase.rawQuery("SELECT 1 FROM recovery WHERE id=1",null).use {it.moveToFirst()}

    fun load(): FocusState {
        val db = readableDatabase
        val s = readJson("SELECT settings FROM profile WHERE id=1")?.let {
            val json=JSONObject(it)
            Backup.decodeSettings(json).copy(device=json.optJSONObject("device")?.let(LocalCodec::decode) ?: Device())
        } ?: FocusState()
        val session = db.rawQuery("SELECT started,category,target,wall,uptime,boot,accrued,notified,task_id,cycle FROM timer", null).use {
            if (!it.moveToFirst()) null else Session(it.getLong(0),it.getString(1),it.getLong(2),
                if (it.isNull(3)) null else Moment(it.getLong(3),it.getLong(4),it.getInt(5)),
                it.getLong(6),it.getInt(7),it.getString(8),it.getString(9)?.let(LocalCodec::cycle))
        }
        val rows = db.rawQuery("SELECT id,started,duration,target,category,task_id,note,rating FROM records ORDER BY started DESC", null).use {
            buildList { while (it.moveToNext()) add(Record(it.getString(0),it.getLong(1),it.getLong(2),it.getLong(3),it.getString(4),
                if(it.isNull(7)) null else Review(it.getString(5),it.getString(6),it.getInt(7)))) }
        }
        return s.copy(active = session, records = rows)
    }

    fun save(old: FocusState, s: FocusState, overwrite:Boolean=false) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if(overwrite) db.execSQL("REPLACE INTO recovery VALUES (1,?)",arrayOf(Backup.export(old)))
            db.execSQL("REPLACE INTO profile VALUES (1,?)", arrayOf(Backup.settings(s).put("device",LocalCodec.encode(s.device)).toString()))
            if (old.active != s.active) {
                db.delete("timer", null, null)
                s.active?.let { a ->
                    db.execSQL("INSERT INTO timer VALUES (1,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any?>(a.start,a.category,a.target,
                        a.since?.wall,a.since?.uptime,a.since?.boot,a.accrued,a.notified,a.taskId,a.cycle?.let(LocalCodec::cycle)))
                }
            }
            if (old.records !== s.records) {
                val previous = old.records.associateBy { it.id }.toMutableMap()
                for (r in s.records) if (previous.remove(r.id) != r) {
                    db.execSQL("REPLACE INTO records VALUES (?,?,?,?,?,?,?,?)", arrayOf<Any?>(r.id,r.start,r.seconds,r.target,r.category,
                        r.review?.taskId,r.review?.note,r.review?.rating))
                }
                for (id in previous.keys) db.delete("records","id=?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
