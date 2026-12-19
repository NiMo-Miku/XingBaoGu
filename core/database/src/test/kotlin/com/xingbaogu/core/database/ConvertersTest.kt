package com.xingbaogu.core.database

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlinx.serialization.SerializationException

internal class ConvertersTest {
    private val converters = Converters()

    @Test
    fun `null and blank inputs map to empty lists`() {
        assertEquals("[]", converters.fromLongList(null))
        assertEquals("[]", converters.fromLongList(emptyList()))
        for (input in listOf(null, "", " \n\t", "[]")) {
            assertEquals(emptyList<Long>(), converters.toLongList(input))
        }
    }

    @Test
    fun `integers round trip exactly and keep their order and duplicates`() {
        val ids = listOf(1L, 11L, 1L, Long.MIN_VALUE, Long.MAX_VALUE)
        val json = "[1,11,1,-9223372036854775808,9223372036854775807]"
        assertEquals(json, converters.fromLongList(ids))
        assertEquals(ids, converters.toLongList(json))
        assertEquals(listOf(1L, 11L), converters.toLongList(" [1, 11] "))
    }

    @Test
    fun `corrupt JSON and non-integer elements are reported`() {
        val invalid = listOf("[", "[1,]", "{}", "null", "[null]", "[true]", "[1.5]", "[1e2]",
            "[\"1\"]", "[[1]]", "[9223372036854775808]")
        for (input in invalid) {
            assertThrows(SerializationException::class.java, { converters.toLongList(input) }, input)
        }
    }
}
