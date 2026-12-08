package dev.lorenz.glassesreader

import android.content.Context
import dev.lorenz.glassesreader.core.GlassesLink
import kotlinx.coroutines.CoroutineScope

/** The "rokid" flavor: Rokid Glasses through the phone-side CXR-M SDK. */
object GlassesSupport : GlassesFactory {
    override val available = true
    override val name = "Rokid CXR-M"

    override fun create(context: Context, settings: Settings, scope: CoroutineScope): GlassesLink =
        CxrGlassesLink(context.applicationContext, settings, scope).also { it.connect() }

    override fun release(link: GlassesLink) {
        (link as? CxrGlassesLink)?.release()
    }
}
