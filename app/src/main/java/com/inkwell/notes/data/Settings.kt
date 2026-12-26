package com.inkwell.notes.data

import android.content.Context

/**
 * Small on-device settings. The Gemini key lives here, in the app's private storage, and is never
 * written to the repository or sent anywhere except Google's endpoint.
 */
class Settings(context: Context) {

    private val prefs = context.getSharedPreferences("inkwell", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = prefs.getString("gemini_key", "").orEmpty()
        set(value) = prefs.edit().putString("gemini_key", value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", DEFAULT_MODEL).orEmpty()
        set(value) = prefs.edit().putString("gemini_model", value.trim().ifEmpty { DEFAULT_MODEL }).apply()

    /** Set once the user has read and accepted what leaves the phone for transcription. */
    var geminiConsent: Boolean
        get() = prefs.getBoolean("gemini_consent", false)
        set(value) = prefs.edit().putBoolean("gemini_consent", value).apply()

    /** When on, only a stylus writes: a finger or a resting palm never leaves a mark. */
    var penOnly: Boolean
        get() = prefs.getBoolean("pen_only", false)
        set(value) = prefs.edit().putBoolean("pen_only", value).apply()

    var readingFontSp: Int
        get() = prefs.getInt("reading_font", 17)
        set(value) = prefs.edit().putInt("reading_font", value).apply()

    /**
     * Salt and hash of the PIN, kept in one value so they can never be written apart. Present means
     * locked: a damaged entry still locks the app instead of quietly opening it.
     */
    private var pinEntry: String
        get() = prefs.getString("pin", "").orEmpty()
        set(value) = prefs.edit().putString("pin", value).apply()

    val hasPin: Boolean get() = pinEntry.isNotEmpty()

    /** True when the stored PIN cannot be read at all, so the lock screen can say so plainly. */
    val pinDamaged: Boolean
        get() {
            val parts = pinEntry.split(':')
            return pinEntry.isNotEmpty() && (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty())
        }

    fun setPin(pin: String) {
        val salt = Lock.newSalt()
        pinEntry = "$salt:${Lock.hash(pin, salt)}"
    }

    fun clearPin() {
        pinEntry = ""
    }

    fun pinMatches(pin: String): Boolean {
        val parts = pinEntry.split(':')
        if (parts.size != 2) return false
        return Lock.matches(pin, parts[0], parts[1])
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}
