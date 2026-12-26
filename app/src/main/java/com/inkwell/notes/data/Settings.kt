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

    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}
