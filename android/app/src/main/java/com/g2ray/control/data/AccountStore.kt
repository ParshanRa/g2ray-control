package com.g2ray.control.data

import android.content.Context
import com.g2ray.control.model.BalancerMode
import com.g2ray.control.model.GitHubAccount
import com.g2ray.control.model.RelayProfile
import com.g2ray.control.vpn.VlessUriParser
import org.json.JSONArray
import org.json.JSONObject
import java.time.YearMonth

class AccountStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAccounts(): List<GitHubAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val result = ArrayList<GitHubAccount>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val username = obj.optString("username")
            val token = obj.optString("token")
            if (id.isNotBlank() && token.isNotBlank()) {
                result.add(
                    GitHubAccount(
                        id = id,
                        label = obj.optString("label"),
                        username = username,
                        token = token
                    )
                )
            }
        }
        return result
    }

    fun saveAccount(account: GitHubAccount) {
        val current = getAccounts().toMutableList()
        val existingIdx = current.indexOfFirst { it.username.equals(account.username, ignoreCase = true) }
        val savedAccount = if (existingIdx >= 0) {
            val updated = account.copy(id = current[existingIdx].id)
            current[existingIdx] = updated
            updated
        } else {
            current.add(account)
            account
        }
        persistAccounts(current)
        setActiveAccountId(savedAccount.id)
    }

    fun removeAccount(accountId: String) {
        val updated = getAccounts().filterNot { it.id == accountId }
        persistAccounts(updated)
        if (getActiveAccountId() == accountId) {
            setActiveAccountId(updated.firstOrNull()?.id)
        }
    }

    fun getActiveAccountId(): String? = prefs.getString(KEY_ACTIVE_ACCOUNT_ID, null)

    fun setActiveAccountId(accountId: String?) {
        prefs.edit().apply {
            if (accountId == null) remove(KEY_ACTIVE_ACCOUNT_ID)
            else putString(KEY_ACTIVE_ACCOUNT_ID, accountId)
        }.apply()
    }

    fun getSelectedCodespaceName(accountId: String): String? =
        prefs.getString("selected_cs_$accountId", null)?.takeIf { it.isNotBlank() }

    fun setSelectedCodespaceName(accountId: String, codespaceName: String?) {
        prefs.edit().apply {
            if (codespaceName.isNullOrBlank()) remove("selected_cs_$accountId")
            else putString("selected_cs_$accountId", codespaceName)
        }.apply()
    }

    fun getLocalUsageCoreHours(accountId: String): Double {
        val key = usageKey(accountId)
        return java.lang.Double.longBitsToDouble(
            prefs.getLong(key, java.lang.Double.doubleToRawLongBits(0.0))
        ).coerceAtLeast(0.0)
    }

    fun setLocalUsageCoreHours(accountId: String, hours: Double) {
        val clamped = hours.coerceIn(0.0, 9999.0)
        prefs.edit()
            .putLong(usageKey(accountId), java.lang.Double.doubleToRawLongBits(clamped))
            .apply()
    }

    fun addLocalUsageCoreHours(accountId: String, deltaHours: Double): Double {
        val updated = (getLocalUsageCoreHours(accountId) + deltaHours).coerceIn(0.0, 9999.0)
        setLocalUsageCoreHours(accountId, updated)
        return updated
    }

    fun getCodespaceUuid(codespaceName: String): String? =
        prefs.getString("cs_uuid_$codespaceName", null)?.takeIf { it.isNotBlank() }

    fun setCodespaceUuid(codespaceName: String, uuid: String) {
        prefs.edit().apply {
            val clean = uuid.trim()
            if (clean.isBlank()) remove("cs_uuid_$codespaceName")
            else putString("cs_uuid_$codespaceName", clean)
        }.apply()
    }

    fun getRelays(): List<RelayProfile> {
        val raw = prefs.getString(KEY_RELAYS_JSON, null)
        if (raw == null) {
            // Migrate legacy single relay URI if present
            val legacy = prefs.getString(KEY_RELAY_VLESS_URI, "").orEmpty().trim()
            if (legacy.isNotBlank()) {
                val migrated = VlessUriParser.parseMetadata(legacy).getOrNull()
                if (migrated != null) {
                    saveRelays(listOf(migrated))
                    setActiveRelayId(migrated.id)
                    return listOf(migrated)
                }
            }
            return emptyList()
        }
        val arr = JSONArray(raw)
        val list = ArrayList<RelayProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val uri = obj.optString("uri")
            if (id.isNotBlank() && uri.isNotBlank()) {
                list.add(
                    RelayProfile(
                        id = id,
                        name = obj.optString("name", "Relay"),
                        uri = uri,
                        host = obj.optString("host", ""),
                        network = obj.optString("network", "TCP"),
                        security = obj.optString("security", "TLS")
                    )
                )
            }
        }
        return list
    }

    fun saveRelays(relays: List<RelayProfile>) {
        val arr = JSONArray()
        relays.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("uri", r.uri)
                    put("host", r.host)
                    put("network", r.network)
                    put("security", r.security)
                }
            )
        }
        prefs.edit().putString(KEY_RELAYS_JSON, arr.toString()).apply()
    }

    fun addRelays(newRelays: List<RelayProfile>): List<RelayProfile> {
        val existing = getRelays().toMutableList()
        newRelays.forEach { incoming ->
            val duplicateIdx = existing.indexOfFirst { it.uri == incoming.uri }
            if (duplicateIdx >= 0) {
                existing[duplicateIdx] = incoming.copy(id = existing[duplicateIdx].id)
            } else {
                existing.add(incoming)
            }
        }
        saveRelays(existing)
        if (getActiveRelayId() == null || existing.none { it.id == getActiveRelayId() }) {
            setActiveRelayId(existing.firstOrNull()?.id)
        }
        return existing
    }

    fun removeRelay(relayId: String): List<RelayProfile> {
        val updated = getRelays().filterNot { it.id == relayId }
        saveRelays(updated)
        if (getActiveRelayId() == relayId) {
            setActiveRelayId(updated.firstOrNull()?.id)
        }
        return updated
    }

    fun getActiveRelayId(): String? = prefs.getString(KEY_ACTIVE_RELAY_ID, null)

    fun setActiveRelayId(relayId: String?) {
        prefs.edit().apply {
            if (relayId == null) remove(KEY_ACTIVE_RELAY_ID)
            else putString(KEY_ACTIVE_RELAY_ID, relayId)
        }.apply()
    }

    fun getActiveRelayUri(): String {
        val relays = getRelays()
        val activeId = getActiveRelayId()
        val active = relays.firstOrNull { it.id == activeId } ?: relays.firstOrNull()
        return active?.uri ?: prefs.getString(KEY_RELAY_VLESS_URI, "").orEmpty()
    }

    fun isRelayEnabled(): Boolean = prefs.getBoolean(KEY_RELAY_ENABLED, false)

    fun setRelayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RELAY_ENABLED, enabled).apply()
    }

    fun isAutoStopOnDisconnect(): Boolean = prefs.getBoolean(KEY_AUTO_STOP, true)

    fun setAutoStopOnDisconnect(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_STOP, enabled).apply()
    }

    fun getGraceStopMinutes(): Int = prefs.getInt(KEY_GRACE_STOP_MINUTES, 5).coerceIn(1, 120)

    fun setGraceStopMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_GRACE_STOP_MINUTES, minutes.coerceIn(1, 120)).apply()
    }

    fun getBalancerMode(): BalancerMode {
        val name = prefs.getString(KEY_BALANCER_MODE, BalancerMode.SINGLE.name)
        return runCatching { BalancerMode.valueOf(name ?: BalancerMode.SINGLE.name) }
            .getOrDefault(BalancerMode.SINGLE)
    }

    fun setBalancerMode(mode: BalancerMode) {
        prefs.edit().putString(KEY_BALANCER_MODE, mode.name).apply()
    }

    fun getBalancerSelectedKeys(): Set<String> {
        val raw = prefs.getString(KEY_BALANCER_KEYS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val set = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) set.add(s)
        }
        return set
    }

    fun setBalancerSelectedKeys(keys: Set<String>) {
        val arr = JSONArray()
        keys.forEach { arr.put(it) }
        prefs.edit().putString(KEY_BALANCER_KEYS, arr.toString()).apply()
    }

    fun getXhttpMode(): String =
        prefs.getString(KEY_XHTTP_MODE, "auto") ?: "auto"

    fun setXhttpMode(mode: String) {
        prefs.edit().putString(KEY_XHTTP_MODE, mode).apply()
    }

    fun isAllowLan(): Boolean = prefs.getBoolean(KEY_ALLOW_LAN, true)

    fun setAllowLan(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_LAN, enabled).apply()
    }

    private fun persistAccounts(accounts: List<GitHubAccount>) {
        val arr = JSONArray()
        accounts.forEach { acc ->
            arr.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("label", acc.label)
                    put("username", acc.username)
                    put("token", acc.token)
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    private fun usageKey(accountId: String): String {
        val month = YearMonth.now().toString()
        return "usage_${accountId}_$month"
    }

    companion object {
        private const val PREFS_NAME = "g2ray_control_prefs"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
        private const val KEY_RELAY_VLESS_URI = "relay_vless_uri"
        private const val KEY_RELAYS_JSON = "relays_json"
        private const val KEY_ACTIVE_RELAY_ID = "active_relay_id"
        private const val KEY_RELAY_ENABLED = "relay_enabled"
        private const val KEY_AUTO_STOP = "auto_stop_on_disconnect"
        private const val KEY_GRACE_STOP_MINUTES = "grace_stop_minutes"
        private const val KEY_BALANCER_MODE = "balancer_mode"
        private const val KEY_BALANCER_KEYS = "balancer_selected_keys"
        private const val KEY_XHTTP_MODE = "xhttp_upload_mode"
        private const val KEY_ALLOW_LAN = "allow_lan"
    }
}
