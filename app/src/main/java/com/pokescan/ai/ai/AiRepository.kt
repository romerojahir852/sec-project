package com.pokescan.ai.ai

import android.os.SystemClock
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.pokescan.ai.BuildConfig
import com.pokescan.ai.data.Model
import com.pokescan.ai.data.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject

private data class CacheKey(
    val config: Settings,
    val imageHash: Int,
    val imageSize: Int
)

class AiRepository @Inject constructor(
    private val gemini: GeminiClient,
    private val openAi: OpenAiClient,
    private val backend: BackendClient,
    private val gson: Gson
) {
    private val mutex = Mutex()
    private var cachedKey: CacheKey? = null
    private var lastAdvice: PokerAdvice? = null
    private var expires = 0L

    suspend fun prewarm() = withContext(Dispatchers.IO) {
        if (BuildConfig.BACKEND_URL.isBlank()) return@withContext
        runCatching { backend.health().close() }
    }

    suspend fun ask(jpeg: ByteArray, config: Settings, fresh: Boolean = false): AdviceResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = CacheKey(config, jpeg.contentHashCode(), jpeg.size)
            val cached = lastAdvice
            if (!fresh && cached != null && cachedKey == key && SystemClock.elapsedRealtime() < expires) {
                return@withLock AdviceResult.Success(cached)
            }
            val useBackend = BuildConfig.BACKEND_URL.isNotBlank()
            try {
                require(jpeg.size in 1..399_999)
                if (!useBackend && config.key.isBlank()) throw MissingApiKeyException()
                val image = Base64.encodeToString(jpeg, Base64.NO_WRAP)
                val advice = if (useBackend) {
                    val response = backend.advice(
                        BuildConfig.APP_TOKEN.ifBlank { null },
                        AdviceRequest(
                            provider = if (config.model == Model.GEMINI) "gemini" else "openai",
                            reasoning = config.reason.code,
                            gameFormat = config.gameFormat.code,
                            playStyle = config.playStyle.code,
                            image = image
                        )
                    )
                    response.toAdvice().also { require(validMove(it.move)) }
                } else {
                    requestDirectWithRetry(config, image)
                }
                ensureActive()
                lastAdvice = advice
                cachedKey = key
                expires = SystemClock.elapsedRealtime() + 5000
                AdviceResult.Success(advice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mapError(e, useBackend)
            }
        }
    }

    private suspend fun requestDirectWithRetry(config: Settings, image: String): PokerAdvice {
        return try {
            requestDirectOnce(config, image)
        } catch (e: HttpException) {
            if (e.code() == 503) {
                delay(350)
                requestDirectOnce(config, image)
            } else {
                throw e
            }
        }
    }

    private suspend fun requestDirectOnce(config: Settings, image: String): PokerAdvice {
        val response = when (config.model) {
            Model.GEMINI -> gemini.generate(config.key, gson.toJsonTree(geminiBody(config, image)).asJsonObject)
            Model.OPENAI -> openAi.generate("Bearer ${config.key}", gson.toJsonTree(openAiBody(config, image)).asJsonObject)
        }
        return response.use { readAdvice(it.source()) }
    }

    private fun extractApiDetail(error: HttpException): String {
        val raw = runCatching { error.response()?.errorBody()?.string() }.getOrNull().orEmpty().trim()
        if (raw.isBlank()) return ""
        val parsed = runCatching {
            val root = JsonParser.parseString(raw).asJsonObject
            val errObj = root.get("error")?.takeIf { it.isJsonObject }?.asJsonObject
            errObj?.get("message")?.takeIf { it.isJsonPrimitive }?.asString
                ?: root.get("error")?.takeIf { it.isJsonPrimitive }?.asString
                ?: root.get("message")?.takeIf { it.isJsonPrimitive }?.asString
        }.getOrNull()
        return (parsed ?: raw).replace(Regex("\\s+"), " ").take(140)
    }

    private fun mapError(error: Exception, useBackend: Boolean): AdviceResult.Error = when (error) {
        is NotPokerTableException -> AdviceResult.Error(
            "No es mesa de póker",
            "No se detectó una mesa de póker activa en la captura."
        )
        is MissingApiKeyException -> AdviceResult.Error(
            "Falta API key",
            "Introduce tu clave de Google AI Studio u OpenAI en Configuración."
        )
        is SocketTimeoutException -> AdviceResult.Error(
            "Tiempo agotado",
            "La respuesta tardó demasiado. Prueba con razonamiento Bajo."
        )
        is HttpException -> {
            val detail = extractApiDetail(error)
            when (error.code()) {
                400 -> AdviceResult.Error(
                    "Solicitud rechazada",
                    if (detail.isNotBlank()) "La API rechazó la petición: $detail"
                    else "Revisa tu API key o el ID del modelo en Configuración."
                )
                401, 403 -> if (useBackend) {
                    AdviceResult.Error("Token inválido", "El APP_TOKEN no coincide con el servidor.")
                } else {
                    AdviceResult.Error(
                        "API key rechazada",
                        if (detail.isNotBlank()) "Clave o permiso inválido: $detail"
                        else "Revisa tu clave de Google AI Studio u OpenAI en Configuración."
                    )
                }
                404 -> AdviceResult.Error(
                    "Modelo no encontrado",
                    if (detail.isNotBlank()) "Modelo no disponible ($detail). Cámbialo en Configuración."
                    else "Ese ID de modelo no está disponible en tu cuenta. Cámbialo en Configuración."
                )
                422 -> AdviceResult.Error("No es mesa de póker", "La imagen no muestra una mesa de póker en curso.")
                429 -> AdviceResult.Error(
                    "Límite alcanzado",
                    if (detail.isNotBlank()) "Cuota o límite alcanzado: $detail"
                    else "Demasiadas consultas seguidas o cuota agotada. Espera unos segundos."
                )
                503 -> if (useBackend) {
                    AdviceResult.Error("Falta clave en servidor", "Configura la API key en el archivo .env del servidor.")
                } else {
                    AdviceResult.Error(
                        "Servicio saturado (503)",
                        if (detail.isNotBlank()) "La API de IA está saturada temporalmente: $detail"
                        else "Google AI Studio u OpenAI no está disponible temporalmente (503). Reintenta en unos segundos."
                    )
                }
                504 -> AdviceResult.Error("Tiempo agotado", "El proveedor de IA tardó demasiado en responder.")
                else -> AdviceResult.Error(
                    if (useBackend) "Error servidor (${error.code()})" else "Error API (${error.code()})",
                    if (detail.isNotBlank()) detail else "Error HTTP ${error.code()}."
                )
            }
        }
        is IOException -> AdviceResult.Error(
            "Sin conexión",
            if (useBackend) "No se pudo conectar con el servidor."
            else "No se pudo conectar a Internet con la API de IA."
        )
        else -> AdviceResult.Error(
            "No se pudo analizar",
            "La IA no devolvió una lectura válida. Intenta capturar con la mesa bien visible."
        )
    }
}
