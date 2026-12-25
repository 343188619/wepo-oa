package org.wepo2021.office.core

import android.content.Context
import org.wepo2021.office.core.api.GaApi
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.auth.SessionStore
import org.wepo2021.office.core.crypto.E2eIdentityStore
import org.wepo2021.office.core.crypto.E2eManager
import org.wepo2021.office.core.net.WeHttp
import org.wepo2021.office.core.repo.AdminRepository
import org.wepo2021.office.core.repo.AuthRepository
import org.wepo2021.office.core.repo.ProfileRepository
import org.wepo2021.office.core.repo.UpdateDownloader
import org.wepo2021.office.core.repo.UpdateRepository
import org.wepo2021.office.core.repo.WorkbenchRepository
import org.wepo2021.office.core.repo.WorkspaceRepository
import org.wepo2021.office.core.store.BlockStore
import org.wepo2021.office.core.store.SettingsRepository
import org.wepo2021.office.core.ws.RealtimeClient

/**
 * 依赖容器：单 Activity 单进程，用显式装配替代注解框架，避免额外编译器与运行时代价。
 */
class AppContainer(context: Context) {

    val session = SessionStore(context)
    val http = WeHttp(session)
    val oa = OaApi(http)
    val ga = GaApi(http)
    val settings = SettingsRepository(context)
    val blocks = BlockStore(context)
    val realtime = RealtimeClient(BuildConfig.OA_BASE)

    /** 端到端加密身份与密钥目录（私钥只在本机 EncryptedSharedPreferences）。 */
    val e2eIdentities = E2eIdentityStore(context)
    val e2e = E2eManager(oa, e2eIdentities)

    val auth = AuthRepository(oa, session)
    val workspace = WorkspaceRepository(
        api = oa,
        realtime = realtime,
        auth = auth,
        e2e = e2e,
        blocks = blocks,
        localPrefs = context.getSharedPreferences("wepo_local_chat", Context.MODE_PRIVATE),
        cacheFile = java.io.File(context.filesDir, "workspace_snapshot.json"),
    )
    val workbench = WorkbenchRepository(oa, workspace)
    val admin = AdminRepository(oa, workspace)
    val profile = ProfileRepository(oa, workspace, auth)
    val hotConfig = org.wepo2021.office.core.repo.HotConfigRepository(context, http)
    val updates = UpdateRepository(oa, context)
    val updateDownloader = UpdateDownloader(context)

    /** 远程定位执行端：只有管理员发起请求时才采集并上传位置与设备状态。 */
    val remoteLocation = org.wepo2021.office.core.location.RemoteLocationAgent(context, oa, realtime, session)

    init {
        remoteLocation.start()
    }

    val deviceName: String get() = org.wepo2021.office.core.auth.DeviceName.of()
    val appVersion: String get() = BuildConfig.APP_VERSION
    val appVersionCode: Int get() = BuildConfig.APP_VERSION_CODE
}
