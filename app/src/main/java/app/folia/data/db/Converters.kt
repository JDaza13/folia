package app.folia.data.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val stringList = ListSerializer(String.serializer())

    @TypeConverter
    fun stringListToJson(list: List<String>): String = Json.encodeToString(stringList, list)

    @TypeConverter
    fun jsonToStringList(json: String?): List<String> =
        if (json.isNullOrBlank()) emptyList()
        else runCatching { Json.decodeFromString(stringList, json) }.getOrDefault(emptyList())
}
