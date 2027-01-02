package com.jarvis.assistant.runtime

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File
import java.util.Locale

enum class LocalModelTier(val label: String) {
    LOW_RESOURCE("Low Resource"),
    BALANCED("Balanced"),
    ADVANCED("Advanced"),
}

enum class ModelSupportStatus(val label: String) {
    SUPPORTED_GGUF("Direct GGUF"),
    EXPERIMENTAL("Experimental"),
    LICENSE_GATED("License Gated"),
    REQUIRES_CONVERSION("Needs Conversion"),
}

enum class RatingLevel(val label: String) {
    BASIC("Basic"),
    GOOD("Good"),
    STRONG("Strong"),
    LIMITED("Limited"),
}

enum class ModelCategory(val label: String) {
    LIGHTWEIGHT("Lightweight"),
    BALANCED("Balanced"),
    ADVANCED("Advanced"),
    HINDI_MULTILINGUAL("Hindi & Multilingual"),
    CODING("Coding"),
    REASONING("Reasoning"),
    GENERAL_ASSISTANT("General Assistant"),
    EXPERIMENTAL("Experimental"),
}

enum class CompatibilityLevel(val label: String) {
    RECOMMENDED("Recommended"),
    COMPATIBLE("Compatible"),
    LIMITED_PERFORMANCE("Limited Performance"),
    NOT_RECOMMENDED("Not Recommended"),
    UNSUPPORTED("Unsupported"),
}

data class LocalModelCandidate(
    val id: String,
    val name: String,
    val family: String,
    val paramsLabel: String,
    val repoUrl: String,
    val license: String,
    val format: String,
    val quantization: String,
    val downloadSizeMb: Int,
    val estimatedRamMb: Int,
    val contextLength: Int,
    val hindiRating: RatingLevel,
    val toolCallingRating: RatingLevel,
    val acceleratorNotes: String,
    val tier: LocalModelTier,
    val status: ModelSupportStatus,
    val downloadUrl: String?,
    val fileName: String,
    val summary: String,
    val compatibilityWarning: String? = null,
    val expectedSha256: String? = null,
    val lastVerifiedDate: String = "Catalog metadata reviewed; verify on device",
) {
    val developer: String
        get() = when {
            family.startsWith("Qwen") -> "Alibaba Cloud (Qwen)"
            family.startsWith("Llama") -> "Meta"
            family.startsWith("Gemma") -> "Google"
            family.startsWith("SmolLM") -> "Hugging Face"
            family.startsWith("TinyLlama") -> "TinyLlama Team"
            family.startsWith("Phi") -> "Microsoft"
            family.startsWith("StableLM") -> "Stability AI"
            family.startsWith("Granite") -> "IBM"
            family.startsWith("OpenELM") -> "Apple"
            family.startsWith("MobileLLM") -> "Meta Research"
            family.startsWith("DeepSeek") -> "DeepSeek"
            family.startsWith("Sarvam") -> "Sarvam AI (India)"
            family.startsWith("Airavata") -> "AI4Bharat (IIT Madras)"
            else -> "Community / Open Source"
        }

    val storageRequiredMb: Int
        get() = downloadSizeMb + 250

    val supportedLanguages: String
        get() = when (hindiRating) {
            RatingLevel.STRONG -> "Multilingual (Strong Hindi & English)"
            RatingLevel.GOOD -> "Multilingual (Good Hindi & English)"
            RatingLevel.BASIC -> "English & Basic Hindi"
            RatingLevel.LIMITED -> "English-first (Limited Hindi)"
        }

    /** Honest on-device CPU speed tier estimate for mid-range 6–8 GB RAM Android phones. */
    val speedLabel: String
        get() = when {
            downloadSizeMb <= 480 -> "Ultra Fast"
            downloadSizeMb <= 1150 -> "Fast"
            downloadSizeMb <= 2100 -> "Balanced"
            downloadSizeMb <= 3000 -> "Slow"
            else -> "Heavy"
        }

    /** Typical CPU tokens/sec band (actual speed depends on SoC & free RAM). */
    val tokPerSecEstimate: String
        get() = when {
            downloadSizeMb <= 480 -> "~22–40 tok/s"
            downloadSizeMb <= 900 -> "~12–22 tok/s"
            downloadSizeMb <= 1500 -> "~8–15 tok/s"
            downloadSizeMb <= 2200 -> "~5–10 tok/s"
            downloadSizeMb <= 3000 -> "~3–6 tok/s"
            else -> "~1.5–3.5 tok/s"
        }

    val categories: Set<ModelCategory>
        get() = buildSet {
            when (tier) {
                LocalModelTier.LOW_RESOURCE -> add(ModelCategory.LIGHTWEIGHT)
                LocalModelTier.BALANCED -> add(ModelCategory.BALANCED)
                LocalModelTier.ADVANCED -> add(ModelCategory.ADVANCED)
            }
            if (hindiRating == RatingLevel.GOOD || hindiRating == RatingLevel.STRONG) add(ModelCategory.HINDI_MULTILINGUAL)
            if (id.contains("deepseek") || id.contains("qwen3") || id.contains("phi")) add(ModelCategory.REASONING)
            if (id.contains("qwen2.5-3b") || id.contains("qwen3-4b") || id.contains("phi-3.5") || id.contains("granite-3.1-2b")) add(ModelCategory.CODING)
            if (status == ModelSupportStatus.EXPERIMENTAL || status == ModelSupportStatus.REQUIRES_CONVERSION) add(ModelCategory.EXPERIMENTAL)
            else add(ModelCategory.GENERAL_ASSISTANT)
        }

    fun fileIn(baseDir: File): File = File(baseDir, fileName)
    fun isDownloaded(baseDir: File): Boolean {
        val f = fileIn(baseDir)
        val marker = File(f.path + ".ok")
        return f.isFile && marker.isFile && marker.readText().trim() == "${f.length()}" && GgufDownloader.hasGgufHeader(f)
    }
}

