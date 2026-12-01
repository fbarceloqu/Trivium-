package com.controlparental.kioscosuave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.controlparental.kioscosuave.CountingAid
import com.controlparental.kioscosuave.TtsManager

@Composable
internal fun CountingAidCard(question: String, aid: CountingAid, speech: String?, modifier: Modifier) {
    val m = LocalMetrics.current
    val ctx = LocalContext.current
    val blue = remember { mutableStateListOf<Int>() }
    val orange = remember { mutableStateListOf<Int>() }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(m.cardPad.dp),
            verticalArrangement = Arrangement.spacedBy(m.itemGap.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(question, Modifier.weight(1f), fontSize = m.question.sp, fontWeight = FontWeight.Bold)
                if (speech != null) {
                    IconButton(onClick = { TtsManager.speak(ctx, speech) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Escuchar la pregunta")
                    }
                }
            }
            val crossed = if (aid.subtract) blue.sorted().takeLast(orange.size).toSet() else emptySet()
            CountingGroup("${aid.first} azules", aid.firstCapacity, blue, Color(0xFF3459C3), crossed)
            CountingGroup(
                if (aid.subtract) "Quita ${aid.second} con los naranjas" else "Agrega ${aid.second} naranjas",
                aid.secondCapacity, orange, Color(0xFFB5501D)
            )
            TextButton(
                onClick = { blue.clear(); orange.clear() },
                enabled = blue.isNotEmpty() || orange.isNotEmpty(),
                modifier = Modifier.align(Alignment.End)
            ) { Text("Borrar marcas") }
        }
    }
}

@Composable
private fun CountingGroup(label: String, size: Int, selected: MutableList<Int>, color: Color, crossedIndices: Set<Int> = emptySet()) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(color.copy(alpha = .06f), shape)
            .border(1.dp, color.copy(alpha = .55f), shape).padding(6.dp)
    ) {
        val columns = if (maxWidth >= 440.dp) 10 else 5
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
                Text(selected.size.toString(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
            }
            (0 until size).chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { index ->
                        val marked = index in selected
                        val crossed = index in crossedIndices
                        Box(
                            Modifier.weight(1f).height(44.dp)
                                .toggleable(marked, role = Role.Checkbox, onValueChange = {
                                    if (it) selected.add(index) else selected.remove(index)
                                })
                                .semantics { contentDescription = "$label, círculo ${index + 1}" },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(32.dp)
                                    .background(if (marked && !crossed) color else color.copy(alpha = .10f), CircleShape)
                                    .border(2.dp, color, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (crossed) Text("×", fontSize = 23.sp, lineHeight = 23.sp, color = color)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
