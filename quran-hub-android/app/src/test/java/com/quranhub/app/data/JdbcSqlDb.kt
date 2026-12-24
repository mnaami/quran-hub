package com.quranhub.app.data

import java.io.File
import java.sql.DriverManager
import java.sql.ResultSet

/** [SqlDb] over the SQLite JDBC driver, for JVM unit tests. */
class JdbcSqlDb(file: File) : SqlDb {
    private val connection = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")

    override fun <T> query(sql: String, args: List<Any>, row: (SqlRow) -> T): List<T> {
        connection.prepareStatement(sql).use { statement ->
            args.forEachIndexed { i, arg -> statement.setObject(i + 1, arg) }
            statement.executeQuery().use { rs ->
                val wrapper = object : SqlRow {
                    override fun int(column: Int) = rs.getInt(column + 1)
                    override fun float(column: Int) = rs.getFloat(column + 1)
                    override fun string(column: Int): String? = rs.getString(column + 1)
                    override fun isNull(column: Int): Boolean { rs.getObject(column + 1); return rs.wasNull() }
                }
                return generateSequence { if (rs.next()) row(wrapper) else null }.toList()
            }
        }
    }
}
