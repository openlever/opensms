package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.FeishuRegion
import io.github.openlever.opensms.data.RelaySettings
import org.json.JSONArray
import org.json.JSONObject

data class DirectoryIdentity(
    val appId: String,
    val tenantKey: String,
    val region: FeishuRegion = FeishuRegion.FEISHU_CN,
) {
    fun matches(config: RelaySettings) = !config.storageError &&
        config.bridgeAppId == appId && config.bridgeTenant == tenantKey && config.bridgeRegion == region
    companion object {
        fun of(config: RelaySettings) = DirectoryIdentity(config.bridgeAppId, config.bridgeTenant, config.bridgeRegion)
    }
}
data class DirectoryDepartment(val id: String, val name: String)
data class DirectoryMember(val openId: String, val name: String)
data class DirectoryPage<T>(val items: List<T>, val next: String = "")
data class DirectoryScopePage(val departments: List<DirectoryDepartment>, val members: List<DirectoryMember>, val groupCount: Int, val next: String)
data class DirectoryState(
    val identity: DirectoryIdentity? = null,
    val path: List<DirectoryDepartment> = emptyList(),
    val departments: List<DirectoryDepartment> = emptyList(), val members: List<DirectoryMember> = emptyList(),
    val scopeNext: String = "", val departmentNext: String = "", val memberNext: String = "",
    val groups: Int = 0, val pages: Int = 0, val loading: Boolean = false, val loaded: Boolean = false, val error: String = "",
)

/** Read-only app directory. Only basic names and IDs leave the API layer; never persist full contact responses. */
internal class FeishuDirectory(private val api: FeishuDirectApi) {
    fun refresh() = api.invalidateToken()
    fun scopes(config: RelaySettings, cursor: String = ""): DirectoryScopePage {
        val data = request(config, listOf("scopes"), cursor)
        val userIds = strings(data.optJSONArray("user_ids")).filter(AccessPolicy::validOpenId).distinct()
        val departmentIds = strings(data.optJSONArray("department_ids")).filter(::validDepartment).distinct()
        require(userIds.size <= 50 && departmentIds.size <= 50) { "通讯录范围响应超出分页大小" }
        val members = if (userIds.isEmpty()) emptyList() else {
            val result = request(config, listOf("users", "batch"), extra = userIds.map { "user_ids" to it })
            parseMembers(result).filter { it.openId in userIds }
        }
        val departments = if (departmentIds.isEmpty()) emptyList() else {
            val result = request(config, listOf("departments", "batch"), extra = departmentIds.map { "department_ids" to it })
            parseDepartments(result).filter { it.id in departmentIds }
        }
        return DirectoryScopePage(departments, members, data.optJSONArray("group_ids")?.length() ?: 0, next(data, cursor))
    }
    fun members(config: RelaySettings, departmentId: String, cursor: String = ""): DirectoryPage<DirectoryMember> {
        require(validDepartment(departmentId)) { "部门 ID 无效" }
        val data = request(config, listOf("users", "find_by_department"), cursor, listOf("department_id" to departmentId))
        return DirectoryPage(parseMembers(data), next(data, cursor))
    }
    fun departments(config: RelaySettings, departmentId: String, cursor: String = ""): DirectoryPage<DirectoryDepartment> {
        require(validDepartment(departmentId)) { "部门 ID 无效" }
        val data = request(config, listOf("departments", departmentId, "children"), cursor, listOf("fetch_child" to "false"))
        return DirectoryPage(parseDepartments(data), next(data, cursor))
    }
    private fun request(config: RelaySettings, path: List<String>, cursor: String = "", extra: List<Pair<String, String>> = emptyList()): JSONObject {
        require(config.bridgeTenant.isNotBlank() && !config.storageError) { "请先保存有效应用凭据并绑定 tenant_key" }
        require(cursor.length <= 4096 && cursor.none { it.isISOControl() }) { "通讯录分页参数无效" }
        val params = buildList {
            add("user_id_type" to "open_id"); add("department_id_type" to "open_department_id"); addAll(extra)
            if (path.last() != "batch") {
                add("page_size" to "50")
                if (cursor.isNotEmpty()) add("page_token" to cursor)
            }
        }
        return api.contactGet(config, path, params)
    }
    companion object {
        fun validDepartment(id: String) = id == "0" || Regex("od-[A-Za-z0-9_-]{1,128}").matches(id)
        private fun strings(array: JSONArray?): List<String> = if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.opt(it) as? String }
        private fun rows(data: JSONObject): List<JSONObject> {
            val array = data.optJSONArray("items") ?: return emptyList()
            require(array.length() <= 50) { "通讯录响应超出分页大小" }
            return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }
        private fun parseMembers(data: JSONObject) = rows(data).mapNotNull { value ->
            val id = value.optString("open_id")
            if (!AccessPolicy.validOpenId(id) || value.optJSONObject("status")?.optBoolean("is_resigned") == true) null
            else DirectoryMember(id, value.optString("name").take(80))
        }.distinctBy { it.openId }
        private fun parseDepartments(data: JSONObject) = rows(data).mapNotNull { value ->
            val id = value.optString("open_department_id")
            if (!validDepartment(id) || value.optJSONObject("status")?.optBoolean("is_deleted") == true) null
            else DirectoryDepartment(id, value.optString("name").take(120))
        }.distinctBy { it.id }
        private fun next(data: JSONObject, prior: String): String {
            if (!data.optBoolean("has_more")) return ""
            val value = data.optString("page_token")
            require(value.isNotBlank() && value != prior && value.length <= 4096 && value.none { it.isISOControl() }) { "通讯录分页响应不完整，请刷新重试" }
            return value
        }
    }
}
