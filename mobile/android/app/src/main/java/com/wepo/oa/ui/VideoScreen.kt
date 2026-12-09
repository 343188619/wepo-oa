package com.wepo.oa.ui

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.wepo.oa.R
import com.wepo.oa.data.AppState
import com.wepo.oa.data.VideoComment
import com.wepo.oa.data.VideoItem
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val VideoBrandDeep = Color(0xFF096870)
private val VideoBrandMint = Color(0xFF48CB9B)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    val videos = remember { mutableListOf<VideoItem>().toMutableStateList() }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var commentTarget by remember { mutableStateOf<VideoItem?>(null) }
    var shareTarget by remember { mutableStateOf<VideoItem?>(null) }
    var mineKind by remember { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(pageCount = { videos.size.coerceAtLeast(1) })

    suspend fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        try {
            val response = state.api.videoFeed(exclude = videos.map { it.id }, limit = 8)
            if (response.videos.isEmpty()) {
                if (videos.isEmpty()) error = "视频源暂无内容，请稍后点击右上角刷新"
            } else {
                videos.addAll(response.videos)
                error = ""
            }
        } catch (e: Exception) {
            if (videos.isEmpty()) error = e.message ?: "视频加载失败，请稍后重试"
        } finally {
            loadingMore = false
            loading = false
        }
    }

    fun updateVideo(id: String, transform: (VideoItem) -> VideoItem) {
        val index = videos.indexOfFirst { it.id == id }
        if (index >= 0) videos[index] = transform(videos[index])
    }

    LaunchedEffect(Unit) { loadMore() }
    LaunchedEffect(pagerState.currentPage, videos.size) {
        if (videos.isNotEmpty() && pagerState.currentPage >= videos.size - 3) loadMore()
    }

    // 从聊天分享卡片进入时，直接定位到对应视频
    LaunchedEffect(state.videoOpenToken) {
        val pending = state.pendingVideoId ?: return@LaunchedEffect
        if (videos.isEmpty()) {
            withTimeoutOrNull(8000) {
                snapshotFlow { videos.isNotEmpty() }.first { it }
            }
        }
        val existing = videos.indexOfFirst { it.id == pending }
        if (existing >= 0) {
            pagerState.scrollToPage(existing)
            return@LaunchedEffect
        }
        try {
            val response = state.api.videoById(pending)
            videos.add(0, response.video)
            delay(80)
            pagerState.scrollToPage(0)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            state.toast("视频打开失败：${error.message ?: "请稍后重试"}")
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (videos.isEmpty()) {
            VideoEmptyState(loading = loading, error = error, onRetry = { scope.launch { loadMore() } })
        } else {
            val sheetOpen = commentTarget != null || shareTarget != null || mineKind != null || state.friendRequestAlert != null
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1
            ) { page ->
                val item = videos.getOrNull(page)
                if (item != null) {
                    VideoPage(
                        state = state,
                        item = item,
                        pageIndex = page,
                        pageCount = videos.size,
                        active = pagerState.currentPage == page,
                        pausedBySheet = sheetOpen,
                        onLike = {
                            scope.launch {
                                runCatching { state.api.likeVideo(item.id) }
                                    .onSuccess { result -> updateVideo(item.id) { it.copy(liked = result.liked, likes = result.likes) } }
                                    .onFailure { state.toast("点赞失败，请稍后重试") }
                            }
                        },
                        onFavorite = {
                            scope.launch {
                                runCatching { state.api.favoriteVideo(item.id) }
                                    .onSuccess { result ->
                                        updateVideo(item.id) { it.copy(favorited = result.favorited, favorites = result.favorites) }
                                        state.toast(if (result.favorited) "已收藏" else "已取消收藏")
                                    }
                                    .onFailure { state.toast("收藏失败，请稍后重试") }
                            }
                        },
                        onComment = { commentTarget = item },
                        onShare = { shareTarget = item },
                        onSwipePage = { direction ->
                            val target = (pagerState.currentPage + direction)
                                .coerceIn(0, videos.size - 1)
                            if (target != pagerState.currentPage) {
                                scope.launch { pagerState.animateScrollToPage(target) }
                            }
                        }
                    )
                }
            }
        }

        // 顶部品牌栏
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text("维科视频", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text(
                    "WEPO · 每日精选",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 9.sp,
                    letterSpacing = 1.sp
                )
            }
            Spacer(Modifier.weight(1f))
            VideoTopButton(Icons.Rounded.Favorite, "我点赞的视频") { mineKind = "like" }
            Spacer(Modifier.width(6.dp))
            VideoTopButton(Icons.Rounded.Star, "我收藏的视频") { mineKind = "favorite" }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .pressClickableNoRipple { scope.launch { loadMore() } },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = t("刷新"), tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
    }

    commentTarget?.let { item ->
        VideoCommentSheet(
            state = state,
            item = item,
            onDismiss = { commentTarget = null },
            onCountChange = { count ->
                updateVideo(item.id) { it.copy(comments = count) }
            }
        )
    }
    shareTarget?.let { item ->
        VideoShareSheet(
            state = state,
            item = item,
            onDismiss = { shareTarget = null }
        )
    }
    mineKind?.let { kind ->
        VideoMineSheet(
            state = state,
            kind = kind,
            onDismiss = { mineKind = null },
            onOpen = { target ->
                mineKind = null
                scope.launch {
                    val index = videos.indexOfFirst { it.id == target.id }
                    if (index >= 0) {
                        pagerState.scrollToPage(index)
                    } else {
                        videos.add(0, target)
                        pagerState.scrollToPage(0)
                    }
                }
            }
        )
    }
}

