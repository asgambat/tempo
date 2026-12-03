package com.cappielloantonio.tempo.subsonic.utils

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.internal.bind.util.ISO8601Utils
import java.lang.reflect.Type
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deserializzatore tollerante per i campi `Date` delle risposte Subsonic.
 *
 * Alcuni server (gonic) restituiscono `""` per le date non valorizzate, ad esempio `played`
 * di un album mai ascoltato. Il deserializzatore di default di Gson solleva
 * `JsonSyntaxException` su stringa vuota e fa fallire l'intera risposta, quindi la stringa
 * vuota viene qui trattata come "data assente" (null). Per il resto si mantiene lo stesso
 * comportamento del client: prima il formato configurato, poi ISO-8601.
 */
class LenientDateDeserializer(private val pattern: String) : JsonDeserializer<Date> {

    private val format = SimpleDateFormat(pattern, Locale.US)

    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext,
    ): Date? {
        if (json.isJsonNull) return null
        if (!json.isJsonPrimitive) return null

        val value = json.asString
        if (value.isBlank()) return null

        runCatching { format.parse(value) }.getOrNull()?.let { return it }

        runCatching { ISO8601Utils.parse(value, ParsePosition(0)) }.getOrNull()?.let { return it }

        throw JsonParseException("Failed parsing '$value' as Date")
    }
}