data class CompatibilityReport(
    val canRunComfortably: Boolean,
    val warning: String?,
    val level: CompatibilityLevel = if (canRunComfortably) CompatibilityLevel.COMPATIBLE else CompatibilityLevel.LIMITED_PERFORMANCE,
)

/**
 * Honest evaluation catalog of all 20 offline AI model candidates for Jarvis (v0.6.0).
 * Never auto-downloads all models; only marks direct un-gated GGUF files as one-tap downloadable,
 * and clearly flags license-gated or conversion-required models with their official Hugging Face repo.
 */
object LocalModelCatalog {

    const val PREFS_NAME = "jarvis_local_models_v06"
    const val KEY_ACTIVE_MODEL_ID = "active_local_model_id"

    fun modelsDir(context: Context): File = File(context.filesDir, "local_models").apply { mkdirs() }

    fun getActiveModelId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_ACTIVE_MODEL_ID, null)

    fun setActiveModelId(context: Context, modelId: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            if (modelId.isNullOrBlank()) remove(KEY_ACTIVE_MODEL_ID) else putString(KEY_ACTIVE_MODEL_ID, modelId)
        }.apply()
    }

    fun deviceTotalRamMb(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024L * 1024L)
    }

    fun freeStorageMb(context: Context): Long = modelsDir(context).usableSpace / (1024L * 1024L)

    fun totalDownloadedBytes(context: Context): Long =
        modelsDir(context).listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".ok") }
            ?.sumOf { it.length() } ?: 0L

    fun recommendTier(totalRamMb: Long): LocalModelTier = when {
        totalRamMb >= 10_000L -> LocalModelTier.ADVANCED
        totalRamMb >= 5_500L -> LocalModelTier.BALANCED
        else -> LocalModelTier.LOW_RESOURCE
    }

    fun isSnapdragon4Gen2Class(): Boolean {
        val hw = "${Build.HARDWARE} ${Build.BOARD} ${Build.MODEL}".lowercase(Locale.US)
        return hw.contains("parrot") || hw.contains("sm4450") || hw.contains("4 gen 2") || hw.contains("4gen2")
    }

    fun checkDeviceCompatibility(
        model: LocalModelCandidate,
        totalRamMb: Long,
        freeStorageMb: Long,
    ): CompatibilityReport {
        val warnings = mutableListOf<String>()
        var unsupported = false
        var severeRam = false
        var lowStorage = false
        if (model.status == ModelSupportStatus.REQUIRES_CONVERSION) {
            warnings += "Requires manual GGUF conversion before on-device use."
            unsupported = true
        } else if (model.status == ModelSupportStatus.LICENSE_GATED) {
            warnings += "Accept official license on Hugging Face before manual import."
        }
        if (totalRamMb > 0L) {
            val safeBudgetMb = (totalRamMb * 0.45).toLong()
            if (model.estimatedRamMb > totalRamMb * 0.70) {
                severeRam = true
                warnings += "Very high RAM risk: needs ~${model.estimatedRamMb} MB (device has ${totalRamMb} MB total)."
            } else if (model.estimatedRamMb > safeBudgetMb) {
                warnings += "Tight RAM: needs ~${model.estimatedRamMb} MB (safe budget ~${safeBudgetMb} MB of ${totalRamMb} MB total)."
            }
        }
        if (model.tier == LocalModelTier.ADVANCED && (totalRamMb in 1L..8_500L || isSnapdragon4Gen2Class())) {
            warnings += "May run slowly or trigger OOM on Snapdragon 4 Gen 2 / ≤8 GB RAM devices."
        }
        if (freeStorageMb > 0L && freeStorageMb < model.storageRequiredMb.toLong()) {
            lowStorage = true
            warnings += "Low storage: needs ~${model.storageRequiredMb} MB free (${freeStorageMb} MB available)."
        }
        model.compatibilityWarning?.takeIf { it.isNotBlank() }?.let { warnings += it }

        val level = when {
            unsupported -> CompatibilityLevel.UNSUPPORTED
            severeRam || (lowStorage && model.downloadUrl != null) -> CompatibilityLevel.NOT_RECOMMENDED
            warnings.isNotEmpty() -> CompatibilityLevel.LIMITED_PERFORMANCE
            model.status == ModelSupportStatus.SUPPORTED_GGUF &&
                model.tier == recommendTier(totalRamMb) -> CompatibilityLevel.RECOMMENDED
            else -> CompatibilityLevel.COMPATIBLE
        }
        return CompatibilityReport(
            canRunComfortably = warnings.isEmpty(),
            warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" "),
            level = level,
        )
    }

    /** Exactly 20 evaluated candidate models. */
    val ALL_MODELS: List<LocalModelCandidate> = listOf(
        // 1
        LocalModelCandidate(
            id = "qwen3-0.6b",
            name = "Qwen3 0.6B",
            family = "Qwen3",
            paramsLabel = "0.6B",
            repoUrl = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q8_0 / Q4_K_M",
            downloadSizeMb = 639,
            estimatedRamMb = 950,
            contextLength = 32768,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "CPU (ARMv8.2+ NEON); fastest Qwen3 starter model.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf",
            fileName = "Qwen3-0.6B-Q8_0.gguf",
            summary = "Ultra-light Qwen3 for fast offline replies and basic Hindi/English routing.",
        ),
        // 2
        LocalModelCandidate(
            id = "qwen3-1.7b",
            name = "Qwen3 1.7B",
            family = "Qwen3",
            paramsLabel = "1.7B",
            repoUrl = "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q8_0",
            downloadSizeMb = 1830,
            estimatedRamMb = 2500,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "CPU (ARM64 NEON/dotprod); Q8_0 gives higher accuracy on 6–8 GB RAM phones.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q8_0.gguf",
            fileName = "Qwen3-1.7B-Q8_0.gguf",
            summary = "Strong compact reasoning and multilingual quality (Q8_0 build) for everyday offline use.",
        ),
        // 3
        LocalModelCandidate(
            id = "qwen3-4b",
            name = "Qwen3 4B",
            family = "Qwen3",
            paramsLabel = "4B",
            repoUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 2500,
            estimatedRamMb = 3800,
            contextLength = 32768,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.STRONG,
            acceleratorNotes = "High RAM + CPU; best on flagship SoCs with ≥10 GB RAM.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            summary = "Best open Qwen3 Hindi & tool-calling quality, heavy on budget phones.",
            compatibilityWarning = "Recommended for ≥10 GB RAM flagship devices.",
        ),
        // 4
        LocalModelCandidate(
            id = "qwen2.5-0.5b",
            name = "Qwen2.5 0.5B Instruct",
            family = "Qwen2.5",
            paramsLabel = "0.5B",
            repoUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 398,
            estimatedRamMb = 720,
            contextLength = 32768,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "CPU only; runs comfortably even on 4 GB RAM devices.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            summary = "Smallest practical Qwen2.5 instruct model with very low RAM usage.",
        ),
        // 5
        LocalModelCandidate(
            id = "qwen2.5-1.5b",
            name = "Qwen2.5 1.5B Instruct",
            family = "Qwen2.5",
            paramsLabel = "1.5B",
            repoUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 986,
            estimatedRamMb = 1600,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "CPU (ARM64); widely verified with llama.cpp on Android.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            summary = "Default balanced recommendation for reliable offline assistant replies.",
        ),
        // 6
        LocalModelCandidate(
            id = "qwen2.5-3b",
            name = "Qwen2.5 3B Instruct",
            family = "Qwen2.5",
            paramsLabel = "3B",
            repoUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF",
            license = "Qwen Research License",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 1930,
            estimatedRamMb = 2900,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "CPU (ARM64); warm thermal load on budget chipsets.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            summary = "Capable 3B instruct model for longer Hindi & coding prompts on 8 GB+ phones.",
        ),
        // 7
        LocalModelCandidate(
            id = "llama-3.2-1b",
            name = "Llama 3.2 1B Instruct",
            family = "Llama 3.2",
            paramsLabel = "1B",
            repoUrl = "https://huggingface.co/meta-llama/Llama-3.2-1B-Instruct",
            license = "Llama 3.2 Community",
            format = "GGUF (after access)",
            quantization = "Q4_K_M",
            downloadSizeMb = 770,
            estimatedRamMb = 1350,
            contextLength = 131072,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "Fast on ARM64; community GGUFs exist once license accepted.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.LICENSE_GATED,
            downloadUrl = null,
            fileName = "llama-3.2-1b-instruct-q4_k_m.gguf",
            summary = "Fast lightweight Meta model; official weights require accepting Meta license on Hugging Face.",
        ),
        // 8
        LocalModelCandidate(
            id = "llama-3.2-3b",
            name = "Llama 3.2 3B Instruct",
            family = "Llama 3.2",
            paramsLabel = "3B",
            repoUrl = "https://huggingface.co/meta-llama/Llama-3.2-3B-Instruct",
            license = "Llama 3.2 Community",
            format = "GGUF (after access)",
            quantization = "Q4_K_M",
            downloadSizeMb = 2020,
            estimatedRamMb = 3000,
            contextLength = 131072,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "CPU (ARM64); better suited to 8 GB+ RAM devices.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.LICENSE_GATED,
            downloadUrl = null,
            fileName = "llama-3.2-3b-instruct-q4_k_m.gguf",
            summary = "Strong general instruction following; gated under Meta Llama 3.2 license.",
        ),
        // 9
        LocalModelCandidate(
            id = "gemma-3-1b",
            name = "Gemma 3 1B IT",
            family = "Gemma 3",
            paramsLabel = "1B",
            repoUrl = "https://huggingface.co/google/gemma-3-1b-it",
            license = "Gemma Terms of Use",
            format = "GGUF / LiteRT",
            quantization = "Q4_K_M",
            downloadSizeMb = 806,
            estimatedRamMb = 1400,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "CPU/GPU via LiteRT or llama.cpp after Hugging Face license acceptance.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.LICENSE_GATED,
            downloadUrl = null,
            fileName = "gemma-3-1b-it-q4_k_m.gguf",
            summary = "Strong Hindi efficiency for 1B class; requires accepting Google Gemma Terms.",
        ),
        // 10
        LocalModelCandidate(
            id = "gemma-3-4b",
            name = "Gemma 3 4B IT",
            family = "Gemma 3",
            paramsLabel = "4B",
            repoUrl = "https://huggingface.co/google/gemma-3-4b-it",
            license = "Gemma Terms of Use",
            format = "GGUF / LiteRT",
            quantization = "Q4_K_M",
            downloadSizeMb = 2560,
            estimatedRamMb = 4100,
            contextLength = 131072,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "High memory footprint; flagship SoC recommended.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.LICENSE_GATED,
            downloadUrl = null,
            fileName = "gemma-3-4b-it-q4_k_m.gguf",
            summary = "Excellent multilingual & Hindi quality; gated license and heavy for budget phones.",
            compatibilityWarning = "Heavy 4B model — expect slow tokens/sec on Snapdragon 4 Gen 2.",
        ),
        // 11
        LocalModelCandidate(
            id = "smollm2-360m",
            name = "SmolLM2 360M Instruct",
            family = "SmolLM2",
            paramsLabel = "360M",
            repoUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 271,
            estimatedRamMb = 550,
            contextLength = 8192,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "Tiny CPU footprint; ideal for 3–4 GB RAM fallback.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/main/smollm2-360m-instruct-q4_k_m.gguf",
            fileName = "smollm2-360m-instruct-q4_k_m.gguf",
            summary = "Very fast English-first micro model; Hindi accuracy is limited.",
        ),
        // 12
        LocalModelCandidate(
            id = "smollm2-1.7b",
            name = "SmolLM2 1.7B Instruct",
            family = "SmolLM2",
            paramsLabel = "1.7B",
            repoUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 1056,
            estimatedRamMb = 1750,
            contextLength = 8192,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "CPU (ARM64); low overhead for English summaries.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF/resolve/main/smollm2-1.7b-instruct-q4_k_m.gguf",
            fileName = "smollm2-1.7b-instruct-q4_k_m.gguf",
            summary = "Good open-license English helper; prefer Qwen3/2.5 for Hindi.",
        ),
        // 13
        LocalModelCandidate(
            id = "tinyllama-1.1b",
            name = "TinyLlama 1.1B Chat",
            family = "TinyLlama",
            paramsLabel = "1.1B",
            repoUrl = "https://huggingface.co/TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 669,
            estimatedRamMb = 1100,
            contextLength = 2048,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "Legacy CPU-friendly architecture; older 2k context window.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF/resolve/main/tinyllama-1.1b-chat-v1.0.Q4_K_M.gguf",
            fileName = "tinyllama-1.1b-chat-v1.0.Q4_K_M.gguf",
            summary = "Classic tiny model for legacy compatibility; outclassed by Qwen2.5/Qwen3.",
        ),
        // 14
        LocalModelCandidate(
            id = "phi-3.5-mini",
            name = "Phi-3.5 Mini Instruct",
            family = "Phi-3.5",
            paramsLabel = "3.8B",
            repoUrl = "https://huggingface.co/microsoft/Phi-3.5-mini-instruct",
            license = "MIT",
            format = "GGUF (community)",
            quantization = "Q4_K_M",
            downloadSizeMb = 2390,
            estimatedRamMb = 3600,
            contextLength = 131072,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "Heavy CPU compute; works best on ≥8–10 GB RAM phones.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.REQUIRES_CONVERSION,
            downloadUrl = null,
            fileName = "phi-3.5-mini-instruct-q4_k_m.gguf",
            summary = "Strong English & reasoning model under MIT license; import a verified Q4_K_M GGUF manually.",
            compatibilityWarning = "3.8B model — demanding on budget chipsets.",
        ),
        // 15
        LocalModelCandidate(
            id = "stablelm-2-1.6b",
            name = "StableLM 2 1.6B Chat",
            family = "StableLM 2",
            paramsLabel = "1.6B",
            repoUrl = "https://huggingface.co/stabilityai/stablelm-2-zephyr-1_6b",
            license = "Stability AI Non-Commercial",
            format = "GGUF (converted)",
            quantization = "Q4_K_M",
            downloadSizeMb = 1040,
            estimatedRamMb = 1700,
            contextLength = 4096,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "CPU (ARM64); shorter 4k context window.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.EXPERIMENTAL,
            downloadUrl = null,
            fileName = "stablelm-2-zephyr-1_6b-q4_k_m.gguf",
            summary = "Experimental older 1.6B chat model with limited Hindi coverage.",
        ),
        // 16
        LocalModelCandidate(
            id = "granite-3.1-1b",
            name = "Granite 3.1 1B A400M",
            family = "Granite 3.1",
            paramsLabel = "1B (MoE)",
            repoUrl = "https://huggingface.co/ibm-granite/granite-3.1-1b-a400m-instruct",
            license = "Apache 2.0",
            format = "GGUF (converted)",
            quantization = "Q4_K_M",
            downloadSizeMb = 820,
            estimatedRamMb = 1350,
            contextLength = 131072,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "Sparse MoE (400M active) runs fast on CPU when converted to GGUF.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.REQUIRES_CONVERSION,
            downloadUrl = null,
            fileName = "granite-3.1-1b-a400m-instruct-q4_k_m.gguf",
            summary = "Efficient enterprise Apache 2.0 MoE model tailored for structured tool calls.",
        ),
        // 17
        LocalModelCandidate(
            id = "granite-3.1-2b",
            name = "Granite 3.1 2B Instruct",
            family = "Granite 3.1",
            paramsLabel = "2B",
            repoUrl = "https://huggingface.co/ibm-granite/granite-3.1-2b-instruct",
            license = "Apache 2.0",
            format = "GGUF (converted)",
            quantization = "Q4_K_M",
            downloadSizeMb = 1520,
            estimatedRamMb = 2350,
            contextLength = 131072,
            hindiRating = RatingLevel.BASIC,
            toolCallingRating = RatingLevel.STRONG,
            acceleratorNotes = "CPU (ARM64); strong RAG & tool-calling focus.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.REQUIRES_CONVERSION,
            downloadUrl = null,
            fileName = "granite-3.1-2b-instruct-q4_k_m.gguf",
            summary = "Apache 2.0 model strong at summarization and tool invocation.",
        ),
        // 18
        LocalModelCandidate(
            id = "openelm-1.1b",
            name = "OpenELM 1.1B Instruct",
            family = "OpenELM",
            paramsLabel = "1.1B",
            repoUrl = "https://huggingface.co/apple/OpenELM-1_1B-Instruct",
            license = "Apple Sample Code License",
            format = "CoreML / Converted",
            quantization = "FP16 / Q4",
            downloadSizeMb = 720,
            estimatedRamMb = 1400,
            contextLength = 2048,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "Primarily designed for Apple silicon; Android needs conversion.",
            tier = LocalModelTier.LOW_RESOURCE,
            status = ModelSupportStatus.REQUIRES_CONVERSION,
            downloadUrl = null,
            fileName = "openelm-1.1b-instruct-q4_k_m.gguf",
            summary = "Research model by Apple; limited Android runtime & Hindi support.",
        ),
        // 19
        LocalModelCandidate(
            id = "mobilellm-1.5b",
            name = "MobileLLM 1.5B",
            family = "MobileLLM",
            paramsLabel = "1.5B",
            repoUrl = "https://huggingface.co/facebook/MobileLLM-1.5B",
            license = "CC-BY-NC 4.0",
            format = "Safetensors / Research",
            quantization = "Needs conversion",
            downloadSizeMb = 950,
            estimatedRamMb = 1650,
            contextLength = 2048,
            hindiRating = RatingLevel.LIMITED,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "Base research weights; requires custom llama.cpp conversion.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.EXPERIMENTAL,
            downloadUrl = null,
            fileName = "mobilellm-1.5b-q4_k_m.gguf",
            summary = "Meta sub-2B architecture research model; non-commercial and experimental on Android.",
        ),
        // 20
        LocalModelCandidate(
            id = "deepseek-r1-distill-qwen-1.5b",
            name = "DeepSeek-R1-Distill-Qwen 1.5B",
            family = "DeepSeek R1",
            paramsLabel = "1.5B",
            repoUrl = "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF",
            license = "MIT",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 1120,
            estimatedRamMb = 1850,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "CPU (ARM64); emits verbose <think> reasoning tokens.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            fileName = "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            summary = "Step-by-step math & reasoning distill on Qwen2.5 1.5B base under MIT license.",
        ),
        // 21 — Indian AI Hindi model!
        LocalModelCandidate(
            id = "sarvam-2b-v0.5",
            name = "Sarvam 2B v0.5 (Indic Hindi)",
            family = "Sarvam AI",
            paramsLabel = "2B",
            repoUrl = "https://huggingface.co/QuantFactory/sarvam-2b-v0.5-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 1520,
            estimatedRamMb = 2300,
            contextLength = 4096,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.BASIC,
            acceleratorNotes = "Built by Sarvam AI specifically for Hindi & 10 Indian languages on CPU.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/QuantFactory/sarvam-2b-v0.5-GGUF/resolve/main/sarvam-2b-v0.5.Q4_K_M.gguf",
            fileName = "sarvam-2b-v0.5.Q4_K_M.gguf",
            summary = "Made in India for natural Hindi, Hinglish & Indic language understanding offline.",
        ),
        // 22 — Dedicated Offline Coding Assistant
        LocalModelCandidate(
            id = "qwen2.5-coder-1.5b",
            name = "Qwen2.5 Coder 1.5B Instruct",
            family = "Qwen2.5 Coder",
            paramsLabel = "1.5B",
            repoUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 986,
            estimatedRamMb = 1650,
            contextLength = 32768,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.GOOD,
            acceleratorNotes = "Fast ARM64 CPU code generation; pairs nicely with Dynamic Island coding mode.",
            tier = LocalModelTier.BALANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            summary = "Compact offline coding specialist for Python, Kotlin, JS & debugging.",
        ),
        // 23 — High-capability Hindi + Reasoning
        LocalModelCandidate(
            id = "qwen2.5-7b",
            name = "Qwen2.5 7B Instruct",
            family = "Qwen2.5",
            paramsLabel = "7B",
            repoUrl = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 4680,
            estimatedRamMb = 6200,
            contextLength = 32768,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.STRONG,
            acceleratorNotes = "Requires flagship SoC with 12 GB+ RAM for comfortable offline speed.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf",
            fileName = "Qwen2.5-7B-Instruct-Q4_K_M.gguf",
            summary = "Flagship 7B multilingual powerhouse with top-tier Hindi comprehension & tool use.",
            compatibilityWarning = "Heavy 7B model — use 12 GB+ RAM flagship device.",
        ),
        // 24 — Phi-4 Mini (MIT)
        LocalModelCandidate(
            id = "phi-4-mini",
            name = "Phi-4 Mini Instruct",
            family = "Phi-4",
            paramsLabel = "3.8B",
            repoUrl = "https://huggingface.co/bartowski/microsoft_Phi-4-mini-instruct-GGUF",
            license = "MIT",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 2490,
            estimatedRamMb = 3650,
            contextLength = 131072,
            hindiRating = RatingLevel.GOOD,
            toolCallingRating = RatingLevel.STRONG,
            acceleratorNotes = "Strong math, logic & tool calling; best on 8–12 GB RAM devices.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/bartowski/microsoft_Phi-4-mini-instruct-GGUF/resolve/main/Phi-4-mini-instruct-Q4_K_M.gguf",
            fileName = "Phi-4-mini-instruct-Q4_K_M.gguf",
            summary = "Microsoft MIT-licensed reasoning & coding model with multilingual support.",
            compatibilityWarning = "3.8B model — expect slower tokens/sec on budget CPUs.",
        ),
        // 25 — AI4Bharat Airavata (Hindi Instruct)
        LocalModelCandidate(
            id = "airavata-7b",
            name = "Airavata 7B (AI4Bharat Hindi)",
            family = "Airavata",
            paramsLabel = "7B",
            repoUrl = "https://huggingface.co/mradermacher/Airavata-GGUF",
            license = "Open Research",
            format = "GGUF (Repo)",
            quantization = "Q4_K_M",
            downloadSizeMb = 4350,
            estimatedRamMb = 5900,
            contextLength = 4096,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.LIMITED,
            acceleratorNotes = "Fine-tuned on IndicInstruct Hindi/English by AI4Bharat (IIT Madras).",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.EXPERIMENTAL,
            downloadUrl = null,
            fileName = "Airavata.Q4_K_M.gguf",
            summary = "Dedicated Indian Hindi instruction-tuned 7B model; download variant from repo.",
            compatibilityWarning = "Heavy 7B model — recommended for flagship phones or Termux desktop.",
        ),
        // 26 — Qwen3 8B Flagship
        LocalModelCandidate(
            id = "qwen3-8b",
            name = "Qwen3 8B (Multilingual)",
            family = "Qwen3",
            paramsLabel = "8B",
            repoUrl = "https://huggingface.co/Qwen/Qwen3-8B-GGUF",
            license = "Apache 2.0",
            format = "GGUF",
            quantization = "Q4_K_M",
            downloadSizeMb = 5030,
            estimatedRamMb = 6800,
            contextLength = 32768,
            hindiRating = RatingLevel.STRONG,
            toolCallingRating = RatingLevel.STRONG,
            acceleratorNotes = "Top-tier open local Hindi, coding & thinking model; heavy RAM use.",
            tier = LocalModelTier.ADVANCED,
            status = ModelSupportStatus.SUPPORTED_GGUF,
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-8B-GGUF/resolve/main/Qwen3-8B-Q4_K_M.gguf",
            fileName = "Qwen3-8B-Q4_K_M.gguf",
            summary = "Maximum offline intelligence & Hindi fluency for high-RAM flagship devices.",
            compatibilityWarning = "Very heavy 8B model — requires 12 GB+ RAM & ~5.3 GB storage.",
        ),
    )

    fun filter(
        query: String = "",
        tier: LocalModelTier? = null,
        onlyDownloaded: Boolean = false,
        baseDir: File? = null,
        category: ModelCategory? = null,
    ): List<LocalModelCandidate> {
        val q = query.trim().lowercase(Locale.ROOT)
        return ALL_MODELS.filter { m ->
            val matchTier = tier == null || m.tier == tier
            val matchCategory = category == null || category in m.categories
            val matchDl = !onlyDownloaded || (baseDir != null && m.isDownloaded(baseDir))
            val matchQuery = q.isEmpty() ||
                m.name.lowercase(Locale.ROOT).contains(q) ||
                m.family.lowercase(Locale.ROOT).contains(q) ||
                m.developer.lowercase(Locale.ROOT).contains(q) ||
                m.license.lowercase(Locale.ROOT).contains(q) ||
                m.supportedLanguages.lowercase(Locale.ROOT).contains(q) ||
                m.summary.lowercase(Locale.ROOT).contains(q) ||
                m.status.label.lowercase(Locale.ROOT).contains(q)
            matchTier && matchCategory && matchDl && matchQuery
        }
    }
}
