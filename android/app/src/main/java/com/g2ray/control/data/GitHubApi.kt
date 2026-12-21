package com.g2ray.control.data

import android.util.Base64
import com.g2ray.control.model.CodespaceInfo
import com.g2ray.control.model.PortCheckResult
import com.g2ray.control.model.PublicIpInfo
import com.g2ray.control.model.RepoXrayMeta
import com.g2ray.control.vpn.XrayConfigBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.TimeUnit

object GitHubApi {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val noRedirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun validateToken(token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest("https://api.github.com/user", token).get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException(
                        if (resp.code == 401) "توکن نامعتبر یا منقضی شده است ($msg)"
                        else "خطای گیت‌هاب: $msg"
                    )
                }
                val json = JSONObject(body)
                val login = json.optString("login")
                if (login.isBlank()) throw IllegalStateException("نام کاربری از گیت‌هاب دریافت نشد")
                login
            }
        }
    }

    suspend fun listCodespaces(token: String): Result<List<CodespaceInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest("https://api.github.com/user/codespaces", token).get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خطا در دریافت لیست: $msg")
                }
                val root = JSONObject(body)
                val arr = root.optJSONArray("codespaces") ?: JSONArray()
                val list = ArrayList<CodespaceInfo>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    list.add(parseCodespace(item))
                }
                list
            }
        }
    }

    suspend fun getCodespace(token: String, codespaceName: String): Result<CodespaceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest(
                "https://api.github.com/user/codespaces/$codespaceName",
                token
            ).get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خطا در دریافت وضعیت: $msg")
                }
                parseCodespace(JSONObject(body))
            }
        }
    }

    suspend fun updateIdleTimeout(token: String, codespaceName: String, minutes: Int): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("idle_timeout_minutes", minutes).toString()
                val req = buildGitHubRequest(
                    "https://api.github.com/user/codespaces/$codespaceName",
                    token
                ).patch(payload.toRequestBody("application/json".toMediaType())).build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                        throw IllegalStateException("تغییر Idle Timeout ناموفق: $msg")
                    }
                    JSONObject(body).optInt("idle_timeout_minutes", minutes)
                }
            }
        }

    suspend fun fetchRepoUuid(token: String, repoFullName: String): String? =
        fetchRepoXrayMeta(token, repoFullName).uuid

    suspend fun fetchRepoXrayMeta(token: String, repoFullName: String): RepoXrayMeta = withContext(Dispatchers.IO) {
        if (repoFullName.isBlank()) return@withContext RepoXrayMeta(null, null)
        runCatching {
            val req = buildGitHubRequest(
                "https://api.github.com/repos/$repoFullName/contents/.devcontainer/config.json",
                token
            ).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching RepoXrayMeta(null, null)
                val body = resp.body?.string().orEmpty()
                val encoded = JSONObject(body).optString("content").replace("\n", "")
                if (encoded.isBlank()) return@runCatching RepoXrayMeta(null, null)
                val decoded = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                val cfg = JSONObject(decoded)
                val inbounds = cfg.optJSONArray("inbounds") ?: return@runCatching RepoXrayMeta(null, null)
                val firstInbound = inbounds.optJSONObject(0) ?: return@runCatching RepoXrayMeta(null, null)
                val clients = firstInbound.optJSONObject("settings")?.optJSONArray("clients")
                val rawUuid = clients?.optJSONObject(0)?.optString("id").orEmpty().trim()
                val validUuid = rawUuid.takeIf { it.isNotBlank() && !it.contains("YOUR_", ignoreCase = true) }
                val mode = firstInbound.optJSONObject("streamSettings")
                    ?.optJSONObject("xhttpSettings")
                    ?.optString("mode")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                RepoXrayMeta(validUuid, mode)
            }
        }.getOrElse { RepoXrayMeta(null, null) }
    }

    private fun parseCodespace(item: JSONObject): CodespaceInfo {
        val repo = item.optJSONObject("repository")
        val machine = item.optJSONObject("machine")
        val memBytes = machine?.optLong("memory_in_bytes", 0L) ?: 0L
        val storageBytes = machine?.optLong("storage_in_bytes", 0L) ?: 0L
        return CodespaceInfo(
            name = item.optString("name"),
            displayName = item.optString("display_name").ifBlank { item.optString("name") },
            repoFullName = repo?.optString("full_name").orEmpty(),
            state = item.optString("state", "Unknown"),
            cpus = machine?.optInt("cpus", 2) ?: 2,
            memoryGb = (memBytes / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(0),
            storageGb = (storageBytes / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(0),
            idleTimeoutMinutes = item.optInt("idle_timeout_minutes", 30),
            lastUsedAt = item.optString("last_used_at").takeIf { it.isNotBlank() && it != "null" },
            location = item.optString("location", "")
        )
    }

    suspend fun startCodespace(token: String, codespaceName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest(
                "https://api.github.com/user/codespaces/$codespaceName/start",
                token
            ).post("".toRequestBody(null)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("روشن نشد: $msg")
                }
                JSONObject(body).optString("state", "Starting")
            }
        }
    }

    suspend fun stopCodespace(token: String, codespaceName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest(
                "https://api.github.com/user/codespaces/$codespaceName/stop",
                token
            ).post("".toRequestBody(null)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خاموش نشد: $msg")
                }
                JSONObject(body).optString("state", "Shutdown")
            }
        }
    }

    suspend fun fetchMonthlyUsage(token: String, username: String): Double? = withContext(Dispatchers.IO) {
        runCatching {
            val currentMonthPrefix = YearMonth.now().toString()
            val url = "https://api.github.com/users/$username/settings/billing/usage?product=codespaces"
            val req = buildGitHubRequest(url, token).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val items = json.optJSONArray("usageItems") ?: return@runCatching null
                var totalCoreHours = 0.0
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val date = item.optString("date")
                    if (date.isNotBlank() && !date.startsWith(currentMonthPrefix)) continue
                    val product = item.optString("product").lowercase()
                    val sku = item.optString("sku").lowercase()
                    val unitType = item.optString("unitType").lowercase()
                    if ((product.contains("codespace") || sku.contains("codespace")) &&
                        (unitType.contains("hour") || sku.contains("core") || sku.contains("compute"))
                    ) {
                        totalCoreHours += item.optDouble("quantity", 0.0)
                    }
                }
                totalCoreHours
            }
        }.getOrNull()
    }

    suspend fun checkPort8080(codespaceName: String): PortCheckResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://$codespaceName-8080.app.github.dev/")
                .get()
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                val hasPadding = resp.header("X-Padding") != null
                when {
                    hasPadding || resp.code == 400 -> PortCheckResult.Ready
                    resp.code in 300..399 -> PortCheckResult.Private
                    resp.code in 200..299 -> PortCheckResult.Ready
                    else -> PortCheckResult.Unreachable("HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            PortCheckResult.Unreachable(e.localizedMessage ?: "خطای شبکه")
        }
    }

    suspend fun fetchTextUrl(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url.trim()).get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("خطا در دریافت لینک (HTTP ${resp.code})")
                }
                body
            }
        }
    }

    suspend fun fetchPublicIp(viaLocalHttpProxy: Boolean): PublicIpInfo? = withContext(Dispatchers.IO) {
        val httpClient = if (viaLocalHttpProxy) {
            client.newBuilder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", XrayConfigBuilder.HTTP_PORT)))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
        } else {
            client
        }

        // Primary: ipwho.is (returns IP + country_code)
        val primary = runCatching {
            val req = Request.Builder().url("https://ipwho.is/").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string().orEmpty())
                val ip = json.optString("ip").trim()
                val cc = json.optString("country_code").trim().uppercase()
                if (ip.isBlank()) null else PublicIpInfo(ip, cc, countryCodeToFlag(cc))
            }
        }.getOrNull()
        if (primary != null) return@withContext primary

        // Fallback: api.ipify.org
        runCatching {
            val req = Request.Builder().url("https://api.ipify.org?format=json").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val ip = JSONObject(resp.body?.string().orEmpty()).optString("ip").trim()
                if (ip.isBlank()) null else PublicIpInfo(ip, "", "\uD83C\uDF10")
            }
        }.getOrNull()
    }

    private fun countryCodeToFlag(countryCode: String): String {
        if (countryCode.length != 2) return "\uD83C\uDF10"
        val first = Character.codePointAt(countryCode, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(countryCode, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    suspend fun provisionPrivateCodespace(
        token: String,
        username: String,
        repoName: String,
        idleMinutes: Int,
        geo: String = "EuropeWest",
        onProgress: (String) -> Unit
    ): Result<Pair<CodespaceInfo, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRepo = repoName.trim().replace(Regex("[^A-Za-z0-9._-]"), "-")
            require(cleanRepo.isNotBlank()) { "نام ریپوزیتوری معتبر نیست" }
            val generatedUuid = UUID.randomUUID().toString()
            val jsonMedia = "application/json".toMediaType()

            onProgress("۱/۴ در حال ساخت ریپوزیتوری خصوصی $cleanRepo...")
            val createRepoBody = JSONObject().apply {
                put("name", cleanRepo)
                put("private", true)
                put("auto_init", true)
                put("description", "Private G2Ray node")
            }.toString()
            val createRepoReq = buildGitHubRequest("https://api.github.com/user/repos", token)
                .post(createRepoBody.toRequestBody(jsonMedia))
                .build()
            client.newCall(createRepoReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException(
                        if (resp.code == 403 || resp.code == 404)
                            "توکن برای ساخت ریپو به دسترسی repo (علاوه بر codespace) نیاز دارد ($msg)"
                        else
                            "خطا در ساخت ریپو: $msg"
                    )
                }
            }

            delay(1500)
            onProgress("۲/۴ در حال آپلود فایل‌های کانفیگ Xray...")

            val setupSh = """
                #!/bin/sh
                set -e

                RELEASE="https://github.com/XTLS/Xray-core/releases/download/v26.3.27/Xray-linux-64.zip"
                TMPDIR="$(mktemp -d)"

                curl -sL "${'$'}RELEASE" -o "${'$'}TMPDIR/xray.zip"
                unzip -q "${'$'}TMPDIR/xray.zip" -d "${'$'}TMPDIR"
                install -m 755 "${'$'}TMPDIR/xray" /usr/local/bin/xray

                rm -rf "${'$'}TMPDIR"
            """.trimIndent() + "\n"

            val configJson = """
                {
                  "log": {
                    "loglevel": "warning"
                  },
                  "inbounds": [
                    {
                      "tag": "vless-in",
                      "port": 8080,
                      "protocol": "vless",
                      "settings": {
                        "clients": [
                          {
                            "id": "$generatedUuid",
                            "flow": ""
                          }
                        ],
                        "decryption": "none"
                      },
                      "streamSettings": {
                        "network": "xhttp",
                        "xhttpSettings": {
                          "mode": "auto",
                          "path": "/"
                        }
                      }
                    }
                  ],
                  "outbounds": [
                    {
                      "tag": "direct",
                      "protocol": "freedom",
                      "settings": {}
                    }
                  ]
                }
            """.trimIndent() + "\n"

            val dockerfile = """
                FROM debian:bookworm-slim

                ENV XRAY_VERSION=v26.3.27

                COPY setup.sh /tmp/setup.sh
                COPY config.json /etc/xray/g2ray.json

                RUN apt-get update \
                    && apt-get install -y --no-install-recommends \
                       bash curl wget unzip ca-certificates openssl \
                    && rm -rf /var/lib/apt/lists/* \
                    && chmod +x /tmp/setup.sh \
                    && /tmp/setup.sh \
                    && rm /tmp/setup.sh

                RUN printf '#!/usr/bin/env bash\n\
                if ! pgrep -x xray >/dev/null 2>&1; then\n\
                  nohup /usr/local/bin/xray run -c /etc/xray/g2ray.json >/tmp/xray.log 2>&1 &\n\
                fi\n\
                sleep 2\n\
                gh codespace ports visibility 8080:public -c "${'$'}CODESPACE_NAME" || true\n' > /usr/local/bin/start-g2ray.sh \
                    && chmod +x /usr/local/bin/start-g2ray.sh

                RUN echo 'printf "\n\033[1;32m[g2ray]\033[0m Domain: ${'$'}{CODESPACE_NAME}-8080.app.github.dev\nConnection string:\nvless://$generatedUuid@${'$'}{CODESPACE_NAME}-8080.app.github.dev:443?encryption=none&security=tls&type=xhttp&mode=auto&sni=${'$'}{CODESPACE_NAME}-8080.app.github.dev&host=${'$'}{CODESPACE_NAME}-8080.app.github.dev&path=%%2F#g2ray\n"' >> /etc/bash.bashrc

                EXPOSE 8080
            """.trimIndent() + "\n"

            val devcontainerJson = """
                {
                  "name": "g2ray",
                  "build": {
                    "dockerfile": "Dockerfile",
                    "context": "."
                  },
                  "features": {
                    "ghcr.io/devcontainers/features/common-utils:2": {
                      "installZsh": false
                    },
                    "ghcr.io/devcontainers/features/github-cli:1": {
                      "version": "latest"
                    }
                  },
                  "postStartCommand": "bash /usr/local/bin/start-g2ray.sh",
                  "portsAttributes": {
                    "8080": {
                      "label": "g2ray",
                      "protocol": "http",
                      "onAutoForward": "silent"
                    }
                  },
                  "forwardPorts": [8080],
                  "hostRequirements": {
                    "cpus": 2
                  }
                }
            """.trimIndent() + "\n"

            val files = listOf(
                ".devcontainer/setup.sh" to setupSh,
                ".devcontainer/config.json" to configJson,
                ".devcontainer/Dockerfile" to dockerfile,
                ".devcontainer/devcontainer.json" to devcontainerJson
            )
            for ((path, content) in files) {
                val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                val putBody = JSONObject().apply {
                    put("message", "chore: add $path")
                    put("content", encoded)
                }.toString()
                val putReq = buildGitHubRequest(
                    "https://api.github.com/repos/$username/$cleanRepo/contents/$path",
                    token
                ).put(putBody.toRequestBody(jsonMedia)).build()
                client.newCall(putReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                        throw IllegalStateException("خطا در آپلود $path: $msg")
                    }
                }
            }

            onProgress("۳/۴ در حال ایجاد Codespace روی سرورهای گیت‌هاب...")
            val csBody = JSONObject().apply {
                put("ref", "main")
                put("geo", geo)
                put("idle_timeout_minutes", idleMinutes)
            }.toString()
            val csReq = buildGitHubRequest(
                "https://api.github.com/repos/$username/$cleanRepo/codespaces",
                token
            ).post(csBody.toRequestBody(jsonMedia)).build()
            val createdCs = client.newCall(csReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خطا در ساخت Codespace: $msg")
                }
                parseCodespace(JSONObject(body))
            }

            onProgress("۴/۴ سرور با موفقیت ساخته شد!")
            createdCs to generatedUuid
        }
    }

    suspend fun createCodespaceInExistingRepo(
        token: String,
        repoFullName: String,
        geo: String,
        idleMinutes: Int = 30
    ): Result<CodespaceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val jsonMedia = "application/json".toMediaType()
            val csBody = JSONObject().apply {
                put("ref", "main")
                put("geo", geo)
                put("idle_timeout_minutes", idleMinutes)
            }.toString()
            val req = buildGitHubRequest(
                "https://api.github.com/repos/$repoFullName/codespaces",
                token
            ).post(csBody.toRequestBody(jsonMedia)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خطا در ساخت سرور منطقه جدید: $msg")
                }
                parseCodespace(JSONObject(body))
            }
        }
    }

    suspend fun deleteCodespace(token: String, codespaceName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGitHubRequest(
                "https://api.github.com/user/codespaces/$codespaceName",
                token
            ).delete().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = parseGitHubMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException("خطا در حذف سرور: $msg")
                }
            }
        }
    }

    private fun buildGitHubRequest(url: String, token: String): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${token.trim()}")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
    }

    private fun parseGitHubMessage(body: String): String {
        return try {
            JSONObject(body).optString("message")
        } catch (_: Exception) {
            ""
        }
    }
}
