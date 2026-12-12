package dev.lorenz.glassesreader.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.lorenz.glassesreader.GlassesSupport
import dev.lorenz.glassesreader.Settings
import dev.lorenz.glassesreader.core.ClaudeVisionClient
import dev.lorenz.glassesreader.core.ReadMode

@Composable
fun SettingsScreen(settings: Settings, onSaved: () -> Unit) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var mode by remember { mutableStateOf(settings.mode) }
    var question by remember { mutableStateOf(settings.question) }
    var language by remember { mutableStateOf(settings.answerLanguage) }
    var columns by remember { mutableStateOf(settings.columnsPerLine.toString()) }
    var lines by remember { mutableStateOf(settings.linesPerPage.toString()) }
    var timeout by remember { mutableStateOf(settings.screenTimeoutSec.toString()) }
    var longPress by remember { mutableStateOf(settings.longPressMs.toString()) }
    var secret by remember { mutableStateOf(settings.rokidClientSecret) }
    var cameraAsks by remember { mutableStateOf(settings.cameraButtonAsks) }
    var clientId by remember { mutableStateOf(settings.rokidClientId) }
    var accessKey by remember { mutableStateOf(settings.rokidAccessKey) }
    var authStatus by remember { mutableStateOf(if (settings.rokidAuthFile.exists()) "已导入" else "未导入") }
    var saved by remember { mutableStateOf(false) }

    val pickAuth = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            authStatus = runCatching {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    settings.rokidAuthFile.outputStream().use { input.copyTo(it) }
                }
                "已导入"
            }.getOrElse { "导入失败：${it.message}" }
        }
    }

    Column(
        Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Claude", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = apiKey, onValueChange = { apiKey = it; saved = false },
            label = { Text("API key（sk-ant-…，只存在本机）") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Text("模型", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ClaudeVisionClient.MODELS.forEach { m ->
                FilterChip(selected = model == m, onClick = { model = m; saved = false },
                    label = { Text(m.removePrefix("claude-")) })
            }
        }
        Text("Opus 最准，Haiku 最快最便宜。", style = MaterialTheme.typography.bodySmall)

        Text("默认要 Claude 做什么", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ReadMode.entries.forEach { m ->
                FilterChip(selected = mode == m, onClick = { mode = m; saved = false }, label = { Text(m.label) })
            }
        }
        OutlinedTextField(
            value = question, onValueChange = { question = it; saved = false },
            label = { Text("固定问题（可留空；填了就代替上面的模式）") }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = language, onValueChange = { language = it; saved = false },
            label = { Text("回答语言") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()
        Text("镜片显示", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("每行宽度（中文字×2）", columns, Modifier.weight(1f)) { columns = it; saved = false }
            NumberField("每页行数", lines, Modifier.weight(1f)) { lines = it; saved = false }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("自动熄屏（秒，0=只用双击熄屏）", timeout, Modifier.weight(1f)) { timeout = it; saved = false }
            NumberField("长按判定（毫秒）", longPress, Modifier.weight(1f)) { longPress = it; saved = false }
        }

        if (GlassesSupport.available) {
            HorizontalDivider()
            Text("Rokid 开发者凭据", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = cameraAsks, onCheckedChange = { cameraAsks = it; saved = false })
                Text("  按眼镜拍照键时自动问 Claude")
            }
            Text("Rokid 账户中心 → 凭证信息 → 客户端密钥 → 普通厂商获取密钥，把三项复制过来。认证文件可选（目前只发给企业）。", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = clientId, onValueChange = { clientId = it; saved = false },
                label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = secret, onValueChange = { secret = it; saved = false },
                label = { Text("Client Secret") }, visualTransformation = PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = accessKey, onValueChange = { accessKey = it; saved = false },
                label = { Text("Accesskey") }, visualTransformation = PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickAuth.launch(arrayOf("*/*")) }) { Text("导入认证文件 (.lc，可选)") }
                Text(authStatus)
            }
        }

        Button(onClick = {
            settings.apiKey = apiKey
            settings.model = model
            settings.mode = mode
            settings.question = question
            settings.answerLanguage = language.ifBlank { "Chinese (简体中文)" }
            columns.toIntOrNull()?.let { settings.columnsPerLine = it }
            lines.toIntOrNull()?.let { settings.linesPerPage = it }
            timeout.toIntOrNull()?.let { settings.screenTimeoutSec = it }
            longPress.toIntOrNull()?.let { settings.longPressMs = it }
            settings.rokidClientSecret = secret
            settings.rokidClientId = clientId
            settings.cameraButtonAsks = cameraAsks
            settings.rokidAccessKey = accessKey
            saved = true
            onSaved()
        }, modifier = Modifier.fillMaxWidth()) { Text(if (saved) "已保存" else "保存") }
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { v -> onChange(v.filter(Char::isDigit)) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
