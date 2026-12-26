package io.github.openlever.opensms.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.openlever.opensms.access.FeishuRole
import io.github.openlever.opensms.access.FeishuUserGrant
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimReceptionTest {
    @Test fun excludedSimCreatesNeitherLocalRecordNorNotificationOrWebhookWork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MessageDatabase::class.java).build()
        try {
            var config = RelaySettings(monitoring = true, monitoredSubscriptionId = 1,
                bridgeEnabled = true, bridgeAppId = "cli_example0001", bridgeTenant = "tenant",
                users = listOf(FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)))
            val repository = MessageRepository(context, db, { config }, Mutex())
            assertFalse(repository.receive("10086", "other SIM", 1, 2))
            assertFalse(repository.receive("10086", "unknown SIM", 2, -1))
            assertTrue(repository.receive("10086", "selected SIM", 3, 1))
            assertFalse(repository.receive("10086", "selected SIM", 3, 1))
            assertEquals(listOf("selected SIM"), db.messages().history("", 10, 0).map { it.body })
            assertEquals(1, db.notices().due(System.currentTimeMillis()).size)

            config = config.copy(monitoredSubscriptionId = 2, accessControlEnabled = false,
                webhook = "https://open.feishu.cn/open-apis/bot/v2/hook/12345678-1234-1234-1234-123456789abc")
            assertFalse(repository.receive("10086", "previous SIM", 4, 1))
            assertNull(db.messages().next(System.currentTimeMillis()))
            assertTrue(repository.receive("10086", "new SIM", 5, 2))
            assertEquals(2, db.messages().next(System.currentTimeMillis())?.subscriptionId)
            assertEquals(setOf("selected SIM", "new SIM"), db.messages().history("", 10, 0).map { it.body }.toSet())
        } finally {
            db.close()
        }
    }
}
