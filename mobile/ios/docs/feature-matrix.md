# iOS 功能覆盖矩阵

- 服务端路由：131
- Android API 方法：115
- 网页路由：29
- iOS Swift 文件：45

> `native-or-shared-api` 表示原生网络层/页面直接调用；`web-bridge` 表示通过 WKWebView 使用现有完整网页模块，并非未实现。最终验收仍需逐项在 macOS/iOS 上执行，不能把“存在桥接”视为所有写操作已通过。

| Method | Route | iOS 状态 | 证据 |
|---|---|---|---|
| GET | `/api/users/:id/avatar` | native-or-shared-api | AsyncImage/WEPOAvatarView through fileURL(user.avatarUrl) |
| GET | `/api/users/:id/cover` | native-or-shared-api | ProfileCoverView/MomentsView through fileURL(user.coverUrl) |
| POST | `/api/login` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/login/sms/send` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/login/sms` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/register/:token/sms` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/me/phone/sms` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/logout` | native-or-shared-api | AppState.logout invalidates the current server session before clearing Keychain |
| POST | `/api/accel/session` | excluded-or-platform-specific | iOS VPN excluded by product decision |
| GET | `/api/register/:token` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/register/:token` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/admin/register-links` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/admin/register-links` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/admin/register-links/:id/revoke` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/rtc/ice` | native-or-shared-api | MeetingRoomView WKWebView WebRTC container obtains ICE through the existing room page |
| GET | `/api/bootstrap` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/me` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/me/sessions` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/me/sessions/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/me/password` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/keys` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/keys/:userId` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/conversations/:id/e2e` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/e2e` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/friends` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/friends/requests` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/friends/search` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/friends/requests` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/friends/requests/:id/accept` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/friends/requests/:id/reject` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/friends/requests/:id/withdraw` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/friends/:userId` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/conversations/:id/messages` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/messages` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/translate` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/assistant` | native-or-shared-api | AssistantView native OA business chat |
| POST | `/api/messages/:id/recall` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/messages/:id/favorite` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/me/favorites` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/conversations/:id/messages` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/read` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/pin` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/mute` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/ding` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/admin/ding/audio` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/leave` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/conversations/:id/members` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/conversations/:id` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/conversations/:id/avatar` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/conversations/:id/members/:userId` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/conversations/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/moments` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/moments/:id/like` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/moments/:id/comments` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/moments/:id` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/moments/:id/comments/:commentId` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/attendance` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/attendance/clock` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/approvals/template` | native-or-shared-api | Approval creation submits type/amount/approverIds and server builds steps; preview is not a separate iOS screen |
| POST | `/api/approvals` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/approvals/:id/action` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/approvals/:id/transfer` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/approvals/:id/add-signer` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/approvals/:id/withdraw` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/approvals/:id/resubmit` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/documents` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/documents/:id/action` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/documents/:id/resubmit` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/announcements` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/announcements/:id/read` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/announcements/:id/shown` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/announcements/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/announcements/:id/ding` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/drive/folder` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/drive/upload` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/drive/uploads/init` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/drive` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/drive/uploads/:id` | native-or-shared-api | API.swift/AppState/native feature |
| PUT | `/api/drive/uploads/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/drive/uploads/:id/complete` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/drive/uploads/:id` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/files/:id` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/drive/:id/download` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/drive/:id/save` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/drive/:id` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/drive/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/events` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/events/:id` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/events/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/todos` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/todos/:id` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/todos/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/calls` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/meetings/by-code/:code` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings/:id/join` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings/:id/invite` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings/:id/chat` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings/:id/notes` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/meetings/:id/end` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/search` | native-or-shared-api | GlobalSearchView searches visible bootstrap data locally with searchableByViewer |
| GET | `/api/admin/stats` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/admin/simulation/status` | excluded-or-platform-specific | Admin simulation diagnostics intentionally limited to Web admin |
| POST | `/api/admin/simulation/trigger` | excluded-or-platform-specific | Admin simulation diagnostics intentionally limited to Web admin |
| POST | `/api/admin/approve-pending` | native-or-shared-api | AdminConsoleView confirmed super-approve action |
| GET | `/api/admin/audit/export` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/admin/audit` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/admin/users` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/admin/users/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/admin/departments` | native-or-shared-api | API.swift/AppState/native feature |
| PATCH | `/api/admin/departments/:id` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/admin/departments/:id` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/notifications` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/notifications/:id/read` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/notifications/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/notifications/read-all` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/tts/ding` | native-or-shared-api | DING audio playback supports notification audioUrl; server TTS is optional and not required for text DING |
| GET | `/api/videos/feed` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/videos/mine` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/videos/:id/stream` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/videos/:id` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/videos/:id/like` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/videos/:id/favorite` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/videos/:id/comments` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/videos/:id/comments` | native-or-shared-api | API.swift/AppState/native feature |
| DELETE | `/api/videos/:id/comments/:commentId` | native-or-shared-api | API.swift/AppState/native feature |
| GET | `/api/app/version` | native-or-shared-api | API.swift/AppState/native feature |
| POST | `/api/app/release` | excluded-or-platform-specific | Android-only release publication; iOS requires separate App Store/TestFlight flow |
| GET | `/api/app/apk` | excluded-or-platform-specific | Android-only APK redirect |
| GET | `/api/health` | excluded-or-platform-specific | Server operations health check; no end-user UI required |