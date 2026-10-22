package io.github.smsbridge.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageDatabaseTest {
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        MessageDatabase::class.java).build()
    private val dao = db.messages()
    private fun record(id: String = "id") = SmsRecord(id, "10086", "hello", 1, 1, status = DeliveryState.PENDING)
    @After fun close() = db.close()

    @Test fun duplicateInsertPreservesDeliveryState() = runBlocking {
        dao.insert(record())
        assertEquals(1, dao.claim("id", 100))
        dao.finish("id", DeliveryState.SENT, "", 0, 200)
        assertEquals(-1L, dao.insert(record()))
        assertEquals(DeliveryState.SENT, dao.get("id")!!.status)
    }

    @Test fun claimIsExclusiveAndActiveDeliveryCannotBeDeleted() = runBlocking {
        dao.insert(record())
        assertEquals(1, dao.claim("id", 100))
        assertEquals(0, dao.claim("id", 101))
        dao.delete("id")
        assertNotNull(dao.get("id"))
        dao.recover(101)
        assertEquals(DeliveryState.PENDING, dao.get("id")!!.status)
    }

    @Test fun deferredMessageDoesNotBlockFreshOne() = runBlocking {
        dao.insert(record("old"))
        dao.claim("old", 1)
        dao.finish("old", DeliveryState.PENDING, "retry", 10_000, 2)
        dao.insert(record("new").copy(receivedAt = 2))
        assertEquals("new", dao.next(100)!!.id)
    }

    @Test fun repeatedInterruptedAttemptsStopAtLimit() = runBlocking {
        dao.insert(record().copy(attempts = 7))
        dao.claim("id", 100)
        dao.recover(101)
        assertEquals(DeliveryState.FAILED, dao.get("id")!!.status)
        assertNull(dao.next(1000))
    }
    @Test fun modeSwitchArchivesOldQueuePreservesBodiesAndCannotBeResurrected() = runBlocking {
        dao.insert(record("pending").copy(payload = "old outgoing text", destinationHash = "old-target"))
        dao.insert(record("sending").copy(payload = "old in-flight text", destinationHash = "old-target"))
        dao.insert(record("sent").copy(status = DeliveryState.SENT))
        dao.claim("sending", 100)
        assertEquals(2, dao.archiveQueueForModeSwitch())
        dao.finish("sending", DeliveryState.PENDING, "late callback", 0, 200)
        dao.recover(1_000)
        for (id in listOf("pending", "sending")) {
            val row = dao.get(id)!!
            assertEquals(DeliveryState.ARCHIVED, row.status)
            assertEquals("hello", row.body)
            assertEquals("", row.payload); assertEquals("", row.destinationHash)
        }
        assertEquals(DeliveryState.SENT, dao.get("sent")!!.status)
        assertNull(dao.next(1_000))
    }

    @Test fun botNoticesDeduplicateWithoutStoringSmsTextAndStopAfterEightAttempts() = runBlocking {
        val notices = db.notices()
        val notice = BotNotice("stable", "sms", "sms-id", "ou_actor0001", "app", "tenant", 1, 100)
        assertTrue(notices.insert(notice) != -1L)
        assertEquals(-1L, notices.insert(notice.copy(createdAt = 200)))
        assertEquals(1, notices.due(1000).size)
        repeat(8) { notices.attempted("stable", 0) }
        assertTrue(notices.due(1000).isEmpty())
    }
    @Test fun outgoingSmsCanOnlyBeClaimedOnceAndLateSubmitCannotOverwriteSuccess() = runBlocking {
        val outbox = db.outgoing()
        val row = OutgoingSms("token", "command", "actor", "app", "tenant", 0, "13800000000", "body", 100, 200, 1, 1)
        outbox.insert(row)
        assertEquals(1, outbox.claim("token", 150)); assertEquals(0, outbox.claim("token", 150))
        assertEquals("", outbox.get("token")!!.body)
        outbox.update(outbox.get("token")!!.copy(state = "sent", result = "system accepted"))
        outbox.submitted("token", "submitted", "late callback")
        assertEquals("sent", outbox.get("token")!!.state)
    }

}
