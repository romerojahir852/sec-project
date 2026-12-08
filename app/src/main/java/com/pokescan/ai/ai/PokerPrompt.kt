package com.pokescan.ai.ai

import com.pokescan.ai.data.GameFormat
import com.pokescan.ai.data.PlayStyle
import com.pokescan.ai.data.Settings
import kotlin.math.roundToInt

data class PokerMetrics(
    val stackRegime: String? = null,
    val potOddsPct: Double? = null,
    val potOddsRatio: String? = null,
    val spr: Double? = null
)

data class PokerAdvice(
    val move: String,
    val isHeroTurn: Boolean = true,
    val format: String = "",
    val cards: String = "",
    val spot: String = "",
    val gtoMode: String = "",
    val reason: String = "",
    val metrics: PokerMetrics? = null
)

sealed interface AdviceResult {
    data class Success(val advice: PokerAdvice) : AdviceResult
    data class Error(val shortMessage: String, val detailMessage: String) : AdviceResult
}

internal class NotPokerTableException : IllegalStateException("not_a_table")
internal class MissingApiKeyException : IllegalStateException("missing_api_key")

internal fun buildPokerPrompt(settings: Settings): String {
    val formatRule = when (settings.gameFormat) {
        GameFormat.AUTO ->
            "Detecta visualmente si es Cash (\$, €, sin nivel ni jugadores restantes) o Torneo (Nivel, Ante, Restantes, Bounty/KO, Mesa Final) y aplica sus reglas."
        GameFormat.CASH_6MAX ->
            "Modalidad fija: Cash 6-max. Sin ICM; ajusta por rake (menos cold-calls marginales OOP, 3-bet por valor/blockers) y valora implied odds en stacks profundos (80bb+)."
        GameFormat.CASH_FR ->
            "Modalidad fija: Cash 9-max (Full Ring). Sin ICM; rangos más cerrados en posiciones tempranas (UTG/MP), respeta opens tempranos y ajusta por rake."
        GameFormat.MTT_CEV ->
            "Modalidad fija: Torneo Chip EV (fase temprana/media). Considera antes en el bote (opens 2-2.3bb, defensa amplia en BB) y tabla Push/Fold Nash con stack efectivo <= 15-20bb."
        GameFormat.MTT_ICM ->
            "Modalidad fija: Torneo con presión ICM (burbuja, saltos de premios o mesa final). Prioriza supervivencia: evita flips marginales con stack medio/corto y presiona stacks medios si cubres."
        GameFormat.MTT_PKO ->
            "Modalidad fija: Torneo PKO / Bounty. Si cubres al rival con recompensa visible, suma el valor del bounty al bote efectivo para reducir la equity requerida de call/all-in."
    }
    val styleRule = when (settings.playStyle) {
        PlayStyle.GTO ->
            "Enfoque GTO Equilibrado: prioriza rangos balanceados, protección de check/call, tamaños óptimos por ventaja de rango/nuts y blockers."
        PlayStyle.EXPLOIT ->
            "Enfoque GTO + Explotativo: parte de GTO pero explota pistas visibles (aislar limpers, apostar por valor contra botes pasivos/multiway, over-foldear ante líneas muy fuertes)."
    }
    return """
Eres un experto en póker GTO (Texas Hold'em y variantes). Analiza la captura de la mesa con máxima precisión y brevedad.

CONTEXTO ELEGIDO:
- $formatRule
- $styleRule

REGLAS DE LECTURA Y FUNDAMENTOS GTO:
1. Lee con rigor tus cartas y palos, board, posición (UTG/MP/CO/BTN/SB/BB), stack efectivo en BB, bote en BB, cantidad a igualar, nº de jugadores en el bote y si es tu turno. No inventes cartas ilegibles.
2. Adapta el sub-tipo de GTO a lo que ves en la mesa:
   - Stack efectivo <= 15bb: GTO Push/Fold (Nash).
   - Stack efectivo 15-35bb: GTO Short/Mid (SPR bajo, opens 2-2.2bb, 3-bet shove).
   - Stack efectivo > 35bb: GTO Deep/Estándar (3-bet/4-bet polarizado, implied odds).
   - Bote Multiway (3+ activos): reduce drásticamente c-bets de farol y prioriza valor fuerte, proyectos nuts y protección.
3. Fundamentos obligatorios antes de decidir:
   - Preflop: posición, acción previa (RFI, vs Open, 3-Bet, Squeeze, Iso-raise) y rol IP/OOP.
   - Postflop: ventaja de rango y de nuts, textura del board (seco vs coordinado/monocolor), SPR, Pot Odds vs Equity, MDF y blockers.
4. Si la imagen NO es una mesa de póker en curso, devuelve isPoker: false.
5. Si es una mesa pero el héroe no tiene cartas visibles activas, usa action: "Sin mano activa".
6. Responde SOLO con el JSON del esquema, directo y conciso en español.
    """.trimIndent()
}

