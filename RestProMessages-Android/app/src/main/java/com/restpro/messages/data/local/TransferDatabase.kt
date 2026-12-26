package com.restpro.messages.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "transfers",
    indices = [
        Index(value = ["transactionId"], unique = true),
        Index(value = ["receivedAt"])
    ]
)
data class TransferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val provider: String,
    val amount: String,
    val currency: String = "EGP",
    val senderPhone: String = "",
    val senderName: String = "",
    val walletNumber: String = "",
    val balance: String = "",
    val transactionDate: String = "",
    val transactionTime: String = "",
    val transactionId: String,
    val rawMessage: String = "",
    val receivedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = "PENDING"
)

@Dao
interface TransferDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(transfer: TransferEntity): Long

    @Query("SELECT * FROM transfers ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY receivedAt DESC")
    suspend fun getAll(): List<TransferEntity>

    @Query("SELECT * FROM transfers WHERE transactionId = :transactionId LIMIT 1")
    suspend fun findByTransactionId(transactionId: String): TransferEntity?

    @Query("SELECT COUNT(*) FROM transfers")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM transfers WHERE syncStatus = 'PENDING' OR syncStatus = 'SENDING' ORDER BY receivedAt ASC")
    suspend fun getPendingTransfers(): List<TransferEntity>

    @Query("UPDATE transfers SET syncStatus = :status WHERE transactionId = :transactionId")
    suspend fun updateSyncStatus(transactionId: String, status: String)

    @Query("UPDATE transfers SET syncStatus = 'DELIVERED' WHERE transactionId = :transactionId")
    suspend fun markDelivered(transactionId: String)

    @Query("UPDATE transfers SET syncStatus = 'PENDING' WHERE transactionId = :transactionId")
    suspend fun markPending(transactionId: String)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [TransferEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TransferDatabase : RoomDatabase() {
    abstract fun transferDao(): TransferDao

    companion object {
        @Volatile
        private var INSTANCE: TransferDatabase? = null

        fun getInstance(context: Context): TransferDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TransferDatabase::class.java,
                    "restpro_messages.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
