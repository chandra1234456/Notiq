package com.chandra.notiq.widget

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.chandra.notiq.MainActivity
import com.chandra.notiq.R
import com.chandra.notiq.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Local-day window used by every widget query: [start, end) in epoch millis plus the yyyy-MM-dd key. */
class DayWindow(val day: String, val start: Long, val end: Long) {
    companion object {
        fun of(offsetDays: Int = 0): DayWindow {
            val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, offsetDays) }
            val start = c.timeInMillis
            c.add(Calendar.DAY_OF_YEAR, 1)
            return DayWindow(dstr(offsetDays), start, c.timeInMillis)
        }
    }
}

/** Time shown/sorted for a task on the day of [w]: its reminder time (daily periods repeat at the same clock time), or 0 for "all day". */
fun DayTask.timeOn(w: DayWindow): Long = when {
    remind <= 0 -> 0L
    until.isNotBlank() -> Calendar.getInstance().let { src -> Calendar.getInstance().apply { timeInMillis = remind }.let { r -> w.start + ((r[Calendar.HOUR_OF_DAY] * 60L + r[Calendar.MINUTE]) * 60_000L) } }
    remind >= w.start && remind < w.end -> remind
    else -> 0L
}

/** Today's reminders, chronological: timed ones by clock time, then all-day tasks. */
suspend fun NotiqDao.todayList(w: DayWindow): List<DayTask> {
    resetDaily(w.start)
    return dayTasks(w.day, w.start, w.end).sortedWith(compareBy<DayTask> { it.timeOn(w) == 0L }.thenBy { it.timeOn(w) })
}

object WidgetUpdater {
    const val ACTION_TOGGLE = "com.chandra.notiq.widget.TOGGLE"
    const val ACTION_REFRESH = "com.chandra.notiq.widget.REFRESH"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun ids(ctx: Context) = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, NotiqWidget::class.java))

    /** Re-query the database and redraw every placed widget; also re-arms the midnight switch-over. */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch { refreshNow(app) }
    }

    suspend fun refreshNow(ctx: Context) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        scheduleMidnight(ctx)
        val mgr = AppWidgetManager.getInstance(ctx)
        ids.forEach { mgr.updateAppWidget(it, buildViews(ctx, it)) }
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
    }

    /** At 00:00 the widget re-queries, so yesterday disappears and the new day's reminders appear — even if the app is closed. */
    fun scheduleMidnight(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = DayWindow.of(0).end + 1500
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, receiverPi(ctx, ACTION_REFRESH, 9001))
    }

    fun receiverPi(ctx: Context, action: String, code: Int, mutable: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(ctx, code, Intent(ctx, WidgetReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)

    /** Flip a task's done state straight in the database (used by the widget); daily-period tasks keep their alarms. */
    suspend fun toggle(ctx: Context, id: String) {
        val dao = NotiqDb.get(ctx).dao()
        val nowDone = !(dao.isDone(id) ?: return)
        dao.setDone(id, nowDone, if (nowDone) now() else 0)
        dao.noteOfTask(id)?.let { dao.touch(it, now()) }
    }

    private suspend fun buildViews(ctx: Context, widgetId: Int): RemoteViews {
        val dao = NotiqDb.get(ctx).dao()
        val today = DayWindow.of(0); val tomorrow = DayWindow.of(1)
        val list = dao.todayList(today)
        val tmr = dao.dayTasks(tomorrow.day, tomorrow.start, tomorrow.end).count { !it.done || it.until.isNotBlank() }
        val accent = runCatching { prefsFrom(JSONObject(dao.meta().first { it.key == "prefs" }.value)).accent.toInt() }.getOrDefault(0xFF8B7BFF.toInt())
        val v = RemoteViews(ctx.packageName, R.layout.widget_notiq)
        v.setTextViewText(R.id.w_date, SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date()))
        v.setTextColor(R.id.w_label, Color.argb(255, Color.red(accent), Color.green(accent), Color.blue(accent)))
        val done = list.count { it.done }
        v.setTextViewText(R.id.w_progress, if (list.isEmpty()) "" else "$done/${list.size}")
        v.setViewVisibility(R.id.w_progress, if (list.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE)
        v.setTextViewText(R.id.w_footer, if (tmr > 0) "Tomorrow · $tmr planned" else "Tap ○ to complete · tap a task to open")
        v.setRemoteAdapter(R.id.widget_list, Intent(ctx, NotiqWidgetService::class.java).apply { data = Uri.parse("notiq://widget/$widgetId") })
        v.setEmptyView(R.id.widget_list, R.id.widget_empty)
        // row taps go through a tiny invisible activity: "toggle" completes the task in place, "open" launches the app on its note
        val tpl = PendingIntent.getActivity(ctx, 9002, Intent(ctx, WidgetActionActivity::class.java).setAction("notiq.widget.row"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        v.setPendingIntentTemplate(R.id.widget_list, tpl)
        val open = PendingIntent.getActivity(ctx, 9003, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val add = PendingIntent.getActivity(ctx, 9004, Intent(ctx, MainActivity::class.java).putExtra("new", true).setAction("notiq.new"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        v.setOnClickPendingIntent(R.id.w_root, open)
        v.setOnClickPendingIntent(R.id.w_header, open)
        v.setOnClickPendingIntent(R.id.widget_empty, open)
        v.setOnClickPendingIntent(R.id.w_footer, open)
        v.setOnClickPendingIntent(R.id.w_add, add)
        return v
    }
}

class NotiqWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { WidgetUpdater.refreshNow(context) } finally { pending.finish() } }
    }
    override fun onEnabled(context: Context) { WidgetUpdater.scheduleMidnight(context) }
}

/** Handles taps on widget rows plus every "the day may have changed" signal (midnight alarm, date/time/timezone change, reboot). */
class WidgetReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = NotiqDb.get(ctx).dao()
                when (i.action) {
                    WidgetUpdater.ACTION_TOGGLE -> i.getStringExtra("taskId")?.let { WidgetUpdater.toggle(ctx, it) }
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                        dao.upcomingReminders(now(), dstr()).forEach { Reminders.arm(ctx, it.id, it.noteId, it.noteTitle, it.text, it.remind, it.until) }
                }
                WidgetUpdater.refreshNow(ctx)
            } finally { pending.finish() }
        }
    }
}

