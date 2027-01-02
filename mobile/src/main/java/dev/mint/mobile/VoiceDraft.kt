package dev.mint.mobile

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

@Composable fun VoiceDraft(fill: (String) -> Unit) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
        Small("Local speech recognition unavailable. Type your draft instead.")
        return
    }
    var listening by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(Unit) { onDispose { recognizer?.destroy() } }
    fun start() {
        note = ""
        try {
            recognizer?.destroy()
            val speech = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = speech
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(n: Int, p: Bundle?) {}
                override fun onError(code: Int) {
                    listening = false
                    note = "Could not recognize locally. Check your offline speech language or type a draft."
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) { fill(text); note = "Review the words and amount before opening the editor." }
                    else note = "No speech detected."
                }
            })
            speech.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            )
            listening = true
        } catch (_: Exception) { listening = false; note = "Local speech recognition unavailable." }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else note = "Microphone access denied. Typed drafts still work."
    }
    MintOutlineButton(
        text = if (listening) "Cancel listening" else "Dictate draft on device",
        onClick = {
            if (listening) { recognizer?.cancel(); listening = false }
            else if (context.permitted(Manifest.permission.RECORD_AUDIO)) start()
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        },
        modifier = full
    )
    if (note.isNotEmpty()) Small(note)
}
