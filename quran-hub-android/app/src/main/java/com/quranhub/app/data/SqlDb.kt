package com.quranhub.app.data

/** A row of a query result. Columns are 0-based. */
interface SqlRow {
    fun int(column: Int): Int
    fun float(column: Int): Float
    fun string(column: Int): String?
    fun isNull(column: Int): Boolean
}

/**
 * Minimal read-only SQL access, so the layout code runs on Android's SQLite
 * and, in unit tests, on a JDBC SQLite driver.
 */
interface SqlDb {
    fun <T> query(sql: String, args: List<Any> = emptyList(), row: (SqlRow) -> T): List<T>
}