/** Invisible trampoline for widget row taps (activity starts from a widget click are always allowed). */
class WidgetActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        val task = intent.getStringExtra("taskId")
        when (intent.getStringExtra("op")) {
            "toggle" -> if (task != null) CoroutineScope(Dispatchers.IO).launch {
                WidgetUpdater.toggle(app, task)
                // the app (if running) re-reads the DB in onStart; the widget redraws right now
                WidgetUpdater.refreshNow(app)
            }
            else -> startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { intent.getStringExtra("noteId")?.let { putExtra("open", it) } })
        }
        finish()
        overridePendingTransition(0, 0)
    }
}

class NotiqWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(val ctx: Context) : RemoteViewsFactory {
        var items: List<DayTask> = emptyList()
        override fun onCreate() {}
        override fun onDataSetChanged() {
            val w = DayWindow.of(0)
            items = runBlocking { NotiqDb.get(ctx).dao().todayList(w) }
        }
        override fun onDestroy() {}
        override fun getCount() = items.size
        override fun getViewAt(position: Int): RemoteViews? {
            val t = items.getOrNull(position) ?: return null
            val v = RemoteViews(ctx.packageName, R.layout.widget_item)
            val text = SpannableString(t.text)
            if (t.done) text.setSpan(StrikethroughSpan(), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            v.setTextViewText(R.id.w_text, text)
            v.setTextColor(R.id.w_text, if (t.done) Color.parseColor("#6D6C7D") else Color.parseColor("#F3F2F8"))
            v.setTextViewText(R.id.w_note, t.noteTitle.ifBlank { "Untitled" })
            val w = DayWindow.of(0)
            val at = t.timeOn(w)
            v.setTextViewText(R.id.w_time, if (at > 0) SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(at)) else "All day")
            v.setImageViewResource(R.id.w_check, if (t.done) R.drawable.ic_w_checked else R.drawable.ic_w_unchecked)
            v.setOnClickFillInIntent(R.id.w_row, Intent().putExtra("op", "open").putExtra("noteId", t.noteId))
            v.setOnClickFillInIntent(R.id.w_check, Intent().putExtra("op", "toggle").putExtra("taskId", t.id))
            return v
        }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds() = true
    }
}
