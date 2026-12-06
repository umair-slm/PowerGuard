package com.pixel.powerguard.detection

import android.content.res.AssetManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Singleton

/**
 * Holds the current [DetectionRules] as a StateFlow so both the accessibility
 * service and the keyword editor see updates instantly.
 *
 * Precedence: user file (filesDir/detection_rules.json) > bundled assets
 * copy. The assets copy ships with the APK; the user file is created on
 * first load and is what the in-app editor writes to.
 *
 * Constructed via AppModule (needs File + AssetManager, which Hilt cannot
 * inject by constructor alone).
 */
@Singleton
class DetectionRulesRepository(
    private val file: File,
    private val assets: AssetManager,
) {
    private val _rules = MutableStateFlow(DetectionRules.DEFAULT)
    val rules: StateFlow<DetectionRules> = _rules.asStateFlow()

    @Volatile
    private var loaded = false

    /** Loads rules once; safe to call from the service on every event. */
    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val defaultJson = assets.open("detection_rules.json").bufferedReader().use { it.readText() }
        _rules.value = DetectionRules.load(file, defaultJson)
    }

    /** Reloads from disk after the editor saved a new version. */
    @Synchronized
    fun reload() {
        val defaultJson = assets.open("detection_rules.json").bufferedReader().use { it.readText() }
        _rules.value = DetectionRules.load(file, defaultJson)
    }

    /** Current snapshot for non-flow consumers. */
    fun current(): DetectionRules {
        ensureLoaded()
        return _rules.value
    }

    /** Writes [rules] to the user file and publishes it. */
    @Synchronized
    fun save(rules: DetectionRules) {
        file.parentFile?.mkdirs()
        file.writeText(toJson(rules))
        _rules.value = rules
        loaded = true
    }

    /** Deletes the user file so the next load falls back to assets. */
    @Synchronized
    fun resetToDefaults() {
        file.delete()
        loaded = false
        ensureLoaded()
    }

    /** Serializes rules back to the JSON document shape. */
    fun toJson(rules: DetectionRules): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"version\": ").append(rules.version).append(",\n")
        sb.append("  \"packages\": [").append(rules.packages.joinToString(",") { "\"$it\"" }).append("],\n")
        sb.append("  \"windowTitles\": [").append(rules.windowTitles.joinToString(",") { "\"$it\"" }).append("],\n")
        sb.append("  \"text\": [")
        sb.append(rules.text.entries.joinToString(",") { (lang, values) ->
            "{\"lang\": \"$lang\", \"values\": [" + values.joinToString(",") { "\"$it\"" } + "]}"
        })
        sb.append("],\n")
        sb.append("  \"strongKeywords\": [").append(rules.strongKeywords.joinToString(",") { "\"$it\"" }).append("],\n")
        sb.append("  \"weakKeywords\": [").append(rules.weakKeywords.joinToString(",") { "\"$it\"" }).append("]\n")
        sb.append("}")
        return sb.toString()
    }
}
