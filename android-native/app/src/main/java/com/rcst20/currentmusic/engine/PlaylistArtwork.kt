package com.rcst20.currentmusic.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** Normalize provider image variants before giving a URL to the unauthenticated image loader. */
internal fun artworkUrl(raw: String): String {
    val value = raw.trim().replace("&amp;", "&").replace("{size}", "400")
        .replace("%7Bsize%7D", "400", ignoreCase = true)
    val url = when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://", ignoreCase = true) -> "https://" + value.substring(7)
        else -> value
    }
    return url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
        ?.toString().orEmpty()
}

private val coverFields = listOf("artwork", "coverImgUrl", "coverUrl", "cover", "picUrl",
    "pic", "picurl", "imgurl", "imgUrl", "logo", "img1v1Url", "cover_url", "cover_img_url")

internal fun playlistArtwork(row: JSONObject): String {
    for (field in coverFields) {
        val value = row.optJSONObject(field)?.value("url") ?: row.value(field)
        val url = artworkUrl(value)
        if (url.isNotEmpty()) return url
    }
    return ""
}

internal fun List<Track>.firstArtwork(exclude: String = ""): String =
    firstNotNullOfOrNull { artworkUrl(it.artwork).takeIf { url -> url.isNotEmpty() && url != exclude } }.orEmpty()
