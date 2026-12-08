package dev.lorenz.glassesreader

import android.content.Context
import dev.lorenz.glassesreader.core.GlassesLink
import kotlinx.coroutines.CoroutineScope

/** The "phone" flavor has no glasses SDK: test mode only. */
object GlassesSupport : GlassesFactory {
    override val available = false
    override val name = "无眼镜支持"
    override fun create(context: Context, settings: Settings, scope: CoroutineScope): GlassesLink =
        throw UnsupportedOperationException("这个版本不含眼镜支持，请安装 rokid 版 APK")
}
