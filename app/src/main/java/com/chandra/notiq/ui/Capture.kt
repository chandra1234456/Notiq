package com.chandra.notiq.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.chandra.notiq.data.*
import com.chandra.notiq.ui.theme.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume

/** On-device OCR (ML Kit, bundled model). Returns null when recognition isn't available. */
suspend fun runOcr(file: File): String? = withContext(Dispatchers.Default) {
    val bmp = runCatching { decodeScaled(file, 2400) }.getOrNull() ?: return@withContext null
    runCatching {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        suspendCancellableCoroutine<String?> { c ->
            rec.process(InputImage.fromBitmap(bmp, 0)).addOnSuccessListener { c.resume(it.text.trim()) }.addOnFailureListener { c.resume(null) }
        }
    }.getOrNull()
}

fun decodeScaled(file: File, max: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, o)
    var s = 1; while (o.outWidth / (s * 2) >= max || o.outHeight / (s * 2) >= max) s *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
}

private fun stamp() = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date())

// ======================================================= VOICE
@Composable
fun RecorderSheet(store: NotiqStore, noteId: String?, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val n = N; val ctx = LocalContext.current
    val attId = remember { uid() }
    var stage by remember { mutableStateOf("idle") }
    var transcript by remember { mutableStateOf("") }
    var interim by remember { mutableStateOf("") }
    var elapsed by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    val amps = remember { mutableStateListOf<Float>() }
    val hold = remember { object { var rec: MediaRecorder? = null; var sr: SpeechRecognizer? = null; var t0 = 0L; var saved = false; var active = false } }

    fun stopRecorder() {
        hold.active = false
        runCatching { hold.rec?.stop() }; runCatching { hold.rec?.release() }; hold.rec = null
        runCatching { hold.sr?.destroy() }; hold.sr = null
    }
    DisposableEffect(Unit) { onDispose { if (hold.rec != null) stopRecorder(); if (!hold.saved) store.attFile(attId).delete() } }

    fun listen() {
        val sr = hold.sr ?: return
        sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }
    fun startSpeech() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return
        runCatching {
            val sr = SpeechRecognizer.createSpeechRecognizer(ctx); hold.sr = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) { r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { transcript += "$it " }; interim = ""; if (hold.active) listen() }
                override fun onPartialResults(r: Bundle?) { interim = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "" }
                override fun onError(e: Int) { if (hold.active && e != SpeechRecognizer.ERROR_CLIENT && e != SpeechRecognizer.ERROR_RECOGNIZER_BUSY && e != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) listen() }
                override fun onReadyForSpeech(p: Bundle?) {}; override fun onBeginningOfSpeech() {}; override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}; override fun onEndOfSpeech() {}; override fun onEvent(t: Int, p: Bundle?) {}
            })
            listen()
        }
    }
    fun start() {
        runCatching {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000); r.setAudioSamplingRate(44_100); r.setOutputFile(store.attFile(attId).path); r.prepare(); r.start()
            hold.rec = r; hold.t0 = System.currentTimeMillis(); hold.active = true; stage = "rec"; startSpeech()
        }.onFailure { store.say("Couldn’t start recording") }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() else store.say("Microphone permission is needed") }
    fun begin() { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start() else perm.launch(Manifest.permission.RECORD_AUDIO) }

    LaunchedEffect(stage) { while (stage == "rec") { elapsed = (System.currentTimeMillis() - hold.t0) / 1000; amps.add(((hold.rec?.maxAmplitude ?: 0) / 20000f).coerceIn(0f, 1f)); if (amps.size > 48) amps.removeAt(0); delay(80) } }

    Sheet(onDismiss, tall = true) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            when (stage) {
                "idle" -> {
                    T("Voice note", 18.sp, weight = FontWeight.Bold); T("Record audio and keep a searchable transcript.", 14.sp, n.tx2, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(24.dp)); BigMic(false) { begin() }
                    Text2("Tap to start. Live transcription depends on your device’s speech service; you can always type or edit the transcript afterwards.")
                }
                "rec" -> {
                    T("Recording…", 18.sp, weight = FontWeight.Bold)
                    T(fmtDur(elapsed), 44.sp, weight = FontWeight.Light, modifier = Modifier.padding(vertical = 6.dp))
                    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                        val w = size.width / 48f
                        amps.forEachIndexed { i, a -> val h = maxOf(4.dp.toPx(), a * size.height); drawRoundRect(n.accent, Offset(i * w + 1.dp.toPx(), (size.height - h) / 2), Size(w * .7f, h), CornerRadius(3.dp.toPx())) }
                    }
                    Spacer(Modifier.height(12.dp))
                    BigMic(true) { dur = elapsed; stopRecorder(); stage = "review"; transcript += interim; interim = "" }
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 88.dp).clip(RoundedCornerShape(16.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(16.dp)).padding(14.dp)) {
                        if (transcript.isEmpty() && interim.isEmpty()) T("Listening…", 14.sp, n.tx3) else Text(androidx.compose.ui.text.buildAnnotatedString { append(transcript); pushStyle(androidx.compose.ui.text.SpanStyle(color = n.tx3)); append(interim) }, color = n.tx2, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                }
                else -> {
                    T("Review recording", 18.sp, weight = FontWeight.Bold, modifier = Modifier.align(Alignment.Start))
                    Spacer(Modifier.height(8.dp)); T("Saved ${fmtDur(dur)} of audio", 14.sp, n.tx2, modifier = Modifier.align(Alignment.Start))
                    SectionLabel("Transcript (optional — type or edit)", Modifier.fillMaxWidth())
                    androidx.compose.foundation.text.BasicTextField(transcript.trim(), { transcript = it }, textStyle = androidx.compose.ui.text.TextStyle(color = n.tx, fontSize = 14.sp, lineHeight = 21.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(n.accent),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp).clip(RoundedCornerShape(14.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(14.dp)).padding(12.dp))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Btn("Discard", big = true, modifier = Modifier.weight(1f)) { onDismiss() }
                        Btn("Save note", "check", primary = true, big = true, modifier = Modifier.weight(2f)) {
                            hold.saved = true
                            val att = Att(attId, "audio", "Recording " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()), store.attFile(attId).length(), dur)
                            val tr = transcript.trim()
                            if (noteId != null) { store.edit(noteId) { it.copy(atts = it.atts + att, transcript = if (it.transcript.isBlank()) tr else it.transcript + "\n\n" + tr) }; store.say("Voice note saved") }
                            else { val nn = store.create("voice") { it.copy(title = "Voice note · ${stamp()}", tags = listOf("voice"), atts = listOf(att), transcript = tr) }; onOpen(nn.id) }
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Text2(s: String) = T(s, 12.5.sp, N.tx3, modifier = Modifier.padding(top = 14.dp, start = 8.dp, end = 8.dp), lineHeight = 18.sp)

@Composable
private fun BigMic(rec: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(92.dp).clip(CircleShape).background(if (rec) androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFFF4F6D), Color(0xFFFF8A4D))) else N.grad).tap(onClick), Alignment.Center) {
        NIcon(if (rec) "stop" else "mic", 36.dp, tint = Color.White)
    }
}

