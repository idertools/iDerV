package com.example

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "kv_records")
data class KvRecord(
    @PrimaryKey val recordKey: String,
    val recordValue: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface KvDao {
    @Query("SELECT * FROM kv_records ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<KvRecord>>

    @Query("SELECT * FROM kv_records ORDER BY updatedAt DESC")
    fun getAllSnapshot(): List<KvRecord>

    @Query("SELECT * FROM kv_records WHERE recordKey = :key LIMIT 1")
    fun getByKeySnapshot(key: String): KvRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertBlocking(record: KvRecord)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: KvRecord)

    @Query("DELETE FROM kv_records WHERE recordKey = :key")
    fun deleteByKeyBlocking(key: String): Int

    @Query("DELETE FROM kv_records WHERE recordKey = :key")
    suspend fun deleteByKey(key: String): Int

    @Query("SELECT COUNT(*) FROM kv_records")
    fun countSnapshot(): Int
}

@Database(entities = [KvRecord::class], version = 1, exportSchema = false)
abstract class NodeDatabase : RoomDatabase() {
    abstract fun kvDao(): KvDao

    companion object {
        @Volatile
        private var INSTANCE: NodeDatabase? = null

        fun getInstance(context: Context): NodeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NodeDatabase::class.java,
                    "ider_vps_node.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

/**
 * Repository wrapping the local Room SQLite database with strict key/value validation.
 * Used by both the Compose UI (Flow) and the embedded HTTP REST API (IO thread).
 */
class KvRepository private constructor(private val dao: KvDao) {
    val records: Flow<List<KvRecord>> = dao.observeAll()

    fun getAllBlocking(): List<KvRecord> = dao.getAllSnapshot()

    fun getByKeyBlocking(key: String): KvRecord? = dao.getByKeySnapshot(key.trim())

    fun countBlocking(): Int = dao.countSnapshot()

    fun validateEntry(rawKey: String, rawValue: String): Pair<String, String>? {
        val key = rawKey.trim()
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH) return null
        if (!KEY_REGEX.matches(key)) return null
        if (rawValue.length > MAX_VALUE_LENGTH) return null
        return key to rawValue
    }

    suspend fun put(rawKey: String, rawValue: String): Result<KvRecord> {
        val valid = validateEntry(rawKey, rawValue)
            ?: return Result.failure(IllegalArgumentException("Key hanya boleh huruf, angka, _ - . : (maks $MAX_KEY_LENGTH karakter) dan value maks 64KB."))
        val record = KvRecord(recordKey = valid.first, recordValue = valid.second)
        dao.upsert(record)
        return Result.success(record)
    }

    fun putBlocking(rawKey: String, rawValue: String): Result<KvRecord> {
        val valid = validateEntry(rawKey, rawValue)
            ?: return Result.failure(IllegalArgumentException("Key hanya boleh huruf, angka, _ - . : (maks $MAX_KEY_LENGTH karakter) dan value maks 64KB."))
        val record = KvRecord(recordKey = valid.first, recordValue = valid.second)
        dao.upsertBlocking(record)
        return Result.success(record)
    }

    suspend fun delete(key: String): Boolean = dao.deleteByKey(key.trim()) > 0

    fun deleteBlocking(key: String): Boolean = dao.deleteByKeyBlocking(key.trim()) > 0

    companion object {
        private const val MAX_KEY_LENGTH = 128
        private const val MAX_VALUE_LENGTH = 65536
        private val KEY_REGEX = Regex("^[A-Za-z0-9_.:-]+$")

        @Volatile
        private var INSTANCE: KvRepository? = null

        fun getInstance(context: Context): KvRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: KvRepository(NodeDatabase.getInstance(context).kvDao())
                    .also { INSTANCE = it }
            }
        }
    }
}
