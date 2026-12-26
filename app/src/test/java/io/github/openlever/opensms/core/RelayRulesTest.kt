package io.github.openlever.opensms.core

import org.junit.Assert.*
import org.junit.Test

class RelayRulesTest {
    @Test fun webhookRejectsLookalikeHostsAndUnsafeUrlParts() {
        val valid = "https://open.feishu.cn/open-apis/bot/v2/hook/12345678-1234-1234-1234-123456789abc"
        assertTrue(RelayRules.validWebhook(valid))
        assertTrue(RelayRules.validWebhook(valid.replace("open.feishu.cn", "open.larksuite.com")))
        for (url in listOf(valid.replace("https:", "http:"), "$valid?x=1", "$valid#part",
            valid.replace("open.feishu.cn", "open.feishu.cn.evil.test"),
            valid.replace("open.feishu.cn", "user@open.feishu.cn"),
            valid.replace("open.feishu.cn", "open.feishu.cn:444"), "https://open.feishu.cn/")) {
            assertFalse(url, RelayRules.validWebhook(url))
        }
    }

    @Test fun signatureUsesTimestampAndSecretAsKeyAndEmptyMessage() {
        // Independently calculated using Python's hmac/hashlib standard library.
        assertEquals("l1N0gAcBjdwBvGm1xMjOF0XSyaLRpR7tuO5dHfhAYc8=", RelayRules.signature(1599360473, "demo"))
    }

    @Test fun duplicateFingerprintIncludesSubscriptionAndExactBody() {
        val id = RelayRules.fingerprint("10086", "短信", 1234, 1)
        assertEquals(id, RelayRules.fingerprint("10086", "短信", 1234, 1))
        assertNotEquals(id, RelayRules.fingerprint("10086", "短信", 1234, 2))
        assertNotEquals(id, RelayRules.fingerprint("10086", "另一条", 1234, 1))
    }

    @Test fun filtersAreAndCombinedAndCaseInsensitive() {
        assertTrue(RelayRules.matches("BANK", "Hello world", "bank", "WORLD"))
        assertFalse(RelayRules.matches("BANK", "Hello world", "bank", "other"))
        assertTrue(RelayRules.matches("", "", " ", ""))
    }

    @Test fun redactsOnlyIsolatedFourToEightDigits() {
        assertEquals("验证码 ••••，手机 13800000000，序号 123", RelayRules.redact("验证码 123456，手机 13800000000，序号 123"))
        assertEquals("•••• / ••••", RelayRules.redact("1234 / 12345678"))
    }

    @Test fun truncationRespectsUtf8AndDoesNotSplitEmoji() {
        val source = "中文🙂".repeat(5000)
        val cut = RelayRules.truncateUtf8(source, 1000)
        assertTrue(cut.toByteArray(Charsets.UTF_8).size <= 1000)
        assertTrue(cut.endsWith("[内容过长，已截断]"))
        assertFalse(cut.contains('\uFFFD'))
        assertEquals("hello", RelayRules.truncateUtf8("hello"))
    }

    @Test fun retryBackoffIsBoundedAndIncreasing() {
        assertEquals(30_000L, RelayRules.backoffMillis(1))
        assertEquals(60_000L, RelayRules.backoffMillis(2))
        assertTrue(RelayRules.backoffMillis(100) <= 6 * 60 * 60_000L)
    }
}
