package com.attendx.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

data class Subject(val id: Long, val name: String)
data class ClassSlot(val id: Long, val subjectId: Long, val subject: String, val day: Int, val start: String, val end: String)

class AttendDb(ctx: Context) : SQLiteOpenHelper(ctx, "attendx.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE subjects(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE)")
        db.execSQL("CREATE TABLE slots(id INTEGER PRIMARY KEY AUTOINCREMENT, subject_id INTEGER NOT NULL, day INTEGER NOT NULL, start TEXT NOT NULL, end TEXT NOT NULL)")
        db.execSQL("CREATE TABLE attendance(id INTEGER PRIMARY KEY AUTOINCREMENT, slot_id INTEGER NOT NULL, date TEXT NOT NULL, status TEXT NOT NULL, UNIQUE(slot_id,date))")
        db.execSQL("CREATE TABLE semester(id INTEGER PRIMARY KEY CHECK(id=1), name TEXT, start_date TEXT, end_date TEXT, target INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun addSubject(name: String) { writableDatabase.execSQL("INSERT OR IGNORE INTO subjects(name) VALUES(?)", arrayOf(name.trim())) }
    fun subjects(): List<Subject> {
        val out = mutableListOf<Subject>()
        readableDatabase.rawQuery("SELECT id,name FROM subjects ORDER BY name", null).use { c ->
            while(c.moveToNext()) out.add(Subject(c.getLong(0), c.getString(1)))
        }; return out
    }
    fun addSlot(subjectId: Long, day: Int, start: String, end: String) {
        writableDatabase.execSQL("INSERT INTO slots(subject_id,day,start,end) VALUES(?,?,?,?)", arrayOf(subjectId,day,start,end))
    }
    fun slots(): List<ClassSlot> {
        val out = mutableListOf<ClassSlot>()
        readableDatabase.rawQuery("SELECT slots.id,subject_id,subjects.name,day,start,end FROM slots JOIN subjects ON subjects.id=subject_id ORDER BY day,start", null).use { c ->
            while(c.moveToNext()) out.add(ClassSlot(c.getLong(0),c.getLong(1),c.getString(2),c.getInt(3),c.getString(4),c.getString(5)))
        }; return out
    }
    fun mark(slotId: Long, date: String, status: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO attendance(slot_id,date,status) VALUES(?,?,?)", arrayOf(slotId,date,status))
    }
    fun status(slotId: Long, date: String): String? {
        readableDatabase.rawQuery("SELECT status FROM attendance WHERE slot_id=? AND date=?", arrayOf(slotId.toString(),date)).use { if(it.moveToFirst()) return it.getString(0) }
        return null
    }
    fun stats(): Pair<Int,Int> {
        readableDatabase.rawQuery("SELECT COUNT(*), SUM(CASE WHEN status='PRESENT' THEN 1 ELSE 0 END) FROM attendance", null).use {
            if(it.moveToFirst()) return Pair(it.getInt(1),it.getInt(0))
        }; return Pair(0,0)
    }
    fun subjectStats(): List<String> {
        val out= mutableListOf<String>()
        readableDatabase.rawQuery("""SELECT subjects.name, COUNT(attendance.id),
            SUM(CASE WHEN attendance.status='PRESENT' THEN 1 ELSE 0 END)
            FROM subjects LEFT JOIN slots ON slots.subject_id=subjects.id
            LEFT JOIN attendance ON attendance.slot_id=slots.id
            GROUP BY subjects.id ORDER BY subjects.name""",null).use { c ->
            while(c.moveToNext()) {
                val total=c.getInt(1); val present=c.getInt(2)
                val pct=if(total==0) 0 else (present*100/total)
                out.add("${c.getString(0)}  •  $present/$total  •  $pct%")
            }
        }; return out
    }
    fun saveSemester(name:String,start:String,end:String,target:Int) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO semester(id,name,start_date,end_date,target) VALUES(1,?,?,?,?)", arrayOf(name,start,end,target))
    }
    fun semester(): Array<String>? {
        readableDatabase.rawQuery("SELECT name,start_date,end_date,target FROM semester WHERE id=1",null).use {
            if(it.moveToFirst()) return arrayOf(it.getString(0),it.getString(1),it.getString(2),it.getInt(3).toString())
        }; return null
    }
}

