package com.pixel.powerguard.detection

import org.json.JSONObject
import java.io.File

/**
 * Serializable detection rules for the system power menu.
 *
 * Kept in JSON (assets/detection_rules.json on first run; an editable copy in
 * the app's private files dir afterwards) so the match list can be updated
 * without a code change — including by the in-app keyword editor.
 */
data class DetectionRules(
    val version: Int,
    val packages: List<String>,
    val windowTitles: List<String>,
    /** language -> list of keywords (visible text / contentDescription). */
    val text: Map<String, List<String>>,
    val strongKeywords: List<String>,
    val weakKeywords: List<String>,
) {
    /** Every text keyword in one flat, normalized (lowercase, NFC) list. */
    val allTextKeywords: List<String> by lazy {
        text.values.flatten().map { normalize(it) }.distinct()
    }

    companion object {

        /** Case-folds, strips diacritics-insensitive whitespace and NFC-normalizes. */
        fun normalize(value: String): String =
            java.text.Normalizer.normalize(value.trim(), java.text.Normalizer.Form.NFC)
                .lowercase()

        /** Parses the JSON document; falls back to [fallback] on any error. */
        fun fromJson(json: String, fallback: DetectionRules? = null): DetectionRules {
            return try {
                val root = JSONObject(json)
                val text = mutableMapOf<String, List<String>>()
                val textArray = root.optJSONArray("text") ?: org.json.JSONArray()
                for (i in 0 until textArray.length()) {
                    val entry = textArray.getJSONObject(i)
                    val lang = entry.optString("lang", "en")
                    val values = mutableListOf<String>()
                    val arr = entry.optJSONArray("values") ?: continue
                    for (j in 0 until arr.length()) values.add(arr.getString(j))
                    text[lang] = values
                }
                DetectionRules(
                    version = root.optInt("version", 1),
                    packages = stringList(root.optJSONArray("packages")) ?: listOf("com.android.systemui"),
                    windowTitles = stringList(root.optJSONArray("windowTitles")) ?: emptyList(),
                    text = text,
                    strongKeywords = stringList(root.optJSONArray("strongKeywords")) ?: emptyList(),
                    weakKeywords = stringList(root.optJSONArray("weakKeywords")) ?: emptyList(),
                )
            } catch (t: Throwable) {
                fallback ?: DEFAULT
            }
        }

        private fun stringList(array: org.json.JSONArray?): List<String>? {
            if (array == null) return null
            return (0 until array.length()).map { array.getString(it) }
        }

        /** Built-in defaults, identical to assets/detection_rules.json. */
        val DEFAULT = DetectionRules(
            version = 4,
            packages = listOf("com.android.systemui"),
            windowTitles = listOf(
                "com.android.systemui.power.PowerDialog",
                "com.android.systemui.globalactions.GlobalActionsDialog",
                "com.android.systemui.globalactions.GlobalActionsComponent",
                "PowerDialog",
                "GlobalActionsDialog",
                "globalactions",
                "power menu",
            ),
            text = mapOf(
                "en" to listOf("Power off", "Restart", "Shut down", "Power menu", "Emergency", "Lockdown mode", "Lockdown"),
                "ur" to listOf("دوبارہ چالیں", "ری سٹارٹ", "بجلی بند کریں", "ایمرجنسی"),
                "hi" to listOf("पावर बंद करें", "रीस्टार्ट", "फिर से चालू करें", "आपातकाल"),
            ),
            strongKeywords = listOf("Power off", "Shut down", "بجلی بند کریں", "पावर बंद करें"),
            weakKeywords = listOf("Emergency", "Lockdown", "ایمرجنسی", "आपातकाल"),
        )

        /**
         * Loads rules from [file]; if missing or corrupt, copies [defaultJson]
         * (read from assets by the caller) into it and returns the parsed result.
         */
        fun load(file: File, defaultJson: String): DetectionRules {
            return if (file.exists()) {
                val parsed = fromJson(file.readText(), null)
                if (parsed.version >= DEFAULT.version) parsed else {
                    // Older local copy: refresh it from assets.
                    file.writeText(defaultJson)
                    fromJson(defaultJson)
                }
                // A corrupt local file falls back to defaults (fromJson fallback).
            } else {
                file.parentFile?.mkdirs()
                file.writeText(defaultJson)
                fromJson(defaultJson)
            }
        }
    }
}
