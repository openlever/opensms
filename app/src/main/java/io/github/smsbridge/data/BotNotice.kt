package io.github.smsbridge.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class NoticeSummary(val pending: Int = 0, val sent: Int = 0, val failed: Int = 0)

@Entity(tableName = "bot_notices", indices = [Index(value = ["state", "nextAttemptAt"])])
data class BotNotice(
    @PrimaryKey val id: String,
    val kind: String,
    val relatedId: String,
    val actorId: String,
    val appId: String,
    val tenant: String,
    val epoch: Long,
    val createdAt: Long,
    val state: String = "pending",
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0,
)

@Dao
interface BotNoticeDao {
    @Query("SELECT COALESCE(sum(CASE WHEN state='pending' AND attempts<8 THEN 1 ELSE 0 END),0) AS pending, COALESCE(sum(CASE WHEN state='sent' THEN 1 ELSE 0 END),0) AS sent, COALESCE(sum(CASE WHEN state='failed' OR (state='pending' AND attempts>=8) THEN 1 ELSE 0 END),0) AS failed FROM bot_notices") fun summary(): Flow<NoticeSummary>
    @Query("UPDATE bot_notices SET state='discarded' WHERE kind=:kind AND state='pending'") suspend fun discard(kind: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(notice: BotNotice): Long
    @Query("SELECT * FROM bot_notices WHERE state='pending' AND attempts<8 AND nextAttemptAt<=:now ORDER BY createdAt LIMIT 10")
    suspend fun due(now: Long): List<BotNotice>
    @Query("UPDATE bot_notices SET attempts=attempts+1,nextAttemptAt=:next WHERE id=:id AND state='pending'")
    suspend fun attempted(id: String, next: Long)
    @Query("UPDATE bot_notices SET state=:state WHERE id=:id") suspend fun finish(id: String, state: String)
    @Query("SELECT min(nextAttemptAt) FROM bot_notices WHERE state='pending' AND attempts<8") suspend fun nextTime(): Long?
    @Query("UPDATE bot_notices SET state='discarded' WHERE state='pending' AND createdAt<:cutoff") suspend fun expire(cutoff: Long)
    @Query("DELETE FROM bot_notices WHERE createdAt<:cutoff") suspend fun prune(cutoff: Long)
}

@Entity(tableName = "sms_outbox", indices = [Index(value = ["commandId"], unique = true)])
data class OutgoingSms(
    @PrimaryKey val token: String,
    val commandId: String,
    val actorId: String,
    val appId: String,
    val tenant: String,
    val epoch: Long,
    val recipient: String,
    val body: String,
    val createdAt: Long,
    val expiresAt: Long,
    val subscriptionId: Int,
    val partCount: Int,
    val state: String = "awaiting",
    val sentParts: String = "",
    val result: String = "等待本人确认",
)

@Dao
interface OutgoingSmsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(value: OutgoingSms): Long
    @Query("SELECT * FROM sms_outbox WHERE token=:token") suspend fun get(token: String): OutgoingSms?
    @Query("SELECT * FROM sms_outbox WHERE commandId=:id") suspend fun byCommand(id: String): OutgoingSms?
    @Query("UPDATE sms_outbox SET state='submitting',body='',result='正在提交系统；禁止自动重发' WHERE token=:token AND state='awaiting' AND expiresAt>=:now")
    suspend fun claim(token: String, now: Long): Int
    @Query("UPDATE sms_outbox SET state=:state,body='',result=:result WHERE token=:token AND state IN ('submitting','submitted','uncertain')")
    suspend fun submitted(token: String, state: String, result: String)
    @Query("UPDATE sms_outbox SET state='cancelled',body='',result='本人已取消' WHERE token=:token AND state='awaiting'") suspend fun cancel(token: String): Int
    @Update suspend fun update(value: OutgoingSms)
    @Query("UPDATE sms_outbox SET state='expired',body='',result='确认已过期' WHERE state='awaiting' AND expiresAt<:now") suspend fun expire(now: Long)
    @Query("UPDATE sms_outbox SET state='uncertain',body='',result='长时间未收到系统回执，请核对手机与运营商记录；不会自动重发' WHERE state IN ('submitting','submitted') AND createdAt<:cutoff") suspend fun expireSubmitted(cutoff: Long)
    @Query("DELETE FROM sms_outbox WHERE createdAt<:cutoff") suspend fun prune(cutoff: Long)
}
