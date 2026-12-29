package com.administrator.zenni

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// ZENNI FOUNDATION LAYER 1
// Memory (claim records) + Configuration + Version History + Outcome System
// Spec sections: memory/correction, configuration, version history, outcomes.
// No external dependencies. Storage: SharedPreferences with JSON.

enum class ClaimStatus { CONFIRMED, USER_STATED, UNVERIFIED, DISPUTED, ARCHIVED, DELETED }

data class ClaimRecord(
    val id: String = UUID.randomUUID().toString(),
    var text: String,
    var status: ClaimStatus = ClaimStatus.UNVERIFIED,
    var source: String = "chat",
    var confidence: Int = 50, // 0-100
    val createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    var version: Int = 1
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("text", text); put("status", status.name)
        put("source", source); put("confidence", confidence)
        put("createdAt", createdAt); put("updatedAt", updatedAt); put("version", version)
    }
    companion object {
        fun fromJson(o: JSONObject): ClaimRecord = ClaimRecord(
            id = o.optString("id", UUID.randomUUID().toString()),
            text = o.optString("text"),
            status = try { ClaimStatus.valueOf(o.optString("status")) } catch (e: Exception) { ClaimStatus.UNVERIFIED },
            source = o.optString("source", "chat"),
            confidence = o.optInt("confidence", 50),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            version = o.optInt("version", 1)
        )
    }
}

data class VersionEntry(
    val claimId: String,
    val oldText: String,
    val newText: String,
    val reason: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("claimId", claimId); put("oldText", oldText); put("newText", newText)
        put("reason", reason); put("timestamp", timestamp)
    }
    companion object {
        fun fromJson(o: JSONObject) = VersionEntry(
            o.optString("claimId"), o.optString("oldText"), o.optString("newText"),
            o.optString("reason"), o.optLong("timestamp")
        )
    }
}

data class OutcomeEntry(
    val action: String,
    val success: Boolean,
    val detail: String = "",
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("action", action); put("success", success)
        put("detail", detail); put("timestamp", timestamp)
    }
    companion object {
        fun fromJson(o: JSONObject) = OutcomeEntry(
            o.optString("action"), o.optBoolean("success"),
            o.optString("detail"), o.optLong("timestamp")
        )
    }
}

class ZenniFoundation(context: Context) {
    private val prefs = context.getSharedPreferences("zenni_foundation", Context.MODE_PRIVATE)

