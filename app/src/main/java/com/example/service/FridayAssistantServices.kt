package com.example.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.example.MainActivity

/**
 * Registers FRIDAY as a native Android Default Digital Assistant (Settings -> Default apps -> Digital assistant).
 * Long-pressing the power/home button or swiping from the corner wakes Friday immediately.
 */
class FridayVoiceInteractionService : VoiceInteractionService()

class FridayVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return FridayVoiceInteractionSession(this)
    }
}

class FridayVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launch = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WAKE_FRIDAY
            putExtra(MainActivity.EXTRA_AUTO_LISTEN, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(launch) }
        hide()
    }
}

/**
 * Companion RecognitionService required by Android's VoiceInteractionService metadata contract.
 */
class FridayRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_NO_MATCH) }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