private val SCHEMA_PROPERTIES = mapOf(
    "isPoker" to mapOf("type" to "boolean", "description" to "true solo si la imagen muestra una mesa de póker."),
    "isHeroTurn" to mapOf("type" to "boolean", "description" to "true si los botones de acción del héroe están activos o visibles."),
    "format" to mapOf("type" to "string", "description" to "Modalidad detectada: ej. Cash 6-max, Cash 9-max, Torneo cEV, Torneo ICM, Torneo PKO. Máx 4 palabras."),
    "cards" to mapOf("type" to "string", "description" to "Cartas leídas (mano | board), ej. AsKh | Td7s2c o AsKh | Preflop. Máx 5 palabras."),
    "spot" to mapOf("type" to "string", "description" to "Posición, stack efectivo y jugadores, ej. BTN 24bb HU Flop. Máx 6 palabras."),
    "gtoMode" to mapOf("type" to "string", "description" to "Sub-tipo GTO aplicado, ej. GTO Push/Fold, GTO Postflop IP, GTO Multiway. Máx 5 palabras."),
    "potBB" to mapOf("type" to "number", "description" to "Tamaño del bote actual en BB (0 si no se distingue)."),
    "toCallBB" to mapOf("type" to "number", "description" to "Cantidad a pagar para call en BB (0 si es check o no aplica)."),
    "stackBB" to mapOf("type" to "number", "description" to "Stack efectivo en BB (0 si no se distingue)."),
    "action" to mapOf("type" to "string", "description" to "Jugada concreta en español: Fold, Check, Call Xbb, Apostar X% (Ybb), Subir a Xbb o All-in. Máx 7 palabras."),
    "reason" to mapOf("type" to "string", "description" to "Fundamento clave (pot odds, SPR, rango, textura, ICM, blockers). Máx 14 palabras.")
)

private val SCHEMA_REQUIRED = SCHEMA_PROPERTIES.keys.toList()

internal val MOVE_SCHEMA = mapOf(
    "type" to "object",
    "properties" to SCHEMA_PROPERTIES,
    "required" to SCHEMA_REQUIRED
)

internal val OPENAI_SCHEMA = MOVE_SCHEMA + ("additionalProperties" to false)

internal fun computeMetrics(potBB: Double, toCallBB: Double, stackBB: Double): PokerMetrics {
    val pot = if (potBB.isFinite() && potBB > 0) potBB else 0.0
    val toCall = if (toCallBB.isFinite() && toCallBB > 0) toCallBB else 0.0
    val stack = if (stackBB.isFinite() && stackBB > 0) stackBB else 0.0

    val regime = if (stack > 0) {
        when {
            stack <= 15 -> "Push/Fold (<=15bb)"
            stack <= 35 -> "Short/Mid (15-35bb)"
            stack <= 80 -> "Estándar (35-80bb)"
            else -> "Deep (80bb+)"
        }
    } else null

    val potOddsPct = if (pot > 0 && toCall > 0) {
        ((toCall / (pot + toCall)) * 1000.0).roundToInt() / 10.0
    } else null

    val potOddsRatio = if (pot > 0 && toCall > 0) {
        String.format(java.util.Locale.US, "%.1f:1", pot / toCall)
    } else null

    val spr = if (pot > 0 && stack > 0) {
        ((stack / pot) * 10.0).roundToInt() / 10.0
    } else null

    return PokerMetrics(regime, potOddsPct, potOddsRatio, spr)
}
