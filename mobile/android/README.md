# WEPO OA Android 客户端

基于 Kotlin + Jetpack Compose + 多模块架构的原生 Android 客户端（包名 `org.wepo2021.app`）。

## 模块结构

| 模块 | 说明 |
| --- | --- |
| `app` | 应用入口、WorkManager/保活服务、桌面小组件、通知与全局外壳 |
| `core` | 网络（REST / WebSocket / GA API）、数据模型、会话存储、端到端加密、仓库层 |
| `design-system` | 设计系统与通用组件 |
| `navigation` | 根路由、底部/侧边导航与页面装配 |
| `feature:auth` | 登录注册、权限门禁、强制更新与使用条款 |
| `feature:messages` | 消息列表与会话 |
| `feature:contacts` | 通讯录与好友 |
| `feature:workbench` | 工作台聚合入口 |
| `feature:me` | 我的、设置与安全 |
| `feature:accel` | 全球加速（mihomo 内核接入、订阅、节点选择、流量面板） |

## 构建

要求：JDK 17、Android SDK（compileSdk 36）。

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

- 后端地址通过 `gradle.properties` 的 `wepo.oaBase` / `wepo.gaBase` 配置，也可用 `-P` 覆盖。
- 发布签名不写入仓库：构建时通过环境变量 `WEPO_STORE_FILE`、`WEPO_STORE_PASSWORD`、`WEPO_KEY_ALIAS`、`WEPO_KEY_PASSWORD` 传入；未配置时生成未签名包。
- 调试构建仅打包 `x86_64` 内核，正式构建仅打包 `arm64-v8a`。

## 未纳入仓库的本机资源

以下二进制体积较大，已通过 `.gitignore` 排除，需在构建前放入对应目录：

- `feature/accel/src/main/jniLibs/arm64-v8a/libclash.so`、`feature/accel/src/main/jniLibs/x86_64/libclash.so`（全球加速 mihomo 内核）
- `feature/accel/src/main/assets/accel/ASN.mmdb`、`GEOIP.dat`、`GEOSITE.dat`、`GEOIP.metadb`（路由与 Geo 数据）

`feature/accel/libs/clash-core.jar` 为内核桥接接口，已随源码提交。
