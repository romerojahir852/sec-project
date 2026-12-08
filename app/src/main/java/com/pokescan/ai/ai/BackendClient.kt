package com.pokescan.ai.ai

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

data class AdviceRequest(
    val provider: String,
    val reasoning: String,
    val gameFormat: String,
    val playStyle: String,
    val image: String
)

data class AdviceResponse(
    val move: String? = null,
    val isHeroTurn: Boolean? = null,
    val format: String? = null,
    val cards: String? = null,
    val spot: String? = null,
    val gtoMode: String? = null,
    val reason: String? = null,
    val metrics: PokerMetrics? = null
) {
    fun toAdvice(): PokerAdvice = PokerAdvice(
        move = move.orEmpty().trim(),
        isHeroTurn = isHeroTurn != false,
        format = format.orEmpty().trim(),
        cards = cards.orEmpty().trim(),
        spot = spot.orEmpty().trim(),
        gtoMode = gtoMode.orEmpty().trim(),
        reason = reason.orEmpty().trim(),
        metrics = metrics
    )
}

interface BackendClient {
    @GET("health")
    suspend fun health(): ResponseBody

    @POST("v1/advice")
    suspend fun advice(@Header("x-app-token") token: String?, @Body body: AdviceRequest): AdviceResponse
}
