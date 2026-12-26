package io.github.openlever.opensms.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), MessageDatabase::class.java)

    @Test fun upgradeV11PreservesReceiptsAndInitializesDirectRetryMetadata() {
        helper.createDatabase("sms-migration-v2", 2).use { database ->
            database.execSQL("INSERT INTO command_receipts VALUES ('old-command','ou_actor0001','delete','id',1000,'executed','已删除本地副本')")
        }
        helper.runMigrationsAndValidate("sms-migration-v2", 5, true, MessageDatabase.MIGRATION_2_3, MessageDatabase.MIGRATION_3_4, MessageDatabase.MIGRATION_4_5).use { database ->
            database.query("SELECT outcome,originAppId,tenantKey,attempts,nextAttemptAt FROM command_receipts WHERE requestId='old-command'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals("已删除本地副本", cursor.getString(0))
                assertEquals("", cursor.getString(1)); assertEquals("", cursor.getString(2))
                assertEquals(0, cursor.getInt(3)); assertEquals(0L, cursor.getLong(4))
            }
        }
    }

    @Test fun upgradeKeepsSmsAndAddsCommandReceipts() {
        helper.createDatabase("sms-migration-test", 1).use { database ->
            database.execSQL("INSERT INTO messages VALUES ('legacy-id','10086','legacy SMS',1000,1,'live','sent','','',1,0,1000,'',0)")
        }
        helper.runMigrationsAndValidate("sms-migration-test", 5, true, MessageDatabase.MIGRATION_1_2, MessageDatabase.MIGRATION_2_3, MessageDatabase.MIGRATION_3_4, MessageDatabase.MIGRATION_4_5).use { database ->
            database.query("SELECT body,status FROM messages WHERE id='legacy-id'").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals("legacy SMS", cursor.getString(0))
                assertEquals("sent", cursor.getString(1))
            }
            database.query("SELECT count(*) FROM command_receipts").use { cursor ->
                check(cursor.moveToFirst()); assertEquals(0, cursor.getInt(0))
            }
        }
    }
    @Test fun upgradeRetiresUnsubmittedLegacyRequestsWithoutTouchingSentRecords() {
        helper.createDatabase("sms-migration-v4", 4).use { database ->
            database.execSQL("INSERT INTO command_receipts VALUES ('old-send','ou_actor0001','send','10086 old body',1000,'received','','app','tenant',0,0)")
            database.execSQL("INSERT INTO command_receipts VALUES ('old-confirm','ou_actor0001','confirm','code',1000,'received','','app','tenant',0,0)")
            database.execSQL("INSERT INTO sms_outbox VALUES ('draft','old-send','ou_actor0001','app','tenant',0,'10086','old body',1000,2000,1,1,'awaiting','','waiting')")
            database.execSQL("INSERT INTO sms_outbox VALUES ('sent','sent-send','ou_actor0001','app','tenant',0,'10086','',1000,2000,1,1,'sent','0','sent')")
        }
        helper.runMigrationsAndValidate("sms-migration-v4", 5, true, MessageDatabase.MIGRATION_4_5).use { database ->
            database.query("SELECT count(*) FROM command_receipts WHERE state='discarded' AND argument=''").use { cursor ->
                check(cursor.moveToFirst()); assertEquals(2, cursor.getInt(0))
            }
            database.query("SELECT state,body FROM sms_outbox WHERE token='draft'").use { cursor ->
                check(cursor.moveToFirst()); assertEquals("expired", cursor.getString(0)); assertEquals("", cursor.getString(1))
            }
            database.query("SELECT state FROM sms_outbox WHERE token='sent'").use { cursor ->
                check(cursor.moveToFirst()); assertEquals("sent", cursor.getString(0))
            }
        }
    }

}
