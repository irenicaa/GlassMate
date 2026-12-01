package pro.irenica.glass.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import pro.irenica.glass.core.Settings

/** Portable backup of user-facing preferences. Authentication and service secrets are excluded. */
class SettingsBackup(context: Context) {
    private val appContext = context.applicationContext

    fun export(uri: Uri) {
        val files = JSONObject()
        BACKUP_FILES.forEach { file ->
            val values = JSONObject()
            appContext.getSharedPreferences(file, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (key !in SECRET_KEYS) values.put(key, encode(value))
            }
            files.put(file, values)
        }
        val root = JSONObject().put("format", FORMAT).put("preferences", files)
        requireNotNull(appContext.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
            it.write(root.toString(2))
        }
    }

    fun restore(uri: Uri) {
        val text = requireNotNull(appContext.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        require(root.getInt("format") == FORMAT) { "Unsupported backup format" }
        val files = root.getJSONObject("preferences")
        BACKUP_FILES.forEach { file ->
            if (!files.has(file)) return@forEach
            val values = files.getJSONObject(file)
            val preferences = appContext.getSharedPreferences(file, Context.MODE_PRIVATE)
            val secrets = SECRET_KEYS.associateWith { preferences.getString(it, null) }
            val editor = preferences.edit().clear()
            values.keys().forEach { key ->
                if (key !in SECRET_KEYS) decodeInto(editor, key, values.getJSONObject(key))
            }
            secrets.forEach { (key, value) -> if (value != null) editor.putString(key, value) }
            check(editor.commit()) { "Could not restore $file" }
        }
    }

    private fun encode(value: Any?): JSONObject = when (value) {
        is Boolean -> JSONObject().put("type", "boolean").put("value", value)
        is Int -> JSONObject().put("type", "int").put("value", value)
        is Long -> JSONObject().put("type", "long").put("value", value)
        is Float -> JSONObject().put("type", "float").put("value", value.toDouble())
        is Set<*> -> JSONObject().put("type", "strings").put("value", JSONArray(value.filterIsInstance<String>()))
        else -> JSONObject().put("type", "string").put("value", value?.toString().orEmpty())
    }

    private fun decodeInto(editor: SharedPreferences.Editor, key: String, encoded: JSONObject) {
        when (encoded.getString("type")) {
            "boolean" -> editor.putBoolean(key, encoded.getBoolean("value"))
            "int" -> editor.putInt(key, encoded.getInt("value"))
            "long" -> editor.putLong(key, encoded.getLong("value"))
            "float" -> editor.putFloat(key, encoded.getDouble("value").toFloat())
            "strings" -> encoded.getJSONArray("value").let { array ->
                editor.putStringSet(key, (0 until array.length()).map(array::getString).toSet())
            }
            "string" -> editor.putString(key, encoded.getString("value"))
            else -> error("Unknown preference type for $key")
        }
    }

    companion object {
        private const val FORMAT = 1
        private val BACKUP_FILES = listOf("glassmate", "media_sync", "allowed_contacts")
        private val SECRET_KEYS = setOf(Settings.CONNECTION_KEY)
    }
}
