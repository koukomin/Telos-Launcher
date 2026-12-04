package de.mm20.launcher2.database

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

/**
 * A portable SQLite image of the launcher tables. A Room transaction supplies a consistent
 * snapshot even if a writer appends a WAL frame after the checkpoint. Import uses a Room
 * transaction as well, so open DAOs keep their connection and see the replacement on commit.
 */
internal class RoomFullSnapshot(private val room: AppDatabase) : FullSnapshotComponent {
    override val id = "room"
    override val group = FullSnapshotGroup.Launcher

    override suspend fun backup(toDir: File) = withContext(Dispatchers.IO) {
        val execution = coroutineContext
        val live = room.openHelper.writableDatabase
        TelosDatabaseMaintenance.checkpointForSnapshot(live)
        val output = File(toDir, FILE_NAME)
        val temporary = File(toDir, "$FILE_NAME.tmp")
        try {
            SQLiteDatabase.openDatabase(
                temporary.path,
                null,
                SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ).use { image ->
                image.disableWriteAheadLogging()
                image.rawQuery("PRAGMA journal_mode=DELETE", null).use {
                    check(it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true))
                }
                room.runInTransaction {
                    val schema = schema(live)
                    image.beginTransaction()
                    try {
                        image.version = schema.version
                        image.execSQL(METADATA_SQL)
                        image.execSQL("INSERT INTO snapshot_identity VALUES (?)", arrayOf(schema.identity))
                        for (table in schema.tables) {
                            execution.ensureActive()
                            image.execSQL(table.snapshotSql)
                            live.query(table.selectSql).use { rows ->
                                copyRows(rows, table, execution::ensureActive) { args ->
                                    image.execSQL(table.insertSql, args)
                                }
                            }
                        }
                        image.setTransactionSuccessful()
                    } finally {
                        image.endTransaction()
                    }
                }
            }
            execution.ensureActive()
            Files.move(temporary.toPath(), output.toPath(), ATOMIC_MOVE)
        } finally {
            temporary.delete()
        }
        Unit
    }

    override suspend fun validate(fromDir: File) = withContext(Dispatchers.IO) {
        val schema = schema(room.openHelper.writableDatabase)
        openImage(fromDir).use { validateImage(it, schema) }
    }

    override suspend fun restore(fromDir: File) = withContext(Dispatchers.IO) {
        val execution = coroutineContext
        val live = room.openHelper.writableDatabase
        val schema = schema(live)
        openImage(fromDir).use { image ->
            validateImage(image, schema)
            room.runInTransaction {
                for (table in schema.tables) {
                    execution.ensureActive()
                    live.execSQL("DELETE FROM ${identifier(table.name)}")
                    image.rawQuery(table.selectSql, null).use { rows ->
                        copyRows(rows, table, execution::ensureActive) { args ->
                            live.execSQL(table.insertSql, args)
                        }
                    }
                }
                execution.ensureActive()
            }
        }
    }

    private fun openImage(fromDir: File): SQLiteDatabase {
        val file = File(fromDir, FILE_NAME)
        require(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) { "Missing Room snapshot" }
        return SQLiteDatabase.openDatabase(
            file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
    }

    private fun validateImage(image: SQLiteDatabase, schema: Schema) {
        require(image.version == schema.version) { "Incompatible Room schema version" }
        val expected = schema.tables.associate { it.name to it.snapshotSql } + (METADATA_TABLE to METADATA_SQL)
        val actual = image.rawQuery("SELECT name, type, sql FROM sqlite_master", null).use { rows ->
            buildMap {
                while (rows.moveToNext()) {
                    require(rows.getString(1) == "table") { "Unexpected object in Room snapshot schema" }
                    put(rows.getString(0), rows.getString(2))
                }
            }
        }
        require(actual == expected) { "Unexpected Room snapshot layout" }
        image.rawQuery("SELECT identity_hash FROM snapshot_identity", null).use { rows ->
            require(rows.moveToFirst() && rows.getString(0) == schema.identity && !rows.moveToNext()) {
                "Incompatible Room schema identity"
            }
        }
        image.rawQuery("PRAGMA quick_check(1)", null).use { rows ->
            require(rows.moveToFirst() && rows.getString(0) == "ok" && !rows.moveToNext()) {
                "Invalid Room snapshot data"
            }
        }
        for (table in schema.tables) {
            val conditions = table.columns.joinToString(" OR ") { it.invalidTypeSql }
            image.rawQuery("SELECT 1 FROM ${identifier(table.name)} WHERE $conditions LIMIT 1", null).use { rows ->
                require(!rows.moveToFirst()) { "Invalid column values in Room snapshot" }
            }
        }
    }

    private fun schema(live: SupportSQLiteDatabase): Schema {
        val identity = live.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { rows ->
            check(rows.moveToFirst()) { "Missing Room schema identity" }
            rows.getString(0)
        }
        val tables = LAUNCHER_TABLES.map { name ->
            live.query("PRAGMA table_info(${identifier(name)})").use { rows ->
                val columns = buildList {
                    while (rows.moveToNext()) {
                        val columnName = rows.getString(1)
                        val type = rows.getString(2).uppercase(java.util.Locale.ROOT)
                        check(type in setOf("TEXT", "INTEGER", "REAL", "BLOB")) {
                            "Unsupported Room column type"
                        }
                        add(Column(columnName, type, rows.getInt(3) != 0))
                    }
                }.sortedBy(Column::name)
                check(columns.isNotEmpty()) { "Missing Room table" }
                Table(name, columns)
            }
        }
        return Schema(live.version, identity, tables)
    }

    private fun copyRows(
        rows: Cursor,
        table: Table,
        checkpoint: () -> Unit,
        insert: (Array<Any?>) -> Unit,
    ) {
        while (rows.moveToNext()) {
            checkpoint()
            val args = Array<Any?>(table.columns.size) { column ->
                when (rows.getType(column)) {
                    Cursor.FIELD_TYPE_NULL -> null
                    Cursor.FIELD_TYPE_INTEGER -> rows.getLong(column)
                    Cursor.FIELD_TYPE_FLOAT -> rows.getDouble(column)
                    Cursor.FIELD_TYPE_STRING -> rows.getString(column)
                    Cursor.FIELD_TYPE_BLOB -> rows.getBlob(column)
                    else -> error("Unsupported SQLite value")
                }
            }
            insert(args)
        }
    }

    private data class Schema(val version: Int, val identity: String, val tables: List<Table>)

    private data class Table(val name: String, val columns: List<Column>) {
        private val columnNames = columns.joinToString(", ") { identifier(it.name) }
        val snapshotSql = "CREATE TABLE ${identifier(name)} ($columnNames)"
        val selectSql = "SELECT $columnNames FROM ${identifier(name)}"
        val insertSql = "INSERT INTO ${identifier(name)} ($columnNames) VALUES (${columns.joinToString(", ") { "?" }})"
    }

    private data class Column(val name: String, val type: String, val required: Boolean) {
        val invalidTypeSql: String
            get() {
                val allowed = when (type) {
                    "REAL" -> "'real','integer'"
                    else -> "'${type.lowercase(java.util.Locale.ROOT)}'"
                } + if (required) "" else ",'null'"
                return "typeof(${identifier(name)}) NOT IN ($allowed)"
            }
    }

    companion object {
        private const val FILE_NAME = "room.sqlite"
        private const val METADATA_TABLE = "snapshot_identity"
        private const val METADATA_SQL = "CREATE TABLE snapshot_identity (identity_hash TEXT NOT NULL)"

        // StoreItem is exported separately by the Store group. The allowlist also excludes
        // legacy backing tables and future tables until their contents have been reviewed.
        private val LAUNCHER_TABLES = listOf(
            "forecasts", "Searchable", "Currency", "Icons", "IconPack", "Widget",
            "CustomAttributes", "SearchAction", "Theme", "Plugins", "Shapes",
            "Transparencies", "Typography",
        )

        private fun identifier(value: String): String = "\"${value.replace("\"", "\"\"")}\""
    }
}
