package io.github.openlever.opensms.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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

    @Query("UPDATE messages SET status = 'archived', payload = '', destinationHash = '', nextAttemptAt = 0, lastError = '连接方式已切换，旧队列已归档；可明确重试。已发出的请求可能已送达。' WHERE status IN ('pending','sending')")
    suspend fun archiveQueueForModeSwitch(): Int

    @Query("SELECT * FROM messages WHERE receivedAt >= :since AND receivedAt <= :now ORDER BY receivedAt DESC, id ASC")
    suspend fun recent(since: Long, now: Long): List<SmsRecord>
    @Query("SELECT * FROM messages WHERE (:query = '' OR instr(lower(sender), lower(:query)) > 0 OR instr(lower(body), lower(:query)) > 0) ORDER BY receivedAt DESC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun history(query: String, limit: Int, offset: Int): List<SmsRecord>
    @Query("SELECT * FROM messages WHERE id LIKE :prefix || '%' LIMIT 2")
    suspend fun findByPrefix(prefix: String): List<SmsRecord>
}

@Entity(tableName = "command_receipts", indices = [Index("createdAt")])
data class CommandReceipt(
    @PrimaryKey val requestId: String,
    val actorId: String,
    val kind: String,
    val argument: String,
    val createdAt: Long,
    val state: String = "received",
    val outcome: String = "",
    @ColumnInfo(defaultValue = "''") val originAppId: String = "",
    @ColumnInfo(defaultValue = "''") val tenantKey: String = "",
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
    @ColumnInfo(defaultValue = "0") val nextAttemptAt: Long = 0,
)

@Dao
interface CommandDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(value: CommandReceipt): Long
    @Query("SELECT * FROM command_receipts WHERE requestId = :id") suspend fun get(id: String): CommandReceipt?
    @Query("UPDATE command_receipts SET state = :state, outcome = :outcome WHERE requestId = :id")
    suspend fun update(id: String, state: String, outcome: String)
    @Query("SELECT * FROM command_receipts WHERE originAppId = :appId AND state IN ('received','executing','executed') AND attempts < 8 AND nextAttemptAt <= :now AND createdAt >= :since ORDER BY createdAt LIMIT 10")
    suspend fun pending(appId: String, now: Long, since: Long): List<CommandReceipt>
    @Query("UPDATE command_receipts SET attempts = attempts + 1, nextAttemptAt = :retryAt WHERE requestId = :id")
    suspend fun attempted(id: String, retryAt: Long)
    @Query("SELECT count(*) FROM command_receipts WHERE actorId = :actor AND createdAt >= :since")
    suspend fun recentCount(actor: String, since: Long): Int
    @Query("SELECT count(*) FROM command_receipts WHERE createdAt >= :since")
    suspend fun totalRecentCount(since: Long): Int
    @Query("UPDATE command_receipts SET argument='' WHERE requestId=:id AND kind='send'") suspend fun redact(id: String)
    @Query("DELETE FROM command_receipts WHERE createdAt < :cutoff") suspend fun prune(cutoff: Long)
}

@Database(entities = [SmsRecord::class, CommandReceipt::class, BotNotice::class, OutgoingSms::class], version = 5, exportSchema = true)
abstract class MessageDatabase : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun commands(): CommandDao
    abstract fun notices(): BotNoticeDao
    abstract fun outgoing(): OutgoingSmsDao
    companion object {
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE command_receipts SET state='discarded',argument='',outcome='' WHERE kind IN ('send','confirm','cancel') AND state IN ('received','executing','executed')")
                db.execSQL("UPDATE sms_outbox SET state='expired',body='',result='旧版未发送任务已结束；如需发送请重新输入/send' WHERE state='awaiting'")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS bot_notices (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, relatedId TEXT NOT NULL, actorId TEXT NOT NULL, appId TEXT NOT NULL, tenant TEXT NOT NULL, epoch INTEGER NOT NULL, createdAt INTEGER NOT NULL, state TEXT NOT NULL, attempts INTEGER NOT NULL, nextAttemptAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bot_notices_state_nextAttemptAt ON bot_notices(state,nextAttemptAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sms_outbox (token TEXT NOT NULL PRIMARY KEY, commandId TEXT NOT NULL, actorId TEXT NOT NULL, appId TEXT NOT NULL, tenant TEXT NOT NULL, epoch INTEGER NOT NULL, recipient TEXT NOT NULL, body TEXT NOT NULL, createdAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL, subscriptionId INTEGER NOT NULL, partCount INTEGER NOT NULL, state TEXT NOT NULL, sentParts TEXT NOT NULL, result TEXT NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sms_outbox_commandId ON sms_outbox(commandId)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE command_receipts ADD COLUMN originAppId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE command_receipts ADD COLUMN tenantKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE command_receipts ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE command_receipts ADD COLUMN nextAttemptAt INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `command_receipts` (`requestId` TEXT NOT NULL, `actorId` TEXT NOT NULL, `kind` TEXT NOT NULL, `argument` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL, `outcome` TEXT NOT NULL, PRIMARY KEY(`requestId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_command_receipts_createdAt` ON `command_receipts` (`createdAt`)")
            }
        }
    }
}
