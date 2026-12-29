package com.jarvis.assistant.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure logic checks for credential reference identifiers. */
class SecretStoreTest {

    @Test
    fun credentialRefIsStableAndScopedToOrigin() {
        val ref = SecretStore.ref("openai", "https://api.openai.com:443")
        assertEquals(ref, SecretStore.ref("openai", "https://api.openai.com:443"))
        assertTrue(ref.startsWith("model:openai:"))
        assertFalse(ref.contains("sk-"))
        assertTrue(SecretStore.ref("openai", "https://other.example:443") != ref)
    }
}
