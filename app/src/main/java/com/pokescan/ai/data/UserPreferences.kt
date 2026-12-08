package com.pokescan.ai.data

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class Model(val id: String, val title: String) {
    GEMINI("gemini-4-hydrogen", "Gemini 4 Hydrogen"),
    OPENAI("gpt-6-luna", "GPT-6 Luna")
}

enum class Reason(val code: String, val title: String) {
    LOW("low", "Bajo"), MEDIUM("medium", "Medio"), HIGH("high", "Alto")
}

enum class GameFormat(val code: String, val title: String) {
    AUTO("auto", "Auto (Detectar)"),
    CASH_6MAX("cash_6max", "Cash 6-max"),
    CASH_FR("cash_fr", "Cash 9-max"),
    MTT_CEV("mtt_cev", "Torneo cEV"),
    MTT_ICM("mtt_icm", "Torneo ICM"),
    MTT_PKO("mtt_pko", "Torneo PKO")
}

enum class PlayStyle(val code: String, val title: String) {
    GTO("gto", "GTO Equilibrado"),
    EXPLOIT("exploit", "GTO + Explotativo")
}

data class Settings(
    val model: Model = Model.GEMINI,
    val reason: Reason = Reason.LOW,
    val autoSend: Boolean = true,
    val gameFormat: GameFormat = GameFormat.AUTO,
    val playStyle: PlayStyle = PlayStyle.GTO,
    val customModelId: String = "",
    val geminiKey: String = "",
    val openAiKey: String = ""
) {
    val key get() = if (model == Model.GEMINI) geminiKey else openAiKey
    val effectiveModelId get() = customModelId.trim().ifBlank { model.id }
}

@Singleton
class UserPreferences @Inject constructor(private val vault: KeyVault) {
    private fun doc(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)

    suspend fun read(uid: String): Settings = withContext(Dispatchers.IO) {
        val snap = doc(uid).get().await()
        Settings(
            model = Model.entries.find { it.id == snap.getString("model") } ?: Model.GEMINI,
            reason = Reason.entries.find { it.code == snap.getString("reasoning") } ?: Reason.LOW,
            autoSend = snap.getBoolean("autoSend") ?: true,
            gameFormat = GameFormat.entries.find { it.code == snap.getString("gameFormat") } ?: GameFormat.AUTO,
            playStyle = PlayStyle.entries.find { it.code == snap.getString("playStyle") } ?: PlayStyle.GTO,
            customModelId = snap.getString("customModelId").orEmpty().trim(),
            geminiKey = vault.get("$uid.gemini"),
            openAiKey = vault.get("$uid.openai")
        )
    }

    suspend fun save(uid: String, settings: Settings) = withContext(Dispatchers.IO) {
        doc(uid).set(mapOf(
            "model" to settings.model.id,
            "reasoning" to settings.reason.code,
            "autoSend" to settings.autoSend,
            "gameFormat" to settings.gameFormat.code,
            "playStyle" to settings.playStyle.code,
            "customModelId" to settings.customModelId.trim().take(64)
        )).await()
        vault.put("$uid.gemini", settings.geminiKey)
        vault.put("$uid.openai", settings.openAiKey)
    }
}
