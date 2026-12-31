package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.runtime.OfflineModels
import java.io.File

/**
 * One small Vosk speech-recognition model. The models are Apache-2.0, downloaded outside the APK, verified by MD5
 * and can be deleted from Settings at any time. Both stream words while the user is still speaking.
 */
data class VoskModelInfo(
    val id: String,
    val name: String,
    val folder: String,
    val url: String,
    val sizeBytes: Long,
    val md5: String,
    val license: String,
) {
    val sizeLabel: String get() = OfflineModels.formatSize(sizeBytes)
}

/** The offline streaming recognizers: Vosk small Hindi (primary) and Vosk small English. */
object VoskModels {
    val HINDI = VoskModelInfo(
        id = "hi",
        name = "Hindi",
        folder = "vosk-model-small-hi-0.22",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        sizeBytes = 44_458_845L,
        md5 = "80f1265262c9a8a515f2707498e1b485",
        license = "Apache-2.0",
    )

    val ENGLISH = VoskModelInfo(
        id = "en",
        name = "English",
        folder = "vosk-model-small-en-us-0.15",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        sizeBytes = 41_205_931L,
        md5 = "09ab50ccd62b674cbaa231b825f9c1cb",
        license = "Apache-2.0",
    )

    val all: List<VoskModelInfo> = listOf(HINDI, ENGLISH)

    /** Files that must exist inside an installed model (checked against the real archives). */
    val REQUIRED_FILES = listOf(
        "am/final.mdl", "conf/mfcc.conf", "conf/model.conf",
        "ivector/final.ie", "graph/Gr.fst", "graph/HCLr.fst",
    )

    fun forLanguage(language: String): VoskModelInfo = if (language == "hi") HINDI else ENGLISH

    fun byId(id: String?): VoskModelInfo? = all.firstOrNull { it.id == id }

    /** Model directory inside filesDir/vosk. The archive's top-level folder is stripped when unpacking. */
    fun dir(context: Context, info: VoskModelInfo): File = File(File(context.filesDir, "vosk"), info.id)

    fun isInstalled(context: Context, info: VoskModelInfo): Boolean {
        val dir = dir(context, info)
        return REQUIRED_FILES.all { File(dir, it).isFile }
    }

    /** Deletes an installed model. Returns true when it is gone afterwards. */
    fun delete(context: Context, info: VoskModelInfo): Boolean {
        val dir = dir(context, info)
        if (dir.exists()) dir.deleteRecursively()
        return !dir.exists()
    }
}

private val VOSK_TEXT = Regex("\"(?:text|partial)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

/**
 * Extracts the recognised text from Vosk's JSON results:
 * `{"text" : "open youtube"}` or `{"partial" : "open you"}`. Pure, so unit-testable without the native library.
 */
fun parseVoskText(json: String): String {
    val match = VOSK_TEXT.find(json) ?: return ""
    return unescapeVoskText(match.groupValues[1]).replace(Regex("\\s+"), " ").trim()
}

/** Reverses JSON string escaping (\" \\ \/ \n \t \uXXXX) in a Vosk result. */
internal fun unescapeVoskText(value: String): String {
    if ('\\' !in value) return value
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c != '\\' || i + 1 >= value.length) { out.append(c); i++; continue }
        when (val next = value[i + 1]) {
            '"', '\\', '/' -> { out.append(next); i += 2 }
            'n' -> { out.append('\n'); i += 2 }
            'r' -> { out.append('\r'); i += 2 }
            't' -> { out.append('\t'); i += 2 }
            'b' -> { out.append('\b'); i += 2 }
            'f' -> { out.append('\u000C'); i += 2 }
            'u' -> {
                val hex = value.substring(i + 2, minOf(i + 6, value.length))
                val code = hex.toIntOrNull(16)
                if (code != null && hex.length == 4) { out.append(code.toChar()); i += 6 }
                else { out.append(next); i += 2 }
            }
            else -> { out.append(next); i += 2 }
        }
    }
    return out.toString()
}
