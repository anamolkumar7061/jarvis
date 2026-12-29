package com.jarvis.assistant.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineModelsTest {

    @Test
    fun catalogHasBothQwen35ModelsWithVerifiedMetadata() {
        assertEquals(listOf("qwen3.5-2b", "qwen3.5-0.8b"), OfflineModels.all.map { it.id })
        assertEquals("qwen3.5-2b", OfflineModels.DEFAULT_ID)

        val big = OfflineModels.QWEN_35_2B
        assertEquals("Qwen3.5-2B", big.name)
        assertEquals("Qwen3.5-2B-Q4_K_M.gguf", big.fileName)
        assertEquals("Q4_K_M", big.quantization)
        assertEquals("Apache-2.0", big.license)
        assertEquals(1_280_835_840L, big.sizeBytes)
        assertEquals(6, big.minRamGb)
        assertEquals(8, big.recommendedRamGb)
        assertEquals(4096, big.contextSize)
        assertEquals(
            "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
            big.sources.first().sha256,
        )

        val small = OfflineModels.QWEN_35_08B
        assertEquals("Qwen3.5-0.8B", small.name)
        assertEquals("Qwen3.5-0.8B-Q4_K_M.gguf", small.fileName)
        assertEquals("Apache-2.0", small.license)
        assertEquals(532_517_120L, small.sizeBytes)
        assertEquals(3, small.minRamGb)
        assertEquals(4, small.recommendedRamGb)
        assertEquals(2048, small.contextSize)
        assertEquals(
            "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517",
            small.sources.first().sha256,
        )
    }

    @Test
    fun everySourceIsHttpsWithChecksumAndPositiveSize() {
        for (model in OfflineModels.all) {
            assertTrue("${model.name} needs sources", model.sources.isNotEmpty())
            for (source in model.sources) {
                assertTrue("${source.url} must be HTTPS", source.url.startsWith("https://"))
                assertTrue("${source.url} should be a direct model file", source.url.endsWith(".gguf"))
                assertTrue("${source.url} size", source.sizeBytes > 500_000_000L)
                assertTrue("${source.url} sha256", source.sha256.matches(Regex("[0-9a-f]{64}")))
            }
        }
        assertTrue(OfflineModels.QWEN_35_2B.sources.any { it.url == "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf" })
        assertTrue(OfflineModels.QWEN_35_08B.sources.any { it.url == "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf" })
    }

    @Test
    fun weakPhonesGetTheSmallerModel() {
        assertEquals(OfflineModels.QWEN_35_2B, OfflineModels.recommended(totalRamBytes = 0, lowRamDevice = false))
        assertEquals(OfflineModels.QWEN_35_2B, OfflineModels.recommended(totalRamBytes = 8_000_000_000, lowRamDevice = false))
        assertEquals(OfflineModels.QWEN_35_08B, OfflineModels.recommended(totalRamBytes = 4_000_000_000, lowRamDevice = false))
        assertEquals(OfflineModels.QWEN_35_08B, OfflineModels.recommended(totalRamBytes = 6_000_000_000, lowRamDevice = false))
        assertEquals(OfflineModels.QWEN_35_08B, OfflineModels.recommended(totalRamBytes = 8_000_000_000, lowRamDevice = true))
    }

    @Test
    fun ramFitnessAndLabelsAreHumanReadable() {
        assertTrue(OfflineModels.fits(OfflineModels.QWEN_35_2B, 8_000_000_000, false))
        assertTrue("unknown RAM is treated as enough", OfflineModels.fits(OfflineModels.QWEN_35_2B, 0, false))
        assertFalse(OfflineModels.fits(OfflineModels.QWEN_35_2B, 4_000_000_000, false))
        assertTrue(OfflineModels.fits(OfflineModels.QWEN_35_08B, 4_000_000_000, false))
        assertFalse(OfflineModels.fits(OfflineModels.QWEN_35_08B, 2_000_000_000, false))

        assertEquals("1.28 GB", OfflineModels.QWEN_35_2B.downloadSizeLabel)
        assertEquals("533 MB", OfflineModels.QWEN_35_08B.downloadSizeLabel)
        assertEquals("8.0 GB", OfflineModels.formatRam(8_000_000_000))
        assertEquals("unknown", OfflineModels.formatRam(0))
        assertNotNull(OfflineModels.QWEN_35_2B.ramRequirementLabel)
        assertTrue(OfflineModels.QWEN_35_08B.ramRequirementLabel.contains("3 GB"))
        assertTrue(OfflineModels.QWEN_35_2B.ramRequirementLabel.contains("8 GB"))
    }

    @Test
    fun unknownIdsFallBackToTheDefaultModel() {
        assertEquals(OfflineModels.QWEN_35_2B, OfflineModels.byId(null))
        assertEquals(OfflineModels.QWEN_35_2B, OfflineModels.byId("removed-model"))
        assertEquals(OfflineModels.QWEN_35_08B, OfflineModels.byId("qwen3.5-0.8b"))
    }
}
