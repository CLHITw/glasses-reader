package dev.lorenz.glassesreader.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the reader needs from a pair of glasses. Swappable: the Rokid CXR-M SDK, a
 * CxrGlobal (CXR-L) wrapper, or the phone itself in test mode.
 */
interface GlassesLink {
    val connection: StateFlow<LinkState>

    /** Button presses on the glasses (or the on-screen buttons in test mode). */
    val keys: Flow<KeyPress>

    /** Takes one photo and returns JPEG bytes. Throws on failure. */
    suspend fun capturePhoto(): ByteArray

    /** Shows one page of text on the lens. [footer] is e.g. "2/3". */
    suspend fun show(text: String, footer: String? = null)

    /** Turns the display off (or hides the reader overlay). */
    suspend fun screenOff()
}

enum class LinkState { DISCONNECTED, CONNECTING, CONNECTED }

enum class KeyPress { SHORT, LONG }
