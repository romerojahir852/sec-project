package com.pokescan.ai.ai

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okio.BufferedSource

internal fun readAdvice(source: BufferedSource): PokerAdvice {
    val text = StringBuilder()
    var complete = false
    while (!complete) {
        val line = source.readUtf8Line() ?: break
        if (!line.startsWith("data:")) continue
        val data = line.substring(5).trim()
        if (data.isEmpty() || data == "[DONE]") continue
        val event = runCatching { JsonParser.parseString(data).asJsonObject }.getOrNull() ?: continue
        when (event.strOrNull("event_type") ?: event.strOrNull("type")) {
            "step.delta", "content.delta" -> {
                val delta = event["delta"]?.takeIf { it.isJsonObject }?.asJsonObject
                if (delta?.strOrNull("type") == "text") {
                    text.append(delta.strOrNull("text").orEmpty())
                }
            }
            "response.output_text.delta" -> text.append(event.strOrNull("delta").orEmpty())
            "interaction.completed", "response.completed", "response.output_text.done" -> complete = true
            "error", "interaction.failed", "response.failed", "response.incomplete" -> error("API")
        }
        require(text.length <= 1400)
    }
    require(complete)
    return parseAdviceJson(text.toString())
}

internal fun parseAdviceJson(raw: String): PokerAdvice {
    val cleaned = raw
        .replace(Regex("^```(?:json)?", RegexOption.IGNORE_CASE), "")
        .replace(Regex("```$"), "")
        .trim()

    val obj: JsonObject = runCatching { JsonParser.parseString(cleaned).asJsonObject }.getOrNull()
        ?: run {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            require(start >= 0 && end > start)
            JsonParser.parseString(cleaned.substring(start, end + 1)).asJsonObject
        }

    if (obj.boolOrNull("isPoker") == false) throw NotPokerTableException()

    val action = cleanField(obj.strOrNull("action"), 8)
    require(validMove(action))

    val potBB = obj.doubleOrZero("potBB")
    val toCallBB = obj.doubleOrZero("toCallBB")
    val stackBB = obj.doubleOrZero("stackBB")

    return PokerAdvice(
        move = action,
        isHeroTurn = obj.boolOrNull("isHeroTurn") != false,
        format = cleanField(obj.strOrNull("format"), 5),
        cards = cleanField(obj.strOrNull("cards"), 6),
        spot = cleanField(obj.strOrNull("spot"), 7),
        gtoMode = cleanField(obj.strOrNull("gtoMode"), 6),
        reason = cleanField(obj.strOrNull("reason"), 16),
        metrics = computeMetrics(potBB, toCallBB, stackBB)
    )
}

private fun JsonObject.strOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString

private fun JsonObject.boolOrNull(key: String): Boolean? =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

private fun JsonObject.doubleOrZero(key: String): Double =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble ?: 0.0

internal fun cleanField(value: String?, maxWords: Int): String {
    val text = value.orEmpty()
        .replace(Regex("[→\\r\\n]+"), " ")
        .replace(Regex("[*`#\"]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (text.isEmpty()) return ""
    return text.split(' ').take(maxWords).joinToString(" ")
}

internal fun validMove(move: String): Boolean =
    move.isNotBlank() &&
        move.split(Regex("""\s+""")).size <= 12 &&
        move.none { it in "*`#\r\n" }
