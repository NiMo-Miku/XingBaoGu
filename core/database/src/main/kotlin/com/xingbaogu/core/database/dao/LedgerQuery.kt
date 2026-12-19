package com.xingbaogu.core.database.dao

// The converter writes compact arrays of unquoted integers. Match whole tokens on API 26.
internal const val LEDGER_RANGE = """
    entry.bookId = :bookId AND entry.time >= :startInclusive AND entry.time < :endExclusive
"""
internal const val LEDGER_PAGE_RANGE = """
    entry.bookId = :bookId AND entry.time >= :startInclusive
    AND entry.time <= COALESCE(:endExclusive - 1, 9223372036854775807)
"""
internal const val LEDGER_TAG_MATCH = """
    instr(',' || substr(entry.tagIds, 2, length(entry.tagIds) - 2) || ',',
        ',' || CAST(:tagId AS TEXT) || ',') > 0
"""
internal const val LEDGER_PAGE_FILTERS = """
    AND (:tagId IS NULL OR
""" + LEDGER_TAG_MATCH + """
    )
    AND (:keyword IS NULL OR instr(lower(entry.remark), lower(:keyword)) > 0)
    AND (:beforeTime IS NULL OR entry.time < :beforeTime
        OR (entry.time = :beforeTime AND (:includeCursorTime OR entry.id < :beforeId)))
"""
internal const val LEDGER_PAGE_ORDER = " ORDER BY entry.time DESC, entry.id DESC LIMIT :limit"
