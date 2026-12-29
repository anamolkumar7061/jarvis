package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * On-device streaming speech recognition with Vosk (Apache-2.0). One native [Model] is kept loaded for the language
 * in use, and every command gets a fresh [Recognizer] so partial results stream while the user speaks. Vosk Hindi
 * writes Devanagari, Vosk English writes Latin; both are cleaned and parsed by the same command router.
 */
object VoskSpeech {
    private const val TAG = "VoskSpeech"
    private val lock = Any()
    private var loadedId: String? = null
    private var model: Model? = null

    @Volatile var lastError: String? = null
        private set

    init {
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
    }

    /** Loads the model for [language] ahead of the first command, so recognition starts without a pause. */
    fun preload(context: Context, language: String) {
        val info = VoskModels.forLanguage(language)
        if (!VoskModels.isInstalled(context, info)) return
        try {
            model(context, info)
        } catch (e: Throwable) { // native errors included: report, never crash
            Log.e(TAG, "preload failed", e)
            lastError = "Offline ${info.name} recognition couldn't start: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** A fresh streaming recognizer for one command, or null when the model is not installed or failed to load. */
    fun recognizer(context: Context, language: String): Recognizer? {
        val info = VoskModels.forLanguage(language)
        if (!VoskModels.isInstalled(context, info)) return null
        return try {
            Recognizer(model(context, info), VoiceInput.SAMPLE_RATE.toFloat()).also { lastError = null }
        } catch (e: Throwable) {
            Log.e(TAG, "recognizer failed", e)
            lastError = "Offline ${info.name} recognition couldn't start: ${e.message ?: e.javaClass.simpleName}"
            null
        }
    }

    private fun model(context: Context, info: VoskModelInfo): Model = synchronized(lock) {
        model?.let { if (loadedId == info.id) return it }
        runCatching { model?.close() }
        model = null
        loadedId = null
        Model(VoskModels.dir(context, info).absolutePath).also {
            model = it
            loadedId = info.id
        }
    }

    /** Frees the native model (memory pressure or service shutdown). It reloads on the next command. */
    fun unload() {
        synchronized(lock) {
            runCatching { model?.close() }
            model = null
            loadedId = null
        }
    }
}

/** Keeps Vosk model downloads running and reporting while the user moves between pages. */
object VoskDownloads {
    private val main = Handler(Looper.getMainLooper())
    private val progressPct = mutableMapOf<String, Int>()
    private val errors = mutableMapOf<String, String>()
    private val listeners = mutableSetOf<() -> Unit>()

    /** 0..100 while [id] is downloading, otherwise null. */
    fun progress(id: String): Int? = synchronized(this) { progressPct[id] }

    fun error(id: String): String? = synchronized(this) { errors[id] }

    fun isDownloading(id: String): Boolean = synchronized(this) { id in progressPct }

    fun listen(l: () -> Unit) { synchronized(this) { listeners += l } }

    fun unlisten(l: () -> Unit) { synchronized(this) { listeners -= l } }

    private fun changed() {
        val copy = synchronized(this) { listeners.toList() }
        main.post { copy.forEach { it() } }
    }

    /** Starts downloading and installing [info]. Returns false if it is already downloading. */
    fun start(context: Context, info: VoskModelInfo): Boolean {
        synchronized(this) {
            if (info.id in progressPct) return false
            progressPct[info.id] = 0
            errors.remove(info.id)
        }
        changed()
        val app = context.applicationContext
        Thread({
            var error: String? = null
            try {
                ModelDownloader.downloadVosk(app, info) { p ->
                    synchronized(this) { if (info.id in progressPct) progressPct[info.id] = p }
                    changed()
                }
                VoskSpeech.preload(app, info.id)
            } catch (e: Throwable) {
                Log.e("VoskDownloads", "download failed", e)
                error = e.message ?: e.javaClass.simpleName
            }
            synchronized(this) {
                progressPct.remove(info.id)
                if (error != null) errors[info.id] = error!! else errors.remove(info.id)
            }
            changed()
        }, "vosk-download-${info.id}").apply { isDaemon = true }.start()
        return true
    }
}
