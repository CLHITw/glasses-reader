package dev.lorenz.glassesreader.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lorenz.glassesreader.MainActivity
import dev.lorenz.glassesreader.ReaderViewModel
import dev.lorenz.glassesreader.core.KeyPress
import dev.lorenz.glassesreader.core.ReaderSession

@Composable
fun TestScreen(vm: ReaderViewModel) {
    val context = LocalContext.current
    var cameraGranted by remember {
        mutableStateOf(MainActivity.missing(context, listOf(Manifest.permission.CAMERA)).isEmpty())
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
    LaunchedEffect(Unit) { if (!cameraGranted) askCamera.launch(Manifest.permission.CAMERA) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.askAboutImage(uri)
    }

    val lens by vm.phoneLink.lens.collectAsStateWithLifecycle()
    val state by vm.session.state.collectAsStateWithLifecycle()

    Column(
        Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "用手机代替眼镜：摄像头拍书页，下面的黑框模拟镜片。长按 = 拍新照提问；短按 = 翻页（最后一页再按会拍新照）；快速点两下短按 = 熄屏，熄屏后再按一下 = 亮屏。",
            style = MaterialTheme.typography.bodySmall,
        )
        Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            if (cameraGranted) CameraPreview(vm) else Text("需要相机权限")
        }
        LensPanel(lens)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { vm.phoneLink.press(KeyPress.LONG) }, modifier = Modifier.weight(1f)) { Text("长按：拍照提问") }
            OutlinedButton(onClick = { vm.phoneLink.press(KeyPress.SHORT) }, modifier = Modifier.weight(1f)) { Text("短按：翻页 · 双击：熄屏") }
        }
        OutlinedButton(
            onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("从相册选一张书页照片") }

        Text(statusText(state), style = MaterialTheme.typography.labelLarge)
        if (state is ReaderSession.State.Showing) {
            Text("完整回答：", style = MaterialTheme.typography.labelMedium)
            Text((state as ReaderSession.State.Showing).answer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

fun statusText(state: ReaderSession.State): String = when (state) {
    ReaderSession.State.Idle -> "就绪"
    ReaderSession.State.Capturing -> "拍照中…"
    ReaderSession.State.Thinking -> "等待 Claude 回答…"
    is ReaderSession.State.Showing -> "第 ${state.index + 1}/${state.pages.size} 页"
    is ReaderSession.State.Failed -> "出错：${state.message}"
}

@Composable
private fun CameraPreview(vm: ReaderViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            val p = providerFuture.get()
            provider = p
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            p.unbindAll()
            p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            vm.phoneLink.imageCapture = capture
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            vm.phoneLink.imageCapture = null
            provider?.unbindAll()
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth().height(260.dp))
}
