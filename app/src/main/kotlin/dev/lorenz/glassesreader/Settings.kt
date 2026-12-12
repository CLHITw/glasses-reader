package dev.lorenz.glassesreader

import android.content.Context
import dev.lorenz.glassesreader.core.AskRequest
import dev.lorenz.glassesreader.core.ClaudeVisionClient
import dev.lorenz.glassesreader.core.Paginator
import dev.lorenz.glassesreader.core.ReadMode
import dev.lorenz.glassesreader.core.ReaderSession
import dev.lorenz.glassesreader.core.VisionClient
import dev.lorenz.glassesreader.core.VisionException
import java.io.File

/**
 * App settings in private SharedPreferences. The Claude API key is typed in by the user and only
 * ever stored on the phone; it is not part of the source code or the APK.
 */
class Settings(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("api_key", "").orEmpty()
        set(v) = prefs.edit().putString("api_key", v.trim()).apply()

    var model: String
        get() = prefs.getString("model", ClaudeVisionClient.DEFAULT_MODEL)!!
        set(v) = prefs.edit().putString("model", v).apply()

    var mode: ReadMode
        get() = runCatching { ReadMode.valueOf(prefs.getString("mode", "EXPLAIN")!!) }.getOrDefault(ReadMode.EXPLAIN)
        set(v) = prefs.edit().putString("mode", v.name).apply()

    /** Optional fixed question; when set it replaces the mode's preset prompt. */
    var question: String
        get() = prefs.getString("question", "").orEmpty()
        set(v) = prefs.edit().putString("question", v).apply()

    var answerLanguage: String
        get() = prefs.getString("answer_language", "Chinese (简体中文)")!!
        set(v) = prefs.edit().putString("answer_language", v).apply()

    var columnsPerLine: Int
        get() = prefs.getInt("columns", 28)
        set(v) = prefs.edit().putInt("columns", v.coerceIn(8, 80)).apply()

    var linesPerPage: Int
        get() = prefs.getInt("lines", 4)
        set(v) = prefs.edit().putInt("lines", v.coerceIn(1, 12)).apply()

    var screenTimeoutSec: Int
        get() = prefs.getInt("timeout_sec", 30)
        set(v) = prefs.edit().putInt("timeout_sec", v.coerceIn(0, 120)).apply()

    /** A press held at least this long counts as a long press. */
    var longPressMs: Int
        get() = prefs.getInt("long_press_ms", 600)
        set(v) = prefs.edit().putInt("long_press_ms", v.coerceIn(200, 3000)).apply()

    /** Rokid: the glasses' own camera button also sends the photo to Claude. */
    var cameraButtonAsks: Boolean
        get() = prefs.getBoolean("camera_button_asks", true)
        set(v) = prefs.edit().putBoolean("camera_button_asks", v).apply()

    // --- Rokid ---------------------------------------------------------------------------
    var rokidClientId: String
        get() = prefs.getString("rokid_client_id", "").orEmpty()
        set(v) = prefs.edit().putString("rokid_client_id", v.trim()).apply()

    var rokidAccessKey: String
        get() = prefs.getString("rokid_access_key", "").orEmpty()
        set(v) = prefs.edit().putString("rokid_access_key", v.trim()).apply()

    var rokidClientSecret: String
        get() = prefs.getString("rokid_client_secret", "").orEmpty()
        set(v) = prefs.edit().putString("rokid_client_secret", v.trim()).apply()

    var rokidSocketUuid: String
        get() = prefs.getString("rokid_socket_uuid", "").orEmpty()
        set(v) = prefs.edit().putString("rokid_socket_uuid", v).apply()

    var rokidMac: String
        get() = prefs.getString("rokid_mac", "").orEmpty()
        set(v) = prefs.edit().putString("rokid_mac", v).apply()

    /** Optional device authentication file (.lc); Rokid only issues it to enterprise partners. */
    val rokidAuthFile: File get() = File(app.filesDir, "rokid_auth.lc")

    fun clearPairing() {
        prefs.edit().remove("rokid_socket_uuid").remove("rokid_mac").apply()
    }

    fun visionClient(): VisionClient {
        val key = apiKey
        val model = model
        if (key.isBlank()) return VisionClient { _, _ -> throw VisionException("请先在设置里填 Claude API key") }
        return ClaudeVisionClient(apiKey = key, model = model)
    }

    fun request() = AskRequest(mode = mode, question = question.ifBlank { null }, answerLanguage = answerLanguage)

    fun paginator() = Paginator(columnsPerLine, linesPerPage)

    /** Copies the current settings into a running session. */
    fun applyTo(session: ReaderSession) {
        session.paginator = paginator()
        session.request = request()
        session.screenTimeoutMs = screenTimeoutSec * 1000L
    }
}
