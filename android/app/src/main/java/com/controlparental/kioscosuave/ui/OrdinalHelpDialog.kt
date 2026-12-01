package com.controlparental.kioscosuave.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.controlparental.kioscosuave.TtsManager

@Composable
internal fun OrdinalHelpDialog(starPosition: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val names = listOf("Primero", "Segundo", "Tercero")
    val place = listOf("primer", "segundo", "tercer")[starPosition - 1]
    val instruction = "Mira de izquierda a derecha. Primero, segundo, tercero. La estrella está en el $place lugar."
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(starPosition) {
            withFrameNanos { }
            withFrameNanos { }
            TtsManager.speak(ctx, instruction)
        }
        DisposableEffect(ctx) { onDispose { TtsManager.stop() } }
        Surface(
            Modifier.padding(20.dp).widthIn(max = 640.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = Color(0xFFF6F8FF),
            contentColor = Color(0xFF172947)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mira el lugar de cada dibujo", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { TtsManager.speak(ctx, instruction) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Escuchar el ejemplo")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEachIndexed { index, name ->
                        val isStar = index + 1 == starPosition
                        Card(
                            onClick = { TtsManager.speak(ctx, if (isStar) "$name. Aquí está la estrella." else "$name.") },
                            modifier = Modifier.weight(1f).semantics {
                                contentDescription = if (isStar) "$name, estrella" else name
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isStar) Color(0xFFFFE7A2) else Color(0xFFE2EBFF),
                                contentColor = Color(0xFF172947)
                            )
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (isStar) "⭐" else "🔵", fontSize = 42.sp, lineHeight = 52.sp)
                                Text("${index + 1}.º", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                                Text(name, fontSize = 14.sp)
                            }
                        }
                    }
                }
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Entendido", fontSize = 18.sp)
                }
            }
        }
    }
}
