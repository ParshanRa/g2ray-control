package com.g2ray.control.vpn

import android.util.Base64
import com.g2ray.control.model.RelayProfile
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

object VlessUriParser {

    fun parseToOutbound(vlessUri: String, tag: String = "relay-hop"): Result<JSONObject> = runCatching {
        val trimmed = vlessUri.trim()
        require(trimmed.startsWith("vless://", ignoreCase = true)) {
            "لینک باید با vless:// شروع شود"
        }

        val uri = URI(trimmed)
        val uuid = uri.userInfo?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("UUID در لینک یافت نشد")
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("آدرس سرور در لینک نامعتبر است")
        val port = if (uri.port > 0) uri.port else 443

        val params = parseQuery(uri.rawQuery.orEmpty())
        val encryption = params["encryption"]?.ifBlank { "none" } ?: "none"
        val flow = params["flow"].orEmpty()
        val network = params["type"]?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        val security = params["security"]?.lowercase()?.ifBlank { "none" } ?: "none"

        val userObj = JSONObject().apply {
            put("id", uuid)
            put("encryption", encryption)
            if (flow.isNotBlank()) put("flow", flow)
        }

        val serverObj = JSONObject().apply {
            put("address", host)
            put("port", port)
            put("users", JSONArray().put(userObj))
        }

        val streamSettings = JSONObject().apply {
            put("network", network)
            put("security", security)

            when (security) {
                "tls" -> {
                    put("tlsSettings", JSONObject().apply {
                        val sni = params["sni"]?.ifBlank { null } ?: params["host"]?.ifBlank { null } ?: host
                        put("serverName", sni)
                        val fp = params["fp"]?.ifBlank { null } ?: "chrome"
                        put("fingerprint", fp)
                        val alpnRaw = params["alpn"].orEmpty()
                        if (alpnRaw.isNotBlank()) {
                            val alpnArr = JSONArray()
                            alpnRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach {
                                alpnArr.put(it)
                            }
                            if (alpnArr.length() > 0) put("alpn", alpnArr)
                        }
                        val allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1"
                        if (allowInsecure) put("allowInsecure", true)
                    })
                }
                "reality" -> {
                    put("realitySettings", JSONObject().apply {
                        val sni = params["sni"]?.ifBlank { null } ?: host
                        put("serverName", sni)
                        put("fingerprint", params["fp"]?.ifBlank { null } ?: "chrome")
                        put("publicKey", params["pbk"].orEmpty())
                        put("shortId", params["sid"].orEmpty())
                        params["spx"]?.takeIf { it.isNotBlank() }?.let { put("spiderX", it) }
                    })
                }
            }

            when (network) {
                "ws" -> {
                    put("wsSettings", JSONObject().apply {
                        put("path", params["path"]?.ifBlank { null } ?: "/")
                        val wsHost = params["host"]?.ifBlank { null } ?: params["sni"]?.ifBlank { null } ?: host
                        put("host", wsHost)
                    })
                }
                "xhttp", "splithttp" -> {
                    put("network", "xhttp")
                    put("xhttpSettings", JSONObject().apply {
                        put("path", params["path"]?.ifBlank { null } ?: "/")
                        val xHost = params["host"]?.ifBlank { null } ?: params["sni"]?.ifBlank { null } ?: host
                        put("host", xHost)
                        params["mode"]?.takeIf { it.isNotBlank() }?.let { put("mode", it) }
                    })
                }
                "grpc" -> {
                    put("grpcSettings", JSONObject().apply {
                        put("serviceName", params["serviceName"] ?: params["path"] ?: "")
                        if (params["mode"] == "multi") put("multiMode", true)
                    })
                }
            }
        }

        JSONObject().apply {
            put("tag", tag)
            put("protocol", "vless")
            put("settings", JSONObject().put("vnext", JSONArray().put(serverObj)))
            put("streamSettings", streamSettings)
        }
    }

    fun parseMetadata(vlessUri: String, existingId: String? = null): Result<RelayProfile> = runCatching {
        val trimmed = vlessUri.trim()
        require(trimmed.startsWith("vless://", ignoreCase = true)) {
            "لینک باید با vless:// شروع شود"
        }
        val uri = URI(trimmed)
        val uuid = uri.userInfo?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("UUID در لینک یافت نشد")
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("آدرس سرور نامعتبر است")
        val params = parseQuery(uri.rawQuery.orEmpty())
        val network = params["type"]?.uppercase()?.ifBlank { "TCP" } ?: "TCP"
        val security = params["security"]?.uppercase()?.ifBlank { "NONE" } ?: "NONE"
        val remark = uri.rawFragment?.takeIf { it.isNotBlank() }?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        } ?: host
        // Verify outbound structure is valid
        parseToOutbound(trimmed).getOrThrow()
        RelayProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = remark.ifBlank { "$host ($uuid)" },
            uri = trimmed,
            host = host,
            network = network,
            security = security
        )
    }

    fun extractVlessLinks(rawText: String): List<String> {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return emptyList()
        val direct = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("vless://", ignoreCase = true) }
            .toList()
        if (direct.isNotEmpty()) return direct

        // Try Base64 subscription payload
        val decoded = runCatching {
            val cleaned = trimmed.replace("\n", "").replace("\r", "").trim()
            val bytes = Base64.decode(cleaned, Base64.DEFAULT)
            String(bytes, Charsets.UTF_8)
        }.getOrNull() ?: return emptyList()

        return decoded.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("vless://", ignoreCase = true) }
            .toList()
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = URLDecoder.decode(rawKey, "UTF-8")
            val value = URLDecoder.decode(rawVal, "UTF-8")
            map[key] = value
        }
        return map
    }
}