@Composable
private fun VideoTopButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0x33FFFFFF))
            .pressClickableNoRipple { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun VideoEmptyState(loading: Boolean, error: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            if (loading) "正在准备维科视频…" else (error.ifBlank { "暂时没有视频" }),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "视频由维科办公服务端聚合分发，网络波动时可稍后重试",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 11.sp
        )
        if (!loading) {
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(VideoBrandDeep)
                    .pressClickableNoRipple { onRetry() }
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text("重新加载", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun VideoPage(
    state: AppState,
    item: VideoItem,
    pageIndex: Int,
    pageCount: Int,
    active: Boolean,
    pausedBySheet: Boolean,
    onLike: () -> Unit,
    onFavorite: () -> Unit,
    onComment: () -> Unit,
    onShare: () -> Unit,
    onSwipePage: (Int) -> Unit
) {
    var userPaused by remember(item.id) { mutableStateOf(false) }
    var fast by remember(item.id) { mutableStateOf(false) }
    var positionMs by remember(item.id) { mutableIntStateOf(0) }
    var durationMs by remember(item.id) { mutableIntStateOf(0) }
    var dragTarget by remember(item.id) { mutableStateOf<Int?>(null) }
    var committedSeek by remember(item.id) { mutableStateOf<Int?>(null) }
    var heartBurst by remember(item.id) { mutableIntStateOf(0) }
    var showHeart by remember(item.id) { mutableStateOf(false) }
    var lastVerticalDragAt by remember(item.id) { mutableStateOf(0L) }
    var retryToken by remember(item.id) { mutableIntStateOf(0) }
    var mediaBuffering by remember(item.id) { mutableStateOf(true) }
    var mediaError by remember(item.id) { mutableStateOf(false) }
    val paused = userPaused || pausedBySheet
    val heartScale by animateFloatAsState(
        targetValue = if (showHeart) 1f else 0.4f,
        animationSpec = tween(180),
        label = "videoHeart"
    )

    LaunchedEffect(heartBurst) {
        if (heartBurst > 0) {
            showHeart = true
            delay(560)
            showHeart = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .semantics {
                contentDescription = I18n.tr("视频第${pageIndex + 1}条，共${pageCount}条")
            }
    ) {
        if (active) {
            VideoSurface(
                url = state.api.fileUrl(item.video) ?: item.video,
                playing = !paused,
                fast = fast,
                seekMs = committedSeek,
                retryToken = retryToken,
                modifier = Modifier.fillMaxSize(),
                onDuration = { durationMs = it },
                onBuffering = { mediaBuffering = it },
                onError = { mediaError = true; mediaBuffering = false },
                onProgress = { pos, dur ->
                    if (dur > 0) durationMs = dur
                    if (dragTarget == null) positionMs = pos
                }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF10181C), Color(0xFF050708)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("维科视频", color = Color.White.copy(alpha = 0.28f), fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
        }

        // 手势层：单击暂停、双击点赞、长按 2 倍速
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id) {
                    var totalDrag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onDragEnd = {
                            if (kotlin.math.abs(totalDrag) > 12f) {
                                lastVerticalDragAt = System.currentTimeMillis()
                            }
                            when {
                                totalDrag <= -72f -> onSwipePage(1)
                                totalDrag >= 72f -> onSwipePage(-1)
                            }
                        },
                        onDragCancel = { totalDrag = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            totalDrag += dragAmount
                            // 手势层明确接管纵向拖动，避免同时触发 Pager 造成来回争抢。
                            change.consume()
                        }
                    )
                }
                .pointerInput(item.id) {
                    detectTapGestures(
                        onTap = {
                            if (System.currentTimeMillis() - lastVerticalDragAt < 450L) return@detectTapGestures
                            userPaused = !userPaused
                            if (userPaused) fast = false
                        },
                        onDoubleTap = {
                            heartBurst += 1
                            if (!item.liked) onLike()
                        },
                        onLongPress = { fast = true },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                fast = false
                            }
                        }
                    )
                }
        )

        // 上下渐变，保证文字可读
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x66000000),
                        0.22f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1f to Color(0xD9000000)
                    )
                )
        )

        if (showHeart) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = null,
                tint = Color(0xFFFF4D6D),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = heartScale
                        scaleY = heartScale
                    }
            )
        }

        if (mediaBuffering && !mediaError && active) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = VideoBrandMint, strokeWidth = 2.5.dp, modifier = Modifier.size(38.dp))
                Spacer(Modifier.height(8.dp))
                Text("视频加载中…", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp)
            }
        }

        if (mediaError && active) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC10181C))
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("视频暂时无法播放", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("网络或视频源响应异常，可重试加载", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(VideoBrandMint)
                        .pressClickableNoRipple {
                            mediaError = false
                            mediaBuffering = true
                            retryToken += 1
                        }
                        .padding(horizontal = 22.dp, vertical = 9.dp)
                ) {
                    Text("重新加载", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (paused && !mediaError) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color(0x66000000)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = t("继续播放"), tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }

        if (fast) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("2× 倍速播放中", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 右侧互动栏
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp, bottom = 118.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VideoAction(
                icon = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                tint = Color.White,
                label = if (paused) "播放" else "暂停",
                onClick = {
                    userPaused = !userPaused
                    if (userPaused) fast = false
                }
            )
            VideoAction(
                icon = if (item.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                tint = if (item.liked) Color(0xFFFF4D6D) else Color.White,
                label = compactCount(item.likes),
                onClick = onLike
            )
            VideoAction(
                icon = if (item.favorited) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                tint = if (item.favorited) Color(0xFFFFD54F) else Color.White,
                label = compactCount(item.favorites),
                onClick = onFavorite
            )
            VideoAction(
                icon = Icons.Rounded.ChatBubbleOutline,
                tint = Color.White,
                label = compactCount(item.comments),
                onClick = onComment
            )
            VideoAction(
                icon = Icons.Rounded.Share,
                tint = Color.White,
                label = "分享",
                onClick = onShare
            )
        }

        // 底部信息与进度
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 86.dp, bottom = 96.dp)
        ) {
            if (item.type.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(VideoBrandMint.copy(alpha = 0.22f))
                        .border(1.dp, VideoBrandMint.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("#${item.type}", color = VideoBrandMint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
            }
            Text(
                "@${item.nickname.ifBlank { "维科视频" }}",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black
            )
            if (item.desc.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    item.desc,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            val maxMs = durationMs.coerceAtLeast(1)
            val sliderValue = ((dragTarget ?: positionMs).toFloat() / maxMs).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatVideoTime(positionMs), color = Color.White, fontSize = 9.sp)
                Slider(
                    value = sliderValue,
                    onValueChange = { fraction -> dragTarget = (fraction * maxMs).toInt() },
                    onValueChangeFinished = {
                        val target = dragTarget
                        if (target != null) {
                            positionMs = target
                            committedSeek = target
                        }
                        dragTarget = null
                    },
                    modifier = Modifier.weight(1f).height(24.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                    )
                )
                Text(formatVideoTime(durationMs), color = Color.White, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun VideoAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.pressClickableNoRipple(pressScale = 0.88f) { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color(0x40000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(27.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun VideoSurface(
    url: String,
    playing: Boolean,
    fast: Boolean,
    seekMs: Int?,
    retryToken: Int,
    onDuration: (Int) -> Unit,
    onBuffering: (Boolean) -> Unit,
    onError: () -> Unit,
    onProgress: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var player by remember(url, retryToken) { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
    var mediaSurface by remember(url, retryToken) { mutableStateOf<Surface?>(null) }
    var prepared by remember(url, retryToken) { mutableStateOf(false) }
    var generation by remember(url, retryToken) { mutableIntStateOf(0) }
    var videoSize by remember(url, retryToken) { mutableStateOf(0 to 0) }
    var textureView by remember(url, retryToken) { mutableStateOf<TextureView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val appState = (context.applicationContext as com.wepo.oa.WepoApplication).appState

    fun releasePlayer() {
        generation += 1
        prepared = false
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        videoSize = 0 to 0
        runCatching { mediaSurface?.release() }
        mediaSurface = null
    }

    key(url, retryToken) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    textureView = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            releasePlayer()
                            prepared = false
                            onBuffering(true)
                            val token = generation
                            val mediaSourceFactory = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
                                com.wepo.oa.data.VideoCache.dataSourceFactory(
                                    ctx,
                                    appState.api.client,
                                    appState.api.session.token
                                )
                            )
                            val mp = androidx.media3.exoplayer.ExoPlayer.Builder(ctx)
                                .setMediaSourceFactory(mediaSourceFactory)
                                .build()
                            val targetSurface = Surface(surface)
                            mediaSurface = targetSurface
                            player = mp
                            mp.setVideoSurface(targetSurface)
                            mp.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                            mp.addListener(object : androidx.media3.common.Player.Listener {
                                override fun onPlaybackStateChanged(state: Int) {
                                    if (token != generation) return
                                    when (state) {
                                        androidx.media3.common.Player.STATE_READY -> {
                                            prepared = true
                                            videoSize = mp.videoSize.width to mp.videoSize.height
                                            onBuffering(false)
                                            onDuration(mp.duration.coerceAtLeast(0L).toInt())
                                            mp.playWhenReady = playing
                                        }
                                        androidx.media3.common.Player.STATE_BUFFERING -> onBuffering(true)
                                        androidx.media3.common.Player.STATE_ENDED -> Unit
                                        androidx.media3.common.Player.STATE_IDLE -> Unit
                                    }
                                }

                                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                    if (token == generation) {
                                        onBuffering(false)
                                        onError()
                                    }
                                }

                                override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                                    videoSize = size.width to size.height
                                }
                            })
                            try {
                                mp.setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
                                mp.prepare()
                            } catch (error: Exception) {
                                onBuffering(false)
                                onError()
                                runCatching { mp.release() }
                                if (player === mp) player = null
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            releasePlayer()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }

    LaunchedEffect(textureView, videoSize) {
        val view = textureView ?: return@LaunchedEffect
        val (videoWidth, videoHeight) = videoSize
        if (videoWidth <= 0 || videoHeight <= 0 || view.width <= 0 || view.height <= 0) return@LaunchedEffect
        val viewWidth = view.width.toFloat()
        val viewHeight = view.height.toFloat()
        val scale = minOf(viewWidth / videoWidth, viewHeight / videoHeight)
        val contentWidth = videoWidth * scale
        val contentHeight = videoHeight * scale
        view.setTransform(Matrix().apply {
            setScale(contentWidth / viewWidth, contentHeight / viewHeight, viewWidth / 2f, viewHeight / 2f)
            postTranslate((viewWidth - contentWidth) / 2f, (viewHeight - contentHeight) / 2f)
        })
    }

    LaunchedEffect(url, retryToken, player) {
        val mp = player ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        runCatching {
            mp.playWhenReady = playing
        }
    }

    LaunchedEffect(url, retryToken, prepared, playing) {
        if (prepared) return@LaunchedEffect
        delay(20_000)
        if (!prepared && player != null) onError()
    }

    LaunchedEffect(fast, prepared, player) {
        val mp = player ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        runCatching {
            mp.setPlaybackSpeed(if (fast) 2f else 1f)
        }
    }

    LaunchedEffect(seekMs, prepared, player, playing) {
        val target = seekMs ?: return@LaunchedEffect
        val mp = player ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        runCatching {
            mp.seekTo(target.toLong())
            mp.playWhenReady = playing
        }
    }

    LaunchedEffect(prepared, player) {
        while (true) {
            val mp = player
            if (prepared && mp != null) {
                runCatching { onProgress(mp.currentPosition.toInt(), mp.duration.toInt()) }
            }
            delay(400)
        }
    }

    val currentPlaying by rememberUpdatedState(playing)
    val currentPrepared by rememberUpdatedState(prepared)
    DisposableEffect(lifecycleOwner, url, retryToken) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> runCatching { player?.playWhenReady = false }
                Lifecycle.Event.ON_START -> {
                    if (currentPlaying && currentPrepared) runCatching { player?.playWhenReady = true }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releasePlayer()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoCommentSheet(
    state: AppState,
    item: VideoItem,
    onDismiss: () -> Unit,
    onCountChange: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val comments = remember { mutableListOf<VideoComment>().toMutableStateList() }
    var loading by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var replyTo by remember { mutableStateOf<VideoComment?>(null) }
    val me = state.boot?.me
    val isAdmin = me?.role == "admin" || me?.role == "exec"

    fun canDelete(comment: VideoComment) = comment.userId == me?.id || isAdmin

    fun deleteComment(comment: VideoComment) {
        scope.launch {
            runCatching { state.api.deleteVideoComment(item.id, comment.id) }
                .onSuccess { result ->
                    val removed = mutableSetOf(comment.id)
                    var changed = true
                    while (changed) {
                        changed = false
                        comments.forEach { entry ->
                            if (entry.id !in removed && entry.parentId in removed) {
                                removed += entry.id
                                changed = true
                            }
                        }
                    }
                    comments.removeAll { it.id in removed }
                    onCountChange(result.count)
                    state.toast("评论已删除")
                }
                .onFailure { state.toast(it.message ?: "删除失败") }
        }
    }

    fun rootOf(comment: VideoComment): String {
        var current = comment
        var guard = 0
        while (current.parentId != null && guard++ < 6) {
            val parent = comments.firstOrNull { it.id == current.parentId } ?: break
            current = parent
        }
        return current.id
    }

    LaunchedEffect(item.id) {
        runCatching { state.api.videoComments(item.id) }
            .onSuccess { comments.addAll(it.comments) }
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Text(
                "评论 ${comments.size}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = Ink
            )
            Spacer(Modifier.height(10.dp))
            if (loading) {
                Text("正在加载评论…", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 20.dp))
            } else if (comments.isEmpty()) {
                Text("还没有评论，来说两句", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 20.dp))
            } else {
                val roots = comments.filter { it.parentId.isNullOrBlank() }
                LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
                    items(roots, key = { it.id }) { root ->
                        Column {
                            VideoCommentRow(
                                comment = root,
                                replyToName = null,
                                canDelete = canDelete(root),
                                onReply = { replyTo = root },
                                onDelete = { deleteComment(root) }
                            )
                            comments
                                .filter { it.id != root.id && rootOf(it) == root.id }
                                .forEach { child ->
                                    val parentName = child.parentId
                                        ?.let { parentId -> comments.firstOrNull { it.id == parentId }?.name }
                                    VideoCommentRow(
                                        comment = child,
                                        replyToName = parentName,
                                        canDelete = canDelete(child),
                                        onReply = { replyTo = child },
                                        onDelete = { deleteComment(child) }
                                    )
                                }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            replyTo?.let { target ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "回复 @${target.name.ifBlank { "成员" }}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = VideoBrandDeep,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "取消",
                        fontSize = 11.sp,
                        color = Muted,
                        modifier = Modifier.pressClickableNoRipple { replyTo = null }.padding(6.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = input,
                    onValueChange = { input = it.take(300) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("友善评论，理性发言", fontSize = 12.sp, color = Muted) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = Ink),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Paper,
                        unfocusedContainerColor = Paper,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    maxLines = 3
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (sending || input.isBlank()) Muted else VideoBrandDeep)
                        .pressClickableNoRipple(enabled = !sending && input.isNotBlank()) {
                            val content = input.trim()
                            if (content.isEmpty()) return@pressClickableNoRipple
                            sending = true
                            scope.launch {
                                runCatching { state.api.commentVideo(item.id, content, replyTo?.id) }
                                    .onSuccess { result ->
                                        comments.addAll(result.comments)
                                        comments.add(result.comment)
                                        input = ""
                                        replyTo = null
                                        onCountChange(result.count)
                                    }
                                    .onFailure { state.toast("评论失败，请稍后重试") }
                                sending = false
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text("发送", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun VideoCommentRow(
    comment: VideoComment,
    replyToName: String?,
    canDelete: Boolean,
    onReply: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp, horizontal = if (replyToName != null) 34.dp else 0.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(VideoBrandDeep),
            contentAlignment = Alignment.Center
        ) {
            Text(
                comment.name.take(1).ifBlank { "会" },
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(comment.name.ifBlank { "成员" }, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Muted)
                if (!replyToName.isNullOrBlank()) {
                    Text(
                        "  回复 @$replyToName",
                        fontSize = 10.sp,
                        color = Muted
                    )
                }
            }
            Text(comment.content, fontSize = 13.sp, color = Ink, lineHeight = 19.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    "回复",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = VideoBrandDeep,
                    modifier = Modifier.pressClickableNoRipple(pressScale = 0.9f) { onReply() }.padding(vertical = 4.dp)
                )
                if (canDelete) {
                    Text(
                        "删除",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Danger,
                        modifier = Modifier.pressClickableNoRipple(pressScale = 0.9f) { onDelete() }.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoMineSheet(
    state: AppState,
    kind: String,
    onDismiss: () -> Unit,
    onOpen: (VideoItem) -> Unit
) {
    val list = remember { mutableListOf<VideoItem>().toMutableStateList() }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(kind) {
        runCatching { state.api.myVideos(kind) }
            .onSuccess { list.addAll(it.videos) }
            .onFailure { state.toast(it.message ?: "加载失败") }
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Text(
                if (kind == "like") "我点赞的视频" else "我收藏的视频",
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = Ink
            )
            Spacer(Modifier.height(8.dp))
            if (loading) {
                Text("正在加载…", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 24.dp))
            } else if (list.isEmpty()) {
                Text(
                    if (kind == "like") "还没有点赞过的视频" else "还没有收藏的视频",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 440.dp)) {
                    items(list, key = { it.id }) { video ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickableNoRipple { onOpen(video) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(84.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF10181C)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = VideoBrandMint,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    video.desc.ifBlank { video.nickname.ifBlank { "维科视频" } },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "@${video.nickname.ifBlank { "维科视频" }} · ${compactCount(video.likes)} 赞 · ${compactCount(video.comments)} 评论",
                                    fontSize = 10.sp,
                                    color = Muted
                                )
                            }
                            Text("播放", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VideoBrandDeep)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoShareSheet(
    state: AppState,
    item: VideoItem,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var sendingTo by remember { mutableStateOf<String?>(null) }
    val conversations = state.boot?.conversations.orEmpty()
    val me = state.boot?.me

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Text("分享给", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                item.desc.ifBlank { item.nickname.ifBlank { "维科视频" } }.take(60),
                fontSize = 11.sp,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Paper)
                    .pressClickableNoRipple {
                        clipboard.setText(AnnotatedString(item.video))
                        state.toast("视频链接已复制")
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("复制视频链接", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Spacer(Modifier.height(8.dp))
            val shareContext = LocalContext.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Paper)
                    .pressClickableNoRipple {
                        state.info("正在准备视频文件…")
                        scope.launch {
                            runCatching {
                                com.wepo.oa.data.OutgoingShare(shareContext, state.api).shareRemoteFile(
                                    item.video,
                                    "WEPO视频_${item.id}.mp4",
                                    "video/mp4"
                                )
                            }.onFailure { state.error("系统分享失败：${it.message}") }
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("分享视频文件到其他应用", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
                items(conversations, key = { it.id }) { conv ->
                    val name = conv.name.ifBlank {
                        if (conv.type == "direct") {
                            conv.memberIds.firstOrNull { it != me?.id }
                                ?.let { state.userById(it)?.name }
                                ?: "单聊"
                        } else "群聊"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressClickableNoRipple(enabled = sendingTo == null) {
                                sendingTo = conv.id
                                scope.launch {
                                    val meta = buildJsonObject {
                                        put("title", "维科视频 · ${item.nickname.ifBlank { "推荐" }}")
                                        put("desc", item.desc.take(200))
                                        put("url", item.video)
                                        put("video", item.video)
                                        put("videoId", item.id)
                                        put("name", item.type.ifBlank { "推荐视频" })
                                    }
                                    runCatching {
                                        state.api.sendMessage(
                                            conversationId = conv.id,
                                            type = "card",
                                            content = item.desc.ifBlank { "分享一个维科视频" },
                                            meta = meta
                                        )
                                    }.onSuccess {
                                        state.toast("已分享到 $name")
                                        onDismiss()
                                    }.onFailure {
                                        state.toast(it.message ?: "分享失败")
                                    }
                                    sendingTo = null
                                }
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (conv.type == "direct") VideoBrandDeep else VideoBrandMint.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                name.take(1),
                                color = if (conv.type == "direct") Color.White else VideoBrandDeep,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
                            Text(
                                if (conv.type == "direct") "单聊" else "群聊 · ${conv.memberCount} 人",
                                fontSize = 10.sp,
                                color = Muted
                            )
                        }
                        Text(
                            when {
                                sendingTo == conv.id -> "发送中…"
                                conv.type == "direct" -> "分享"
                                else -> "分享到群"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = VideoBrandDeep
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun compactCount(value: Int): String = when {
    value >= 10000 -> String.format("%.1fw", value / 10000f)
    value >= 1000 -> String.format("%.1fk", value / 1000f)
    else -> value.toString()
}

private fun formatVideoTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}
