package com.laragon.android.core

import android.database.sqlite.SQLiteDatabase
import java.io.File

data class DatabaseInfo(
    val name: String,
    val file: File,
    val sizeBytes: Long,
    val tableCount: Int
)

data class QueryResult(
    val isSelect: Boolean,
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val affectedMessage: String = "",
    val durationMs: Long = 0L,
    val error: String? = null
)

class DatabaseManager(private val dataDir: File) {

    private val validDbName = Regex("^[a-zA-Z0-9_-]{1,48}$")

    fun ensureDefaultDatabase() {
        if (!dataDir.exists()) dataDir.mkdirs()
        val defaultDb = File(dataDir, "laragon.db")
        if (!defaultDb.exists()) {
            createDatabase("laragon")
            executeQuery(
                "laragon",
                """
                CREATE TABLE IF NOT EXISTS projects (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    stack TEXT NOT NULL,
                    created_at TEXT DEFAULT CURRENT_TIMESTAMP
                );
                """.trimIndent()
            )
            executeQuery(
                "laragon",
                "INSERT INTO projects (name, stack) VALUES ('laragon-welcome', 'HTML/PHP/SQLite');"
            )
        }
    }

    fun listDatabases(): List<DatabaseInfo> {
        if (!dataDir.exists()) return emptyList()
        return dataDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("db", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                val dbName = file.nameWithoutExtension
                DatabaseInfo(
                    name = dbName,
                    file = file,
                    sizeBytes = file.length(),
                    tableCount = listTables(dbName).size
                )
            }
            .orEmpty()
    }

    fun createDatabase(name: String): Result<File> {
        val clean = name.trim()
        if (!validDbName.matches(clean)) {
            return Result.failure(IllegalArgumentException("Invalid database name."))
        }
        if (!dataDir.exists()) dataDir.mkdirs()
        val dbFile = File(dataDir, "$clean.db")
        if (dbFile.exists()) {
            return Result.failure(IllegalStateException("Database '$clean' already exists."))
        }
        return try {
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            db.close()
            Result.success(dbFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteDatabase(name: String): Boolean {
        val dbFile = File(dataDir, "$name.db")
        val walFile = File(dataDir, "$name.db-wal")
        val shmFile = File(dataDir, "$name.db-shm")
        val deleted = dbFile.delete()
        walFile.delete()
        shmFile.delete()
        return deleted
    }

    fun listTables(dbName: String): List<String> {
        val dbFile = File(dataDir, "$dbName.db")
        if (!dbFile.exists()) return emptyList()
        val tables = mutableListOf<String>()
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' ORDER BY name",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    tables.add(cursor.getString(0))
                }
            }
        } catch (_: Exception) {
            // Return whatever was read
        } finally {
            db?.close()
        }
        return tables
    }

    fun executeQuery(dbName: String, sql: String): QueryResult {
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) {
            return QueryResult(isSelect = false, error = "Empty SQL query.")
        }
        val dbFile = File(dataDir, "$dbName.db")
        if (!dbFile.exists()) {
            return QueryResult(isSelect = false, error = "Database '$dbName' not found.")
        }

        val start = System.currentTimeMillis()
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            val upper = trimmed.uppercase()
            val returnsRows = upper.startsWith("SELECT") ||
                upper.startsWith("PRAGMA") ||
                upper.startsWith("EXPLAIN") ||
                upper.startsWith("WITH")

            if (returnsRows) {
                db.rawQuery(trimmed, null).use { cursor ->
                    val cols = cursor.columnNames.toList()
                    val rows = mutableListOf<List<String>>()
                    while (cursor.moveToNext() && rows.size < 250) {
                        val row = (0 until cursor.columnCount).map { idx ->
                            cursor.getString(idx) ?: "NULL"
                        }
                        rows.add(row)
                    }
                    val elapsed = System.currentTimeMillis() - start
                    QueryResult(
                        isSelect = true,
                        columns = cols,
                        rows = rows,
                        affectedMessage = "${rows.size} row(s)",
                        durationMs = elapsed
                    )
                }
            } else {
                val statements = trimmed.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                for (stmt in statements) {
                    db.execSQL(stmt)
                }
                val elapsed = System.currentTimeMillis() - start
                QueryResult(
                    isSelect = false,
                    affectedMessage = "OK (${statements.size} statement(s) executed)",
                    durationMs = elapsed
                )
            }
        } catch (e: Exception) {
            QueryResult(
                isSelect = false,
                durationMs = System.currentTimeMillis() - start,
                error = e.message ?: "SQL error"
            )
        } finally {
            db?.close()
        }
    }

    fun exportSqlDump(dbName: String): Result<File> {
        val dbFile = File(dataDir, "$dbName.db")
        if (!dbFile.exists()) {
            return Result.failure(IllegalArgumentException("Database '$dbName' not found."))
        }
        val outFile = File(dataDir, "${dbName}_dump.sql")
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val sb = StringBuilder()
            sb.appendLine("-- Laragon Android SQLite Dump: $dbName")
            sb.appendLine("BEGIN TRANSACTION;")

            val schemas = mutableListOf<Pair<String, String>>()
            db.rawQuery(
                "SELECT name, sql FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val tName = c.getString(0)
                    val tSql = c.getString(1) ?: continue
                    schemas.add(tName to tSql)
                }
            }

            for ((tableName, createSql) in schemas) {
                sb.appendLine("$createSql;")
                db.rawQuery("SELECT * FROM \"$tableName\"", null).use { rows ->
                    val colCount = rows.columnCount
                    while (rows.moveToNext()) {
                        val vals = (0 until colCount).joinToString(", ") { i ->
                            val v = rows.getString(i)
                            if (v == null) "NULL" else "'${v.replace("'", "''")}'"
                        }
                        sb.appendLine("INSERT INTO \"$tableName\" VALUES ($vals);")
                    }
                }
            }

            sb.appendLine("COMMIT;")
            outFile.writeText(sb.toString())
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            db?.close()
        }
    }
}
