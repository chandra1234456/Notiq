package com.chandra.notiq.data

import android.content.Context
import androidx.room.*

/** Room (SQLite) schema. Tags are stored joined by a unit separator; tasks and attachments are child tables. */
@Entity(tableName = "notes", indices = [Index("deleted"), Index("updated")])
data class NoteRow(
    @PrimaryKey val id: String, val kind: String, val title: String, val body: String, val folder: String?, val tags: String,
    val color: String, val pinned: Boolean, val fav: Boolean, val created: Long, val updated: Long, val deleted: Long, val transcript: String,
)

@Entity(tableName = "tasks", foreignKeys = [ForeignKey(entity = NoteRow::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)], indices = [Index("noteId"), Index("due"), Index("remind")])
data class TaskRow(
    @PrimaryKey val id: String, val noteId: String, val text: String, val done: Boolean, val due: String, val remind: Long, val doneAt: Long, val pos: Int, val until: String = "",
)

@Entity(tableName = "atts", foreignKeys = [ForeignKey(entity = NoteRow::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)], indices = [Index("noteId")])
data class AttRow(
    @PrimaryKey val id: String, val noteId: String, val kind: String, val name: String, val size: Long, val dur: Long, val ocr: String, val pos: Int,
)

@Entity(tableName = "folders")
data class FolderRow(@PrimaryKey val id: String, val name: String, val emoji: String, val pos: Int)

/** Small key/value table for preferences, recent searches and the activity (streak) log. */
@Entity(tableName = "meta")
data class MetaRow(@PrimaryKey val key: String, val value: String)

/** A task as shown by the home-screen widget. */
data class DayTask(val id: String, val noteId: String, val text: String, val done: Boolean, val due: String, val remind: Long, val until: String, val noteTitle: String, val noteColor: String)

@Dao
abstract class NotiqDao {
    @Query("SELECT * FROM notes") abstract suspend fun notes(): List<NoteRow>
    @Query("SELECT * FROM tasks ORDER BY pos") abstract suspend fun tasks(): List<TaskRow>
    @Query("SELECT * FROM atts ORDER BY pos") abstract suspend fun atts(): List<AttRow>
    @Query("SELECT * FROM folders ORDER BY pos") abstract suspend fun folders(): List<FolderRow>
    @Query("SELECT * FROM meta") abstract suspend fun meta(): List<MetaRow>
    @Query("SELECT COUNT(*) FROM notes") abstract suspend fun noteCount(): Int

