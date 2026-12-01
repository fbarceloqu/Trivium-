package com.controlparental.kioscosuave.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.controlparental.kioscosuave.TtsManager

@Composable
internal fun ComparisonCard(question: String, counts: Pair<Int, Int>, modifier: Modifier) {
    val m = LocalMetrics.current
    val ctx = LocalContext.current
    val ink = Color(0xFF223453)
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(m.corner.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF6F8FF))
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(m.cardPad.dp),
            verticalArrangement = Arrangement.spacedBy(m.sectionGap.dp, Alignment.CenterVertically)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(question, Modifier.weight(1f), color = ink, fontSize = m.instruction.sp,
                    lineHeight = m.lineHeight(m.instruction).sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { TtsManager.speak(ctx, question) }, modifier = Modifier.size(m.minTouch.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Escuchar la pregunta", tint = ink)
                }
            }
            BalloonRow("Fila 1", counts.first, Color(0xFFE2EBFF), Color(0xFF526BDB), ink)
            BalloonRow("Fila 2", counts.second, Color(0xFFFFEDD9), Color(0xFFC75A31), ink)
        }
    }
}

@Composable
private fun BalloonRow(label: String, count: Int, panel: Color, balloon: Color, ink: Color) {
    val m = LocalMetrics.current
    Column(
        Modifier.fillMaxWidth().background(panel, RoundedCornerShape(m.corner.dp))
            .padding(horizontal = m.cardPad.dp, vertical = m.itemGap.dp),
        verticalArrangement = Arrangement.spacedBy((m.itemGap / 2).dp)
    ) {
        Text(label, color = ink, fontSize = m.statusLine.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().height((m.minTouch * 1.05f).dp)
            .semantics { contentDescription = "$label, $count globos" }) {
            repeat(5) { index ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (index < count) Balloon(balloon, Modifier.fillMaxHeight().aspectRatio(0.76f))
                }
            }
        }
    }
}

@Composable
private fun Balloon(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawOval(color, Offset(w * .08f, h * .03f), Size(w * .84f, h * .70f))
        drawOval(Color.White.copy(alpha = .72f), Offset(w * .23f, h * .16f), Size(w * .13f, h * .22f))
        val knot = Path().apply {
            moveTo(w * .5f, h * .69f)
            lineTo(w * .42f, h * .77f)
            lineTo(w * .58f, h * .77f)
            close()
        }
        drawPath(knot, color)
        val string = Path().apply {
            moveTo(w * .5f, h * .77f)
            quadraticBezierTo(w * .32f, h * .86f, w * .52f, h * .97f)
        }
        drawPath(string, Color(0xFF52627A), style = Stroke(w * .045f))
    }
}
