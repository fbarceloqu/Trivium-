package com.controlparental.kioscosuave

import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.controlparental.kioscosuave.ui.KioscoTheme

/**
 * Configuración parental protegida por PIN. Primera vez: crea el perfil y el PIN.
 * Después: exige el PIN para volver a editar (así el niño no cambia su nivel).
 */
class ParentSetupActivity : ComponentActivity() {

    // Se incrementa al volver de Ajustes para releer el estado de las protecciones.
    private val resumeTick = mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KioscoTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var authenticated by remember {
                        // Sin PIN todavía (primera configuración): el padre está
                        // aquí y necesita Ajustes para activar las protecciones.
                        mutableStateOf(!ProfileStore.hasPin(this).also { if (!it) ProfileStore.allowMaintenance(this) })
                    }
                    if (authenticated) {
                        SetupForm()
                    } else {
                        PinGate(onSuccess = {
                            // Con el PIN correcto, unos minutos sin guardián para
                            // que el padre pueda ir a Ajustes.
                            ProfileStore.allowMaintenance(this)
                            authenticated = true
                        })
                    }
                }
            }
        }
    }

    @Composable
    private fun PinGate(onSuccess: () -> Unit) {
        var pin by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }

        fun tryEnter() {
            if (ProfileStore.verifyPin(this@ParentSetupActivity, pin)) onSuccess()
            else error = true
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("Ingresa el PIN de padres", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = pin,
                // Solo dígitos: Enter/pegar texto no pueden meter caracteres invisibles.
                onValueChange = { pin = it.filter(Char::isDigit); error = false },
                label = { Text("PIN") },
                isError = error,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { tryEnter() }),
                modifier = Modifier.fillMaxWidth()
            )
            if (error) Text("PIN incorrecto", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { tryEnter() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Entrar") }
        }
    }

    @Composable
    private fun SetupForm() {
        val ctx = this
        val existing = remember { if (ProfileStore.isConfigured(ctx)) ProfileStore.getProfile(ctx) else null }
        var name by remember { mutableStateOf(existing?.name ?: "") }
        var grade by remember { mutableStateOf(existing?.grade ?: GradeLevel.PRIMARIA) }
        var pin by remember { mutableStateOf("") }
        var blockSettings by remember { mutableStateOf(ProfileStore.blockSettings(ctx)) }
        var emergencyCalls by remember { mutableStateOf(ProfileStore.emergencyCalls(ctx)) }
        var errorMsg by remember { mutableStateOf<String?>(null) }
        var googleMsg by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)
        ) {
            Text("Configuración del niño", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre del niño") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            Text("Nivel escolar", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradeLevel.entries.forEach { g ->
                    if (grade == g) {
                        Button(onClick = { grade = g }, modifier = Modifier.weight(1f)) { Text(g.label) }
                    } else {
                        OutlinedButton(onClick = { grade = g }, modifier = Modifier.weight(1f)) { Text(g.label) }
                    }
                }
            }
            Text(
                "La dificultad se ajusta sola: 1º de primaria = contar dibujos y palabras " +
                    "con imágenes; Primaria (2º a 6º) = sumas y restas; Secundaria = ecuaciones y textos largos.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it.filter(Char::isDigit) },
                label = { Text(if (existing != null) "Nuevo PIN (4+ dígitos)" else "Crear PIN (4+ dígitos)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            ProtectionsCard()
            Spacer(Modifier.height(16.dp))

            SwitchRow("Bloquear Ajustes del sistema", blockSettings) { blockSettings = it }
            Text(
                "Incluye las pantallas que sirven para desactivar Trivium (app de inicio, accesibilidad, " +
                    "información de la app, desinstalar, fecha y hora), también con el día desbloqueado.",
                style = MaterialTheme.typography.bodySmall
            )
            SwitchRow("Permitir llamadas de emergencia", emergencyCalls) { emergencyCalls = it }

            Spacer(Modifier.height(12.dp))
            Text("Cuenta del alumno", style = MaterialTheme.typography.labelLarge)
            Text(
                "Vincúlala con el correo autorizado en el Panel de Padres para recuperar el mismo perfil en otra tablet.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                googleMsg = "Elige la cuenta Google del alumno…"
                StudentGoogleAuth.connect(this@ParentSetupActivity) { message ->
                    googleMsg = message ?: "Cuenta vinculada correctamente."
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Vincular cuenta Google del alumno") }
            googleMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

            errorMsg?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    when {
                        name.isBlank() -> errorMsg = "Escribe el nombre del niño."
                        existing == null && pin.length < 4 ->
                            errorMsg = "El PIN debe tener al menos 4 dígitos."
                        pin.isNotBlank() && pin.length < 4 ->
                            errorMsg = "El nuevo PIN debe tener al menos 4 dígitos."
                        else -> {
                            if (pin.isBlank() && existing != null) {
                                // Edición sin cambiar el PIN existente.
                                ProfileStore.updateProfileKeepPin(
                                    ctx, name, grade, blockSettings, emergencyCalls
                                )
                            } else {
                                ProfileStore.saveProfile(
                                    ctx, name, grade, pin, blockSettings, emergencyCalls
                                )
                            }
                            KioskForegroundService.start(ctx)
                            KioskHealth.report(ctx, force = true)
                            // El mantenimiento termina al guardar: el guardián
                            // vuelve a vigilar de inmediato.
                            ProfileStore.endMaintenance(ctx)
                            finish()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Guardar y activar kiosco") }
        }
    }

    /**
     * Estado de las protecciones, con un botón para arreglar cada una.
     *
     * Existe porque tras reinstalar la app (10-nov) Android quitó a Trivium como
     * app de inicio y apagó su accesibilidad, y nada lo hacía visible.
     */
    @Composable
    private fun ProtectionsCard() {
        val ctx = this
        val tick = resumeTick.intValue
        val status = remember(tick) { KioskHealth.check(ctx) }
        val ok = MaterialTheme.colorScheme.secondary
        val bad = MaterialTheme.colorScheme.error

        Text("Protecciones del kiosco", style = MaterialTheme.typography.titleMedium)
        Text(
            if (status.armed) "El kiosco está armado." else "⚠️ El kiosco NO retiene la tablet hasta que corrijas lo marcado.",
            style = MaterialTheme.typography.bodySmall,
            color = if (status.armed) ok else bad
        )
        Spacer(Modifier.height(8.dp))

        @Composable
        fun Item(done: Boolean, label: String, action: String, onFix: () -> Unit) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(
                    (if (done) "✓ " else "✗ ") + label,
                    color = if (done) ok else bad,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                if (!done) OutlinedButton(onClick = onFix) { Text(action) }
            }
        }

        Item(status.isHome, "Trivium es la app de inicio", "Elegir") { openHomeChooser() }
        Item(status.accessibility, "Servicio de accesibilidad encendido", "Abrir") {
            startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        Item(status.deviceAdmin, "Administrador de dispositivo (dificulta desinstalar)", "Activar") {
            startSafely(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, KioskDeviceAdminReceiver.componentName(ctx))
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Evita que Trivium se desinstale sin desactivar antes este permiso."
                )
            })
        }
        OutlinedButton(
            onClick = { startSafely(Intent(Settings.ACTION_SETTINGS)) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        ) { Text("Abrir Ajustes del sistema (15 min sin bloqueo)") }
    }

    private fun openHomeChooser() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                startSafely(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun startSafely(intent: Intent) {
        ProfileStore.allowMaintenance(this)
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    @Composable
    private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}
