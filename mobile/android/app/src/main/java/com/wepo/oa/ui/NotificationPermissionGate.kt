package com.wepo.oa.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wepo.oa.BuildConfig
import com.wepo.oa.data.AppState
import com.wepo.oa.data.NativeNotifications

/**
 * 登录后的非阻断通知权限引导。
 *
 * 每个 versionCode 至多主动展示一次；用户从系统设置返回时刷新授权状态。
 * 不承诺厂商自启动或后台保活权限，也不阻塞登录、聊天等操作。
 */
@Composable
fun NotificationPermissionGate(
    state: AppState,
    modifier: Modifier = Modifier
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        !state.loggedIn || state.boot == null
    ) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val versionCode = BuildConfig.VERSION_CODE
    var granted by remember { mutableStateOf(NativeNotifications.canNotify(context)) }
    var visible by remember { mutableStateOf(false) }
    var openedSettings by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = NativeNotifications.canNotify(context)
                if (granted) {
                    state.session.notificationsRequested = true
                    visible = false
                    openedSettings = false
                } else if (openedSettings) {
                    // 从设置返回但仍未授权：本次不再停留/重复提示，下个版本才再主动引导。
                    visible = false
                    openedSettings = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.loggedIn, granted, versionCode) {
        if (granted) {
            state.session.notificationsRequested = true
            visible = false
            return@LaunchedEffect
        }
        if (state.session.notificationPromptVersion != versionCode) {
            // 展示即记录，即使用户未作选择就离开，也不会每次启动重复出现；升级后允许一次。
            state.session.notificationPromptVersion = versionCode
            state.session.notificationsRequested = true
            visible = true
        }
    }

    AnimatedVisibility(
        visible = visible && !granted,
        modifier = modifier,
        enter = slideInVertically(initialOffsetY = { it / 2 }),
        exit = slideOutVertically(targetOffsetY = { it / 2 })
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                // 主界面底部有 Dock；二级页面没有 Dock，因此给一个较小的基础间距。
                .padding(bottom = if (state.routes.isEmpty()) 104.dp else 20.dp)
                .navigationBarsPadding(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.padding(start = 18.dp, top = 16.dp, end = 14.dp, bottom = 10.dp)) {
                Text(
                    text = "开启通知，不错过重要消息",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "接收消息、好友、审批、公告和通话提醒。厂商后台运行限制仍可能影响到达。",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { visible = false }) {
                        Text("以后再说")
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        openedSettings = true
                        state.session.notificationsRequested = true
                        NativeNotifications.openNotificationSettings(context)
                    }) {
                        Text("去开启")
                    }
                }
            }
        }
    }
}
