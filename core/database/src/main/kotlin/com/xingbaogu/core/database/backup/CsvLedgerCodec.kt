package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.Bill
import com.xingbaogu.core.model.Transfer
import com.xingbaogu.core.model.bill.LedgerItem
import com.xingbaogu.core.model.enums.BillType
import java.io.InputStream
import java.io.OutputStream
import java.io.Writer

/** Xingbaogu CSV V1 uses UTF-8, ledger IDs, epoch milliseconds and full-precision decimal amounts. */
internal object CsvLedgerCodec {
    private val version = listOf("Xingbaogu CSV", "1")
    private val header = listOf(
        "kind", "bookId", "time", "assetId", "amount", "otherAssetId", "otherAmount", "serviceCharge",
        "parentCategoryId", "childCategoryId", "remark", "tagIds", "currencyInfo", "currencyAmount", "currencyRate",
        "excludeFromBudget", "excludeFromTotal", "poiAddress",
    )

    fun reader(input: InputStream): CsvReader {
        val reader = CsvReader(input)
        requireBackup(reader.read()?.fields == version && reader.read()?.fields == header,
            AppError.UNSUPPORTED_FORMAT, "Unsupported Xingbaogu CSV header or version")
        return reader
    }

    fun writer(output: OutputStream): Writer = output.bufferedWriter(Charsets.UTF_8).also {
        it.writeRow(version)
        it.writeRow(header)
    }

    fun decode(row: CsvRecord, timestamp: Long): LedgerItem {
        val fields = row.fields
        require(fields.size == header.size)
        val bookId = fields.id(1)
        val time = fields[2]?.toLongOrNull() ?: invalidRow()
        val assetId = fields.id(3)
        val amount = fields.amount(4)
        val remark = fields[10]
        val tags = fields[11]?.split('|')?.map { it.toLongOrNull()?.takeIf { id -> id > 0 } ?: invalidRow() }
            ?.distinct().orEmpty()
        return when (val kind = fields[0]) {
            "expense", "income" -> {
                require(fields.subList(5, 8).all { it == null })
                val bill = Bill(bookId = bookId, type = if (kind == "expense") BillType.EXPENSE else BillType.INCOME,
                    amount = amount, assetId = assetId, parentCategoryId = fields.id(8), childCategoryId = fields.optionalId(9),
                    time = time, remark = remark, tagIds = tags, currencyInfo = fields[12],
                    currencyAmount = fields[13]?.let { fields.amount(13) }, currencyRate = fields[14]?.let { fields.amount(14) },
                    excludeFromBudget = fields.flag(15), excludeFromTotal = fields.flag(16), poiAddress = fields[17],
                    createTime = timestamp, updateTime = timestamp)
                LedgerItem.Bill(bill, "", "", "")
            }
            "transfer" -> {
                require((fields.subList(8, 10) + fields.subList(12, 18)).all { it == null })
                val transfer = Transfer(bookId = bookId, fromAssetId = assetId, toAssetId = fields.id(5),
                    fromAmount = amount, toAmount = fields.amount(6), serviceCharge = fields.amount(7),
                    time = time, remark = remark, tagIds = tags, createTime = timestamp, updateTime = timestamp)
                LedgerItem.Transfer(transfer, "", "")
            }
            else -> invalidRow()
        }
    }

    fun write(writer: Writer, item: LedgerItem) = when (item) {
        is LedgerItem.Bill -> with(item.bill) {
            writer.writeRow(listOf(
                if (type == BillType.EXPENSE) "expense" else "income", bookId.toString(), time.toString(),
                assetId.toString(), amount.toString(), null, null, null, parentCategoryId.toString(), childCategoryId?.toString(),
                remark, tagIds.csvValue(), currencyInfo, currencyAmount?.toString(), currencyRate?.toString(),
                if (excludeFromBudget) "1" else "0", if (excludeFromTotal) "1" else "0", poiAddress,
            ))
        }
        is LedgerItem.Transfer -> with(item.transfer) {
            writer.writeRow(listOf("transfer", bookId.toString(), time.toString(), fromAssetId.toString(),
                fromAmount.toString(), toAssetId.toString(), toAmount.toString(), serviceCharge.toString(), null, null,
                remark, tagIds.csvValue(), null, null, null, null, null, null))
        }
    }

    fun write(writer: Writer, row: CsvRecord) = writer.writeRow(row.fields)

    private fun List<Long>.csvValue(): String? = takeIf { it.isNotEmpty() }?.joinToString("|")
    private fun List<String?>.id(index: Int): Long = get(index)?.toLongOrNull()?.takeIf { it > 0 } ?: invalidRow()
    private fun List<String?>.optionalId(index: Int): Long? = get(index)?.let { raw -> raw.toLongOrNull()?.takeIf { it > 0 } ?: invalidRow() }
    private fun List<String?>.amount(index: Int): Double = get(index)?.takeIf(DECIMAL::matches)
        ?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: invalidRow()
    private fun List<String?>.flag(index: Int): Boolean = when (get(index)) {
        "0" -> false
        "1" -> true
        else -> invalidRow()
    }

    private fun invalidRow(): Nothing = throw IllegalArgumentException("Invalid ledger row")
    private val DECIMAL = Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")
}

private fun Writer.writeRow(fields: List<String?>) {
    fields.forEachIndexed { index, value ->
        if (index > 0) write(','.code)
        if (value != null) {
            if (value.isEmpty() || value.any { it == '"' || it == ',' || it == '\r' || it == '\n' }) {
                write('"'.code)
                write(value.replace("\"", "\"\""))
                write('"'.code)
            } else write(value)
        }
    }
    write("\r\n")
}
