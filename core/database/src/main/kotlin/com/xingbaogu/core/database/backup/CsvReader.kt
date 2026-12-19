package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

internal data class CsvRecord(val line: Long, val fields: List<String?>)

/** Handles physical line numbers, doubled quotes, embedded CRLF, and a UTF-8 BOM. */
internal class CsvReader(input: InputStream, private val separator: Char = ',', charset: java.nio.charset.Charset = Charsets.UTF_8) {
    private val reader = InputStreamReader(input, charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)).buffered()
    private var line = 1L
    private var previousCr = false
    private var next = readChar().let { if (it == '\uFEFF'.code) readChar() else it }

    fun read(): CsvRecord? {
        if (next == -1) return null
        val start = line
        val fields = mutableListOf<String?>()
        var remaining = MAX_ROW_CHARS
        do {
            corruptUnless(fields.size < MAX_FIELDS, "CSV row has too many columns")
            val field = StringBuilder()
            val quoted = next == '"'.code
            fun append(value: Int) {
                corruptUnless(remaining-- > 0, "CSV row exceeds the size limit")
                field.append(value.toChar())
            }
            if (quoted) {
                advance()
                while (true) {
                    corruptUnless(next != -1, "Unterminated quoted CSV field")
                    if (next == '"'.code) {
                        advance()
                        if (next != '"'.code) break
                    }
                    append(next)
                    advance()
                }
                corruptUnless(atSeparator(), "Unexpected data after quoted CSV field")
            } else {
                while (!atSeparator()) {
                    corruptUnless(next != '"'.code, "Unexpected quote in CSV field")
                    append(next)
                    advance()
                }
            }
            fields += field.toString().takeIf { quoted || it.isNotEmpty() }
            if (next != separator.code) break
            advance()
        } while (true)
        if (next == '\r'.code) {
            advance()
            if (next == '\n'.code) advance()
        } else if (next == '\n'.code) advance()
        return CsvRecord(start, fields)
    }

    private fun atSeparator(): Boolean = next == -1 || next == separator.code || next == '\r'.code || next == '\n'.code

    private fun advance() {
        if (next == '\r'.code || (next == '\n'.code && !previousCr)) line++
        previousCr = next == '\r'.code
        next = readChar()
    }

    private fun readChar(): Int = try {
        reader.read()
    } catch (failure: CharacterCodingException) {
        throw BackupFailure(AppError.CORRUPT_DATA, "CSV is not valid UTF-8", failure)
    }

    private companion object {
        const val MAX_ROW_CHARS = 1024 * 1024
        const val MAX_FIELDS = 128
    }
}
