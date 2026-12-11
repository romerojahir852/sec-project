package com.pokescan.ai.ui.panel

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokescan.ai.BuildConfig
import com.pokescan.ai.ai.PokerAdvice
import com.pokescan.ai.service.FloatingBubbleService
import com.pokescan.ai.ui.config.ConfigSheet

@Composable
fun PanelScreen(email: String, vm: PanelViewModel, logout: (() -> Unit)? = null) {
    val context = LocalContext.current
    val state = vm.overlay
    val active by state.active.collectAsStateWithLifecycle()
    val config by state.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val notice by state.notice.collectAsStateWithLifecycle()
    val answer by vm.answer.collectAsStateWithLifecycle()
    val start = rememberCapturePermission(state)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.analyze(uri)
    }
    fun stop() { context.stopService(Intent(context, FloatingBubbleService::class.java)) }
    val colors = MaterialTheme.colorScheme
    val width = Modifier.fillMaxWidth()

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(width, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text(email.take(1).uppercase(), color = colors.onPrimary, style = MaterialTheme.typography.titleLarge)
            }
            Text(email, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (logout != null) {
                IconButton({
                    stop()
                    state.settings.value = null
                    state.notice.value = null
                    vm.sheet.value = false
                    logout()
                }) { Icon(Icons.AutoMirrored.Outlined.Logout, "Cerrar sesión") }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("PokéScan AI", style = MaterialTheme.typography.headlineLarge)

        config?.let { s ->
            val conn = if (BuildConfig.BACKEND_URL.isBlank()) "Directo en móvil" else "Servidor nube"
            Text(
                "${s.gameFormat.title} · ${s.playStyle.title} · ${s.effectiveModelId} (${s.reason.title}) · $conn",
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary
            )
        }

        Card(
            onClick = { if (active) stop() else start(false) },
            modifier = width,
            enabled = active || !busy,
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface)
        ) {
            Column(
                width.padding(vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val scale = if (active) {
                    rememberInfiniteTransition(label = "Pulse").animateFloat(
                        1f, 1.10f,
                        infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "Size"
                    ).value
                } else 1f
                Icon(
                    Icons.Outlined.PowerSettingsNew, null, Modifier.size(60.dp).scale(scale),
                    tint = if (active) colors.primary else colors.onSurfaceVariant
                )
                Text("Activar burbuja flotante", style = MaterialTheme.typography.titleMedium)
                Switch(checked = active, onCheckedChange = null, modifier = Modifier.scale(1.25f))
            }
        }

        Button({ if (config == null) vm.reload() else vm.sheet.value = true }, width.height(52.dp), enabled = !busy) {
            Icon(Icons.Outlined.Settings, null)
            Spacer(Modifier.width(10.dp))
            Text("Configuración")
        }

        Button(
            { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            width.height(52.dp), enabled = !busy
        ) {
            Icon(Icons.Outlined.Image, null)
            Spacer(Modifier.width(10.dp))
            Text(if (busy) "Analizando..." else "Analizar captura")
        }

        Text(
            "Elige una captura de tu galería. No activa la transmisión de pantalla.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )

        OutlinedButton({ start(true) }, width.height(52.dp), enabled = !busy) {
            Icon(Icons.Outlined.Screenshot, null)
            Spacer(Modifier.width(10.dp))
            Text("Test Captura")
        }
    }

    config?.let {
        if (sheet) ConfigSheet(
            it, busy, BuildConfig.BACKEND_URL.isNotBlank(),
            { vm.sheet.value = false }, vm::save
        )
    }

    answer?.let { advice ->
        AdviceDialog(advice, vm::clearAnswer)
    }

    notice?.let { message ->
        val clear = { state.notice.value = null }
        AlertDialog(
            onDismissRequest = clear,
            text = { Text(message) },
            confirmButton = { TextButton(clear) { Text("Aceptar") } }
        )
    }
}

@Composable
private fun AdviceDialog(advice: PokerAdvice, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jugada recomendada") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    advice.move,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary
                )
                if (advice.format.isNotBlank()) DetailRow("Modalidad", advice.format)
                if (advice.cards.isNotBlank()) DetailRow("Lectura", advice.cards)
                if (advice.spot.isNotBlank()) DetailRow("Spot", advice.spot)
                if (advice.gtoMode.isNotBlank()) DetailRow("Tipo GTO", advice.gtoMode)
                advice.metrics?.let { m ->
                    val parts = listOfNotNull(
                        m.potOddsPct?.let { "Pot Odds $it% (${m.potOddsRatio.orEmpty()})" },
                        m.spr?.let { "SPR $it" },
                        m.stackRegime
                    )
                    if (parts.isNotEmpty()) DetailRow("Métricas", parts.joinToString(" · "))
                }
                if (advice.reason.isNotBlank()) DetailRow("Fundamento", advice.reason)
                if (!advice.isHeroTurn) {
                    Text(
                        "Nota: no se detectaron botones activos del héroe en esta captura.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Aceptar") } }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
}