// ======================================================= SCAN
private fun matrixFor(mode: String): android.graphics.ColorMatrix {
    fun contrast(c: Float, b: Float): android.graphics.ColorMatrix { val t = (-.5f * c + .5f + b) * 255f; return android.graphics.ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)) }
    val m = android.graphics.ColorMatrix()
    when (mode) {
        "doc" -> { m.setSaturation(0f); m.postConcat(contrast(1.9f, .15f)) }
        "bw" -> { m.setSaturation(0f); m.postConcat(contrast(1.4f, 0f)) }
        "boost" -> { m.setSaturation(1.2f); m.postConcat(contrast(1.25f, .05f)) }
    }
    return m
}

@Composable
fun ScanSheet(store: NotiqStore, noteId: String?, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val n = N; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var mode by remember { mutableStateOf("doc") }
    var ocr by remember { mutableStateOf(true) }
    val camFile = remember { File(ctx.cacheDir, "camera").apply { mkdirs() }.resolve("scan_${uid()}.jpg") }
    val camUri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", camFile) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) bmp = decodeScaled(camFile, 1800) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { u -> scope.launch { bmp = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(u)?.use { s -> val f = File(ctx.cacheDir, "camera/pick.jpg"); f.outputStream().use { o -> s.copyTo(o) }; decodeScaled(f, 1800) } } } } }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val target = noteId ?: store.create("scan") { it.copy(title = "Documents · ${SimpleDateFormat("MMM d", Locale.getDefault()).format(Date())}", tags = listOf("scan")) }.id
            uris.forEach { store.importUri(target, it) }; if (noteId == null) onOpen(target) else store.say("Attached"); onDismiss()
        }
    }

    Sheet(onDismiss, tall = true) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            val b = bmp
            if (b == null) {
                T("Scan & capture", 18.sp, weight = FontWeight.Bold)
                T("Handwritten notes, receipts, whiteboards — clean them up and pull out the text with OCR.", 14.sp, n.tx2, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp), lineHeight = 20.sp)
                Btn("Take a photo", "camera", primary = true, big = true, modifier = Modifier.fillMaxWidth()) { take.launch(camUri) }
                Spacer(Modifier.height(10.dp))
                Btn("Choose from gallery", "image", big = true, modifier = Modifier.fillMaxWidth()) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                Spacer(Modifier.height(10.dp))
                Btn("Attach PDF / document", "file", big = true, modifier = Modifier.fillMaxWidth()) { docs.launch(arrayOf("application/pdf", "image/*", "text/*", "application/*")) }
            } else {
                T("Clean up scan", 18.sp, weight = FontWeight.Bold); Spacer(Modifier.height(12.dp))
                Image(b.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.FillWidth, colorFilter = ColorFilter.colorMatrix(ColorMatrix(matrixFor(mode).array)))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("orig" to "Original", "doc" to "Document", "boost" to "Boost", "bw" to "B&W").forEach { (k, l) -> Chip(l, mode == k) { mode = k } } }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { NIcon("ocr"); T("Extract text (OCR)") }
                    Switch(ocr, { ocr = it }, colors = SwitchDefaults.colors(checkedTrackColor = n.accent))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Retake", big = true, modifier = Modifier.weight(1f)) { bmp = null }
                    Btn("Save", "check", primary = true, big = true, modifier = Modifier.weight(2f)) {
                        val id = uid(); val out = store.attFile(id)
                        val res = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
                        AndroidCanvas(res).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrixFor(mode)) })
                        out.outputStream().use { res.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                        val att = Att(id, "image", "Scan ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}.jpg", out.length())
                        val target = if (noteId != null) { store.edit(noteId) { it.copy(atts = it.atts + att) }; noteId }
                        else store.create("scan") { it.copy(title = "Scan · ${stamp()}", tags = listOf("scan"), atts = listOf(att)) }.also { onOpen(it.id) }.id
                        store.say("Scan saved")
                        if (ocr) store.viewModelScope.launch {
                            val text = runOcr(out)
                            if (text == null) store.say("Text recognition is unavailable on this device") else { store.setOcr(target, id, text); store.say(if (text.isBlank()) "No text found in image" else "Text extracted ✨") }
                        }
                        onDismiss()
                    }
                }
            }
        }
    }
}
