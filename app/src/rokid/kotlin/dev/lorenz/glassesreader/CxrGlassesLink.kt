package dev.lorenz.glassesreader

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.rokid.cxr.client.extend.CxrApi
import com.rokid.cxr.client.extend.callbacks.BluetoothStatusCallback
import com.rokid.cxr.client.extend.callbacks.PhotoResultCallback
import com.rokid.cxr.client.extend.listeners.AiEventListener
import com.rokid.cxr.client.extend.listeners.GlassStatusUpdateListener
import com.rokid.cxr.client.extend.listeners.MediaFilesUpdateListener
import com.rokid.cxr.client.extend.listeners.ScreenStatusUpdateListener
import com.rokid.cxr.client.utils.ValueUtil
import dev.lorenz.glassesreader.core.GlassesLink
import dev.lorenz.glassesreader.core.KeyPress
import dev.lorenz.glassesreader.core.LinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Rokid Glasses (RV101) over the phone-side CXR-M SDK.
 *
 *  - Pairing: BLE scan for the glasses' service UUID, then `initBluetooth`; the SDK reports a
 *    socket UUID + MAC address, which are saved so later starts go straight to `connectBluetooth`.
 *  - Input: the AI key on the temple (`AiEventListener`). Press length decides short/long.
 *  - Camera: `takeGlassPhotoGlobal`.
 *  - Display: the AI-assistant answer card (`sendTtsContent`).
 *
 * Not yet tested on hardware: the glasses had not arrived when this was written.
 */
