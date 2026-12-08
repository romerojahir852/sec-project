package com.pokescan.ai.ui.panel

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.pokescan.ai.BuildConfig
import com.pokescan.ai.ai.AdviceResult
import com.pokescan.ai.ai.AiRepository
import com.pokescan.ai.ai.PokerAdvice
import com.pokescan.ai.camera.MAX_CAPTURE_DIM
import com.pokescan.ai.camera.compressBitmapToJpeg
import com.pokescan.ai.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import kotlin.math.max

@HiltViewModel
class PanelViewModel @Inject constructor(
    private val prefs: UserPreferences,
    private val local: LocalPreferences,
    private val ai: AiRepository,
    @ApplicationContext private val context: Context,
    val overlay: OverlayState
) : ViewModel() {
    private val uid = if (BuildConfig.LOCAL_MODE) "local" else checkNotNull(FirebaseAuth.getInstance().uid)
    val busy = MutableStateFlow(false)
    val sheet = MutableStateFlow(false)
    val answer = MutableStateFlow<PokerAdvice?>(null)

    init {
        reload()
        viewModelScope.launch { ai.prewarm() }
    }

    private fun current() = BuildConfig.LOCAL_MODE || FirebaseAuth.getInstance().uid == uid

    fun clearAnswer() { answer.value = null }

    fun analyze(uri: Uri) {
        if (busy.value) return
        val config = overlay.settings.value
        if (config == null) {
            overlay.notice.value = "Abre Configuración y guarda el modelo primero."
            return
        }
        busy.value = true
        viewModelScope.launch {
            try {
                val jpeg = withContext(Dispatchers.IO) { loadJpeg(uri) }
                when (val result = ai.ask(jpeg, config, fresh = true)) {
                    is AdviceResult.Success -> answer.value = result.advice
                    is AdviceResult.Error -> overlay.notice.value = result.detailMessage
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                overlay.notice.value = "No se pudo leer esa imagen. Prueba con otra captura."
            } finally { busy.value = false }
        }
    }

    private fun loadJpeg(uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_CAPTURE_DIM) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("imagen vacía")
        return compressBitmapToJpeg(bitmap)
    }

    fun reload() {
        busy.value = true
        viewModelScope.launch {
            try {
                val value = withTimeout(9000) {
                    if (BuildConfig.LOCAL_MODE) local.read() else prefs.read(uid)
                }
                if (current()) overlay.settings.value = value
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (current()) {
                    overlay.settings.value = null
                    overlay.notice.value = if (BuildConfig.LOCAL_MODE)
                        "No se pudo cargar la configuración local."
                    else "No se pudo cargar la configuración. Revisa Firestore y la conexión."
                }
            } finally { busy.value = false }
        }
    }

    fun save(value: Settings) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                withTimeout(10000) {
                    if (BuildConfig.LOCAL_MODE) local.save(value) else prefs.save(uid, value)
                }
                if (current()) {
                    overlay.settings.value = value
                    sheet.value = false
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                overlay.notice.value = if (BuildConfig.LOCAL_MODE)
                    "No se pudo guardar la configuración local."
                else "Error al guardar. Revisa la conexión y las reglas de Firestore."
            } finally { busy.value = false }
        }
    }
}
