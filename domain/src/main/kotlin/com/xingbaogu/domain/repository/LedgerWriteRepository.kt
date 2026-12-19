package com.xingbaogu.domain.repository

public interface LedgerWriteRepository {
    /**
     * Runs all scope operations in one local transaction and returns [T] after commit.
     * Any failure or cancellation must unwind the block and roll back. Translate exceptions to
     * domain results outside the transaction. Keep file and network work outside the block.
     */
    public suspend fun <T> inTransaction(block: suspend LedgerWriteScope.() -> T): T
}
