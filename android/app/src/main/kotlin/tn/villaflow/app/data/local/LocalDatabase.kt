package tn.villaflow.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert

/** The villa the app opens on. There is at most one. */
@Entity(tableName = SAVED_VILLA)
data class SavedVilla(
    @ColumnInfo(name = "villa_id") val villaId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    val membership: String,
    /** Null until the rows below have been read once. */
    @ColumnInfo(name = "read_at") val readAt: Long? = null,
    @PrimaryKey val slot: Int = 0
)

/**
 * A row as the server sent it. One per line rather than one large text: Android cannot read back more
 * than 2 MB at once.
 */
@Entity(tableName = CACHED_ROW, primaryKeys = ["kind", "id"])
data class CachedRow(val kind: String, val id: String, val json: String)

/** What was entered on this phone and is not read back from the server yet. */
@Entity(tableName = QUEUED_OPERATION, indices = [Index("operation_id", unique = true)])
data class QueuedRow(
    @ColumnInfo(name = "operation_id") val operationId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "villa_id") val villaId: String,
    val payload: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val state: String,
    val error: String?,
    val attempts: Int,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0
)

internal const val SAVED_VILLA = "saved_villa"
internal const val CACHED_ROW = "cached_row"
internal const val QUEUED_OPERATION = "queued_operation"

@Dao
interface LocalDao {
    @Query("select * from saved_villa limit 1")
    suspend fun savedVilla(): SavedVilla?

    @Upsert
    suspend fun save(villa: SavedVilla)

    @Query("delete from saved_villa")
    suspend fun deleteSavedVilla()

    @Query("select * from cached_row")
    suspend fun rows(): List<CachedRow>

    @Query("select * from cached_row where kind = :kind")
    suspend fun rows(kind: String): List<CachedRow>

    @Upsert
    suspend fun save(rows: List<CachedRow>)

    @Query("delete from cached_row where kind != :kept")
    suspend fun deleteRowsExcept(kept: String)

    @Query("delete from cached_row")
    suspend fun deleteRows()

    @Query("select * from queued_operation order by sequence")
    suspend fun queue(): List<QueuedRow>

    /** A replaced operation gets a new place, at the end. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(row: QueuedRow)

    @Query(
        "update queued_operation set state = :state, error = :error, attempts = :attempts " +
            "where operation_id = :operationId"
    )
    suspend fun update(operationId: String, state: String, error: String?, attempts: Int)

    @Query("delete from queued_operation where operation_id = :operationId")
    suspend fun dequeue(operationId: String)
}

/** [QueuedRow] is the only copy of what it holds: a new version of this database needs a migration. */
@Database(entities = [SavedVilla::class, CachedRow::class, QueuedRow::class], version = 1)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun dao(): LocalDao
}
