package com.chandra.notiq.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

fun uid(): String = UUID.randomUUID().toString().take(8)
fun now(): Long = System.currentTimeMillis()

/** yyyy-MM-dd for today + [offset] days (or for timestamp [ts]). */
fun dstr(offset: Int = 0, ts: Long = now()): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts; add(Calendar.DAY_OF_YEAR, offset) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
}

fun parseDay(d: String): Date? = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d) }.getOrNull()

data class Task(
    val id: String = uid(),
    val text: String,
    val done: Boolean = false,
    val due: String = "",
    val remind: Long = 0L,
    val doneAt: Long = 0L,
    /** Last day (yyyy-MM-dd) of a daily reminder period; the period starts on the day of [remind]. Empty = one-off. */
    val until: String = "",
)

/** kind: image | pdf | audio | file */
data class Att(
    val id: String = uid(),
    val kind: String,
    val name: String,
    val size: Long = 0L,
    val dur: Long = 0L,
    val ocr: String = "",
)

/** kind: note | todo | voice | scan. [body] is lightweight markdown. */
data class Note(
    val id: String = uid(),
    val kind: String = "note",
    val title: String = "",
    val body: String = "",
    val folder: String? = null,
    val tags: List<String> = emptyList(),
    val color: String = "",
    val pinned: Boolean = false,
    val fav: Boolean = false,
    val created: Long = now(),
    val updated: Long = now(),
    val deleted: Long = 0L,
    val tasks: List<Task> = emptyList(),
    val atts: List<Att> = emptyList(),
    val transcript: String = "",
) {
    val text: String get() = body.stripMd()
    val isTrashed get() = deleted > 0
    val hasTasks get() = tasks.isNotEmpty()
    val hasVoice get() = kind == "voice" || transcript.isNotBlank() || atts.any { it.kind == "audio" }
    val hasScan get() = kind == "scan" || atts.any { it.kind == "image" || it.kind == "pdf" }
}

data class Folder(val id: String, val name: String, val emoji: String)

data class Prefs(
    val theme: String = "dark",
    val accent: Long = 0xFF8B7BFF,
    val font: String = "sans",
    val layout: String = "grid",
    val icon: String = "aurora",
    val aurora: Boolean = true,
    val sort: String = "updated",
)

private val mdLine = Regex("^(#{1,3} |[-*] |\\d+\\. |> )", RegexOption.MULTILINE)
private val mdInline = Regex("\\*\\*|~~|`|(?<![*\\w])\\*(?=\\S)|(?<=\\S)\\*(?![*\\w])")
fun String.stripMd(): String = replace(mdLine, "").replace(mdInline, "").replace(Regex("\\s+"), " ").trim()

// ---------------- JSON ----------------
private fun JSONObject.str(k: String, d: String = "") = if (has(k) && !isNull(k)) getString(k) else d

fun Task.toJson() = JSONObject().put("id", id).put("text", text).put("done", done).put("due", due).put("remind", remind).put("doneAt", doneAt).put("until", until)
fun taskFrom(o: JSONObject) = Task(o.str("id"), o.str("text"), o.optBoolean("done"), o.str("due"), o.optLong("remind"), o.optLong("doneAt"), o.str("until"))
fun Att.toJson() = JSONObject().put("id", id).put("kind", kind).put("name", name).put("size", size).put("dur", dur).put("ocr", ocr)
fun attFrom(o: JSONObject) = Att(o.str("id"), o.str("kind"), o.str("name"), o.optLong("size"), o.optLong("dur"), o.str("ocr"))

fun Note.toJson() = JSONObject().put("id", id).put("kind", kind).put("title", title).put("body", body)
    .put("folder", folder ?: JSONObject.NULL).put("tags", JSONArray(tags)).put("color", color).put("pinned", pinned).put("fav", fav)
    .put("created", created).put("updated", updated).put("deleted", deleted).put("transcript", transcript)
    .put("tasks", JSONArray().also { a -> tasks.forEach { a.put(it.toJson()) } })
    .put("atts", JSONArray().also { a -> atts.forEach { a.put(it.toJson()) } })

fun noteFrom(o: JSONObject): Note {
    fun <T> arr(k: String, f: (JSONObject) -> T): List<T> = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { f(a.getJSONObject(it)) } } ?: emptyList()
    return Note(
        o.str("id"), o.str("kind", "note"), o.str("title"), o.str("body"), if (o.isNull("folder")) null else o.optString("folder"),
        o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        o.str("color"), o.optBoolean("pinned"), o.optBoolean("fav"), o.optLong("created"), o.optLong("updated"), o.optLong("deleted"),
        arr("tasks", ::taskFrom), arr("atts", ::attFrom), o.str("transcript"),
    )
}

fun Prefs.toJson() = JSONObject().put("theme", theme).put("accent", accent).put("font", font).put("layout", layout).put("icon", icon).put("aurora", aurora).put("sort", sort)
fun prefsFrom(o: JSONObject) = Prefs(o.str("theme", "dark"), o.optLong("accent", 0xFF8B7BFF), o.str("font", "sans"), o.str("layout", "grid"), o.str("icon", "aurora"), o.optBoolean("aurora", true), o.str("sort", "updated"))
