package com.jarvis.assistant.runtime

import java.util.Locale

/** One download source for an offline model. Every source is the same model, possibly repackaged by another publisher. */
data class ModelSource(val url: String, val sizeBytes: Long, val sha256: String)

/**
 * An on-device language model shipped outside the APK. The APK carries only the llama-server runtime; the weights are
 * downloaded on the user's phone, verified against [ModelSource.sha256] and can be deleted again at any time.
 */
data class OfflineModel(
    val id: String,
    val name: String,
    /** File name inside filesDir/models. */
    val fileName: String,
    val parameterCount: String,
    val quantization: String,
    val license: String,
    val minRamGb: Int,
    val recommendedRamGb: Int,
    /** Prompt context size passed to llama-server. Smaller on the weak-phone model to leave room for the system. */
    val contextSize: Int,
    val summary: String,
    val sources: List<ModelSource>,
) {
    val sizeBytes: Long get() = sources.first().sizeBytes
    val downloadSizeLabel: String get() = OfflineModels.formatSize(sizeBytes)
    val ramRequirementLabel: String get() = "$minRamGb GB RAM minimum, $recommendedRamGb GB recommended"
}

/**
 * The offline models Jarvis supports. Links, sizes, SHA-256 checksums and licenses were checked against the public
 * Hugging Face repositories (unsloth/Qwen3.5-*-GGUF and lmstudio-community/Qwen3.5-*-GGUF, both Apache-2.0).
 */
object OfflineModels {
    val QWEN_35_2B = OfflineModel(
        id = "qwen3.5-2b",
        name = "Qwen3.5-2B",
        fileName = "Qwen3.5-2B-Q4_K_M.gguf",
        parameterCount = "2B",
        quantization = "Q4_K_M",
        license = "Apache-2.0",
        minRamGb = 6,
        recommendedRamGb = 8,
        contextSize = 4096,
        summary = "Best understanding for normal phones. Handles Hindi, Hinglish and multi-step commands well.",
        sources = listOf(
            ModelSource(
                url = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf",
                sizeBytes = 1_280_835_840L,
                sha256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
            ),
            ModelSource(
                url = "https://huggingface.co/lmstudio-community/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf",
                sizeBytes = 1_270_808_032L,
                sha256 = "0bfe35afc9f05b7fac3fa04925e051ac7939a42a8a17ea11afc99701bea826cc",
            ),
        ),
    )

    val QWEN_35_08B = OfflineModel(
        id = "qwen3.5-0.8b",
        name = "Qwen3.5-0.8B",
        fileName = "Qwen3.5-0.8B-Q4_K_M.gguf",
        parameterCount = "0.8B",
        quantization = "Q4_K_M",
        license = "Apache-2.0",
        minRamGb = 3,
        recommendedRamGb = 4,
        contextSize = 2048,
        summary = "Lighter and faster for phones with 4 GB RAM or less. Good for simple chat and Hindi commands.",
        sources = listOf(
            ModelSource(
                url = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
                sizeBytes = 532_517_120L,
                sha256 = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517",
            ),
            ModelSource(
                url = "https://huggingface.co/lmstudio-community/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
                sizeBytes = 527_502_816L,
                sha256 = "f5b14da98939b60bbe1019a964eba656407e1e0b64f1fe3003ff6d650e93bfec",
            ),
        ),
    )

    /** Recommended first: Qwen3.5-2B for normal phones, Qwen3.5-0.8B for weaker ones. */
    val all: List<OfflineModel> = listOf(QWEN_35_2B, QWEN_35_08B)

    val DEFAULT_ID: String get() = QWEN_35_2B.id

    fun byId(id: String?): OfflineModel = all.firstOrNull { it.id == id } ?: QWEN_35_2B

    /** Below roughly 6.5 GB total memory a phone is treated as weak ("4 GB" phones report a little less than 4 GB). */
    const val WEAK_PHONE_RAM_BYTES = 6_500_000_000L

    /** Picks the model that fits this phone. An unknown RAM size (0) gets the full model. */
    fun recommended(totalRamBytes: Long, lowRamDevice: Boolean): OfflineModel =
        if (lowRamDevice || totalRamBytes in 1 until WEAK_PHONE_RAM_BYTES) QWEN_35_08B else QWEN_35_2B

    /** Whether the phone has enough memory for [model]. Unknown RAM is treated as enough. */
    fun fits(model: OfflineModel, totalRamBytes: Long, lowRamDevice: Boolean): Boolean =
        totalRamBytes <= 0 || totalRamBytes >= model.minRamGb * 1_000_000_000L

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
        else -> "${bytes / 1000} KB"
    }

    fun formatRam(totalRamBytes: Long): String =
        if (totalRamBytes <= 0) "unknown" else String.format(Locale.US, "%.1f GB", totalRamBytes / 1_000_000_000.0)
}