class MainActivity : Activity() {
    private lateinit var db: AttendDb
    private lateinit var body: LinearLayout
    private val days = arrayOf("Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db=AttendDb(this)
        createChannel()
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),44)
        showHome()
        Scheduler.scheduleAll(this, db)
    }
    private fun base(title:String) {
        val scroll=ScrollView(this)
        body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(36,32,36,48) }
        scroll.addView(body)
        setContentView(scroll)
        val heading=TextView(this).apply { text=title; textSize=26f; setTypeface(null,Typeface.BOLD); setPadding(0,0,0,22) }
        body.addView(heading)
    }
    private fun text(s:String, size:Float=16f) { body.addView(TextView(this).apply { text=s; textSize=size; setPadding(0,8,0,8) }) }
    private fun field(hint:String): EditText {
        val e=EditText(this); e.hint=hint; e.textSize=16f
        body.addView(e, LinearLayout.LayoutParams(-1,-2)); return e
    }
    private fun button(label:String, action:()->Unit) {
        body.addView(Button(this).apply { text=label; setOnClickListener { action() } },
            LinearLayout.LayoutParams(-1,-2).apply { topMargin=8; bottomMargin=4 })
    }
    private fun showHome() {
        base("AttendX")
        val stat=db.stats(); val pct=if(stat.second==0) 0 else stat.first*100/stat.second
        text("Overall attendance",14f); text("$pct%",38f)
        text("${stat.first} present out of ${stat.second} marked classes")
        text("SUBJECTS",13f)
        val lines=db.subjectStats()
        if(lines.isEmpty()) text("No subjects yet. Start with semester setup.")
        else lines.forEach { text(it) }
        button("Semester setup") { showSemester() }
        button("Manage subjects") { showSubjects() }
        button("Weekly timetable") { showTimetable() }
        button("Attendance history / mark class") { showToday() }
        button("Refresh dashboard") { showHome() }
    }
    private fun showSemester() {
        base("Semester setup")
        val old=db.semester()
        val name=field("Semester name (e.g. Semester 1)")
        val start=field("Start date (YYYY-MM-DD)")
        val end=field("End date (YYYY-MM-DD)")
        val target=field("Minimum attendance % (e.g. 75)")
        old?.let { name.setText(it[0]); start.setText(it[1]); end.setText(it[2]); target.setText(it[3]) }
        button("Save semester") {
            val t=target.text.toString().toIntOrNull()
            if(name.text.isBlank() || !validDate(start.text.toString()) || !validDate(end.text.toString()) || t==null || t !in 1..100) {
                toast("Enter a name, valid dates (YYYY-MM-DD), and target 1–100."); return@button
            }
            db.saveSemester(name.text.toString(),start.text.toString(),end.text.toString(),t)
            toast("Semester saved"); showHome()
        }
        button("Back") { showHome() }
    }
    private fun validDate(s:String):Boolean = try { val f=SimpleDateFormat("yyyy-MM-dd",Locale.US); f.isLenient=false; f.parse(s)!=null } catch(e:Exception){false}
    private fun showSubjects() {
        base("Subjects")
        db.subjects().forEach { text("• ${it.name}") }
        val name=field("New subject name")
        button("Add subject") {
            if(name.text.isBlank()) toast("Enter a subject name") else { db.addSubject(name.text.toString()); showSubjects() }
        }
        button("Back") { showHome() }
    }
    private fun showTimetable() {
        base("Weekly timetable")
        text("Classes repeat every week. Enter times in 24-hour HH:mm format.")
        val subs=db.subjects()
        if(subs.isEmpty()) { text("Add subjects first."); button("Manage subjects") { showSubjects() }; button("Back"){showHome()}; return }
        val spinner=Spinner(this)
        spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,subs.map{it.name})
        body.addView(spinner)
        val day=Spinner(this); day.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,days); body.addView(day)
        val start=field("Start time (HH:mm, e.g. 09:00)")
        val end=field("End time (HH:mm, e.g. 10:00)")
        button("Add class to timetable") {
            val s=start.text.toString(); val e=end.text.toString()
            if(!validTime(s)||!validTime(e)||e<=s) { toast("Use valid 24-hour times; end must be after start."); return@button }
            val subject=subs[spinner.selectedItemPosition]
            db.addSlot(subject.id,day.selectedItemPosition,s,e)
            Scheduler.scheduleAll(this,db)
            toast("Class added and reminder scheduled")
            showTimetable()
        }
        text("Saved weekly classes",18f)
        db.slots().forEach { slot ->
            text("${days[slot.day]}  •  ${slot.start}–${slot.end}\n${slot.subject}")
            button("Remove this class") { db.writableDatabase.delete("slots","id=?", arrayOf(slot.id.toString())); Scheduler.scheduleAll(this,db); showTimetable() }
        }
        button("Back") { showHome() }
    }
    private fun validTime(s:String):Boolean = s.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]"))
    private fun showToday() {
        base("Today's attendance")
        val today=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
        val cal=Calendar.getInstance()
        val day=(cal.get(Calendar.DAY_OF_WEEK)+5)%7
        val todays=db.slots().filter { it.day==day }
        if(todays.isEmpty()) text("No classes scheduled today.")
        todays.forEach { slot ->
            val status=db.status(slot.id,today) ?: "Not marked"
            text("${slot.start}–${slot.end}  •  ${slot.subject}\n$status")
            val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            listOf("PRESENT","ABSENT").forEach { value ->
                row.addView(Button(this).apply { text=if(value=="PRESENT") "Present" else "Absent"; setOnClickListener {
                    db.mark(slot.id,today,value); showToday()
                } }, LinearLayout.LayoutParams(0,-2,1f))
            }
            body.addView(row)
        }
        button("Back to dashboard") { showHome() }
    }
    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun createChannel() {
        if(Build.VERSION.SDK_INT>=26) {
            val channel=NotificationChannel("class_reminders","Class attendance reminders",NotificationManager.IMPORTANCE_HIGH)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

object Scheduler {
    fun scheduleAll(ctx:Context, db:AttendDb) { db.slots().forEach { scheduleNext(ctx,it) } }
    fun scheduleNext(ctx:Context, slot:ClassSlot) {
        val now=Calendar.getInstance()
        val target=Calendar.getInstance().apply {
            val current=(get(Calendar.DAY_OF_WEEK)+5)%7
            var delta=(slot.day-current+7)%7
            set(Calendar.HOUR_OF_DAY,slot.end.substring(0,2).toInt())
            set(Calendar.MINUTE,slot.end.substring(3,5).toInt())
            set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0)
            if(delta==0 && timeInMillis<=now.timeInMillis) delta=7
            add(Calendar.DAY_OF_MONTH,delta)
        }
        val intent=Intent(ctx,ClassAlarmReceiver::class.java).putExtra("slot_id",slot.id)
            .putExtra("subject",slot.subject).putExtra("end",slot.end)
        val pi=PendingIntent.getBroadcast(ctx,slot.id.toInt(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am=ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,target.timeInMillis,pi)
    }
}
class ClassAlarmReceiver: BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val id=intent.getLongExtra("slot_id",-1)
        val subject=intent.getStringExtra("subject") ?: "your class"
        val date=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
        val open=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val present=action(context,id,date,"PRESENT"); val absent=action(context,id,date,"ABSENT")
        val notification=Notification.Builder(context,"class_reminders")
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle("Did you attend $subject?")
            .setContentText("Tap Present or Absent to update your attendance.")
            .setContentIntent(open).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null,"Present",present).build())
            .addAction(Notification.Action.Builder(null,"Absent",absent).build()).build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id.toInt(),notification)
        val db=AttendDb(context); db.slots().firstOrNull{it.id==id}?.let { Scheduler.scheduleNext(context,it) }
    }
    private fun action(ctx:Context,id:Long,date:String,status:String):PendingIntent {
        val i=Intent(ctx,AttendanceActionReceiver::class.java).putExtra("slot_id",id).putExtra("date",date).putExtra("status",status)
        return PendingIntent.getBroadcast(ctx,(id*10+if(status=="PRESENT")1 else 2).toInt(),i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
class AttendanceActionReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        AttendDb(context).mark(intent.getLongExtra("slot_id",-1),intent.getStringExtra("date") ?: "",intent.getStringExtra("status") ?: "ABSENT")
        Toast.makeText(context,"Attendance saved",Toast.LENGTH_SHORT).show()
    }
}
class BootReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) { Scheduler.scheduleAll(context,AttendDb(context)) }
}
