package io.github.smsbridge.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

object DeliveryState {
    const val PENDING = "pending"
    const val SENDING = "sending"
    const val SENT = "sent"
    const val FAILED = "failed"
    const val ARCHIVED = "archived"
    const val FILTERED = "filtered"
}

@Entity(tableName = "messages", indices = [Index("receivedAt"), Index(value = ["status", "nextAttemptAt"])])
data class SmsRecord(
    @PrimaryKey val id: String,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val subscriptionId: Int,
    val source: String = "live",
    val status: String = DeliveryState.ARCHIVED,
    val payload: String = "",
    val destinationHash: String = "",
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val lastError: String = "",
    val isRead: Boolean = false,
)

data class MessageStats(val total: Int = 0, val pending: Int = 0, val sent: Int = 0, val failed: Int = 0)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE (:query = '' OR instr(lower(sender), lower(:query)) > 0 OR instr(lower(body), lower(:query)) > 0) AND (:state = '' OR status = :state) ORDER BY receivedAt DESC LIMIT 500")
    fun observe(query: String, state: String): Flow<List<SmsRecord>>

    @Query("SELECT count(*) AS total, COALESCE(sum(CASE WHEN status IN ('pending','sending') THEN 1 ELSE 0 END),0) AS pending, COALESCE(sum(CASE WHEN status = 'sent' THEN 1 ELSE 0 END),0) AS sent, COALESCE(sum(CASE WHEN status = 'failed' THEN 1 ELSE 0 END),0) AS failed FROM messages")
    fun stats(): Flow<MessageStats>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(record: SmsRecord): Long
    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: String): SmsRecord?
    @Query("SELECT * FROM messages WHERE status = 'pending' AND nextAttemptAt <= :now ORDER BY receivedAt LIMIT 1")
    suspend fun next(now: Long): SmsRecord?
    @Query("SELECT min(nextAttemptAt) FROM messages WHERE status = 'pending'")
    suspend fun nextTime(): Long?
    @Query("UPDATE messages SET status = 'sending', attempts = attempts + 1, updatedAt = :now WHERE id = :id AND status = 'pending'")
    suspend fun claim(id: String, now: Long): Int
    @Query("UPDATE messages SET status = :state, lastError = :error, nextAttemptAt = :retryAt, updatedAt = :now WHERE id = :id AND status = 'sending'")
    suspend fun finish(id: String, state: String, error: String, retryAt: Long, now: Long)
    @Query("UPDATE messages SET status = CASE WHEN attempts >= 8 THEN 'failed' ELSE 'pending' END, lastError = CASE WHEN attempts >= 8 THEN '已达到最大自动尝试次数，请手动重试' ELSE '上次发送中断，等待重试' END, nextAttemptAt = 0 WHERE status = 'sending' AND updatedAt < :cutoff")
    suspend fun recover(cutoff: Long)
    @Query("UPDATE messages SET status = 'pending', payload = :payload, destinationHash = :destination, attempts = 0, lastError = '', nextAttemptAt = 0 WHERE id = :id AND status NOT IN ('sending','sent')")
    suspend fun retry(id: String, payload: String, destination: String): Int
    @Query("UPDATE messages SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: String)
    @Query("DELETE FROM messages WHERE id = :id AND status != 'sending'")
    suspend fun delete(id: String)
}

@Database(entities = [SmsRecord::class], version = 1, exportSchema = true)
abstract class MessageDatabase : RoomDatabase() { abstract fun messages(): MessageDao }