    // ---------- MEMORY ----------
    fun loadClaims(): MutableList<ClaimRecord> {
        val raw = prefs.getString("claims", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<ClaimRecord>()
        for (i in 0 until arr.length()) list.add(ClaimRecord.fromJson(arr.getJSONObject(i)))
        return list
    }

    private fun saveClaims(claims: List<ClaimRecord>): Boolean {
        val arr = JSONArray()
        claims.forEach { arr.put(it.toJson()) }
        return prefs.edit().putString("claims", arr.toString()).commit()
    }

    // Returns claim only after verified save. Null = save failed, never claim saved.
    fun addClaim(text: String, status: ClaimStatus, source: String, confidence: Int): ClaimRecord? {
        val claims = loadClaims()
        val claim = ClaimRecord(text = text, status = status, source = source, confidence = confidence.coerceIn(0, 100))
        claims.add(claim)
        if (!saveClaims(claims)) return null
        // verify by reading back
        val verified = loadClaims().any { it.id == claim.id }
        logOutcome("addClaim", verified, claim.id)
        return if (verified) claim else null
    }

    fun correctClaim(id: String, newText: String, reason: String): Boolean {
        val claims = loadClaims()
        val claim = claims.find { it.id == id } ?: return false
        addVersion(VersionEntry(id, claim.text, newText, reason))
        claim.text = newText
        claim.version += 1
        claim.updatedAt = System.currentTimeMillis()
        val ok = saveClaims(claims)
        logOutcome("correctClaim", ok, id)
        return ok
    }

    fun archiveClaim(id: String): Boolean = setStatus(id, ClaimStatus.ARCHIVED)

    // Soft delete: marked DELETED, excluded from recall. Full erase below removes record.
    fun deleteClaim(id: String): Boolean = setStatus(id, ClaimStatus.DELETED)

    fun fullEraseClaim(id: String): Boolean {
        val claims = loadClaims().filter { it.id != id }
        val ok = saveClaims(claims)
        logOutcome("fullEraseClaim", ok, id)
        return ok
    }

    private fun setStatus(id: String, status: ClaimStatus): Boolean {
        val claims = loadClaims()
        val claim = claims.find { it.id == id } ?: return false
        claim.status = status
        claim.updatedAt = System.currentTimeMillis()
        return saveClaims(claims)
    }

    // Recall excludes archived/deleted/disputed by default.
    fun recall(query: String): List<ClaimRecord> {
        val q = query.lowercase()
        return loadClaims().filter {
            it.status != ClaimStatus.ARCHIVED && it.status != ClaimStatus.DELETED &&
            it.status != ClaimStatus.DISPUTED && it.text.lowercase().contains(q)
        }
    }

    // ---------- VERSION HISTORY ----------
    fun loadVersions(): MutableList<VersionEntry> {
        val arr = JSONArray(prefs.getString("versions", "[]") ?: "[]")
        val list = mutableListOf<VersionEntry>()
        for (i in 0 until arr.length()) list.add(VersionEntry.fromJson(arr.getJSONObject(i)))
        return list
    }

    private fun addVersion(entry: VersionEntry) {
        val versions = loadVersions()
        versions.add(entry)
        val arr = JSONArray()
        versions.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("versions", arr.toString()).commit()
    }

    fun versionsFor(claimId: String): List<VersionEntry> = loadVersions().filter { it.claimId == claimId }

    // ---------- CONFIGURATION ----------
    fun setConfig(key: String, value: String): Boolean =
        prefs.edit().putString("cfg_$key", value).commit()

    fun getConfig(key: String, default: String = ""): String =
        prefs.getString("cfg_$key", default) ?: default

    fun setConfigBool(key: String, value: Boolean): Boolean =
        prefs.edit().putBoolean("cfg_$key", value).commit()

    fun getConfigBool(key: String, default: Boolean = false): Boolean =
        prefs.getBoolean("cfg_$key", default)

    // ---------- OUTCOME SYSTEM ----------
    fun logOutcome(action: String, success: Boolean, detail: String = "") {
        val outcomes = loadOutcomes()
        outcomes.add(OutcomeEntry(action, success, detail))
        val trimmed = if (outcomes.size > 500) outcomes.takeLast(500) else outcomes
        val arr = JSONArray()
        trimmed.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("outcomes", arr.toString()).commit()
    }

    fun loadOutcomes(): MutableList<OutcomeEntry> {
        val arr = JSONArray(prefs.getString("outcomes", "[]") ?: "[]")
        val list = mutableListOf<OutcomeEntry>()
        for (i in 0 until arr.length()) list.add(OutcomeEntry.fromJson(arr.getJSONObject(i)))
        return list
    }

    fun outcomeStats(action: String): Pair<Int, Int> {
        val relevant = loadOutcomes().filter { it.action == action }
        return Pair(relevant.count { it.success }, relevant.count { !it.success })
    }

    // ---------- SELF TEST ----------
    // Runs real save/read/correct/archive/delete cycle. Returns plain report.
    fun selfTest(): String {
        val results = mutableListOf<String>()
        val claim = addClaim("SELFTEST claim", ClaimStatus.UNVERIFIED, "selftest", 10)
        results.add("add+verify: " + if (claim != null) "PASS" else "FAIL")
        if (claim == null) return results.joinToString("\n")

        val corrected = correctClaim(claim.id, "SELFTEST corrected", "selftest")
        val versionOk = versionsFor(claim.id).isNotEmpty()
        results.add("correct+version history: " + if (corrected && versionOk) "PASS" else "FAIL")

        val recalled = recall("SELFTEST corrected").any { it.id == claim.id }
        results.add("recall: " + if (recalled) "PASS" else "FAIL")

        archiveClaim(claim.id)
        val excluded = recall("SELFTEST").none { it.id == claim.id }
        results.add("archive excludes recall: " + if (excluded) "PASS" else "FAIL")

        setConfig("selftest_key", "ok")
        results.add("config: " + if (getConfig("selftest_key") == "ok") "PASS" else "FAIL")

        val erased = fullEraseClaim(claim.id)
        val gone = loadClaims().none { it.id == claim.id }
        results.add("full erase: " + if (erased && gone) "PASS" else "FAIL")

        logOutcome("selfTest", results.all { it.contains("PASS") })
        return results.joinToString("\n")
    }
}
