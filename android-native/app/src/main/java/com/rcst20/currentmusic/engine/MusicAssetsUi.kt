package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MusicAssetsPage(model: EngineViewModel, actions: (Track) -> Unit, login: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicAssets() }
    var tab by rememberSaveable { mutableStateOf("已购单曲") }
    var retry by remember { mutableIntStateOf(0) }
    val key = when (tab) {
        "数字单曲" -> "single"
        "下载记录" -> "down"
        "本月下载" -> "month"
        else -> "purchased"
    }
    val state = if (account.user != null) Load(account.revision to key, retry) { client.assetSongs(key) } else null
    Column(Modifier.fillMaxSize()) {
        CtTabs(listOf("已购单曲", "数字单曲", "下载记录", "本月下载"), tab) { tab = it }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = shellContentPadding(horizontal = enginePagePadding(), extraTop = 10.dp, extraBottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (account.user == null) {
                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后查看网易云已购与下载资产。", actionLabel = "去登录", onAction = login) }
                } else if (state != null) {
                    if (state.pending || state.error != null) item { LoadNotice(state.pending, state.error) { retry++ } }
                    val songs = state.data.orEmpty()
                    itemsIndexed(songs, key = { idx, t -> "$key:$idx:${t.key}" }) { idx, track ->
                        PlaylistSongRow(track, idx + 1, now.track?.key == track.key, { model.chooseFrom(track, songs) }, actions)
                    }
                    if (!state.pending && state.error == null && songs.isEmpty()) {
                        item { CtEmptyState(R.drawable.ic_disc, "暂无$tab", "当前网易云账号该项为空或上游未返回记录。") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MusicCloudPage(model: EngineViewModel, actions: (Track) -> Unit, login: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicAssets() }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("音乐云盘") }
    var offset by remember { mutableIntStateOf(0) }
    var rows by remember(account.revision) { mutableStateOf(emptyList<CloudSongItem>()) }
    var next by remember(account.revision) { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    var detailTarget by remember { mutableStateOf<CloudSongItem?>(null) }
    var detailKv by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var matchTarget by remember { mutableStateOf<CloudSongItem?>(null) }
    var matchId by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<CloudSongItem?>(null) }

    val uidState = if (account.user != null) Load(account.revision, retry) { client.boundNcmUid() } else Loaded(data = "", pending = false)
    val ncmUid = uidState.data.orEmpty()
    val creatorState = if (tab == "主播与声音" && account.user != null && ncmUid.isNotBlank()) {
        Load(account.revision to ncmUid, retry) { client.creatorAudio(ncmUid) }
    } else null

    LaunchedEffect(tab, account.revision, offset, retry) {
        if (tab != "音乐云盘" || account.user == null) return@LaunchedEffect
        busy = true; error = null
        try {
            val page = client.cloudSongs(offset)
            rows = if (offset == 0) page.items else (rows + page.items).distinctBy { it.songId }
            next = page.next
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "云盘加载失败" }
        finally { busy = false }
    }

    Column(Modifier.fillMaxSize()) {
        CtTabs(listOf("音乐云盘", "主播与声音"), tab) { tab = it }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = shellContentPadding(horizontal = enginePagePadding(), extraTop = 10.dp, extraBottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (account.user == null) {
                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后可浏览和管理网易云个人云盘。", actionLabel = "去登录", onAction = login) }
                } else if (tab == "音乐云盘") {
                    feedback?.let { msg -> item { CtMessage(msg) } }
                    if (busy && rows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    error?.let { msg -> item { CtMessage(msg, error = true) { retry++ } } }
                    items(rows, key = { it.songId }) { item ->
                        CtSurfaceCard(
                            onClick = { model.chooseFrom(item.track, rows.map { it.track }) },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Cover(item.track.artwork, 46.dp, shape = RoundedCornerShape(10.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val sizeMb = if (item.fileSizeBytes > 0) "%.1f MB".format(item.fileSizeBytes / 1048576.0) else ""
                                        Text(listOf(item.artist, item.album, sizeMb).filter(String::isNotBlank).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { actions(item.track) }, modifier = Modifier.size(EngineSpacing.MinTouchTarget)) {
                                        Icon(painterResource(R.drawable.ic_more), "曲目操作")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        detailTarget = item; detailKv = emptyList()
                                        scope.launch {
                                            runCatching { client.cloudDetail(item.songId) }.onSuccess { detailKv = it }
                                                .onFailure { detailKv = listOf("错误" to (it.message ?: "读取失败")) }
                                        }
                                    }) { Text("详情") }
                                    TextButton(onClick = { matchTarget = item; matchId = "" }) { Text("匹配 ID") }
                                    TextButton(onClick = { deleteTarget = item }) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    if (!busy && error == null && rows.isEmpty()) {
                        item { CtEmptyState(R.drawable.ic_library, "云盘为空", "当前网易云账号云盘没有歌曲，或需先完成账号绑定。") }
                    }
                    if (next != null) item { MoreButton { offset = next ?: offset } }
                } else {
                    if (uidState.pending) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    else if (ncmUid.isBlank()) item { CtEmptyState(R.drawable.ic_user, "未绑定网易云账号", "绑定网易云账号后查看主播节目与声音统计。") }
                    else if (creatorState != null) {
                        if (creatorState.pending || creatorState.error != null) item { LoadNotice(creatorState.pending, creatorState.error) { retry++ } }
                        creatorState.data?.let { ca ->
                            if (ca.audioStats.isNotEmpty()) item { KvCard(KeyValueSection("声音概览", "/user/audio", ca.audioStats)) }
                            if (ca.radios.isNotEmpty()) {
                                item { CtSectionHeader("主播节目（${ca.radios.size}）") }
                                items(ca.radios) { (name, meta) ->
                                    CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                            if (!creatorState.pending && ca.audioStats.isEmpty() && ca.radios.isEmpty()) {
                                item { CtEmptyState(R.drawable.ic_disc, "暂无主播内容", "当前账号未返回主播节目或声音数据。") }
                            }
                        }
                    }
                }
            }
        }
    }

    detailTarget?.let { target ->
        GlassSheet(onDismissRequest = { detailTarget = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("云盘详情 · ${target.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (detailKv.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else KvCard(KeyValueSection("元数据", "ID ${target.songId}", detailKv))
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    matchTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { matchTarget = null },
            title = { Text("匹配网易云歌曲 ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将云盘歌曲《${target.name}》关联至目标曲库歌曲 ID。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(matchId, { matchId = it.filter(Char::isDigit) }, label = { Text("目标歌曲 ID (asid)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = matchId.isNotBlank() && ncmUid.isNotBlank(), onClick = {
                    val asid = matchId.trim()
                    matchTarget = null
                    scope.launch {
                        try {
                            client.cloudMatch(target.songId, asid, ncmUid)
                            feedback = "已提交匹配：$asid"
                            offset = 0; retry++
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { feedback = e.message ?: "匹配失败" }
                    }
                }) { Text("确认匹配") }
            },
            dismissButton = { TextButton(onClick = { matchTarget = null }) { Text("取消") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除云盘歌曲？") },
            text = { Text("将从网易云个人云盘移除《${target.name}》，操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        try {
                            client.cloudDelete(target.songId)
                            rows = rows.filterNot { it.songId == target.songId }
                            feedback = "已删除《${target.name}》"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { feedback = e.message ?: "删除失败" }
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
internal fun MusicMemberHubPage(model: EngineViewModel, login: () -> Unit) {
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.musicAssets() }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("会员云贝") }
    var retry by remember { mutableIntStateOf(0) }
    var busyAction by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var ugcQuery by rememberSaveable { mutableStateOf("") }
    var ugcArtists by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var selectedTag by rememberSaveable { mutableStateOf("") }

    val uidState = if (account.user != null) Load(account.revision, retry) { client.boundNcmUid() } else Loaded(data = "", pending = false)
    val ncmUid = uidState.data.orEmpty()

    val memberState = if (tab == "会员云贝" && account.user != null) Load(account.revision to ncmUid, retry) { client.memberSections(ncmUid) } else null
    val svcState = if (tab == "上游服务" && account.user != null) Load(account.revision, retry) { client.servicesSections() } else null
    val satiTagsState = if (tab == "上游服务" && account.user != null) Load(account.revision, retry) { client.satiTags() } else null
    LaunchedEffect(satiTagsState?.data) {
        if (selectedTag.isBlank() && !satiTagsState?.data.isNullOrEmpty()) selectedTag = satiTagsState?.data!!.first()
    }
    val satiResState = if (tab == "上游服务" && account.user != null && selectedTag.isNotBlank()) {
        Load(account.revision to selectedTag, retry) { client.satiResources(selectedTag) }
    } else null
    val repState = if (tab == "云小编" && account.user != null) Load(account.revision, retry) { client.repSummary() } else null
    val ugcDevoteState = if (tab == "百科贡献" && account.user != null) Load(account.revision, retry) { client.ugcDevote() } else null
    val ugcListState = if (tab == "百科贡献" && account.user != null) Load(account.revision, retry) { client.ugcList() } else null

    fun runWrite(label: String, action: suspend () -> Unit) {
        if (busyAction) return
        busyAction = true; feedback = null
        scope.launch {
            try { action(); feedback = "$label 已完成"; retry++ }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { feedback = e.message ?: "$label 失败" }
            finally { busyAction = false }
        }
    }

    Column(Modifier.fillMaxSize()) {
        CtTabs(listOf("会员云贝", "上游服务", "云小编", "百科贡献"), tab) { tab = it }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = EngineSpacing.MaxListWidth).fillMaxSize(),
                contentPadding = shellContentPadding(horizontal = enginePagePadding(), extraTop = 10.dp, extraBottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (account.user == null) {
                    item { CtEmptyState(R.drawable.ic_login, "请先登录", "登录后使用会员云贝、上游服务、云小编与百科贡献。", actionLabel = "去登录", onAction = login) }
                    return@LazyColumn
                }
                feedback?.let { msg -> item { CtMessage(msg) } }
                when (tab) {
                    "会员云贝" -> {
                        item(key = "member-actions") {
                            CtSurfaceCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("快捷操作", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(enabled = !busyAction, onClick = { runWrite("黑胶乐签") { client.vipSign() } }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("乐签") }
                                        FilledTonalButton(enabled = !busyAction, onClick = { runWrite("领取成长值") { client.vipCollectAllGrowth() } }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("领成长值") }
                                        FilledTonalButton(enabled = !busyAction, onClick = { runWrite("云贝签到") { client.yunbeiSign() } }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("云贝签到") }
                                    }
                                }
                            }
                        }
                        if (memberState != null) {
                            if (memberState.pending || memberState.error != null) item { LoadNotice(memberState.pending, memberState.error) { retry++ } }
                            items(memberState.data.orEmpty().filter { it.rows.isNotEmpty() }, key = { it.title }) { sec -> KvCard(sec) }
                        }
                    }
                    "上游服务" -> {
                        if (svcState != null) {
                            if (svcState.pending || svcState.error != null) item { LoadNotice(svcState.pending, svcState.error) { retry++ } }
                            items(svcState.data.orEmpty().filter { it.rows.isNotEmpty() }, key = { it.title }) { sec -> KvCard(sec) }
                        }
                        if (!satiTagsState?.data.isNullOrEmpty()) {
                            item {
                                CtFilterRow {
                                    satiTagsState?.data!!.forEach { tag ->
                                        CtFilterPill(tag, selected = selectedTag == tag) { selectedTag = tag }
                                    }
                                }
                            }
                        }
                        if (satiResState != null) {
                            items(satiResState.data.orEmpty(), key = { "sati:${it.id}" }) { res ->
                                CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Cover(res.artwork, 44.dp, shape = RoundedCornerShape(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(res.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (res.subtitle.isNotBlank()) Text(res.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                        TextButton(enabled = !busyAction, onClick = {
                                            runWrite(if (res.subscribed) "取消订阅" else "订阅") { client.satiToggleSub(res.id, res.subscribed) }
                                        }) { Text(if (res.subscribed) "已订阅" else "订阅") }
                                    }
                                }
                            }
                        }
                    }
                    "云小编" -> {
                        item(key = "rep-actions") {
                            CtSurfaceCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("云小编操作", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(enabled = !busyAction, onClick = { runWrite("云小编签到") { client.repSign() } }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("签到") }
                                        FilledTonalButton(enabled = !busyAction, onClick = { runWrite("领取云小编会员") { client.repCollectVip() } }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("领取会员") }
                                    }
                                }
                            }
                        }
                        if (repState != null) {
                            if (repState.pending || repState.error != null) item { LoadNotice(repState.pending, repState.error) { retry++ } }
                            repState.data?.let { (sections, activities) ->
                                items(sections.filter { it.rows.isNotEmpty() }, key = { it.title }) { sec -> KvCard(sec) }
                                if (activities.isNotEmpty()) {
                                    item { CtSectionHeader("曲库贡献活动") }
                                    items(activities, key = { it.id }) { act ->
                                        CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(act.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (act.status.isNotBlank()) Text(act.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                TextButton(enabled = !busyAction, onClick = { runWrite("领取活动奖励") { client.repCollectActivity(act.id) } }) { Text("领取") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (ugcDevoteState != null) {
                            if (ugcDevoteState.pending || ugcDevoteState.error != null) item { LoadNotice(ugcDevoteState.pending, ugcDevoteState.error) { retry++ } }
                            ugcDevoteState.data?.takeIf { it.isNotEmpty() }?.let { item { KvCard(KeyValueSection("贡献统计", "/ugc/user/devote", it)) } }
                        }
                        item(key = "ugc-search") {
                            CtSurfaceCard {
                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(ugcQuery, { ugcQuery = it }, label = { Text("检索百科歌手") }, singleLine = true, modifier = Modifier.weight(1f))
                                    FilledTonalButton(enabled = ugcQuery.isNotBlank(), onClick = {
                                        scope.launch {
                                            ugcArtists = runCatching { client.ugcSearchArtist(ugcQuery.trim()) }.getOrDefault(emptyList())
                                        }
                                    }) { Text("查找") }
                                }
                            }
                        }
                        if (ugcArtists.isNotEmpty()) {
                            item { KvCard(KeyValueSection("歌手检索结果", "", ugcArtists)) }
                        }
                        if (ugcListState != null) {
                            if (ugcListState.pending || ugcListState.error != null) item { LoadNotice(ugcListState.pending, ugcListState.error) { retry++ } }
                            val list = ugcListState.data?.items.orEmpty()
                            if (list.isNotEmpty()) {
                                item { CtSectionHeader("我的提交记录") }
                                items(list, key = { it.id }) { rec ->
                                    CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(rec.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (rec.subtitle.isNotBlank()) Text(rec.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                            if (rec.status.isNotBlank()) Text(rec.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KvCard(section: KeyValueSection) {
    CtSurfaceCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(section.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (section.subtitle.isNotBlank()) Text(section.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            section.rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 84.dp))
                    Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
