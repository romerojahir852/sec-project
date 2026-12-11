package com.pokescan.ai.ui.config

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pokescan.ai.data.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigSheet(initial: Settings, busy: Boolean, backend: Boolean, close: () -> Unit, save: (Settings) -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Configuración", style = MaterialTheme.typography.headlineSmall)

            Text("Modalidad (Cash / Torneo)", color = MaterialTheme.colorScheme.primary)
            Column(Modifier.selectableGroup()) {
                GameFormat.entries.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { format ->
                            Choice(format.title, value.gameFormat == format, Modifier.weight(1f)) {
                                value = value.copy(gameFormat = format)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Text("Tipo de GTO", color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                PlayStyle.entries.forEach { style ->
                    Choice(style.title, value.playStyle == style, Modifier.weight(1f)) {
                        value = value.copy(playStyle = style)
                    }
                }
            }

            Text("Modelo", color = MaterialTheme.colorScheme.primary)
            Column(Modifier.selectableGroup()) {
                Model.entries.forEach { model ->
                    Choice(model.title, value.model == model, Modifier.fillMaxWidth()) {
                        value = value.copy(model = model)
                    }
                }
            }

            Text("Razonamiento", color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                Reason.entries.forEach { reason ->
                    Choice(reason.title, value.reason == reason, Modifier.weight(1f)) {
                        value = value.copy(reason = reason)
                    }
                }
            }
            Text(
                "Bajo ofrece la lectura más rápida en mesa; Medio/Alto profundizan más.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (backend) {
                Text(
                    "Conectado a tu servidor en la nube. Las claves se gestionan allí.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Secret("API Key Gemini (Google AI Studio)", value.geminiKey) {
                    value = value.copy(geminiKey = it.trim())
                }
                Secret("API Key OpenAI", value.openAiKey) {
                    value = value.copy(openAiKey = it.trim())
                }
                OutlinedTextField(
                    value = value.customModelId,
                    onValueChange = { value = value.copy(customModelId = it.trim().take(64)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("ID de modelo personalizado (opcional)") },
                    placeholder = { Text("Por defecto: ${value.model.id}") },
                    shape = RoundedCornerShape(16.dp)
                )
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-enviar al capturar", Modifier.weight(1f))
                Switch(value.autoSend, { value = value.copy(autoSend = it) })
            }

            Button({ save(value) }, Modifier.fillMaxWidth().height(48.dp), enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp)) else Text("Guardar")
            }
        }
    }
}

@Composable
private fun Choice(title: String, selected: Boolean, modifier: Modifier, set: () -> Unit) {
    Row(
        modifier.height(38.dp).selectable(selected, role = Role.RadioButton, onClick = set),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected, null)
        Spacer(Modifier.width(5.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Secret(label: String, value: String, update: (String) -> Unit) {
    OutlinedTextField(
        value, update, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, shape = RoundedCornerShape(16.dp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
    )
}
