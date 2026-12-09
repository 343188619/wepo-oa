package com.wepo.oa

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wepo.oa.data.AppState
import com.wepo.oa.data.NativeNotifications
import com.wepo.oa.ui.LanguageSelectionScreen
import com.wepo.oa.ui.LegalConsentScreen
import com.wepo.oa.ui.LegalDocs
import com.wepo.oa.ui.LocalWepoReduceMotion
import com.wepo.oa.ui.NotificationPermissionGate
import com.wepo.oa.ui.theme.WepoTheme

class MainActivity : ComponentActivity() {
    private var pendingDeepLink: String? = null
    private var pendingApkInstall = false
    private var appState: AppState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NativeNotifications.ensureChannels(this)
        pendingDeepLink = intent?.getStringExtra("deepLink")
        // 通知动作只消费一次，避免 Activity 重建或下次启动重复跳转。
        intent?.removeExtra("deepLink")
        val sharedFiles = com.wepo.oa.data.IncomingShare.parse(intent)
        intent?.action = Intent.ACTION_MAIN
        setContent {
            val state = (application as WepoApplication).appState.also { appState = it }
            androidx.compose.runtime.LaunchedEffect(state.loggedIn, sharedFiles) {
                if (sharedFiles.isNotEmpty()) {
                    if (state.loggedIn) state.acceptIncomingShare(sharedFiles)
                    else state.error("请先登录后再分享文件")
                }
            }
            androidx.compose.runtime.DisposableEffect(state) {
                state.onApkReady = { file ->
                    if (com.wepo.oa.util.canInstallApk(this@MainActivity)) {
                        pendingApkInstall = false
                        runCatching { com.wepo.oa.util.installApk(this@MainActivity, file) }
                            .onFailure { state.error("无法自动调起安装器，请点击“安装更新”") }
                    } else {
                        pendingApkInstall = true
                        com.wepo.oa.util.openInstallPermission(this@MainActivity)
                        state.info("请允许安装未知应用；返回后将自动继续安装")
                    }
                }
                onDispose { state.onApkReady = null }
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            state.onForegroundChanged(true)
                            if (pendingApkInstall && state.updateFile != null &&
                                com.wepo.oa.util.canInstallApk(this@MainActivity)
                            ) {
                                pendingApkInstall = false
                                runCatching {
                                    com.wepo.oa.util.installApk(this@MainActivity, state.updateFile!!)
                                }
                            }
                        }
                        Lifecycle.Event.ON_STOP -> state.onForegroundChanged(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            WepoTheme(themeMode = state.themeMode) {
                CompositionLocalProvider(LocalWepoReduceMotion provides state.reduceMotion) {
                    var consented by remember {
                        mutableStateOf(state.session.legalConsentVersion >= LegalDocs.VERSION)
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        when {
                            !state.languageSelected -> LanguageSelectionScreen(state)
                            consented -> WepoApp(state)
                            else -> LegalConsentScreen(
                                onAccept = {
                                    state.session.legalConsentVersion = LegalDocs.VERSION
                                    consented = true
                                },
                                onDecline = { finish() }
                            )
                        }
                        if (consented && state.languageSelected) {
                            NotificationPermissionGate(
                                state = state,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }
            androidx.compose.runtime.LaunchedEffect(state.loggedIn) {
                if (state.loggedIn) {
                    pendingDeepLink?.let { state.handleDeepLink(it) }
                    pendingDeepLink = null
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = intent.getStringExtra("deepLink")
        intent.removeExtra("deepLink")
        val sharedFiles = com.wepo.oa.data.IncomingShare.parse(intent)
        intent.action = Intent.ACTION_MAIN
        if (sharedFiles.isNotEmpty() && appState?.loggedIn == true) {
            appState?.acceptIncomingShare(sharedFiles)
        }
        if (appState?.loggedIn == true) appState?.handleDeepLink(link) else pendingDeepLink = link
    }

    fun markPendingApkInstall() { pendingApkInstall = true }
}
