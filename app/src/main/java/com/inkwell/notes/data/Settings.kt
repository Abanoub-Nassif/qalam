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

    /** Salt and hash of the PIN. Empty means the app opens straight away. */
    var pinSalt: String
        get() = prefs.getString("pin_salt", "").orEmpty()
        set(value) = prefs.edit().putString("pin_salt", value).apply()

    var pinHash: String
        get() = prefs.getString("pin_hash", "").orEmpty()
        set(value) = prefs.edit().putString("pin_hash", value).apply()

    val hasPin: Boolean get() = pinHash.isNotEmpty() && pinSalt.isNotEmpty()

    fun setPin(pin: String) {
        val salt = Lock.newSalt()
        pinSalt = salt
        pinHash = Lock.hash(pin, salt)
    }

    fun clearPin() {
        pinSalt = ""
        pinHash = ""
    }

    fun pinMatches(pin: String): Boolean = Lock.matches(pin, pinSalt, pinHash)

    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}
