package com.bharatinfohub.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.bharatPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "bharat_info_hub_prefs"
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun fromName(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

data class FavoriteEntry(
    val type: String, // PIN | IFSC | WEATHER | MANDI | UP_KHATA | ECOURTS
    val key: String,
    val title: String,
    val subtitle: String = ""
)

data class UserPreferences(
    val isHindi: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val selectedStateEn: String = "Uttar Pradesh",
    val selectedDistrict: String = "Pratapgarh",
    val recentSearches: List<String> = emptyList(),
    val favorites: List<FavoriteEntry> = emptyList()
)

class UserPreferencesStore(private val context: Context) {

    private object Keys {
        val IS_HINDI = booleanPreferencesKey("is_hindi")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SELECTED_STATE = stringPreferencesKey("selected_state_en")
        val SELECTED_DISTRICT = stringPreferencesKey("selected_district")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
        val FAVORITES = stringPreferencesKey("favorites_json")
    }

    val preferencesFlow: Flow<UserPreferences> = context.bharatPrefsDataStore.data.map { prefs ->
        UserPreferences(
            isHindi = prefs[Keys.IS_HINDI] ?: false,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            selectedStateEn = prefs[Keys.SELECTED_STATE]?.takeIf { it.isNotBlank() } ?: "Uttar Pradesh",
            selectedDistrict = prefs[Keys.SELECTED_DISTRICT]?.takeIf { it.isNotBlank() } ?: "Pratapgarh",
            recentSearches = decodeRecentList(prefs[Keys.RECENT_SEARCHES]),
            favorites = decodeFavorites(prefs[Keys.FAVORITES])
        )
    }

    suspend fun setHindi(isHindi: Boolean) {
        context.bharatPrefsDataStore.edit { it[Keys.IS_HINDI] = isHindi }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.bharatPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLocation(stateEn: String, district: String) {
        context.bharatPrefsDataStore.edit {
            it[Keys.SELECTED_STATE] = stateEn
            it[Keys.SELECTED_DISTRICT] = district
        }
    }

    suspend fun addRecentSearch(entry: String, maxItems: Int = 10) {
        val clean = entry.trim()
        if (clean.isEmpty()) return
        context.bharatPrefsDataStore.edit { prefs ->
            val current = decodeRecentList(prefs[Keys.RECENT_SEARCHES]).toMutableList()
            current.removeAll { it.equals(clean, ignoreCase = true) }
            current.add(0, clean)
            prefs[Keys.RECENT_SEARCHES] = encodeRecentList(current.take(maxItems))
        }
    }

    suspend fun clearRecentSearches() {
        context.bharatPrefsDataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }

    suspend fun toggleFavorite(item: FavoriteEntry, maxItems: Int = 25) {
        context.bharatPrefsDataStore.edit { prefs ->
            val current = decodeFavorites(prefs[Keys.FAVORITES]).toMutableList()
            val idx = current.indexOfFirst { it.type == item.type && it.key == item.key }
            if (idx >= 0) {
                current.removeAt(idx)
            } else {
                current.add(0, item)
            }
            prefs[Keys.FAVORITES] = encodeFavorites(current.take(maxItems))
        }
    }

    companion object {
        private fun decodeRecentList(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }

        private fun encodeRecentList(list: List<String>): String =
            JSONArray().apply { list.forEach { put(it) } }.toString()

        private fun decodeFavorites(raw: String?): List<FavoriteEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val type = o.optString("type")
                    val key = o.optString("key")
                    val title = o.optString("title")
                    if (type.isBlank() || key.isBlank()) null
                    else FavoriteEntry(type, key, title.ifBlank { key }, o.optString("subtitle"))
                }
            }.getOrDefault(emptyList())
        }

        private fun encodeFavorites(list: List<FavoriteEntry>): String =
            JSONArray().apply {
                list.forEach { item ->
                    put(
                        JSONObject().apply {
                            put("type", item.type)
                            put("key", item.key)
                            put("title", item.title)
                            put("subtitle", item.subtitle)
                        }
                    )
                }
            }.toString()
    }
}
