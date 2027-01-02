package com.rcst20.currentmusic.engine

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Shared avatar renderer with CurrentStation animated GIF decoration support for OpenCT and OpenCM. */
@Composable
internal fun UnifiedAvatar(
    nickname: String,
    avatar: String,
    decoration: String,
    size: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val loader = remember { CtAvatarImages.loader(context) }
    val validDecoration = decoration.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) }.orEmpty()
    var scale by remember(validDecoration) { mutableFloatStateOf(1.56f) }
    LaunchedEffect(validDecoration) { if (validDecoration.isNotBlank()) scale = CtAvatarImages.scale(validDecoration) }
    val resolvedAvatar = avatar.let {
        if (it.matches(Regex("[0-9]+(?:-[0-9a-f]+)?\\.(jpg|png|webp)"))) EngineApi.ROOT.toString() + "/avatar/" + it else it
    }
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
                Text(nickname.ifBlank { "?" }.take(1), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                if (resolvedAvatar.isNotBlank()) {
                    AsyncImage(
                        OpenCtApi.image(resolvedAvatar),
                        nickname,
                        Modifier.size(size.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
        // URL version simultaneously isolates Coil cache and CDN responses from old opaque GIFs.
        if (validDecoration.isNotBlank()) AsyncImage(
            EngineApi.ROOT.toString() + "/decor/$validDecoration.gif?v=3",
            null,
            modifier = Modifier.requiredSize((size * scale).dp),
            imageLoader = loader,
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
internal fun CtAvatar(user: JSONObject, size: Int, modifier: Modifier = Modifier) {
    UnifiedAvatar(
        nickname = user.value("nickname"),
        avatar = user.value("avatar"),
        decoration = user.value("avatarDecoration"),
        size = size,
        modifier = modifier
    )
}

private object CtAvatarImages {
    private var images: ImageLoader? = null
    fun loader(context: Context): ImageLoader = images ?: ImageLoader.Builder(context.applicationContext).components {
        if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
    }.build().also { images = it }
    private val lock = Mutex()
    private var scales = JSONObject()
    private var fetched = 0L
    suspend fun scale(id: String): Float = lock.withLock {
        if (System.currentTimeMillis() - fetched > 86_400_000) {
            try { scales = EngineApi().request("/decorations/scales").optJSONObject("scales") ?: JSONObject(); fetched = System.currentTimeMillis() }
            catch (e: CancellationException) { throw e } catch (_: Exception) { fetched = System.currentTimeMillis() - 86_340_000 }
        }
        scales.optDouble(id, 1.56).toFloat().takeIf { it in 1f..4f } ?: 1.56f
    }
}
