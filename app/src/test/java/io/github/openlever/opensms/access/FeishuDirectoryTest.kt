package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.FeishuRegion
import io.github.openlever.opensms.data.RelaySettings
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeishuDirectoryTest {
    private val config = RelaySettings(bridgeAppId = "cli_example00001", botAppSecret = "example-secret-00000000", bridgeTenant = "tenant1")
    private fun member(id: String = "ou_member001", name: String = "张三") = JSONObject().put("open_id", id).put("name", name)
    private fun department(id: String = "od-dept1", name: String = "研发") = JSONObject().put("open_department_id", id).put("name", name)
    private fun reply(server: MockWebServer, data: JSONObject) { server.enqueue(MockResponse().setBody(JSONObject().put("code", 0).put("data", data).toString())) }
    private fun token(server: MockWebServer) { server.enqueue(MockResponse().setBody("{\"code\":0,\"access_token\":\"jwt-for-same-app\",\"expires_in\":7200}")) }
    private fun api(server: MockWebServer) = FeishuDirectApi(OkHttpClient(), server.url("").toString().trimEnd('/'), server.url("/token").toString())
    private fun rows(vararg values: JSONObject) = JSONObject().put("items", JSONArray(values.toList()))

    @Test fun authorizedScopeResolvesNamesWithSameAppAndNeverStartsAtUnpermittedRoot() {
        MockWebServer().use { server ->
            token(server)
            reply(server, JSONObject().put("user_ids", JSONArray(listOf("ou_member001", "ou_member002", "union-not-open-id")))
                .put("department_ids", JSONArray(listOf("od-dept1"))).put("group_ids", JSONArray(listOf("group1")))
                .put("has_more", true).put("page_token", "next-scope"))
            reply(server, rows(member(), member("ou_member002", "李四"), member("ou_outside01", "范围外")))
            reply(server, rows(department()))
            val page = FeishuDirectory(api(server)).scopes(config)
            assertEquals(listOf("张三", "李四"), page.members.map { it.name })
            assertEquals(listOf("od-dept1"), page.departments.map { it.id })
            assertEquals(1, page.groupCount); assertEquals("next-scope", page.next)
            val auth = server.takeRequest(); assertEquals(config.bridgeAppId, JSONObject(auth.body.readUtf8()).getString("client_id"))
            val scope = server.takeRequest()
            assertEquals("/open-apis/contact/v3/scopes", scope.requestUrl!!.encodedPath)
            assertEquals("open_id", scope.requestUrl!!.queryParameter("user_id_type"))
            assertEquals("Bearer jwt-for-same-app", scope.getHeader("Authorization"))
            val users = server.takeRequest()
            assertEquals(listOf("ou_member001", "ou_member002"), users.requestUrl!!.queryParameterValues("user_ids"))
            assertNull(users.requestUrl!!.queryParameter("page_size"))
            val departments = server.takeRequest()
            assertEquals("od-dept1", departments.requestUrl!!.queryParameter("department_ids"))
            assertEquals(4, server.requestCount)
        }
    }
    @Test fun departmentMembersUseOpaquePaginationAndSkipInvalidOrResignedEntries() {
        MockWebServer().use { server ->
            token(server)
            val cursor = "next+/=% special"
            reply(server, rows(member(), member("union_user", "错误ID"), member("ou_resigned1").put("status", JSONObject().put("is_resigned", true)))
                .put("has_more", true).put("page_token", cursor))
            reply(server, rows(member("ou_member002", "李四")))
            val directory = FeishuDirectory(api(server))
            val first = directory.members(config, "od-dept1")
            val second = directory.members(config, "od-dept1", first.next)
            assertEquals(1, first.items.size); assertEquals("ou_member002", second.items.single().openId)
            server.takeRequest()
            val page1 = server.takeRequest(); val page2 = server.takeRequest()
            assertEquals("od-dept1", page1.requestUrl!!.queryParameter("department_id"))
            assertEquals("50", page1.requestUrl!!.queryParameter("page_size"))
            assertEquals(cursor, page2.requestUrl!!.queryParameter("page_token"))
            assertEquals("open_id", page2.requestUrl!!.queryParameter("user_id_type"))
        }
    }
    @Test fun childDepartmentsAreNonRecursiveAndDeletedEntriesAreNotSelectable() {
        MockWebServer().use { server ->
            token(server)
            reply(server, rows(department(), department("od-deleted").put("status", JSONObject().put("is_deleted", true))))
            val page = FeishuDirectory(api(server)).departments(config, "od-parent")
            assertEquals(listOf("od-dept1"), page.items.map { it.id })
            server.takeRequest(); val request = server.takeRequest()
            assertEquals("/open-apis/contact/v3/departments/od-parent/children", request.requestUrl!!.encodedPath)
            assertEquals("false", request.requestUrl!!.queryParameter("fetch_child"))
        }
    }
    @Test fun permissionErrorsDoNotLeakRawContactDataAndRetryRefreshesCredential() {
        MockWebServer().use { server ->
            token(server)
            server.enqueue(MockResponse().setResponseCode(403).setBody("{\"code\":99991672,\"msg\":\"secret-phone-email-value\"}"))
            token(server); reply(server, JSONObject())
            val directory = FeishuDirectory(api(server))
            val error = assertThrows(java.io.IOException::class.java) { directory.scopes(config) }
            assertTrue(error.message!!.contains("99991672")); assertFalse(error.message!!.contains("secret-phone"))
            assertTrue(directory.scopes(config).members.isEmpty())
            assertEquals(4, server.requestCount)
        }
    }
    @Test fun missingNameFieldsAndBatchOmissionsNeverInventContacts() {
        MockWebServer().use { server ->
            token(server)
            reply(server, rows(JSONObject().put("open_id", "ou_member001")))
            val directory = FeishuDirectory(api(server))
            assertEquals("", directory.members(config, "od-dept1").items.single().name)
            reply(server, JSONObject().put("user_ids", JSONArray(listOf("ou_member001"))))
            reply(server, rows())
            assertTrue(directory.scopes(config).members.isEmpty())
        }
    }
    @Test fun invalidDepartmentAndUnboundTenantFailBeforeNetwork() {
        MockWebServer().use { server ->
            val directory = FeishuDirectory(api(server))
            assertThrows(IllegalArgumentException::class.java) { directory.members(config, "../../auth") }
            assertThrows(IllegalArgumentException::class.java) { directory.scopes(config.copy(bridgeTenant = "")) }
            assertThrows(IllegalArgumentException::class.java) { directory.scopes(config.copy(storageError = true)) }
            assertEquals(0, server.requestCount)
        }
    }
    @Test fun repeatedCursorAndOversizedPageAreRejected() {
        MockWebServer().use { server ->
            token(server)
            reply(server, rows().put("has_more", true).put("page_token", "repeat"))
            reply(server, JSONObject().put("items", JSONArray((1..51).map { member("ou_member$it") })))
            val directory = FeishuDirectory(api(server))
            assertThrows(IllegalArgumentException::class.java) { directory.members(config, "od-dept1", "repeat") }
            assertThrows(IllegalArgumentException::class.java) { directory.members(config, "od-dept1") }
        }
    }
    @Test fun directorySelectionsAreBoundToAppAndTenantAndFailClosedOnDecryptionError() {
        val origin = DirectoryIdentity.of(config)
        assertTrue(origin.matches(config))
        assertFalse(origin.matches(config.copy(bridgeRegion = FeishuRegion.LARK_GLOBAL)))
        assertFalse(origin.matches(config.copy(bridgeAppId = "cli_other00001")))
        assertFalse(origin.matches(config.copy(bridgeTenant = "tenant2")))
        assertFalse(origin.matches(config.copy(storageError = true)))
    }
}
