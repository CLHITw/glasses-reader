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

    fun connect() {
        _connection.value = LinkState.CONNECTING
        if (settings.rokidSocketUuid.isNotEmpty() && settings.rokidMac.isNotEmpty()) {
            connectSaved()
        } else {
            scanAndPair()
        }
    }

    private fun connectSaved() {
        val auth = settings.rokidAuthFile
        if (!auth.exists()) {
            GlassesRuntime.log("缺少 Rokid 设备认证文件（设置里导入 .lc 文件）")
            _connection.value = LinkState.DISCONNECTED
            return
        }
        if (settings.rokidClientSecret.isBlank()) {
            GlassesRuntime.log("缺少 Rokid client secret（设置里填写）")
            _connection.value = LinkState.DISCONNECTED
            return
        }
        GlassesRuntime.log("连接 ${settings.rokidMac} …")
        api.connectBluetooth(
            context,
            settings.rokidSocketUuid,
            settings.rokidMac,
            bluetoothCallback,
            auth.readBytes(),
            settings.rokidClientSecret,
        )
    }

    private fun scanAndPair() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            GlassesRuntime.log("蓝牙不可用，请打开蓝牙")
            _connection.value = LinkState.DISCONNECTED
            return
        }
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
