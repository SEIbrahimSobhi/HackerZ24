package com.example.devicebindingpoc.data

import android.content.Context
import com.example.devicebindingpoc.model.DeviceProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Profile store. Same persisted *shape* as the original (a JSON array of DeviceProfile),
 * but **encrypted at rest** with ProfileCrypto (Android Keystore AES-GCM). App-private storage.
 *
 * Original file was `z24_profiles.json` (plaintext). We keep an import path for that legacy
 * file and migrate it, then remove it.
 */
class ProfileRepository(context: Context) {

    private val appContext = context.applicationContext
    private val crypto = ProfileCrypto()

    private val storeFile: File get() = File(appContext.filesDir, STORE_FILE)
    private val legacyPlaintextFile: File get() = File(appContext.filesDir, LEGACY_FILE)

    /** Load profiles; migrate legacy plaintext if present; never throw. */
    fun load(): List<DeviceProfile> {
        migrateLegacyPlaintext()
        if (!storeFile.exists()) return emptyList()
        return try {
            val json = crypto.decrypt(storeFile.readBytes()).toString(Charsets.UTF_8)
            parseArray(json)
        } catch (_: Exception) {
            emptyList()   // corrupted/undecryptable -> start clean rather than crash
        }
    }

    fun save(profiles: List<DeviceProfile>) {
        try {
            if (profiles.isEmpty()) { storeFile.delete(); return }
            val json = toJsonArray(profiles).toString()
            storeFile.writeBytes(crypto.encrypt(json.toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) { /* honest: swallow persistence errors; UI still shows in-memory */ }
    }

    /** Migrate original plaintext z24_profiles.json once, then delete it. */
    private fun migrateLegacyPlaintext() {
        if (!legacyPlaintextFile.exists()) return
        try {
            val profiles = parseArray(legacyPlaintextFile.readText(Charsets.UTF_8))
            if (profiles.isNotEmpty()) save(profiles)
        } catch (_: Exception) {
        } finally {
            legacyPlaintextFile.delete()
        }
    }

    // ---- Shared shape (same JSON as original) ----
    private fun parseArray(json: String): List<DeviceProfile> {
        val arr = JSONArray(json)
        val out = mutableListOf<DeviceProfile>()
        for (i in 0 until arr.length()) out.add(DeviceProfile.fromJson(arr.getJSONObject(i), DEFAULT_URL))
        return out
    }

    fun toJsonArray(profiles: List<DeviceProfile>): JSONArray {
        val arr = JSONArray(); profiles.forEach { arr.put(it.toJson()) }; return arr
    }

    /** Parse a single imported profile file (original importProfileFromUri). */
    fun parseSingleProfile(json: String): DeviceProfile? =
        runCatching { DeviceProfile.fromJson(JSONObject(json), DEFAULT_URL) }.getOrNull()

    /** Write a temporary PLAINTEXT export file for user-initiated sharing (cleared by caller/OS). */
    fun writeShareFile(profile: DeviceProfile, includeSecrets: Boolean): File {
        val dir = File(appContext.cacheDir, "profiles").apply { mkdirs() }
        val safe = profile.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "profile" }
        val file = File(dir, "${safe}_z24.json")
        val json = profile.toJson()
        if (!includeSecrets) {
            json.remove("password"); json.remove("num_id"); json.remove("mdk"); json.remove("device_key"); json.remove("cookies")
        }
        file.writeText(json.toString(2), Charsets.UTF_8)
        return file
    }

    companion object {
        const val STORE_FILE = "profiles.enc"
        const val LEGACY_FILE = "z24_profiles.json"   // original plaintext name
        const val DEFAULT_URL = "https://student.metmans.edu.eg/home"
    }
}
