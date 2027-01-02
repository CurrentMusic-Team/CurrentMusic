package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException

@Composable
internal fun FootprintPage(
    model: EngineViewModel,
    open: (CatalogEntry) -> Unit,
    actions: (Track) -> Unit,
    login: () -> Unit
) {
    val account by model.account.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val localHistory by model.localPlayHistory.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicAssets() }
    var tab by rememberSaveable { mutableStateOf("听歌排行") }
    var recentKind by rememberSaveable { mutableStateOf("local") }
    var selectedDate by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var clearConfirm by remember { mutableStateOf(false) }

    val uidState = if (account.user != null) Load(account.revision, retry) { client.boundNcmUid() } else Loaded(data = "", pending = false)
    val ncmUid = uidState.data.orEmpty()

    val overviewState = if (tab == "听歌排行" && account.user != null) {
        Load(account.revision to ncmUid, retry) { client.listenOverview(ncmUid) }
    } else null

    val recentServerState = if (tab == "最近播放" && recentKind == "server" && account.user != null) {
        Load(account.revision, retry) { client.serverRecentPlays(50) }
    } else null

    val recentNcmState = if (tab == "最近播放" && recentKind !in setOf("local", "server") && account.user != null) {
        Load(account.revision to recentKind, retry) { client.recentNcm(recentKind) }
    } else null

    val datesState = if (tab == "历史日推" && account.user != null) {
        Load(account.revision, retry) { client.historyRecommendDates() }
    } else null

    LaunchedEffect(datesState?.data) {
        if (selectedDate.isBlank() && !datesState?.data.isNullOrEmpty()) {
            selectedDate = datesState?.data!!.first()
        }
    }

    val dateSongsState = if (tab == "历史日推" && selectedDate.isNotBlank() && account.user != null) {
        Load(account.revision to selectedDate, retry) { client.historyRecommendDetail(selectedDate) }
    } else null

    val wallState = if (tab == "唱片墙" && account.user != null && ncmUid.isNotBlank()) {
        Load(account.revision to ncmUid, retry) { client.userPlaylistWall(ncmUid) }
    } else null

    val pagePad = enginePagePadding()
    Column(Modifier.fillMaxSize()) {
        CtTabs(listOf("听歌排行", "最近播放", "历史日推", "唱片墙"), tab) { tab = it }
        if (tab == "最近播放") {
            CtFilterRow {
                val options = listOf(
                    "local" to "本机记录",
                    "server" to "流声同步",
                    "song" to "歌曲",
                    "playlist" to "歌单",
                    "album" to "专辑",
                    "dj" to "电台",
                    "video" to "视频",
                    "voice" to "播客"
                )
                options.forEach { (k, label) ->
                    CtFilterPill(label, selected = recentKind == k) { recentKind = k }
                }
            }
        }
        if (tab == "历史日推" && !datesState?.data.isNullOrEmpty()) {
            CtFilterRow {
                datesState?.data!!.forEach { date ->
                    CtFilterPill(date, selected = selectedDate == date) { selectedDate = date }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = shellContentPadding(horizontal = pagePad, extraTop = 10.dp, extraBottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (tab) {
                    "听歌排行" -> {
                        if (account.user == null) {
                            item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看听歌统计、周榜与总排行。", actionLabel = "去登录", onAction = login) }
                        } else if (overviewState != null) {
                            if (overviewState.pending || overviewState.error != null) item { LoadNotice(overviewState.pending, overviewState.error) { retry++ } }
                            overviewState.data?.let { ov ->
                                if (ov.stats.isNotEmpty()) {
                                    item(key = "stats") {
                                        CtSurfaceCard {
                                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text("听歌足迹概览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    ov.stats.take(4).forEach { (k, v) ->
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(v, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (ov.weeklyRank.isNotEmpty()) {
                                    item(key = "wk-head") { CtSectionHeader("本周播放排行") }
                                    itemsIndexed(ov.weeklyRank, key = { idx, p -> "wk:$idx:${p.first.key}" }) { idx, (track, count) ->
                                        PlaylistSongRow(
                                            track = track.copy(album = listOf(track.album, count.takeIf { it > 0 }?.let { "$it 次" }.orEmpty()).filter(String::isNotBlank).joinToString(" · ")),
                                            number = idx + 1,
                                            active = now.track?.key == track.key,
                                            play = { model.chooseFrom(track, ov.weeklyRank.map { it.first }) },
                                            actions = actions
                                        )
                                    }
                                }
                                if (ov.allTimeRank.isNotEmpty()) {
                                    item(key = "all-head") { CtSectionHeader("累计听歌排行") }
                                    itemsIndexed(ov.allTimeRank, key = { idx, p -> "all:$idx:${p.first.key}" }) { idx, (track, count) ->
                                        PlaylistSongRow(
                                            track = track.copy(album = listOf(track.album, count.takeIf { it > 0 }?.let { "$it 次" }.orEmpty()).filter(String::isNotBlank).joinToString(" · ")),
                                            number = idx + 1,
                                            active = now.track?.key == track.key,
                                            play = { model.chooseFrom(track, ov.allTimeRank.map { it.first }) },
                                            actions = actions
                                        )
                                    }
                                }
                                if (!overviewState.pending && ov.stats.isEmpty() && ov.weeklyRank.isEmpty() && ov.allTimeRank.isEmpty()) {
                                    item { CtEmptyState(R.drawable.ic_clock, "暂无听歌排行", "确认已绑定网易云账号并产生播放记录后重试。") }
                                }
                            }
                        }
                    }
                    "最近播放" -> {
                        when (recentKind) {
                            "local" -> {
                                if (localHistory.isEmpty()) {
                                    item { CtEmptyState(R.drawable.ic_clock, "暂无本机播放记录", "在当前账号播放歌曲后，会按时间倒序保存在本地。") }
                                } else {
                                    item(key = "local-head") {
                                        CtSectionHeader("本机播放记录（${localHistory.size}）") {
                                            TextButton(onClick = { clearConfirm = true }) { Text("清空") }
                                        }
                                    }
                                    items(localHistory, key = { "loc:${it.track.key}:${it.playedAt}" }) { entry ->
                                        val timeLabel = remember(entry.playedAt) {
                                            if (entry.playedAt > 0L) SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(entry.playedAt)) else ""
                                        }
                                        val durLabel = if (entry.playedMs >= 1000L) "已听 ${entry.playedMs / 1000L}s" else ""
                                        val meta = listOf(entry.track.artist, timeLabel, durLabel).filter(String::isNotBlank).joinToString(" · ")
                                        TrackRow(entry.track.copy(artist = meta), { model.chooseFrom(entry.track, localHistory.map { it.track }) }, actions)
                                    }
                                }
                            }
                            "server" -> {
                                if (account.user == null) {
                                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看跨端同步的流声播放记录。", actionLabel = "去登录", onAction = login) }
                                } else if (recentServerState != null) {
                                    if (recentServerState.pending || recentServerState.error != null) item { LoadNotice(recentServerState.pending, recentServerState.error) { retry++ } }
                                    val list = recentServerState.data.orEmpty()
                                    items(list, key = { "srv:${it.track.key}:${it.playedAt}" }) { entry ->
                                        TrackRow(entry.track, { model.chooseFrom(entry.track, list.map { it.track }) }, actions)
                                    }
                                    if (!recentServerState.pending && recentServerState.error == null && list.isEmpty()) {
                                        item { CtEmptyState(R.drawable.ic_clock, "暂无同步播放记录", "播放网易云歌曲后会自动写入 /plays 并同步至此。") }
                                    }
                                }
                            }
                            else -> {
                                if (account.user == null) {
                                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看网易云六类最近播放足迹。", actionLabel = "去登录", onAction = login) }
                                } else if (recentNcmState != null) {
                                    if (recentNcmState.pending || recentNcmState.error != null) item { LoadNotice(recentNcmState.pending, recentNcmState.error) { retry++ } }
                                    val rows = recentNcmState.data.orEmpty()
                                    items(rows, key = { "ncm:$recentKind:${it.id}:${it.playTime}" }) { row ->
                                        when {
                                            row.track != null -> TrackRow(row.track, { model.chooseFrom(row.track, rows.mapNotNull { it.track }) }, actions)
                                            row.catalogEntry != null -> CatalogRow(row.catalogEntry, open)
                                            else -> CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Cover(row.artwork, 48.dp, shape = RoundedCornerShape(10.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        if (row.subtitle.isNotBlank()) Text(row.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (!recentNcmState.pending && recentNcmState.error == null && rows.isEmpty()) {
                                        item { CtEmptyState(R.drawable.ic_clock, "暂无记录", "上游未返回该类别的最近播放数据。") }
                                    }
                                }
                            }
                        }
                    }
                    "历史日推" -> {
                        if (account.user == null) {
                            item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后可回看历史每日推荐歌曲。", actionLabel = "去登录", onAction = login) }
                        } else {
                            if (datesState?.pending == true || datesState?.error != null) item { LoadNotice(datesState.pending, datesState.error) { retry++ } }
                            if (dateSongsState != null) {
                                if (dateSongsState.pending || dateSongsState.error != null) item { LoadNotice(dateSongsState.pending, dateSongsState.error) { retry++ } }
                                val songs = dateSongsState.data.orEmpty()
                                itemsIndexed(songs, key = { _, t -> "hd:${selectedDate}:${t.key}" }) { idx, track ->
                                    PlaylistSongRow(track, idx + 1, now.track?.key == track.key, { model.chooseFrom(track, songs) }, actions)
                                }
                            }
                            if (datesState?.pending == false && datesState.error == null && datesState.data.isNullOrEmpty()) {
                                item { CtEmptyState(R.drawable.ic_clock, "暂无历史日推", "绑定黑胶或常用日推后可在此回看往期推荐。") }
                            }
                        }
                    }
                    else -> {
                        if (account.user == null) {
                            item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看个人创建的歌单与唱片墙。", actionLabel = "去登录", onAction = login) }
                        } else if (uidState.pending) {
                            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                        } else if (ncmUid.isBlank()) {
                            item { CtEmptyState(R.drawable.ic_disc, "未绑定网易云账号", "请先在「我的 → 网易云音乐」绑定账号后再查看唱片墙。") }
                        } else if (wallState != null) {
                            if (wallState.pending || wallState.error != null) item { LoadNotice(wallState.pending, wallState.error) { retry++ } }
                            wallState.data.orEmpty().forEach { group ->
                                item(key = "wg:${group.title}") { CtSectionHeader("${group.title}（${group.items.size}）") }
                                items(group.items, key = { "wi:${group.title}:${it.id}" }) { entry ->
                                    CatalogRow(entry, open)
                                }
                            }
                            if (!wallState.pending && wallState.error == null && wallState.data.isNullOrEmpty()) {
                                item { CtEmptyState(R.drawable.ic_disc, "暂无唱片墙内容", "未读取到网易云个人歌单。") }
                            }
                        }
                    }
                }
            }
        }
    }
    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text("清空本机播放记录？") },
            text = { Text("仅清除当前设备上的本地记录，不会删除云端听歌排行。") },
            confirmButton = { TextButton(onClick = { clearConfirm = false; model.clearLocalPlayHistory() }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { clearConfirm = false }) { Text("取消") } }
        )
    }
}
