# WEPO OA Android · 本地界面预览服务

用于生成 README / 发布页界面预览图的 **本地 Mock 服务**。只返回脚本内置的虚构演示数据，**不会连接、读取或转发任何真实 WEPO 账号、消息与组织数据**。

## 原理

1. `server.py` 在宿主机 `8791` 端口提供最小 OA / 热更新 / 版本接口与内置 WebSocket 响应；
2. 以预览参数构建 debug 包，让客户端把服务地址指向模拟器宿主机 `http://10.0.2.2:8791`，并跳过首次权限门禁与使用向导，自动登录演示账号；
3. 在 Android 模拟器中操作各页面并截图，替换 `docs/screenshots/` 中的预览图；
4. 预览包仅用于截图，不发布、不覆盖正式签名包；正式包 `PREVIEW_MODE=false`，强制权限门禁与更新检查保持不变。

## 启动预览服务

```bash
python3 preview-server/server.py          # 默认 8791 端口
# 或指定端口
python3 preview-server/server.py 8791
```

## 构建预览包

```bash
cd mobile/android
./gradlew :app:assembleDebug \
  -Pwepo.oaBase=http://10.0.2.2:8791 \
  -Pwepo.gaBase=http://10.0.2.2:8791 \
  -Pwepo.preview=true
```

安装到模拟器后会自动以演示账号「林知夏」登录，展示虚构的组织、会话、审批、日程、会议、云盘与公告数据。

## 演示数据

所有内容均为脚本生成的虚构示例：`维科生态协会 · 界面预览`、演示成员（顾清和 / 沈星遥 / 周予安 / 许嘉木 / 苏晚晴 / 陆景行等）、演示会话与待办，不对应任何真实人员或机构数据。
