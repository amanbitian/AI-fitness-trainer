package com.fitnesstrainer.app

import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal class CueSpacing {
    private var last = Long.MIN_VALUE / 2
    private val perMessage = mutableMapOf<String, Long>()

    fun allow(text: String, now: Long, urgent: Boolean = false): Boolean {
        val prior = perMessage[text]
        if (prior != null && now - prior < 12_000) return false
        if (!urgent && now - last < 4_000) return false
        last = now
        perMessage[text] = now
        return true
    }
}

internal class OfflineSpeech {
    var engine: TextToSpeech? = null
    var ready by mutableStateOf(false)
    private val spacing = CueSpacing()

    fun say(text: String, urgent: Boolean = false) {
        val speaker = engine ?: return
        if (!ready || speaker.voice?.isNetworkConnectionRequired != false) return
        val now = SystemClock.elapsedRealtime()
        if (spacing.allow(text, now, urgent)) {
            speaker.speak(text, TextToSpeech.QUEUE_FLUSH, null, "fitness-cue-$now")
        }
    }

    fun stop() { engine?.stop() }
}

@Composable
internal fun rememberOfflineSpeech(enabled: Boolean): OfflineSpeech {
    val context = LocalContext.current
    val speech = remember(enabled) { OfflineSpeech() }
    DisposableEffect(enabled, context) {
        var active = true
        if (enabled) {
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            speech.engine = TextToSpeech(context.applicationContext) { result ->
                main.post {
                    val engine = speech.engine
                    if (active && result == TextToSpeech.SUCCESS && engine != null) {
                        val voice = engine.voices.orEmpty().asSequence()
                            .filter {
                                it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                                    !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                            }
                            .maxByOrNull { it.quality }
                        speech.ready = voice != null && engine.setVoice(voice) == TextToSpeech.SUCCESS
                    }
                }
            }
        }
        onDispose {
            active = false
            speech.engine?.stop()
            speech.engine?.shutdown()
            speech.engine = null
        }
    }
    return speech
}

