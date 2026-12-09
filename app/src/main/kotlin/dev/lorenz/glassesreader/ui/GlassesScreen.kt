package dev.lorenz.glassesreader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.lorenz.glassesreader.GlassesRuntime
import dev.lorenz.glassesreader.GlassesSupport
import dev.lorenz.glassesreader.MainActivity
import dev.lorenz.glassesreader.ReaderService
import dev.lorenz.glassesreader.Settings
import dev.lorenz.glassesreader.core.LinkState
import dev.lorenz.glassesreader.core.ReaderSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun GlassesScreen(settings: Settings) {
    val context = LocalContext.current
    Column(
        Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!GlassesSupport.available) {
            Text("这个版本只有测试模式。连接眼镜请安装 rokid 版 APK。")
            return@Column
        }
        val session by GlassesRuntime.session.collectAsState()
        val link by GlassesRuntime.link.collectAsState()
        val linkState by (link?.connection ?: MutableStateFlow(LinkState.DISCONNECTED)).collectAsState()
        val state by remember(session) {
            GlassesRuntime.session.flatMapLatest { it?.state ?: flowOf(ReaderSession.State.Idle) }
        }.collectAsState(ReaderSession.State.Idle)
        val log by GlassesRuntime.log.collectAsState()

        val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.all { it }) ReaderService.start(context)
            else GlassesRuntime.log("缺少蓝牙/通知权限，无法连接眼镜")
        }

        Text("长按镜腿按键：拍照并问 Claude；短按：翻页；双击：熄屏。手机锁屏后也会继续运行。", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session == null) {
                Button(onClick = {
                    val missing = MainActivity.missing(context, MainActivity.glassesPermissions)
                    if (missing.isEmpty()) ReaderService.start(context) else askPerms.launch(missing.toTypedArray())
                }) { Text("启动并连接眼镜") }
            } else {
                OutlinedButton(onClick = { ReaderService.stop(context) }) { Text("停止") }
                OutlinedButton(onClick = { session?.captureAndAsk() }) { Text("手动拍照提问") }
            }
        }
        Text("连接：" + when (linkState) {
            LinkState.CONNECTED -> "已连接"
            LinkState.CONNECTING -> "连接中…"
            LinkState.DISCONNECTED -> "未连接"
        })
        Text("状态：" + statusText(state))
        if (state is ReaderSession.State.Showing) {
            Text((state as ReaderSession.State.Showing).answer, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = { settings.clearPairing(); GlassesRuntime.log("已清除配对，下次启动会重新扫描") }) {
            Text("重新配对眼镜")
        }
        Text("日志", style = MaterialTheme.typography.labelLarge)
        log.asReversed().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
