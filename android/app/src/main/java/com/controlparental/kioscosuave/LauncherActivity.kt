package com.controlparental.kioscosuave

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.controlparental.kioscosuave.ui.HomeScreen
import com.controlparental.kioscosuave.ui.KioskScreen
import com.controlparental.kioscosuave.ui.KioscoTheme
import com.controlparental.kioscosuave.ui.Level

/**
 * Actividad HOME/Launcher. Decide qué mostrar:
 *  - Sin configurar  -> pantalla que invita a la configuración parental.
 *  - Bloqueado        -> kiosco de desafíos.
 *  - Desbloqueado     -> launcher simple con las apps del dispositivo.
 */
class LauncherActivity : ComponentActivity() {

    // Se incrementa en onResume para forzar re-lectura del estado tras volver.
    private val refreshTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        KioskForegroundService.start(this)

        if (SessionStateMachine.isLocked(this)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        // Bloquear "Atrás" mientras el día esté bloqueado.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Consumir siempre: como somos HOME no hay "atrás" útil.
            }
        })

        setContent {
            // El tema se elige por el nivel del niño de ESTA tablet: preescolar
            // y primaria comparten un registro visual, secundaria tiene el suyo.
            // Si aún no hay perfil, el registro neutro (SECONDARY) es el correcto
            // para la pantalla de configuración.
            val level = if (ProfileStore.isConfigured(this))
                Level.forGrade(ProfileStore.getProfile(this).grade)
            else Level.SECONDARY
            val brightExercises = ProfileStore.isConfigured(this) &&
                ProfileStore.getProfile(this).grade == GradeLevel.PREESCOLAR
            KioscoTheme(level, brightExercises = brightExercises) { Root() }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTick.intValue++
        // Marca actividad y sincroniza el perfil en la nube (best-effort, offline-safe).
        ProgressSync.registerChild(this)
        KioskHealth.report(this)
        if (ProfileStore.isConfigured(this)) {
            ProgressSync.startParentControlListener(this) { unlock ->
                if (unlock) SessionStateMachine.setUnlocked(this) else SessionStateMachine.setLocked(this)
                refreshTick.intValue++
            }
        }
    }

    override fun onStop() {
        ProgressSync.stopParentControlListener()
        super.onStop()
    }

    @Composable
    private fun Root() {
        val tick = refreshTick.intValue
        val configured = remember(tick) { ProfileStore.isConfigured(this) }
        var locked by remember(tick) { mutableStateOf(SessionStateMachine.isLocked(this)) }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                !configured -> NeedsSetupScreen()
                locked -> KioskScreen(
                    profile = ProfileStore.getProfile(this),
                    onAllComplete = {
                        SessionStateMachine.setUnlocked(this)
                        ProgressSync.reportUnlocked(this)
                        locked = false
                    },
                    onParentAccess = { openParentSetup() }
                )
                else -> androidx.compose.runtime.CompositionLocalProvider(
                    com.controlparental.kioscosuave.ui.LocalStarterEnglish provides
                        (ProfileStore.getProfile(this).grade == GradeLevel.PREESCOLAR)
                ) {
                    HomeScreen(
                        childName = ProfileStore.getProfile(this).name,
                        onLockAgain = {
                            SessionStateMachine.setLocked(this)
                            locked = true
                        },
                        onParentAccess = { openParentSetup() }
                    )
                }
            }
        }
    }

    @Composable
    private fun NeedsSetupScreen() {
        // Al iniciar sin perfil local, intenta restaurar el respaldo de la nube
        // (perfil + PIN + sesión de hoy). Si no hay, se configura manualmente.
        var cloudMsg by remember { mutableStateOf("Buscando respaldo en la nube…") }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            ProgressSync.tryRestoreProfile(this@LauncherActivity) { restored ->
                if (restored) {
                    cloudMsg = "¡Perfil restaurado desde la nube!"
                    refreshTick.intValue++
                } else {
                    cloudMsg = "Sin respaldo en la nube. Configura el perfil."
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Kiosco Suave", style = MaterialTheme.typography.headlineMedium)
            Text(
                cloudMsg,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 16.dp)
            )
            Button(onClick = { openParentSetup() }) {
                Text("Configuración parental")
            }
            androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp))
            Button(onClick = {
                cloudMsg = "Elige la cuenta Google autorizada del alumno…"
                StudentGoogleAuth.connect(this@LauncherActivity) { error ->
                    if (error != null) cloudMsg = error
                    else ProgressSync.tryRestoreProfile(this@LauncherActivity) { restored ->
                        cloudMsg = if (restored) "¡Perfil restaurado con Google!" else "Cuenta conectada. Configura el perfil desde el panel."
                        refreshTick.intValue++
                    }
                }
            }) { Text("Entrar con Google del alumno") }
        }
    }

    private fun openParentSetup() {
        startActivity(Intent(this, ParentSetupActivity::class.java))
    }
}
