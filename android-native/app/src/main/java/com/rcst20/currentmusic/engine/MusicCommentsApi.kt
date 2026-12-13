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

/** NetEase comments only. Reads stay bound to the account that opened the sheet; cookies never leave the server. */
internal class MusicCommentsApi(private val runtime: EngineRuntime, private val revision: Long) {
    private companion object {
        const val SONG = 0
        const val PLAYLIST = 2
        const val LIMIT = "20"
        val COMMENT_ID = Regex("[1-9][0-9]{0,19}")
        val SORTS = setOf("recommended", "hot", "latest")
    }

    suspend fun page(type: Int, id: String, sort: String, page: Int, cursor: String?, parent: String?): MusicCommentPage {
        require(type == SONG || type == PLAYLIST)
        require(Provider.NETEASE.idPattern.matches(id))
        require(parent == null || COMMENT_ID.matches(parent))
        require(parent != null || sort in SORTS)
        val query = buildMap {
            put("id", id)
            put("type", "$type")
            put("limit", LIMIT)
            if (parent == null) {
                put("sort", sort)
                put("page", "$page")
            } else put("commentId", parent)
            cursor?.takeIf(String::isNotBlank)?.let { put("cursor", it) }
        }
        val data = runtime.optionalAccountRequest(revision,
            if (parent == null) "/ncm/comments/page" else "/ncm/comments/replies", query)
        return MusicCommentPage(
            comments = data.optJSONArray("comments")?.objects().orEmpty().map { row ->
                MusicComment(
                    id = row.value("id"), uid = row.value("userId"), nickname = row.value("nickname"),
                    avatar = row.value("avatar"), content = row.value("content"), time = row.optLong("time"),
                    liked = row.optInt("liked"), likedByMe = row.optBoolean("likedByMe"),
                    replyCount = row.optInt("replyCount"), replyingTo = row.value("beNickname"),
                    quoted = row.value("beContent")
                )
            },
            total = data.optInt("total"), more = data.optBoolean("more"),
            cursor = data.value("nextCursor").takeIf(String::isNotBlank), me = data.value("meUid").takeIf(COMMENT_ID::matches).orEmpty()
        )
    }

    suspend fun write(type: Int, id: String, operation: Int, content: String = "", comment: String? = null,
        like: Boolean = false) {
        require(type == SONG || type == PLAYLIST)
        require(Provider.NETEASE.idPattern.matches(id))
        require(comment == null || COMMENT_ID.matches(comment))
        val body: JSONObject = json("id" to id, "type" to type, "confirm" to 1, "t" to operation)
        if (content.isNotBlank()) body.put("content", content)
        comment?.let { body.put(if (like) "cid" else "commentId", it) }
        runtime.accountRequest(revision, if (like) "/ncm/comment/like" else "/ncm/comment", body, "POST", emptyMap(), null)
    }
}
