package com.aicattalk.core.database

import androidx.room.TypeConverter

/** Enums are persisted by name; unknown names decode to null-safe defaults. */
class Converters {
    @TypeConverter
    fun fromStringList(value: List<String>?): String? = value?.joinToString("\u001F")

    @TypeConverter
    fun toStringList(value: String?): List<String>? =
        value?.takeIf { it.isNotEmpty() }?.split("\u001F")
}