@SuppressLint("MissingPermission")
class CxrGlassesLink(
    private val context: Context,
    private val settings: Settings,
    private val scope: CoroutineScope,
) : GlassesLink {
    private val api: CxrApi = CxrApi.getInstance()

    private val _connection = MutableStateFlow(LinkState.DISCONNECTED)
    override val connection: StateFlow<LinkState> = _connection

    private val _keys = MutableSharedFlow<KeyPress>(extraBufferCapacity = 8)
    override val keys: SharedFlow<KeyPress> = _keys

    private var keyDownAt = 0L
    private var longPressJob: Job? = null
    private var longPressFired = false

    private val bluetoothCallback = object : BluetoothStatusCallback {
        override fun onConnectionInfo(socketUuid: String?, macAddress: String?, rokidAccount: String?, glassesType: Int) {
            GlassesRuntime.log("配对信息：mac=$macAddress type=$glassesType")
            if (!socketUuid.isNullOrEmpty() && !macAddress.isNullOrEmpty()) {
                settings.rokidSocketUuid = socketUuid
                settings.rokidMac = macAddress
                connectSaved()
            }
        }

        override fun onConnected() {
            _connection.value = LinkState.CONNECTED
            GlassesRuntime.log("眼镜已连接")
            api.setAiEventListener(aiListener)
            api.setMediaFilesUpdateListener(mediaListener)
            api.setGlassStatusUpdateListener(statusListener)
            api.setScreenStatusUpdateListener(screenListener)
        }

        // Added in CXR-M 1.2.x: the glasses are connected, but to another phone/app as the active one.
        override fun onInActiveConnected(p0: String?, p1: String?) {
            GlassesRuntime.log("眼镜已连接但不是活动设备（$p0 / $p1），请在眼镜或 Rokid App 里切换到本机")
        }

        override fun onDisconnected() {
            _connection.value = LinkState.DISCONNECTED
            GlassesRuntime.log("眼镜已断开")
        }

        override fun onFailed(errorCode: ValueUtil.CxrBluetoothErrorCode?) {
            _connection.value = LinkState.DISCONNECTED
            GlassesRuntime.log("蓝牙连接失败：$errorCode")
        }
    }

    private val aiListener = object : AiEventListener {
        override fun onAiKeyDown() {
            GlassesRuntime.log("AI 键按下")
            keyDownAt = System.currentTimeMillis()
            longPressFired = false
            longPressJob?.cancel()
            // Some firmware may never send key-up; treat a held key as a long press.
            longPressJob = scope.launch {
                delay(settings.longPressMs.toLong())
                longPressFired = true
                _keys.emit(KeyPress.LONG)
            }
        }

        override fun onAiKeyUp() {
            longPressJob?.cancel()
            if (!longPressFired && keyDownAt > 0) _keys.tryEmit(KeyPress.SHORT)
            keyDownAt = 0
        }

        override fun onAiExit() {
            GlassesRuntime.log("眼镜退出了 AI 界面")
        }
    }

    /** When our own capture finished; media updates right after it are ours, not the user's. */
    @Volatile private var lastOwnCaptureAt = 0L
    @Volatile private var lastMediaTriggerAt = 0L

    /**
     * The glasses' own camera button (short press = photo) saves a photo on the glasses; the SDK
     * only tells us "media files changed". We use that as the trigger: take a photo over
     * Bluetooth and ask Claude.
     */
    private val mediaListener = MediaFilesUpdateListener {
        val now = System.currentTimeMillis()
        GlassesRuntime.log("眼镜媒体文件更新（拍照键？）")
        if (!settings.cameraButtonAsks) return@MediaFilesUpdateListener
        if (now - lastOwnCaptureAt < 5_000 || now - lastMediaTriggerAt < 3_000) return@MediaFilesUpdateListener
        lastMediaTriggerAt = now
        _keys.tryEmit(KeyPress.LONG)
    }

    /** Logged for now, to learn what the temple touch area reports on real hardware. */
    private val statusListener = object : GlassStatusUpdateListener {
        override fun onWearingStatusUpdated(p0: String?) { GlassesRuntime.log("佩戴状态：$p0") }
        override fun onGlassTempleStatusUpdated(p0: String?) { GlassesRuntime.log("镜腿事件：$p0") }
        override fun onGlassGlobalTtsStatusUpdated(p0: String?) { GlassesRuntime.log("TTS 状态：$p0") }
    }

    private val screenListener = ScreenStatusUpdateListener { on -> GlassesRuntime.log("屏幕：${if (on) "亮" else "灭"}") }

    fun connect() {
        _connection.value = LinkState.CONNECTING
        if (settings.rokidSocketUuid.isNotEmpty() && settings.rokidMac.isNotEmpty()) {
            connectSaved()
        } else {
            scanAndPair()
        }
    }

    private fun connectSaved() {
        val secret = settings.rokidClientSecret
        if (secret.isBlank()) {
            GlassesRuntime.log("缺少 Rokid Client Secret（设置里填写）")
            _connection.value = LinkState.DISCONNECTED
            return
        }
        if (settings.rokidClientId.isNotBlank()) api.updateRokidAccount(settings.rokidClientId)
        val auth = settings.rokidAuthFile
        if (auth.exists()) {
            // Mode A: device authentication file (.lc) bound to this glasses' SN.
            GlassesRuntime.log("连接 ${settings.rokidMac}（认证文件模式）…")
            api.connectBluetooth(context, settings.rokidSocketUuid, settings.rokidMac, bluetoothCallback, auth.readBytes(), secret)
        } else {
            // Mode B: no .lc file (Rokid only issues those to enterprise partners). Parameter use
            // taken from the open-source rokid-page-reader, which reports it working on hardware:
            // socket UUID = hyphenated client secret, key bytes = secret without hyphens, last
            // argument = access key.
            if (settings.rokidAccessKey.isBlank()) {
                GlassesRuntime.log("缺少 Rokid Accesskey（设置里填写）")
                _connection.value = LinkState.DISCONNECTED
                return
            }
            GlassesRuntime.log("连接 ${settings.rokidMac}（密钥模式）…")
            api.connectBluetooth(
                context, secret, settings.rokidMac, bluetoothCallback,
                secret.replace("-", "").toByteArray(), settings.rokidAccessKey,
            )
        }
    }

    private fun scanAndPair() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            GlassesRuntime.log("蓝牙不可用，请打开蓝牙")
            _connection.value = LinkState.DISCONNECTED
            return
        }
        // Glasses already paired in the phone's Bluetooth settings: use that device directly.
        adapter.bondedDevices
            ?.firstOrNull { (it.name ?: "").contains("rokid", ignoreCase = true) }
            ?.let { pair(it); return }
        GlassesRuntime.log("扫描眼镜中（请让眼镜进入配对模式）…")
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString(GLASSES_SERVICE_UUID)).build()
        val scanSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val callback = object : ScanCallback() {
            var found = false
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (found) return
                found = true
                scanner.stopScan(this)
                pair(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                GlassesRuntime.log("扫描失败：$errorCode")
                _connection.value = LinkState.DISCONNECTED
            }
        }
        scanner.startScan(listOf(filter), scanSettings, callback)
        scope.launch {
            delay(30_000)
            if (!callback.found) {
                runCatching { scanner.stopScan(callback) }
                GlassesRuntime.log("30 秒内没找到眼镜")
                _connection.value = LinkState.DISCONNECTED
            }
        }
    }

    private fun pair(device: BluetoothDevice) {
        GlassesRuntime.log("找到 ${device.name ?: device.address}，配对中…")
        api.initBluetooth(context, device, bluetoothCallback)
    }

    override suspend fun capturePhoto(): ByteArray {
        if (_connection.value != LinkState.CONNECTED) throw IllegalStateException("眼镜未连接")
        val jpeg = withTimeout(20_000) {
            suspendCancellableCoroutine<ByteArray> { cont ->
                val status = api.takeGlassPhotoGlobal(
                    PHOTO_WIDTH, PHOTO_HEIGHT, PHOTO_QUALITY,
                    object : PhotoResultCallback {
                        override fun onPhotoResult(status: ValueUtil.CxrStatus?, photo: ByteArray?) {
                            if (!cont.isActive) return
                            if (status == ValueUtil.CxrStatus.RESPONSE_SUCCEED && photo != null) cont.resume(photo)
                            else cont.resumeWithException(IllegalStateException("眼镜拍照失败：$status"))
                        }
                    },
                )
                if (status != ValueUtil.CxrStatus.REQUEST_SUCCEED && status != ValueUtil.CxrStatus.REQUEST_WAITING) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("拍照请求被拒：$status"))
                }
            }
        }
        lastOwnCaptureAt = System.currentTimeMillis()
        return withContext(Dispatchers.Default) { Images.prepare(jpeg) }
    }

    override suspend fun show(text: String, footer: String?) {
        val body = if (footer != null) "$text\n($footer)" else text
        api.sendTtsContent(body)
    }

    override suspend fun screenOff() {
        // Close the AI answer card, then switch the lens off.
        runCatching { api.notifyTtsAudioFinished() }
        api.notifyGlassScreenOff()
    }

    fun release() {
        runCatching { api.setAiEventListener(null) }
        runCatching { api.setMediaFilesUpdateListener(null) }
        runCatching { api.setGlassStatusUpdateListener(null) }
        runCatching { api.setScreenStatusUpdateListener(null) }
        runCatching { api.deinitBluetooth() }
        _connection.value = LinkState.DISCONNECTED
    }

    companion object {
        /** BLE service UUID the Rokid Glasses advertise while pairing. */
        const val GLASSES_SERVICE_UUID = "00009100-0000-1000-8000-00805f9b34fb"

        // 1280x720 is the largest size takeGlassPhotoGlobal accepts; small print needs it.
        const val PHOTO_WIDTH = 1280
        const val PHOTO_HEIGHT = 720
        const val PHOTO_QUALITY = 90
    }
}
