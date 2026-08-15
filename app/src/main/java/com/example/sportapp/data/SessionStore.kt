package com.example.sportapp.data

import android.content.Context

/** Persists the logged-in user id (auto-login) and the remembered username (fingerprint one-tap login). */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("sport_app_session", Context.MODE_PRIVATE)

    /** Currently logged-in user id; null means logged out. Used to restore the session on app start. */
    var loggedInUserId: Long?
        get() = if (prefs.contains(KEY_USER_ID)) prefs.getLong(KEY_USER_ID, -1L).takeIf { it >= 0 } else null
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_USER_ID) else putLong(KEY_USER_ID, value)
            }.apply()
        }

    /** Last successfully logged-in username, kept after logout so the fingerprint button can offer one-tap login. */
    var rememberedUsername: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_USERNAME) else putString(KEY_USERNAME, value)
            }.apply()
        }

    /** Recently logged-in usernames, newest first (used by the login screen for fast user switching). */
    fun recentUsers(): List<String> =
        prefs.getString(KEY_RECENT, "")!!.split("\n").filter { it.isNotBlank() }

    fun addRecentUser(username: String) {
        val list = recentUsers().toMutableList().apply { remove(username) }
        list.add(0, username)
        prefs.edit().putString(KEY_RECENT, list.joinToString("\n")).apply()
    }

    private companion object {
        const val KEY_USER_ID = "logged_in_user_id"
        const val KEY_USERNAME = "remembered_username"
        const val KEY_RECENT = "recent_users"
    }
}
