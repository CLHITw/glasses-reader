package dev.lorenz.glassesreader

import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import dev.lorenz.glassesreader.core.GlassesLink
import dev.lorenz.glassesreader.core.KeyPress
import dev.lorenz.glassesreader.core.LinkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What the (real or simulated) lens currently shows. */
data class LensContent(val text: String = "", val footer: String? = null, val on: Boolean = false)

/**
 * Test mode: the phone plays the glasses. The phone camera takes the photo, on-screen buttons
 * stand in for the temple button, and a panel in the app stands in for the lens.
 */
class PhoneGlassesLink : GlassesLink {
    override val connection: StateFlow<LinkState> = MutableStateFlow(LinkState.CONNECTED)

    private val _keys = MutableSharedFlow<KeyPress>(extraBufferCapacity = 8)
    override val keys: SharedFlow<KeyPress> = _keys

    private val _lens = MutableStateFlow(LensContent())
    val lens: StateFlow<LensContent> = _lens

    /** Set by the camera preview once CameraX is bound. */
    @Volatile var imageCapture: ImageCapture? = null

    private val executor = Executors.newSingleThreadExecutor()

    fun press(key: KeyPress) { _keys.tryEmit(key) }

    override suspend fun capturePhoto(): ByteArray {
        val capture = imageCapture ?: throw IllegalStateException("相机未就绪")
        val (bytes, rotation) = suspendCancellableCoroutine<Pair<ByteArray, Int>> { cont ->
            capture.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val buf = image.planes[0].buffer
                        val data = ByteArray(buf.remaining()).also { buf.get(it) }
                        cont.resume(data to image.imageInfo.rotationDegrees)
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    cont.resumeWithException(IllegalStateException("拍照失败：${exception.message}", exception))
                }
            })
        }
        return withContext(Dispatchers.Default) { Images.prepare(bytes, rotation) }
    }

    override suspend fun show(text: String, footer: String?) {
        _lens.value = LensContent(text, footer, on = true)
    }

    override suspend fun screenOff() {
        _lens.value = _lens.value.copy(on = false)
    }
}
