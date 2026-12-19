package com.chandra.notiq.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import com.chandra.notiq.ui.theme.NColors

/**
 * Live markdown styling: the stored text is plain markdown, the editor only *styles* it
 * (offset mapping is identity), so cursor, selection and undo behave exactly like normal text.
 */
class MdTransform(private val c: NColors) : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(styleMd(text.text, c), OffsetMapping.Identity)
}

private val bold = Regex("\\*\\*(.+?)\\*\\*")
private val ital = Regex("(?<![*\\w])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![*\\w])")
private val strike = Regex("~~(.+?)~~")
private val code = Regex("`(.+?)`")
private val listRe = Regex("^(\\s*)([-*] |\\d+\\. )")

fun styleMd(src: String, c: NColors): AnnotatedString = buildAnnotatedString {
    append(src)
    val dim = SpanStyle(color = c.tx3)
    var pos = 0
    for (line in src.split("\n")) {
        val s = pos
        val e = pos + line.length
        pos = e + 1
        when {
            line.startsWith("### ") -> { addStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 1.1.em), s, e); addStyle(dim, s, s + 4) }
            line.startsWith("## ") -> { addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.3.em), s, e); addStyle(dim, s, s + 3) }
            line.startsWith("# ") -> { addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.6.em), s, e); addStyle(dim, s, s + 2) }
            line.startsWith("> ") -> { addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = c.tx2), s, e); addStyle(SpanStyle(color = c.accent), s, s + 2) }
            line == "---" -> addStyle(dim, s, e)
            else -> listRe.find(line)?.let { addStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.Bold), s + it.range.first, s + it.range.last + 1) }
        }
        fun mark(r: Regex, w: Int, st: SpanStyle) = r.findAll(line).forEach {
            val a = s + it.range.first; val b = s + it.range.last + 1
            addStyle(st, a + w, b - w); addStyle(dim, a, a + w); addStyle(dim, b - w, b)
        }
        mark(bold, 2, SpanStyle(fontWeight = FontWeight.Bold))
        mark(ital, 1, SpanStyle(fontStyle = FontStyle.Italic))
        mark(strike, 2, SpanStyle(textDecoration = TextDecoration.LineThrough))
        mark(code, 1, SpanStyle(fontFamily = FontFamily.Monospace, background = c.s2, color = c.accent))
    }
}

// ---------------- toolbar actions ----------------
private fun TextFieldValue.lineBounds(): Pair<Int, Int> {
    val i = selection.min.coerceIn(0, text.length)
    val s = text.lastIndexOf('\n', i - 1).let { if (it < 0) 0 else it + 1 }
    val e = text.indexOf('\n', i).let { if (it < 0) text.length else it }
    return s to e
}

/** Wrap selection in [m] (toggles when already wrapped; inserts a pair at the cursor when nothing is selected). */
fun TextFieldValue.wrap(m: String): TextFieldValue {
    val a = selection.min; val b = selection.max
    if (a >= m.length && b + m.length <= text.length && text.substring(a - m.length, a) == m && text.substring(b, b + m.length) == m)
        return copy(text = text.removeRange(b, b + m.length).removeRange(a - m.length, a), selection = TextRange(a - m.length, b - m.length))
    val t = text.substring(0, a) + m + text.substring(a, b) + m + text.substring(b)
    return copy(text = t, selection = if (a == b) TextRange(a + m.length) else TextRange(a + m.length, b + m.length))
}

/** Toggle a line prefix such as "## " or "- " on the current line. */
fun TextFieldValue.linePrefix(prefix: String): TextFieldValue {
    val (s, e) = lineBounds()
    val line = text.substring(s, e)
    val strip = Regex("^(#{1,3} |[-*] |\\d+\\. |> )").find(line)?.value ?: ""
    val had = line.startsWith(prefix)
    val body = line.removePrefix(strip)
    val newLine = if (had) body else prefix + body
    val delta = newLine.length - line.length
    return copy(text = text.substring(0, s) + newLine + text.substring(e), selection = TextRange((selection.min + delta).coerceAtLeast(s)))
}

fun TextFieldValue.insertAtCursor(s: String): TextFieldValue {
    val a = selection.min; val b = selection.max
    return copy(text = text.substring(0, a) + s + text.substring(b), selection = TextRange(a + s.length))
}

/** Continue "- " / "1. " lists when Enter is pressed; end the list on an empty item. */
fun autoContinue(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if (new.text.length != old.text.length + 1 || !new.selection.collapsed) return new
    val i = new.selection.start
    if (i < 1 || new.text[i - 1] != '\n') return new
    val prevStart = new.text.lastIndexOf('\n', i - 2).let { if (it < 0) 0 else it + 1 }
    val prev = new.text.substring(prevStart, i - 1)
    val m = listRe.find(prev) ?: return new
    val content = prev.substring(m.range.last + 1)
    if (content.isBlank()) {
        val t = new.text.substring(0, prevStart) + new.text.substring(i)
        return new.copy(text = t, selection = TextRange(prevStart))
    }
    val marker = m.groupValues[2]
    val next = m.groupValues[1] + (if (marker.first().isDigit()) "${marker.dropLast(2).toInt() + 1}. " else marker)
    return new.copy(text = new.text.substring(0, i) + next + new.text.substring(i), selection = TextRange(i + next.length))
}
