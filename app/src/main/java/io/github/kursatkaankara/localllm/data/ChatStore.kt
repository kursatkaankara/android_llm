package io.github.kursatkaankara.localllm.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Role { USER, ASSISTANT }

data class ChatMessage(
    val role: Role,
    val content: String,
    /** e.g. "128 tokens · 9.4 tok/s" for assistant messages. */
    val stats: String? = null,
)

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList(),
)

/** Conversations are stored as one small JSON file each, in app-private storage. */
class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats").apply { mkdirs() }

    fun loadAll(): List<Conversation> =
        dir.listFiles { f -> f.name.endsWith(".json") }
            .orEmpty()
            .mapNotNull { f -> runCatching { parse(JSONObject(f.readText())) }.getOrNull() }
            .sortedByDescending { it.updatedAt }

    fun save(c: Conversation) {
        if (c.messages.isEmpty()) return
        val tmp = File(dir, "${c.id}.json.tmp")
        tmp.writeText(toJson(c).toString())
        tmp.renameTo(File(dir, "${c.id}.json"))
    }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun toJson(c: Conversation) = JSONObject().apply {
        put("id", c.id)
        put("title", c.title)
        put("updatedAt", c.updatedAt)
        put("messages", JSONArray().apply {
            c.messages.forEach { m ->
                put(JSONObject().apply {
                    put("role", m.role.name)
                    put("content", m.content)
                    m.stats?.let { put("stats", it) }
                })
            }
        })
    }

    private fun parse(o: JSONObject): Conversation {
        val arr = o.getJSONArray("messages")
        val messages = (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            ChatMessage(
                role = Role.valueOf(m.getString("role")),
                content = m.getString("content"),
                stats = if (m.has("stats")) m.getString("stats") else null,
            )
        }
        return Conversation(
            id = o.getString("id"),
            title = o.optString("title"),
            updatedAt = o.optLong("updatedAt"),
            messages = messages,
        )
    }
}
