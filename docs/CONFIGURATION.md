# 配置说明

所有配置通过环境变量注入。复制 `.env.example` 为 `.env` 后修改，**不要提交 `.env`**。

## 运行时

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `NODE_ENV` | `development` | `production` 时启用生产行为 |
| `PORT` | `8787` | HTTP 端口 |
| `HTTPS_PORT` | `8788` | 内置 HTTPS 端口（配置 PFX 时生效） |
| `HOST` | `0.0.0.0` | 监听地址 |
| `TZ` | `Asia/Shanghai` | 业务时区，影响考勤与日期 |
| `PUBLIC_BASE_URL` | 空 | 对外访问地址，用于生成链接 |
| `SESSION_TTL_MS` | `604800000` | 会话有效期（毫秒） |

## 存储

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `WEPO_DATA_DIR` | `./data` | JSON 快照目录 |
| `WEPO_UPLOAD_DIR` | `./uploads` | 上传文件目录 |
| `WEPO_DEFAULT_USER_QUOTA` | 代码内默认值 | 单个成员云盘配额（字节） |
| `WEPO_MIN_FREE_DISK` | 代码内默认值 | 低于该磁盘余量时拒绝上传 |
| `WEPO_TEST_DISK_BYTES` | 空 | 仅测试用，模拟磁盘容量 |

## 初始化

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `ADMIN_USERNAME` | `admin` | 首次启动管理员账号 |
| `ADMIN_PASSWORD` | 随机生成 | 首次启动管理员密码，未设置时打印到日志 |
| `ADMIN_NAME` | `管理员` | 管理员显示名 |
| `WEPO_SEED` | 空 | 设为 `demo` 加载虚构演示数据 |
| `WEPO_RELEASE_SECRET` | 空 | 版本发布接口的签名密钥（如启用） |

## 大模型

| 变量 | 说明 |
| --- | --- |
| `LLM_BASE_URL` | OpenAI 兼容接口地址，例如 `https://api.example.com/v1` |
| `LLM_API_KEY` | 接口密钥 |
| `LLM_MODEL` | 模型名称 |

未配置时，AI 助手与组织模拟会使用本地兜底回复。

## 考勤

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `OFFICE_LAT` | 空 | 办公区纬度 |
| `OFFICE_LNG` | 空 | 办公区经度 |
| `ATTENDANCE_RADIUS` | `500` | 允许打卡半径（米） |

未配置坐标时，仅外勤打卡可用。

## HTTPS

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `WEPO_TLS_PFX` | `certs/wepo-rtc.p12` | PFX 证书路径 |
| `WEPO_TLS_PASSPHRASE` | 无 | 证书口令；检测到 PFX 时必须配置 |

## 音视频与信令

| 变量 | 说明 |
| --- | --- |
| `TURN_URL` | TURN 服务地址 |
| `TURN_USERNAME` | TURN 用户名 |
| `TURN_CREDENTIAL` | TURN 密码 |
| `TURN_SECRET` | 动态 TURN 凭证密钥 |

未配置 TURN 时，同网络内可直连，跨 NAT 场景可能失败。

## 可选集成

| 变量 | 说明 |
| --- | --- |
| `SMS_API_ID` / `SMS_API_KEY` | 短信验证码服务 |
| `COS_REGION` / `COS_BUCKET` / `COS_SECRET_ID` / `COS_SECRET_KEY` / `COS_PREFIX` | 腾讯云 COS 对象存储 |
| `ACCEL_BASE` / `ACCEL_SSO_SECRET` / `ACCEL_ADMIN_PASSWORD` | 全球加速账号互通 |
| `WEPO_TTS_API_KEY` / `VIDEO_API_ID` / `VIDEO_API_KEY` | 语音转写与视频服务 |

不配置这些变量时，相关入口会返回明确的「未配置」错误，不影响其他模块。

## 组织模拟

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SIMULATION_ENABLED` | `false` | 是否启用 AI 成员与群聊活跃度 |
| `SIMULATION_FORCE` | `false` | 跳过活跃时段限制，仅用于演示 |
| `SIMULATION_MAX_REPLIES_PER_HOUR` | `80` | 每群每小时 AI 回复上限 |

生产环境建议关闭 `SIMULATION_FORCE`，避免产生非工作时间消息。

## 配置检查

启动后访问：

```bash
curl -fsS http://127.0.0.1:8787/api/health
```

返回正常即表示服务已就绪。若启用 HTTPS 但未配置证书口令，服务会直接拒绝启动并在日志中提示。