    @Upsert abstract suspend fun upsertNote(n: NoteRow)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertTasks(t: List<TaskRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertAtts(a: List<AttRow>)
    @Query("DELETE FROM tasks WHERE noteId = :id") abstract suspend fun deleteTasksOf(id: String)
    @Query("DELETE FROM atts WHERE noteId = :id") abstract suspend fun deleteAttsOf(id: String)
    @Query("DELETE FROM notes WHERE id IN (:ids)") abstract suspend fun deleteNotes(ids: List<String>)
    @Query("DELETE FROM folders") abstract suspend fun clearFolders()
    @Insert abstract suspend fun insertFolders(f: List<FolderRow>)
    @Upsert abstract suspend fun upsertMeta(m: List<MetaRow>)

    @Transaction
    open suspend fun saveNote(n: NoteRow, t: List<TaskRow>, a: List<AttRow>) {
        upsertNote(n); deleteTasksOf(n.id); deleteAttsOf(n.id)
        if (t.isNotEmpty()) insertTasks(t)
        if (a.isNotEmpty()) insertAtts(a)
    }

    @Transaction
    open suspend fun saveAll(notes: List<Triple<NoteRow, List<TaskRow>, List<AttRow>>>, gone: List<String>, folders: List<FolderRow>, meta: List<MetaRow>) {
        if (gone.isNotEmpty()) deleteNotes(gone)
        notes.forEach { (n, t, a) -> saveNote(n, t, a) }
        clearFolders(); if (folders.isNotEmpty()) insertFolders(folders)
        upsertMeta(meta)
    }

    /**
     * The date-based query behind the widget: tasks whose reminder falls inside [start, end) or that are due on [day].
     * Chronological: timed reminders by time first, then all-day (due-only) tasks. Trashed notes are excluded.
     */
    @Query(
        """SELECT t.id AS id, t.noteId AS noteId, t.text AS text, t.done AS done, t.due AS due, t.remind AS remind, t.until AS until, n.title AS noteTitle, n.color AS noteColor
           FROM tasks t JOIN notes n ON n.id = t.noteId
           WHERE n.deleted = 0 AND (t.due = :day OR (t.remind >= :start AND t.remind < :end)
             OR (t.until <> '' AND :day <= t.until AND :day >= CASE WHEN t.remind > 0 THEN date(t.remind / 1000, 'unixepoch', 'localtime') WHEN t.due <> '' THEN t.due ELSE '9999-12-31' END))
           ORDER BY CASE WHEN t.remind >= :start AND t.remind < :end THEN t.remind ELSE :end END ASC, t.pos ASC"""
    )
    abstract suspend fun dayTasks(day: String, start: Long, end: Long): List<DayTask>

    @Query("UPDATE tasks SET done = :done, doneAt = :at WHERE id = :id") abstract suspend fun setDone(id: String, done: Boolean, at: Long)
    @Query("UPDATE notes SET updated = :at WHERE id = :id") abstract suspend fun touch(id: String, at: Long)
    @Query("SELECT done FROM tasks WHERE id = :id") abstract suspend fun isDone(id: String): Boolean?
    @Query("SELECT noteId FROM tasks WHERE id = :id") abstract suspend fun noteOfTask(id: String): String?
    /** Everything that may still alert: future one-off reminders and daily periods that have not ended. */
    @Query(
        """SELECT t.id AS id, t.noteId AS noteId, t.text AS text, t.done AS done, t.due AS due, t.remind AS remind, t.until AS until, n.title AS noteTitle, n.color AS noteColor
           FROM tasks t JOIN notes n ON n.id = t.noteId
           WHERE n.deleted = 0 AND t.remind > 0 AND ((t.done = 0 AND t.remind > :after) OR (t.until <> '' AND t.until >= :today))"""
    )
    abstract suspend fun upcomingReminders(after: Long, today: String): List<DayTask>
    @Query("SELECT body FROM notes WHERE id = :id") abstract suspend fun bodyOf(id: String): String?
    /** A daily-period task is "done for the day": it un-ticks itself once a new day starts. */
    @Query("UPDATE tasks SET done = 0, doneAt = 0 WHERE until <> '' AND done = 1 AND doneAt < :todayStart") abstract suspend fun resetDaily(todayStart: Long)
}

@Database(entities = [NoteRow::class, TaskRow::class, AttRow::class, FolderRow::class, MetaRow::class], version = 2, exportSchema = false)
abstract class NotiqDb : RoomDatabase() {
    abstract fun dao(): NotiqDao

    companion object {
        @Volatile private var inst: NotiqDb? = null
        fun get(ctx: Context): NotiqDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, NotiqDb::class.java, "notiq.db").addMigrations(MIGRATION_1_2).build().also { inst = it }
        }
    }
}

private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("ALTER TABLE tasks ADD COLUMN until TEXT NOT NULL DEFAULT ''") }
}

// ---------------- mapping between domain model and rows ----------------
private const val SEP = "\u001F"
fun Note.toRows(): Triple<NoteRow, List<TaskRow>, List<AttRow>> = Triple(
    NoteRow(id, kind, title, body, folder, tags.joinToString(SEP), color, pinned, fav, created, updated, deleted, transcript),
    tasks.mapIndexed { i, t -> TaskRow(t.id, id, t.text, t.done, t.due, t.remind, t.doneAt, i, t.until) },
    atts.mapIndexed { i, a -> AttRow(a.id, id, a.kind, a.name, a.size, a.dur, a.ocr, i) },
)

fun assembleNotes(n: List<NoteRow>, t: List<TaskRow>, a: List<AttRow>): List<Note> {
    val tb = t.groupBy { it.noteId }; val ab = a.groupBy { it.noteId }
    return n.map { r ->
        Note(r.id, r.kind, r.title, r.body, r.folder, if (r.tags.isEmpty()) emptyList() else r.tags.split(SEP), r.color, r.pinned, r.fav, r.created, r.updated, r.deleted,
            tb[r.id].orEmpty().map { Task(it.id, it.text, it.done, it.due, it.remind, it.doneAt, it.until) }, ab[r.id].orEmpty().map { Att(it.id, it.kind, it.name, it.size, it.dur, it.ocr) }, r.transcript)
    }.sortedByDescending { it.updated }
}
