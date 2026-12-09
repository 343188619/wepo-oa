# 部署指南

## 前置条件

- Node.js ≥ 22 或 Docker
- 一个可解析到服务器的域名
- 建议 2 vCPU / 2 GB 内存起步（不含大文件与会议并发）
- 磁盘空间按「代码 + 依赖 + 数据 + 上传文件」预留

## 方式一：Docker Compose

```bash
cp .env.example .env
# 编辑 .env：管理员、LLM、TLS、业务坐标等
docker compose up -d --build
docker compose logs -f wepo
```

`docker-compose.yml` 默认：

- 映射 `8787`（HTTP）与 `8788`（HTTPS / WSS）
- 数据卷 `wepo-data` 挂载到 `/data`
- 健康检查 `GET /api/health`

生产环境通常只需暴露 443，由 Nginx / Caddy 反向代理到 `127.0.0.1:8787`。

## 方式二：systemd

```bash
sudo useradd --system --home /opt/wepo --shell /usr/sbin/nologin wepo
sudo mkdir -p /opt/wepo && sudo chown -R wepo:wepo /opt/wepo
# 上传代码到 /opt/wepo
cd /opt/wepo
sudo -u wepo npm ci --omit=dev
sudo -u wepo npm run build
sudo cp deploy/wepo-oa.service.example /etc/systemd/system/wepo-oa.service
# 按实际路径与用户修改 Unit
sudo systemctl daemon-reload
sudo systemctl enable --now wepo-oa
sudo systemctl status wepo-oa
```

## Nginx 反向代理

参考 [`deploy/nginx-oa.conf.example`](../deploy/nginx-oa.conf.example)：

- `client_max_body_size` 需覆盖最大上传文件
- `/ws` 必须升级 `Upgrade` 与 `Connection` 头
- 静态资源可交给 Node 进程直接返回，也可单独托管
- 强制 HTTPS，并配置 HSTS

```nginx
location /ws {
    proxy_pass http://127.0.0.1:8787;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_read_timeout 3600s;
}
```

Caddy 示例见 [`deploy/Caddyfile.example`](../deploy/Caddyfile.example)。

## HTTPS 与证书

两种方式二选一：

1. **推荐**：由 Nginx / Caddy 在 443 终止 TLS，Node 只监听本机 HTTP。
2. 需要内置 WSS 时，把 PFX 放到 `certs/wepo-rtc.p12`，并设置：

```bash
WEPO_TLS_PFX=/opt/wepo/certs/wepo-rtc.p12
WEPO_TLS_PASSPHRASE='强口令'
```

> 仓库不提供默认证书口令。检测到 PFX 但未配置口令时，服务会拒绝启动。

生成自签名证书仅用于本地开发：

```bash
keytool -genkeypair -alias wepo -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=wepo.internal, O=WEPO, C=CN" \
  -ext "SAN=ip:10.0.2.2,ip:127.0.0.1,dns:localhost" \
  -storetype PKCS12 -keystore certs/wepo-rtc.p12 \
  -storepass changeit -keypass changeit -noprompt
```

## 备份与恢复

数据目录包含全部业务状态，必须定期备份：

```bash
# 备份
tar czf wepo-backup-$(date +%F).tar.gz data uploads

# 恢复
tar xzf wepo-backup-2026-01-01.tar.gz
```

建议：

- 每日增量 + 每周全量
- 备份文件异地保存
- 定期在测试环境演练恢复
- 升级前额外做一次快照

## 升级

```bash
git pull
npm ci
npm run build
sudo systemctl restart wepo-oa
```

Docker：

```bash
git pull
docker compose up -d --build
```

升级前请备份数据；数据库结构变更以兼容旧数据为原则，但仍建议先在测试环境验证。

## 移动端发布

- **Android**：使用自己的 keystore 构建，上传 APK 后通过管理后台发布版本信息；客户端会校验 SHA-256。
- **iOS**：使用自己的签名团队与 Bundle ID，通过 TestFlight / App Store 分发。

## 安全加固清单

- [ ] 修改默认管理员密码
- [ ] 使用 HTTPS / WSS，禁止明文公网访问
- [ ] `.env` 权限设为 `600`，不进入版本控制
- [ ] `data/` 与 `uploads/` 不对公网直接开放
- [ ] 关闭演示数据（不要设置 `WEPO_SEED=demo`）
- [ ] 配置登录失败限流与审计告警（按需扩展）
- [ ] 定期更新依赖与 Node.js
- [ ] 验证备份可恢复
