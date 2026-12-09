# 架构说明

## 总览

WEPO OA 采用「单服务 + 多客户端」结构：一个 Node.js 进程同时提供 REST API、WebSocket 与构建后的 Web 静态资源，三端客户端共享同一套协议。

```mermaid
flowchart TB
  subgraph Client
    Web[React Web]
    Android[Android Compose]
    iOS[SwiftUI]
  end

  Client -->|HTTPS / WSS| Gateway[Nginx / Caddy]
  Gateway -->|8787| App[Express + ws]

  App --> Auth[认证与会话]
  App --> IM[消息与实时]
  App --> OA[审批 / 公文 / 公告 / 考勤]
  App --> Drive[云盘与上传]
  App --> HR[人事与组织]
  App --> Admin[管理后台与审计]
  App --> AI[AI 助手 / 组织模拟]

  Auth --> Store[(JSON 快照)]
  IM --> Store
  OA --> Store
  Drive --> Store
  HR --> Store
  Admin --> Store
  AI --> Store

  Drive --> Files[(本地文件目录)]
  AI -.可选.-> LLM[OpenAI 兼容模型]
```

## 目录职责

| 路径 | 职责 |
| --- | --- |
| `server/index.js` | HTTP 路由、鉴权、业务规则、WebSocket 事件 |
| `server/store.js` | 数据加载、原子写入、备份恢复 |
| `server/seed.js` | 干净初始化数据与虚构演示数据 |
| `server/simulation/` | AI 成员人设、群聊活跃度与回复生成 |
| `server/cos.js` | 可选对象存储适配 |
| `web/src/pages/` | 各业务页面 |
| `web/src/store.tsx` | 前端状态、实时事件与全局动作 |
| `web/src/api.ts` | 请求封装与错误处理 |
| `web/src/crypto.ts` | 端到端加密与密钥协商 |
| `tests/` | API、实时与 UI 回归 |
| `mobile/android` | 原生 Android 客户端 |
| `mobile/ios` | 原生 iOS 客户端 |

## 请求生命周期

1. 客户端携带 `Authorization: Bearer <token>` 调用 REST。
2. 服务端校验会话有效期、账号状态与角色。
3. 业务模块校验归属关系（会话成员、审批节点、公文节点、会议参会人、部门范围等）。
4. 变更写入内存数据模型，并通过 `store.persist()` 延迟合并写入磁盘。
5. 相关事件通过 `/ws` 广播给在线成员。
6. 客户端收到事件后更新本地状态；断线重连时主动拉取 bootstrap 对账。

## 实时事件

WebSocket 采用单向广播 + 客户端按需拉取的模式，避免事件体过大：

- 会话与消息：新消息、撤回、收藏、已读、清空历史
- 协作：审批更新、公告发布、好友变更、动态发布、会议结束
- 在线状态：连接建立与断开时更新

客户端只把事件当作「失效信号」，再通过 REST 拉取权威数据，降低乱序与丢包造成的状态偏差。

## 数据模型

核心实体包括：

- `User` / `Department`：组织、角色、部门归属
- `Conversation` / `Message`：会话、成员、消息、已读与收藏
- `Approval` / `Document` / `Announcement`：办公流程
- `AttendanceRecord` / `CalendarEvent` / `TodoItem`
- `DriveItem` / `Meeting` / `Moment` / `VideoItem`

数据以 JSON 快照保存，写入流程：

1. 写入 `db.json.tmp`
2. 备份现有 `db.json` 为 `db.json.bak`
3. 原子重命名替换
4. Windows 文件占用时回退为直接覆盖

## 加密

- 密码：`scrypt` 加盐散列，登录使用 `timingSafeEqual`。
- 消息：客户端 ECDH P-256 协商共享密钥，AES-256-GCM 加密正文；私钥保存在客户端安全存储（Keychain / Android Keystore 封装 / 浏览器本地密钥库）。
- 服务端只保存密文、IV 与公钥，不持有私钥。
- 万人群采用传输层加密，避免大规模密钥分发开销。

## 权限模型

- 角色：`admin`、`exec`、`manager`、`employee`。
- 审批与公文按节点归属判断可操作性，并要求提交整数 `revision` 防止并发覆盖。
- 会议仅主持人可结束；私密会议不出现在公共列表，只能通过房间号、邀请或链接加入。
- 人事异动在审批通过后执行，生效日期不得晚于当天（当前版本不支持定时生效）。
- 管理后台的组织、冻结、注册链接与版本发布仅管理员可用。

## 设计取舍

- **JSON 快照**：零外部依赖、部署简单，适合中小规模组织；更大规模建议替换为 PostgreSQL。
- **单一进程**：减少运维复杂度；横向扩展需先把状态外置。
- **原生 + WebView 混合**：常规页面全部原生，会议房间复用 WebRTC Web 实现，避免三端重复实现媒体栈。
