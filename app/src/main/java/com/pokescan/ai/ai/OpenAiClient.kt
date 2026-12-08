package com.pokescan.ai.ai

import com.google.gson.JsonObject
import com.pokescan.ai.data.Reason
import com.pokescan.ai.data.Settings
import okhttp3.ResponseBody
import retrofit2.http.*

interface OpenAiClient {
    @Streaming
    @Headers("Accept: text/event-stream")
    @POST("v1/responses")
    suspend fun generate(@Header("Authorization") auth: String, @Body body: JsonObject): ResponseBody
}

internal fun openAiBody(s: Settings, image: String) = mapOf(
    "model" to s.effectiveModelId,
    "instructions" to buildPokerPrompt(s),
    "input" to listOf(mapOf("role" to "user", "content" to listOf(
        mapOf("type" to "input_text", "text" to "Analiza esta captura de una mesa de póker y responde SOLO con el JSON del esquema indicado."),
        mapOf("type" to "input_image", "image_url" to "data:image/jpeg;base64,$image")
    ))),
    "reasoning" to mapOf("effort" to if (s.reason == Reason.LOW) "none" else s.reason.code),
    "text" to mapOf(
        "format" to mapOf(
            "type" to "json_schema",
            "name" to "pokescan_move",
            "strict" to true,
            "schema" to OPENAI_SCHEMA
        )
    ),
    "stream" to true,
    "store" to false
)
