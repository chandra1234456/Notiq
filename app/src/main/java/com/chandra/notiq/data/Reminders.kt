package com.chandra.notiq.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.chandra.notiq.MainActivity
import com.chandra.notiq.R
import com.chandra.notiq.widget.DayWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One upcoming alert: fires at [at], [lead] minutes before the event at [event]. */
data class NextAlert(val at: Long, val lead: Int, val event: Long)

object Reminders {
    private const val CHANNEL = "notiq_reminders"

    /** Minutes before the event at which a reminder is sent (0 = at the event itself). */
    val LEADS = intArrayOf(30, 20, 10, 5, 0)

    /**
     * The first alert strictly after [after]. A reminder is the event at [remind]; with [until] set it repeats every day
     * from the day of [remind] through [until] at the same time of day. Each occurrence alerts at every lead in [LEADS].
     */
    fun nextAlert(remind: Long, until: String, after: Long): NextAlert? {
        if (remind <= 0) return null
        val first = Calendar.getInstance().apply { timeInMillis = remind }
        val h = first[Calendar.HOUR_OF_DAY]; val m = first[Calendar.MINUTE]
        val startDay = dstr(ts = remind)
        val lastDay = if (until.isBlank() || until < startDay) startDay else until
        val c = Calendar.getInstance().apply { timeInMillis = maxOf(remind, after - 86_400_000L) }
        var guard = 0
        while (guard++ < 800) {
            val day = dstr(ts = c.timeInMillis)
            if (day > lastDay) return null
            if (day >= startDay) {
                val event = Calendar.getInstance().apply { timeInMillis = c.timeInMillis; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                for (lead in LEADS) { val at = event - lead * 60_000L; if (at > after) return NextAlert(at, lead, event) }
            }
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    private fun pi(ctx: Context, taskId: String, extras: Intent.() -> Unit = {}): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).apply { action = "notiq.remind.$taskId"; extras() }
        return PendingIntent.getBroadcast(ctx, taskId.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun canExact(ctx: Context) = Build.VERSION.SDK_INT < 31 || (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    /** Arms the single pending alarm for a task (the receiver chains to the next one after each alert). */
    fun arm(ctx: Context, taskId: String, noteId: String, title: String, text: String, remind: Long, until: String, after: Long = System.currentTimeMillis()) {
        val next = nextAlert(remind, until, after) ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val p = pi(ctx, taskId) {
            putExtra("task", taskId); putExtra("note", noteId); putExtra("title", title); putExtra("text", text)
            putExtra("remind", remind); putExtra("until", until); putExtra("lead", next.lead); putExtra("event", next.event); putExtra("at", next.at)
        }
        if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, p)
    }

    fun schedule(ctx: Context, note: Note, task: Task) {
        if (note.isTrashed || (task.done && task.until.isBlank())) return
        arm(ctx, task.id, note.id, note.title, task.text, task.remind, task.until)
    }

    fun cancel(ctx: Context, task: Task) {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi(ctx, task.id))
    }

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 || ActivityCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    fun leadLabel(lead: Int) = if (lead <= 0) "now" else "in $lead min"

    fun show(ctx: Context, taskId: String, noteId: String, title: String, text: String, event: Long, details: String) {
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val mins = ((event - System.currentTimeMillis()) / 60_000.0).let { Math.round(it).toInt() }
        val whenTxt = if (mins <= 0) "now" else "in $mins min"
        val clock = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(event))
        val line = "$text · $whenTxt ($clock)"
        val open = PendingIntent.getActivity(ctx, noteId.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("open", noteId), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notiq_mono).setContentTitle(title.ifBlank { "Notiq reminder" })
            .setContentText(line).setAutoCancel(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (details.isBlank()) line else "$line\n$details"))
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(ctx).notify(taskId.hashCode(), b.build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val id = i.getStringExtra("task") ?: return@launch
                val noteId = i.getStringExtra("note") ?: ""
                val remind = i.getLongExtra("remind", 0L); val until = i.getStringExtra("until") ?: ""
                val dao = NotiqDb.get(ctx).dao()
                dao.resetDaily(DayWindow.of(0).start)
                val done = dao.isDone(id) ?: return@launch          // task deleted -> stop the chain
                if (!done) {
                    val details = dao.bodyOf(noteId)?.stripMd()?.take(220) ?: ""
                    Reminders.show(ctx, id, noteId, i.getStringExtra("title") ?: "", i.getStringExtra("text") ?: "", i.getLongExtra("event", System.currentTimeMillis()), details)
                }
                Reminders.arm(ctx, id, noteId, i.getStringExtra("title") ?: "", i.getStringExtra("text") ?: "", remind, until, maxOf(System.currentTimeMillis(), i.getLongExtra("at", 0L)))
                com.chandra.notiq.widget.WidgetUpdater.refreshNow(ctx)
            } finally { pending.finish() }
        }
    }
}
