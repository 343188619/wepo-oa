# 贡献指南

感谢你愿意改进 WEPO OA。请先阅读以下约定，让协作更顺畅。

## 开发环境

- Node.js ≥ 22
- JDK 17+ 与 Android SDK 36（Android）
- macOS + Xcode 15+ + XcodeGen（iOS）

```bash
npm install
npm run build
npm start
```

## 提交前检查

```bash
npm test
npm run typecheck
```

涉及移动端时：

```bash
# Android
cd mobile/android && gradle :app:assembleDebug

# iOS（macOS）
cd mobile/ios && xcodegen generate && xcodebuild test \
  -project WEPO.xcodeproj -scheme WEPO \
  -destination 'platform=iOS Simulator,name=iPhone 16 Pro Max' \
  CODE_SIGNING_ALLOWED=NO
```

## 代码约定

- 服务端保持零额外框架依赖，业务逻辑集中在 `server/`，新增路由需补充测试。
- Web 使用 TypeScript 与函数组件，样式沿用现有设计令牌。
- Android 使用 Kotlin + Compose，业务页面保持原生实现；仅会议房间使用 WebView。
- iOS 使用 SwiftUI，新增文案必须同时提供中英文词条。
- 不要提交 `data/`、`uploads/`、`.env`、证书、签名文件或构建产物。

## 提交信息

使用清晰的动词开头，例如：

```text
feat(chat): 支持消息内搜索
fix(drive): 修复私有目录上传可见性
docs: 补充 Docker 部署说明
```

## Pull Request

- 一个 PR 聚焦一件事，附带变更说明与验证方式。
- UI 变更请附截图或录屏。
- 涉及权限、加密或数据迁移的改动，请说明兼容性与回滚方案。

## 行为准则

参与本项目即表示同意遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。
