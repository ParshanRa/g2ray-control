package com.g2ray.control.model

data class GitHubAccount(
    val id: String,
    val label: String,
    val username: String,
    val token: String
)

enum class CodespaceRegion(
    val geo: String,
    val flag: String,
    val labelFa: String
) {
    EUROPE_WEST("EuropeWest", "\uD83C\uDDF3\uD83C\uDDF1", "هلند (اروپا)"),
    US_EAST("UsEast", "\uD83C\uDDFA\uD83C\uDDF8", "شرق آمریکا"),
    US_WEST("UsWest", "\uD83C\uDDFA\uD83C\uDDF8", "غرب آمریکا"),
    SOUTHEAST_ASIA("SoutheastAsia", "\uD83C\uDDF8\uD83C\uDDEC", "سنگاپور");

    companion object {
        fun fromLocation(raw: String): CodespaceRegion? {
            val v = raw.trim().lowercase()
            return when {
                v.contains("europe") -> EUROPE_WEST
                v.contains("eastus") || v.contains("useast") -> US_EAST
                v.contains("westus") || v.contains("uswest") -> US_WEST
                v.contains("asia") || v.contains("singapore") -> SOUTHEAST_ASIA
                else -> null
            }
        }
    }
}

data class RepoXrayMeta(
    val uuid: String?,
    val serverMode: String?
)

data class CodespaceInfo(
    val name: String,
    val displayName: String,
    val repoFullName: String,
    val state: String,
    val cpus: Int,
    val memoryGb: Int,
    val storageGb: Int,
    val idleTimeoutMinutes: Int,
    val lastUsedAt: String?,
    val location: String = ""
) {
    val domain: String
        get() = "$name-8080.app.github.dev"

    val region: CodespaceRegion?
        get() = CodespaceRegion.fromLocation(location)

    val isAvailable: Boolean
        get() = state.equals("Available", ignoreCase = true)

    val isShutdown: Boolean
        get() = state.equals("Shutdown", ignoreCase = true)

    val isTransitioning: Boolean
        get() = !isAvailable && !isShutdown
}

enum class UsageSource {
    GITHUB_API,
    LOCAL_ESTIMATE
}

data class UsageInfo(
    val usedCoreHours: Double,
    val limitCoreHours: Double = 120.0,
    val source: UsageSource,
    val activeCores: Int
)

sealed interface PortCheckResult {
    data object Idle : PortCheckResult
    data object Checking : PortCheckResult
    data object Ready : PortCheckResult
    data object Private : PortCheckResult
    data class Unreachable(val message: String) : PortCheckResult
}

data class RelayProfile(
    val id: String,
    val name: String,
    val uri: String,
    val host: String,
    val network: String,
    val security: String
)

data class PublicIpInfo(
    val ip: String,
    val countryCode: String,
    val countryFlag: String
)

enum class BalancerMode {
    SINGLE,
    SMART_QUOTA,
    MULTI_XRAY
}

data class BalancerNode(
    val accountId: String,
    val username: String,
    val token: String,
    val codespaceName: String,
    val repoFullName: String,
    val domain: String,
    val uuid: String
)
