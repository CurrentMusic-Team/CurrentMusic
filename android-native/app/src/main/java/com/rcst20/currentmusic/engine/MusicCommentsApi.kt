package com.rcst20.currentmusic.engine

import org.json.JSONObject

internal data class MusicComment(
    val id: String, val uid: String, val nickname: String, val avatar: String,
    val content: String, val time: Long, val liked: Int, val likedByMe: Boolean,
    val replyCount: Int, val replyingTo: String, val quoted: String
)
internal data class MusicCommentPage(
    val comments: List<MusicComment>, val total: Int, val more: Boolean, val cursor: String?, val me: String
)

/** Requests stay bound to the account that opened the sheet. Cookies stay on the server. */
internal class MusicCommentsApi(private val runtime: EngineRuntime, private val revision: Long) {
    suspend fun page(song: String, sort: String, page: Int, cursor: String?, parent: String?): MusicCommentPage {
        require(Provider.NETEASE.idPattern.matches(song))
        val query = buildMap {
            put("id", song); put("type", "0"); put("limit", "20")
            if (parent == null) { put("sort", sort); put("page", "$page") }
            else put("commentId", parent)
            cursor?.let { put("cursor", it) }
        }
        val data = runtime.accountRequest(revision,
            if (parent == null) "/ncm/comments/page" else "/ncm/comments/replies", null, "GET", query, null)
        return MusicCommentPage(data.optJSONArray("comments")?.objects().orEmpty().map { row ->
            MusicComment(row.value("id"), row.value("userId"), row.value("nickname"), row.value("avatar"),
                row.value("content"), row.optLong("time"), row.optInt("liked"), row.optBoolean("likedByMe"),
                row.optInt("replyCount"), row.value("beNickname"), row.value("beContent"))
        }, data.optInt("total"), data.optBoolean("more"), data.value("nextCursor").takeIf(String::isNotBlank), data.value("meUid"))
    }
    suspend fun write(song: String, operation: Int, content: String = "", comment: String? = null, like: Boolean = false) {
        val body = json("id" to song, "type" to 0, "confirm" to 1, "t" to operation)
        if (content.isNotBlank()) body.put("content", content)
        comment?.let { body.put(if (like) "cid" else "commentId", it) }
        runtime.accountRequest(revision, if (like) "/ncm/comment/like" else "/ncm/comment", body, "POST", emptyMap(), null)
    }
}
