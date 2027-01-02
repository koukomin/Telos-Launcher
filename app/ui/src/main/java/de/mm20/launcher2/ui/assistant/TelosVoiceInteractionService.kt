package de.mm20.launcher2.ui.assistant

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Makes Telos eligible for ROLE_ASSISTANT so long-press Home (or the OEM assist gesture)
 * reaches the assistant chooser instead of a single hard-wired assistant. Telos itself does
 * not pretend to be a voice assistant: the session immediately opens the chooser, where the
 * user picks ChatGPT/Claude/Gemini/… (unfreezing it first if needed).
 *
 * Honest limit: some OEMs do not route the Home gesture to the default assistant at all, or
 * reserve it for their own assistant. The QS tile, app shortcut and ACTION_ASSIST entry are
 * the fallbacks for those devices.
 */
class TelosVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // Nothing to warm up: the chooser is an activity, detection runs on open.
    }
}

class TelosVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        TelosVoiceInteractionSession(this)
}

class TelosVoiceInteractionSession(context: android.content.Context) :
    VoiceInteractionSession(context) {

    // The Bundle/Structure/Content overload exists since API 23 and is what the system
    // calls on every version Telos supports (minSdk 26); the AssistState overload is API 34+.
    @Deprecated("Deprecated in API 34; kept for OEM assist routing on supported versions")
    override fun onHandleAssist(
        data: Bundle?,
        structure: android.app.assist.AssistStructure?,
        content: android.app.assist.AssistContent?,
    ) {
        @Suppress("DEPRECATION")
        super.onHandleAssist(data, structure, content)
        // onShow owns launch. Assist data can arrive later or more than once.
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        openChooser(null)
    }

    private fun openChooser(assistIntent: Intent?) {
        val intent = AssistantChooserActivity.intent(context)
        // Forward only text the system already handed to the assist session; the chooser
        // still asks for explicit consent before passing it to the chosen assistant.
        assistIntent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let {
            intent.putExtra(Intent.EXTRA_TEXT, it)
        }
        runCatching { context.startActivity(intent) }
        hide()
    }
}

/**
 * Android requires a recognition service in the voice-interaction XML for ROLE_ASSISTANT
 * eligibility. Telos has no speech-recognition engine of its own to offer other apps, so this
 * fails honestly with ERROR_CLIENT instead of faking results; the chosen assistant does its
 * own voice input once launched.
 */
class TelosRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_CLIENT) }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_CLIENT) }
    }
}
