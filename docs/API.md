# API 概览

服务端提供 REST + WebSocket。除登录、注册与健康检查外，所有接口都需要：

```http
Authorization: Bearer <token>
```

完整路由以 [`server/index.js`](../server/index.js) 为准。下面是按模块划分的概览。

## 认证与账号

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/health` | 健康检查 |
| `POST` | `/api/login` | 用户名 / 手机号 + 密码登录 |
| `POST` | `/api/login/sms` | 短信验证码登录 |
| `POST` | `/api/register` | 使用注册链接注册 |
| `GET` | `/api/bootstrap` | 一次性拉取当前账号可见的全部基础数据 |
| `PATCH` | `/api/me` | 更新资料、偏好设置与手机号 |
| `POST` | `/api/keys` | 注册端到端加密公钥 |

## 消息与会话

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/conversations` | 会话列表 |
| `POST` | `/api/conversations` | 创建单聊 / 群聊 |
| `GET` | `/api/conversations/:id/messages` | 消息分页，支持 `before` + `beforeId` |
| `POST` | `/api/conversations/:id/messages` | 发送消息，`clientId` 幂等 |
| `POST` | `/api/conversations/:id/read` | 上报已读 |
| `POST` | `/api/messages/:id/recall` | 撤回消息 |
| `POST` | `/api/messages/:id/favorite` | 收藏 / 取消收藏 |
| `GET` | `/api/me/favorites` | 我的收藏 |
| `POST` | `/api/messages/:id/translate` | 翻译消息 |

会话管理还包括置顶、免打扰、成员增删、改名、退群、解散与清空历史。

## 通讯录与好友

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/friends` | 好友列表 |
| `GET` | `/api/friends/requests` | 好友申请 |
| `POST` | `/api/friends/requests` | 发起申请 |
| `POST` | `/api/friends/requests/:id/accept` | 接受申请 |
| `POST` | `/api/friends/requests/:id/reject` | 拒绝申请 |
| `DELETE` | `/api/friends/:id` | 删除好友 |

## 办公流程

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET/POST` | `/api/approvals` | 审批列表 / 发起审批 |
| `POST` | `/api/approvals/:id/action` | 同意 / 驳回，需提交 `revision` |
| `POST` | `/api/approvals/:id/transfer` | 转交 |
| `POST` | `/api/approvals/:id/sign` | 加签 |
| `GET/POST` | `/api/documents` | 公文列表 / 拟稿 |
| `POST` | `/api/documents/:id/action` | 核稿、会签、签发、归档、退回 |
| `POST` | `/api/documents/:id/resubmit` | 退回后重新提交 |
| `GET/POST` | `/api/announcements` | 公告列表 / 发布 |
| `POST` | `/api/announcements/:id/read` | 标记已读 |
| `POST` | `/api/announcements/:id/ding` | DING 催读 |

## 考勤、日程与云盘

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/attendance` | 我的考勤记录 |
| `POST` | `/api/attendance/clock` | 上班 / 下班打卡（幂等） |
| `GET/POST` | `/api/events` | 日程列表 / 创建 |
| `PATCH/DELETE` | `/api/events/:id` | 修改 / 删除日程 |
| `GET/POST` | `/api/todos` | 待办列表 / 创建 |
| `PATCH/DELETE` | `/api/todos/:id` | 修改 / 删除待办 |
| `GET` | `/api/drive` | 云盘目录 |
| `POST` | `/api/drive/uploads/init` | 初始化分片上传 |
| `PUT` | `/api/drive/uploads/:id/chunk` | 上传分片 |
| `POST` | `/api/drive/uploads/:id/complete` | 完成上传 |
| `DELETE` | `/api/drive/uploads/:id` | 取消上传 |
| `DELETE` | `/api/drive/items/:id` | 删除文件 / 文件夹 |

## 会议、动态与视频

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET/POST` | `/api/meetings` | 会议列表 / 预约 |
| `POST` | `/api/meetings/:id/join` | 加入会议（校验邀请与密码） |
| `POST` | `/api/meetings/:id/leave` | 离开会议 |
| `POST` | `/api/meetings/:id/end` | 主持人结束会议 |
| `GET/POST` | `/api/moments` | 朋友圈列表 / 发布 |
| `POST` | `/api/moments/:id/like` | 点赞 |
| `POST` | `/api/moments/:id/comments` | 评论 |
| `GET` | `/api/videos/feed` | 视频推荐流 |
| `POST` | `/api/videos/:id/like` | 点赞视频 |
| `POST` | `/api/videos/:id/favorite` | 收藏视频 |

## 人事与管理后台

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/hr/members` | 员工档案 |
| `POST` | `/api/hr/onboard` | 办理入职 |
| `GET` | `/api/admin/audit` | 审计日志 |
| `POST` | `/api/admin/users/:id/freeze` | 冻结 / 解冻账号 |
| `POST` | `/api/admin/register-links` | 生成注册链接 |
| `POST` | `/api/app/release` | 发布客户端版本 |

## WebSocket

连接：`wss://<host>/ws?token=<token>`

事件为 JSON，`type` 表示类别，例如：

```json
{ "type": "message:new", "conversationId": "c1" }
{ "type": "conversation:read", "messageIds": ["m1"] }
{ "type": "approval:update", "id": "a1" }
{ "type": "friend:update" }
```

客户端把事件当作失效信号，再通过 REST 拉取权威数据，避免乱序导致状态错误。

## 错误格式

```json
{ "error": "可读的错误说明" }
```

常见状态码：

| 状态码 | 含义 |
| --- | --- |
| `400` | 参数缺失或非法 |
| `401` | 未登录或会话失效 |
| `403` | 无权限 |
| `404` | 资源不存在或不可见 |
| `409` | 状态冲突（如重复打卡、流程已结束） |
| `429` | 触发限流 |
