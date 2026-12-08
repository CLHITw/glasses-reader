package dev.lorenz.glassesreader

import android.content.Context
import dev.lorenz.glassesreader.core.GlassesLink
import dev.lorenz.glassesreader.core.ReaderSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Creates the real-glasses link. Each build flavor provides one `GlassesSupport` object. */
interface GlassesFactory {
    /** False in the "phone" flavor, which has no glasses SDK. */
    val available: Boolean
    val name: String
    fun create(context: Context, settings: Settings, scope: CoroutineScope): GlassesLink
    fun release(link: GlassesLink) {}
}

/** Shared between [ReaderService] and the UI. */
object GlassesRuntime {
    val session = MutableStateFlow<ReaderSession?>(null)
    val link = MutableStateFlow<GlassesLink?>(null)

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    fun log(msg: String) {
        android.util.Log.i("GlassesReader", msg)
        _log.value = (_log.value + "${fmt.format(Date())}  $msg").takeLast(50)
    }
}
