package com.quranhub.app.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** Read-only [SqlDb] over an SQLite file. */
class AndroidSqlDb(file: File) : SqlDb {
    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)

    override fun <T> query(sql: String, args: List<Any>, row: (SqlRow) -> T): List<T> {
        val result = mutableListOf<T>()
        db.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { cursor ->
            val wrapper = CursorRow(cursor)
            while (cursor.moveToNext()) result += row(wrapper)
        }
        return result
    }

    private class CursorRow(private val cursor: Cursor) : SqlRow {
        override fun int(column: Int) = cursor.getInt(column)
        override fun float(column: Int) = cursor.getFloat(column)
        override fun string(column: Int): String? = if (cursor.isNull(column)) null else cursor.getString(column)
        override fun isNull(column: Int) = cursor.isNull(column)
    }
}
