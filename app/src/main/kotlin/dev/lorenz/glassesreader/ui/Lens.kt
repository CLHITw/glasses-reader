package dev.lorenz.glassesreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lorenz.glassesreader.LensContent

/** A rough stand-in for the green monochrome lens display. */
@Composable
fun LensPanel(content: LensContent, modifier: Modifier = Modifier) {
    val green = Color(0xFF3CFF6E)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black, RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFF333333), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        if (content.on) {
            Column {
                Text(content.text, color = green, fontSize = 17.sp, lineHeight = 24.sp, fontFamily = FontFamily.Monospace)
            }
            content.footer?.let {
                Text(it, color = green.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd))
            }
        } else {
            Text("（镜片已熄灭）", color = Color(0xFF444444), fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}
