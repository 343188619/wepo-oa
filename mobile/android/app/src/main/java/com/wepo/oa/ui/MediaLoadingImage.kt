package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Paper2

/** 图片加载期间显示进度，失败后允许重试，避免空白或黑屏干等。 */
@Composable
fun MediaLoadingImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    var retry by remember(url) { mutableIntStateOf(0) }
    var loading by remember(url, retry) { mutableStateOf(true) }
    var failed by remember(url, retry) { mutableStateOf(false) }
    val context = LocalContext.current
    Box(modifier = modifier.background(Paper2), contentAlignment = Alignment.Center) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(true)
                    .memoryCacheKey(com.wepo.oa.data.MediaCache.imageKey(url, retry))
                    .diskCacheKey(com.wepo.oa.data.MediaCache.imageKey(url, retry))
                    .build(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onLoading = {
                    loading = true
                    failed = false
                },
                onSuccess = {
                    loading = false
                    failed = false
                },
                onError = {
                    loading = false
                    failed = true
                }
            )
        }
        if (loading && !failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(
                    color = Ink,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.height(5.dp))
                Text("图片加载中", color = Muted, fontSize = 9.sp)
            }
        }
        if (failed) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pressClickableNoRipple {
                        failed = false
                        loading = true
                        retry += 1
                    }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Text("加载失败，点击重试", color = Muted, fontSize = 10.sp)
            }
        }
    }
}
