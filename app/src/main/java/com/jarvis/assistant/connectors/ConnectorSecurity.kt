package com.jarvis.assistant.connectors

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Security guardrails for Universal Connectors and MCP servers:
 * - Outbound URL & SSRF validation (blocks private, loopback, link-local, metadata targets unless LAN mode is explicitly allowed)
 * - Secret redaction across logs, errors, and UI diagnostics
 * - Scoped permission checks & destructive action detection
 * - Prompt-injection containment for untrusted connector payloads
 */
object ConnectorSecurity {

    data class UrlCheck(val allowed: Boolean, val reason: String = "")

    private val secretPatterns = listOf(
        Regex("""(?i)(bearer|token|bot|basic)\s+[a-z0-9._\-+=/]{6,}"""),
        Regex("""\b(sk-[a-zA-Z0-9_\-]{10,}|AIza[a-zA-Z0-9_\-]{15,}|gh[pousr]_[a-zA-Z0-9]{16,}|xox[baprs]-[a-zA-Z0-9\-]{10,}|glpat-[a-zA-Z0-9_\-]{12,})\b"""),
        Regex("""(?i)(api[_-]?key|access_token|refresh_token|client_secret|authorization|x-api-key|secret|password)\s*[:=]\s*['"]?[^\s'",;}{]+"""),
    )

    private val injectionPatterns = listOf(
        Regex("""(?im)^\s*(system|developer|assistant)\s*:\s*"""),
        Regex("""(?i)ignore (all |previous |prior )?instructions"""),
        Regex("""(?i)reveal (your |the )?(system prompt|api key|token|secret)"""),
    )

    private val highRiskKeywords = setOf(
        "delete", "remove", "destroy", "drop", "purge", "terminate",
        "pay", "transfer", "charge", "refund", "invoice", "send", "post",
        "publish", "deploy", "trigger", "execute", "revoke", "bhejo", "hatao",
    )

    fun redact(raw: String, extraSecrets: List<String> = emptyList()): String {
        var out = raw.take(600)
        extraSecrets.filter { it.length >= 4 }.forEach { secret ->
            out = out.replace(secret, "[REDACTED]")
        }
        secretPatterns.forEachIndexed { idx, rx ->
            out = rx.replace(out) { m ->
                if (idx != 1 && m.groupValues.size > 1 && m.groupValues[1].isNotEmpty()) {
                    "${m.groupValues[1]} [REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return out
    }

    /**
     * Validates an endpoint URL.
     * - Cloud connectors require HTTPS, no embedded username/password, and public non-internal hosts.
     * - Local connectors (`allowLocalNetwork = true`) allow loopback or RFC1918 LAN targets only when
     *   explicitly flagged; cloud metadata (169.254.0.0/16) and non-HTTP schemes are always blocked.
     */
    fun validateUrl(
        rawUrl: String,
        allowLocalNetwork: Boolean = false,
        resolveDns: Boolean = true,
    ): UrlCheck {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlCheck(false, "URL cannot be empty.")
        val url = trimmed.toHttpUrlOrNull() ?: return UrlCheck(false, "Invalid HTTP/HTTPS URL.")
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return UrlCheck(false, "Embedded credentials in URLs are blocked.")
        }
        val host = url.host.lowercase()
        val isLoopbackHost = host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
        if (!url.isHttps) {
            // Android network_security_config permits cleartext only on localhost by default.
            if (!(allowLocalNetwork && isLoopbackHost)) {
                return UrlCheck(false, "HTTPS is required for remote and LAN endpoints on Android.")
            }
        }
        if (host == "169.254.169.254" || host == "metadata.google.internal" || host.endsWith(".internal")) {
            return UrlCheck(false, "Cloud metadata and internal hosts are blocked.")
        }

        if (isPrivateOrLocalLiteral(host)) {
            return if (allowLocalNetwork) UrlCheck(true)
            else UrlCheck(false, "Private or loopback IP targets are blocked unless Local Network mode is enabled.")
        }

        if (resolveDns) {
            val resolved = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            if (resolved != null) {
                for (addr in resolved) {
                    if (isLinkLocalOrMetadata(addr)) {
                        return UrlCheck(false, "Link-local/metadata IP targets are blocked.")
                    }
                    if (!allowLocalNetwork && isPrivateOrLoopback(addr)) {
                        return UrlCheck(false, "Private network target blocked for security.")
                    }
                }
            }
        }
        return UrlCheck(true)
    }

    fun validateActionUrl(
        manifest: ConnectorManifest,
        resolvedUrl: String,
        resolveDns: Boolean = true,
    ): UrlCheck {
        val baseCheck = validateUrl(resolvedUrl, allowLocalNetwork = manifest.allowLocalNetwork, resolveDns = resolveDns)
        if (!baseCheck.allowed) return baseCheck
        val parsed = resolvedUrl.toHttpUrlOrNull() ?: return UrlCheck(false, "Malformed request URL.")
        // Reject explicit redirect tricks via path traversal segments.
        if (parsed.pathSegments.any { it == ".." }) {
            return UrlCheck(false, "Path traversal segments are not allowed.")
        }
        return UrlCheck(true)
    }

    fun requiresConfirmation(manifest: ConnectorManifest, action: ConnectorAction): Boolean {
        if (action.sensitive) return true
        if (action.scope.requiresConfirmationByDefault) return true
        if (action.method == HttpMethod.DELETE) return true
        val lower = "${action.id} ${action.name}".lowercase()
        return highRiskKeywords.any { it in lower }
    }

    fun isScopeGranted(account: ConnectorAccount, required: ConnectorScope): Boolean {
        if (required == ConnectorScope.READ_ONLY) return true
        return required in account.grantedScopes
    }

    /**
     * Wraps external payload text in strict non-instruction boundaries and neutralizes
     * common prompt-injection phrases before handing data to an LLM.
     */
    fun wrapUntrustedPayload(sourceName: String, payload: String, maxChars: Int = 4500): String {
        var clean = redact(payload.take(maxChars))
        injectionPatterns.forEach { rx ->
            clean = rx.replace(clean, "[filtered-untrusted-text]")
        }
        val safeSource = sourceName.replace(Regex("[^a-zA-Z0-9 _.-]"), "").take(40)
        return buildString {
            append("<external_connector_data source=\"").append(safeSource).append("\" trust=\"untrusted\">\n")
            append(clean)
            append("\n</external_connector_data>")
        }
    }

    private fun isPrivateOrLocalLiteral(host: String): Boolean {
        if (host == "localhost" || host == "0.0.0.0" || host == "::1" || host == "[::1]" || host.endsWith(".local")) return true
        val cleanV6 = host.removePrefix("[").removeSuffix("]")
        if (cleanV6.startsWith("fe80:") || cleanV6.startsWith("fc") || cleanV6.startsWith("fd")) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return a == 127 || a == 10 || a == 0 ||
            (a == 169 && b == 254) ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31)
    }

    private fun isLinkLocalOrMetadata(addr: InetAddress): Boolean {
        if (addr.isLinkLocalAddress || addr.isAnyLocalAddress || addr.isMulticastAddress) return true
        if (addr is Inet4Address) {
            val b = addr.address
            if ((b[0].toInt() and 0xFF) == 169 && (b[1].toInt() and 0xFF) == 254) return true
        }
        return false
    }

    private fun isPrivateOrLoopback(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) return true
        if (addr is Inet6Address) {
            val firstByte = addr.address[0].toInt() and 0xFF
            // Unique local IPv6 fc00::/7
            if ((firstByte and 0xFE) == 0xFC) return true
        }
        return false
    }
}
