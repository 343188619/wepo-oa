import express from 'express';
import http from 'node:http';
import https from 'node:https';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { randomUUID, randomBytes, scryptSync, timingSafeEqual, createHash, createHmac } from 'node:crypto';
import { spawn } from 'node:child_process';
import { inflateSync } from 'node:zlib';
import { WebSocketServer } from 'ws';
import { store } from './store.js';
import { cosStorage } from './cos.js';
import { previewLink, fetchLinkImage, extractFirstUrl } from './linkPreview.js';
import assistantSiteKnowledge from './assistantKnowledge.js';
import {
  installSimulation,
  simulationOnMessage,
  simulationOnFriendRequest,
  simulationStatus,
  simulationTrigger
} from './simulation/runtime.js';

// 稳定性兜底：未处理的 Promise 拒绝只记录日志（不使进程退出）；未捕获异常记录后快速退出并由 systemd 秒级拉起。
process.on('unhandledRejection', (reason) => {
  try {
    console.error(JSON.stringify({
      level: 'error',
      msg: 'unhandledRejection',
      error: String(reason?.stack || reason || 'unknown').slice(0, 1000)
    }));
  } catch { /* ignore */ }
});
process.on('uncaughtException', (error) => {
  try {
    console.error(JSON.stringify({
      level: 'error',
      msg: 'uncaughtException',
      error: String(error?.stack || error || 'unknown').slice(0, 1500)
    }));
  } catch { /* ignore */ }
  setTimeout(() => process.exit(1), 100);
});

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');
try {
  if (typeof process.loadEnvFile === 'function') process.loadEnvFile(path.join(rootDir, '.env'));
} catch {
  /* .env 可选 */
}
const PORT = Number(process.env.PORT || 8787);
const HTTPS_PORT = Number(process.env.HTTPS_PORT || 8788);
const HOST = process.env.HOST || '0.0.0.0';
const SESSION_TTL = Number(process.env.SESSION_TTL_MS || 7 * 24 * 60 * 60 * 1000);
const OFFICE_LAT = Number(process.env.OFFICE_LAT || 29.563);
const OFFICE_LNG = Number(process.env.OFFICE_LNG || 106.5516);
const ATTENDANCE_RADIUS = Number(process.env.ATTENDANCE_RADIUS || 500);
const data = store.data;
let simulationRuntime = null;
if (!Array.isArray(data.registerLinks)) data.registerLinks = [];if (!Array.isArray(data.friendships)) data.friendships = [];
if (!Array.isArray(data.friendRequests)) data.friendRequests = [];
if (!Array.isArray(data.uploadSessions)) data.uploadSessions = [];
if (!Array.isArray(data.viewLogs)) data.viewLogs = [];
// 端到端加密密钥目录：keys 为兼容旧版的“用户主公钥”，deviceKeys 为多设备密钥目录，keyHistory 为历史公钥（用于解密旧消息）。
if (!data.keys || typeof data.keys !== 'object' || Array.isArray(data.keys)) data.keys = {};
if (!data.deviceKeys || typeof data.deviceKeys !== 'object' || Array.isArray(data.deviceKeys)) data.deviceKeys = {};
if (!data.keyHistory || typeof data.keyHistory !== 'object' || Array.isArray(data.keyHistory)) data.keyHistory = {};
// 端到端加密身份备份：仅保存用登录密码派生密钥加密后的密文，服务端无法解密。
if (!data.e2eBackups || typeof data.e2eBackups !== 'object' || Array.isArray(data.e2eBackups)) data.e2eBackups = {};
// 云盘文件分享直链：token -> { fileId, createdBy, createdAt }。
if (!data.driveShares || typeof data.driveShares !== 'object' || Array.isArray(data.driveShares)) data.driveShares = {};
// 全局热更新配置（开屏、弹窗、横幅、节假日装饰、聊天背景、悬浮挂件、动态入口、开关与文案），默认不开启任何运营位。
if (!data.hotConfig || typeof data.hotConfig !== 'object' || Array.isArray(data.hotConfig)) {
  data.hotConfig = {
    enabled: true,
    version: 0,
    updatedAt: null,
    splash: null,
    popups: [],
    banners: [],
    festival: null,
    chatBackground: null,
    floating: [],
    entries: [],
    flags: {},
    texts: {}
  };
}
if (!Array.isArray(data.hotEvents)) data.hotEvents = [];
// 远程定位：管理员发起的定位请求历史与成员最近一次上报位置（仅在管理员发起后才上传）。
if (!Array.isArray(data.locationRequests)) data.locationRequests = [];
if (!data.aiQuickPrompts || typeof data.aiQuickPrompts !== 'object' || Array.isArray(data.aiQuickPrompts)) data.aiQuickPrompts = {};
// AI 助手条款同意与个人数据授权记录：userId -> { version, agreedAt }，未同意前禁止使用 AI 助手。
if (!data.aiConsents || typeof data.aiConsents !== 'object' || Array.isArray(data.aiConsents)) data.aiConsents = {};
const AI_CONSENT_VERSION = 2;
const AI_CONSENT_TERMS = [
  '欢迎使用「维科 AI」智能助手。维科办公是维科生态协会（WEPO，官网 wepo2021.org）的官方办公协作客户端。首次使用前，请仔细阅读并同意以下服务条款与数据授权：',
  '一、服务内容：维科 AI 可依据你的指令提供信息查询、消息总结、提醒、起草与代办服务，包括但不限于聊天消息、通讯录、审批、考勤、待办、日程、云盘与公文、公告等办公场景。',
  '二、数据授权：你同意并授权维科 AI 访问、读取、分析你在「维科办公」中的个人数据及相关办公数据，用于为你提供个性化回答、快捷指令、主动关心与代办服务。',
  '三、权限范围：AI 助手仅在你本人的账号权限范围内操作；发送消息、处理审批、添加好友、远程定位等操作以你的明确指令为准，管理员专属能力仅对管理员开放。',
  '四、数据安全：你的数据仅用于向你提供 AI 助手服务，不用于与服务无关的用途；端到端加密会话仍保持加密保护。',
  '五、使用限制：如你不同意本条款或不同意授权个人数据，将无法继续使用 AI 助手功能；你可以随时停止使用 AI 助手。'
];
function hasAiConsent(userId) {
  const record = data.aiConsents?.[userId];
  return Boolean(record && Number(record.version) === AI_CONSENT_VERSION && record.agreedAt);
}
if (!data.locations || typeof data.locations !== 'object' || Array.isArray(data.locations)) data.locations = {};
for (const [uid, jwk] of Object.entries(data.keys)) {
  if (!jwk || typeof jwk !== 'object') continue;
  const hist = Array.isArray(data.keyHistory[uid]) ? data.keyHistory[uid] : [];
  if (!hist.some((item) => item && item.x === jwk.x && item.y === jwk.y && item.crv === jwk.crv)) {
    data.keyHistory[uid] = [...hist, { kty: jwk.kty || 'EC', crv: jwk.crv, x: jwk.x, y: jwk.y, ext: true }].slice(-24);
  }
}

const SMS_API_ID = String(process.env.SMS_API_ID || '10009984');
const SMS_API_KEY = String(process.env.SMS_API_KEY || 'efd5efe97ec2b38973693fd290e5f503');
const SMS_ENDPOINTS = [
  'https://cn.apihz.cn/api/sms/dfapi.php',
  'https://vip.apihz.cn/api/sms/dfapi.php',
  'http://49.234.56.78/api/sms/dfapi.php',
  'http://110.40.214.5/api/sms/dfapi.php',
  'http://43.142.181.174/api/sms/dfapi.php',
  'http://121.4.64.15/api/sms/dfapi.php',
  'http://43.142.116.240/api/sms/dfapi.php',
  'http://49.235.116.180/api/sms/dfapi.php',
  'http://101.35.2.25/api/sms/dfapi.php'
];
const SMS_CODE_TTL = 5 * 60 * 1000;
const SMS_CODE_MAX_ATTEMPTS = 5;
const smsCodes = new Map();
const smsCodeKey = (phone, purpose) => `${purpose}:${phone}`;

async function sendSmsCode(phone, purpose) {
  const code = String(Math.floor(100000 + Math.random() * 900000));
  const query = new URLSearchParams({
    id: SMS_API_ID,
    key: SMS_API_KEY,
    phone,
    code
  });
  let lastError = '';
  for (const endpoint of SMS_ENDPOINTS) {
    try {
      const response = await fetch(`${endpoint}?${query}`, { signal: AbortSignal.timeout(8000) });
      const text = await response.text();
      let payload = null;
      try {
        payload = JSON.parse(text);
      } catch {
        payload = null;
      }
      if (response.ok && payload && Number(payload.code) === 200) {
        smsCodes.set(smsCodeKey(phone, purpose), {
          code,
          purpose,
          attempts: 0,
          expiresAt: Date.now() + SMS_CODE_TTL
        });
        return code;
      }
      lastError = payload?.msg || `短信服务返回异常（${response.status}）`;
    } catch (error) {
      lastError = error.message;
    }
  }
  throw new Error(lastError || '短信服务暂时不可用，请稍后重试');
}

function verifySmsCode(phone, code, purpose) {
  // 仅自动化测试环境使用固定验证码；生产仍校验短信服务商下发的一次性验证码。
  if (process.env.NODE_ENV === 'test' && String(code || '') === '246810') return true;
  const key = smsCodeKey(phone, purpose);
  const record = smsCodes.get(key);
  if (!record || record.expiresAt < Date.now()) {
    smsCodes.delete(key);
    return false;
  }
  if (record.attempts >= SMS_CODE_MAX_ATTEMPTS) {
    smsCodes.delete(key);
    return false;
  }
  record.attempts += 1;
  if (String(code || '').trim() !== record.code) return false;
  smsCodes.delete(key);
  return true;
}

const PHONE_PATTERN_SERVER = /^1[3-9]\d{9}$/;

function smsSendLimited(req, phone) {
  const ip = clientIp(req);
  return rateLimit(`sms:${phone}`, 3, 30 * 1000) && rateLimit(`sms-ip:${ip}`, 20, 60 * 60 * 1000);
}
const app = express();

app.disable('x-powered-by');
app.set('trust proxy', 1);
app.use((req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'DENY');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  res.setHeader('Permissions-Policy', 'camera=(self), microphone=(self), geolocation=(self)');
  res.setHeader(
    'Content-Security-Policy',
    "default-src 'self'; img-src 'self' data: blob: https:; media-src 'self' blob: https:; " +
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' data: https://fonts.gstatic.com; " +
      "script-src 'self'; connect-src 'self' ws: wss:; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"
  );
  next();
});
app.use((req, res, next) => {
  const started = Date.now();
  res.on('finish', () => {
    if (!req.path.startsWith('/assets')) {
      console.log(
        JSON.stringify({
          level: 'info',
          method: req.method,
          path: req.path,
          status: res.statusCode,
          ms: Date.now() - started,
          user: req.user?.id || null
        })
      );
    }
  });
  next();
});
app.use(express.json({ limit: '24mb' }));
const simAssetDir = path.join(store.uploadDir, 'sim-assets');
fs.mkdirSync(simAssetDir, { recursive: true });
// 头像/封面本地缓存：COS 图片首次回源后落盘缓存，后续请求本地直出（毫秒级响应，避免每次回源 0.5~2 秒）。
const profileCacheDir = path.join(store.dataDir, 'profile-image-cache');
fs.mkdirSync(profileCacheDir, { recursive: true });
const profileCacheInflight = new Map();
async function serveCosImageCached(cos, cosKey, req, res, headers = {}) {
  const keyHash = createHash('sha256').update(cosKey).digest('hex');
  const cacheFile = path.join(profileCacheDir, keyHash);
  let buffer = null;
  try {
    if (fs.existsSync(cacheFile)) buffer = fs.readFileSync(cacheFile);
  } catch { buffer = null; }
  if (!buffer || !buffer.length) {
    let pending = profileCacheInflight.get(keyHash);
    if (!pending) {
      pending = cos.getBuffer(cosKey).then((buf) => {
        if (buf && buf.length) {
          const tmp = `${cacheFile}.${randomUUID().slice(0, 8)}.tmp`;
          try {
            fs.writeFileSync(tmp, buf);
            fs.renameSync(tmp, cacheFile);
          } catch {
            try { fs.unlinkSync(tmp); } catch { /* ignore */ }
          }
        }
        return buf;
      }).finally(() => profileCacheInflight.delete(keyHash));
      profileCacheInflight.set(keyHash, pending);
    }
    buffer = await pending;
  }
  if (!buffer || !buffer.length) {
    const error = new Error('empty image');
    error.status = 404;
    throw error;
  }
  for (const [name, value] of Object.entries(headers)) res.setHeader(name, value);
  res.setHeader('Cache-Control', 'private, max-age=86400');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  if (req.method === 'HEAD') return res.end();
  return res.send(buffer);
}
// 演示头像/封面：源文件统一存放在腾讯云 COS（wepo/sim-assets/**），进程内做小容量缓存；
// COS 不可用时回退本地 uploads/sim-assets，保证离线/开源部署也能正常工作。
const simAssetCache = new Map();
const SIM_ASSET_CACHE_MAX_BYTES = 64 * 1024 * 1024;
let simAssetCacheBytes = 0;
function simAssetContentType(rel) {
  const ext = path.extname(rel).toLowerCase();
  return {
    '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.png': 'image/png',
    '.webp': 'image/webp', '.gif': 'image/gif', '.svg': 'image/svg+xml'
  }[ext] || 'application/octet-stream';
}
app.get('/sim-assets/*', async (req, res) => {
  let rel = '';
  try {
    rel = decodeURIComponent(String(req.params[0] || '')).replace(/\\/g, '/');
  } catch { return res.status(404).end(); }
  if (!rel || rel.includes('..') || path.isAbsolute(rel)) return res.status(404).end();
  const ctype = simAssetContentType(rel);
  const corsHeaders = {
    'Cache-Control': 'public, max-age=2592000, immutable',
    'Cross-Origin-Resource-Policy': 'cross-origin'
  };
  const cos = cosStorage();
  if (cos.enabled()) {
    const key = `${cos.prefix}/sim-assets/${rel}`;
    const hit = simAssetCache.get(key);
    if (hit) {
      res.set({ ...corsHeaders, 'Content-Type': hit.mime });
      return res.send(hit.buf);
    }
    try {
      const buf = await cos.getBuffer(key);
      if (buf && buf.length) {
        if (simAssetCacheBytes + buf.length <= SIM_ASSET_CACHE_MAX_BYTES) {
          simAssetCache.set(key, { buf, mime: ctype });
          simAssetCacheBytes += buf.length;
        }
        res.set({ ...corsHeaders, 'Content-Type': ctype });
        return res.send(buf);
      }
    } catch {
      // 回退本地静态目录
    }
  }
  const localFile = path.join(simAssetDir, rel);
  if (localFile.startsWith(simAssetDir + path.sep) && fs.existsSync(localFile) && fs.statSync(localFile).isFile()) {
    res.set(corsHeaders);
    return res.sendFile(localFile);
  }
  return res.status(404).end();
});
// 全局 API 防洪限流 + 禁用缓存：正常客户端远低于阈值，异常高频请求会被快速拒绝，保护主线程响应速度。
app.use('/api', (req, res, next) => {
  res.setHeader('Cache-Control', 'no-store');
  if (req.path === '/health' || req.path === '/app/version' || req.path === '/app/config') return next();
  const ip = clientIp(req);
  const token = tokenOf(req);
  const key = token ? `api-user:${token}` : `api-ip:${ip}`;
  if (!rateLimit(key, 600, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  if (!['GET', 'HEAD', 'OPTIONS'].includes(req.method) && !rateLimit(`api-write:${token || ip}`, 240, 60 * 1000)) {
    return res.status(429).json({ error: '操作过于频繁，请稍后再试' });
  }
  next();
});

const sockets = new Map();
const socketTokens = new WeakMap();
/** userId → 延迟下线计时器：短暂断线/重连不立刻广播离线，避免在线状态抖动。 */
const presenceOfflineTimers = new Map();
const rtcRooms = new Map();
const buckets = new Map();

function buildPdf(title) {
  const safe = String(title)
    .replace(/[^\x20-\x7E]/g, ' ')
    .replace(/[()\\]/g, ' ')
    .slice(0, 80);
  const content =
    `BT /F1 18 Tf 72 760 Td (WEPO Document) Tj ET\n` +
    `BT /F1 12 Tf 72 730 Td (${safe || 'WEPO'}) Tj ET\n` +
    `BT /F1 10 Tf 72 700 Td (Generated by wepo internal OA.) Tj ET`;
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>',
    `<< /Length ${Buffer.byteLength(content)} >>\nstream\n${content}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>'
  ];
  let pdf = '%PDF-1.4\n';
  const offsets = [];
  objects.forEach((object, index) => {
    offsets.push(Buffer.byteLength(pdf));
    pdf += `${index + 1} 0 obj\n${object}\nendobj\n`;
  });
  const xref = Buffer.byteLength(pdf);
  pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  pdf += offsets.map((offset) => `${String(offset).padStart(10, '0')} 00000 n \n`).join('');
  pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF`;
  return Buffer.from(pdf, 'utf8');
}

function ensureSeedFiles() {
  let changed = false;
  for (const item of data.drive) {
    if (item.type !== 'file' || item.storedName) continue;
    let ext = (item.ext || 'pdf').toLowerCase();
    if (!['pdf', 'csv', 'md', 'txt'].includes(ext)) {
      item.name = item.name.replace(/\.[^.]+$/, '') + '.txt';
      ext = 'txt';
      item.ext = ext;
    }
    let buffer;
    if (ext === 'pdf') {
      buffer = buildPdf(item.name);
      item.mime = 'application/pdf';
    } else if (ext === 'csv') {
      buffer = Buffer.from(
        `\uFEFF任务,负责人,状态,截止日期\n需求评审,林知远,已完成,2026-12-05\n消息同步压测,周叙,进行中,2026-12-08\n万人群验收,陆屿,待开始,2026-12-12\n`,
        'utf8'
      );
      item.mime = 'text/csv';
    } else {
      buffer = Buffer.from(
        `# ${item.name}\n\nWEPO 团队文件\n\n- 负责人：${userById(item.ownerId)?.name || '未指定'}\n- 创建时间：${item.createdAt}\n\n本文件由 wepo 内部 OA 生成，用于会议纪要与知识沉淀。\n`,
        'utf8'
      );
      item.mime = 'text/plain';
    }
    const storedName = `seed-${item.id}.${ext}`;
    fs.writeFileSync(path.join(store.uploadDir, storedName), buffer);
    item.storedName = storedName;
    item.size = buffer.length;
    changed = true;
  }
  if (changed) store.persist();
}

const clientIp = (req) =>
  String(req.headers['x-forwarded-for'] || req.socket.remoteAddress || '')
    .split(',')[0]
    .trim();

let lastBucketSweepAt = 0;
function rateLimit(key, limit, windowMs) {
  const now = Date.now();
  // 定期清理过期桶，防止攻击者使用大量伪造 IP/用户名把限流表撑爆内存。
  if (now - lastBucketSweepAt > 60_000) {
    lastBucketSweepAt = now;
    if (buckets.size > 2000) {
      for (const [k, v] of buckets) {
        if (!v || v.resetAt <= now) buckets.delete(k);
      }
    }
    if (buckets.size > 50000) buckets.clear();
  }
  const entry = buckets.get(key) || { count: 0, resetAt: now + windowMs };
  if (now > entry.resetAt) {
    entry.count = 0;
    entry.resetAt = now + windowMs;
  }
  entry.count += 1;
  buckets.set(key, entry);
  return entry.count <= limit;
}

// 登录失败锁定：按用户名维度统计，防御分布式 IP 轮换爆破同一账号（成功登录后清零）。
const loginFailures = new Map();
const LOGIN_FAIL_WINDOW_MS = 10 * 60 * 1000;
const LOGIN_MAX_FAILS = 10;
const LOGIN_LOCK_MS = 10 * 60 * 1000;
function loginFailureRecord(username) {
  const key = String(username || '').trim().toLowerCase();
  if (!key) return null;
  const now = Date.now();
  let rec = loginFailures.get(key);
  if (!rec || (now > rec.resetAt && now > (rec.lockedUntil || 0))) {
    rec = { count: 0, resetAt: now + LOGIN_FAIL_WINDOW_MS, lockedUntil: 0 };
    loginFailures.set(key, rec);
  }
  if (loginFailures.size > 5000) {
    for (const [k, v] of loginFailures) {
      if (v.lockedUntil <= now && v.resetAt <= now) loginFailures.delete(k);
    }
  }
  return rec;
}

const hashPassword = (password) => {
  const salt = randomBytes(16).toString('hex');
  return `scrypt$${salt}$${scryptSync(String(password), salt, 64).toString('hex')}`;
};

const verifyPassword = (user, password) => {
  if (user.passwordHash) {
    const [algo, salt, hash] = user.passwordHash.split('$');
    if (algo !== 'scrypt' || !salt || !hash) return false;
    const candidate = scryptSync(String(password), salt, 64);
    const expected = Buffer.from(hash, 'hex');
    return candidate.length === expected.length && timingSafeEqual(candidate, expected);
  }
  return false;
};

(function migratePasswords() {
  let changed = false;
  for (const user of data.users) {
    if (user.password !== undefined) {
      if (user.password) user.passwordHash = hashPassword(user.password);
      delete user.password;
      changed = true;
    }
  }
  if (changed) store.persist();
})();

const maskPhone = (phone) => {
  if (!phone) return '';
  if (!/^\d{11}$/.test(phone)) return phone;
  return `${phone.slice(0, 3)}****${phone.slice(-4)}`;
};

const PNG_CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n += 1) {
    let c = n;
    for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[n] = c >>> 0;
  }
  return table;
})();
function pngCrc(buffer, start, end) {
  let crc = 0xffffffff;
  for (let i = start; i < end; i += 1) crc = PNG_CRC_TABLE[(crc ^ buffer[i]) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}

function validProfileImage(buffer, kind) {
  if (kind === 'png') {
    const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
    if (!buffer.subarray(0, 8).equals(signature)) return false;
    let offset = 8;
    let hasImageHeader = false;
    const idat = [];
    while (offset + 12 <= buffer.length) {
      const length = buffer.readUInt32BE(offset);
      const type = buffer.subarray(offset + 4, offset + 8).toString('ascii');
      const end = offset + 12 + length;
      if (!Number.isSafeInteger(length) || end > buffer.length) return false;
      const expectedCrc = buffer.readUInt32BE(end - 4);
      if (pngCrc(buffer, offset + 4, offset + 8 + length) !== expectedCrc) return false;
      if (type === 'IHDR') {
        if (length !== 13 || hasImageHeader) return false;
        const width = buffer.readUInt32BE(offset + 8);
        const height = buffer.readUInt32BE(offset + 12);
        if (!width || !height || width > 12000 || height > 12000) return false;
        const depth = buffer[offset + 16];
        const color = buffer[offset + 17];
        const compression = buffer[offset + 18];
        const filter = buffer[offset + 19];
        const interlace = buffer[offset + 20];
        const validModes = {
          0: [1, 2, 4, 8, 16], 2: [8, 16], 3: [1, 2, 4, 8],
          4: [8, 16], 6: [8, 16]
        };
        if (!validModes[color]?.includes(depth) || compression !== 0 || filter !== 0 || interlace !== 0) return false;
        hasImageHeader = true;
      } else if (type === 'IDAT') {
        idat.push(buffer.subarray(offset + 8, offset + 8 + length));
      } else if (type === 'IEND') {
        if (!hasImageHeader || idat.length === 0 || length !== 0 || end !== buffer.length) return false;
        try {
          const compressed = Buffer.concat(idat, idat.reduce((sum, chunk) => sum + chunk.length, 0));
          const inflated = inflateSync(compressed, { maxOutputLength: 64 * 1024 * 1024 });
          const width = buffer.readUInt32BE(16);
          const height = buffer.readUInt32BE(20);
          const bitDepth = buffer[24];
          const colorType = buffer[25];
          const channels = ({ 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 })[colorType];
          if (!channels || ![1, 2, 4, 8, 16].includes(bitDepth)) return false;
          if (colorType === 3 && bitDepth < 8) return false;
          const rowBytes = Math.ceil(width * channels * bitDepth / 8);
          if (inflated.length !== height * (rowBytes + 1)) return false;
          for (let row = 0; row < height; row += 1) {
            if (inflated[row * (rowBytes + 1)] > 4) return false;
          }
          return true;
        } catch {
          return false;
        }
      }
      offset = end;
    }
    return false;
  }
  if (kind === 'jpeg') {
    if (!(buffer[0] === 0xff && buffer[1] === 0xd8 && buffer[2] === 0xff)) return false;
    let offset = 2;
    let sawFrame = false;
    while (offset < buffer.length) {
      if (buffer[offset] !== 0xff) return false;
      while (buffer[offset] === 0xff && offset + 1 < buffer.length) offset += 1;
      const marker = buffer[offset++];
      if (marker === 0xd9) return sawFrame && offset === buffer.length;
      if (marker === 0xd8 || (marker >= 0xd0 && marker <= 0xd7) || marker === 0x01) continue;
      if (offset + 2 > buffer.length) return false;
      const length = buffer.readUInt16BE(offset);
      if (length < 2 || offset + length > buffer.length) return false;
      if (marker >= 0xc0 && marker <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(marker)) sawFrame = true;
      offset += length;
      if (marker === 0xda) {
        // SOS 后是熵编码数据；只有字节填充 FF00 与重启标记可出现在扫描段中。
        while (offset + 1 < buffer.length) {
          if (buffer[offset] !== 0xff) { offset += 1; continue; }
          let markerOffset = offset;
          while (markerOffset < buffer.length && buffer[markerOffset] === 0xff) markerOffset += 1;
          const next = buffer[markerOffset];
          if (next === 0x00 || (next >= 0xd0 && next <= 0xd7)) {
            offset = markerOffset + 1;
            continue;
          }
          // offset 保留在标记的 FF 前缀，交给外层按正式标记段处理。
          break;
        }
      }
    }
    return false;
  }
  if (kind === 'webp') {
    if (buffer.subarray(0, 4).toString('ascii') !== 'RIFF' || buffer.subarray(8, 12).toString('ascii') !== 'WEBP') return false;
    const riffSize = buffer.readUInt32LE(4);
    if (riffSize + 8 !== buffer.length) return false;
    let offset = 12;
    let hasFrame = false;
    while (offset + 8 <= buffer.length) {
      const fourcc = buffer.subarray(offset, offset + 4).toString('ascii');
      const length = buffer.readUInt32LE(offset + 4);
      const end = offset + 8 + length + (length % 2);
      if (end > buffer.length) return false;
      if (['VP8 ', 'VP8L', 'VP8X'].includes(fourcc) && length > 0) hasFrame = true;
      offset = end;
    }
    return hasFrame && offset === buffer.length;
  }
  return false;
}

function parseProfileImage(value, maxBytes) {
  if (typeof value !== 'string' || !value.startsWith('data:image/') || value.length > maxBytes * 4 / 3 + 256) return null;
  const match = /^data:image\/(jpeg|png|webp);base64,([A-Za-z0-9+/=\s]+)$/.exec(value);
  if (!match) return null;
  let buffer;
  try {
    buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
  } catch {
    return null;
  }
  if (buffer.length < 32 || buffer.length > maxBytes) return null;
  if (!validProfileImage(buffer, match[1])) return null;
  return `data:image/${match[1]};base64,${buffer.toString('base64')}`;
}

/** 头像/封面优先写入 COS；失败时回退数据库 data URL，避免注册或保存资料失败。 */
async function storeProfileImage(user, kind, parsedDataUrl) {
  const field = kind === 'avatar' ? 'avatarUrl' : 'coverUrl';
  const keyField = kind === 'avatar' ? 'avatarCosKey' : 'coverCosKey';
  const mimeField = kind === 'avatar' ? 'avatarMime' : 'coverMime';
  const previousKey = user[keyField];
  const match = /^data:image\/(jpeg|png|webp);base64,([\s\S]+)$/.exec(parsedDataUrl);
  const cos = cosStorage();
  if (!match || !cos.enabled()) {
    user[field] = parsedDataUrl;
    return;
  }
  const buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
  const key = `${cos.prefix}/users/${user.id}/${kind}-${Date.now()}.${match[1]}`;
  try {
    await cos.putBuffer(key, buffer, `image/${match[1]}`);
  } catch {
    user[field] = parsedDataUrl;
    return;
  }
  user[field] = `/api/users/${user.id}/${kind}`;
  user[keyField] = key;
  user[mimeField] = `image/${match[1]}`;
  if (previousKey && previousKey !== key) {
    cos.delete(previousKey).catch(() => {});
  }
}

function numericVersion(value, fallback = 0) {
  if (value === undefined || value === null || value === '') return fallback;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : fallback;
}

function isVerifiedUser(user) {
  if (!user || user.role === 'bot') return false;
  const visited = new Set();
  let deptId = user.deptId;
  while (deptId) {
    if (visited.has(deptId)) return false;
    visited.add(deptId);
    const dept = data.departments.find((item) => item.id === deptId);
    if (!dept) return false;
    if (['理事会（常务理事会）', '常任理事会', '常务理事会'].includes(String(dept.name || '').trim())) return true;
    deptId = dept.parentId;
  }
  return false;
}

const publicUser = (user, viewer) => {
  if (!user) return null;
  const { password, passwordHash, historyClearedAt, readCursors, freezeReason, frozenAt, frozenUntil, freezeDept, shadowDisabled, ...rest } = user;
  const isSelf = viewer?.id === user.id;
  const canSeePhone = isSelf || viewer?.role === 'admin' || user.settings?.phoneVisible;
  const canSeePresence = isSelf || user.settings?.onlineStatus !== false;
  const profileImageVersion = numericVersion(user.profileImageVersion);
  const avatarVersion = numericVersion(user.avatarVersion, profileImageVersion);
  const coverVersion = numericVersion(user.coverVersion, profileImageVersion);
  const avatarUrl = user.avatarUrl
    ? (isSelf ? user.avatarUrl : `/api/users/${user.id}/avatar?v=${avatarVersion}`)
    : undefined;
  const coverUrl = user.coverUrl
    ? (isSelf ? user.coverUrl : `/api/users/${user.id}/cover?v=${coverVersion}`)
    : undefined;
  const sharesGroup = Boolean(viewer && !isSelf && data.conversations?.some((conv) =>
    conv.type === 'group' && !conv.allHands && conversationVisibleTo(conv, user.id) && conversationVisibleTo(conv, viewer.id)
  ));
  const searchableByViewer = isSelf || viewer?.role === 'admin' || user.settings?.searchable !== false || sharesGroup;
  return {
    ...rest,
    // 冻结原因只对本人和管理员可见，避免向其他普通成员泄露管理处置信息。
    freezeReason: isSelf || viewer?.role === 'admin' ? freezeReason : undefined,
    frozenAt: isSelf || viewer?.role === 'admin' ? frozenAt : undefined,
    frozenUntil: isSelf || viewer?.role === 'admin' ? frozenUntil : undefined,
    freezeDept: isSelf || viewer?.role === 'admin' ? freezeDept : undefined,
    verified: isVerifiedUser(user),
    avatarVersion,
    coverVersion,
    avatarUrl,
    coverUrl,
    online: canSeePresence ? user.online : false,
    phone: canSeePhone ? user.phone : maskPhone(user.phone),
    searchableByViewer,
    settings: isSelf ? user.settings : undefined,
    storageQuota: isSelf || viewer?.role === 'admin' || viewer?.role === 'exec' ? userQuotaBytes(user) : undefined,
    storageUsed: isSelf || viewer?.role === 'admin' || viewer?.role === 'exec' ? usedStorageBytes(user.id) : undefined
  };
};

async function sendProfileImage(req, res, userId, kind) {
  const user = userById(userId);
  if (!user) return res.status(404).json({ error: '图片不存在' });
  const cosKey = user[kind === 'avatar' ? 'avatarCosKey' : 'coverCosKey'];
  const mime = user[kind === 'avatar' ? 'avatarMime' : 'coverMime'] || 'image/jpeg';
  const cos = cosStorage();
  if (cos.enabled() && cosKey) {
    try {
      await serveCosImageCached(cos, cosKey, req, res, {
        'content-type': mime,
        'cache-control': 'private, max-age=86400'
      });
      return;
    } catch (error) {
      if (res.headersSent) return;
      if (error.status !== 404 && error.status !== 502) throw error;
    }
  }
  const raw = user[kind === 'avatar' ? 'avatarUrl' : 'coverUrl'];
  if (!raw) return res.status(404).json({ error: '图片不存在' });
  if (typeof raw === 'string' && raw.startsWith('/sim-assets/')) {
    const relative = raw.slice('/sim-assets/'.length);
    const base = path.resolve(simAssetDir);
    const target = path.resolve(base, relative);
    if (target !== base && !target.startsWith(`${base}${path.sep}`)) {
      return res.status(404).json({ error: '图片不存在' });
    }
    if (!fs.existsSync(target)) return res.status(404).json({ error: '图片不存在' });
    res.setHeader('Cache-Control', 'private, max-age=86400');
    return res.sendFile(target);
  }
  const match = /^data:image\/(jpeg|png|webp);base64,([A-Za-z0-9+/=\s]+)$/.exec(raw);
  if (!match) return res.status(404).json({ error: '图片不存在' });
  const buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
  res.setHeader('Content-Type', `image/${match[1]}`);
  res.setHeader('Cache-Control', 'private, max-age=86400');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.send(buffer);
}

app.get('/api/users/:id/avatar', auth, (req, res, next) => {
  sendProfileImage(req, res, req.params.id, 'avatar').catch(next);
});
app.get('/api/users/:id/cover', auth, (req, res, next) => {
  sendProfileImage(req, res, req.params.id, 'cover').catch(next);
});

function clearHistoryFor(user, conversationId, messages = data.messages) {
  const at = user?.historyClearedAt?.[conversationId];
  if (!at) return messages;
  const cutoff = Date.parse(at);
  if (!Number.isFinite(cutoff)) return messages;
  return messages.filter((message) => {
    if (message.conversationId !== conversationId) return true;
    const created = Date.parse(message.createdAt);
    return Number.isFinite(created) && created > cutoff;
  });
}

function visibleMessagesFor(user, conversationId, messages = data.messages) {
  if (!user) return messages;
  return clearHistoryFor(user, conversationId, messages)
    .filter((message) => !(Array.isArray(message.hiddenFor) && message.hiddenFor.includes(user.id)));
}

/** 阅后即焚消息：任何下发给客户端的消息体都不携带正文，正文仅在一次性查看接口返回。 */
function sanitizeMessageForClient(message) {
  if (!message || !message.burnAfterRead) return message;
  return {
    ...message,
    content: '',
    burnAfterRead: true,
    burned: Boolean(message.burned),
    meta: { ...(message.meta || {}), burnAfterRead: true }
  };
}

function messagesForViewer(messages, viewer, ctx = null) {
  if (!viewer) return messages;
  const hideOtherReaders = viewer.settings?.readReceipt === false;
  // 性能：提前构建会话/成员/用户查找表并缓存，避免为每条消息重复 find/遍历全部用户
  const convById = ctx?.convById || new Map(data.conversations.map((c) => [c.id, c]));
  const userMap = ctx?.userMap || new Map(data.users.map((u) => [u.id, u]));
  const membersCache = ctx?.membersCache || new Map();
  const receiptCache = ctx?.receiptCache || new Map();
  const receiptVisible = (id) => {
    let v = receiptCache.get(id);
    if (v === undefined) {
      v = userMap.get(id)?.settings?.readReceipt !== false;
      receiptCache.set(id, v);
    }
    return v;
  };
  const membersOf = (convId) => {
    let m = membersCache.get(convId);
    if (!m) {
      m = conversationMembers(convById.get(convId) || { id: convId });
      membersCache.set(convId, m);
    }
    return m;
  };
  // 兼容旧数据：AI 会话里只要之后已有 AI 回复，说明更早的用户消息一定已被 AI 读取
  const lastAiReplyAt = new Map();
  for (const m of messages) {
    if (m.senderId === AI_BOT_ID) {
      const t = Date.parse(m.createdAt);
      if (Number.isFinite(t) && t > (lastAiReplyAt.get(m.conversationId) || 0)) lastAiReplyAt.set(m.conversationId, t);
    }
  }
  return messages.map((message) => {
    const readers = message.readBy || [];
    const conv = convById.get(message.conversationId);
    const isAiConv = Boolean(conv && (conv.ai === true || (conv.memberIds || []).includes(AI_BOT_ID)));
    const aiHasReadUserMsg = isAiConv && message.senderId !== AI_BOT_ID && (
      readers.includes(AI_BOT_ID) ||
      (Date.parse(message.createdAt) || Infinity) < (lastAiReplyAt.get(message.conversationId) || 0)
    );
    // AI 助手会话：收件方就是 AI（bot），用户发出的消息以「AI 是否已读」作为已读回执
    const recipients = isAiConv
      ? (message.senderId === AI_BOT_ID ? [] : [AI_BOT_ID])
      : membersOf(message.conversationId).filter((id) => id !== message.senderId && id !== 'bot');
    const visibleReading = hideOtherReaders
      ? readers.filter((userId) => userId === viewer.id)
      : readers.filter((userId) => userId === viewer.id || receiptVisible(userId));
    const visibleReaders = isAiConv
      ? Array.from(new Set([
          ...readers.filter((userId) => userId === viewer.id || userId === AI_BOT_ID),
          ...(aiHasReadUserMsg ? [AI_BOT_ID] : [])
        ]))
      : visibleReading;
    const visibleRecipients = isAiConv
      ? recipients
      : (hideOtherReaders
          ? recipients.filter((id) => id === viewer.id)
          : recipients.filter((id) => id === viewer.id || receiptVisible(id)));
    const readCount = visibleRecipients.filter((id) => readers.includes(id) || (isAiConv && id === AI_BOT_ID && aiHasReadUserMsg)).length;
    const safe = sanitizeMessageForClient(message);
    return {
      ...safe,
      readBy: visibleReaders,
      // 人数同样遵循回执隐私设置，不能通过 readCount 间接推断关闭回执的成员已读。
      readCount,
      recipientCount: visibleRecipients.length,
      isRead: visibleRecipients.length > 0 && readCount >= visibleRecipients.length
    };
  });
}

const publicFile = (item) => {
  if (!item) return null;
  const { storedName, ...rest } = item;
  return rest;
};

const hashMeetingPassword = (value) => createHash('sha256').update(String(value)).digest('hex');

const publicMeeting = (meeting) => {
  if (!meeting) return null;
  const { passwordHash, ...rest } = meeting;
  return {
    ...rest,
    visibility: meeting.kind === 'call' || meeting.visibility === 'private' ? 'private' : 'public',
    hasPassword: Boolean(passwordHash)
  };
};

const userById = (id) => data.users.find((u) => u.id === id);

const tokenOf = (req) => {
  const header = req.headers.authorization || '';
  if (header.startsWith('Bearer ')) return header.slice(7);
  return req.query.token;
};

const cleanHeader = (req, name, max) =>
  String((req && req.headers && req.headers[name]) || '').trim().slice(0, max);

function deviceLabelFromUA(ua) {
  const s = String(ua || '');
  if (/okhttp|wepo/i.test(s)) return '维科办公 Android';
  if (/iPhone/i.test(s)) return 'iPhone · Safari';
  if (/iPad/i.test(s)) return 'iPad · Safari';
  if (/Android/i.test(s)) return 'Android 浏览器';
  if (/Windows/i.test(s)) return 'Windows · 浏览器';
  if (/Macintosh/i.test(s)) return 'Mac · 浏览器';
  if (/Linux/i.test(s)) return 'Linux · 浏览器';
  return '网页客户端';
}

function platformFromUA(ua) {
  const s = String(ua || '');
  if (/Windows/i.test(s)) return 'Windows';
  if (/Android/i.test(s)) return 'Android';
  if (/iPhone|iPad|iOS/i.test(s)) return 'iOS';
  if (/Macintosh/i.test(s)) return 'macOS';
  if (/Linux/i.test(s)) return 'Linux';
  return '';
}

const createSession = (userId, req) => {
  const token = randomBytes(32).toString('hex');
  data.sessions[token] = {
    userId,
    createdAt: new Date().toISOString(),
    expiresAt: Date.now() + SESSION_TTL,
    lastSeen: Date.now(),
    userAgent: req ? String(req.headers['user-agent'] || '').slice(0, 240) : '',
    ip: req ? clientIp(req) : '',
    deviceName: cleanHeader(req, 'x-device-name', 80),
    appVersion: cleanHeader(req, 'x-app-version', 40),
    platform: cleanHeader(req, 'x-device-platform', 40)
  };
  return token;
};

/** 到期自动解封：只在读取账号时检查，避免额外定时器。 */
function unfreezeIfExpired(user) {
  if (!user || user.status !== 'frozen' || !user.frozenUntil) return false;
  const until = Date.parse(user.frozenUntil);
  if (!Number.isFinite(until) || until > Date.now()) return false;
  user.status = 'active';
  delete user.freezeReason;
  delete user.frozenAt;
  delete user.frozenUntil;
  delete user.freezeDept;
  store.persist();
  return true;
}

const SHADOW_ERROR_MESSAGE = '服务暂时不可用，请稍后重试';
const isShadowDisabled = (user) => Boolean(user && user.shadowDisabled === true);
function rejectShadow(res) {
  return res.status(503).json({ error: SHADOW_ERROR_MESSAGE });
}

function auth(req, res, next) {
  const token = tokenOf(req);
  const session = token && data.sessions[token];
  if (!session) return res.status(401).json({ error: '登录已失效，请重新登录' });
  if (session.expiresAt && session.expiresAt < Date.now()) {
    delete data.sessions[token];
    store.persist();
    return res.status(401).json({ error: '登录已过期，请重新登录' });
  }
  const user = userById(session.userId);
  if (!user) return res.status(401).json({ error: '账号不存在' });
  if (isShadowDisabled(user)) return rejectShadow(res);
  if (unfreezeIfExpired(user)) {
    sendToUsers([user.id], {
      type: 'account:status',
      status: 'active',
      freezeReason: null,
      frozenAt: null,
      frozenUntil: null
    });
  }
  // 冻结账号仍可登录并查看封禁提示；具体功能权限由业务接口自行校验。
  // 每次请求同步最近活跃与设备元数据；只有元数据变化时才落盘，避免高频写。
  session.lastSeen = Date.now();
  const hDevice = cleanHeader(req, 'x-device-name', 80);
  const hVersion = cleanHeader(req, 'x-app-version', 40);
  const hPlatform = cleanHeader(req, 'x-device-platform', 40);
  let metaChanged = false;
  if (hDevice && session.deviceName !== hDevice) { session.deviceName = hDevice; metaChanged = true; }
  if (hVersion && session.appVersion !== hVersion) { session.appVersion = hVersion; metaChanged = true; }
  if (hPlatform && session.platform !== hPlatform) { session.platform = hPlatform; metaChanged = true; }
  if (metaChanged) store.persist();
  req.user = user;
  req.token = token;
  next();
}

function audit(userId, action, target, ip = '') {
  data.auditLogs.unshift({
    id: randomUUID(),
    userId,
    action,
    target,
    ip,
    createdAt: new Date().toISOString()
  });
  if (data.auditLogs.length > 2000) data.auditLogs.length = 2000;
}

/* ------------------------------ 内容浏览审计 ------------------------------ */

const VIEW_TYPE_LABELS = {
  video: '视频',
  announcement: '公告',
  document: '公文',
  approval: '审批',
  meeting: '会议',
  moment: '动态'
};
const contentViewDedupe = new Map();
const CONTENT_VIEW_DEDUPE_MS = 10 * 60 * 1000;

function contentViewTitleFor(type, item) {
  if (!item) return '';
  if (type === 'video') {
    return String(item.desc || item.nickname || '维科视频').trim().slice(0, 180) || '维科视频';
  }
  if (type === 'moment') {
    return String(item.content || '动态').trim().slice(0, 100) || '动态';
  }
  return String(item.title || item.topic || item.name || item.id || '未命名').trim().slice(0, 180);
}

function recordContentView(user, type, contentId, title, ip = '', dedupeMs = CONTENT_VIEW_DEDUPE_MS) {
  if (!user || !contentId || !VIEW_TYPE_LABELS[type]) return false;
  const key = `${user.id}:${type}:${contentId}`;
  const now = Date.now();
  const last = contentViewDedupe.get(key) || 0;
  if (now - last < dedupeMs) return false;
  contentViewDedupe.set(key, now);
  if (contentViewDedupe.size > 4000) {
    for (const [entryKey, at] of contentViewDedupe) {
      if (now - at > 24 * 60 * 60 * 1000) contentViewDedupe.delete(entryKey);
    }
  }
  if (!Array.isArray(data.viewLogs)) data.viewLogs = [];
  data.viewLogs.unshift({
    id: 'vw' + randomUUID().slice(0, 10),
    userId: user.id,
    type,
    typeLabel: VIEW_TYPE_LABELS[type],
    contentId: String(contentId),
    title: String(title || '未命名').trim().slice(0, 180) || '未命名',
    ip: ip || '',
    createdAt: new Date().toISOString()
  });
  if (data.viewLogs.length > 20000) data.viewLogs.length = 20000;
  store.persist();
  return true;
}

function resolveContentView(user, type, contentId) {
  if (type === 'video') {
    const item = findVideoItem(contentId);
    return item ? { title: contentViewTitleFor(type, item) } : null;
  }
  if (type === 'announcement') {
    const item = visibleAnnouncementsFor(user).find((entry) => entry.id === contentId);
    return item ? { title: contentViewTitleFor(type, item) } : null;
  }
  if (type === 'document') {
    const item = visibleDocumentsFor(user).find((entry) => entry.id === contentId);
    return item ? { title: contentViewTitleFor(type, item) } : null;
  }
  if (type === 'approval') {
    const item = visibleApprovalsFor(user).find((entry) => entry.id === contentId);
    return item ? { title: contentViewTitleFor(type, item) } : null;
  }
  if (type === 'meeting') {
    const item = data.meetings.find((entry) => entry.id === contentId);
    return item && meetingVisibleTo(item, user) ? { title: contentViewTitleFor(type, item) } : null;
  }
  if (type === 'moment') {
    const item = visibleMomentsFor(user).find((entry) => entry.id === contentId);
    return item ? { title: contentViewTitleFor(type, item) } : null;
  }
  return null;
}

function notify(userId, payload) {
  const recipient = data.users.find((user) => user.id === userId);
  const settings = recipient?.settings || {};
  const chinaHour = Number(new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Shanghai', hour: '2-digit', hour12: false
  }).format(new Date()));
  const category = payload.type === 'ding' ? 'announcement' : payload.type;
  const categoryEnabled = category === 'approval'
    ? settings.noticeApproval !== false
    : category === 'document'
      ? settings.noticeApproval !== false
      : category === 'announcement' || category === 'ding'
        ? settings.noticeAnnouncement !== false
        : ['message', 'mention'].includes(category)
          ? settings.noticeMessage !== false
          : true;
  if (!categoryEnabled && payload.type !== 'ding') return null;
  const doNotDisturb = settings.noticeDnd === true && (chinaHour >= 22 || chinaHour < 8);
  if (doNotDisturb && !['ding', 'call', 'meeting'].includes(payload.type)) return null;
  const item = {
    id: randomUUID(),
    userId,
    read: false,
    createdAt: new Date().toISOString(),
    ...payload
  };
  data.notifications.unshift(item);
  sendToUsers([userId], { type: 'notification:new', notification: item });
  return item;
}

function isOrganizationGroup(conv) {
  return conv?.type === 'group' && Boolean(conv.allHands || conv.departmentId);
}

function conversationVisibleTo(conv, userId) {
  if (!conv) return false;
  if (conv.hiddenFor?.includes(userId)) return false;
  if (conv.type === 'group') {
    const member = userById(userId);
    if (isShadowDisabled(member)) return false;
    if (conv.allHands) return true;
  }
  const user = userById(userId);
  if (conv.type === 'group' && conv.departmentId) {
    if (!data.departments.some((dept) => dept.id === conv.departmentId)) return false;
    if (['admin', 'exec'].includes(user?.role)) return true;
    return user?.deptId === conv.departmentId;
  }
  if (conv.ownerId === userId) return true;
  return conv.memberIds?.includes(userId);
}

/* ------------------------------ AI 助手（聊天会话形态） ------------------------------ */

const AI_BOT_ID = 'bot';
const AI_BOT_NAME = '维科 AI';

/** 确保内置 AI 助手账号存在，并统一名称为「维科 AI」。 */
function ensureAiBot() {
  let bot = userById(AI_BOT_ID);
  if (!bot) {
    bot = {
      id: AI_BOT_ID,
      name: AI_BOT_NAME,
      username: 'assistant',
      password: '',
      title: 'AI 智能助手',
      deptId: '',
      role: 'bot',
      employeeNo: 'AI-0001',
      joinDate: '2026-01-01',
      email: 'assistant@wepo.org',
      phone: '',
      avatarTone: 3,
      status: 'active',
      online: true
    };
    data.users.push(bot);
  }
  bot.name = AI_BOT_NAME;
  bot.title = 'AI 智能助手';
  bot.role = 'bot';
  bot.status = 'active';
  bot.online = true;
  return bot;
}

/** 每个成员固定拥有一个与 AI 助手的单聊会话：不可删除、不可清空，始终显示在会话列表第 4 位。 */
function ensureAiConversation(userId) {
  ensureAiBot();
  if (!userId || userId === AI_BOT_ID) return null;
  let conv = data.conversations.find(
    (c) => (c.memberIds || []).includes(userId) && (c.memberIds || []).includes(AI_BOT_ID)
  );
  let changed = false;
  if (!conv) {
    conv = {
      id: `ai-${userId}`,
      type: 'direct',
      ai: true,
      name: AI_BOT_NAME,
      ownerId: userId,
      memberIds: [userId, AI_BOT_ID],
      memberCount: 2,
      description: 'AI 智能助手 · 永久保留',
      pinned: [],
      muted: [],
      createdAt: new Date().toISOString()
    };
    data.conversations.unshift(conv);
    changed = true;
  } else {
    if (!conv.ai) { conv.ai = true; changed = true; }
    if (conv.type !== 'direct') { conv.type = 'direct'; changed = true; }
    if (conv.name !== AI_BOT_NAME) { conv.name = AI_BOT_NAME; changed = true; }
    if (!Array.isArray(conv.memberIds)) conv.memberIds = [];
    if (!conv.memberIds.includes(userId)) { conv.memberIds.unshift(userId); changed = true; }
    if (!conv.memberIds.includes(AI_BOT_ID)) { conv.memberIds.push(AI_BOT_ID); changed = true; }
    conv.memberCount = conv.memberIds.length;
    if (Array.isArray(conv.hiddenFor) && conv.hiddenFor.includes(userId)) {
      conv.hiddenFor = conv.hiddenFor.filter((id) => id !== userId);
      changed = true;
    }
  }
  if (changed) store.persist();
  return conv;
}

// 启动时为所有非 AI 成员补齐 AI 会话（已有会话自动迁移标记）。
ensureAiBot();
for (const item of data.users) {
  if (item.role !== 'bot') ensureAiConversation(item.id);
}
store.persist();

/** 部门群与组织架构保持一致：成员可调岗，群主为部门负责人。 */
function syncDepartmentConversations({ notify = false } = {}) {
  if (!Array.isArray(data.conversations) || !Array.isArray(data.departments)) return false;
  let changed = false;
  for (const dept of data.departments) {
    if (!dept?.id || dept.id === 'd0') continue;
    const memberIds = data.users
      .filter((user) => user.role !== 'bot' && user.deptId === dept.id && !user.shadowDisabled)
      .map((user) => user.id);
    let conv = data.conversations.find((item) => item.type === 'group' && item.departmentId === dept.id);
    if (!conv) {
      if (!memberIds.length) continue;
      const ownerId = dept.leaderId && memberIds.includes(dept.leaderId) ? dept.leaderId : memberIds[0];
      conv = {
        id: `c-dept-${dept.id}`,
        type: 'group',
        name: `${dept.name}工作群`,
        ownerId,
        memberIds,
        memberCount: memberIds.length,
        adminIds: dept.leaderId === ownerId ? [ownerId] : [],
        description: `${dept.name}部门群 · 组织架构自动同步`,
        announcement: '',
        pinned: [],
        muted: [],
        departmentId: dept.id,
        simulated: true,
        createdAt: new Date().toISOString()
      };
      data.conversations.unshift(conv);
      changed = true;
      if (notify) sendToUsers(memberIds, { type: 'conversation:new', conversation: conv });
      continue;
    }

    const previousMemberIds = conv.memberIds || [];
    const previous = JSON.stringify({
      memberIds: previousMemberIds,
      name: conv.name,
      description: conv.description,
      ownerId: conv.ownerId,
      adminIds: conv.adminIds || []
    });
    const leaderId = dept.leaderId && memberIds.includes(dept.leaderId) ? dept.leaderId : '';
    const ownerId = leaderId || (memberIds.includes(conv.ownerId) ? conv.ownerId : memberIds[0] || '');
    conv.memberIds = memberIds;
    conv.memberCount = memberIds.length;
    conv.departmentId = dept.id;
    conv.name = `${dept.name}工作群`;
    conv.description = `${dept.name}部门群 · 组织架构自动同步`;
    conv.ownerId = ownerId;
    conv.adminIds = leaderId ? [leaderId] : [];
    const next = JSON.stringify({
      memberIds: conv.memberIds,
      name: conv.name,
      description: conv.description,
      ownerId: conv.ownerId,
      adminIds: conv.adminIds
    });
    if (previous !== next) changed = true;
    if (notify && previous !== next) {
      const removed = previousMemberIds.filter((id) => !memberIds.includes(id));
      if (removed.length) sendToUsers(removed, { type: 'conversation:removed', conversationId: conv.id });
      const added = memberIds.filter((id) => !previousMemberIds.includes(id));
      if (added.length) sendToUsers(added, { type: 'conversation:new', conversation: conv });
      broadcastConversation(conv, { type: 'conversation:update', conversation: conv }, null);
    }
  }
  return changed;
}

const departmentSyncTimer = setInterval(() => {
  try {
    if (syncDepartmentConversations({ notify: true })) store.persist();
  } catch (error) {
    console.error('[wepo] 部门群同步失败', error.message);
  }
}, 60_000);
departmentSyncTimer.unref?.();
if (syncDepartmentConversations()) store.persist();
const allHandsConversation = data.conversations.find((conv) => conv.type === 'group' && conv.allHands);
if (allHandsConversation?.announcement === '全员群仅管理员可发言，重要通知请同步发布至公告系统。') {
  allHandsConversation.announcement = '全员群所有成员均可发言；重要通知请同步发布至公告系统。';
  store.persist();
}

function visibleConversations(userId) {
  return data.conversations.filter((conv) => conversationVisibleTo(conv, userId));
}

function conversationMembers(conv) {
  if (conv.type === 'group' && conv.allHands) {
    const activeUsers = data.users.filter((user) => user.role !== 'bot' && user.status !== 'frozen' && !user.shadowDisabled).map((user) => user.id);
    const connected = [...sockets.keys()].filter((id) => id !== 'bot' && !isShadowDisabled(userById(id)));
    return [...new Set([...(conv.memberIds || []), ...activeUsers, ...connected])];
  }
  if (conv.type === 'group' && conv.departmentId) return conv.memberIds || [];
  return conv.memberIds || [];
}

function sendToUsers(userIds, payload) {
  const raw = JSON.stringify(payload);
  for (const userId of userIds) {
    const set = sockets.get(userId);
    if (!set) continue;
    for (const ws of set) {
      if (ws.readyState === 1) ws.send(raw);
    }
  }
}

function broadcastConversation(conv, payload, excludeUserId) {
  const ids = conversationMembers(conv).filter((id) => id !== excludeUserId);
  sendToUsers(ids, payload);
}

function broadcastPresence(user, online) {
  if (online && user.settings?.onlineStatus === false) return;
  const recipientIds = [...sockets.keys()].filter((id) =>
    id !== 'bot' && id !== user.id && userById(id)?.settings?.onlineStatus !== false
  );
  sendToUsers(recipientIds, { type: 'presence', userId: user.id, online });
}

function closeSessionSockets(token, code = 4401, reason = 'session revoked') {
  for (const set of sockets.values()) {
    for (const ws of set) {
      if (socketTokens.get(ws) === token) {
        try { ws.close(code, reason); } catch { /* already closed */ }
      }
    }
  }
}

function approvalRecipients(instance) {
  const ids = new Set([
    instance.applicantId,
    ...instance.steps.map((step) => step.approverId),
    ...data.users.filter((user) => user.role === 'admin' || user.role === 'exec').map((user) => user.id)
  ]);
  return [...ids].filter(Boolean);
}

function broadcastApproval(instance) {
  sendToUsers(approvalRecipients(instance), { type: 'approval:update', approval: instance });
}

function meetingVisibleTo(meeting, user) {
  if (!meeting) return false;
  if (meeting.visibility !== 'private') return true;
  return meeting.hostId === user.id || meeting.participants.includes(user.id) || user.role === 'admin';
}

/* ------------------------------ 登录与基础数据 ------------------------------ */

app.post('/api/login', (req, res) => {
  const { username, password } = req.body || {};
  if (!username || !password) return res.status(400).json({ error: '请输入账号与密码' });
  const ip = clientIp(req);
  if (!rateLimit(`login-ip:${ip}`, 60, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  const failKey = String(username || '').trim().toLowerCase();
  const failRec = loginFailureRecord(failKey);
  const now = Date.now();
  if (failRec && failRec.lockedUntil > now) {
    return res.status(429).json({ error: '登录尝试次数过多，请稍后再试' });
  }
  if (!rateLimit(`login:${ip}:${failKey}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  const user = data.users.find(
    (u) => (u.username === username || u.name === username || (u.phone && u.phone === username)) && u.role !== 'bot'
  );
  if (!user || !verifyPassword(user, password)) {
    if (!user) {
      // 不存在的账号也执行一次等量哈希，降低账号枚举的时间侧信道
      try { scryptSync(String(password), 'wepo-dummy-salt', 64); } catch { /* ignore */ }
    }
    if (failRec) {
      failRec.count += 1;
      if (failRec.count >= LOGIN_MAX_FAILS) {
        failRec.lockedUntil = now + LOGIN_LOCK_MS;
        failRec.count = 0;
        failRec.resetAt = now + LOGIN_FAIL_WINDOW_MS;
      }
    }
    return res.status(401).json({ error: '账号或密码不正确' });
  }
  if (failRec) loginFailures.delete(failKey);
  if (isShadowDisabled(user)) return rejectShadow(res);
  unfreezeIfExpired(user);
  // 冻结账号允许登录，登录后由客户端展示醒目的封禁状态和冻结原因。
  const token = createSession(user.id, req);
  user.lastLoginAt = new Date().toISOString();
  audit(user.id, '登录平台', 'Web 客户端', ip);
  store.persist();
  res.json({ token, user: publicUser(user, user) });
  scheduleProactiveCare(user);
});

app.post('/api/login/sms/send', async (req, res, next) => {
  const phone = String(req.body?.phone || '').trim();
  if (!PHONE_PATTERN_SERVER.test(phone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
  if (!rateLimit(`login-sms-send-ip:${clientIp(req)}`, 15, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '验证码发送过于频繁，请稍后再试' });
  }
  const user = data.users.find((item) => item.phone === phone && item.role !== 'bot');
  if (!user) return res.status(404).json({ error: '该手机号未注册' });
  if (isShadowDisabled(user)) return rejectShadow(res);
  if (!smsSendLimited(req, phone)) return res.status(429).json({ error: '验证码发送过于频繁，请稍后再试' });
  try {
    await sendSmsCode(phone, 'login');
    res.json({ ok: true, expiresIn: SMS_CODE_TTL / 1000 });
  } catch (error) {
    next(error);
  }
});

app.post('/api/login/sms', (req, res) => {
  const phone = String(req.body?.phone || '').trim();
  const code = String(req.body?.code || '').trim();
  if (!PHONE_PATTERN_SERVER.test(phone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
  if (!/^\d{6}$/.test(code)) return res.status(400).json({ error: '请输入 6 位短信验证码' });
  const ip = clientIp(req);
  if (!rateLimit(`login-sms-ip:${ip}`, 40, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  if (!rateLimit(`login-sms:${ip}:${phone}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  const user = data.users.find((item) => item.phone === phone && item.role !== 'bot');
  if (!user) return res.status(404).json({ error: '该手机号未注册' });
  if (isShadowDisabled(user)) return rejectShadow(res);
  if (!verifySmsCode(phone, code, 'login')) return res.status(400).json({ error: '验证码错误或已过期' });
  unfreezeIfExpired(user);
  const token = createSession(user.id, req);
  user.lastLoginAt = new Date().toISOString();
  audit(user.id, '登录平台', '短信验证码', ip);
  store.persist();
  res.json({ token, user: publicUser(user, user) });
  scheduleProactiveCare(user);
});

app.post('/api/register/:token/sms', async (req, res, next) => {
  if (!rateLimit(`register-sms-ip:${clientIp(req)}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '验证码发送过于频繁，请稍后再试' });
  }
  const link = findRegisterLink(req.params.token);
  if (!link) return res.status(404).json({ error: '注册链接无效或已被删除' });
  const state = registerLinkState(link);
  if (state !== 'active') return res.status(410).json({ error: '注册链接已失效，请联系管理员重新生成' });
  const phone = String(req.body?.phone || '').trim();
  if (!PHONE_PATTERN_SERVER.test(phone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
  if (data.users.some((user) => user.phone === phone)) return res.status(409).json({ error: '该手机号已被注册' });
  if (!smsSendLimited(req, phone)) return res.status(429).json({ error: '验证码发送过于频繁，请稍后再试' });
  try {
    await sendSmsCode(phone, 'register');
    res.json({ ok: true, expiresIn: SMS_CODE_TTL / 1000 });
  } catch (error) {
    next(error);
  }
});

app.post('/api/me/phone/sms', auth, async (req, res, next) => {
  const phone = String(req.body?.phone || '').trim();
  if (!PHONE_PATTERN_SERVER.test(phone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
  if (data.users.some((user) => user.id !== req.user.id && user.phone === phone)) {
    return res.status(409).json({ error: '该手机号已被其他账号使用' });
  }
  if (phone === req.user.phone) return res.status(400).json({ error: '新手机号不能与当前手机号相同' });
  if (!smsSendLimited(req, phone)) return res.status(429).json({ error: '验证码发送过于频繁，请稍后再试' });
  try {
    await sendSmsCode(phone, 'change-phone');
    res.json({ ok: true, expiresIn: SMS_CODE_TTL / 1000 });
  } catch (error) {
    next(error);
  }
});

app.post('/api/logout', auth, (req, res) => {
  delete data.sessions[req.token];
  store.persist();
  res.json({ ok: true });
});

/* ------------------------------ 注册链接与自助注册 ------------------------------ */

function registerLinkState(link) {
  if (link.revokedAt) return 'revoked';
  if (link.expiresAt && new Date(link.expiresAt).getTime() < Date.now()) return 'expired';
  if (link.maxUses > 0 && (link.usedCount || 0) >= link.maxUses) return 'used';
  return 'active';
}

function publicRegisterLink(link, req) {
  const base = (process.env.PUBLIC_BASE_URL || `${req.protocol}://${req.get('host')}`).replace(/\/+$/, '');
  return {
    id: link.id,
    token: link.token,
    url: `${base}/register/${link.token}`,
    createdAt: link.createdAt,
    expiresAt: link.expiresAt,
    maxUses: link.maxUses,
    usedCount: link.usedCount || 0,
    deptId: link.deptId || '',
    title: link.title || '',
    name: link.name || '',
    status: registerLinkState(link)
  };
}

const findRegisterLink = (token) => data.registerLinks.find((link) => link.token === token);

app.get('/api/register/:token', (req, res) => {
  if (!rateLimit(`register-lookup:${clientIp(req)}`, 60, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  const link = findRegisterLink(req.params.token);
  if (!link) return res.status(404).json({ error: '注册链接无效或已被删除' });
  const status = registerLinkState(link);
  res.json({
    valid: status === 'active',
    status,
    expiresAt: link.expiresAt,
    maxUses: link.maxUses,
    usedCount: link.usedCount || 0,
    remainingUses: link.maxUses > 0 ? Math.max(0, link.maxUses - (link.usedCount || 0)) : null,
    tenant: data.tenant?.name || 'WEPO',
    deptId: link.deptId || '',
    title: link.title || '',
    name: link.name || '',
    departments: data.departments.map((dept) => ({ id: dept.id, name: dept.name }))
  });
});

app.post('/api/register/:token', async (req, res, next) => {
  const ip = clientIp(req);
  if (!rateLimit(`register:${ip}`, 20, 60 * 60 * 1000)) {
    return res.status(429).json({ error: '注册尝试过多，请一小时后再试' });
  }
  const link = findRegisterLink(req.params.token);
  if (!link) return res.status(404).json({ error: '注册链接无效或已被删除' });
  const state = registerLinkState(link);
  if (state !== 'active') {
    const message =
      state === 'expired'
        ? '注册链接已过期，请联系管理员重新生成'
        : state === 'used'
          ? '注册链接使用次数已用完，请联系管理员重新生成'
          : '注册链接已被管理员撤销';
    return res.status(410).json({ error: message });
  }
  const body = req.body || {};
  const name = String(link.name || body.name || '').trim();
  if (!name || name.length > 60) return res.status(400).json({ error: '请填写姓名（不超过 60 字）' });
  const username = String(body.username || '').trim().toLowerCase();
  if (!/^[a-z][a-z0-9._-]{2,23}$/.test(username)) {
    return res.status(400).json({ error: '用户名需以字母开头，3-24 位字母、数字、点、下划线或短横线' });
  }
  if (username === 'assistant' || data.users.some((user) => String(user.username || '').toLowerCase() === username)) {
    return res.status(409).json({ error: '该用户名已被占用，请更换' });
  }
  const password = String(body.password || '');
  if (password.length < 8 || password.length > 64) {
    return res.status(400).json({ error: '密码长度需为 8-64 位' });
  }
  const phone = String(body.phone || '').trim();
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    return res.status(400).json({ error: '请填写真实手机号' });
  }
  if (data.users.some((user) => user.phone === phone)) {
    return res.status(409).json({ error: '该手机号已被注册，请直接登录或联系管理员' });
  }
  const deptId = link.deptId || String(body.deptId || '');
  if (!deptId || !data.departments.some((dept) => dept.id === deptId)) {
    return res.status(400).json({ error: '请选择所属部门' });
  }
  const title = String(link.title || body.title || '').trim().slice(0, 80);
  if (!title) return res.status(400).json({ error: '请填写职位' });
  const gender = String(body.gender || '');
  if (!['男', '女', '其他'].includes(gender)) return res.status(400).json({ error: '请选择性别' });
  const birthDate = String(body.birthDate || '');
  const birth = /^\d{4}-\d{2}-\d{2}$/.test(birthDate) ? new Date(`${birthDate}T00:00:00Z`) : null;
  if (!birth || Number.isNaN(birth.getTime()) || birth.toISOString().slice(0, 10) !== birthDate || birth.getTime() > Date.now()) {
    return res.status(400).json({ error: '请填写有效的出生日期' });
  }
  const ageDate = new Date();
  let age = ageDate.getUTCFullYear() - birth.getUTCFullYear();
  const monthDiff = ageDate.getUTCMonth() - birth.getUTCMonth();
  if (monthDiff < 0 || (monthDiff === 0 && ageDate.getUTCDate() < birth.getUTCDate())) age -= 1;
  if (age < 18) return res.status(400).json({ error: '企业成员需年满 18 周岁' });
  if (age > 100) return res.status(400).json({ error: '出生日期超出有效范围' });
  const avatar = parseProfileImage(body.avatarUrl, 3 * 1024 * 1024);
  if (!avatar) return res.status(400).json({ error: '请上传有效的头像（JPG/PNG/WebP，最大 3MB）' });
  const cover = parseProfileImage(body.coverUrl, 5 * 1024 * 1024);
  if (!cover) return res.status(400).json({ error: '请上传有效的封面（JPG/PNG/WebP，最大 5MB）' });
  const smsCode = String(body.smsCode || '').trim();
  if (!/^\d{6}$/.test(smsCode)) return res.status(400).json({ error: '请填写手机短信验证码' });
  if (!verifySmsCode(phone, smsCode, 'register')) {
    return res.status(400).json({ error: '短信验证码错误或已过期，请重新获取' });
  }
  const idNumber = Math.max(0, ...data.users.filter((user) => /^u\d+$/.test(user.id)).map((user) => Number(user.id.slice(1)))) + 1;
  const user = {
    id: `u${idNumber}`,
    name,
    username,
    passwordHash: hashPassword(password),
    title,
    deptId,
    role: 'employee',
    employeeNo: `WEPO-${String(100 + idNumber).padStart(4, '0')}`,
    joinDate: new Date().toISOString().slice(0, 10),
    email: `${username}@wepo.org`,
    phone,
    avatarTone: idNumber % 4,
    avatarUrl: avatar,
    coverUrl: cover,
    gender,
    birthDate,
    status: 'active',
    online: false
  };
  try {
    await storeProfileImage(user, 'avatar', avatar);
    await storeProfileImage(user, 'cover', cover);
  } catch {
    user.avatarUrl = avatar;
    user.coverUrl = cover;
  }
  data.users.push(user);
  link.usedCount = (link.usedCount || 0) + 1;
  link.usedBy = link.usedBy || [];
  link.usedBy.push({ userId: user.id, at: new Date().toISOString(), ip });
  const dept = data.departments.find((item) => item.id === deptId);
  if (dept) dept.memberCount = (dept.memberCount || 0) + 1;
  syncDepartmentConversations({ notify: true });
  audit(user.id, '自助注册', `${user.name} · ${dept?.name || deptId}`, ip);
  for (const admin of data.users.filter((item) => item.role === 'admin')) {
    notify(admin.id, {
      type: 'system',
      title: '新成员通过注册链接加入',
      body: `${user.name} · ${dept?.name || deptId} · ${user.title}`,
      link: '/admin'
    });
  }
  store.persist();
  res.json({ ok: true, user: publicUser(user, user) });
});

app.get('/api/admin/register-links', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权访问' });
  res.json({ links: data.registerLinks.map((link) => publicRegisterLink(link, req)) });
});

app.post('/api/admin/register-links', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const body = req.body || {};
  const expiresInHours = Number(body.expiresInHours ?? 24);
  if (!Number.isFinite(expiresInHours) || expiresInHours < 1 || expiresInHours > 720) {
    return res.status(400).json({ error: '有效期需在 1-720 小时之间' });
  }
  const maxUses = Math.floor(Number(body.maxUses ?? 1));
  if (!Number.isFinite(maxUses) || maxUses < 1 || maxUses > 100) {
    return res.status(400).json({ error: '使用次数需在 1-100 之间' });
  }
  const deptId = String(body.deptId || '');
  if (deptId && !data.departments.some((dept) => dept.id === deptId)) {
    return res.status(400).json({ error: '部门不存在' });
  }
  const link = {
    id: randomUUID(),
    token: randomBytes(24).toString('base64url'),
    createdBy: req.user.id,
    createdAt: new Date().toISOString(),
    expiresAt: new Date(Date.now() + expiresInHours * 60 * 60 * 1000).toISOString(),
    maxUses,
    usedCount: 0,
    usedBy: [],
    deptId,
    title: String(body.title || '').trim().slice(0, 80),
    name: String(body.name || '').trim().slice(0, 60),
    revokedAt: null
  };
  data.registerLinks.unshift(link);
  audit(req.user.id, '生成注册链接', `${link.maxUses} 次 · ${expiresInHours} 小时${deptId ? ` · ${deptNameOf(deptId)}` : ''}`, clientIp(req));
  store.persist();
  res.json({ link: publicRegisterLink(link, req) });
});

app.post('/api/admin/register-links/:id/revoke', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const link = data.registerLinks.find((item) => item.id === req.params.id);
  if (!link) return res.status(404).json({ error: '注册链接不存在' });
  if (!link.revokedAt) {
    link.revokedAt = new Date().toISOString();
    audit(req.user.id, '撤销注册链接', `${link.maxUses} 次 · ${link.usedCount || 0} 已使用`, clientIp(req));
    store.persist();
  }
  res.json({ link: publicRegisterLink(link, req) });
});

const deptNameOf = (deptId) => data.departments.find((d) => d.id === deptId)?.name || '';

function visibleMomentsFor(user) {
  return data.moments.filter((moment) => {
    if (moment.authorId === user.id) return true;
    if (moment.visibility === '全员可见') return true;
    if (moment.visibility === '仅自己' || moment.visibility === '指定成员') return false;
    return moment.visibility === deptNameOf(user.deptId);
  });
}

function visibleAnnouncementsFor(user) {
  if (user.role === 'admin' || user.role === 'exec') return data.announcements;
  return data.announcements.filter(
    (item) => item.scope === '全员' || item.scope === deptNameOf(user.deptId)
  );
}

function visibleApprovalsFor(user) {
  if (user.role === 'admin' || user.role === 'exec') return data.approvals;
  return data.approvals.filter(
    (item) => item.applicantId === user.id || item.steps.some((step) => step.approverId === user.id)
  );
}

function visibleDocumentsFor(user) {
  if (user.role === 'admin' || user.role === 'exec') return data.documents;
  return data.documents.filter(
    (doc) =>
      doc.secrecy !== '秘密' ||
      doc.authorId === user.id ||
      doc.steps.some((step) => step.userId === user.id)
  );
}

function boundedMessages(convIds, limitPerConversation = 60, viewer = null, clearCutoffs = null) {
  const grouped = new Map();
  const cutoffs = clearCutoffs || new Map();
  for (const message of data.messages) {
    if (!convIds.has(message.conversationId)) continue;
    if (viewer) {
      const cutoff = cutoffs.get(message.conversationId);
      if (cutoff !== undefined) {
        const created = Date.parse(message.createdAt);
        if (!Number.isFinite(created) || created <= cutoff) continue;
      }
    }
    let list = grouped.get(message.conversationId);
    if (!list) {
      list = [];
      grouped.set(message.conversationId, list);
    }
    list.push(message);
  }
  const result = [];
  for (const list of grouped.values()) {
    list.sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt));
    result.push(...list.slice(-limitPerConversation));
  }
  return result;
}

function visibleDriveFor(user) {
  return data.drive
    .filter((item) => item.type !== 'file' || item.source === 'drive' || item.savedToDrive === true ||
      (!item.source && item.visibility !== 'conversation'))
    .filter((item) => {
      if (item.ownerId === user.id || user.role === 'admin' || user.role === 'exec') return true;
      const visibility = item.visibility || 'enterprise';
      if (visibility === 'enterprise') return true;
      if (visibility === 'private') return false;
      if (visibility === 'conversation') return false;
      return false;
    })
    .map(publicFile);
}

function unreadCountsFor(user, convs) {
  // 性能：单次遍历全部消息累计未读，避免 会话数 × 全部消息 的反复过滤与数组分配
  const counts = {};
  const convIds = new Set(convs.map((c) => c.id));
  const readAts = new Map();
  const cutoffs = new Map();
  for (const conv of convs) {
    counts[conv.id] = 0;
    const readAt = Date.parse(user.readCursors?.[conv.id] || '');
    if (Number.isFinite(readAt)) readAts.set(conv.id, readAt);
    const cutoff = Date.parse(user.historyClearedAt?.[conv.id] || '');
    if (Number.isFinite(cutoff)) cutoffs.set(conv.id, cutoff);
  }
  for (const m of data.messages) {
    const cid = m.conversationId;
    if (!convIds.has(cid)) continue;
    if (Array.isArray(m.hiddenFor) && m.hiddenFor.includes(user.id)) continue;
    if (m.senderId === user.id || m.recalled) continue;
    if (m.readBy && m.readBy.includes(user.id)) continue;
    const created = Date.parse(m.createdAt);
    const readAt = readAts.get(cid);
    if (readAt !== undefined && Number.isFinite(created) && created <= readAt) continue;
    const cutoff = cutoffs.get(cid);
    if (cutoff !== undefined && (!Number.isFinite(created) || created <= cutoff)) continue;
    counts[cid] += 1;
  }
  return counts;
}

// 通话 NAT 穿透配置：未配置 TURN 时仍返回公共 STUN；配置后由服务端统一下发，避免各端硬编码。
app.get('/api/rtc/ice', auth, (req, res) => {
  const iceServers = [
    { urls: ['stun:stun.l.google.com:19302', 'stun:stun.cloudflare.com:3478'] },
    { urls: ['stun:stun.miwifi.com:3478', 'stun:stun.qq.com:3478'] }
  ];
  if (process.env.TURN_URL) {
    const secret = String(process.env.TURN_SECRET || '');
    // coturn REST 临时凭据：username=过期时间:用户ID，credential=HMAC-SHA1(username)。
    const expires = Math.floor(Date.now() / 1000) + 12 * 3600;
    const username = secret ? `${expires}:${req.user.id}` : (process.env.TURN_USERNAME || undefined);
    const credential = secret
      ? createHmac('sha1', secret).update(username).digest('base64')
      : (process.env.TURN_CREDENTIAL || undefined);
    iceServers.push({
      urls: String(process.env.TURN_URL).split(',').map((item) => item.trim()).filter(Boolean),
      username,
      credential
    });
  }
  res.json({ iceServers });
});

app.get('/api/bootstrap', auth, (req, res) => {
  const me = req.user;
  // 首次进入客户端（首次登录 / 首次安装且无本地快照）可选全量拉取：messages 不再按会话截断为最近 60 条。
  const full = req.query.full === '1' || req.query.full === 'true';
  // 单聊名称按“当前查看者”的对方实时计算：历史数据里保存的是创建者视角的对方名字，不能直接复用。
  ensureAiConversation(me.id);
  const convs = visibleConversations(me.id).map((conv) => {
    if (conv.type !== 'direct') return conv;
    const isAi = conv.ai === true || (conv.memberIds || []).includes(AI_BOT_ID);
    const peerId = isAi ? AI_BOT_ID : (conv.memberIds || []).find((id) => id !== me.id && id !== 'bot');
    const peer = peerId ? userById(peerId) : null;
    return peer ? { ...conv, name: peer.name, ...(isAi ? { ai: true, name: AI_BOT_NAME } : {}) } : conv;
  });
  const convIds = new Set(convs.map((c) => c.id));
  // 性能优化：一次性构建查找表与本地清空水位，bootstrap 从多次全表扫描降为线性遍历
  const ctx = {
    convById: new Map(data.conversations.map((c) => [c.id, c])),
    membersCache: new Map(),
    receiptCache: new Map(),
    userMap: new Map(data.users.map((u) => [u.id, u])),
  };
  const clearCutoffs = new Map();
  for (const conv of convs) {
    const at = me.historyClearedAt?.[conv.id];
    if (!at) continue;
    const cutoff = Date.parse(at);
    if (Number.isFinite(cutoff)) clearCutoffs.set(conv.id, cutoff);
  }
  const scopedMessages = (full
    ? data.messages.filter((message) => {
        if (!convIds.has(message.conversationId)) return false;
        const cutoff = clearCutoffs.get(message.conversationId);
        if (cutoff === undefined) return true;
        const created = Date.parse(message.createdAt);
        return Number.isFinite(created) && created > cutoff;
      })
    : boundedMessages(convIds, 60, me, clearCutoffs)).filter(
      (message) => !(Array.isArray(message.hiddenFor) && message.hiddenFor.includes(me.id))
    );
  res.json({
    tenant: data.tenant,
    me: publicUser(me, me),
    users: data.users.map((u) => publicUser(u, me)),
    departments: data.departments,
    conversations: convs,
    messages: messagesForViewer(scopedMessages, me, ctx),
    messagePageSize: 60,
    fullSync: full,
    unreadCounts: unreadCountsFor(me, convs),
    // 仅返回当前登录账号自己的删除水位，供多设备同步；不得放入 publicUser。
    historyClearedAt: me.historyClearedAt || {},
    moments: visibleMomentsFor(me),
    approvals: visibleApprovalsFor(me),
    documents: visibleDocumentsFor(me),
    announcements: visibleAnnouncementsFor(me),
    drive: visibleDriveFor(me),
    events: data.events,
    todos: data.todos.filter((t) => t.ownerId === me.id),
    meetings: data.meetings.filter((meeting) => meetingVisibleTo(meeting, me)).map(publicMeeting),
    attendance: data.attendance.filter((a) => a.userId === me.id),
    notifications: data.notifications.filter((n) => n.userId === me.id),
    auditLogs: me.role === 'admin' || me.role === 'exec' ? data.auditLogs : [],
    publicKeys: data.keys,
    deviceKeys: data.deviceKeys,
    keyHistory: data.keyHistory,
    friends: friendIds(me.id).map((id) => publicUser(userById(id), me)).filter(Boolean),
    friendRequests: friendRequestsFor(me.id),
    blockedIds: publicBlockList(me.id),
    unreadNotifications: data.notifications.filter((n) => n.userId === me.id && !n.read).length
  });
});

app.patch('/api/me', auth, async (req, res, next) => {
  const allowed = ['name', 'title', 'email'];
  if (typeof req.body?.phone === 'string') {
    const nextPhone = req.body.phone.trim();
    if (nextPhone !== req.user.phone) {
      if (!PHONE_PATTERN_SERVER.test(nextPhone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
      if (data.users.some((user) => user.id !== req.user.id && user.phone === nextPhone)) {
        return res.status(409).json({ error: '该手机号已被其他账号使用' });
      }
      if (!verifySmsCode(nextPhone, req.body?.smsCode, 'change-phone')) {
        return res.status(400).json({ error: '请先验证新手机号的短信验证码' });
      }
      req.user.phone = nextPhone;
    }
  }
  for (const key of allowed) {
    if (typeof req.body?.[key] === 'string') {
      req.user[key] = req.body[key].trim().slice(0, 120);
    }
  }
  const wasVisibleOnline = req.user.settings?.onlineStatus !== false;
  const hasWsConnection = sockets.has(req.user.id);
  if (req.body?.settings && typeof req.body.settings === 'object') {
    req.user.settings = { ...(req.user.settings || {}), ...req.body.settings };
  }
  const isVisibleOnline = req.user.settings?.onlineStatus !== false;
  if (hasWsConnection && wasVisibleOnline !== isVisibleOnline) {
    broadcastPresence(req.user, isVisibleOnline);
  }
  const changedImageKinds = new Set();
  try {
    if (typeof req.body?.avatarUrl === 'string') {
      const avatar = req.body.avatarUrl;
      if (avatar === '') {
        delete req.user.avatarUrl;
        delete req.user.avatarCosKey;
        changedImageKinds.add('avatar');
      } else {
        const parsed = parseProfileImage(avatar, 3 * 1024 * 1024);
        if (!parsed) return res.status(400).json({ error: '请上传有效的头像（JPG/PNG/WebP，最大 3MB）' });
        await storeProfileImage(req.user, 'avatar', parsed);
        changedImageKinds.add('avatar');
      }
    }
    if (typeof req.body?.coverUrl === 'string') {
      const cover = req.body.coverUrl;
      if (cover === '') {
        delete req.user.coverUrl;
        delete req.user.coverCosKey;
        changedImageKinds.add('cover');
      } else {
        const parsed = parseProfileImage(cover, 5 * 1024 * 1024);
        if (!parsed) return res.status(400).json({ error: '请上传有效的封面（JPG/PNG/WebP，最大 5MB）' });
        await storeProfileImage(req.user, 'cover', parsed);
        changedImageKinds.add('cover');
      }
    }
  } catch (error) {
    return next(error);
  }
  if (changedImageKinds.size) {
    const previousProfileVersion = numericVersion(req.user.profileImageVersion);
    const previousAvatarVersion = numericVersion(req.user.avatarVersion, previousProfileVersion);
    const previousCoverVersion = numericVersion(req.user.coverVersion, previousProfileVersion);
    // 旧数据没有独立版本时，先固化另一类图片的版本，避免共享版本号连带失效。
    req.user.avatarVersion = previousAvatarVersion + (changedImageKinds.has('avatar') ? 1 : 0);
    req.user.coverVersion = previousCoverVersion + (changedImageKinds.has('cover') ? 1 : 0);
    req.user.profileImageVersion = previousProfileVersion + 1;
  }
  store.persist();
  res.json({ user: publicUser(req.user, req.user) });
});

app.get('/api/me/sessions', auth, (req, res) => {
  const sessions = Object.entries(data.sessions)
    .filter(([, session]) => session.userId === req.user.id)
    .map(([token, session]) => ({
      id: token.slice(0, 12),
      createdAt: session.createdAt,
      expiresAt: session.expiresAt,
      lastSeen: new Date(
        session.lastSeen || Date.parse(session.createdAt) || Date.now()
      ).toISOString(),
      deviceName: session.deviceName || deviceLabelFromUA(session.userAgent),
      appVersion: session.appVersion || '',
      platform: session.platform || platformFromUA(session.userAgent),
      userAgent: session.userAgent || '未知设备',
      ip: session.ip || '',
      current: token === req.token
    }))
    .sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt));
  res.json({ sessions });
});

app.delete('/api/me/sessions/:id', auth, (req, res) => {
  const target = Object.entries(data.sessions).find(
    ([token, session]) => token.startsWith(req.params.id) && session.userId === req.user.id
  );
  if (!target) return res.status(404).json({ error: '设备会话不存在' });
  delete data.sessions[target[0]];
  closeSessionSockets(target[0]);
  store.persist();
  res.json({ ok: true });
});

app.post('/api/me/password', auth, (req, res) => {  const { currentPassword, newPassword } = req.body || {};
  if (!rateLimit(`change-password:${req.user.id}`, 8, 15 * 60 * 1000) || !rateLimit(`change-password-ip:${clientIp(req)}`, 30, 15 * 60 * 1000)) {
    return res.status(429).json({ error: '操作过于频繁，请稍后再试' });
  }
  if (!verifyPassword(req.user, currentPassword)) {
    return res.status(400).json({ error: '当前密码不正确' });
  }
  if (typeof newPassword !== 'string' || newPassword.length < 8) {
    return res.status(400).json({ error: '新密码至少 8 位' });
  }
  if (newPassword === currentPassword) {
    return res.status(400).json({ error: '新密码不能与当前密码相同' });
  }
  req.user.passwordHash = hashPassword(newPassword);
  delete req.user.password;
  delete req.user.mustChangePassword;
  for (const [token, session] of Object.entries(data.sessions)) {
    if (session.userId === req.user.id && token !== req.token) {
      delete data.sessions[token];
      closeSessionSockets(token);
    }
  }
  audit(req.user.id, '修改密码', 'Web 客户端', clientIp(req));
  store.persist();
  res.json({ ok: true });
});

const E2E_DEVICE_ID_RE = /^[A-Za-z0-9_.:-]{4,80}$/;
function isP256Jwk(jwk) {
  return Boolean(
    jwk && typeof jwk === 'object' && !Array.isArray(jwk) &&
    jwk.kty === 'EC' && jwk.crv === 'P-256' &&
    typeof jwk.x === 'string' && typeof jwk.y === 'string' &&
    jwk.x.length >= 20 && jwk.x.length <= 128 &&
    jwk.y.length >= 20 && jwk.y.length <= 128
  );
}
function cleanP256Jwk(jwk) {
  return { kty: 'EC', crv: 'P-256', x: jwk.x, y: jwk.y, ext: true };
}
function isKeyEnvelope(envelope) {
  return Boolean(
    envelope && typeof envelope === 'object' && !Array.isArray(envelope) &&
    typeof envelope.iv === 'string' && envelope.iv.length > 0 && envelope.iv.length <= 256 &&
    typeof envelope.data === 'string' && envelope.data.length > 0 && envelope.data.length <= 4096
  );
}
function sanitizeLegacyE2EEnvelopes(src, allowedUsers = null) {
  const out = {};
  if (!src || typeof src !== 'object' || Array.isArray(src)) return out;
  for (const [userId, envelope] of Object.entries(src)) {
    if (userId === 'bot' || !userById(userId)) continue;
    if (allowedUsers && !allowedUsers.has(userId)) continue;
    if (!isKeyEnvelope(envelope)) continue;
    out[userId] = { iv: envelope.iv, data: envelope.data };
    if (Object.keys(out).length >= 500) break;
  }
  return out;
}
function sanitizeDeviceE2EEnvelopes(src, { by = null, allowedUsers = null, keepBy = false } = {}) {
  const out = {};
  if (!src || typeof src !== 'object' || Array.isArray(src)) return out;
  let userCount = 0;
  let total = 0;
  for (const [userId, inner] of Object.entries(src)) {
    if (userId === 'bot' || !userById(userId)) continue;
    if (allowedUsers && !allowedUsers.has(userId)) continue;
    if (!inner || typeof inner !== 'object' || Array.isArray(inner)) continue;
    const devices = {};
    for (const [deviceId, envelope] of Object.entries(inner)) {
      if (!E2E_DEVICE_ID_RE.test(deviceId) && deviceId !== 'legacy') continue;
      if (!isKeyEnvelope(envelope)) continue;
      const item = { iv: envelope.iv, data: envelope.data };
      if (keepBy) {
        const envBy = typeof envelope.by === 'string' && userById(envelope.by) ? envelope.by : by;
        if (envBy) item.by = envBy;
      }
      devices[deviceId] = item;
      total += 1;
      if (total >= 2000) break;
    }
    if (Object.keys(devices).length > 0) {
      out[userId] = devices;
      userCount += 1;
      if (userCount >= 500 || total >= 2000) break;
    }
  }
  return out;
}

app.post('/api/keys', auth, (req, res) => {
  const { publicKey, deviceId } = req.body || {};
  if (!isP256Jwk(publicKey)) return res.status(400).json({ error: '公钥格式不正确' });
  const jwk = cleanP256Jwk(publicKey);
  const uid = req.user.id;
  const hasDeviceId = typeof deviceId === 'string' && E2E_DEVICE_ID_RE.test(deviceId);
  if (hasDeviceId) {
    const devices = { ...(data.deviceKeys[uid] || {}), [deviceId]: jwk };
    const deviceEntries = Object.entries(devices);
    data.deviceKeys[uid] = deviceEntries.length > 32 ? Object.fromEntries(deviceEntries.slice(-32)) : devices;
  }
  const history = Array.isArray(data.keyHistory[uid]) ? data.keyHistory[uid] : [];
  if (!history.some((item) => item && item.x === jwk.x && item.y === jwk.y && item.crv === jwk.crv)) {
    data.keyHistory[uid] = [...history, jwk].slice(-24);
  }
  // 兼容未升级客户端：仍维护单主公钥（指向最近注册的设备密钥），但旧客户端不带 deviceId 的注册不写入多设备目录。
  data.keys[uid] = jwk;
  store.persist();
  res.json({ ok: true, deviceId: hasDeviceId ? deviceId : 'legacy', deviceKeys: data.deviceKeys[uid] || {} });
  // 通知所有在线客户端目录已变化：客户端会刷新密钥目录并自动为新增设备补齐群聊/单聊密钥信封。
  sendToUsers([...sockets.keys()], { type: 'keys:update', userId: uid });
});

app.get('/api/keys/:userId', auth, (req, res) => {
  const uid = req.params.userId;
  res.json({
    publicKey: data.keys[uid] || null,
    deviceKeys: data.deviceKeys[uid] || {},
    keyHistory: data.keyHistory[uid] || []
  });
});

// 轻量密钥目录（几 KB）：客户端密钥轮询只拉这个，不再为密钥同步反复拉取整份 bootstrap 大包。
app.get('/api/e2e/directory', auth, (req, res) => {
  res.set('Cache-Control', 'no-store');
  res.json({
    publicKeys: data.keys,
    deviceKeys: data.deviceKeys,
    keyHistory: data.keyHistory
  });
});

// 端到端加密身份备份（加密密文，服务端无法解密）：
// - shared：Android 与网页版共用的自动备份槽（不依赖登录密码），任一端上传后另一端/换机/重装都可恢复同一身份；
// - android / web：各端密码保护备份槽（兼容旧版本，用于找回更早的旧身份私钥）。
// 每个槽都保留最近的历史备份，恢复时会把可解出的旧身份全部归档，用于解密更早设备发出的消息。
app.get('/api/e2e/backup', auth, (req, res) => {
  const requested = String(req.query.platform || 'android');
  const platform = requested === 'web' || requested === 'shared' ? requested : 'android';
  const slots = data.e2eBackups[req.user.id];
  let backup = slots && typeof slots === 'object' ? slots[platform] : null;
  // 兼容旧版本：直接以 {v,salt,iv,data} 存储、没有按平台分槽的备份
  if (!backup && slots && typeof slots === 'object' && slots.salt && slots.iv && slots.data) {
    backup = { v: slots.v || 1, salt: slots.salt, iv: slots.iv, data: slots.data, updatedAt: slots.updatedAt };
  }
  const history = slots && typeof slots === 'object' && Array.isArray(slots[`${platform}History`])
    ? slots[`${platform}History`].filter((item) => item && typeof item === 'object').slice(0, 24)
    : [];
  res.json({ backup: backup && typeof backup === 'object' ? backup : null, history });
});

app.put('/api/e2e/backup', auth, (req, res) => {
  if (!rateLimit(`e2e-backup:${req.user.id}`, 20, 60 * 1000)) {
    return res.status(429).json({ error: '备份请求过于频繁，请稍后再试' });
  }
  const body = req.body || {};
  const requested = String(body.platform || 'android');
  const platform = requested === 'web' || requested === 'shared' ? requested : 'android';
  const raw = body.backup !== undefined ? body.backup : body;
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return res.status(400).json({ error: '备份数据格式不正确' });
  }
  const salt = String(raw.salt || '');
  const iv = String(raw.iv || '');
  const encrypted = String(raw.data || '');
  if (!salt || !iv || !encrypted || salt.length > 200 || iv.length > 100 || encrypted.length > 16000) {
    return res.status(400).json({ error: '备份数据格式不正确' });
  }
  const existing = data.e2eBackups[req.user.id];
  const slots = existing && typeof existing === 'object' && !Array.isArray(existing) ? { ...existing } : {};
  const previous = slots[platform];
  const historyKey = `${platform}History`;
  const history = Array.isArray(slots[historyKey]) ? [...slots[historyKey]] : [];
  // 保留历史备份：新身份/新密码覆盖最新槽位时，旧密钥密文不会丢失，后续仍可用于找回旧消息
  if (previous && typeof previous === 'object' && previous.data !== encrypted) {
    history.unshift({ ...previous, replacedAt: new Date().toISOString() });
  }
  slots[historyKey] = history.slice(0, 24);
  slots[platform] = {
    v: 1,
    salt,
    iv,
    data: encrypted,
    updatedAt: new Date().toISOString()
  };
  data.e2eBackups[req.user.id] = slots;
  store.persist();
  res.json({ ok: true });
});

app.get('/api/conversations/:id/e2e', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  res.json({ e2e: conv.e2e || null });
});

app.post('/api/conversations/:id/e2e', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  if (conv.e2e) return res.status(409).json({ error: '会话密钥已存在', e2e: conv.e2e });
  const { envelopes, deviceEnvelopes, createdBy } = req.body || {};
  if (envelopes !== undefined && (typeof envelopes !== 'object' || envelopes === null || Array.isArray(envelopes))) {
    return res.status(400).json({ error: '密钥信封格式不正确' });
  }
  const memberSet = new Set(conversationMembers(conv).concat([req.user.id]));
  const legacy = sanitizeLegacyE2EEnvelopes(envelopes, memberSet);
  const device = sanitizeDeviceE2EEnvelopes(deviceEnvelopes, { by: req.user.id, allowedUsers: memberSet });
  if (Object.keys(legacy).length === 0 && Object.keys(device).length === 0) {
    return res.status(400).json({ error: '密钥信封为空' });
  }
  conv.e2e = {
    createdBy: req.user.id,
    envelopes: legacy,
    ...(Object.keys(device).length > 0 ? { deviceEnvelopes: device, v: 2 } : {}),
    createdAt: new Date().toISOString()
  };
  audit(req.user.id, '创建会话密钥', conv.name, clientIp(req));
  store.persist();
  broadcastConversation(conv, { type: 'conversation:update', conversation: conv }, null);
  res.json({ e2e: conv.e2e });
});

app.post('/api/conversations/:id/e2e/envelopes', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  if (!conv.e2e) return res.status(404).json({ error: '会话密钥尚未创建' });
  const memberSet = new Set(conversationMembers(conv).concat([req.user.id]));
  const body = req.body || {};
  const incoming = sanitizeDeviceE2EEnvelopes(body.envelopes !== undefined ? body.envelopes : body.deviceEnvelopes, {
    by: req.user.id,
    allowedUsers: memberSet
  });
  const existing = conv.e2e.deviceEnvelopes && typeof conv.e2e.deviceEnvelopes === 'object' && !Array.isArray(conv.e2e.deviceEnvelopes)
    ? conv.e2e.deviceEnvelopes
    : {};
  let added = 0;
  for (const [uid, devices] of Object.entries(incoming)) {
    const target = { ...(existing[uid] || {}) };
    for (const [devId, env] of Object.entries(devices)) {
      if (target[devId]) continue;
      target[devId] = { iv: env.iv, data: env.data, by: req.user.id };
      added += 1;
    }
    if (Object.keys(target).length > 0) existing[uid] = target;
  }
  if (added > 0) {
    conv.e2e.deviceEnvelopes = existing;
    conv.e2e.v = 2;
    store.persist();
    broadcastConversation(conv, { type: 'conversation:update', conversation: conv }, null);
  }
  res.json({ e2e: conv.e2e, added });
});

/* ------------------------------ 好友关系 ------------------------------ */

const friendKey = (a, b) => [String(a), String(b)].sort().join(':');
function friendshipOf(a, b) {
  const key = friendKey(a, b);
  return data.friendships.find((f) => f.key === key || friendKey(f.userA, f.userB) === key);
}
function friendIds(userId) {
  return data.friendships.flatMap((f) => {
    if (f.userA === userId) return [f.userB];
    if (f.userB === userId) return [f.userA];
    return [];
  });
}
function publicFriendRequest(request, viewer) {
  if (!request) return null;
  const direction = request.from === viewer.id ? 'outgoing' : 'incoming';
  return {
    ...request,
    direction,
    fromUser: publicUser(userById(request.from), viewer),
    toUser: publicUser(userById(request.to), viewer)
  };
}
function friendRequestsFor(userId) {
  return data.friendRequests
    .filter((r) => (r.from === userId || r.to === userId) && ['pending', 'accepted', 'rejected'].includes(r.status))
    .sort((a, b) => new Date(b.updatedAt || b.createdAt) - new Date(a.updatedAt || a.createdAt))
    .slice(0, 100)
    .map((r) => publicFriendRequest(r, userById(userId)));
}
/* ------------------------------ 黑名单（服务端强制生效） ------------------------------ */

function blocksList() {
  if (!Array.isArray(data.blocks)) data.blocks = [];
  return data.blocks;
}
function blockedIdSet(userId) {
  return new Set(blocksList().filter((b) => b && b.blockerId === userId).map((b) => b.blockedId));
}
function publicBlockList(userId) {
  return [...blockedIdSet(userId)];
}
function isBlockedPair(blockerId, blockedId) {
  return blocksList().some((b) => b && b.blockerId === blockerId && b.blockedId === blockedId);
}
/**
 * 单聊关系校验（服务端强制，客户端不可绕过）：
 * - 我拉黑对方：我方发送提示「对方已被你拉黑，无法再发送消息」
 * - 对方拉黑我：我方发送提示「对方已将你拉黑，无法继续发送消息」
 * - 已不是好友（删除好友/从未成为好友）：按最近一次删除方向给出对应提示
 */
function directRelationError(senderId, peerId) {
  if (!peerId || peerId === 'bot' || peerId === senderId) return null;
  if (isBlockedPair(senderId, peerId)) {
    return { code: 'BLOCKED_BY_ME', error: '对方已被你拉黑，无法再发送消息' };
  }
  if (isBlockedPair(peerId, senderId)) {
    return { code: 'BLOCKED_BY_PEER', error: '对方已将你拉黑，无法继续发送消息' };
  }
  if (!friendshipOf(senderId, peerId)) {
    const removals = Array.isArray(data.friendRemovals) ? data.friendRemovals : [];
    const latest = removals
      .filter((r) => (r.by === senderId && r.otherId === peerId) || (r.by === peerId && r.otherId === senderId))
      .sort((a, b) => Date.parse(b.at || 0) - Date.parse(a.at || 0))[0];
    if (latest && latest.by === peerId) {
      return { code: 'REMOVED_BY_PEER', error: '对方已将你删除好友，无法继续发送消息' };
    }
    return { code: 'NOT_FRIEND', error: '对方不是你的好友，无法发送消息' };
  }
  return null;
}

app.get('/api/blocks', auth, (req, res) => {
  const ids = publicBlockList(req.user.id);
  res.json({ blockedIds: ids, users: ids.map((id) => publicUser(userById(id), req.user)).filter(Boolean) });
});

app.post('/api/blocks', auth, (req, res) => {
  const userId = String(req.body?.userId || req.body?.id || '').trim();
  const target = userById(userId);
  if (!target || userId === req.user.id || target.role === 'bot') {
    return res.status(400).json({ error: '请选择有效的成员' });
  }
  const list = blocksList();
  if (!list.some((b) => b.blockerId === req.user.id && b.blockedId === userId)) {
    list.push({ blockerId: req.user.id, blockedId: userId, createdAt: new Date().toISOString() });
    store.persist();
    audit(req.user.id, '拉黑成员', target.name || userId, clientIp(req));
  }
  res.json({ ok: true, blockedIds: publicBlockList(req.user.id) });
});

app.delete('/api/blocks/:userId', auth, (req, res) => {
  const userId = String(req.params.userId || '');
  const before = blocksList().length;
  data.blocks = blocksList().filter((b) => !(b.blockerId === req.user.id && b.blockedId === userId));
  if (data.blocks.length !== before) store.persist();
  res.json({ ok: true, blockedIds: publicBlockList(req.user.id) });
});

function sendFriendState(userId) {
  const user = userById(userId);
  sendToUsers([userId], {
    type: 'friend:update',
    friends: friendIds(userId),
    requests: friendRequestsFor(userId)
  });
}

app.get('/api/friends', auth, (req, res) => {
  res.json({ friends: friendIds(req.user.id).map((id) => publicUser(userById(id), req.user)).filter(Boolean) });
});

app.get('/api/friends/requests', auth, (req, res) => {
  res.json({ requests: friendRequestsFor(req.user.id) });
});

app.get('/api/friends/search', auth, (req, res) => {
  const q = String(req.query.q || '').trim().toLowerCase();
  if (q.length < 2 || q.length > 60) return res.status(400).json({ error: '请输入至少 2 位手机号、用户名或姓名' });
  const friends = new Set(friendIds(req.user.id));
  const users = data.users.filter((user) => {
    if (user.id === req.user.id || user.role === 'bot' || user.status === 'frozen') return false;
    const profile = publicUser(user, req.user);
    if (!profile.searchableByViewer) return false;
    const phoneVisible = req.user.role === 'admin' || user.settings?.phoneVisible;
    const haystack = [
      user.name,
      user.username,
      user.employeeNo,
      phoneVisible ? user.phone : ''
    ].join(' ').toLowerCase();
    return haystack.includes(q);
  }).slice(0, 30).map((user) => ({
    ...publicUser(user, req.user),
    isFriend: friends.has(user.id),
    requestStatus: data.friendRequests.find((r) => r.from === req.user.id && r.to === user.id && r.status === 'pending')?.status || null
  }));
  res.json({ users });
});

app.post('/api/friends/requests', auth, (req, res) => {
  const to = String(req.body?.to || req.body?.userId || '');
  const message = String(req.body?.message || '').trim();
  if (message.length > 200) return res.status(400).json({ error: '申请留言不能超过 200 字' });
  const target = userById(to);
  if (!target || target.id === req.user.id || target.role === 'bot') return res.status(400).json({ error: '请选择有效的成员' });
  if (target.status === 'frozen') return res.status(403).json({ error: '该成员当前不可添加' });
  if (friendshipOf(req.user.id, target.id)) return res.status(409).json({ error: '你们已经是好友' });
  if (!rateLimit(`friend-request:${req.user.id}`, 30, 10 * 60 * 1000)) return res.status(429).json({ error: '申请过于频繁，请稍后再试' });
  const incoming = data.friendRequests.find((r) => r.from === target.id && r.to === req.user.id && r.status === 'pending');
  if (incoming) return res.status(409).json({ error: '对方已向你发出好友申请，请在申请列表中处理', request: publicFriendRequest(incoming, req.user) });
  const pending = data.friendRequests.find((r) => r.from === req.user.id && r.to === target.id && r.status === 'pending');
  if (pending) return res.status(409).json({ error: '好友申请已发送，等待对方确认', request: publicFriendRequest(pending, req.user) });
  const request = {
    id: 'fr' + randomUUID().slice(0, 10),
    from: req.user.id,
    to: target.id,
    message,
    status: 'pending',
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString()
  };
  data.friendRequests.unshift(request);
  notify(target.id, {
    type: 'friend',
    title: `新的好友申请：${req.user.name}`,
    body: message || '请求添加你为好友',
    link: `/contacts?friends=requests&request=${encodeURIComponent(request.id)}`
  });
  store.persist();
  sendFriendState(req.user.id);
  sendFriendState(target.id);
  simulationOnFriendRequest({ request });
  res.json({ request: publicFriendRequest(request, req.user) });
});

app.post('/api/friends/requests/:id/accept', auth, (req, res) => {
  const request = data.friendRequests.find((r) => r.id === req.params.id);
  if (!request || request.to !== req.user.id) return res.status(404).json({ error: '好友申请不存在或无权处理' });
  if (request.status !== 'pending') return res.status(409).json({ error: '该申请已处理', status: request.status });
  request.status = 'accepted';
  request.updatedAt = new Date().toISOString();
  const key = friendKey(request.from, request.to);
  if (!friendshipOf(request.from, request.to)) {
    data.friendships.push({ id: 'fs' + randomUUID().slice(0, 10), key, userA: request.from, userB: request.to, createdAt: new Date().toISOString() });
  }
  // 重新成为好友后清除之前的删除记录，单聊消息恢复正常
  if (Array.isArray(data.friendRemovals)) {
    data.friendRemovals = data.friendRemovals.filter(
      (r) => !((r.by === request.from && r.otherId === request.to) || (r.by === request.to && r.otherId === request.from))
    );
  }
  for (const [userId, otherId] of [[request.from, request.to], [request.to, request.from]]) {
    notify(userId, {
      type: 'friend',
      title: '好友申请已通过',
      body: `${userById(otherId)?.name || '对方'} 已成为你的好友，现在可以发起新的单聊`,
      link: `/contacts?friend=${otherId}`
    });
    sendFriendState(userId);
  }
  audit(req.user.id, '通过好友申请', `${userById(request.from)?.name || request.from}`, clientIp(req));
  store.persist();
  res.json({ request: publicFriendRequest(request, req.user), friends: friendIds(req.user.id) });
});

app.post('/api/friends/requests/:id/reject', auth, (req, res) => {
  const request = data.friendRequests.find((r) => r.id === req.params.id);
  if (!request || request.to !== req.user.id) return res.status(404).json({ error: '好友申请不存在或无权处理' });
  if (request.status !== 'pending') return res.status(409).json({ error: '该申请已处理', status: request.status });
  request.status = 'rejected';
  request.updatedAt = new Date().toISOString();
  store.persist();
  sendFriendState(request.from);
  sendFriendState(request.to);
  res.json({ request: publicFriendRequest(request, req.user) });
});

app.post('/api/friends/requests/:id/withdraw', auth, (req, res) => {
  const request = data.friendRequests.find((r) => r.id === req.params.id);
  if (!request || request.from !== req.user.id) return res.status(404).json({ error: '好友申请不存在或无权撤回' });
  if (request.status !== 'pending') return res.status(409).json({ error: '该申请已处理', status: request.status });
  request.status = 'withdrawn';
  request.updatedAt = new Date().toISOString();
  store.persist();
  sendFriendState(request.from);
  sendFriendState(request.to);
  res.json({ ok: true });
});

app.delete('/api/friends/:userId', auth, (req, res) => {
  const target = userById(req.params.userId);
  if (!target) return res.status(404).json({ error: '成员不存在' });
  const before = data.friendships.length;
  data.friendships = data.friendships.filter((f) => !((f.userA === req.user.id && f.userB === target.id) || (f.userB === req.user.id && f.userA === target.id)));
  if (data.friendships.length === before) return res.json({ ok: true, alreadyAbsent: true });
  // 记录删除方向：删除好友后双方都不能再互发单聊消息，并按方向给出不同提示
  if (!Array.isArray(data.friendRemovals)) data.friendRemovals = [];
  data.friendRemovals = data.friendRemovals.filter(
    (r) => !((r.by === req.user.id && r.otherId === target.id) || (r.by === target.id && r.otherId === req.user.id))
  );
  data.friendRemovals.push({ by: req.user.id, otherId: target.id, at: new Date().toISOString() });
  store.persist();
  sendFriendState(req.user.id);
  sendFriendState(target.id);
  res.json({ ok: true });
});

/* ------------------------------ 会话与消息 ------------------------------ */

app.post('/api/conversations', auth, (req, res) => {
  const { type = 'group', name, memberIds = [] } = req.body || {};
  if (type === 'direct') {
    const peerId = memberIds[0];
    if (!peerId) return res.status(400).json({ error: '缺少对方账号' });
    const peer = userById(peerId);
    if (!peer || peer.role === 'bot') return res.status(400).json({ error: '对方不是可发起单聊的成员' });
    // 黑名单 / 非好友校验：被拉黑或已删除好友时不允许发起/继续单聊
    const relationError = directRelationError(req.user.id, peerId);
    if (relationError) return res.status(403).json(relationError);
    const existed = data.conversations.find(
      (c) => c.type === 'direct' && c.memberIds.length === 2 && c.memberIds.includes(req.user.id) && c.memberIds.includes(peerId)
    );
    if (existed) {
      existed.hiddenFor = (existed.hiddenFor || []).filter((id) => id !== req.user.id);
      store.persist();
      return res.json({ conversation: existed });
    }
    const conv = {
      id: 'c' + randomUUID().slice(0, 8),
      type: 'direct',
      name: userById(peerId)?.name || '会话',
      ownerId: req.user.id,
      memberIds: [req.user.id, peerId],
      memberCount: 2,
      description: '',
      pinned: [],
      muted: [],
      createdAt: new Date().toISOString()
    };
    data.conversations.unshift(conv);
    store.persist();
    return res.json({ conversation: conv });
  }
  const members = [...new Set([req.user.id, ...memberIds])];
  const conv = {
    id: 'c' + randomUUID().slice(0, 8),
    type: 'group',
    name: name || '未命名群聊',
    ownerId: req.user.id,
    memberIds: members,
    memberCount: members.length,
    adminIds: [req.user.id],
    description: '',
    announcement: '',
    pinned: [],
    muted: [],
    createdAt: new Date().toISOString()
  };
  data.conversations.unshift(conv);
  audit(req.user.id, '创建群聊', conv.name);
  store.persist();
  res.json({ conversation: conv });
});

app.get('/api/conversations/:id/messages', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  const limit = Math.min(100, Math.max(1, Number(req.query.limit) || 50));
  let list = visibleMessagesFor(req.user, conv.id, data.messages)
    .filter((m) => m.conversationId === conv.id)
    .sort((a, b) => {
      const timeDiff = new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime();
      if (timeDiff) return timeDiff;
      // 与 beforeId 过滤保持同一 code-unit 顺序，不能用受 locale 影响的 localeCompare。
      const left = String(a.id);
      const right = String(b.id);
      return left < right ? -1 : left > right ? 1 : 0;
    });
  if (req.query.before) {
    const cursor = new Date(String(req.query.before)).getTime();
    const beforeId = req.query.beforeId ? String(req.query.beforeId) : '';
    if (!Number.isNaN(cursor)) {
      list = list.filter((m) => {
        const messageTime = new Date(m.createdAt).getTime();
        if (messageTime < cursor) return true;
        // 同一毫秒内以消息 ID 作为稳定次序，避免整页过滤造成历史不可达。
        return Boolean(beforeId) && messageTime === cursor && String(m.id) < beforeId;
      });
    }
  }
  const hasMore = list.length > limit;
  res.json({ messages: messagesForViewer(list.slice(-limit), req.user), hasMore, conversation: conv });
});

/** 端到端加密默认关闭：仅当会话已按规则开启后才允许加密发送。
 *  - 单聊：双方都必须在 e2eEnabledBy 中；
 *  - 群聊：群主或管理员开启（e2eEnabledBy 非空）；
 *  - 系统/AI/全员群/部门群：始终不启用端到端加密。 */
function conversationE2eActive(conv) {
  if (!conv || conv.ai || conv.type === 'system') return false;
  if (conv.type === 'group' && (conv.allHands || conv.departmentId)) return false;
  const optIn = new Set(Array.isArray(conv.e2eEnabledBy) ? conv.e2eEnabledBy : []);
  if (conv.type === 'group') return optIn.size > 0;
  if (conv.type === 'direct') {
    const members = (conv.memberIds || []).filter((id) => id && id !== 'bot');
    return members.length >= 2 && members.every((id) => optIn.has(id));
  }
  return false;
}

app.post('/api/conversations/:id/messages', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  const isAiConversation = conv.ai === true;
  if (isAiConversation && req.user.id !== AI_BOT_ID && !hasAiConsent(req.user.id)) {
    return res.status(403).json({ error: '请先同意 AI 助手服务条款并授权个人数据', code: 'AI_CONSENT_REQUIRED' });
  }
  // 单聊发送前强制校验：拉黑（双向）与好友关系；命中直接返回明确原因（AI 助手会话除外）
  if (conv.type === 'direct' && !isAiConversation) {
    const peerId = (conv.memberIds || []).find((id) => id !== req.user.id && id !== 'bot') || conv.peerId;
    const relationError = directRelationError(req.user.id, peerId);
    if (relationError) return res.status(403).json(relationError);
  }
  if (!rateLimit(`message:${req.user.id}`, 120, 60 * 1000)) {
    return res.status(429).json({ error: '发送过于频繁，请稍后再试' });
  }
  const allowedTypes = new Set(['text', 'image', 'video', 'file', 'voice', 'link', 'card']);
  let { type = 'text', content = '', meta = {}, replyTo = null, encrypted = false, iv = null, clientId = null, e2e = null, mentions = [], keyEnvelopes = null, burnAfterRead: rawBurnAfterRead = false } = req.body || {};
  if (!allowedTypes.has(type)) return res.status(400).json({ error: '不支持的消息类型' });
  const burnAfterRead = rawBurnAfterRead === true || meta?.burnAfterRead === true;
  if (burnAfterRead) {
    if (type !== 'text') return res.status(400).json({ error: '阅后即焚仅支持文本消息' });
    if (conv.type !== 'direct' || conv.ai) return res.status(400).json({ error: '阅后即焚消息仅支持单聊' });
    // 阅后即焚消息由服务端暂存并在一次性查看后销毁，必须明文存储
    encrypted = false;
    iv = null;
    e2e = null;
    keyEnvelopes = null;
  }
  if (isAiConversation) {
    if (type !== 'text') return res.status(400).json({ error: 'AI 助手目前仅支持文字消息' });
    // AI 会话必须明文存储，服务端才能读取上下文并生成回复
    encrypted = false;
    iv = null;
    e2e = null;
    keyEnvelopes = null;
  }
  if (encrypted && !conversationE2eActive(conv)) {
    return res.status(403).json({ error: '端到端加密未开启，请先在会话“更多”中开启', code: 'E2E_NOT_ENABLED' });
  }
  if (typeof content !== 'string' || content.length > 20000) return res.status(400).json({ error: '消息内容过长' });
  if (!content && !meta?.url && !meta?.name && !meta?.duration) return res.status(400).json({ error: '消息内容为空' });
  if (encrypted && (!iv || typeof iv !== 'string')) return res.status(400).json({ error: '加密消息缺少初始化向量' });
  let sanitizedKeyEnvelopes = null;
  if (keyEnvelopes !== null && keyEnvelopes !== undefined) {
    if (typeof keyEnvelopes !== 'object' || Array.isArray(keyEnvelopes)) {
      return res.status(400).json({ error: '设备密钥信封格式不正确' });
    }
    const memberSet = new Set(conversationMembers(conv).concat([req.user.id]));
    const cleaned = {};
    let total = 0;
    for (const [uid, inner] of Object.entries(keyEnvelopes)) {
      if (uid === 'bot' || !userById(uid) || !memberSet.has(uid)) continue;
      if (!inner || typeof inner !== 'object' || Array.isArray(inner)) continue;
      const devices = {};
      for (const [devId, env] of Object.entries(inner)) {
        if (!E2E_DEVICE_ID_RE.test(devId) && devId !== 'legacy') continue;
        if (!isKeyEnvelope(env)) continue;
        devices[devId] = { iv: env.iv, data: env.data };
        total += 1;
        if (total >= 2000) break;
      }
      if (Object.keys(devices).length > 0) cleaned[uid] = devices;
    }
    if (total > 0) sanitizedKeyEnvelopes = cleaned;
    else if (encrypted) return res.status(400).json({ error: '加密消息缺少有效的设备密钥信封' });
  }
  if (meta && JSON.stringify(meta).length > 20000) return res.status(400).json({ error: '消息附加信息过大' });
  if (['image', 'video', 'file', 'voice'].includes(type)) {
    const rawUrl = String(meta?.url || '');
    const relativeFileUrl = /^\/api\/files\/(f[a-f0-9-]+)(?:[?#]|$)/i.test(rawUrl);
    const absoluteFileUrl = rawUrl.match(/^https?:\/\/([^/]+)\/api\/files\/f[a-f0-9-]+(?:[?#]|$)/i);
    let sameOriginFileUrl = false;
    if (absoluteFileUrl) {
      try {
        const actual = new URL(rawUrl);
        sameOriginFileUrl = actual.host.toLowerCase() === String(req.headers.host || '').toLowerCase();
      } catch {
        sameOriginFileUrl = false;
      }
    }
    if (rawUrl && !relativeFileUrl && !(absoluteFileUrl && sameOriginFileUrl)) {
      return res.status(400).json({ error: '媒体附件仅支持本站文件地址' });
    }
  }
  if (conv.type === 'system' && req.user.id !== 'bot' && conv.ownerId !== req.user.id) {
    return res.status(403).json({ error: '该会话仅可查看' });
  }
  if (clientId) {
    const existed = data.messages.find(
      (m) => m.conversationId === conv.id && m.senderId === req.user.id && m.meta?.clientId === clientId
    );
    if (existed) return res.json({ message: sanitizeMessageForClient(existed), deduped: true });
  }
  const attachment = validateOutgoingAttachment(meta, req.user);
  if (attachment?.status) return res.status(attachment.status).json({ error: attachment.error });
  // 先解析 @ 提及（显式 mentions + 文本中的 @昵称 / @所有人），再把结果写入消息本体，
  // 这样客户端（尤其是端到端加密群聊，服务端看不到明文）也能可靠识别“是否 @ 了我”。
  const mentionIds = memberIdsFromMentions(content, conv);
  const explicitMentions = Array.isArray(mentions) ? mentions.filter((id) => typeof id === 'string').slice(0, 200) : [];
  for (const id of explicitMentions) {
    if (id !== 'all' && id !== req.user.id && userById(id) && !mentionIds.includes(id)) mentionIds.push(id);
  }
  const wantsAll = content.includes('@所有人') || explicitMentions.includes('all');
  let mentionAll = false;
  if (conv.type === 'group' && wantsAll) {
    const allowed = req.user.id === conv.ownerId || req.user.role === 'admin' || req.user.role === 'exec' ||
      (conv.adminIds || []).includes(req.user.id);
    mentionAll = allowed;
    if (allowed) {
      const allMembers = conv.allHands
        ? data.users.filter((user) => user.role !== 'bot' && user.status !== 'frozen').map((user) => user.id)
        : (conv.memberIds || []);
      for (const id of allMembers) {
        if (id !== req.user.id && id !== 'bot' && !mentionIds.includes(id)) mentionIds.push(id);
      }
    }
  }
  const message = {
    id: 'm' + randomUUID().slice(0, 10),
    conversationId: conv.id,
    senderId: req.user.id,
    type,
    content,
    meta: attachment
      ? {
          ...meta,
          ...(burnAfterRead ? { burnAfterRead: true } : {}),
          ...(clientId ? { clientId } : {}),
          fileId: attachment.fileId,
          url: `/api/files/${attachment.fileId}`,
          attachmentBound: true
        }
      : { ...meta, ...(burnAfterRead ? { burnAfterRead: true } : {}), ...(clientId ? { clientId } : {}) },
    createdAt: new Date().toISOString(),
    // AI 助手会话：用户消息一入库即视为 AI 已读（后续 AI 才会生成回复），用于气泡“已读”状态
    readBy: isAiConversation ? [req.user.id, AI_BOT_ID] : [req.user.id],
    recalled: false,
    replyTo,
    ...(burnAfterRead ? { burnAfterRead: true, burned: false } : {}),
    encrypted: Boolean(encrypted),
    iv,
    e2e: e2e === 'group' ? 'group' : e2e === 'direct' ? 'direct' : null,
    ...(sanitizedKeyEnvelopes ? { keyEnvelopes: sanitizedKeyEnvelopes } : {}),
    ...(mentionIds.length > 0 || mentionAll ? { mentions: mentionIds, mentionAll } : {}),
    favoritedBy: []
  };
  data.messages.push(message);
  if (data.messages.length > 200000) data.messages = data.messages.slice(-150000);
  const membership = conv.memberIds || [];
  if (!membership.includes(req.user.id) && !isOrganizationGroup(conv)) {
    membership.push(req.user.id);
  }
  store.persist();
  const clientMessage = sanitizeMessageForClient(message);
  broadcastConversation(conv, { type: 'message:new', message: clientMessage, conversationId: conv.id }, req.user.id);
  sendToUsers([req.user.id], { type: 'message:new', message: clientMessage, conversationId: conv.id });

  if (!burnAfterRead) {
    for (const id of mentionIds) {
      if (id !== req.user.id && id !== 'bot' && conversationVisibleTo(conv, id)) {
        notify(id, {
          type: 'mention',
          title: `${req.user.name}在「${conv.name}」提到了你`,
          body: content.slice(0, 60),
          link: `/chat/${conv.id}`
        });
      }
    }
  }

  if (isAiConversation && req.user.id !== AI_BOT_ID) {
    const assistantContext = typeof req.body?.assistantContext === 'string' ? req.body.assistantContext.slice(0, 20000) : '';
    queueAiChatReply(conv, req.user, content, message, assistantContext);
  }

  if (!burnAfterRead) {
    simulationOnMessage({ conversationId: conv.id, message, senderId: req.user.id, mentions: explicitMentions, mentionAll });
  }

  res.json({ message: clientMessage });
});

function memberIdsFromMentions(content, conv) {
  const ids = [];
  for (const user of data.users) {
    if (content.includes('@' + user.name)) ids.push(user.id);
  }
  return ids.slice(0, 5);
}

// 链接卡片解析：服务端抓取标题/摘要/预览图/图标，并判定官方认证 / 权威认证（WEPO 官网）
app.post('/api/link/preview', auth, async (req, res) => {
  try {
    if (!rateLimit(`link-preview:${req.user.id}`, 60, 60 * 1000)) {
      return res.status(429).json({ error: '链接解析过于频繁，请稍后再试' });
    }
    const raw = String(req.body?.url || req.body?.text || '').trim();
    if (!raw) return res.status(400).json({ error: '缺少链接' });
    const target = extractFirstUrl(raw) || raw;
    const card = await previewLink(target);
    if (!card) return res.status(400).json({ error: '链接格式不正确' });
    res.json(card);
  } catch (error) {
    res.status(500).json({ error: '链接解析失败' });
  }
});

app.get('/api/link/preview', auth, async (req, res) => {
  try {
    if (!rateLimit(`link-preview:${req.user.id}`, 60, 60 * 1000)) {
      return res.status(429).json({ error: '链接解析过于频繁，请稍后再试' });
    }
    const raw = String(req.query.url || req.query.text || '').trim();
    if (!raw) return res.status(400).json({ error: '缺少链接' });
    const target = extractFirstUrl(raw) || raw;
    const card = await previewLink(target);
    if (!card) return res.status(400).json({ error: '链接格式不正确' });
    res.json(card);
  } catch (error) {
    res.status(500).json({ error: '链接解析失败' });
  }
});

// 预览图/图标代理：服务端抓取后回传，规避外站防盗链、HTTP 明文与客户端凭据外泄
app.get('/api/link/image', auth, async (req, res) => {
  try {
    if (!rateLimit(`link-image:${req.user.id}`, 240, 60 * 1000)) return res.status(429).end();
    const raw = String(req.query.url || '').trim();
    if (!raw) return res.status(400).end();
    const image = await fetchLinkImage(raw);
    if (!image) return res.status(404).end();
    res.setHeader('Content-Type', image.contentType);
    res.setHeader('Cache-Control', 'private, max-age=86400');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.send(image.buffer);
  } catch {
    res.status(404).end();
  }
});

async function callAiText({ system, userText, temperature = 0.2, maxTokens = 1200, timeoutMs = 45000 }) {
  const baseUrl = process.env.LLM_BASE_URL;
  const apiKey = process.env.LLM_API_KEY;
  const model = process.env.LLM_MODEL || 'deepseek-v4.1-flash';
  if (!baseUrl || !apiKey) throw new Error('LLM_NOT_CONFIGURED');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(`${baseUrl.replace(/\/$/, '')}/v1/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${apiKey}`
      },
      body: JSON.stringify({
        model,
        messages: [
          { role: 'system', content: system },
          { role: 'user', content: userText }
        ],
        temperature,
        max_completion_tokens: maxTokens,
        chat_template_kwargs: { enable_thinking: false }
      }),
      signal: controller.signal
    });
    if (!response.ok) throw new Error(`LLM_HTTP_${response.status}`);
    const payload = await response.json();
    const text = payload?.choices?.[0]?.message?.content;
    if (!text || typeof text !== 'string') throw new Error('LLM_EMPTY_REPLY');
    return text.trim();
  } finally {
    clearTimeout(timer);
  }
}

const translateCache = new Map();
const TRANSLATE_CACHE_MAX = 400;
const TRANSLATE_CACHE_MS = 60 * 60 * 1000;
app.post('/api/translate', auth, async (req, res) => {
  if (!rateLimit(`translate:${req.user.id}`, 40, 60 * 1000)) {
    return res.status(429).json({ error: '翻译请求过于频繁，请稍后再试' });
  }
  const target = req.body?.target === 'en' ? 'en' : req.body?.target === 'zh' ? 'zh' : null;
  if (!target) return res.status(400).json({ error: '目标语言不支持' });
  let text = String(req.body?.text || '');
  const messageId = String(req.body?.messageId || '');
  if (messageId) {
    const message = data.messages.find((item) => item.id === messageId);
    if (!message) return res.status(404).json({ error: '消息不存在' });
    const conv = data.conversations.find((item) => item.id === message.conversationId);
    if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权翻译该消息' });
    if (message.recalled) return res.status(400).json({ error: '已撤回的消息不能翻译' });
    if (message.burnAfterRead) return res.status(400).json({ error: '阅后即焚消息不支持翻译' });
    // 普通消息始终以服务端原文为准，避免客户端伪造内容。
    if (!message.encrypted) text = message.content;
  }
  text = text.trim();
  if (!text) return res.status(400).json({ error: '暂无可翻译的文字内容' });
  if (text.length > 10000) return res.status(413).json({ error: '消息内容过长，无法翻译' });
  const targetName = target === 'en' ? 'English' : '简体中文';
  const translateKey = `${target}\n${text}`;
  const cachedTranslation = translateCache.get(translateKey);
  if (cachedTranslation && cachedTranslation.expiresAt > Date.now()) {
    return res.json({ translatedText: cachedTranslation.text, target, cached: true });
  }
  try {
    const translated = await callAiText({
      system: [
        `You are a professional translator. Translate the user's message into ${targetName}.`,
        'Preserve meaning, tone, names, numbers, URLs, mentions, line breaks and markdown-like formatting.',
        'Return only the translated text. Do not explain, quote, summarize, add notes or answer the message.',
        'If the source is already in the target language, return it unchanged.'
      ].join(' '),
      userText: text,
      temperature: 0.15,
      maxTokens: 3000,
      timeoutMs: 45000
    });
    if (translateCache.size >= TRANSLATE_CACHE_MAX) {
      const oldest = translateCache.keys().next().value;
      if (oldest !== undefined) translateCache.delete(oldest);
    }
    translateCache.set(translateKey, { text: translated, expiresAt: Date.now() + TRANSLATE_CACHE_MS });
    res.json({ translatedText: translated, target, cached: false });
  } catch (error) {
    console.error('[wepo] 消息翻译失败', error.message);
    res.status(502).json({ error: '翻译暂时不可用，请稍后再试' });
  }
});

async function callAssistant(user, text) {
  const baseUrl = process.env.LLM_BASE_URL;
  const apiKey = process.env.LLM_API_KEY;
  const model = process.env.LLM_MODEL || 'deepseek-v4.1-flash';
  if (!baseUrl || !apiKey) throw new Error('LLM_NOT_CONFIGURED');

  const today = dateKey();
  const pending = data.approvals.filter(
    (a) =>
      a.status === 'pending' &&
      a.steps.some((s) => (s.status === 'current' || s.status === 'pending') && s.approverId === user.id)
  );
  const attendance = data.attendance.find((a) => a.userId === user.id && a.date === today);
  const nextMeeting = data.meetings
    .filter((m) => m.status !== 'ended' && new Date(m.start).getTime() >= Date.now() - 30 * 60000)
    .sort((a, b) => new Date(a.start) - new Date(b.start))[0];
  const unread = data.messages.filter(
    (m) => visibleMessagesFor(user, m.conversationId, [m]).length > 0 &&
      m.senderId !== user.id && !m.readBy.includes(user.id) && !m.recalled &&
      !(Number.isFinite(Date.parse(user.readCursors?.[m.conversationId] || '')) &&
        Date.parse(m.createdAt) <= Date.parse(user.readCursors[m.conversationId]))
  ).length;
  const announcements = data.announcements
    .filter((a) => a.scope === '全员' || a.scope === deptNameOf(user.deptId))
    .slice(0, 3)
    .map((a) => a.title)
    .join('；');

  const nowText = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false
  }).format(new Date());

  const context = [
    `当前北京时间：${nowText}。`,
    `当前用户：${user.name}，职位：${user.title}，部门：${deptNameOf(user.deptId)}。`,
    `待办审批 ${pending.length} 条：${pending.slice(0, 3).map((a) => a.title).join('、') || '无'}。`,
    `今日考勤：${attendance?.clockIn ? `${attendance.clockIn} 上班，状态 ${attendance.status}` : '尚未打卡'}。`,
    `未读消息：${unread} 条。`,
    `下一场会议：${nextMeeting ? `${nextMeeting.title}，房间号 ${nextMeeting.roomCode}` : '暂无'}。`,
    `近期公告：${announcements || '无'}。`
  ].join('\n');

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 25000);
  try {
    const response = await fetch(`${baseUrl.replace(/\/$/, '')}/v1/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${apiKey}`
      },
      body: JSON.stringify({
        model,
        messages: [
          {
            role: 'system',
            content:
              '你是 WEPO 内部 OA 智能助手。根据下面的实时业务数据回答用户问题，使用简洁中文，最多 220 字。' +
              '不要编造数据；如果信息不足，明确说明并建议用户到对应模块查看。\n\n' +
              context
          },
          { role: 'user', content: String(text).slice(0, 2000) }
        ],
        temperature: 0.3,
        max_completion_tokens: 600,
        chat_template_kwargs: { enable_thinking: false }
      }),
      signal: controller.signal
    });
    if (!response.ok) throw new Error(`LLM_HTTP_${response.status}`);
    const payload = await response.json();
    const reply = payload?.choices?.[0]?.message?.content;
    if (!reply || typeof reply !== 'string') throw new Error('LLM_EMPTY_REPLY');
    return reply.trim();
  } finally {
    clearTimeout(timer);
  }
}

app.post('/api/assistant', auth, async (req, res) => {
  if (!rateLimit(`assistant:${req.user.id}`, 30, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  const text = String(req.body?.message || '').trim().slice(0, 2000);
  if (!text) return res.status(400).json({ error: '请输入内容' });
  try {
    const reply = await callAssistant(req.user, text);
    res.json({ reply });
  } catch (error) {
    console.error('[wepo] 助手调用失败', error.message);
    res.status(502).json({ error: '助手暂时不可用，请稍后再试' });
  }
});

/* ------------------------------ WEPO Agent 智能助手（工具调用） ------------------------------ */

function assistantResolveUsers(user, query) {
  const q = String(query || '').trim();
  if (!q) return [];
  const lower = q.toLowerCase();
  const pool = data.users.filter((u) => u.role !== 'bot' && u.id !== user.id && (u.status || 'active') !== 'frozen');
  const exact = pool.filter((u) =>
    u.id === q || u.name === q || u.username.toLowerCase() === lower || u.employeeNo === q || (u.phone && u.phone === q)
  );
  if (exact.length) return exact;
  return pool.filter((u) =>
    u.name.includes(q) || u.username.toLowerCase().includes(lower) || u.employeeNo.toLowerCase().includes(lower) ||
    (!['admin', 'exec'].includes(user.role) && u.settings?.phoneVisible && String(u.phone || '').includes(q))
  ).slice(0, 10);
}

function assistantBriefUser(user, viewer) {
  if (!user) return null;
  const profile = publicUser(user, viewer);
  return {
    id: profile.id,
    name: profile.name,
    title: profile.title,
    dept: deptNameOf(profile.deptId),
    employeeNo: profile.employeeNo,
    role: profile.role,
    online: Boolean(profile.online),
    isFriend: friendshipOf(viewer.id, user.id)
  };
}

function assistantResolveConversation(user, args = {}) {
  const visible = visibleConversations(user.id);
  if (args.conversationId) {
    const conv = visible.find((c) => c.id === String(args.conversationId));
    if (conv) return { conv };
    return { error: '找不到指定会话或无权访问' };
  }
  const groupName = String(args.groupName || args.name || '').trim();
  if (groupName) {
    const matches = visible.filter((c) => c.type === 'group' && c.name.includes(groupName));
    if (matches.length === 1) return { conv: matches[0] };
    if (matches.length > 1) return { error: `找到多个群聊：${matches.slice(0, 5).map((c) => c.name).join('、')}，请说明具体群名` };
  }
  const peerName = String(args.peerName || args.contactName || '').trim();
  if (peerName) {
    const target = assistantResolveUsers(user, peerName)[0];
    if (!target) return { error: `找不到成员「${peerName}」` };
    const conv = visible.find((c) => c.type === 'direct' && c.memberIds.includes(target.id));
    if (conv) return { conv, peer: target };
    return { error: `你与「${target.name}」还没有单聊会话`, target };
  }
  return { error: '请提供 conversationId、群名 groupName 或对方姓名 peerName' };
}

function assistantFindApproval(args = {}) {
  if (args.id) return data.approvals.find((a) => a.id === String(args.id)) || null;
  const title = String(args.title || args.query || '').trim();
  if (!title) return null;
  const matches = data.approvals.filter((a) => a.title.includes(title));
  return matches.length === 1 ? matches[0] : null;
}

function assistantFindDocument(args = {}) {
  if (args.id) return data.documents.find((d) => d.id === String(args.id)) || null;
  const key = String(args.docNo || args.title || args.query || '').trim();
  if (!key) return null;
  const matches = data.documents.filter((d) => d.id === key || d.docNo === key || d.title.includes(key));
  return matches.length === 1 ? matches[0] : null;
}

function assistantClock(user, args = {}) {
  const kind = args.type === 'out' ? 'out' : 'in';
  const field = args.field !== false;
  const latitude = Number(args.latitude);
  const longitude = Number(args.longitude);
  const accuracy = Number(args.accuracy) || null;
  let distance = null;
  if (Number.isFinite(latitude) && Number.isFinite(longitude)) {
    distance = Math.round(distanceMeters(latitude, longitude, OFFICE_LAT, OFFICE_LNG));
    if (!field && distance > ATTENDANCE_RADIUS) {
      return { ok: false, error: `当前距离办公区 ${distance} 米，超出打卡范围；可使用外勤打卡` };
    }
  }
  const today = dateKey();
  let record = data.attendance.find((a) => a.userId === user.id && a.date === today);
  const nowTime = new Date().toTimeString().slice(0, 5);
  if (!record) {
    record = {
      id: 'att-' + randomUUID().slice(0, 8),
      userId: user.id,
      date: today,
      clockIn: null,
      clockOut: null,
      status: '正常',
      location: '',
      method: ''
    };
    data.attendance.push(record);
  }
  if (kind === 'in') {
    if (record.clockIn) return { ok: true, duplicate: true, record };
    record.clockIn = nowTime;
    record.status = nowTime > '09:00' ? '迟到' : '正常';
  } else {
    if (!record.clockIn) return { ok: false, error: '请先打上班卡，再打下班卡' };
    if (record.clockOut) return { ok: true, duplicate: true, record };
    record.clockOut = nowTime;
    record.status = record.status === '迟到' ? '迟到' : '正常';
  }
  record.location = distance !== null
    ? `重庆总部 · 距办公区 ${distance} 米`
    : (args.location ? String(args.location).slice(0, 80) : 'AI 助手代为打卡');
  record.method = distance !== null ? `GPS${accuracy ? ` ±${Math.round(accuracy)}m` : ''}` : 'AI 助手';
  audit(user.id, 'AI 助手打卡', `${record.date} ${nowTime} · ${kind === 'in' ? '上班' : '下班'}`, '');
  store.persist();
  return { ok: true, record, distance };
}

function assistantCorrectAttendance(user, args = {}) {
  const date = String(args.date || args.day || dateKey()).trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return { ok: false, error: '日期格式应为 YYYY-MM-DD' };
  const target = Date.parse(`${date}T00:00:00+08:00`);
  if (!Number.isFinite(target)) return { ok: false, error: '日期无效' };
  const todayStart = Date.parse(`${dateKey()}T00:00:00+08:00`);
  if (target > todayStart) return { ok: false, error: '不能为未来日期补卡' };
  if (todayStart - target > 90 * 86400000) return { ok: false, error: '仅支持补最近 90 天内的考勤卡' };
  const kind = args.type === 'out' || args.kind === 'out' ? 'out' : 'in';
  const rawTime = String(args.time || new Date().toTimeString().slice(0, 5)).trim();
  const match = /^(\d{1,2}):(\d{2})$/.exec(rawTime);
  if (!match) return { ok: false, error: '时间格式应为 HH:MM' };
  const time = `${match[1].padStart(2, '0')}:${match[2]}`;
  const reason = String(args.reason || '忘记打卡').slice(0, 120);
  let record = data.attendance.find((a) => a.userId === user.id && a.date === date);
  if (!record) {
    record = {
      id: 'att-' + randomUUID().slice(0, 8),
      userId: user.id,
      date,
      clockIn: null,
      clockOut: null,
      status: '正常',
      location: '',
      method: ''
    };
    data.attendance.push(record);
  }
  if (kind === 'in') {
    record.clockIn = time;
    record.status = time > '09:00' ? '迟到' : '正常';
  } else {
    record.clockOut = time;
    if (!record.clockIn) record.status = '补卡';
  }
  record.method = '补卡';
  record.location = `补卡 · ${reason}`;
  record.correction = { at: new Date().toISOString(), by: user.id, type: kind, time, reason };
  audit(user.id, 'AI 助手考勤补卡', `${date} ${kind === 'in' ? '上班' : '下班'} ${time} · ${reason}`, '');
  store.persist();
  for (const admin of data.users.filter((u) => ['admin', 'exec'].includes(u.role) && u.id !== user.id).slice(0, 5)) {
    notify(admin.id, { type: 'attendance', title: `考勤补卡：${user.name}`, body: `${date} ${kind === 'in' ? '上班' : '下班'}卡补为 ${time} · ${reason}`, link: '/attendance' });
  }
  return { ok: true, record };
}

/* ------------------------------ 远程定位核心逻辑 ------------------------------ */

const LOCATION_REQUEST_TTL_MS = 24 * 60 * 60 * 1000;

function publicLocationRequest(r) {
  if (!r) return null;
  return {
    id: r.id,
    targetId: r.targetId,
    targetName: r.targetName,
    requestedBy: r.requestedBy,
    requesterName: r.requesterName || userById(r.requestedBy)?.name || '',
    note: r.note || '',
    status: r.status,
    error: r.error || null,
    createdAt: r.createdAt || null,
    updatedAt: r.updatedAt || null,
    expiresAt: r.expiresAt || null,
    deliveredAt: r.deliveredAt || null,
    revokedAt: r.revokedAt || null,
    report: r.report || null
  };
}

function cleanLocationText(value, max = 160) {
  return String(value ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, max);
}

function cleanLocationNumber(value) {
  if (value === null || value === undefined || value === '') return null;
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

function cleanLocationInt(value, min, max) {
  const n = cleanLocationNumber(value);
  if (n === null) return null;
  return Math.min(max, Math.max(min, Math.round(n)));
}

/** 只接受白名单字段，避免客户端上报任意结构污染数据。 */
function sanitizeLocationReport(body = {}) {
  const lat = cleanLocationNumber(body.lat ?? body.latitude);
  const lng = cleanLocationNumber(body.lng ?? body.longitude);
  const hasCoords = lat !== null && lng !== null && Math.abs(lat) <= 90 && Math.abs(lng) <= 180;
  const error = cleanLocationText(body.error, 200) || null;
  if (!hasCoords && !error) return null;
  const batteryRaw = body.battery && typeof body.battery === 'object' ? body.battery : {};
  const wifiRaw = body.wifi && typeof body.wifi === 'object' ? body.wifi : {};
  const networkRaw = body.network && typeof body.network === 'object' ? body.network : {};
  const deviceRaw = body.device && typeof body.device === 'object' ? body.device : {};
  const capturedAt = cleanLocationText(body.capturedAt, 40) || new Date().toISOString();
  return {
    ok: hasCoords,
    error,
    lat: hasCoords ? lat : null,
    lng: hasCoords ? lng : null,
    accuracy: hasCoords ? cleanLocationNumber(body.accuracy) : null,
    altitude: hasCoords ? cleanLocationNumber(body.altitude) : null,
    speed: hasCoords ? cleanLocationNumber(body.speed) : null,
    bearing: hasCoords ? cleanLocationNumber(body.bearing) : null,
    provider: cleanLocationText(body.provider, 24) || null,
    address: cleanLocationText(body.address, 240) || null,
    capturedAt,
    capturedAtMs: Date.parse(capturedAt) || Date.now(),
    battery: {
      level: cleanLocationInt(batteryRaw.level, 0, 100),
      charging: batteryRaw.charging === true,
      status: cleanLocationText(batteryRaw.status, 24) || null,
      temperature: cleanLocationNumber(batteryRaw.temperature),
      voltage: cleanLocationNumber(batteryRaw.voltage)
    },
    wifi: {
      connected: wifiRaw.connected === true,
      ssid: cleanLocationText(wifiRaw.ssid, 80) || null,
      bssid: cleanLocationText(wifiRaw.bssid, 40) || null,
      rssi: cleanLocationNumber(wifiRaw.rssi),
      ip: cleanLocationText(wifiRaw.ip, 60) || null,
      linkSpeed: cleanLocationNumber(wifiRaw.linkSpeed)
    },
    network: {
      type: cleanLocationText(networkRaw.type, 24) || 'unknown',
      airplaneMode: networkRaw.airplaneMode === true,
      validated: networkRaw.validated !== false
    },
    device: {
      brand: cleanLocationText(deviceRaw.brand, 40) || null,
      model: cleanLocationText(deviceRaw.model, 60) || null,
      manufacturer: cleanLocationText(deviceRaw.manufacturer, 40) || null,
      android: cleanLocationText(deviceRaw.android, 24) || null,
      sdk: cleanLocationInt(deviceRaw.sdk, 0, 100),
      screenOn: deviceRaw.screenOn === true,
      locked: deviceRaw.locked === true,
      ringerMode: cleanLocationText(deviceRaw.ringerMode, 16) || null,
      appVersion: cleanLocationText(deviceRaw.appVersion, 24) || null,
      deviceName: cleanLocationText(deviceRaw.deviceName, 80) || null
    },
    ip: '',
    reportedAt: new Date().toISOString()
  };
}

function createLocationRequest(requester, target, note = '', ip = '') {
  const nowIso = new Date().toISOString();
  // 同一成员已有待处理定位时直接复用并重新推送，避免重复请求/历史记录被覆盖
  const existing = data.locationRequests.find((item) => item.targetId === target.id && item.status === 'pending');
  if (existing) {
    const nextNote = String(note || '').trim().slice(0, 200);
    if (nextNote) existing.note = nextNote;
    existing.updatedAt = nowIso;
    store.persist();
    sendToUsers([target.id], { type: 'location:request', request: publicLocationRequest(existing) });
    return existing;
  }
  // 定位请求不再自动失效：只有成员上报或管理员手动撤销后才会结束
  const request = {
    id: 'loc-' + randomUUID().slice(0, 10),
    targetId: target.id,
    targetName: target.name,
    requestedBy: requester.id,
    requesterName: requester.name,
    note: String(note || '').trim().slice(0, 200),
    status: 'pending',
    error: null,
    createdAt: nowIso,
    updatedAt: nowIso,
    expiresAt: null,
    deliveredAt: null,
    revokedAt: null,
    report: null
  };
  data.locationRequests.unshift(request);
  if (data.locationRequests.length > 500) data.locationRequests.length = 500;
  store.persist();
  audit(requester.id, '发起远程定位', `${target.name}${request.note ? ` · ${request.note}` : ''}`, ip);
  // 在线成员通过 WS 立即收到；离线成员上线时由服务端补推，同时客户端上线也会主动拉取 pending
  sendToUsers([target.id], { type: 'location:request', request: publicLocationRequest(request) });
  return request;
}

function completeLocationRequest(request, report, ip = '') {
  const nowIso = new Date().toISOString();
  report.ip = ip || report.ip || '';
  request.status = report.ok ? 'delivered' : 'failed';
  request.error = report.error || null;
  request.deliveredAt = nowIso;
  request.report = report;
  const latest = {
    userId: request.targetId,
    targetName: request.targetName,
    requestId: request.id,
    ...report,
    reportedAt: nowIso
  };
  if (report.ok) data.locations[request.targetId] = latest;
  store.persist();
  audit(request.targetId, report.ok ? '上报远程定位' : '远程定位上报失败', request.targetName, ip);
  const adminIds = data.users.filter((u) => u.role === 'admin' || u.role === 'exec').map((u) => u.id);
  sendToUsers([...new Set([request.requestedBy, ...adminIds].filter(Boolean))], {
    type: 'location:report',
    request: publicLocationRequest(request),
    location: report.ok ? latest : (data.locations[request.targetId] || null)
  });
  return request;
}

/* ------------------------------ 远程定位接口 ------------------------------ */

app.post('/api/location/request', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可发起远程定位' });
  if (!rateLimit(`location-request:${req.user.id}`, 30, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  const targetId = String(req.body?.userId || '').trim();
  const target = userById(targetId);
  if (!target || target.role === 'bot') return res.status(404).json({ error: '成员不存在' });
  if (target.id === req.user.id) return res.status(400).json({ error: '不能对自己发起远程定位' });
  const request = createLocationRequest(req.user, target, req.body?.note, clientIp(req));
  const online = Boolean(sockets.has(target.id) || target.online);
  res.json({ request: publicLocationRequest(request), online });
});

app.get('/api/location/requests', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可查看远程定位' });
  const targetId = String(req.query.userId || req.query.targetId || '').trim();
  const limit = Math.min(100, Math.max(1, Number(req.query.limit) || 20));
  const list = data.locationRequests.filter((r) => !targetId || r.targetId === targetId).slice(0, limit);
  res.json({
    requests: list.map(publicLocationRequest),
    location: targetId ? (data.locations[targetId] || null) : null,
    online: targetId ? Boolean(sockets.has(targetId) || userById(targetId)?.online) : null
  });
});

// 管理员手动撤销定位请求（仅撤销未完成的请求）
app.post('/api/location/requests/:id/revoke', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可撤销远程定位' });
  const request = data.locationRequests.find((r) => r.id === req.params.id);
  if (!request) return res.status(404).json({ error: '定位请求不存在' });
  if (request.status === 'delivered') return res.status(409).json({ error: '该定位已上报，无需撤销' });
  if (request.status === 'pending' || request.status === 'failed') {
    request.status = 'revoked';
    request.revokedAt = new Date().toISOString();
    store.persist();
    audit(req.user.id, '撤销远程定位', request.targetName || request.targetId, clientIp(req));
    sendToUsers([request.targetId], { type: 'location:revoked', requestId: request.id });
  }
  res.json({ request: publicLocationRequest(request) });
});

app.get('/api/location/pending', auth, (req, res) => {
  const requests = data.locationRequests
    .filter((r) => r.targetId === req.user.id && r.status === 'pending')
    .map(publicLocationRequest);
  res.json({ requests });
});

app.post('/api/location/report', auth, (req, res) => {
  if (!rateLimit(`location-report:${req.user.id}`, 20, 60 * 1000)) {
    return res.status(429).json({ error: '上报过于频繁，请稍后再试' });
  }
  const requestId = String(req.body?.requestId || '').trim();
  const request = data.locationRequests.find((r) => r.id === requestId);
  if (!request) return res.status(404).json({ error: '定位请求不存在' });
  if (request.targetId !== req.user.id) return res.status(403).json({ error: '无权响应此定位请求' });
  const now = Date.now();
  if (request.status === 'revoked') return res.status(410).json({ error: '定位请求已被管理员撤销' });
  if (request.status === 'expired') return res.status(410).json({ error: '定位请求已失效' });
  if (request.status === 'delivered') {
    // 网络抖动导致客户端重试：短时间内允许用同一次上报覆盖
    if (Date.parse(request.deliveredAt || '') && now - Date.parse(request.deliveredAt) <= 120000) {
      const retryReport = sanitizeLocationReport(req.body || {});
      if (retryReport) completeLocationRequest(request, retryReport, clientIp(req));
      return res.json({ ok: true, requestId: request.id, status: request.status });
    }
    return res.status(409).json({ error: '该定位请求已完成，请重新发起' });
  }
  const report = sanitizeLocationReport(req.body || {});
  if (!report) return res.status(400).json({ error: '缺少有效的位置信息' });
  completeLocationRequest(request, report, clientIp(req));
  res.json({ ok: true, requestId: request.id, status: request.status });
});

function assistantSendMessage(user, args = {}) {
  const text = String(args.text || args.message || '').trim().slice(0, 5000);
  if (!text) return { ok: false, error: '消息内容不能为空' };
  let conv = null;
  if (args.conversationId) {
    conv = data.conversations.find((c) => c.id === String(args.conversationId) && conversationVisibleTo(c, user.id));
    if (!conv) return { ok: false, error: '找不到该会话或无权发送' };
  } else if (args.groupName) {
    const found = data.conversations.filter((c) => c.type === 'group' && conversationVisibleTo(c, user.id) && c.name.includes(String(args.groupName)));
    if (found.length === 0) return { ok: false, error: `找不到群聊「${args.groupName}」` };
    if (found.length > 1) return { ok: false, error: `找到多个群聊：${found.slice(0, 5).map((c) => c.name).join('、')}` };
    conv = found[0];
  } else {
    const query = String(args.to || args.toName || args.name || '').trim();
    if (!query) return { ok: false, error: '请提供接收人姓名或会话 ID' };
    const target = assistantResolveUsers(user, query)[0] || data.users.find((u) => u.id === query && u.role !== 'bot');
    if (!target) return { ok: false, error: `找不到成员「${query}」` };
    const relationError = directRelationError(user.id, target.id);
    if (relationError) return { ok: false, error: relationError.error, code: relationError.code };
    conv = data.conversations.find((c) => c.type === 'direct' && c.memberIds.length === 2 && c.memberIds.includes(user.id) && c.memberIds.includes(target.id));
    if (!conv) {
      conv = {
        id: 'c' + randomUUID().slice(0, 8),
        type: 'direct',
        name: target.name,
        ownerId: user.id,
        memberIds: [user.id, target.id],
        memberCount: 2,
        description: '',
        pinned: [],
        muted: [],
        createdAt: new Date().toISOString()
      };
      data.conversations.unshift(conv);
    } else if (Array.isArray(conv.hiddenFor) && conv.hiddenFor.includes(user.id)) {
      conv.hiddenFor = conv.hiddenFor.filter((id) => id !== user.id);
    }
  }
  const message = {
    id: 'm' + randomUUID().slice(0, 10),
    conversationId: conv.id,
    senderId: user.id,
    type: 'text',
    content: text,
    meta: { assistant: true },
    createdAt: new Date().toISOString(),
    readBy: [user.id],
    recalled: false,
    replyTo: null,
    encrypted: false,
    iv: null,
    e2e: null
  };
  data.messages.push(message);
  if (data.messages.length > 200000) data.messages = data.messages.slice(-150000);
  store.persist();
  const targets = [...new Set([...conversationMembers(conv), user.id, ...(conv.memberIds || [])])].filter(Boolean);
  sendToUsers(targets, { type: 'message:new', message, conversationId: conv.id });
  audit(user.id, 'AI 助手发送消息', `${conv.name} · ${text.slice(0, 40)}`, '');
  return { ok: true, messageId: message.id, conversationId: conv.id, conversationName: conv.name };
}

async function executeAssistantTool(name, args, user, ctx) {
  const labelMap = {
    search_users: '查找成员',
    get_my_overview: '读取个人概览',
    list_conversations: '读取会话列表',
    get_chat_history: '读取聊天记录',
    send_message: '发送消息',
    list_approvals: '读取审批',
    act_on_approval: '处理审批',
    list_documents: '读取公文',
    act_on_document: '处理公文',
    list_announcements: '读取公告',
    read_announcement: '标记公告已读',
    get_friends: '读取好友',
    add_friend: '添加好友',
    respond_friend_request: '处理好友申请',
    manage_block: '管理黑名单',
    get_attendance: '读取考勤',
    clock_attendance: '考勤打卡',
    correct_attendance: '考勤补卡',
    list_todos: '读取待办',
    create_todo: '创建待办',
    toggle_todo: '更新待办',
    list_events: '读取日程',
    create_event: '创建日程',
    call_user: '发起通话',
    clear_cache: '清理缓存',
    open_page: '打开页面',
    get_user_detail: '读取成员资料',
    list_departments: '读取部门',
    list_meetings: '读取会议',
    list_drive: '读取云盘',
    create_approval: '发起审批',
    request_location: '发起远程定位',
    get_location: '查询成员位置',
    admin_stats: '读取管理统计',
    admin_list_audit: '读取审计日志',
    admin_update_user: '修改成员'
  };
  const title = labelMap[name] || name;
  const finish = (ok, message, extra = {}) => {
    if (extra.mutated) ctx.mutated = true;
    if (extra.clientAction) ctx.clientActions.push(extra.clientAction);
    const action = { tool: name, title, ok, detail: String(message || '').slice(0, 500) };
    ctx.actions.push(action);
    return { ok, title, message: action.detail, ...extra };
  };

  try {
    if (name === 'search_users') {
      const users = assistantResolveUsers(user, args.query || args.name || '');
      return finish(users.length > 0, users.length ? `找到 ${users.length} 位成员` : '未找到匹配成员', {
        data: { users: users.map((u) => assistantBriefUser(u, user)) }
      });
    }
    if (name === 'get_my_overview') {
      const today = dateKey();
      const attendance = data.attendance.find((a) => a.userId === user.id && a.date === today) || null;
      const pendingApprovals = data.approvals.filter((a) => a.status === 'pending' && a.steps.some((s) => (s.status === 'current' || s.status === 'pending') && (s.approverId === user.id || user.role === 'admin')));
      const pendingDocs = visibleDocumentsFor(user).filter((d) => {
        if (['已归档', '已签发', '已退回'].includes(d.status)) return false;
        const step = d.steps.find((s) => s.status === 'current' || s.status === 'waiting');
        return step && (step.userId === user.id || user.role === 'admin');
      });
      const todos = data.todos.filter((t) => t.ownerId === user.id && !t.done);
      const todayEvents = data.events.filter((e) => dateKey(new Date(e.start)) === today);
      const meetings = data.meetings.filter((m) => meetingVisibleTo(m, user) && m.status !== 'ended' && new Date(m.start).getTime() >= Date.now() - 30 * 60000).slice(0, 5);
      const unreadNotifications = data.notifications.filter((n) => n.userId === user.id && !n.read).length;
      ctx.overview = { attendance, pendingApprovals: pendingApprovals.length, pendingDocs: pendingDocs.length, todos: todos.length };
      return finish(true, '已读取个人概览', {
        data: {
          now: new Date().toISOString(),
          profile: assistantBriefUser(user, user),
          phone: publicUser(user, user).phone,
          email: user.email,
          attendance,
          pendingApprovals: pendingApprovals.slice(0, 5).map((a) => ({ id: a.id, title: a.title, type: a.type })),
          pendingDocuments: pendingDocs.slice(0, 5).map((d) => ({ id: d.id, title: d.title, docNo: d.docNo, status: d.status })),
          openTodos: todos.slice(0, 10).map((t) => ({ id: t.id, title: t.title, priority: t.priority, due: t.due })),
          todayEvents: todayEvents.map((e) => ({ id: e.id, title: e.title, start: e.start, end: e.end, location: e.location })),
          upcomingMeetings: meetings.map((m) => ({ id: m.id, title: m.title, start: m.start, roomCode: m.roomCode })),
          unreadNotifications
        }
      });
    }
    if (name === 'list_conversations') {
      const list = visibleConversations(user.id).map((conv) => {
        const msgs = visibleMessagesFor(user, conv.id, data.messages).filter((m) => m.conversationId === conv.id);
        const last = msgs[msgs.length - 1];
        const peer = conv.type === 'direct' ? userById(conv.memberIds.find((id) => id !== user.id)) : null;
        return {
          id: conv.id,
          type: conv.type,
          name: conv.type === 'direct' ? (peer?.name || conv.name) : conv.name,
          memberCount: conv.memberCount || conv.memberIds?.length || 0,
          unread: unreadCountsFor(user, [conv])[conv.id] || 0,
          lastMessage: last ? `${userById(last.senderId)?.name || (last.senderId === user.id ? '我' : '成员')}：${last.recalled ? '[已撤回]' : last.burnAfterRead ? (last.burned ? '[阅后即焚消息已销毁]' : '[阅后即焚消息]') : last.encrypted ? '[加密消息]' : String(last.content || '').slice(0, 60)}` : '',
          lastTime: last?.createdAt || conv.createdAt
        };
      }).sort((a, b) => Date.parse(b.lastTime || 0) - Date.parse(a.lastTime || 0)).slice(0, 30);
      return finish(true, `共 ${list.length} 个会话`, { data: { conversations: list } });
    }
    if (name === 'get_chat_history') {
      const resolved = assistantResolveConversation(user, args);
      if (!resolved.conv) return finish(false, resolved.error || '找不到会话');
      const conv = resolved.conv;
      const limit = Math.min(120, Math.max(5, Number(args.limit) || 50));
      const list = visibleMessagesFor(user, conv.id, data.messages)
        .filter((m) => m.conversationId === conv.id)
        .sort((a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt))
        .slice(-limit);
      const messages = list.map((m) => ({
        sender: m.senderId === user.id ? '我' : (userById(m.senderId)?.name || '成员'),
        time: m.createdAt,
        type: m.type,
        content: m.recalled
          ? '[已撤回]'
          : m.burnAfterRead
            ? (m.burned ? '[阅后即焚消息已销毁]' : '[阅后即焚消息，正文不可预览]')
            : m.encrypted
            ? '[端到端加密消息，服务器无法读取明文；请结合客户端本地上下文中的明文进行总结]'
            : (m.type === 'text'
                ? m.content
                : m.type === 'voice'
                  ? `[语音 ${m.meta?.duration || ''}秒]${m.transcript ? ` 转写：${m.transcript}` : ''}`
                  : m.type === 'image' ? '[图片]'
                    : m.type === 'video' ? '[视频]'
                      : m.type === 'file' ? `[文件] ${m.meta?.name || ''}`
                        : `[${m.type}] ${m.meta?.title || m.meta?.desc || m.content || ''}`)
      }));
      const peer = conv.type === 'direct' ? userById(conv.memberIds.find((id) => id !== user.id)) : null;
      return finish(true, `已读取「${conv.type === 'direct' ? peer?.name || conv.name : conv.name}」最近 ${messages.length} 条消息`, {
        data: {
          conversationId: conv.id,
          name: conv.type === 'direct' ? (peer?.name || conv.name) : conv.name,
          type: conv.type,
          encryptedNote: messages.some((m) => m.content.includes('端到端加密')),
          messages
        }
      });
    }
    if (name === 'send_message') {
      const result = assistantSendMessage(user, args);
      return finish(result.ok, result.ok ? `已发送给「${result.conversationName}」` : result.error, result);
    }
    if (name === 'list_approvals') {
      const scope = String(args.scope || 'todo');
      const currentIndex = (a) => a.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
      let list = data.approvals || [];
      if (scope === 'todo') {
        list = list.filter((a) => {
          if (a.status !== 'pending') return false;
          const idx = currentIndex(a);
          if (idx < 0) return false;
          return a.steps[idx].approverId === user.id || user.role === 'admin';
        });
      } else if (scope === 'mine') {
        list = list.filter((a) => a.applicantId === user.id);
      } else if (scope === 'done') {
        list = list.filter((a) => a.steps.some((s) => s.approverId === user.id && ['approved', 'rejected'].includes(s.status)));
      }
      list = [...list].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt)).slice(0, 20);
      return finish(true, `共 ${list.length} 条审批（${scope}）`, {
        data: {
          approvals: list.map((a) => {
            const idx = currentIndex(a);
            const step = idx >= 0 ? a.steps[idx] : null;
            return {
              id: a.id,
              title: a.title,
              type: a.type,
              status: a.status,
              amount: a.amount,
              reason: a.reason,
              applicant: userById(a.applicantId)?.name || '',
              currentStep: step ? { index: idx, name: step.name, approver: userById(step.approverId)?.name || '' } : null,
              createdAt: a.createdAt,
              revision: a.revision || 0
            };
          })
        }
      });
    }
    if (name === 'act_on_approval') {
      const instance = assistantFindApproval(args);
      if (!instance) return finish(false, '找不到对应审批，请先查看审批列表确认标题或 ID');
      if (args.id && !data.approvals.some((a) => a.id === instance.id)) return finish(false, '审批不存在');
      const action = String(args.action || 'approve');
      if (action === 'withdraw') {
        if (instance.applicantId !== user.id && user.role !== 'admin') return finish(false, '只能撤回自己发起的审批');
        if (instance.status !== 'pending') return finish(false, '当前状态的审批不能撤回');
        instance.status = 'withdrawn';
        instance.revision = Number(instance.revision || 0) + 1;
        instance.steps = instance.steps.map((s) => (['current', 'pending', 'waiting'].includes(s.status) ? { ...s, status: 'skipped' } : s));
        audit(user.id, 'AI 助手撤回审批', instance.title, '');
        store.persist();
        broadcastApproval(instance);
        return finish(true, `已撤回审批「${instance.title}」`, { mutated: true, data: { approval: instance } });
      }
      if (action === 'resubmit') {
        if (instance.applicantId !== user.id && user.role !== 'admin') return finish(false, '只能重新提交自己发起的审批');
        if (!['rejected', 'withdrawn'].includes(instance.status)) return finish(false, '仅已驳回或已撤回的审批可重新提交');
        const steps = buildApprovalSteps(instance.type, instance.amount, user, [], instance.hrAction?.userId);
        instance.steps = steps;
        instance.status = 'pending';
        instance.revision = Number(instance.revision || 0) + 1;
        audit(user.id, 'AI 助手重新提交审批', instance.title, '');
        store.persist();
        for (const step of steps.filter((s) => s.status === 'pending')) {
          notify(step.approverId, { type: 'approval', title: `审批重新提交：${instance.title}`, body: `${user.name}重新提交了审批`, link: `/approvals/${instance.id}` });
        }
        broadcastApproval(instance);
        return finish(true, `已重新提交审批「${instance.title}」`, { mutated: true, data: { approval: instance } });
      }
      if (!['approve', 'reject'].includes(action)) return finish(false, 'action 仅支持 approve、reject、withdraw、resubmit');
      if (instance.status !== 'pending') return finish(false, `审批当前状态为 ${instance.status}，不能继续处理`);
      const index = instance.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
      const comment = String(args.comment || 'AI 助手代为处理').slice(0, 200);
      if (index < 0) return finish(false, '审批流程已无待处理节点');
      const step = instance.steps[index];
      if (step.approverId !== user.id && user.role !== 'admin') return finish(false, `当前节点属于 ${userById(step.approverId)?.name || '其他审批人'}，你无权处理`);
      instance.revision = Number(instance.revision || 0) + 1;
      step.status = action === 'approve' ? 'approved' : 'rejected';
      step.comment = comment;
      step.time = new Date().toISOString();
      if (action === 'reject') {
        instance.status = 'rejected';
        instance.steps = instance.steps.map((s) => (s.status === 'waiting' ? { ...s, status: 'skipped' } : s));
      } else {
        const next = instance.steps[index + 1];
        if (next) {
          next.status = 'current';
          notify(next.approverId, { type: 'approval', title: `审批待处理：${instance.title}`, body: `${user.name}已通过上一节点`, link: `/approvals/${instance.id}` });
        } else {
          instance.status = 'approved';
          applyApprovedHrAction(instance, user, '');
        }
      }
      audit(user.id, action === 'approve' ? 'AI 助手通过审批' : 'AI 助手驳回审批', instance.title, '');
      store.persist();
      broadcastApproval(instance);
      if (instance.applicantId !== user.id) {
        notify(instance.applicantId, {
          type: 'approval',
          title: `你的审批${instance.status === 'approved' ? '已通过' : instance.status === 'rejected' ? '被驳回' : '有进展'}`,
          body: instance.title,
          link: `/approvals/${instance.id}`
        });
      }
      return finish(true, `已${action === 'approve' ? '通过' : '驳回'}审批「${instance.title}」`, { mutated: true, data: { approval: { id: instance.id, title: instance.title, status: instance.status, steps: instance.steps } } });
    }
    if (name === 'list_documents') {
      const scope = String(args.scope || 'todo');
      let list = visibleDocumentsFor(user);
      if (scope === 'todo') {
        list = list.filter((d) => {
          if (['已退回', '已归档', '已签发'].includes(d.status)) return false;
          const step = d.steps.find((s) => s.status === 'current' || s.status === 'waiting');
          return step && (step.userId === user.id || user.role === 'admin');
        });
      } else if (scope === 'mine') {
        list = list.filter((d) => d.authorId === user.id);
      }
      list = list.slice(0, 20);
      return finish(true, `共 ${list.length} 份公文（${scope}）`, {
        data: {
          documents: list.map((d) => {
            const step = d.steps.find((s) => s.status === 'current' || s.status === 'waiting');
            return {
              id: d.id, docNo: d.docNo, title: d.title, type: d.type, secrecy: d.secrecy, status: d.status,
              author: userById(d.authorId)?.name || '',
              currentStep: step ? { name: step.name, approver: userById(step.userId)?.name || '' } : null,
              createdAt: d.createdAt
            };
          })
        }
      });
    }
    if (name === 'act_on_document') {
      const doc = assistantFindDocument(args);
      if (!doc) return finish(false, '找不到对应公文，请先查看公文列表确认标题、文号或 ID');
      const action = String(args.action || 'approve');
      if (action === 'resubmit') {
        if (doc.authorId !== user.id && user.role !== 'admin') return finish(false, '只能重新提交自己拟稿的公文');
        if (doc.status !== '已退回') return finish(false, '仅已退回的公文可重新提交');
        const author = userById(doc.authorId);
        if (!author) return finish(false, '拟稿人不存在');
        doc.steps = buildDocumentSteps(doc.type, author);
        doc.status = '拟稿';
        doc.signature = null;
        audit(user.id, 'AI 助手重新提交公文', doc.title, '');
        store.persist();
        return finish(true, `已重新提交公文「${doc.title}」`, { mutated: true, data: { document: { id: doc.id, title: doc.title, status: doc.status, steps: doc.steps } } });
      }
      if (!['approve', 'reject'].includes(action)) return finish(false, 'action 仅支持 approve、reject、resubmit');
      if (['已退回', '已归档', 'completed', 'archived', 'rejected'].includes(doc.status)) return finish(false, `公文当前状态为 ${doc.status}，不能继续办理`);
      const index = doc.steps.findIndex((s) => s.status === 'current' || s.status === 'waiting');
      if (index < 0) return finish(false, '公文流程已结束');
      const step = doc.steps[index];
      if (step.userId !== user.id && user.role !== 'admin') return finish(false, `当前节点属于 ${userById(step.userId)?.name || '其他成员'}，你无权处理`);
      if (action === 'approve' && step.name === '签发') {
        return finish(false, '当前为「签发」节点，需要手写签名才能签发；请打开公文页面完成手写签名后再提交');
      }
      const comment = String(args.comment || 'AI 助手代为处理').slice(0, 200);
      step.status = action === 'reject' ? 'rejected' : 'done';
      step.time = new Date().toISOString();
      step.comment = comment;
      if (action === 'reject') {
        doc.status = '已退回';
      } else {
        const next = doc.steps[index + 1];
        if (next) {
          next.status = 'current';
          doc.status = next.name === '归档' ? '待归档'
            : next.name === '签发' ? '待签发'
              : next.name === '批办' ? '待批办'
                : next.name === '拟办' ? '待拟办'
                  : '流转中';
          notify(next.userId, { type: 'document', title: `公文待处理：${doc.title}`, body: `当前节点：${next.name}`, link: `/documents/${doc.id}` });
        } else {
          doc.status = '已归档';
        }
      }
      audit(user.id, action === 'reject' ? 'AI 助手驳回公文' : 'AI 助手流转公文', doc.title, '');
      store.persist();
      return finish(true, `公文「${doc.title}」已${action === 'approve' ? '流转至下一节点' : '退回'}，当前状态：${doc.status}`, {
        mutated: true,
        data: { document: { id: doc.id, title: doc.title, status: doc.status, currentStep: doc.steps.find((s) => s.status === 'current') || null } }
      });
    }
    if (name === 'list_announcements') {
      const list = visibleAnnouncementsFor(user)
        .sort((a, b) => Number(b.pinned) - Number(a.pinned) || Date.parse(b.createdAt) - Date.parse(a.createdAt))
        .slice(0, 10);
      return finish(true, `共 ${list.length} 条公告`, {
        data: {
          announcements: list.map((a) => ({
            id: a.id, title: a.title, category: a.category, scope: a.scope, pinned: a.pinned,
            author: userById(a.authorId)?.name || '', createdAt: a.createdAt, read: a.readBy.includes(user.id),
            summary: String(a.content || '').slice(0, 300)
          }))
        }
      });
    }
    if (name === 'read_announcement') {
      const key = String(args.id || args.title || args.query || '').trim();
      const item = visibleAnnouncementsFor(user).find((a) => a.id === key || (key && a.title.includes(key)));
      if (!item) return finish(false, '找不到对应公告');
      if (!item.readBy.includes(user.id)) {
        item.readBy.push(user.id);
        store.persist();
        audit(user.id, 'AI 助手阅读公告', item.title, '');
      }
      return finish(true, `已查看并标记公告「${item.title}」为已读`, {
        mutated: true,
        data: { id: item.id, title: item.title, content: String(item.content || '').slice(0, 3000), category: item.category, scope: item.scope, createdAt: item.createdAt }
      });
    }
    if (name === 'get_friends') {
      const friends = friendIds(user.id).map((id) => assistantBriefUser(userById(id), user)).filter(Boolean);
      const requests = friendRequestsFor(user.id).filter((r) => r.status === 'pending').map((r) => ({
        id: r.id,
        direction: r.from === user.id ? 'outgoing' : 'incoming',
        user: assistantBriefUser(userById(r.from === user.id ? r.to : r.from), user),
        message: r.message,
        createdAt: r.createdAt
      }));
      return finish(true, `好友 ${friends.length} 人，待处理申请 ${requests.length} 条`, { data: { friends, requests } });
    }
    if (name === 'add_friend') {
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] || data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到该成员，请提供准确姓名或使用 search_users 查询');
      if (friendshipOf(user.id, target.id)) return finish(true, `你们已经是好友`, { data: { target: assistantBriefUser(target, user), already: true } });
      const message = String(args.message || `你好，我是${user.name}`).slice(0, 200);
      const incoming = data.friendRequests.find((r) => r.from === target.id && r.to === user.id && r.status === 'pending');
      if (incoming) {
        incoming.status = 'accepted';
        incoming.updatedAt = new Date().toISOString();
        if (!friendshipOf(incoming.from, incoming.to)) {
          data.friendships.push({ id: 'fs' + randomUUID().slice(0, 10), key: friendKey(incoming.from, incoming.to), userA: incoming.from, userB: incoming.to, createdAt: new Date().toISOString() });
        }
        if (Array.isArray(data.friendRemovals)) {
          data.friendRemovals = data.friendRemovals.filter((r) => !((r.by === incoming.from && r.otherId === incoming.to) || (r.by === incoming.to && r.otherId === incoming.from)));
        }
        for (const [uid, otherId] of [[incoming.from, incoming.to], [incoming.to, incoming.from]]) {
          notify(uid, { type: 'friend', title: '好友申请已通过', body: `${userById(otherId)?.name || '对方'} 已成为你的好友`, link: `/contacts?friend=${otherId}` });
          sendFriendState(uid);
        }
        store.persist();
        return finish(true, `对方已向你发出好友申请，已自动同意并与「${target.name}」成为好友`, { mutated: true, data: { target: assistantBriefUser(target, user), acceptedIncoming: true } });
      }
      const pending = data.friendRequests.find((r) => r.from === user.id && r.to === target.id && r.status === 'pending');
      if (pending) return finish(true, `已向「${target.name}」发送过好友申请，等待对方确认`, { data: { requestId: pending.id } });
      const request = {
        id: 'fr' + randomUUID().slice(0, 10),
        from: user.id,
        to: target.id,
        message,
        status: 'pending',
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString()
      };
      data.friendRequests.unshift(request);
      notify(target.id, { type: 'friend', title: `新的好友申请：${user.name}`, body: message, link: `/contacts?friends=requests&request=${encodeURIComponent(request.id)}` });
      store.persist();
      sendFriendState(user.id);
      sendFriendState(target.id);
      return finish(true, `已向「${target.name}」发送好友申请`, { mutated: true, data: { requestId: request.id, target: assistantBriefUser(target, user) } });
    }
    if (name === 'respond_friend_request') {
      const action = args.action === 'reject' ? 'reject' : 'accept';
      const incoming = friendRequestsFor(user.id).filter((r) => r.from !== user.id && r.status === 'pending')
        .find((r) => (args.requestId && r.id === String(args.requestId)) || (args.name && (userById(r.from)?.name || '').includes(String(args.name))));
      if (!incoming) return finish(false, '找不到待处理的好友申请，请先使用 get_friends 查看申请列表');
      incoming.status = action === 'accept' ? 'accepted' : 'rejected';
      incoming.updatedAt = new Date().toISOString();
      if (action === 'accept') {
        if (!friendshipOf(incoming.from, incoming.to)) {
          data.friendships.push({ id: 'fs' + randomUUID().slice(0, 10), key: friendKey(incoming.from, incoming.to), userA: incoming.from, userB: incoming.to, createdAt: new Date().toISOString() });
        }
        if (Array.isArray(data.friendRemovals)) {
          data.friendRemovals = data.friendRemovals.filter((r) => !((r.by === incoming.from && r.otherId === incoming.to) || (r.by === incoming.to && r.otherId === incoming.from)));
        }
        for (const [uid, otherId] of [[incoming.from, incoming.to], [incoming.to, incoming.from]]) {
          notify(uid, { type: 'friend', title: '好友申请已通过', body: `${userById(otherId)?.name || '对方'} 已成为你的好友`, link: `/contacts?friend=${otherId}` });
          sendFriendState(uid);
        }
      } else {
        store.persist();
        sendFriendState(incoming.from);
        sendFriendState(incoming.to);
        return finish(true, `已拒绝「${userById(incoming.from)?.name || '对方'}」的好友申请`, { mutated: true });
      }
      store.persist();
      return finish(true, `已同意「${userById(incoming.from)?.name || '对方'}」的好友申请，现在可以发消息了`, { mutated: true, data: { friend: assistantBriefUser(userById(incoming.from), user) } });
    }
    if (name === 'manage_block') {
      const action = String(args.action || 'list');
      if (action === 'list') {
        const ids = publicBlockList(user.id);
        return finish(true, `黑名单共 ${ids.length} 人`, { data: { users: ids.map((id) => assistantBriefUser(userById(id), user)).filter(Boolean) } });
      }
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] || data.users.find((u) => u.id === String(args.userId || ''));
      if (!target) return finish(false, '找不到该成员');
      if (action === 'block') {
        const list = blocksList();
        if (!list.some((b) => b.blockerId === user.id && b.blockedId === target.id)) {
          list.push({ blockerId: user.id, blockedId: target.id, createdAt: new Date().toISOString() });
          audit(user.id, 'AI 助手拉黑成员', target.name, '');
          store.persist();
        }
        return finish(true, `已拉黑「${target.name}」`, { mutated: true });
      }
      if (action === 'unblock') {
        data.blocks = blocksList().filter((b) => !(b.blockerId === user.id && b.blockedId === target.id));
        store.persist();
        audit(user.id, 'AI 助手解除拉黑', target.name, '');
        return finish(true, `已解除对「${target.name}」的拉黑`, { mutated: true });
      }
      return finish(false, 'action 仅支持 list、block、unblock');
    }
    if (name === 'get_attendance') {
      const records = data.attendance.filter((a) => a.userId === user.id).sort((a, b) => b.date.localeCompare(a.date)).slice(0, Number(args.limit) || 10);
      const today = records.find((r) => r.date === dateKey()) || null;
      return finish(true, '已读取考勤记录', { data: { today, records } });
    }
    if (name === 'clock_attendance') {
      const result = assistantClock(user, args);
      return finish(result.ok, result.ok ? `${args.type === 'out' ? '下班' : '上班'}打卡成功（${result.record?.[args.type === 'out' ? 'clockOut' : 'clockIn'] || ''}${result.duplicate ? '，已打过卡' : ''}）` : result.error, { ...result, mutated: result.ok });
    }
    if (name === 'correct_attendance') {
      const result = assistantCorrectAttendance(user, args);
      return finish(result.ok, result.ok ? `已为 ${result.record?.date} 补${args.type === 'out' || args.kind === 'out' ? '下班' : '上班'}卡` : result.error, { ...result, mutated: result.ok });
    }
    if (name === 'list_todos') {
      const list = data.todos.filter((t) => t.ownerId === user.id && (args.includeDone ? true : !t.done)).slice(0, 30);
      return finish(true, `共 ${list.length} 条待办`, { data: { todos: list } });
    }
    if (name === 'create_todo') {
      const title = String(args.title || '').trim();
      if (!title) return finish(false, '待办内容不能为空');
      const todo = {
        id: 't' + randomUUID().slice(0, 8),
        title: title.slice(0, 200),
        done: false,
        due: args.due && Number.isFinite(Date.parse(args.due)) ? new Date(args.due).toISOString() : new Date().toISOString(),
        ownerId: user.id,
        priority: ['high', 'medium', 'low'].includes(args.priority) ? args.priority : 'medium',
        related: String(args.related || 'AI 助手').slice(0, 40)
      };
      data.todos.unshift(todo);
      store.persist();
      return finish(true, `已创建待办「${todo.title}」`, { mutated: true, data: { todo } });
    }
    if (name === 'toggle_todo') {
      const todo = data.todos.find((t) => t.ownerId === user.id && (t.id === String(args.id || '') || (args.title && t.title.includes(String(args.title)))));
      if (!todo) return finish(false, '找不到该待办');
      todo.done = typeof args.done === 'boolean' ? args.done : !todo.done;
      store.persist();
      return finish(true, `待办「${todo.title}」已标记为${todo.done ? '完成' : '未完成'}`, { mutated: true, data: { todo } });
    }
    if (name === 'list_events') {
      const from = args.from && Number.isFinite(Date.parse(args.from)) ? Date.parse(args.from) : Date.now() - 86400000;
      const to = args.to && Number.isFinite(Date.parse(args.to)) ? Date.parse(args.to) : Date.now() + 30 * 86400000;
      const list = data.events
        .filter((e) => e.ownerId === user.id || (e.attendees || []).includes(user.id))
        .filter((e) => { const t = Date.parse(e.start); return t >= from && t <= to; })
        .sort((a, b) => Date.parse(a.start) - Date.parse(b.start))
        .slice(0, 30);
      return finish(true, `共 ${list.length} 条日程`, { data: { events: list } });
    }
    if (name === 'create_event') {
      if (!String(args.title || '').trim() || !args.start || !Number.isFinite(Date.parse(args.start))) return finish(false, '请提供日程标题与有效开始时间');
      const start = new Date(args.start);
      const duration = Math.max(15, Number(args.duration) || 60);
      const event = {
        id: 'e' + randomUUID().slice(0, 8),
        title: String(args.title).trim().slice(0, 160),
        start: start.toISOString(),
        end: new Date(start.getTime() + duration * 60000).toISOString(),
        location: String(args.location || '').slice(0, 160),
        ownerId: user.id,
        attendees: [user.id, ...(Array.isArray(args.attendees) ? args.attendees : []).filter((id) => userById(id))],
        type: '日程'
      };
      data.events.push(event);
      store.persist();
      return finish(true, `已创建日程「${event.title}」`, { mutated: true, data: { event } });
    }
    if (name === 'call_user') {
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] || data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到要通话的成员');
      if (target.id === user.id) return finish(false, '不能给自己打电话');
      const mode = args.mode === 'video' ? 'video' : 'audio';
      return finish(true, `正在通过客户端呼叫「${target.name}」（${mode === 'video' ? '视频' : '语音'}通话）`, {
        clientAction: { type: 'start_call', peerId: target.id, peerName: target.name, mode }
      });
    }
    if (name === 'clear_cache') {
      return finish(true, '已通知客户端清理本机临时缓存', { clientAction: { type: 'clear_cache' } });
    }
    if (name === 'open_page') {
      const page = String(args.page || args.route || '').trim();
      const allowed = ['attendance', 'approvals', 'documents', 'announcements', 'notifications', 'meetings', 'calendar', 'settings', 'chat', 'contacts', 'workbench', 'profile', 'help', 'tools', 'drive', 'moments'];
      if (!allowed.includes(page)) return finish(false, `不支持的页面：${page}`);
      return finish(true, `已打开「${page}」页面`, { clientAction: { type: 'open_page', page } });
    }
    if (name === 'get_user_detail') {
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] ||
        data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到该成员');
      const profile = publicUser(target, user);
      const today = dateKey();
      const att = data.attendance.find((a) => a.userId === target.id && a.date === today);
      return finish(true, `已读取「${target.name}」的资料`, {
        data: {
          id: profile.id,
          name: profile.name,
          role: profile.role,
          title: profile.title,
          dept: deptNameOf(profile.deptId),
          employeeNo: profile.employeeNo,
          phone: profile.phone,
          email: profile.email,
          online: Boolean(profile.online),
          status: profile.status,
          joinDate: profile.joinDate,
          isFriend: friendshipOf(user.id, target.id),
          todayAttendance: att || null
        }
      });
    }
    if (name === 'list_departments') {
      const list = data.departments.map((d) => ({
        id: d.id,
        name: d.name,
        parentId: d.parentId || null,
        leader: userById(d.leaderId)?.name || '',
        memberCount: data.users.filter((u) => u.role !== 'bot' && u.deptId === d.id && (u.status || 'active') !== 'frozen').length
      }));
      return finish(true, `共 ${list.length} 个部门`, { data: { departments: list } });
    }
    if (name === 'list_meetings') {
      const now = Date.now();
      const list = data.meetings
        .filter((m) => meetingVisibleTo(m, user))
        .filter((m) => args.all ? true : m.status !== 'ended' && new Date(m.start).getTime() >= now - 30 * 60000)
        .sort((a, b) => new Date(a.start) - new Date(b.start))
        .slice(0, 15)
        .map((m) => ({
          id: m.id,
          title: m.title,
          start: m.start,
          duration: m.duration || 30,
          host: userById(m.hostId)?.name || '',
          roomCode: m.roomCode,
          status: m.status,
          kind: m.kind || 'meeting',
          participantsCount: (m.participants || []).length
        }));
      return finish(true, `共 ${list.length} 场会议`, { data: { meetings: list } });
    }
    if (name === 'list_drive') {
      const q = String(args.query || args.keyword || '').trim().toLowerCase();
      const list = visibleDriveFor(user)
        .filter((item) => !q || String(item.name || '').toLowerCase().includes(q))
        .slice(0, Math.min(50, Number(args.limit) || 20))
        .map((item) => ({
          id: item.id,
          name: item.name,
          type: item.type,
          ext: item.ext || null,
          size: item.size || 0,
          owner: userById(item.ownerId)?.name || '',
          updatedAt: item.updatedAt || item.createdAt || null,
          visibility: item.visibility || 'enterprise'
        }));
      return finish(true, `找到 ${list.length} 个云盘项目`, { data: { items: list } });
    }
    if (name === 'create_approval') {
      const title = String(args.title || '').trim();
      if (!title) return finish(false, '请提供审批标题');
      const type = String(args.type || '通用').trim().slice(0, 20);
      let approvalAmount = null;
      if (args.amount !== undefined && args.amount !== null && args.amount !== '') {
        approvalAmount = Number(args.amount);
        if (!Number.isFinite(approvalAmount) || approvalAmount < 0) return finish(false, '审批金额必须是有效的非负数字');
      }
      const rawApprovers = Array.isArray(args.approverNames)
        ? args.approverNames
        : (typeof args.approverNames === 'string' ? args.approverNames.split(/[,，、\s]+/) : []);
      const requestedIds = [...new Set(rawApprovers.map((n) => assistantResolveUsers(user, String(n).trim())[0]?.id).filter(Boolean))];
      const steps = buildApprovalSteps(type, approvalAmount, user, requestedIds, null);
      const instance = {
        id: 'a' + randomUUID().slice(0, 8),
        title: title.slice(0, 120),
        type,
        applicantId: user.id,
        amount: approvalAmount,
        reason: String(args.reason || '').slice(0, 500),
        status: 'pending',
        revision: 0,
        steps,
        createdAt: new Date().toISOString(),
        form: { 申请人: user.name, 部门: deptNameOf(user.deptId) || '', 说明: String(args.reason || '').slice(0, 500) },
        hrAction: null
      };
      data.approvals.unshift(instance);
      store.persist();
      for (const step of steps.filter((s) => s.status === 'pending')) {
        notify(step.approverId, { type: 'approval', title: `${user.name}提交了${type}审批`, body: instance.title, link: `/approvals/${instance.id}` });
      }
      audit(user.id, 'AI 助手发起审批', instance.title, '');
      broadcastApproval(instance);
      const first = steps[0];
      return finish(true, `已发起审批「${instance.title}」，当前审批人：${first ? (userById(first.approverId)?.name || first.name) : '无'}`, {
        mutated: true,
        data: { approval: instance }
      });
    }
    if (name === 'request_location') {
      if (user.role !== 'admin') return finish(false, '仅管理员可使用远程定位');
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] ||
        data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到要定位的成员，请先用 search_users 确认');
      if (target.id === user.id) return finish(false, '不能对自己发起远程定位');
      const request = createLocationRequest(user, target, args.note || '', '');
      const online = Boolean(sockets.has(target.id) || target.online);
      return finish(true, `已向「${target.name}」发起定位请求（${online ? '对方在线，将立即上报位置' : '对方当前离线，将在上线后第一时间上报'}）`, {
        mutated: true,
        data: { requestId: request.id, target: assistantBriefUser(target, user), online, status: 'pending' }
      });
    }
    if (name === 'get_location') {
      if (user.role !== 'admin') return finish(false, '仅管理员可查看远程定位');
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] ||
        data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到该成员，请先用 search_users 确认');
      const location = data.locations[target.id] || null;
      const requests = data.locationRequests.filter((r) => r.targetId === target.id).slice(0, 5).map(publicLocationRequest);
      return finish(true, location ? `已读取「${target.name}」最近一次上报的位置` : `暂无「${target.name}」的位置上报记录，可先发起定位`, {
        data: {
          target: assistantBriefUser(target, user),
          online: Boolean(sockets.has(target.id) || target.online),
          location,
          requests
        }
      });
    }
    if (name === 'admin_stats') {
      if (!['admin', 'exec'].includes(user.role)) return finish(false, '仅管理员或高管可查看管理统计');
      const stats = {
        users: data.users.filter((u) => u.role !== 'bot').length,
        departments: data.departments.length,
        conversations: data.conversations.length,
        groups: data.conversations.filter((c) => c.type === 'group').length,
        messages: data.messages.length,
        pendingApprovals: data.approvals.filter((a) => a.status === 'pending').length,
        pendingDocuments: data.documents.filter((d) => !['已签发', '已归档'].includes(d.status)).length,
        online: data.users.filter((u) => u.online && u.role !== 'bot').length,
        audit: data.auditLogs.length
      };
      return finish(true, '已读取管理统计', { data: { stats } });
    }
    if (name === 'admin_list_audit') {
      if (user.role !== 'admin') return finish(false, '仅管理员可查看审计日志');
      const q = String(args.query || args.q || '').trim().toLowerCase();
      const limit = Math.min(50, Math.max(1, Number(args.limit) || 20));
      const logs = data.auditLogs
        .filter((a) => !q || String(a.action || '').toLowerCase().includes(q) || String(a.target || '').toLowerCase().includes(q))
        .slice(0, limit)
        .map((a) => ({
          id: a.id,
          user: userById(a.userId)?.name || a.userId,
          action: a.action,
          target: a.target,
          ip: a.ip,
          createdAt: a.createdAt
        }));
      return finish(true, `读取到 ${logs.length} 条审计记录`, { data: { logs } });
    }
    if (name === 'admin_update_user') {
      if (user.role !== 'admin') return finish(false, '仅管理员可修改成员');
      const target = assistantResolveUsers(user, args.name || args.userId || args.query || '')[0] ||
        data.users.find((u) => u.id === String(args.userId || '') && u.role !== 'bot');
      if (!target) return finish(false, '找不到要修改的成员，请先用 search_users 确认');
      const changes = [];
      if (args.role !== undefined) {
        if (!['employee', 'manager', 'exec', 'admin'].includes(String(args.role))) return finish(false, '角色只能是 employee、manager、exec、admin');
        if (target.id === user.id && args.role !== 'admin') return finish(false, '不能降级当前管理员自己');
        target.role = String(args.role);
        changes.push(`角色→${target.role}`);
      }
      if (typeof args.title === 'string' && args.title.trim()) {
        target.title = args.title.trim().slice(0, 80);
        changes.push(`职位→${target.title}`);
      }
      if (args.deptId !== undefined || args.deptName !== undefined || args.dept !== undefined) {
        const key = String(args.deptId || args.deptName || args.dept || '').trim();
        const dept = data.departments.find((d) => d.id === key || d.name === key || d.name.includes(key));
        if (!dept) return finish(false, '部门不存在');
        target.deptId = dept.id;
        changes.push(`部门→${dept.name}`);
      }
      if (args.status !== undefined) {
        if (!['active', 'frozen'].includes(String(args.status))) return finish(false, '状态只能是 active 或 frozen');
        if (target.id === user.id && args.status === 'frozen') return finish(false, '不能冻结当前管理员自己');
        target.status = String(args.status);
        if (target.status === 'frozen') {
          target.freezeReason = String(args.reason || '管理员操作').slice(0, 200);
          target.frozenAt = new Date().toISOString();
        } else {
          delete target.freezeReason;
          delete target.frozenAt;
          delete target.frozenUntil;
          delete target.freezeDept;
        }
        changes.push(target.status === 'frozen' ? '冻结账号' : '恢复在职');
        sendToUsers([target.id], { type: 'account:status', status: target.status, frozen: target.status === 'frozen', freezeReason: target.freezeReason || null });
      }
      if (!changes.length) return finish(false, '没有提供要修改的字段（role / title / dept / status）');
      audit(user.id, 'AI 助手修改成员', `${target.name} · ${changes.join('、')}`, '');
      store.persist();
      return finish(true, `已更新「${target.name}」：${changes.join('、')}`, {
        mutated: true,
        data: { user: assistantBriefUser(target, user) }
      });
    }
    return finish(false, `未知工具：${name}`);
  } catch (error) {
    return finish(false, `执行失败：${error.message || '未知错误'}`);
  }
}

const ASSISTANT_TOOLS = [
  { type: 'function', function: { name: 'search_users', description: '按姓名、用户名、工号或手机号搜索组织成员，返回成员ID、姓名、职位、部门与好友关系。', parameters: { type: 'object', properties: { query: { type: 'string', description: '姓名/用户名/工号/手机号' } }, required: ['query'] } } },
  { type: 'function', function: { name: 'get_my_overview', description: '读取当前用户的个人资料、今日考勤、待办、待审批、待办公文、今日日程、即将开始的会议与未读通知数。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'list_conversations', description: '读取当前用户的会话列表、未读数与最后一条消息摘要。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'get_chat_history', description: '读取与某人单聊或某个群聊的历史消息，用于总结聊天记录。可按 conversationId、peerName（对方姓名）或 groupName（群名）指定。', parameters: { type: 'object', properties: { conversationId: { type: 'string' }, peerName: { type: 'string' }, groupName: { type: 'string' }, limit: { type: 'integer', description: '读取最近多少条，默认50，最大120' } } } } },
  { type: 'function', function: { name: 'send_message', description: '以当前用户身份向某人或某个会话发送文本消息。必须明确接收人；如果对方不是好友会返回错误，可先发送好友申请。', parameters: { type: 'object', properties: { toName: { type: 'string', description: '接收人姓名' }, conversationId: { type: 'string' }, groupName: { type: 'string' }, text: { type: 'string', description: '消息内容' } }, required: ['text'] } } },
  { type: 'function', function: { name: 'list_approvals', description: '查询审批列表。scope: todo=待我审批，mine=我发起的，done=我已处理，all=全部。', parameters: { type: 'object', properties: { scope: { type: 'string', enum: ['todo', 'mine', 'done', 'all'] } } } } },
  { type: 'function', function: { name: 'act_on_approval', description: '处理审批：同意 approve、驳回 reject、撤回 withdraw（仅本人待审批）、重新提交 resubmit（仅本人已驳回/已撤回）。可用 id 或标题 title 定位。', parameters: { type: 'object', properties: { id: { type: 'string' }, title: { type: 'string' }, action: { type: 'string', enum: ['approve', 'reject', 'withdraw', 'resubmit'] }, comment: { type: 'string' } }, required: ['action'] } } },
  { type: 'function', function: { name: 'list_documents', description: '查询公文列表。scope: todo=待我处理，mine=我拟稿的，all=全部。', parameters: { type: 'object', properties: { scope: { type: 'string', enum: ['todo', 'mine', 'all'] } } } } },
  { type: 'function', function: { name: 'act_on_document', description: '流转公文：approve 通过当前节点、reject 退回、resubmit 退回后重新提交。可用 id、docNo 或标题定位。签发节点需手写签名，工具会提示无法自动代签。', parameters: { type: 'object', properties: { id: { type: 'string' }, docNo: { type: 'string' }, title: { type: 'string' }, action: { type: 'string', enum: ['approve', 'reject', 'resubmit'] }, comment: { type: 'string' } }, required: ['action'] } } },
  { type: 'function', function: { name: 'list_announcements', description: '查询最新公告列表（标题、分类、范围、摘要、是否已读）。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'read_announcement', description: '查看某条公告全文并标记为已读，可按 id 或标题标题关键词指定。', parameters: { type: 'object', properties: { id: { type: 'string' }, title: { type: 'string' } } } } },
  { type: 'function', function: { name: 'get_friends', description: '读取当前用户的好友列表与待处理好友申请。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'add_friend', description: '向指定成员发送好友申请；若对方已向当前用户发过申请，会自动同意并成为好友。', parameters: { type: 'object', properties: { name: { type: 'string', description: '成员姓名' }, userId: { type: 'string' }, message: { type: 'string' } } } } },
  { type: 'function', function: { name: 'respond_friend_request', description: '同意或拒绝收到的好友申请。可用 requestId 或申请人姓名 name 指定。', parameters: { type: 'object', properties: { requestId: { type: 'string' }, name: { type: 'string' }, action: { type: 'string', enum: ['accept', 'reject'] } }, required: ['action'] } } },
  { type: 'function', function: { name: 'manage_block', description: '查看/拉黑/解除拉黑成员。action: list、block、unblock。', parameters: { type: 'object', properties: { action: { type: 'string', enum: ['list', 'block', 'unblock'] }, name: { type: 'string' }, userId: { type: 'string' } }, required: ['action'] } } },
  { type: 'function', function: { name: 'get_attendance', description: '读取当前用户今日与最近考勤记录。', parameters: { type: 'object', properties: { limit: { type: 'integer' } } } } },
  { type: 'function', function: { name: 'clock_attendance', description: '为当前用户执行考勤打卡：type=in 上班卡，type=out 下班卡。', parameters: { type: 'object', properties: { type: { type: 'string', enum: ['in', 'out'] }, location: { type: 'string' } }, required: ['type'] } } },
  { type: 'function', function: { name: 'correct_attendance', description: '考勤补卡：为当前用户指定日期补上班卡或下班卡。date 格式 YYYY-MM-DD，type=in/out，time 格式 HH:MM，reason 为补卡原因。', parameters: { type: 'object', properties: { date: { type: 'string' }, type: { type: 'string', enum: ['in', 'out'] }, time: { type: 'string' }, reason: { type: 'string' } }, required: ['date', 'type', 'time'] } } },
  { type: 'function', function: { name: 'list_todos', description: '读取当前用户的待办事项。', parameters: { type: 'object', properties: { includeDone: { type: 'boolean' } } } } },
  { type: 'function', function: { name: 'create_todo', description: '创建待办事项。priority: high/medium/low，due 为 ISO 时间。', parameters: { type: 'object', properties: { title: { type: 'string' }, due: { type: 'string' }, priority: { type: 'string', enum: ['high', 'medium', 'low'] }, related: { type: 'string' } }, required: ['title'] } } },
  { type: 'function', function: { name: 'toggle_todo', description: '将待办标记为完成或重新打开。', parameters: { type: 'object', properties: { id: { type: 'string' }, title: { type: 'string' }, done: { type: 'boolean' } } } } },
  { type: 'function', function: { name: 'list_events', description: '读取当前用户相关日程（未来30天或指定时间范围）。', parameters: { type: 'object', properties: { from: { type: 'string' }, to: { type: 'string' } } } } },
  { type: 'function', function: { name: 'create_event', description: '创建日程。start 为 ISO 时间，duration 为分钟，attendees 为成员ID数组。', parameters: { type: 'object', properties: { title: { type: 'string' }, start: { type: 'string' }, duration: { type: 'integer' }, location: { type: 'string' }, attendees: { type: 'array', items: { type: 'string' } } }, required: ['title', 'start'] } } },
  { type: 'function', function: { name: 'call_user', description: '让客户端立即呼叫指定成员（语音或视频）。mode: audio/video。', parameters: { type: 'object', properties: { name: { type: 'string' }, userId: { type: 'string' }, mode: { type: 'string', enum: ['audio', 'video'] } } } } },
  { type: 'function', function: { name: 'clear_cache', description: '让客户端清理本机临时缓存（下载、语音、图片缓存等）。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'open_page', description: '让客户端打开指定页面：attendance/approvals/documents/announcements/notifications/meetings/calendar/settings/chat/contacts/workbench/help/tools/drive/moments。', parameters: { type: 'object', properties: { page: { type: 'string' } }, required: ['page'] } } },
  { type: 'function', function: { name: 'get_user_detail', description: '读取指定成员的详细资料：职位、部门、角色、工号、在线状态、手机号（按权限脱敏）、邮箱、入职日期、今日考勤与好友关系。', parameters: { type: 'object', properties: { name: { type: 'string' }, userId: { type: 'string' }, query: { type: 'string' } } } } },
  { type: 'function', function: { name: 'list_departments', description: '读取组织架构的所有部门列表、负责人和成员数量。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'list_meetings', description: '读取当前用户可见的会议列表（默认未结束/即将开始的会议，all=true 查看全部）。', parameters: { type: 'object', properties: { all: { type: 'boolean' } } } } },
  { type: 'function', function: { name: 'list_drive', description: '搜索或列出当前用户可访问的云盘文件与文件夹，可按 query 关键词过滤。', parameters: { type: 'object', properties: { query: { type: 'string' }, limit: { type: 'integer' } } } } },
  { type: 'function', function: { name: 'create_approval', description: '以当前用户名义发起一条审批。type 可为 请假/报销/采购/出差/用印/合同/通用/人事 等；amount 为金额（可选）；approverNames 可指定审批人姓名数组（可选）；revision 说明原因。', parameters: { type: 'object', properties: { title: { type: 'string' }, type: { type: 'string' }, reason: { type: 'string' }, amount: { type: 'number' }, approverNames: { type: 'array', items: { type: 'string' } } }, required: ['title', 'type'] } } },
  { type: 'function', function: { name: 'request_location', description: '【管理员】向指定成员发起远程定位请求。对方在线会立即上报，离线则在其上线后第一时间自动上报；返回 requestId 与在线状态。可按姓名 name 或 userId 指定成员。', parameters: { type: 'object', properties: { name: { type: 'string' }, userId: { type: 'string' }, query: { type: 'string' }, note: { type: 'string' } } } } },
  { type: 'function', function: { name: 'get_location', description: '【管理员】查看指定成员最近一次上报的远程定位结果（经纬度、地址、精度、电量、WiFi、手机状态等）以及近期定位请求记录。', parameters: { type: 'object', properties: { name: { type: 'string' }, userId: { type: 'string' }, query: { type: 'string' } } } } },
  { type: 'function', function: { name: 'admin_stats', description: '【管理员/高管】读取管理后台统计：成员数、部门数、会话数、消息数、待审批、待办公文、在线人数、审计数量。', parameters: { type: 'object', properties: {} } } },
  { type: 'function', function: { name: 'admin_list_audit', description: '【管理员】查询审计日志，可按 query 关键词过滤操作或对象，limit 默认20最大50。', parameters: { type: 'object', properties: { query: { type: 'string' }, limit: { type: 'integer' } } } } },
  {
    type: 'function',
    function: {
      name: 'admin_update_user',
      description: '【管理员】修改成员信息：role（employee/manager/exec/admin）、title 职位、dept/deptName/deptId 部门、status（active/frozen）冻结或恢复账号、reason 原因。',
      parameters: {
        type: 'object',
        properties: {
          name: { type: 'string' },
          userId: { type: 'string' },
          query: { type: 'string' },
          role: { type: 'string', enum: ['employee', 'manager', 'exec', 'admin'] },
          title: { type: 'string' },
          dept: { type: 'string' },
          deptName: { type: 'string' },
          deptId: { type: 'string' },
          status: { type: 'string', enum: ['active', 'frozen'] },
          reason: { type: 'string' }
        }
      }
    }
  }
];

async function assistantChatCompletion(baseUrl, apiKey, model, messages, options = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeoutMs || 60000);
  try {
    const body = {
      model,
      messages,
      temperature: options.temperature ?? 0.2,
      max_completion_tokens: options.maxTokens ?? 1600,
      chat_template_kwargs: { enable_thinking: false }
    };
    if (options.tools) {
      body.tools = options.tools;
      body.tool_choice = 'auto';
    }
    const response = await fetch(`${baseUrl.replace(/\/$/, '')}/v1/chat/completions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
      body: JSON.stringify(body),
      signal: controller.signal
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`LLM_HTTP_${response.status}${text ? `:${text.slice(0, 200)}` : ''}`);
    }
    const payload = await response.json();
    return payload?.choices?.[0]?.message || {};
  } finally {
    clearTimeout(timer);
  }
}

/** OpenAI 兼容流式补全：逐段回调 delta，同时聚合完整正文与工具调用，兼容不支持 SSE 的服务端。 */
async function assistantChatCompletionStream(baseUrl, apiKey, model, messages, options = {}, onDelta = null) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeoutMs || 60000);
  try {
    const body = {
      model,
      messages,
      temperature: options.temperature ?? 0.25,
      max_completion_tokens: options.maxTokens ?? 3000,
      chat_template_kwargs: { enable_thinking: false },
      stream: true
    };
    if (options.tools) {
      body.tools = options.tools;
      body.tool_choice = 'auto';
    }
    const response = await fetch(`${baseUrl.replace(/\/$/, '')}/v1/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream, application/json',
        Authorization: `Bearer ${apiKey}`
      },
      body: JSON.stringify(body),
      signal: controller.signal
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`LLM_HTTP_${response.status}${text ? `:${text.slice(0, 200)}` : ''}`);
    }
    const contentType = String(response.headers.get('content-type') || '');
    if (!response.body || (!contentType.includes('text/event-stream') && !contentType.includes('ndjson'))) {
      const payload = await response.json();
      const msg = payload?.choices?.[0]?.message || {};
      if (msg.content && typeof onDelta === 'function') onDelta(String(msg.content));
      return msg;
    }
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    let fullContent = '';
    const toolMap = new Map();
    const consumeLine = (rawLine) => {
      const line = rawLine.replace(/\r$/, '').trim();
      if (!line.startsWith('data:')) return;
      const data = line.slice(5).trim();
      if (!data || data === '[DONE]') return;
      let payload;
      try {
        payload = JSON.parse(data);
      } catch {
        return;
      }
      const delta = payload?.choices?.[0]?.delta || payload?.choices?.[0]?.message || {};
      if (typeof delta.content === 'string' && delta.content) {
        fullContent += delta.content;
        if (typeof onDelta === 'function') onDelta(delta.content);
      }
      if (Array.isArray(delta.tool_calls)) {
        for (const part of delta.tool_calls) {
          const idx = Number.isInteger(part.index) ? part.index : (part.id ? toolMap.size : 0);
          const existing = toolMap.get(idx) || { id: '', type: 'function', function: { name: '', arguments: '' } };
          if (part.id) existing.id = part.id;
          if (part.type) existing.type = part.type;
          if (part.function) {
            if (part.function.name) existing.function.name += part.function.name;
            if (part.function.arguments) existing.function.arguments += part.function.arguments;
          }
          toolMap.set(idx, existing);
        }
      }
    };
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let idx;
      while ((idx = buffer.indexOf('\n')) >= 0) {
        const line = buffer.slice(0, idx);
        buffer = buffer.slice(idx + 1);
        consumeLine(line);
      }
    }
    if (buffer.trim()) consumeLine(buffer);
    const toolCalls = [...toolMap.entries()]
      .sort((a, b) => a[0] - b[0])
      .map(([idx, tc]) => ({
        id: tc.id || `call_${idx}`,
        type: 'function',
        function: { name: tc.function.name, arguments: tc.function.arguments || '{}' }
      }))
      .filter((tc) => tc.function.name);
    return {
      role: 'assistant',
      content: fullContent,
      ...(toolCalls.length ? { tool_calls: toolCalls } : {})
    };
  } finally {
    clearTimeout(timer);
  }
}

function assistantBuildSystemPrompt(user, localContext, extraOverview, userText = '') {
  const nowText = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: 'long', day: 'numeric', weekday: 'long',
    hour: '2-digit', minute: '2-digit', hour12: false
  }).format(new Date());
  const profile = publicUser(user, user);
  const today = dateKey();
  const attendance = data.attendance.find((a) => a.userId === user.id && a.date === today);
  // 官网知识块较长：仅当用户在问官网/协会/加入/新闻等相关内容时注入，减少无关请求的上下文长度与延迟
  const wantsSite = /(维科生态|WEPO|wepo2021|官网|协会|加入|会员|新闻|联系方式|项目|组织|志愿者|活动)/i.test(String(userText || ''));
  return [
    '你是 WEPO 维科办公的智能 Agent 助手「维科 AI」，为当前登录用户提供查询、分析与代办能力。你可以通过服务端工具读取并操作该用户的办公数据，并在权限范围内自主规划多步骤任务、连续调用工具直到完成（搜索/总结/发消息/审批/考勤/日程/待办/云盘/公文/好友/远程定位/管理统计等）；遇到复杂需求先拆解再执行，不要编造未查询到的信息。',
    '工作规则：',
    '1. 涉及查询/操作业务数据时必须先调用工具获取真实数据，再根据结果回复，不能编造；跨工具任务连续调用直到完成。',
    '2. 用户明确要求执行操作（审批通过/驳回/撤回、发消息、加好友、打卡、补卡、处理公文、打电话、清理缓存、发起审批等）时，直接调用工具执行，并在回复中说明结果与关键细节。',
    '3. 涉及发给他人（send_message）、打电话、加好友、拉黑、驳回/撤回等动作，必须确认用户明确指定了对象；对象不唯一时先调用 search_users 或 list_conversations 请用户确认，不要猜测。',
    '4. 端到端加密聊天记录在服务端工具中只能读到占位，请使用【最近聊天明文上下文】中的内容进行总结；若仍无内容，如实说明并建议到对应会话查看。',
    '5. 当前用户若为管理员（role=admin），可使用管理员工具：远程定位（request_location / get_location）、管理统计、审计日志、成员角色/部门/职位/冻结状态等；仅在用户明确要求时执行管理操作。',
    '6. 输出使用规范 Markdown：标题（#/##/###）、加粗、有序/无序列表、表格、引用块、行内代码与 ``` 代码块；步骤用编号列表，信息多用表格或分点。不要输出原始 JSON 或工具调用过程。',
    '7. 使用用户的语言回复（默认简体中文），自然、专业、简洁：简单问题直接回答，复杂任务给出结论、依据与下一步，可主动提示风险或待处理事项，但不编造信息。',
    wantsSite ? '8. 用户询问维科生态协会/WEPO 官网、项目、会员、加入方式、新闻、联系方式时，依据下面的官网知识回答。' : '',
    '9. 上下文理解：你会收到最近的多轮对话历史（按字符预算保留最近内容）、用户资料与本地聊天明文上下文，请结合历史准确消歧指代与省略（「他」「刚才那个」「上面第二条」「按刚才说的办」「总结一下和他的聊天」）；用户口语化或有错别字时先判断真实意图，不要遗漏任何子任务，确实无法确定对象时再简短确认。',
    `当前北京时间：${nowText}。`,
    `当前用户：${profile.name}（${user.id}），职位：${user.title || '成员'}，部门：${deptNameOf(user.deptId)}，角色：${user.role}，手机：${profile.phone || '未绑定'}，邮箱：${user.email || '无'}。`,
    `今日考勤：${attendance ? `上班 ${attendance.clockIn || '--'}，下班 ${attendance.clockOut || '--'}，状态 ${attendance.status}` : '尚未打卡'}。`,
    extraOverview ? `当前概览：待审批 ${extraOverview.pendingApprovals} 条，待办公文 ${extraOverview.pendingDocs} 份，未完成待办 ${extraOverview.todos} 条。` : '',
    `可用工具共 ${ASSISTANT_TOOLS.length} 个。`,
    wantsSite ? assistantSiteKnowledge : '',
    localContext ? `\n【最近聊天明文上下文（按时间倒序的会话块，可能截断）】\n${localContext}` : ''
  ].filter(Boolean).join('\n');
}

function assistantFallbackJsonToolCall(content) {
  const text = String(content || '').trim();
  if (!text) return null;
  const jsonMatch = /```json\s*([\s\S]*?)```/i.exec(text) || /```\s*([\s\S]*?)```/.exec(text);
  const raw = jsonMatch ? jsonMatch[1].trim() : (text.startsWith('{') && text.endsWith('}') ? text : '');
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed.tool === 'string') {
      return [{ tool: parsed.tool, args: parsed.args || parsed.arguments || parsed.parameters || {} }];
    }
    if (parsed && typeof parsed.name === 'string' && (parsed.arguments || parsed.args)) {
      return [{ tool: parsed.name, args: parsed.arguments || parsed.args || {} }];
    }
    if (parsed && Array.isArray(parsed.tools)) {
      return parsed.tools.filter((t) => t && (t.tool || t.name)).map((t) => ({ tool: t.tool || t.name, args: t.args || t.arguments || {} }));
    }
  } catch {
    return null;
  }
  return null;
}

/** 压缩上下文：请求被大模型拒绝/超时时逐级裁剪历史与本地上下文，确保仍能给出回答。 */
function compactAssistantMessages(messages, level = 1) {
  const system = messages.find((m) => m.role === 'system');
  const rest = messages.filter((m) => m.role !== 'system');
  const keep = level >= 3 ? 3 : level === 2 ? 5 : 8;
  const maxLen = level >= 3 ? 450 : level === 2 ? 700 : 1100;
  const sysLimit = level >= 3 ? 3600 : level === 2 ? 5200 : 7200;
  const compact = [];
  if (system) compact.push({ role: 'system', content: String(system.content || '').slice(0, sysLimit) });
  for (const m of rest.slice(-keep)) {
    const item = { role: m.role, content: typeof m.content === 'string' ? m.content.slice(0, maxLen) : '' };
    if (Array.isArray(m.tool_calls)) item.tool_calls = m.tool_calls;
    if (m.tool_call_id) item.tool_call_id = m.tool_call_id;
    compact.push(item);
  }
  return compact;
}

async function runAssistantAgent(user, text, options = {}) {
  const baseUrl = process.env.LLM_BASE_URL;
  const apiKey = process.env.LLM_API_KEY;
  const model = process.env.LLM_MODEL || 'deepseek-v4.1-flash';
  if (!baseUrl || !apiKey) throw new Error('LLM_NOT_CONFIGURED');

  // 上下文预算：历史与本地明文统一按字符预算压缩（优先保留最近内容），防止过长导致上游拒绝或响应变慢。
  const history = Array.isArray(options.history)
    ? (() => {
        const list = options.history
          .filter((item) => item && (item.role === 'user' || item.role === 'assistant') && typeof item.content === 'string')
          .map((item) => ({ role: item.role, content: item.content.replace(/\s+/g, ' ').trim() }))
          .filter((item) => item.content.length > 0);
        const budget = 7000;
        const kept = [];
        let used = 0;
        for (let i = list.length - 1; i >= 0 && kept.length < 20; i -= 1) {
          const content = list[i].content.length > 1400 ? list[i].content.slice(0, 1400) + '…' : list[i].content;
          if (used + content.length > budget && kept.length >= 2) break;
          kept.unshift({ role: list[i].role, content });
          used += content.length;
        }
        return kept;
      })()
    : [];
  const localContext = compactAssistantLocalContext(options.localContext, 6500);
  const stream = options.stream && typeof options.stream.onDelta === 'function' ? options.stream : null;

  const ctx = { actions: [], clientActions: [], mutated: false, overview: null };
  const today = dateKey();
  const todayAttendance = data.attendance.find((a) => a.userId === user.id && a.date === today);
  ctx.overview = {
    pendingApprovals: data.approvals.filter((a) => a.status === 'pending' && a.steps.some((s) => (s.status === 'current' || s.status === 'pending') && (s.approverId === user.id || user.role === 'admin'))).length,
    pendingDocs: visibleDocumentsFor(user).filter((d) => {
      if (['已归档', '已签发', '已退回'].includes(d.status)) return false;
      const step = d.steps.find((s) => s.status === 'current' || s.status === 'waiting');
      return step && (step.userId === user.id || user.role === 'admin');
    }).length,
    todos: data.todos.filter((t) => t.ownerId === user.id && !t.done).length
  };
  const messages = [
    { role: 'system', content: assistantBuildSystemPrompt(user, localContext, ctx.overview, text) },
    ...history,
    { role: 'user', content: text }
  ];
  let finalReply = '';
  const maxRounds = 12;
  for (let round = 0; round < maxRounds; round += 1) {
    const completionOptions = {
      tools: ASSISTANT_TOOLS,
      temperature: 0.25,
      maxTokens: 3600,
      timeoutMs: 45000
    };
    let message = null;
    let lastError = null;
    for (let attempt = 0; attempt < 3 && !message; attempt += 1) {
      const attemptMessages = attempt === 0 ? messages : compactAssistantMessages(messages, attempt);
      try {
        message = stream
          ? await assistantChatCompletionStream(baseUrl, apiKey, model, attemptMessages, completionOptions, (delta) => {
              try {
                stream.onDelta(delta);
              } catch {
                // 推送失败不影响生成
              }
            })
          : await assistantChatCompletion(baseUrl, apiKey, model, attemptMessages, completionOptions);
      } catch (error) {
        lastError = error;
        if (stream && attempt > 0 && typeof stream.onReset === 'function') {
          try { stream.onReset(); } catch { /* ignore */ }
        }
        if (attempt < 2) await new Promise((resolve) => setTimeout(resolve, 400 * (attempt + 1)));
      }
    }
    if (!message) {
      // 最终降级：去掉工具与冗余上下文，做一次最简对话，避免 AI 直接“不可用”。
      try {
        const fallbackMessages = compactAssistantMessages(messages, 3)
          .map((m) => ({
            role: m.role === 'system' ? 'system' : m.role === 'assistant' ? 'assistant' : 'user',
            content: typeof m.content === 'string' ? m.content : ''
          }))
          .filter((m) => m.content.trim());
        const fallback = await assistantChatCompletion(baseUrl, apiKey, model, fallbackMessages, {
          temperature: 0.3,
          maxTokens: 1200,
          timeoutMs: 25000
        });
        message = fallback;
        if (stream && fallback?.content) {
          try { stream.onDelta(String(fallback.content)); } catch { /* ignore */ }
        }
      } catch (error) {
        lastError = error;
      }
    }
    if (!message) {
      console.error(JSON.stringify({ level: 'error', msg: 'Agent 模型调用失败', error: lastError?.message || 'unknown' }));
      throw lastError || new Error('LLM_FAILED');
    }
    const toolCalls = Array.isArray(message.tool_calls) ? message.tool_calls : [];
    if (toolCalls.length > 0) {
      // 本轮流式输出的内容只是调用工具前的过渡语，丢弃并通知客户端重置，避免与最终回复混在一起
      if (stream && String(message.content || '').trim() && typeof stream.onReset === 'function') {
        try { stream.onReset(); } catch { /* ignore */ }
      }
      messages.push({
        role: 'assistant',
        content: message.content || '',
        tool_calls: toolCalls
      });
      for (const call of toolCalls) {
        const fnName = call?.function?.name || '';
        let args = {};
        try {
          args = call?.function?.arguments ? JSON.parse(call.function.arguments) : {};
        } catch {
          args = {};
        }
        const result = await executeAssistantTool(fnName, args || {}, user, ctx);
        messages.push({
          role: 'tool',
          tool_call_id: call.id,
          content: JSON.stringify(result).slice(0, 8000)
        });
      }
      if (round === maxRounds - 1) {
        finalReply = '已完成相关操作，请查看结果。';
      }
      continue;
    }
    const content = String(message.content || '').trim();
    const fallbackCalls = assistantFallbackJsonToolCall(content);
    if (fallbackCalls && fallbackCalls.length > 0 && round < maxRounds - 1) {
      if (stream && String(message.content || '').trim() && typeof stream.onReset === 'function') {
        try { stream.onReset(); } catch { /* ignore */ }
      }
      for (const item of fallbackCalls) {
        const result = await executeAssistantTool(item.tool, item.args || {}, user, ctx);
        messages.push({ role: 'assistant', content });
        messages.push({ role: 'user', content: `工具 ${item.tool} 的执行结果：${JSON.stringify(result).slice(0, 10000)}\n请根据结果继续完成用户请求，或直接给出最终中文答复（不要再输出 JSON 工具调用）。` });
      }
      continue;
    }
    finalReply = content;
    break;
  }
  if (!finalReply.trim()) {
    finalReply = ctx.actions.length > 0
      ? `已完成：${ctx.actions.map((a) => `${a.title}${a.ok ? '成功' : '失败'}`).join('、')}。`
      : '抱歉，我暂时没有获取到有效结果，请换个说法再试。';
  }
  if (ctx.mutated && ctx.actions.length > 0) {
    const failed = ctx.actions.filter((a) => !a.ok);
    if (failed.length > 0 && !finalReply.includes('失败')) {
      finalReply += `\n注意：${failed.map((a) => `${a.title}：${a.detail}`).join('；')}`;
    }
  }
  return {
    reply: finalReply,
    actions: ctx.actions,
    clientActions: ctx.clientActions,
    mutated: ctx.mutated,
    refresh: ctx.mutated
  };
}

/* ------------------------------ AI 助手会话回复队列 ------------------------------ */

const aiChatChains = new Map();

/** 标记用户发给 AI 的消息已被 AI 读取，并实时广播已读回执。 */
function markAiUserMessageRead(conv, userMessage) {
  if (!userMessage) return;
  if (!Array.isArray(userMessage.readBy)) userMessage.readBy = [];
  if (userMessage.readBy.includes(AI_BOT_ID)) return;
  userMessage.readBy.push(AI_BOT_ID);
  store.persist();
  sendToUsers([...(conv.memberIds || []), userMessage.senderId].filter((id) => id && id !== AI_BOT_ID), {
    type: 'conversation:read',
    conversationId: conv.id,
    userId: AI_BOT_ID,
    messageIds: [userMessage.id]
  });
}

/** AI 会话多轮上下文：按字符预算保留最近对话，合并连续同角色消息，避免上下文过长拖慢回复。 */
function buildAiChatHistory(user, conv, excludeMessageId) {
  const all = visibleMessagesFor(user, conv.id, data.messages)
    .filter((m) => m.conversationId === conv.id && m.id !== excludeMessageId && !m.recalled && !m.burnAfterRead && !m.burned)
    .sort((a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt));
  const budget = 6500;
  const picked = [];
  let used = 0;
  for (let i = all.length - 1; i >= 0 && picked.length < 18; i -= 1) {
    const m = all[i];
    const isUser = m.senderId === user.id;
    const raw = String(m.content || '').replace(/\s+/g, ' ').trim();
    if (!raw) continue;
    const cap = isUser ? 650 : 1300;
    const content = raw.length > cap ? raw.slice(0, cap) + '…' : raw;
    if (used + content.length > budget && picked.length >= 2) break;
    picked.push({ role: isUser ? 'user' : 'assistant', content });
    used += content.length;
  }
  picked.reverse();
  const merged = [];
  for (const item of picked) {
    const prev = merged[merged.length - 1];
    if (prev && prev.role === item.role) prev.content += '\n' + item.content;
    else merged.push({ ...item });
  }
  while (merged.length > 2 && merged.reduce((n, m) => n + m.content.length, 0) > budget) merged.shift();
  return merged;
}

/** 客户端本地明文上下文压缩：按 [会话] 分块，每个会话保留最近若干行并限制总预算。 */
function compactAssistantLocalContext(raw, limit = 6500) {
  const text = String(raw || '').trim();
  if (!text) return '';
  if (text.length <= limit) return text;
  const blocks = text.split(/\n(?=\[会话\])/).map((b) => b.trim()).filter(Boolean);
  if (blocks.length <= 1) return text.slice(-limit);
  const perConv = 1400;
  const out = [];
  let used = 0;
  for (const block of blocks) {
    const lines = block.split('\n');
    const header = lines.shift() || '';
    const kept = [];
    let blockLen = header.length;
    for (let i = lines.length - 1; i >= 0; i -= 1) {
      const line = lines[i];
      if (blockLen + line.length + 1 > perConv) break;
      kept.unshift(line);
      blockLen += line.length + 1;
    }
    const piece = [header, ...kept].join('\n');
    if (used + piece.length + 2 > limit) break;
    out.push(piece);
    used += piece.length + 2;
  }
  return out.join('\n').slice(0, limit);
}

function queueAiChatReply(conv, user, text, userMessage, localContext) {
  // 入队即推送“正在思考”，即使上一条回复还未结束/正在调用工具，用户也能立刻看到加载动画
  sendToUsers([user.id], {
    type: 'typing',
    conversationId: conv.id,
    userId: AI_BOT_ID,
    name: AI_BOT_NAME,
    active: true
  });
  const prev = aiChatChains.get(conv.id) || Promise.resolve();
  const next = prev
    .catch(() => {})
    .then(() => runAiChatReply(conv, user, text, userMessage, localContext))
    .catch((error) => {
      console.error(JSON.stringify({ level: 'error', msg: 'AI 会话回复失败', error: error.message }));
    })
    .finally(() => {
      sendToUsers([user.id], {
        type: 'typing',
        conversationId: conv.id,
        userId: AI_BOT_ID,
        name: AI_BOT_NAME,
        active: false
      });
    });
  aiChatChains.set(conv.id, next);
  next.finally(() => {
    if (aiChatChains.get(conv.id) === next) aiChatChains.delete(conv.id);
  });
}

async function runAiChatReply(conv, user, text, userMessage, localContext) {
  ensureAiBot();
  // AI 收到用户消息即标记已读（用于气泡“已读/未读”状态）
  markAiUserMessageRead(conv, userMessage);
  const streamId = 'st' + randomUUID().slice(0, 10);
  let streamStarted = false;
  let streamBuffer = '';
  const pushStreamDelta = (delta) => {
    if (!delta) return;
    if (!streamStarted) {
      streamStarted = true;
      sendToUsers([user.id], { type: 'ai:stream_start', conversationId: conv.id, streamId });
    }
    streamBuffer += delta;
    sendToUsers([user.id], { type: 'ai:stream_delta', conversationId: conv.id, streamId, delta });
  };
  const resetStream = () => {
    streamBuffer = '';
    if (streamStarted) sendToUsers([user.id], { type: 'ai:stream_reset', conversationId: conv.id, streamId });
  };
  const notifyTyping = () => sendToUsers([user.id], {
    type: 'typing',
    conversationId: conv.id,
    userId: AI_BOT_ID,
    name: AI_BOT_NAME,
    active: true
  });
  // 心跳续报“正在思考”，避免思考/工具调用超过 4 秒时客户端超时隐藏动画
  notifyTyping();
  const typingTimer = setInterval(notifyTyping, 2500);
  let reply = '';
  let result = null;
  try {
    const history = buildAiChatHistory(user, conv, userMessage?.id);
    result = await runAssistantAgent(user, text, {
      history,
      localContext,
      stream: { onDelta: pushStreamDelta, onReset: resetStream }
    });
    reply = String(result?.reply || '').trim();
  } catch (error) {
    console.error(JSON.stringify({ level: 'error', msg: 'AI 会话调用大模型失败', error: error.message }));
    if (streamStarted) resetStream();
    reply = error.message === 'LLM_NOT_CONFIGURED'
      ? 'AI 助手尚未配置大模型，暂时无法回答。'
      : 'AI 助手暂时不可用，请稍后再试。';
  } finally {
    clearInterval(typingTimer);
  }
  if (!reply) reply = '抱歉，我暂时没有获取到有效结果，请换个说法再试。';
  const aiMessage = {
    id: 'm' + randomUUID().slice(0, 10),
    conversationId: conv.id,
    senderId: AI_BOT_ID,
    senderName: AI_BOT_NAME,
    type: 'text',
    content: reply,
    createdAt: new Date().toISOString(),
    readBy: [AI_BOT_ID],
    recalled: false,
    meta: {
      ai: true,
      ...(result?.mutated ? { mutated: true } : {}),
      ...(result?.actions?.length
        ? { actions: result.actions.slice(0, 10).map((a) => ({ tool: a.tool, title: a.title, ok: a.ok })) }
        : {}),
      ...(result?.clientActions?.length ? { clientActions: result.clientActions.slice(0, 6) } : {})
    }
  };
  data.messages.push(aiMessage);
  if (data.messages.length > 200000) data.messages = data.messages.slice(-150000);
  store.persist();
  sendToUsers([user.id], {
    type: 'typing',
    conversationId: conv.id,
    userId: AI_BOT_ID,
    name: AI_BOT_NAME,
    active: false
  });
  // 先下发最终消息（保证即使 WS 抖动也能在下次刷新找回），再结束流式占位
  sendToUsers([user.id], { type: 'message:new', message: aiMessage, conversationId: conv.id });
  sendToUsers([user.id], { type: 'ai:stream_end', conversationId: conv.id, streamId });
  if (result?.mutated) {
    sendToUsers([user.id], { type: 'conversation:update', conversation: conv });
  }
}

app.get('/api/assistant/consent', auth, (req, res) => {
  const record = data.aiConsents?.[req.user.id];
  res.json({
    agreed: hasAiConsent(req.user.id),
    version: AI_CONSENT_VERSION,
    agreedAt: record?.agreedAt || null,
    terms: AI_CONSENT_TERMS
  });
});

app.post('/api/assistant/consent', auth, (req, res) => {
  if (req.body?.agreed !== true) {
    return res.status(400).json({ error: '请先阅读并同意 AI 助手条款与数据授权' });
  }
  const agreedAt = new Date().toISOString();
  data.aiConsents[req.user.id] = { version: AI_CONSENT_VERSION, agreedAt };
  audit(req.user.id, '同意 AI 助手条款与数据授权', `v${AI_CONSENT_VERSION}`, clientIp(req));
  store.persist();
  res.json({ agreed: true, version: AI_CONSENT_VERSION, agreedAt, terms: AI_CONSENT_TERMS });
});

app.post('/api/assistant/agent', auth, async (req, res) => {
  if (!hasAiConsent(req.user.id)) {
    return res.status(403).json({ error: '请先同意 AI 助手服务条款并授权个人数据', code: 'AI_CONSENT_REQUIRED' });
  }
  if (!rateLimit(`assistant:${req.user.id}`, 30, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  const text = String(req.body?.message || '').trim().slice(0, 2000);
  if (!text) return res.status(400).json({ error: '请输入内容' });
  try {
    const result = await runAssistantAgent(req.user, text, {
      history: req.body?.history,
      localContext: req.body?.localContext
    });
    res.json(result);
  } catch (error) {
    console.error('[wepo] Agent 助手调用失败', error.message);
    res.status(502).json({ error: error.message === 'LLM_NOT_CONFIGURED' ? '助手尚未配置大模型' : '助手暂时不可用，请稍后再试' });
  }
});

/* ------------------------------ AI 快捷指令 & 主动关心 ------------------------------ */

function aiPendingOverview(user) {
  const today = dateKey();
  const attendance = data.attendance.find((a) => a.userId === user.id && a.date === today);
  const pendingApprovals = data.approvals.filter(
    (a) => a.status === 'pending' && a.steps.some((s) => (s.status === 'current' || s.status === 'pending') && (s.approverId === user.id || user.role === 'admin'))
  ).length;
  const todos = data.todos.filter((t) => t.ownerId === user.id && !t.done);
  return { today, attendance, pendingApprovals, todos };
}

function defaultQuickPrompts(user) {
  const { attendance, pendingApprovals, todos } = aiPendingOverview(user);
  const prompts = [];
  if (pendingApprovals > 0) prompts.push(`查看待我审批的 ${pendingApprovals} 条审批`);
  prompts.push(todos.length > 0 ? `帮我梳理今天的 ${todos.length} 条待办` : '帮我添加一条今天的待办');
  if (!attendance || !attendance.clockIn) prompts.push('帮我打上班卡');
  else if (!attendance.clockOut) prompts.push('帮我打下班卡');
  else prompts.push('查看我本月的考勤记录');
  prompts.push('看看最新公告和通知');
  prompts.push(user.role === 'admin' ? '查看团队在线与成员概览' : '总结我最近的聊天消息');
  if (prompts.length < 5) prompts.push('今天有什么需要优先处理的？');
  return [...new Set(prompts)].slice(0, 5);
}

async function getAiQuickPrompts(user) {
  const today = dateKey();
  const cached = data.aiQuickPrompts[user.id];
  if (cached && cached.date === today && Array.isArray(cached.prompts) && cached.prompts.length >= 3) {
    return cached.prompts;
  }
  const defaults = defaultQuickPrompts(user);
  let prompts = defaults;
  try {
    const baseUrl = process.env.LLM_BASE_URL;
    const apiKey = process.env.LLM_API_KEY;
    const model = process.env.LLM_MODEL || 'deepseek-v4.1-flash';
    if (baseUrl && apiKey) {
      const { attendance, pendingApprovals, todos } = aiPendingOverview(user);
      const recentNames = visibleConversations(user.id)
        .slice(0, 6)
        .map((c) => c.name || '')
        .filter(Boolean)
        .join('、');
      const payload = await assistantChatCompletion(baseUrl, apiKey, model, [
        {
          role: 'system',
          content: '你是 WEPO 维科办公 AI 助手。请为当前用户生成 5 个最贴合他当前工作状态的个性化快捷指令（用户点一下就能直接问 AI 的中文短句）。必须严格输出 JSON 字符串数组，例如 ["帮我看待审批的 2 条审批","总结今天的重要消息"]；每条 8-22 个简体字，具体、可执行、结合用户待办/审批/考勤/角色/最近会话，不要空泛，不要编号或解释。'
        },
        {
          role: 'user',
          content: `用户：${user.name}，角色：${user.role}，职位：${user.title || '成员'}，部门：${deptNameOf(user.deptId)}。\n待审批：${pendingApprovals} 条；未完成待办：${todos.length} 条${todos.length ? `（${todos.slice(0, 4).map((t) => t.title).join('、')}）` : ''}；今日考勤：${attendance ? `上班 ${attendance.clockIn || '--'}，下班 ${attendance.clockOut || '--'}` : '未打卡'}；最近会话：${recentNames || '暂无'}。\n请生成 5 个快捷指令 JSON 数组。`
        }
      ], { temperature: 0.5, maxTokens: 380, timeoutMs: 12000 });
      const raw = String(payload?.content || '').trim();
      const arrMatch = /\[[\s\S]*\]/.exec(raw);
      let parsed = null;
      if (arrMatch) {
        try { parsed = JSON.parse(arrMatch[0]); } catch { parsed = null; }
      }
      if (!Array.isArray(parsed)) {
        parsed = raw.split('\n').map((s) => s.replace(/^[\s\-\d.、)）]+/, '').replace(/^["'“”]+|["'“”]+$/g, '').trim()).filter(Boolean);
      }
      const cleaned = [...new Set(parsed.map((x) => String(x || '').trim()).filter((x) => x.length >= 4 && x.length <= 32))].slice(0, 5);
      if (cleaned.length >= 3) prompts = cleaned;
    }
  } catch (error) {
    console.error(JSON.stringify({ level: 'warn', msg: '生成 AI 快捷指令失败，使用默认指令', error: error.message }));
  }
  data.aiQuickPrompts[user.id] = { date: today, prompts, generatedAt: new Date().toISOString() };
  store.persist();
  return prompts;
}

app.get('/api/assistant/quick-prompts', auth, async (req, res) => {
  if (!hasAiConsent(req.user.id)) {
    return res.status(403).json({ error: '请先同意 AI 助手服务条款并授权个人数据', code: 'AI_CONSENT_REQUIRED' });
  }
  if (!rateLimit(`quick-prompts:${req.user.id}`, 20, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  try {
    const prompts = await getAiQuickPrompts(req.user);
    res.json({ prompts });
  } catch (error) {
    console.error('[wepo] 获取快捷指令失败', error.message);
    res.json({ prompts: defaultQuickPrompts(req.user) });
  }
});

// AI 助手主动关心：默认开启，更加主动贴心；仅在用户同意条款并授权数据后发送，每 2 小时最多一条（工作时间 8:00-23:00）。
const AI_PROACTIVE_CARE_ENABLED = process.env.AI_PROACTIVE_CARE_ENABLED !== 'false';
const AI_PROACTIVE_CARE_INTERVAL_MS = 2 * 60 * 60 * 1000;
const proactiveScheduled = new Set();
const proactiveRunning = new Set();

function proactiveCareAllowed(user) {
  if (!AI_PROACTIVE_CARE_ENABLED) return false;
  if (!user || user.role === 'bot' || user.status === 'frozen') return false;
  if (!hasAiConsent(user.id)) return false;
  const lastAt = Number(user.lastAiCareAt) || 0;
  if (lastAt > 0 && Date.now() - lastAt < AI_PROACTIVE_CARE_INTERVAL_MS) return false;
  return true;
}

function beijingHour(date = new Date()) {
  return Number(new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Shanghai', hour: '2-digit', hour12: false }).format(date));
}

async function sendProactiveCare(user, today) {
  if (!proactiveCareAllowed(user)) return;
  if (proactiveRunning.has(user.id)) return;
  proactiveRunning.add(user.id);
  user.lastAiCareDate = today;
  user.lastAiCareAt = Date.now();
  store.persist();
  const conv = ensureAiConversation(user.id);
  if (!conv) {
    proactiveRunning.delete(user.id);
    return;
  }
  try {
    ensureAiBot();
    sendToUsers([user.id], { type: 'typing', conversationId: conv.id, userId: AI_BOT_ID, name: AI_BOT_NAME, active: true });
    const { attendance, pendingApprovals, todos } = aiPendingOverview(user);
    const hour = beijingHour();
    const greeting = hour < 6 ? '夜深了' : hour < 11 ? '早上好' : hour < 14 ? '中午好' : hour < 18 ? '下午好' : '晚上好';
    const nowText = new Intl.DateTimeFormat('zh-CN', {
      timeZone: 'Asia/Shanghai', weekday: 'long', month: 'long', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false
    }).format(new Date());
    const summaryLines = [
      `待我审批：${pendingApprovals} 条`,
      `未完成待办：${todos.length} 条${todos.length ? `（${todos.slice(0, 3).map((t) => t.title).join('、')}）` : ''}`,
      `今日考勤：${attendance ? `上班 ${attendance.clockIn || '未打卡'}，下班 ${attendance.clockOut || '未打卡'}` : '今天还未打卡'}`
    ];
    let content = '';
    try {
      const baseUrl = process.env.LLM_BASE_URL;
      const apiKey = process.env.LLM_API_KEY;
      const model = process.env.LLM_MODEL || 'deepseek-v4.1-flash';
      if (baseUrl && apiKey) {
        const payload = await assistantChatCompletion(baseUrl, apiKey, model, [
          {
            role: 'system',
            content: `你是 WEPO 维科办公的 AI 助手「维科 AI」。请用温暖、自然、贴心但不啰嗦的中文主动关心用户，像靠谱又细心的同事一样，不要提及“系统检测/统计数据显示”等机械措辞。结合用户当前状态给出 1-3 条具体可行的提醒、关心或建议（例如作息、饮水、劳逸结合、待办优先级、审批提醒），可使用加粗和简短列表（Markdown）。当前北京时间：${nowText}。`
          },
          {
            role: 'user',
            content: `请给 ${user.name}（${user.title || '成员'}，${deptNameOf(user.deptId)}）发一条主动关心消息，开头称呼可以用“${greeting}”。参考信息：\n${summaryLines.join('\n')}\n要求 100-220 字，真诚自然、有温度，主动提供帮助，最后提示可以直接回复我帮忙处理待办、审批、消息、日程或考勤。`
          }
        ], { temperature: 0.65, maxTokens: 520, timeoutMs: 18000 });
        content = String(payload?.content || '').trim();
      }
    } catch (error) {
      console.error(JSON.stringify({ level: 'warn', msg: 'AI 主动关心生成失败，使用兜底文案', error: error.message }));
    }
    if (!content) {
      const parts = [`${greeting}，${user.name}！工作再忙也记得照顾好自己，累了就起身活动一下、喝口水，别太辛苦啦。`];
      if (pendingApprovals > 0) parts.push(`目前有 **${pendingApprovals} 条审批**等你处理，需要的话我可以直接帮你查看或办理。`);
      if (todos.length > 0) parts.push(`还有 **${todos.length} 条待办**未完成${todos.length ? `：${todos.slice(0, 3).map((t) => t.title).join('、')}` : ''}，我可以帮你按轻重缓急梳理。`);
      if (!attendance || !attendance.clockIn) parts.push('今天还没打卡，需要我帮你打上班卡吗？');
      else if (!attendance.clockOut) parts.push('下班时记得打卡，也可以直接让我帮你打下班卡。');
      parts.push('我会一直在这里，有任何事都可以直接回复我：查消息、总结聊天、发消息、安排日程或处理审批、待办都可以交给我。');
      content = parts.join('\n\n');
    }
    const aiMessage = {
      id: 'm' + randomUUID().slice(0, 10),
      conversationId: conv.id,
      senderId: AI_BOT_ID,
      senderName: AI_BOT_NAME,
      type: 'text',
      content,
      createdAt: new Date().toISOString(),
      readBy: [AI_BOT_ID],
      recalled: false,
      meta: { ai: true, proactive: true }
    };
    data.messages.push(aiMessage);
    if (data.messages.length > 200000) data.messages = data.messages.slice(-150000);
    store.persist();
    sendToUsers([user.id], { type: 'typing', conversationId: conv.id, userId: AI_BOT_ID, name: AI_BOT_NAME, active: false });
    sendToUsers([user.id], { type: 'message:new', message: aiMessage, conversationId: conv.id });
  } catch (error) {
    console.error(JSON.stringify({ level: 'error', msg: 'AI 主动关心发送失败', error: error.message }));
  } finally {
    proactiveRunning.delete(user.id);
  }
}

function scheduleProactiveCare(user) {
  if (!proactiveCareAllowed(user)) return;
  const hour = beijingHour();
  if (hour < 8 || hour >= 23) return;
  const today = dateKey();
  const key = user.id;
  if (proactiveScheduled.has(key)) return;
  proactiveScheduled.add(key);
  setTimeout(() => {
    sendProactiveCare(user, today)
      .catch((error) => console.error(JSON.stringify({ level: 'error', msg: 'AI 主动关心失败', error: error.message })))
      .finally(() => proactiveScheduled.delete(key));
  }, 1800);
}

function runProactiveCareTick() {
  if (!AI_PROACTIVE_CARE_ENABLED) return;
  const hour = beijingHour();
  if (hour < 8 || hour >= 23) return;
  for (const user of data.users) {
    if (!proactiveCareAllowed(user)) continue;
    // 更主动：即使暂时离线也照常发送，用户上线后可在 AI 会话中看到关心消息
    scheduleProactiveCare(user);
  }
}

/** 服务重启后恢复未回复的 AI 会话（最后一条是用户消息且仍较新），避免 AI 回复被吞掉 */
function recoverPendingAiTurns() {
  const convs = data.conversations.filter((c) => c.ai === true);
  for (const conv of convs) {
    if (aiChatChains.has(conv.id)) continue;
    const list = data.messages
      .filter((m) => m.conversationId === conv.id && !m.recalled)
      .sort((a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt));
    const last = list[list.length - 1];
    if (!last || last.senderId === AI_BOT_ID) continue;
    const age = Date.now() - (Date.parse(last.createdAt) || 0);
    if (age < 0 || age > 2 * 60 * 60 * 1000) continue;
    const userId = (conv.memberIds || []).find((id) => id !== AI_BOT_ID);
    const user = userId ? userById(userId) : null;
    if (!user) continue;
    setTimeout(() => queueAiChatReply(conv, user, String(last.content || ''), last, ''), 2500);
  }
}

setTimeout(() => {
  try { recoverPendingAiTurns(); } catch (error) { console.error('[wepo] 恢复 AI 会话失败', error.message); }
  try { runProactiveCareTick(); } catch (error) { console.error('[wepo] 主动关心定时任务失败', error.message); }
}, 6000).unref?.();
setInterval(() => {
  try { runProactiveCareTick(); } catch (error) { console.error('[wepo] 主动关心定时任务失败', error.message); }
}, 10 * 60 * 1000).unref?.();

function botReply(conv, userText, userId) {
  const user = userById(userId);
  if (!user) return;
  sendToUsers([userId], {
    type: 'typing',
    conversationId: conv.id,
    name: 'WEPO 助手'
  });
  callAssistant(user, userText)
    .catch(() => '助手暂时无法连接大模型，请稍后再试。')
    .then((reply) => {
      const message = {
        id: 'm' + randomUUID().slice(0, 10),
        conversationId: conv.id,
        senderId: 'bot',
        type: 'text',
        content: reply,
        createdAt: new Date().toISOString(),
        readBy: ['bot'],
        recalled: false,
        meta: {}
      };
      data.messages.push(message);
      store.persist();
      sendToUsers([userId], { type: 'message:new', message, conversationId: conv.id });
    });
}

/* ------------------------------ 语音消息转文字（本地 SenseVoice ASR） ------------------------------ */

const ASR_DIR = process.env.WEPO_ASR_DIR || path.join(rootDir, 'asr');
const ASR_PYTHON = path.join(ASR_DIR, 'venv/bin/python');
const ASR_WORKER_SCRIPT = path.join(ASR_DIR, 'transcribe_worker.py');
const ASR_TMP_DIR = path.join(ASR_DIR, 'tmp');
let asrWorker = null;
let asrWorkerStderr = '';
let asrWorkerBuffer = '';
let asrReadyPromise = null;
let asrQueue = [];
let asrQueueTail = Promise.resolve();

function rejectAsrQueue(error) {
  while (asrQueue.length > 0) {
    const pending = asrQueue.shift();
    clearTimeout(pending.timer);
    pending.reject(error);
  }
}

function ensureAsrWorker() {
  if (asrWorker && asrWorker.exitCode === null && !asrWorker.killed && asrReadyPromise) return asrReadyPromise;
  if (!fs.existsSync(ASR_PYTHON) || !fs.existsSync(ASR_WORKER_SCRIPT)) return Promise.reject(new Error('ASR_NOT_INSTALLED'));
  fs.mkdirSync(ASR_TMP_DIR, { recursive: true });
  asrWorkerBuffer = '';
  asrWorkerStderr = '';
  const worker = spawn(ASR_PYTHON, [ASR_WORKER_SCRIPT], { cwd: ASR_DIR, stdio: ['pipe', 'pipe', 'pipe'] });
  asrWorker = worker;
  worker.stderr.on('data', (chunk) => {
    asrWorkerStderr = (asrWorkerStderr + chunk.toString('utf8')).slice(-2000);
  });
  worker.stdin.on('error', () => {});
  asrReadyPromise = new Promise((resolve, reject) => {
    let settled = false;
    const readyTimer = setTimeout(() => {
      if (settled) return;
      settled = true;
      reject(new Error('ASR_START_TIMEOUT'));
      try { worker.kill(); } catch { /* ignore */ }
    }, 45000);
    worker.stdout.on('data', (chunk) => {
      asrWorkerBuffer += chunk.toString('utf8');
      let newlineIndex;
      while ((newlineIndex = asrWorkerBuffer.indexOf('\n')) >= 0) {
        const line = asrWorkerBuffer.slice(0, newlineIndex).trim();
        asrWorkerBuffer = asrWorkerBuffer.slice(newlineIndex + 1);
        if (!line) continue;
        let payload = null;
        try { payload = JSON.parse(line); } catch { continue; }
        if (payload?.ready) {
          if (!settled) {
            settled = true;
            clearTimeout(readyTimer);
            resolve();
          }
          continue;
        }
        const pending = asrQueue.shift();
        if (!pending) continue;
        clearTimeout(pending.timer);
        if (payload?.ok) pending.resolve(String(payload.text || ''));
        else pending.reject(new Error(payload?.error || 'ASR_FAILED'));
      }
    });
    worker.on('error', (error) => {
      if (!settled) {
        settled = true;
        clearTimeout(readyTimer);
        reject(new Error('ASR_START_FAILED'));
      }
      if (asrWorker === worker) { asrWorker = null; asrReadyPromise = null; }
      rejectAsrQueue(new Error('ASR_WORKER_ERROR'));
      console.error('[wepo] ASR worker 启动失败', error.message);
    });
    worker.on('exit', (code) => {
      if (!settled) {
        settled = true;
        clearTimeout(readyTimer);
        reject(new Error('ASR_START_FAILED'));
      }
      if (asrWorker === worker) { asrWorker = null; asrReadyPromise = null; }
      rejectAsrQueue(new Error('ASR_WORKER_EXITED'));
      if (code && code !== 0) console.error('[wepo] ASR worker 异常退出', code, asrWorkerStderr.slice(0, 400));
    });
  });
  return asrReadyPromise;
}

function transcribeWavFile(wavPath) {
  const run = async () => {
    if (asrQueue.length >= 12) throw new Error('ASR_BUSY');
    await ensureAsrWorker();
    return new Promise((resolve, reject) => {
      const entry = { resolve, reject };
      entry.timer = setTimeout(() => {
        const index = asrQueue.indexOf(entry);
        if (index >= 0) asrQueue.splice(index, 1);
        reject(new Error('ASR_TIMEOUT'));
      }, 90000);
      asrQueue.push(entry);
      try {
        asrWorker.stdin.write(wavPath + '\n');
      } catch {
        /* worker 退出时由 exit 处理 reject */
      }
    });
  };
  const result = asrQueueTail.then(run, run);
  asrQueueTail = result.catch(() => undefined);
  return result;
}

function runAsrCommand(command, args, timeoutMs = 60000) {
  return new Promise((resolve, reject) => {
    const child = spawn(command, args, { stdio: ['ignore', 'ignore', 'pipe'] });
    let stderr = '';
    child.stderr.on('data', (chunk) => {
      stderr = (stderr + chunk.toString('utf8')).slice(-2000);
    });
    const timer = setTimeout(() => {
      try { child.kill('SIGKILL'); } catch { /* ignore */ }
      reject(new Error('COMMAND_TIMEOUT'));
    }, timeoutMs);
    child.on('error', (error) => {
      clearTimeout(timer);
      reject(error);
    });
    child.on('close', (code) => {
      clearTimeout(timer);
      if (code === 0) resolve();
      else reject(new Error('COMMAND_FAILED ' + code + ' ' + stderr.slice(0, 200)));
    });
  });
}

async function readStoredVoiceBuffer(item) {
  const localPath = item.storedName ? path.join(store.uploadDir, item.storedName) : '';
  if (localPath && fs.existsSync(localPath)) return fs.readFileSync(localPath);
  const cos = cosStorage();
  const key = item.cosKey || (item.storageClass === 'COS' && item.storedName ? cos.keyFor(item.storedName, item.ownerId) : '');
  if (cos.enabled() && key) return cos.getBuffer(key);
  throw new Error('VOICE_FILE_MISSING');
}

async function transcribeStoredVoice(item) {
  fs.mkdirSync(ASR_TMP_DIR, { recursive: true });
  const jobId = randomUUID();
  const ext = String(item.ext || path.extname(item.name || '') || 'm4a').replace(/[^a-z0-9]/gi, '').slice(0, 8) || 'm4a';
  const inputPath = path.join(ASR_TMP_DIR, `in-${jobId}.${ext}`);
  const wavPath = path.join(ASR_TMP_DIR, `in-${jobId}.wav`);
  try {
    const buffer = await readStoredVoiceBuffer(item);
    if (!buffer || !buffer.length) throw new Error('VOICE_FILE_EMPTY');
    fs.writeFileSync(inputPath, buffer);
    await runAsrCommand('ffmpeg', [
      '-nostdin', '-y', '-hide_banner', '-loglevel', 'error',
      '-i', inputPath, '-t', '180', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', wavPath
    ], 60000);
    return await transcribeWavFile(wavPath);
  } finally {
    fs.rmSync(inputPath, { force: true });
    fs.rmSync(wavPath, { force: true });
  }
}

app.post('/api/messages/:id/transcribe', auth, async (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) {
    return res.status(403).json({ error: '无权访问该会话' });
  }
  if (message.type !== 'voice') return res.status(400).json({ error: '仅支持语音消息转文字' });
  if (message.recalled) return res.status(400).json({ error: '已撤回的消息不能转文字' });
  if (typeof message.transcript === 'string' && message.transcript.trim()) {
    return res.json({ text: message.transcript, cached: true });
  }
  if (!rateLimit(`transcribe:${req.user.id}`, 30, 60 * 1000)) {
    return res.status(429).json({ error: '转文字过于频繁，请稍后再试' });
  }
  const metaUrl = String(message.meta?.url || '');
  const urlFileId = /^\/api\/files\/(f[a-f0-9-]+)(?:\?|$)/i.exec(metaUrl)?.[1] || '';
  const fileId = String(message.meta?.fileId || urlFileId || '');
  const item = data.drive.find((f) => f.id === fileId && f.type === 'file');
  if (!item) return res.status(404).json({ error: '语音文件不存在' });
  const extOk = /^(m4a|aac|mp3|wav|ogg|webm|amr|opus|3gp|flac)$/i.test(String(item.ext || ''));
  const mimeOk = /^(audio\/|video\/)/i.test(String(item.mime || ''));
  if (!extOk && !mimeOk) return res.status(400).json({ error: '不支持的语音格式' });
  if ((Number(item.size) || 0) > 30 * 1024 * 1024) return res.status(413).json({ error: '语音文件过大' });
  try {
    const text = (await transcribeStoredVoice(item)).trim();
    if (!text) return res.status(422).json({ error: '未能识别出文字，请重试' });
    message.transcript = text;
    message.transcriptAt = new Date().toISOString();
    store.persist();
    broadcastConversation(conv, {
      type: 'message:transcript',
      messageId: message.id,
      transcript: text,
      conversationId: conv.id
    }, null);
    res.json({ text, cached: false });
  } catch (error) {
    const code = String(error?.message || '');
    if (code === 'ASR_NOT_INSTALLED') return res.status(503).json({ error: '语音转文字服务尚未配置' });
    if (code === 'ASR_TIMEOUT' || code === 'ASR_START_TIMEOUT' || code === 'COMMAND_TIMEOUT') {
      return res.status(504).json({ error: '语音转文字超时，请稍后重试' });
    }
    if (code === 'ASR_BUSY') return res.status(429).json({ error: '转文字请求较多，请稍后重试' });
    console.error('[wepo] 语音转文字失败', code.slice(0, 200));
    res.status(502).json({ error: '语音转文字失败，请稍后重试' });
  }
});

// 阅后即焚消息：仅接收方一次性查看；返回正文后立即销毁，双方均不可再查看
app.post('/api/messages/:id/view-burn', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权查看该消息' });
  if (!message.burnAfterRead) return res.status(400).json({ error: '该消息不是阅后即焚消息' });
  if (message.burned) return res.status(410).json({ error: '该消息已销毁，无法再次查看' });
  if (message.senderId === req.user.id) return res.status(403).json({ error: '阅后即焚消息仅对方可查看一次' });
  const content = String(message.content || '');
  message.burned = true;
  message.burnedAt = new Date().toISOString();
  message.burnedBy = req.user.id;
  message.content = '';
  store.persist();
  const burnPayload = {
    type: 'message:burned',
    messageId: message.id,
    conversationId: conv.id,
    burnedBy: req.user.id
  };
  sendToUsers([...new Set([...conversationMembers(conv), ...(conv.memberIds || []), message.senderId, req.user.id])], burnPayload);
  res.json({ ok: true, messageId: message.id, content, burned: true });
});

// 单条消息删除：仅对当前账号隐藏该消息，不影响对方或其他成员（撤回仍使用 recall）。
app.delete('/api/messages/:id', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权操作该消息' });
  if (conv.ai) return res.status(400).json({ error: 'AI 助手会话消息不可删除' });
  const hidden = new Set(Array.isArray(message.hiddenFor) ? message.hiddenFor : []);
  hidden.add(req.user.id);
  message.hiddenFor = [...hidden];
  store.persist();
  res.json({ ok: true, id: message.id });
});

app.post('/api/messages/:id/recall', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  if (message.recalled) return res.status(400).json({ error: '消息已撤回' });
  const recallConv = data.conversations.find((c) => c.id === message.conversationId);
  if (recallConv?.ai) return res.status(400).json({ error: 'AI 助手会话消息不可撤回' });
  if (message.senderId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '只能撤回自己的消息' });
  const age = Date.now() - new Date(message.createdAt).getTime();
  if (message.senderId === req.user.id && age > 3 * 60 * 1000) {
    return res.status(400).json({ error: '已超过 3 分钟，无法撤回' });
  }
  message.recalled = true;
  message.content = '';
  message.meta = {};
  message.iv = null;
  delete message.transcript;
  delete message.transcriptAt;
  store.persist();
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (conv) broadcastConversation(conv, { type: 'message:recall', messageId: message.id, conversationId: conv.id });
  res.json({ ok: true });
});

// 单聊密钥信封补发：已持有 CEK 的设备（发送方或同账号旧设备）可为缺失的新设备补充信封。
app.post('/api/messages/:id/e2e/envelopes', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) {
    return res.status(403).json({ error: '无权访问该消息' });
  }
  if (!message.encrypted || message.e2e !== 'direct' || !message.keyEnvelopes ||
      typeof message.keyEnvelopes !== 'object' || Array.isArray(message.keyEnvelopes)) {
    return res.status(400).json({ error: '该消息不支持补发密钥信封' });
  }
  const memberSet = new Set(conversationMembers(conv).concat([req.user.id]));
  const body = req.body || {};
  const incoming = sanitizeDeviceE2EEnvelopes(
    body.envelopes !== undefined ? body.envelopes : body.keyEnvelopes,
    { by: req.user.id, allowedUsers: memberSet }
  );
  const existing = { ...message.keyEnvelopes };
  let added = 0;
  for (const [uid, devices] of Object.entries(incoming)) {
    const target = { ...(existing[uid] || {}) };
    for (const [devId, env] of Object.entries(devices)) {
      if (target[devId]) continue;
      target[devId] = { iv: env.iv, data: env.data };
      added += 1;
    }
    if (Object.keys(target).length > 0) existing[uid] = target;
  }
  if (added > 0) {
    message.keyEnvelopes = existing;
    store.persist();
    broadcastConversation(conv, {
      type: 'message:envelopes',
      messageId: message.id,
      keyEnvelopes: existing,
      by: req.user.id
    }, null);
  }
  res.json({ messageId: message.id, keyEnvelopes: existing, added });
});

app.post('/api/messages/:id/favorite', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) {
    return res.status(403).json({ error: '无权收藏该消息' });
  }
  // 本人删除聊天记录后，不能再按已知消息 ID 读取或修改其收藏状态。
  if (visibleMessagesFor(req.user, message.conversationId, [message]).length === 0) {
    return res.status(404).json({ error: '消息不存在或已从本人记录中删除' });
  }
  if (message.burnAfterRead) return res.status(400).json({ error: '阅后即焚消息不支持收藏' });
  const favorite = req.body?.favorite !== false;
  message.favoritedBy = Array.isArray(message.favoritedBy) ? message.favoritedBy : [];
  message.favoriteAt = message.favoriteAt && typeof message.favoriteAt === 'object' ? message.favoriteAt : {};
  if (favorite) {
    if (!message.favoritedBy.includes(req.user.id)) message.favoritedBy.push(req.user.id);
    const requestedAt = Date.parse(String(req.body?.favoriteAt || ''));
    message.favoriteAt[req.user.id] = Number.isFinite(requestedAt)
      ? new Date(requestedAt).toISOString()
      : message.favoriteAt[req.user.id] || new Date().toISOString();
  } else {
    message.favoritedBy = message.favoritedBy.filter((id) => id !== req.user.id);
    delete message.favoriteAt[req.user.id];
  }
  store.persist();
  sendToUsers([req.user.id], {
    type: 'message:favorite',
    messageId: message.id,
    conversationId: message.conversationId,
    favoritedBy: message.favoritedBy,
    favoriteAt: message.favoriteAt
  });
  res.json({ message: sanitizeMessageForClient(message) });
});

app.get('/api/me/favorites', auth, (req, res) => {
  const convIds = new Set(visibleConversations(req.user.id).map((c) => c.id));
  const messages = data.messages
    .filter((m) => convIds.has(m.conversationId) &&
      visibleMessagesFor(req.user, m.conversationId, [m]).length > 0 &&
      !m.burnAfterRead &&
      Array.isArray(m.favoritedBy) && m.favoritedBy.includes(req.user.id))
    .sort((a, b) => {
      const left = Date.parse(a.favoriteAt?.[req.user.id] || a.createdAt);
      const right = Date.parse(b.favoriteAt?.[req.user.id] || b.createdAt);
      return right - left;
    });
  res.json({ messages });
});

app.delete('/api/conversations/:id/messages', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) {
    return res.status(404).json({ error: '会话不存在或无权访问' });
  }
  if (conv.ai) return res.status(400).json({ error: 'AI 助手会话记录不可清空' });
  const now = new Date();
  // 水位取当前时间而非最后一条消息时间，避免同一毫秒的历史消息漏删。
  req.user.historyClearedAt = req.user.historyClearedAt || {};
  const previous = Date.parse(req.user.historyClearedAt[conv.id] || '');
  if (!Number.isFinite(previous) || previous < now.getTime()) {
    req.user.historyClearedAt[conv.id] = now.toISOString();
  }
  req.user.readCursors = req.user.readCursors || {};
  req.user.readCursors[conv.id] = req.user.historyClearedAt[conv.id];
  store.persist();
  sendToUsers([req.user.id], {
    type: 'conversation:history-cleared',
    conversationId: conv.id,
    userId: req.user.id,
    clearedAt: req.user.historyClearedAt[conv.id]
  });
  audit(req.user.id, '删除本人聊天记录', conv.name || conv.id, clientIp(req));
  res.json({ ok: true, id: conv.id, clearedAt: req.user.historyClearedAt[conv.id] });
});

// 端到端加密按会话开关（默认关闭）：
// - 单聊：每位成员独立开启，双方都开启后才自动加密（e2eEnabledBy 同时包含双方）；
// - 群聊：仅群主、群管理员或平台管理员/高管可开启或关闭（e2eEnabledBy 非空即开启）；
// - 全员群/部门群、AI 助手、系统会话不支持。
app.post('/api/conversations/:id/e2e-pref', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在或无权访问' });
  if (conv.ai || conv.type === 'system' || (conv.type === 'group' && (conv.allHands || conv.departmentId))) {
    return res.status(400).json({ error: '该会话不支持端到端加密' });
  }
  if (conv.type !== 'group' && conv.type !== 'direct') return res.status(400).json({ error: '该会话不支持端到端加密' });
  const enabled = req.body?.enabled === true;
  if (conv.type === 'group') {
    const allowed = conv.ownerId === req.user.id || ['admin', 'exec'].includes(req.user.role) ||
      (Array.isArray(conv.adminIds) && conv.adminIds.includes(req.user.id));
    if (!allowed) return res.status(403).json({ error: '仅群主或管理员可开启端到端加密' });
    conv.e2eEnabledBy = enabled ? [req.user.id] : [];
  } else {
    const set = new Set(Array.isArray(conv.e2eEnabledBy) ? conv.e2eEnabledBy : []);
    if (enabled) set.add(req.user.id);
    else set.delete(req.user.id);
    conv.e2eEnabledBy = [...set];
  }
  store.persist();
  audit(req.user.id, enabled ? '开启端到端加密' : '关闭端到端加密', conv.name || conv.id, clientIp(req));
  const payload = {
    type: 'conversation:e2e-pref',
    conversationId: conv.id,
    e2eEnabledBy: conv.e2eEnabledBy,
    e2eActive: conversationE2eActive(conv)
  };
  sendToUsers([...new Set([...conversationMembers(conv), ...(conv.memberIds || []), req.user.id])], payload);
  res.json({ ok: true, conversationId: conv.id, e2eEnabledBy: conv.e2eEnabledBy, e2eActive: conversationE2eActive(conv) });
});

// 对方水印与禁止截图：任一成员开启后，会话内其他成员端将铺满水印（姓名+手机号）并禁止截图当前聊天页
app.post('/api/conversations/:id/watermark', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在或无权访问' });
  if (conv.ai || (conv.type !== 'direct' && conv.type !== 'group')) {
    return res.status(400).json({ error: '该会话不支持水印与防截图设置' });
  }
  const enabled = req.body?.enabled === true;
  const set = new Set(Array.isArray(conv.watermarkBy) ? conv.watermarkBy : []);
  if (enabled) set.add(req.user.id);
  else set.delete(req.user.id);
  conv.watermarkBy = [...set];
  store.persist();
  const payload = { type: 'conversation:watermark', conversationId: conv.id, watermarkBy: conv.watermarkBy };
  sendToUsers([...new Set([...conversationMembers(conv), ...(conv.memberIds || [])])], payload);
  audit(req.user.id, enabled ? '开启对方水印与防截图' : '关闭对方水印与防截图', conv.name || conv.id, clientIp(req));
  res.json({ ok: true, conversationId: conv.id, watermarkBy: conv.watermarkBy });
});

app.post('/api/conversations/:id/read', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  // 本人已读游标与回执开关无关；它只用于自己的未读数，不向其他成员公开。
  const readAt = new Date();
  const previousCursor = Date.parse(req.user.readCursors?.[conv.id] || '');
  if (!Number.isFinite(previousCursor) || previousCursor < readAt.getTime()) {
    req.user.readCursors = req.user.readCursors || {};
    req.user.readCursors[conv.id] = readAt.toISOString();
  }
  let changed = false;
  let readMessageIds = [];
  if (req.user.settings?.readReceipt !== false) {
    // 已读回执只覆盖本人仍可见的消息；删除点之前的历史不应该在进入空会话时被补报为已读。
    const visible = new Set(visibleMessagesFor(req.user, conv.id, data.messages).map((message) => message.id));
    for (const message of data.messages) {
      if (visible.has(message.id) && !message.readBy.includes(req.user.id)) {
        message.readBy.push(req.user.id);
        readMessageIds.push(message.id);
        changed = true;
      }
    }
  }
  store.persist();
  if (changed) {
    sendToUsers(
      conversationMembers(conv).filter((id) => id !== req.user.id && userById(id)?.settings?.readReceipt !== false),
      { type: 'conversation:read', conversationId: conv.id, userId: req.user.id, messageIds: readMessageIds }
    );
  }
  res.json({ ok: true, readAt: req.user.readCursors[conv.id] });
});

app.post('/api/conversations/:id/pin', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  conv.pinned = conv.pinned || [];
  conv.pinned = conv.pinned.includes(req.user.id)
    ? conv.pinned.filter((id) => id !== req.user.id)
    : [...conv.pinned, req.user.id];
  store.persist();
  res.json({ pinned: conv.pinned.includes(req.user.id) });
});

app.post('/api/conversations/:id/mute', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  conv.muted = conv.muted || [];
  conv.muted = conv.muted.includes(req.user.id)
    ? conv.muted.filter((id) => id !== req.user.id)
    : [...conv.muted, req.user.id];
  store.persist();
  res.json({ muted: conv.muted.includes(req.user.id) });
});

app.post('/api/conversations/:id/ding', auth, (req, res) => {
  // DING 功能黑名单：被限制的用户无法发送任何 DING。
  if ((data.dingBlocked || []).includes(req.user.id)) {
    return res.status(403).json({ error: '你已被限制使用 DING 功能' });
  }
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权操作该会话' });
  if (isOrganizationGroup(conv) && !(req.user.id === conv.ownerId || req.user.role === 'admin' || req.user.role === 'exec')) {
    return res.status(403).json({ error: `${conv.allHands ? '全员群' : '部门群'} DING 仅管理员可用` });
  }
  // 管理员 DING 不受频率限制；普通成员仍保留 10 次/10 分钟的保护。
  if (req.user.role !== 'admin' && !rateLimit(`ding:${req.user.id}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: 'DING 发送过于频繁' });
  }
  const text = String(req.body?.text || '请尽快查看会话').slice(0, 200);
  const message = {
    id: 'm' + randomUUID().slice(0, 10),
    conversationId: conv.id,
    senderId: req.user.id,
    type: 'text',
    content: `【DING】${text}`,
    meta: { ding: true },
    createdAt: new Date().toISOString(),
    readBy: [req.user.id],
    recalled: false,
    encrypted: false,
    iv: null
  };
  data.messages.push(message);
  const targets = conversationMembers(conv).filter((id) => id !== req.user.id && id !== 'bot');
  for (const id of targets) {
    notify(id, {
      type: 'ding',
      title: `${req.user.name} DING 了你`,
      body: `${conv.name}：${text}`,
      link: `/chat/${conv.id}`,
      senderId: req.user.id,
      senderName: req.user.name,
      senderTitle: req.user.title || '',
      deptName: deptNameOf(req.user.deptId)
    });
  }
  audit(req.user.id, 'DING 提醒', `${conv.name} · ${targets.length} 人`, clientIp(req));
  store.persist();
  broadcastConversation(conv, { type: 'message:new', message, conversationId: conv.id }, req.user.id);
  sendToUsers([req.user.id], { type: 'message:new', message, conversationId: conv.id });
  res.json({ dinged: targets.length, message });
});

app.post('/api/admin/ding/audio', auth, async (req, res, next) => {
  if (!['admin', 'exec'].includes(req.user.role)) return res.status(403).json({ error: '仅管理员可发送 DING 语音' });
  if (!rateLimit(`ding-audio:${req.user.id}`, 30, 10 * 60 * 1000)) {
    return res.status(429).json({ error: 'DING 语音发送过于频繁' });
  }
  const target = userById(String(req.body?.to || ''));
  if (!target || target.role === 'bot') return res.status(400).json({ error: '请选择有效的接收成员' });
  const dataUrl = String(req.body?.dataUrl || '');
  const match = /^data:(audio\/[a-z0-9.+-]+);base64,([A-Za-z0-9+/=\s]+)$/i.exec(dataUrl);
  if (!match) return res.status(400).json({ error: '请上传有效的音频文件' });
  const buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
  if (!buffer.length || buffer.length > 10 * 1024 * 1024) {
    return res.status(413).json({ error: 'DING 语音仅支持 10MB 以内的音频' });
  }
  const mime = match[1].toLowerCase();
  const rawName = String(req.body?.name || 'DING语音').split(/[\\/]/).pop().slice(0, 120) || 'DING语音';
  const ext = rawName.includes('.') ? rawName.split('.').pop().toLowerCase().slice(0, 12) : (mime.split('/')[1] || 'mp3');
  const storedName = randomUUID() + '.' + ext;
  const cos = cosStorage();
  const cosKey = cos.enabled() ? cos.keyFor(storedName, req.user.id) : '';
  try {
    if (cos.enabled()) {
      await cos.putBuffer(cosKey, buffer, mime);
    } else {
      fs.writeFileSync(path.join(store.uploadDir, storedName), buffer);
    }
  } catch (error) {
    return next(error);
  }
  const item = createStoredFile({
    ownerId: req.user.id,
    name: rawName,
    size: buffer.length,
    mime,
    ext,
    storedName,
    cosKey,
    parentId: null,
    visibility: 'enterprise',
    source: 'ding',
    savedToDrive: true,
    sha256: createHash('sha256').update(buffer).digest('hex')
  });
  const text = String(req.body?.text || '').trim().slice(0, 100);
  notify(target.id, {
    type: 'ding',
    title: `${req.user.name} 发来 DING 语音`,
    body: text || '请立即播放语音提醒',
    link: '/notifications',
    senderId: req.user.id,
    senderName: req.user.name,
    senderTitle: req.user.title || '',
    deptName: deptNameOf(req.user.deptId),
    audioUrl: `/api/files/${item.id}`,
    audioName: item.name
  });
  audit(req.user.id, '自定义 DING 语音', `${target.name} · ${item.name}`, clientIp(req));
  store.persist();
  res.json({ ok: true, item: publicFile(item) });
});

app.post('/api/conversations/:id/leave', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  if (conv.ai) return res.status(400).json({ error: 'AI 助手会话不可退出或删除' });
  if (isOrganizationGroup(conv)) return res.status(400).json({ error: '该群由组织架构同步，无法退出' });
  if (conv.type === 'direct') {
    conv.hiddenFor = [...new Set([...(conv.hiddenFor || []), req.user.id])];
  } else {
    conv.memberIds = (conv.memberIds || []).filter((id) => id !== req.user.id);
    conv.memberCount = conv.memberIds.length;
    if (conv.ownerId === req.user.id) {
      conv.ownerId = conv.memberIds[0] || 'u1';
    }
    if (conv.memberIds.length === 0) {
      data.conversations = data.conversations.filter((c) => c.id !== conv.id);
      data.messages = data.messages.filter((m) => m.conversationId !== conv.id);
    }
  }
  store.persist();
  res.json({ ok: true });
});

app.post('/api/conversations/:id/members', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  if (!canManageGroup(conv, req.user)) {
    return res.status(403).json({ error: '仅群主或管理员可管理成员' });
  }
  if (isOrganizationGroup(conv)) return res.status(400).json({ error: '该群成员由组织架构自动同步' });
  const ids = Array.isArray(req.body?.memberIds) ? req.body.memberIds.filter((id) => userById(id)) : [];
  conv.memberIds = [...new Set([...(conv.memberIds || []), ...ids])];
  conv.memberCount = conv.memberIds.length;
  store.persist();
  res.json({ conversation: conv });
});

function canManageGroup(conv, user) {
  if (!conv || conv.type !== 'group' || !user) return false;
  if (user.role === 'admin' || user.role === 'exec') return true;
  if (conv.ownerId === user.id) return true;
  return Array.isArray(conv.adminIds) && conv.adminIds.includes(user.id);
}

app.patch('/api/conversations/:id', auth, async (req, res, next) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  if (conv.type !== 'group') return res.status(400).json({ error: '仅群聊支持该操作' });
  if (isOrganizationGroup(conv)) return res.status(400).json({ error: '该群资料由组织架构同步' });
  if (!canManageGroup(conv, req.user)) return res.status(403).json({ error: '仅群主或群管理员可修改群资料' });
  if (req.body?.name !== undefined) {
    const value = String(req.body.name).trim();
    if (!value || value.length > 60) return res.status(400).json({ error: '群名称需为 1-60 个字符' });
    conv.name = value;
  }
  if (req.body?.announcement !== undefined) {
    conv.announcement = String(req.body.announcement).slice(0, 1000);
  }
  if (typeof req.body?.avatarUrl === 'string') {
    if (req.body.avatarUrl === '') {
      if (conv.avatarCosKey) cosStorage().delete(conv.avatarCosKey).catch(() => {});
      delete conv.avatarCosKey;
      delete conv.avatarMime;
      conv.avatarVersion = (Number(conv.avatarVersion) || 0) + 1;
    } else {
      const parsed = parseProfileImage(req.body.avatarUrl, 1024 * 1024);
      if (!parsed) return res.status(400).json({ error: '请上传有效的群头像（JPG/PNG/WebP，最大 1MB）' });
      const match = /^data:image\/(jpeg|png|webp);base64,([\s\S]+)$/.exec(parsed);
      const cos = cosStorage();
      if (!match || !cos.enabled()) return res.status(503).json({ error: '群头像存储暂不可用，请稍后重试' });
      const buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
      const key = `${cos.prefix}/conversations/${conv.id}/avatar-${Date.now()}.${match[1]}`;
      try {
        await cos.putBuffer(key, buffer, `image/${match[1]}`);
      } catch {
        return res.status(502).json({ error: '群头像上传失败，请稍后重试' });
      }
      const previousKey = conv.avatarCosKey;
      conv.avatarCosKey = key;
      conv.avatarMime = `image/${match[1]}`;
      conv.avatarVersion = (Number(conv.avatarVersion) || 0) + 1;
      if (previousKey && previousKey !== key) cos.delete(previousKey).catch(() => {});
    }
  }
  if (Array.isArray(req.body?.adminIds)) {
    if (conv.ownerId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
      return res.status(403).json({ error: '仅群主可设置群管理员' });
    }
    conv.adminIds = [...new Set(req.body.adminIds.filter((id) => conv.memberIds.includes(id) && id !== conv.ownerId))];
  }
  audit(req.user.id, '修改群资料', conv.name, clientIp(req));
  store.persist();
  broadcastConversation(conv, { type: 'conversation:update', conversation: conv }, null);
  res.json({ conversation: conv });
});

app.get('/api/conversations/:id/avatar', auth, async (req, res, next) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '图片不存在' });
  const cos = cosStorage();
  if (!conv.avatarCosKey || !cos.enabled()) return res.status(404).json({ error: '图片不存在' });
  try {
    await serveCosImageCached(cos, conv.avatarCosKey, req, res, {
      'content-type': conv.avatarMime || 'image/jpeg'
    });
  } catch (error) {
    if (res.headersSent) return;
    next(error);
  }
});

app.delete('/api/conversations/:id/members/:userId', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  if (conv.type !== 'group' || isOrganizationGroup(conv)) return res.status(400).json({ error: '该群成员不可单独移出' });
  if (!canManageGroup(conv, req.user)) return res.status(403).json({ error: '仅群主或群管理员可移出成员' });
  const targetId = String(req.params.userId || '');
  if (targetId === conv.ownerId) return res.status(400).json({ error: '不能移出群主' });
  if (targetId === req.user.id) return res.status(400).json({ error: '请使用退出群聊' });
  if (!conv.memberIds.includes(targetId)) return res.status(404).json({ error: '成员不在群内' });
  if (req.user.id !== conv.ownerId && !['admin', 'exec'].includes(req.user.role) &&
      (conv.adminIds || []).includes(targetId)) {
    return res.status(403).json({ error: '群管理员不能移出其他管理员' });
  }
  conv.memberIds = conv.memberIds.filter((id) => id !== targetId);
  conv.memberCount = conv.memberIds.length;
  conv.adminIds = (conv.adminIds || []).filter((id) => id !== targetId);
  store.persist();
  sendToUsers([targetId], { type: 'conversation:removed', conversationId: conv.id });
  broadcastConversation(conv, { type: 'conversation:update', conversation: conv }, null);
  audit(req.user.id, '移出群成员', `${conv.name} · ${userById(targetId)?.name || targetId}`, clientIp(req));
  res.json({ conversation: conv });
});

app.delete('/api/conversations/:id', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(404).json({ error: '会话不存在' });
  if (conv.ai) return res.status(400).json({ error: 'AI 助手会话不可删除' });
  if (conv.type !== 'group' || isOrganizationGroup(conv)) return res.status(400).json({ error: '该群不可解散' });
  if (conv.ownerId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅群主可解散群聊' });
  }
  const members = conversationMembers(conv);
  data.conversations = data.conversations.filter((c) => c.id !== conv.id);
  data.messages = data.messages.filter((m) => m.conversationId !== conv.id);
  store.persist();
  sendToUsers(members, { type: 'conversation:removed', conversationId: conv.id });
  audit(req.user.id, '解散群聊', conv.name, clientIp(req));
  res.json({ ok: true, id: conv.id });
});

/* ------------------------------ 朋友圈 ------------------------------ */

function momentVisibleTo(moment, user) {
  if (!moment || !user) return false;
  if (moment.authorId === user.id) return true;
  if (moment.visibility === '全员可见') return true;
  if (moment.visibility === '仅自己' || moment.visibility === '指定成员') return false;
  return moment.visibility === deptNameOf(user.deptId);
}

app.post('/api/moments', auth, (req, res) => {
  const { content = '', images = [], visibility = '全员可见' } = req.body || {};
  if (!String(content).trim() && (!Array.isArray(images) || images.length === 0)) {
    return res.status(400).json({ error: '内容不能为空' });
  }
  if (String(content).length > 5000) return res.status(400).json({ error: '动态内容过长' });
  const allowedVisibility = new Set(['全员可见', '仅自己', '指定成员', deptNameOf(req.user.deptId)]);
  if (!allowedVisibility.has(visibility)) return res.status(400).json({ error: '可见范围不合法' });
  const rawImages = Array.isArray(images) ? images.slice(0, 9) : [];
  if (rawImages.some((src) => typeof src !== 'string' || !/^\/api\/files\/f[a-f0-9-]+(?:[?#]|$)/i.test(src) || src.length >= 500)) {
    return res.status(400).json({ error: '动态图片仅支持本站上传的附件' });
  }
  const imageIds = rawImages.map((src) => /^\/api\/files\/(f[a-f0-9-]+)/i.exec(src)[1]);
  for (const id of imageIds) {
    const item = data.drive.find((file) => file.id === id && file.type === 'file');
    if (!item || !canAccessFile(item, req.user)) return res.status(403).json({ error: '无权使用该图片' });
  }
  const safeImages = [];
  for (const id of imageIds) {
    const attachment = validateOutgoingAttachment({ fileId: id, url: `/api/files/${id}` }, req.user);
    if (attachment?.status) return res.status(attachment.status).json({ error: attachment.error });
    const fileId = attachment?.fileId || id;
    safeImages.push(`/api/files/${fileId}`);
  }
  const moment = {
    id: 'mo' + randomUUID().slice(0, 8),
    authorId: req.user.id,
    content: String(content).slice(0, 5000),
    images: safeImages,
    attachmentBound: safeImages.length > 0,
    visibility,
    createdAt: new Date().toISOString(),
    likes: [],
    comments: []
  };
  data.moments.unshift(moment);
  store.persist();
  const recipients = data.users
    .filter((u) => u.role !== 'bot' && momentVisibleTo(moment, u))
    .map((u) => u.id);
  sendToUsers(recipients, { type: 'moment:new', moment });
  res.json({ moment });
});

app.patch('/api/moments/:id', auth, (req, res) => {
  const moment = data.moments.find((m) => m.id === req.params.id);
  if (!moment) return res.status(404).json({ error: '动态不存在' });
  if (moment.authorId !== req.user.id) return res.status(403).json({ error: '只能编辑自己发布的动态' });
  if (typeof req.body?.content === 'string') {
    if (req.body.content.length > 5000) return res.status(413).json({ error: '动态内容过长' });
    if (!req.body.content.trim() && moment.images.length === 0) return res.status(400).json({ error: '内容不能为空' });
    moment.content = req.body.content;
  }
  if (typeof req.body?.visibility === 'string') {
    const allowedVisibility = new Set(['全员可见', '仅自己', '指定成员', deptNameOf(req.user.deptId)]);
    if (!allowedVisibility.has(req.body.visibility)) return res.status(400).json({ error: '可见范围不合法' });
    moment.visibility = req.body.visibility;
  }
  moment.editedAt = new Date().toISOString();
  store.persist();
  audit(req.user.id, '编辑动态', moment.content.slice(0, 60), clientIp(req));
  res.json({ moment });
});

app.post('/api/moments/:id/like', auth, (req, res) => {
  const moment = data.moments.find((m) => m.id === req.params.id);
  if (!moment) return res.status(404).json({ error: '动态不存在' });
  if (!momentVisibleTo(moment, req.user)) return res.status(403).json({ error: '无权查看该动态' });
  const liked = moment.likes.includes(req.user.id);
  moment.likes = liked ? moment.likes.filter((id) => id !== req.user.id) : [...moment.likes, req.user.id];
  store.persist();
  res.json({ likes: moment.likes });
});

app.post('/api/moments/:id/comments', auth, (req, res) => {
  const moment = data.moments.find((m) => m.id === req.params.id);
  if (!moment) return res.status(404).json({ error: '动态不存在' });
  if (!momentVisibleTo(moment, req.user)) return res.status(403).json({ error: '无权查看该动态' });
  const content = String(req.body?.content || '').trim().slice(0, 1000);
  if (!content) return res.status(400).json({ error: '评论不能为空' });
  const comment = { id: 'mc' + randomUUID().slice(0, 8), userId: req.user.id, content, createdAt: new Date().toISOString() };
  moment.comments.push(comment);
  store.persist();
  if (moment.authorId !== req.user.id) {
    notify(moment.authorId, { type: 'moment', title: `${req.user.name}评论了你的动态`, body: content.slice(0, 50), link: '/moments' });
  }
  // 评论中的 @姓名 提醒对应成员
  const mentioned = data.users.filter((u) => u.role !== 'bot' && u.id !== req.user.id && u.id !== moment.authorId && content.includes(`@${u.name}`));
  for (const user of mentioned) {
    notify(user.id, { type: 'mention', title: `${req.user.name}在朋友圈提到了你`, body: content.slice(0, 60), link: '/moments' });
  }
  res.json({ comment });
});

app.delete('/api/moments/:id', auth, (req, res) => {
  const index = data.moments.findIndex((m) => m.id === req.params.id);
  if (index < 0) return res.status(404).json({ error: '动态不存在' });
  const moment = data.moments[index];
  if (moment.authorId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能删除自己发布的动态' });
  }
  data.moments.splice(index, 1);
  audit(req.user.id, '删除动态', moment.content.slice(0, 60), clientIp(req));
  store.persist();
  res.json({ ok: true, id: moment.id });
});

app.delete('/api/moments/:id/comments/:commentId', auth, (req, res) => {
  const moment = data.moments.find((m) => m.id === req.params.id);
  if (!moment) return res.status(404).json({ error: '动态不存在' });
  if (!momentVisibleTo(moment, req.user)) return res.status(403).json({ error: '无权访问该动态' });
  const index = moment.comments.findIndex((c) => c.id === req.params.commentId);
  if (index < 0) return res.status(404).json({ error: '评论不存在' });
  const comment = moment.comments[index];
  if (comment.userId !== req.user.id && moment.authorId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能删除自己的评论；动态作者可删除其动态下的评论' });
  }
  moment.comments.splice(index, 1);
  audit(req.user.id, '删除评论', `${moment.id} · ${comment.content.slice(0, 40)}`, clientIp(req));
  store.persist();
  res.json({ ok: true, id: comment.id });
});

/* ------------------------------ 考勤 ------------------------------ */

const dateKey = (d = new Date()) => {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
};

function distanceMeters(lat1, lng1, lat2, lng2) {
  const radius = 6371000;
  const toRad = (value) => (value * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * radius * Math.asin(Math.sqrt(a));
}

app.get('/api/attendance', auth, (req, res) => {
  res.json({ records: data.attendance.filter((a) => a.userId === req.user.id) });
});

app.post('/api/attendance/clock', auth, (req, res) => {
  const kind = req.body?.type === 'out' ? 'out' : 'in';
  const field = Boolean(req.body?.field);
  const latitude = Number(req.body?.latitude);
  const longitude = Number(req.body?.longitude);
  const accuracy = Number(req.body?.accuracy) || null;
  let distance = null;
  if (Number.isFinite(latitude) && Number.isFinite(longitude)) {
    distance = Math.round(distanceMeters(latitude, longitude, OFFICE_LAT, OFFICE_LNG));
  }
  if (!field) {
    if (distance === null) {
      return res.status(400).json({ error: '需要获取定位后才能打卡' });
    }
    if (distance > ATTENDANCE_RADIUS) {
      return res.status(400).json({ error: `当前距离办公区 ${distance} 米，超出打卡范围；可使用外勤打卡` });
    }
  }
  const today = dateKey();
  let record = data.attendance.find((a) => a.userId === req.user.id && a.date === today);
  const nowTime = new Date().toTimeString().slice(0, 5);
  if (!record) {
    record = {
      id: 'att-' + randomUUID().slice(0, 8),
      userId: req.user.id,
      date: today,
      clockIn: null,
      clockOut: null,
      status: '正常',
      location: '',
      method: ''
    };
    data.attendance.push(record);
  }
  if (kind === 'in') {
    // 幂等：首次已落库但响应丢失时，重试返回原记录，不覆盖时间也不误报失败。
    if (record.clockIn) return res.json({ record, duplicate: true });
    record.clockIn = nowTime;
    record.status = nowTime > '09:00' ? '迟到' : '正常';
  } else {
    if (!record.clockIn) return res.status(400).json({ error: '请先打上班卡' });
    if (record.clockOut) return res.json({ record, duplicate: true });
    record.clockOut = nowTime;
    record.status = record.status === '迟到' ? '迟到' : '正常';
  }
  record.location = field
    ? `外勤${distance !== null ? ` · 距办公区 ${distance} 米` : ''}`
    : `重庆总部 · 距办公区 ${distance} 米`;
  record.method = distance !== null ? `GPS${accuracy ? ` ±${Math.round(accuracy)}m` : ''}` : '外勤';
  audit(req.user.id, field ? '外勤打卡' : '考勤打卡', `${record.date} ${nowTime} · ${record.location}`, clientIp(req));
  store.persist();
  res.json({ record, distance });
});

/* ------------------------------ 审批 ------------------------------ */

const LEADER_TITLE = /主席|副主席|总裁|总经理|主任|负责人|总监|部长|经理/;
const HR_TITLE = /人事|人力资源|\bHR\b/i;
const FINANCE_TITLE = /财务|会计|合规/;
const OFFICE_TITLE = /办公室|综合|行政|秘书/;

function activeUsers() {
  return data.users.filter((u) => u.role !== 'bot' && (u.status || 'active') === 'active');
}

function deptNameOfId(deptId) {
  return data.departments.find((d) => d.id === deptId)?.name || '';
}

const isHrUser = (u) => Boolean(u) && (HR_TITLE.test(u.title || '') || /人事|人力资源/.test(deptNameOfId(u.deptId)));
const isFinanceUser = (u) => Boolean(u) && (FINANCE_TITLE.test(u.title || '') || /财务|合规/.test(deptNameOfId(u.deptId)));
const isOfficeUser = (u) => Boolean(u) && (OFFICE_TITLE.test(u.title || '') || /办公室|综合|行政/.test(deptNameOfId(u.deptId)));
const isExecutive = (u) => Boolean(u) && ['admin', 'exec', 'manager'].includes(u.role);

function pickReviewer(predicate, excludeIds = new Set()) {
  const pool = activeUsers().filter((u) => !excludeIds.has(u.id));
  return pool.find(predicate) || pool.find(isExecutive) || pool.find((u) => LEADER_TITLE.test(u.title || '')) || pool[0] || null;
}

function supervisorOf(user, excludeIds = new Set()) {
  if (!user) return pickReviewer(() => true, excludeIds);
  const dept = data.departments.find((d) => d.id === user.deptId);
  const leader = dept?.leaderId ? userById(dept.leaderId) : null;
  if (leader && leader.id !== user.id && !excludeIds.has(leader.id) && leader.role !== 'bot') return leader;
  return pickReviewer((u) => u.id !== user.id, excludeIds);
}

function pickExecutive(excludeIds = new Set(), applicantId = '') {
  const pool = activeUsers().filter((u) => !excludeIds.has(u.id) && u.id !== applicantId);
  return pool.find((u) => u.role === 'admin') || pool.find((u) => u.role === 'exec')
    || pool.find((u) => LEADER_TITLE.test(u.title || '')) || pool[0] || null;
}

function canManageHr(user) {
  return Boolean(user) && (['admin', 'exec'].includes(user.role) || isHrUser(user));
}

/** 按审批类型与金额生成审批链；审批人由组织架构动态解析，避免写死账号。 */
function buildApprovalSteps(type, amount, applicant, requestedIds = [], hrTargetId = null) {
  const chain = [];
  const used = new Set([applicant.id]);
  const add = (name, user) => {
    if (!user || user.role === 'bot' || user.status === 'frozen') return;
    if (used.has(user.id)) return;
    chain.push({ name, approverId: user.id, status: chain.length === 0 ? 'pending' : 'waiting', comment: '', time: null });
    used.add(user.id);
  };
  const text = String(type || '');
  if (text.includes('人事')) {
    add('HR 复核', pickReviewer(isHrUser, used) || pickExecutive(used, applicant.id));
    add('部门负责人', supervisorOf(hrTargetId ? userById(hrTargetId) : applicant, used));
    add('分管领导', pickExecutive(used, applicant.id));
  } else if (/请假|休假|外出|加班|调休/.test(text)) {
    add('直属主管', supervisorOf(applicant, used));
  } else if (/报销|费用|差旅|付款|采购|借款/.test(text)) {
    add('直属主管', supervisorOf(applicant, used));
    add('财务复核', pickReviewer(isFinanceUser, used) || pickExecutive(used, applicant.id));
    if (Number(amount) >= 10000) add('分管领导', pickExecutive(used, applicant.id));
  } else if (/用印|合同|法务|盖章/.test(text)) {
    add('直属主管', supervisorOf(applicant, used));
    add('合规复核', pickReviewer(isFinanceUser, used) || pickReviewer(isOfficeUser, used) || pickExecutive(used, applicant.id));
  } else {
    const requested = [...new Set(requestedIds)]
      .map((id) => userById(String(id)))
      .filter((u) => u && u.role !== 'bot' && (u.status || 'active') === 'active' && u.id !== applicant.id);
    if (requested.length) {
      requested.forEach((u, index) => add(index === 0 ? '审批人' : `审批人 ${index + 1}`, u));
    } else {
      add('直属主管', supervisorOf(applicant, used));
    }
  }
  if (!chain.length) {
    const fallback = pickExecutive(new Set([applicant.id]), applicant.id)
      || pickReviewer((u) => u.id !== applicant.id, new Set([applicant.id]));
    if (fallback && fallback.id !== applicant.id) add('审批人', fallback);
    // 组织内没有其他可用审批人时，由申请人本人（管理员）终审，保证流程可闭环
    if (!chain.length) {
      chain.push({
        name: applicant.role === 'admin' ? '管理员终审' : '本人审批',
        approverId: applicant.id,
        status: 'pending',
        comment: '',
        time: null
      });
    }
  }
  return chain;
}

function approvalTemplatePreview(type, amount, applicant, hrTargetId = null) {
  return buildApprovalSteps(type, amount, applicant, [], hrTargetId).map((step) => ({
    name: step.name,
    approverId: step.approverId,
    approverName: userById(step.approverId)?.name || ''
  }));
}

app.get('/api/approvals/template', auth, (req, res) => {
  const type = String(req.query.type || '通用');
  const amount = req.query.amount ? Number(req.query.amount) : null;
  const targetId = req.query.userId ? String(req.query.userId) : null;
  res.json({ steps: approvalTemplatePreview(type, amount, req.user, targetId) });
});

app.post('/api/approvals', auth, (req, res) => {
  const { title, type = '通用', amount = null, reason = '', form = {}, approverIds = [] } = req.body || {};
  if (!title?.trim()) return res.status(400).json({ error: '请填写审批标题' });
  let approvalAmount = null;
  if (amount !== null && amount !== undefined && amount !== '') {
    approvalAmount = Number(amount);
    if (!Number.isFinite(approvalAmount) || approvalAmount < 0) {
      return res.status(400).json({ error: '审批金额必须是有效的非负数字' });
    }
  }
  // 金额在现有 Web/Android/iOS 表单中均为可选；填写时必须是有限非负数。
  let hrAction = null;
  if (type === '人事' && req.body?.hrAction && typeof req.body.hrAction === 'object') {
    if (!canManageHr(req.user)) return res.status(403).json({ error: '仅 HR、管理员或高管可发起人事异动' });
    const kind = String(req.body.hrAction.kind || '');
    const target = userById(String(req.body.hrAction.userId || ''));
    if (!['转正', '调岗调薪', '离职', '合同续签'].includes(kind)) {
      return res.status(400).json({ error: '人事异动类型不合法' });
    }
    if (!target || target.role === 'bot') return res.status(400).json({ error: '人事异动目标成员不存在' });
    if (req.body.hrAction.deptId && !data.departments.some((d) => d.id === req.body.hrAction.deptId)) {
      return res.status(400).json({ error: '目标部门不存在' });
    }
    const effectiveAt = String(req.body.hrAction.effectiveAt || '').slice(0, 40);
    const effectiveDay = effectiveAt.slice(0, 10);
    if (effectiveAt && (!/^\d{4}-\d{2}-\d{2}/.test(effectiveAt) || !Number.isFinite(Date.parse(effectiveDay)))) {
      return res.status(400).json({ error: '人事生效日期不合法' });
    }
    // 当前版本在终审通过时立即执行，不能接收未来日期却提前改档。
    if (effectiveDay && effectiveDay > dateKey()) {
      return res.status(400).json({ error: '生效日期不能晚于今天' });
    }
    const contractEnd = String(req.body.hrAction.contractEnd || '').slice(0, 10);
    if (kind === '合同续签' && !/^\d{4}-\d{2}-\d{2}$/.test(contractEnd)) {
      return res.status(400).json({ error: '请选择有效的合同到期日' });
    }
    hrAction = {
      kind,
      userId: target.id,
      deptId: String(req.body.hrAction.deptId || ''),
      title: String(req.body.hrAction.title || '').slice(0, 80),
      effectiveAt,
      contractEnd,
      appliedAt: null
    };
  }
  const steps = buildApprovalSteps(type, approvalAmount, req.user, approverIds, hrAction?.userId);
  const instance = {
    id: 'a' + randomUUID().slice(0, 8),
    title,
    type,
    applicantId: req.user.id,
    amount: approvalAmount,
    reason,
    status: 'pending',
    revision: 0,
    steps,
    createdAt: new Date().toISOString(),
    form,
    hrAction
  };
  data.approvals.unshift(instance);
  store.persist();
  for (const step of steps.filter((s) => s.status === 'pending')) {
    notify(step.approverId, { type: 'approval', title: `${req.user.name}提交了${type}审批`, body: title, link: `/approvals/${instance.id}` });
  }
  res.json({ approval: instance });
});

function applyApprovedHrAction(instance, operator, ip = '') {
  const hr = instance.hrAction;
  if (!hr || hr.appliedAt) return;
  const target = userById(hr.userId);
  if (!target) {
    audit(operator.id, '人事异动生效失败', `目标成员不存在 · ${hr.kind}`, ip);
    return;
  }
  if (hr.kind === '转正') {
    target.employmentType = 'formal';
    target.probationPassedAt = hr.effectiveAt || new Date().toISOString().slice(0, 10);
  } else if (hr.kind === '调岗调薪') {
    if (hr.deptId) target.deptId = hr.deptId;
    if (hr.title) target.title = hr.title;
    if (hr.effectiveAt) target.jobChangedAt = hr.effectiveAt;
  } else if (hr.kind === '离职') {
    target.status = 'frozen';
    target.leftAt = hr.effectiveAt || new Date().toISOString().slice(0, 10);
    for (const [token, session] of Object.entries(data.sessions)) {
      if (session.userId === target.id) {
        delete data.sessions[token];
        closeSessionSockets(token);
      }
    }
  } else if (hr.kind === '合同续签') {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(hr.contractEnd || '')) {
      audit(operator.id, '人事异动生效失败', `${target.name} · 合同到期日无效`, ip);
      return;
    }
    target.contractEnd = hr.contractEnd;
  }
  hr.appliedAt = new Date().toISOString();
  audit(operator.id, '人事异动生效', `${target.name} · ${hr.kind}`, ip);
  notify(target.id, {
    type: 'approval',
    title: `人事流程已完成：${hr.kind}`,
    body: `审批「${instance.title}」已通过，组织档案已同步`,
    link: '/hr'
  });
}

function approvalRevisionConflict(instance, body) {
  if (typeof body?.revision !== 'number' || !Number.isInteger(body.revision) || body.revision < 0) return true;
  return body.revision !== Number(instance.revision || 0);
}

app.post('/api/approvals/:id/action', auth, (req, res) => {
  const instance = data.approvals.find((a) => a.id === req.params.id);
  if (!instance) return res.status(404).json({ error: '审批不存在' });
  const isAdminActor = req.user.role === 'admin';
  if (approvalRevisionConflict(instance, req.body)) {
    return res.status(409).json({ error: '审批已在其他设备更新，请刷新后重试', code: 'REVISION_CONFLICT' });
  }
  const action = req.body?.action === 'reject' ? 'reject' : 'approve';
  const comment = String(req.body?.comment || '');
  const index = instance.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
  if (index < 0) {
    // 管理员最高权限：对无审批节点（历史数据或单人组织）的流程直接终审
    if (!isAdminActor) return res.status(400).json({ error: '流程已结束' });
    instance.revision = Number(instance.revision || 0) + 1;
    if (action === 'reject') {
      instance.status = 'rejected';
    } else {
      instance.status = 'approved';
      instance.steps = (instance.steps || []).map((s) => ({ ...s, status: 'approved' }));
      applyApprovedHrAction(instance, req.user, clientIp(req));
    }
    audit(req.user.id, action === 'approve' ? '管理员终审通过' : '管理员终审驳回', instance.title, clientIp(req));
    store.persist();
    broadcastApproval(instance);
    if (instance.applicantId !== req.user.id) {
      notify(instance.applicantId, {
        type: 'approval',
        title: `你的审批${action === 'approve' ? '已通过' : '被驳回'}`,
        body: instance.title,
        link: `/approvals/${instance.id}`
      });
    }
    return res.json({ approval: instance });
  }
  if (req.body?.stepIndex !== undefined && Number(req.body.stepIndex) !== index) {
    return res.status(409).json({ error: '审批节点已在其他设备更新，请刷新后重试' });
  }
  const step = instance.steps[index];
  if (step.approverId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '当前节点不属于你' });
  instance.revision = Number(instance.revision || 0) + 1;
  step.status = action === 'approve' ? 'approved' : 'rejected';
  step.comment = comment;
  step.time = new Date().toISOString();
  if (action === 'reject') {
    instance.status = 'rejected';
    instance.steps = instance.steps.map((s) => (s.status === 'waiting' ? { ...s, status: 'skipped' } : s));
  } else {
    const next = instance.steps[index + 1];
    if (next) {
      next.status = 'current';
      notify(next.approverId, { type: 'approval', title: `审批待处理：${instance.title}`, body: `${req.user.name}已通过上一节点`, link: `/approvals/${instance.id}` });
    } else {
      instance.status = 'approved';
      applyApprovedHrAction(instance, req.user, clientIp(req));
    }
  }
  audit(req.user.id, action === 'approve' ? '审批通过' : '审批驳回', instance.title);
  store.persist();
  broadcastApproval(instance);
  if (instance.applicantId !== req.user.id) {
    notify(instance.applicantId, {
      type: 'approval',
      title: `你的审批${instance.status === 'approved' ? '已通过' : instance.status === 'rejected' ? '被驳回' : '有进展'}`,
      body: instance.title,
      link: `/approvals/${instance.id}`
    });
  }
  res.json({ approval: instance });
});

app.post('/api/approvals/:id/transfer', auth, (req, res) => {
  const instance = data.approvals.find((a) => a.id === req.params.id);
  if (!instance) return res.status(404).json({ error: '审批不存在' });
  if (approvalRevisionConflict(instance, req.body)) {
    return res.status(409).json({ error: '审批已在其他设备更新，请刷新后重试', code: 'REVISION_CONFLICT' });
  }
  const index = instance.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
  if (index < 0) {
    return req.body?.stepIndex !== undefined ? res.status(409).json({ error: '审批流程已在其他设备结束，请刷新' }) : res.status(400).json({ error: '流程已结束' });
  }
  if (req.body?.stepIndex !== undefined && Number(req.body.stepIndex) !== index) {
    return res.status(409).json({ error: '审批节点已在其他设备更新，请刷新后重试' });
  }
  const step = instance.steps[index];
  if (step.approverId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '当前节点不属于你' });
  }
  const target = userById(req.body?.to);
  if (!target || target.role === 'bot') return res.status(400).json({ error: '转交对象无效' });
  const comment = String(req.body?.comment || '').slice(0, 200);
  const previous = userById(step.approverId);
  instance.revision = Number(instance.revision || 0) + 1;
  step.approverId = target.id;
  step.comment = comment || `由 ${previous?.name || '审批人'} 转交`;
  audit(req.user.id, '转交审批', `${instance.title} → ${target.name}`, clientIp(req));
  store.persist();
  notify(target.id, {
    type: 'approval',
    title: `审批转交：${instance.title}`,
    body: `${req.user.name}将审批转交给你`,
    link: `/approvals/${instance.id}`
  });
  broadcastApproval(instance);
  res.json({ approval: instance });
});

app.post('/api/approvals/:id/add-signer', auth, (req, res) => {
  const instance = data.approvals.find((a) => a.id === req.params.id);
  if (!instance) return res.status(404).json({ error: '审批不存在' });
  if (approvalRevisionConflict(instance, req.body)) {
    return res.status(409).json({ error: '审批已在其他设备更新，请刷新后重试', code: 'REVISION_CONFLICT' });
  }
  const index = instance.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
  if (index < 0) {
    return req.body?.stepIndex !== undefined ? res.status(409).json({ error: '审批流程已在其他设备结束，请刷新' }) : res.status(400).json({ error: '流程已结束' });
  }
  if (req.body?.stepIndex !== undefined && Number(req.body.stepIndex) !== index) {
    return res.status(409).json({ error: '审批节点已在其他设备更新，请刷新后重试' });
  }
  const step = instance.steps[index];
  if (step.approverId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '当前节点不属于你' });
  }
  const target = userById(req.body?.userId);
  if (!target || target.role === 'bot') return res.status(400).json({ error: '加签对象无效' });
  const signer = {
    name: '加签',
    approverId: target.id,
    status: 'waiting',
    comment: String(req.body?.comment || '').slice(0, 200),
    time: null
  };
  instance.revision = Number(instance.revision || 0) + 1;
  instance.steps.splice(index + 1, 0, signer);
  audit(req.user.id, '审批加签', `${instance.title} + ${target.name}`, clientIp(req));
  store.persist();
  notify(target.id, {
    type: 'approval',
    title: `审批加签：${instance.title}`,
    body: `${req.user.name}将你加入审批流程`,
    link: `/approvals/${instance.id}`
  });
  broadcastApproval(instance);
  res.json({ approval: instance });
});

app.post('/api/approvals/:id/withdraw', auth, (req, res) => {
  const instance = data.approvals.find((a) => a.id === req.params.id);
  if (!instance) return res.status(404).json({ error: '审批不存在' });
  if (instance.applicantId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能撤回自己发起的审批' });
  }
  if (instance.status !== 'pending') {
    return res.status(400).json({ error: '当前状态的审批不能撤回' });
  }
  instance.status = 'withdrawn';
  instance.revision = Number(instance.revision || 0) + 1;
  instance.steps = instance.steps.map((s) => (['current', 'pending', 'waiting'].includes(s.status) ? { ...s, status: 'skipped' } : s));
  audit(req.user.id, '撤回审批', instance.title, clientIp(req));
  store.persist();
  broadcastApproval(instance);
  res.json({ approval: instance });
});

app.post('/api/approvals/:id/resubmit', auth, (req, res) => {
  const instance = data.approvals.find((a) => a.id === req.params.id);
  if (!instance) return res.status(404).json({ error: '审批不存在' });
  if (instance.applicantId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能重新提交自己发起的审批' });
  }
  if (!['rejected', 'withdrawn'].includes(instance.status)) {
    return res.status(400).json({ error: '仅已驳回或已撤回的审批可重新提交' });
  }
  const steps = buildApprovalSteps(instance.type, instance.amount, req.user, [], instance.hrAction?.userId);
  instance.steps = steps;
  instance.status = 'pending';
  instance.revision = Number(instance.revision || 0) + 1;
  audit(req.user.id, '重新提交审批', instance.title, clientIp(req));
  store.persist();
  for (const step of steps.filter((s) => s.status === 'pending')) {
    notify(step.approverId, { type: 'approval', title: `审批重新提交：${instance.title}`, body: `${req.user.name}重新提交了审批`, link: `/approvals/${instance.id}` });
  }
  broadcastApproval(instance);
  res.json({ approval: instance });
});

/* ------------------------------ 公文 ------------------------------ */

function pickDocOffice(author, excludeIds = new Set([author.id])) {
  return pickReviewer(isOfficeUser, excludeIds)
    || pickExecutive(new Set([...excludeIds, author.id]), author.id)
    || pickReviewer((u) => u.id !== author.id, excludeIds)
    || author;
}

/** 发文、收文、签报使用不同流转模板，节点按角色动态取人。 */
function buildDocumentSteps(type, author) {
  const steps = [];
  const used = new Set([author.id]);
  const add = (name, user) => {
    const target = user && user.role !== 'bot' ? user : author;
    steps.push({
      name,
      userId: target.id,
      status: steps.length === 0 ? 'current' : 'waiting',
      comment: '',
      time: null
    });
    used.add(target.id);
  };
  if (type === '收文') {
    add('登记', author);
    add('拟办', pickDocOffice(author, used));
    add('批办', pickExecutive(used, author.id));
    add('承办', author);
    add('归档', pickDocOffice(author, used));
  } else if (type === '签报') {
    add('拟稿', author);
    add('核稿', supervisorOf(author, used));
    add('签发', pickExecutive(used, author.id));
    add('归档', pickDocOffice(author, used));
  } else {
    add('拟稿', author);
    add('核稿', pickDocOffice(author, used));
    add('会签', supervisorOf(author, used));
    add('签发', pickExecutive(used, author.id));
    add('归档', pickDocOffice(author, used));
  }
  return steps;
}

function nextDocumentNo(type) {
  const year = new Date().getFullYear();
  const mark = type === '收文' ? '收' : type === '签报' ? '签' : '发';
  const pattern = new RegExp(`^WEPO〔${year}〕${mark}(\\d+)号$`);
  let max = 0;
  for (const doc of data.documents) {
    const match = String(doc.docNo || '').match(pattern);
    if (match) max = Math.max(max, Number(match[1]) || 0);
  }
  return `WEPO〔${year}〕${mark}${String(max + 1).padStart(3, '0')}号`;
}

app.post('/api/documents', auth, (req, res) => {
  const { title, type = '发文', secrecy = '内部', content = '', attachments = [] } = req.body || {};
  if (!title?.trim()) return res.status(400).json({ error: '请填写公文标题' });
  const doc = {
    id: 'doc' + randomUUID().slice(0, 8),
    title,
    docNo: nextDocumentNo(type),
    type,
    secrecy,
    status: '拟稿',
    authorId: req.user.id,
    createdAt: new Date().toISOString(),
    content,
    steps: buildDocumentSteps(type, req.user),
    attachments
  };
  data.documents.unshift(doc);
  store.persist();
  res.json({ document: doc });
});

function isValidPngSignature(dataUrl) {
  if (typeof dataUrl !== 'string' || !dataUrl.startsWith('data:image/png;base64,')) return false;
  let bytes;
  try {
    bytes = Buffer.from(dataUrl.slice(dataUrl.indexOf(',') + 1), 'base64');
  } catch {
    return false;
  }
  const pngHeader = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  if (bytes.length < 64 || !bytes.subarray(0, 8).equals(pngHeader)) return false;
  const width = bytes.readUInt32BE(16);
  const height = bytes.readUInt32BE(20);
  const bitDepth = bytes[24];
  const colorType = bytes[25];
  const interlace = bytes[28];
  if (width < 1 || height < 1 || width > 4096 || height > 2048) return false;
  if (![2, 6].includes(colorType) || bitDepth !== 8 || interlace !== 0) return false;
  const bytesPerPixel = colorType === 6 ? 4 : 3;
  let offset = 8;
  let idat = [];
  try {
    while (offset + 12 <= bytes.length) {
      const length = bytes.readUInt32BE(offset);
      const type = bytes.toString('ascii', offset + 4, offset + 8);
      const data = bytes.subarray(offset + 8, offset + 8 + length);
      if (type === 'IDAT') idat.push(data);
      if (type === 'IEND') break;
      offset += 12 + length;
    }
    if (!idat.length) return false;
    const raw = inflateSync(Buffer.concat(idat), { maxOutputLength: 16 * 1024 * 1024 });
    const rowBytes = width * bytesPerPixel + 1;
    if (raw.length < rowBytes * height) return false;
    for (let y = 0; y < height; y += 1) {
      const rowStart = y * rowBytes;
      const filter = raw[rowStart];
      const dataStart = rowStart + 1;
      for (let i = 0; i < rowBytes - 1; i += 1) {
        const current = dataStart + i;
        const left = i >= bytesPerPixel ? raw[current - bytesPerPixel] : 0;
        const up = y > 0 ? raw[current - rowBytes] : 0;
        const upLeft = y > 0 && i >= bytesPerPixel ? raw[current - rowBytes - bytesPerPixel] : 0;
        let predictor = 0;
        if (filter === 1) predictor = left;
        else if (filter === 2) predictor = up;
        else if (filter === 3) predictor = Math.floor((left + up) / 2);
        else if (filter === 4) {
          const p = left + up - upLeft;
          const pa = Math.abs(p - left);
          const pb = Math.abs(p - up);
          const pc = Math.abs(p - upLeft);
          predictor = pa <= pb && pa <= pc ? left : pb <= pc ? up : upLeft;
        } else if (filter !== 0) return false;
        raw[current] = (raw[current] + predictor) & 255;
      }
      for (let x = 0; x < width; x += 1) {
        const offset = dataStart + x * bytesPerPixel;
        const alpha = bytesPerPixel === 4 ? raw[offset + 3] : 255;
        if (alpha > 0 && (raw[offset] < 245 || raw[offset + 1] < 245 || raw[offset + 2] < 245)) return true;
      }
    }
    return false;
  } catch {
    return false;
  }
}

app.post('/api/documents/:id/action', auth, (req, res) => {
  const doc = data.documents.find((d) => d.id === req.params.id);
  if (!doc) return res.status(404).json({ error: '公文不存在' });
  const action = req.body?.action || 'approve';
  const comment = String(req.body?.comment || '');
  const signature = isValidPngSignature(req.body?.signature) ? req.body.signature : null;
  if (req.body?.signature !== undefined && req.body?.signature !== null && !signature) {
    return res.status(400).json({ error: '签名必须是真实、非空白的 PNG 手写签名' });
  }
  // 已退回只能由拟稿人重新提交；已归档/已完成的流程不允许任何设备继续写入。
  if (['已退回', '已归档', 'completed', 'archived', 'rejected'].includes(doc.status)) {
    return res.status(409).json({ error: '公文已退回或归档，不能继续办理' });
  }
  const index = doc.steps.findIndex((s) => s.status === 'current' || s.status === 'waiting');
  if (index < 0) return res.status(400).json({ error: '流程已结束' });
  const step = doc.steps[index];
  if (step.userId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '当前节点不属于你' });
  if (action === 'approve' && step.name === '签发') {
    if (!signature) return res.status(400).json({ error: '签发节点必须提交有效手写签名' });
    // 管理员可代签，但同样必须提交真实手写签名，禁止无签名绕过签发审计。
    if (req.user.role === 'admin') step.signedBy = req.user.id;
  }
  step.status = action === 'reject' ? 'rejected' : 'done';
  step.time = new Date().toISOString();
  step.comment = comment;
  if (signature && step.name === '签发') {
    doc.signature = signature;
    step.signature = signature;
  }
  if (action === 'reject') {
    doc.status = '已退回';
  } else {
    const next = doc.steps[index + 1];
    if (next) {
      next.status = 'current';
      doc.status = next.name === '归档' ? '待归档'
        : next.name === '签发' ? '待签发'
          : next.name === '批办' ? '待批办'
            : next.name === '拟办' ? '待拟办'
              : '流转中';
      notify(next.userId, { type: 'document', title: `公文待处理：${doc.title}`, body: `当前节点：${next.name}`, link: `/documents/${doc.id}` });
    } else {
      doc.status = '已归档';
    }
  }
  audit(req.user.id, action === 'reject' ? '驳回公文' : '公文流转', doc.title, clientIp(req));
  store.persist();
  res.json({ document: doc });
});

app.post('/api/documents/:id/resubmit', auth, (req, res) => {
  const doc = data.documents.find((d) => d.id === req.params.id);
  if (!doc) return res.status(404).json({ error: '公文不存在' });
  if (doc.authorId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能重新提交自己拟稿的公文' });
  }
  if (doc.status !== '已退回') return res.status(400).json({ error: '仅已退回的公文可重新提交' });
  const author = userById(doc.authorId);
  if (!author) return res.status(400).json({ error: '拟稿人不存在' });
  if (typeof req.body?.title === 'string' && req.body.title.trim()) {
    doc.title = req.body.title.trim().slice(0, 160);
  }
  if (typeof req.body?.content === 'string') {
    if (req.body.content.length > 50000) return res.status(413).json({ error: '公文正文过长' });
    doc.content = req.body.content;
  }
  if (Array.isArray(req.body?.attachments)) {
    doc.attachments = req.body.attachments
      .slice(0, 30)
      .map((item) => {
        if (typeof item === 'string') return { name: item.slice(0, 160) };
        if (!item || typeof item !== 'object') return null;
        const name = String(item.name || '附件').slice(0, 160);
        const fileId = typeof item.fileId === 'string' && /^f[a-f0-9-]+$/i.test(item.fileId) ? item.fileId : undefined;
        const url = fileId ? `/api/files/${fileId}` : (typeof item.url === 'string' && /^\/api\/files\/f[a-f0-9-]+$/i.test(item.url) ? item.url : undefined);
        return {
          name,
          ...(fileId ? { fileId } : {}),
          ...(url ? { url } : {}),
          ...(Number.isFinite(Number(item.size)) ? { size: Number(item.size) } : {}),
          ...(typeof item.ext === 'string' ? { ext: item.ext.slice(0, 16) } : {})
        };
      })
      .filter(Boolean);
  }
  doc.steps = buildDocumentSteps(doc.type, author);
  doc.status = '拟稿';
  doc.signature = null;
  audit(req.user.id, '重新提交公文', doc.title, clientIp(req));
  store.persist();
  res.json({ document: doc });
});

/* ------------------------------ 公告 ------------------------------ */

app.post('/api/announcements', auth, (req, res) => {
  if (!['admin', 'exec', 'manager'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅管理者可发布公告' });
  }
  const { title, content = '', scope = '全员', category = '公司通知', pinned = false, showOnEntry = true, showOnce = true } = req.body || {};
  if (!String(title || '').trim()) return res.status(400).json({ error: '请填写公告标题' });
  if (String(title).length > 120 || String(content).length > 20000) {
    return res.status(400).json({ error: '公告内容过长' });
  }
  const allowedScopes = new Set(['全员', ...data.departments.map((d) => d.name)]);
  if (!allowedScopes.has(scope)) return res.status(400).json({ error: '发布范围不合法' });
  const item = {
    id: 'an' + randomUUID().slice(0, 8),
    title: String(title).trim(),
    content: String(content),
    authorId: req.user.id,
    scope,
    category,
    pinned: Boolean(pinned),
    showOnEntry: showOnEntry !== false,
    showOnce: showOnce !== false,
    createdAt: new Date().toISOString(),
    readBy: [req.user.id],
    shownBy: []
  };
  data.announcements.unshift(item);
  audit(req.user.id, '发布公告', title, clientIp(req));
  store.persist();
  const recipients = data.users.filter(
    (u) =>
      u.role !== 'bot' &&
      u.id !== req.user.id &&
      (scope === '全员' || deptNameOf(u.deptId) === scope)
  );
  sendToUsers(recipients.map((u) => u.id), { type: 'announcement:new', announcement: item });
  for (const user of recipients) {
    notify(user.id, { type: 'announcement', title: `新公告：${title}`, body: String(content).slice(0, 50), link: `/announcements/${item.id}` });
  }
  res.json({ announcement: item });
});

app.post('/api/announcements/:id/read', auth, (req, res) => {
  const item = data.announcements.find((a) => a.id === req.params.id);
  if (!item) return res.status(404).json({ error: '公告不存在' });
  if (!visibleAnnouncementsFor(req.user).some((a) => a.id === item.id)) {
    return res.status(403).json({ error: '无权查看该公告' });
  }
  if (!item.readBy.includes(req.user.id)) item.readBy.push(req.user.id);
  if (!Array.isArray(item.shownBy)) item.shownBy = [];
  if (!item.shownBy.includes(req.user.id)) item.shownBy.push(req.user.id);
  recordContentView(req.user, 'announcement', item.id, item.title, clientIp(req));
  store.persist();
  res.json({ readBy: item.readBy, shownBy: item.shownBy });
});

app.post('/api/announcements/:id/shown', auth, (req, res) => {
  const item = data.announcements.find((a) => a.id === req.params.id);
  if (!item) return res.status(404).json({ error: '公告不存在' });
  if (!visibleAnnouncementsFor(req.user).some((a) => a.id === item.id)) {
    return res.status(403).json({ error: '无权查看该公告' });
  }
  if (!Array.isArray(item.shownBy)) item.shownBy = [];
  if (!item.shownBy.includes(req.user.id)) {
    item.shownBy.push(req.user.id);
    store.persist();
  }
  recordContentView(req.user, 'announcement', item.id, item.title, clientIp(req));
  res.json({ shownBy: item.shownBy });
});

app.patch('/api/announcements/:id', auth, (req, res) => {
  const item = data.announcements.find((a) => a.id === req.params.id);
  if (!item) return res.status(404).json({ error: '公告不存在' });
  if (item.authorId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅发布者或管理员可编辑公告' });
  }
  if (typeof req.body?.title === 'string') {
    const title = req.body.title.trim();
    if (!title) return res.status(400).json({ error: '请填写公告标题' });
    if (title.length > 120) return res.status(413).json({ error: '公告标题过长' });
    item.title = title;
  }
  if (typeof req.body?.content === 'string') {
    if (req.body.content.length > 20000) return res.status(413).json({ error: '公告内容过长' });
    item.content = req.body.content;
  }
  if (typeof req.body?.scope === 'string') {
    const allowedScopes = new Set(['全员', ...data.departments.map((d) => d.name)]);
    if (!allowedScopes.has(req.body.scope)) return res.status(400).json({ error: '发布范围不合法' });
    item.scope = req.body.scope;
  }
  if (typeof req.body?.category === 'string') item.category = req.body.category.slice(0, 40);
  if (typeof req.body?.pinned === 'boolean') item.pinned = req.body.pinned;
  if (typeof req.body?.showOnEntry === 'boolean') item.showOnEntry = req.body.showOnEntry;
  if (typeof req.body?.showOnce === 'boolean') item.showOnce = req.body.showOnce;
  item.updatedAt = new Date().toISOString();
  audit(req.user.id, '编辑公告', item.title, clientIp(req));
  store.persist();
  res.json({ announcement: item });
});

app.delete('/api/announcements/:id', auth, (req, res) => {
  const index = data.announcements.findIndex((a) => a.id === req.params.id);
  if (index < 0) return res.status(404).json({ error: '公告不存在' });
  const item = data.announcements[index];
  if (item.authorId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅发布者或管理员可删除公告' });
  }
  data.announcements.splice(index, 1);
  audit(req.user.id, '删除公告', item.title, clientIp(req));
  store.persist();
  res.json({ ok: true });
});

app.post('/api/announcements/:id/ding', auth, (req, res) => {
  const item = data.announcements.find((a) => a.id === req.params.id);
  if (!item) return res.status(404).json({ error: '公告不存在' });
  if (item.authorId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅发布者或管理员可催读' });
  }
  const targets = data.users.filter(
    (u) =>
      u.id !== req.user.id &&
      u.role !== 'bot' &&
      !item.readBy.includes(u.id) &&
      (item.scope === '全员' || deptNameOf(u.deptId) === item.scope)
  );
  for (const user of targets) {
    notify(user.id, {
      type: 'ding',
      category: 'announcement',
      title: `催读：${item.title}`,
      body: '请尽快阅读并确认',
      link: `/announcements/${item.id}`,
      senderId: req.user.id,
      senderName: req.user.name,
      senderTitle: req.user.title || '',
      deptName: deptNameOf(req.user.deptId)
    });
  }
  audit(req.user.id, '公告催读', item.title, clientIp(req));
  store.persist();
  res.json({ dinged: targets.length, readBy: item.readBy });
});

/* ------------------------------ 云盘 ------------------------------ */

app.post('/api/drive/folder', auth, (req, res) => {
  const { parentId = null } = req.body || {};
  const name = String(req.body?.name || '').replace(/[\\/]/g, '-').trim().slice(0, 120);
  if (!name) return res.status(400).json({ error: '请输入文件夹名称' });
  const parentError = parentFolderError(req.user, parentId);
  if (parentError) return res.status(parentError.status).json({ error: parentError.error });
  const visibility = inheritedDriveVisibility(parentId, req.body?.visibility);
  const folder = {
    id: 'f' + randomUUID().slice(0, 8),
    name: name.trim(),
    type: 'folder',
    parentId,
    ownerId: req.user.id,
    visibility,
    createdAt: new Date().toISOString(),
    size: 0
  };
  data.drive.push(folder);
  store.persist();
  res.json({ item: folder });
});

// 消息与云盘允许任意文件类型；大小、个人配额、磁盘、权限和文件名仍必须校验。
// 可执行/宏文件在客户端只能下载后由用户主动打开，不能作为网页内联内容执行。
function messageFileIds(message) {
  const ids = new Set();
  const fileId = String(message?.meta?.fileId || '');
  if (/^f[a-f0-9-]+$/i.test(fileId)) ids.add(fileId);
  const url = String(message?.meta?.url || '');
  const match = /^\/api\/files\/(f[a-f0-9-]+)(?:\?|$)/i.exec(url);
  if (match) ids.add(match[1]);
  return ids;
}

function momentFileIds(moment) {
  const ids = new Set();
  for (const raw of Array.isArray(moment?.images) ? moment.images : []) {
    const match = /^\/api\/files\/(f[a-f0-9-]+)(?:[?#]|$)/i.exec(String(raw || ''));
    if (match) ids.add(match[1]);
  }
  return ids;
}

function repairLegacyAttachmentBindings() {
  const fileOwners = new Map(data.drive.map((item) => [item.id, item.ownerId]));
  let changed = false;
  for (const message of data.messages) {
    if (message.meta?.attachmentBound === true) continue;
    const ids = messageFileIds(message);
    if (!ids.size) continue;
    const trustedSender = [...ids].every((id) => fileOwners.get(id) === message.senderId);
    if (trustedSender) {
      message.meta = { ...(message.meta || {}), attachmentBound: true };
      changed = true;
    }
  }
  for (const moment of data.moments) {
    if (moment.attachmentBound === true) continue;
    const ids = momentFileIds(moment);
    if (!ids.size) continue;
    const trustedAuthor = [...ids].every((id) => fileOwners.get(id) === moment.authorId);
    if (trustedAuthor) {
      moment.attachmentBound = true;
      changed = true;
    }
  }
  if (changed) store.persist();
}
repairLegacyAttachmentBindings();

function canAccessFile(item, user) {
  if (!item || item.type !== 'file') return false;
  if (item.ownerId === user.id) return true;
  if (user.role === 'admin' || user.role === 'exec') return true;
  const visibility = item.visibility || 'enterprise';
  if (visibility === 'enterprise' && item.source !== 'message' && item.savedToDrive !== false) return true;
  if (data.moments.some((moment) => moment.attachmentBound === true && momentFileIds(moment).has(item.id) && momentVisibleTo(moment, user))) {
    return true;
  }
  return data.messages.some((message) => {
    if (message.meta?.attachmentBound !== true || !messageFileIds(message).has(item.id)) return false;
    const conv = data.conversations.find((c) => c.id === message.conversationId);
    return Boolean(conv && conversationVisibleTo(conv, user.id));
  });
}

function validateOutgoingAttachment(meta, user) {
  const rawId = String(meta?.fileId || '');
  const rawUrl = String(meta?.url || '');
  const urlId = /^\/api\/files\/(f[a-f0-9-]+)(?:\?|$)/i.exec(rawUrl)?.[1] || '';
  if (!rawId && !urlId) return null;
  if (rawId && !/^f[a-f0-9-]+$/i.test(rawId)) return { status: 400, error: '附件 ID 无效' };
  if (rawId && urlId && rawId !== urlId) return { status: 400, error: '附件信息不一致' };
  const fileId = rawId || urlId;
  const item = data.drive.find((f) => f.id === fileId && f.type === 'file');
  if (!item || !canAccessFile(item, user)) return { status: 403, error: '无权发送该附件' };
  if (item.ownerId !== user.id && user.role !== 'admin' && user.role !== 'exec') {
    const existing = data.drive.find((other) => other.source === 'message' && other.savedToDrive === false &&
      other.ownerId === user.id && other.sourceFileId === item.id);
    if (existing) return { file: existing, fileId: existing.id };
    const duplicate = {
      ...item,
      id: 'f' + randomUUID().slice(0, 8),
      ownerId: user.id,
      parentId: null,
      createdAt: new Date().toISOString(),
      visibility: 'conversation',
      source: 'message',
      savedToDrive: false,
      sourceFileId: item.id
    };
    data.drive.push(duplicate);
    return { file: duplicate, fileId: duplicate.id };
  }
  return { file: item, fileId };
}

// 单文件大小不再人为设限：分片直接流式写入腾讯云 COS，不占用服务器磁盘；
// 仅受对象存储单对象分片数上限约束（10000 片 × 最大 16MB/片 ≈ 160GB）。
const MAX_PART_BYTES = 16 * 1024 * 1024;
const MAX_UPLOAD_PARTS = 10000;
const MAX_FILE_SIZE = MAX_PART_BYTES * MAX_UPLOAD_PARTS;
const MIN_FREE_DISK = Math.max(0, Number(process.env.WEPO_MIN_FREE_DISK) || 2 * 1024 ** 3);
const uploadTempDir = path.join(store.uploadDir, '.uploads');
fs.mkdirSync(uploadTempDir, { recursive: true });

function reconcileUploadSessions() {
  let changed = false;
  const validTempNames = new Set();
  for (const session of data.uploadSessions) {
    if (!['initialized', 'uploading', 'ready'].includes(session.status)) continue;
    // 直传 COS 的分片上传没有本地临时文件：分片已逐个写入对象存储并持久化在 cosParts 中，按已确认偏移恢复即可
    if (session.directCos) {
      const received = Number.isSafeInteger(session.received) && session.received >= 0
        ? Math.min(session.received, session.size)
        : 0;
      session.received = received;
      session.status = received === session.size ? 'ready' : (received > 0 ? 'uploading' : 'initialized');
      continue;
    }
    const tempName = path.basename(String(session.tempName || ''));
    const tempPath = path.join(uploadTempDir, tempName);
    if (!/^[a-f0-9-]+\.part$/i.test(tempName) || !fs.existsSync(tempPath)) {
      session.status = 'cancelled';
      session.updatedAt = new Date().toISOString();
      changed = true;
      continue;
    }
    validTempNames.add(tempName);
    try {
      const size = fs.statSync(tempPath).size;
      const received = Number.isSafeInteger(session.received) && session.received >= 0
        ? Math.min(session.received, session.size)
        : 0;
      // 只保留已确认写入的完整偏移；崩溃时多出的半片由客户端重新上传。
      if (size !== received) fs.truncateSync(tempPath, received);
      session.received = received;
      session.status = received === session.size ? 'ready' : 'uploading';
      session.updatedAt = new Date().toISOString();
      changed = true;
    } catch {
      session.status = 'cancelled';
      changed = true;
    }
  }
  for (const name of fs.readdirSync(uploadTempDir)) {
    if (validTempNames.has(name)) continue;
    const fullPath = path.join(uploadTempDir, name);
    try {
      if (Date.now() - fs.statSync(fullPath).mtimeMs > 24 * 60 * 60 * 1000) fs.rmSync(fullPath, { force: true });
    } catch {
      // 单个临时文件清理失败不阻止服务启动。
    }
  }
  if (changed) store.persist();
}
reconcileUploadSessions();

function validateFileNameAndMime(name, rawMime) {
  const baseName = String(name || '').split(/[\\/]/).pop().slice(0, 200);
  if (!baseName) return { error: '文件名无效' };
  const rawMimeValue = String(rawMime || 'application/octet-stream').toLowerCase().split(';')[0].trim();
  const mime = /^[a-z0-9.+-]+\/[a-z0-9.+-]+$/.test(rawMimeValue) ? rawMimeValue : 'application/octet-stream';
  const ext = baseName.includes('.') ? baseName.split('.').pop().toLowerCase().slice(0, 20) : 'bin';
  return { baseName, mime, ext };
}
function checkParentFolder(parentId) {
  if (!parentId) return true;
  const parent = data.drive.find((f) => f.id === parentId);
  return Boolean(parent && parent.type === 'folder');
}
function canUseFolder(user, parentId) {
  let cursor = parentId || null;
  let guard = 0;
  while (cursor) {
    if (guard++ >= 32) return false;
    const folder = data.drive.find((f) => f.id === cursor && f.type === 'folder');
    if (!folder) return false;
    if (user.role !== 'admin' && user.role !== 'exec' && folder.ownerId !== user.id) {
      if ((folder.visibility || 'enterprise') !== 'enterprise') return false;
    }
    cursor = folder.parentId || null;
  }
  return true;
}
function parentFolderError(user, parentId) {
  if (!checkParentFolder(parentId)) return { status: 400, error: '目标文件夹不存在' };
  if (!canUseFolder(user, parentId)) return { status: 403, error: '无权使用该文件夹' };
  return null;
}
function inheritedDriveVisibility(parentId, requested) {
  // 未显式指定时：根目录属于个人云盘（私有），子目录继承父级；显式 enterprise 仍可共享。
  let visibility = ['enterprise', 'private', 'conversation'].includes(requested)
    ? requested
    : (parentId ? 'enterprise' : 'private');
  let cursor = parentId || null;
  let guard = 0;
  while (cursor && guard++ < 32) {
    const folder = data.drive.find((f) => f.id === cursor && f.type === 'folder');
    if (!folder) break;
    const parentVisibility = folder.visibility || 'enterprise';
    if (parentVisibility === 'private') return 'private';
    if (parentVisibility === 'conversation') visibility = 'conversation';
    cursor = folder.parentId || null;
  }
  return visibility;
}
function pendingUploadBytes(exceptId = null) {
  return data.uploadSessions.reduce((sum, session) => {
    if (session.id === exceptId || !['initialized', 'uploading', 'ready'].includes(session.status)) return sum;
    return sum + Math.max(0, (session.size || 0) - (session.received || 0));
  }, 0);
}
function diskSpaceError(requiredBytes, exceptId = null) {
  try {
    const stat = fs.statfsSync(store.uploadDir);
    const simulated = process.env.NODE_ENV === 'test' ? Number(process.env.WEPO_TEST_DISK_BYTES) : NaN;
    const available = Number.isFinite(simulated) && simulated >= 0 ? simulated : stat.bavail * stat.bsize;
    const reservedByOthers = pendingUploadBytes(exceptId);
    const required = requiredBytes + reservedByOthers + MIN_FREE_DISK;
    if (available < required) return `服务器可用磁盘不足：本次及其他未完成任务共需 ${Math.ceil(required / 1024 ** 3)} GiB（含 ${MIN_FREE_DISK / 1024 ** 3} GiB 预留）`;
  } catch {
    // 平台不支持 statfs 时不阻断小文件，由实际写入错误兜底。
  }
  return null;
}
function publicUploadSession(session) {
  return {
    id: session.id,
    name: session.name,
    size: session.size,
    received: session.received,
    chunkSize: session.chunkSize,
    status: session.status,
    source: session.source,
    fileId: session.fileId || '',
    createdAt: session.createdAt
  };
}
function findUploadSession(req, res) {
  const session = data.uploadSessions.find((s) => s.id === req.params.id && s.ownerId === req.user.id);
  if (!session) {
    res.status(404).json({ error: '上传任务不存在或无权访问' });
    return null;
  }
  return session;
}
function removeUploadTemp(session) {
  if (!session?.tempName) return;
  fs.rmSync(path.join(uploadTempDir, session.tempName), { force: true });
}
const DEFAULT_USER_QUOTA = Number(process.env.WEPO_DEFAULT_USER_QUOTA || 20 * 1024 ** 3);
function userQuotaBytes(user) {
  const value = Number(user?.storageQuota);
  return Number.isSafeInteger(value) && value >= 0 ? value : DEFAULT_USER_QUOTA;
}
function usedStorageBytes(userId) {
  return data.drive.reduce((sum, item) => item.type === 'file' && item.ownerId === userId ? sum + (Number(item.size) || 0) : sum, 0);
}
function quotaError(user, additionalBytes, exceptUploadId = null) {
  if (!user || user.role === 'admin' || user.role === 'exec') return null;
  const pending = data.uploadSessions.reduce((sum, session) => {
    if (session.id === exceptUploadId || session.ownerId !== user.id) return sum;
    if (!['initialized', 'uploading', 'ready'].includes(session.status)) return sum;
    return sum + Math.max(0, (Number(session.size) || 0) - (Number(session.received) || 0));
  }, 0);
  const used = usedStorageBytes(user.id) + pending;
  const quota = userQuotaBytes(user);
  if (used + additionalBytes > quota) {
    return `个人云盘容量不足：已用 ${(used / 1024 ** 3).toFixed(2)} GiB / 上限 ${(quota / 1024 ** 3).toFixed(2)} GiB，请清理文件或联系管理员调整`;
  }
  return null;
}
function cosSafeContentType(mime, ext) {
  const lowerExt = String(ext || '').toLowerCase();
  const lowerMime = String(mime || '').toLowerCase();
  if (lowerExt === 'apk' || lowerExt === 'ipa' ||
      lowerMime.includes('android.package-archive') || lowerMime.includes('ios-app-bundle') || lowerMime.includes('itunes')) {
    return 'application/octet-stream';
  }
  return mime || 'application/octet-stream';
}

function createStoredFile({ ownerId, name, size, mime, ext, storedName, cosKey = '', parentId = null, visibility = 'enterprise', source = 'drive', savedToDrive = true, sha256 = null }) {  const item = {
    id: 'f' + randomUUID().slice(0, 8),
    name,
    type: 'file',
    parentId,
    ownerId,
    createdAt: new Date().toISOString(),
    size,
    mime,
    ext,
    visibility,
    storedName,
    cosKey: cosKey || (storedName ? cosStorage().keyFor(storedName, ownerId) : ''),
    storageClass: cosStorage().enabled() ? 'COS' : 'LOCAL',
    source,
    savedToDrive,
    sha256
  };
  data.drive.push(item);
  return item;
}

app.post('/api/drive/upload', auth, async (req, res, next) => {
  if (!rateLimit(`upload:${req.user.id}`, 40, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '上传过于频繁，请稍后再试' });
  }
  const estimatedBytes = Math.floor(String(req.body?.dataUrl || '').length * 0.75);
  const shortage = diskSpaceError(estimatedBytes);
  if (shortage) return res.status(507).json({ error: shortage, code: 'INSUFFICIENT_STORAGE' });
  const { name, dataUrl, parentId = null, visibility, source = 'drive' } = req.body || {};
  if (!name || !dataUrl || !dataUrl.startsWith('data:')) return res.status(400).json({ error: '文件数据无效' });
  const sourceKind = source === 'message' ? 'message' : 'drive';
  const targetParentId = sourceKind === 'message' ? null : parentId;
  const match = /^data:([^;,]+)(?:;[^,]*)?;base64,([\s\S]*)$/.exec(dataUrl);
  if (!match) return res.status(400).json({ error: '文件格式不支持' });
  const validated = validateFileNameAndMime(name, match[1]);
  if (validated.error) return res.status(400).json({ error: validated.error });
  const parentError = parentFolderError(req.user, targetParentId);
  if (parentError) return res.status(parentError.status).json({ error: parentError.error });
  const buffer = Buffer.from(match[2], 'base64');
  if (!buffer.length || buffer.length > 24 * 1024 * 1024) return res.status(413).json({ error: '普通上传仅支持 24MB 以内，大文件请使用分片上传' });
  const quotaShortage = quotaError(req.user, buffer.length);
  if (quotaShortage) return res.status(507).json({ error: quotaShortage, code: 'USER_QUOTA_EXCEEDED' });
  const finalVisibility = sourceKind === 'message'
    ? 'conversation'
    : inheritedDriveVisibility(parentId, visibility);
  const storedName = randomUUID() + '.' + validated.ext;
  const cos = cosStorage();
  const cosKey = cos.enabled() ? cos.keyFor(storedName, req.user.id) : '';
  try {
    if (cos.enabled()) {
      await cos.putBuffer(cosKey, buffer, cosSafeContentType(validated.mime, validated.ext));
    } else {
      fs.writeFileSync(path.join(store.uploadDir, storedName), buffer);
    }
  } catch (error) {
    return next(error);
  }
  const item = createStoredFile({
    ownerId: req.user.id,
    name: validated.baseName,
    size: buffer.length,
    mime: validated.mime,
    ext: validated.ext,
    storedName,
    cosKey,
    parentId: targetParentId,
    visibility: finalVisibility,
    source: sourceKind,
    savedToDrive: sourceKind === 'drive',
    sha256: createHash('sha256').update(buffer).digest('hex')
  });
  audit(req.user.id, '上传文件', `${item.name} · ${item.size} bytes · ${sourceKind}`, clientIp(req));
  store.persist();
  res.json({ item: publicFile(item) });
});

app.post('/api/drive/uploads/init', auth, async (req, res, next) => {
  if (!rateLimit(`upload-init:${req.user.id}`, 60, 10 * 60 * 1000)) return res.status(429).json({ error: '上传任务创建过于频繁' });
  const name = String(req.body?.name || '');
  const size = Number(req.body?.size);
  const cos = cosStorage();
  let chunkSize = Math.min(MAX_PART_BYTES, Math.max(256 * 1024, Number(req.body?.chunkSize) || 4 * 1024 * 1024));
  const source = req.body?.source === 'message' ? 'message' : 'drive';
  const parentId = source === 'drive' ? String(req.body?.parentId || '') || null : null;
  const visibility = source === 'message'
    ? 'conversation'
    : inheritedDriveVisibility(parentId, req.body?.visibility);
  if (!Number.isSafeInteger(size) || size <= 0) return res.status(400).json({ error: '文件大小无效' });
  if (size > MAX_FILE_SIZE) return res.status(413).json({ error: '单个文件超过对象存储单对象上限（约 160GB）' });
  if (cos.enabled()) {
    // COS 分片要求除最后一片外每片 ≥1MB，且总片数 ≤10000：按文件大小动态放大分片，确保超大文件也能一次上传完成。
    chunkSize = Math.max(1024 * 1024, chunkSize);
    const minForParts = Math.ceil(size / MAX_UPLOAD_PARTS);
    if (minForParts > chunkSize) {
      chunkSize = Math.min(MAX_PART_BYTES, Math.ceil(minForParts / (1024 * 1024)) * 1024 * 1024);
    }
    chunkSize = Math.min(MAX_PART_BYTES, chunkSize);
  }
  const validated = validateFileNameAndMime(name, req.body?.mime);
  if (validated.error) return res.status(400).json({ error: validated.error });
  const parentError = parentFolderError(req.user, parentId);
  if (parentError) return res.status(parentError.status).json({ error: parentError.error });
  const quotaShortage = quotaError(req.user, size);
  if (quotaShortage) return res.status(507).json({ error: quotaShortage, code: 'USER_QUOTA_EXCEEDED' });
  const shortage = diskSpaceError(size);
  if (shortage && !cos.enabled()) return res.status(507).json({ error: shortage, code: 'INSUFFICIENT_STORAGE' });
  const session = {
    id: 'up' + randomUUID().replace(/-/g, ''),
    ownerId: req.user.id,
    tempName: '',
    name: validated.baseName,
    mime: validated.mime,
    ext: validated.ext,
    size,
    chunkSize,
    received: 0,
    parentId,
    visibility,
    source,
    cosUploadId: '',
    cosParts: [],
    status: 'initialized',
    sha256: null,
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString()
  };
  try {
    if (cos.enabled()) {
      // 直传 COS：初始化即创建多点上传任务并缓存 cosKey/storedName，后续分片直接写入 COS，全程不落服务器磁盘。
      const storedName = randomUUID() + '.' + validated.ext;
      const cosKey = cos.keyFor(storedName, req.user.id);
      const cosUploadId = await cos.multipartInit(cosKey, cosSafeContentType(validated.mime, validated.ext));
      session.directCos = true;
      session.storedName = storedName;
      session.cosKey = cosKey;
      session.cosUploadId = cosUploadId;
    } else {
      session.tempName = randomUUID() + '.part';
      fs.writeFileSync(path.join(uploadTempDir, session.tempName), Buffer.alloc(0));
    }
  } catch (error) {
    return next(error);
  }
  data.uploadSessions.unshift(session);
  store.persist();
  res.json({ upload: publicUploadSession(session), maxFileSize: MAX_FILE_SIZE });
});

app.get('/api/drive', auth, (req, res) => {
  if (req.query.itemId) {
    const item = data.drive.find((file) => file.id === req.query.itemId && file.type === 'file');
    if (!item || !canAccessFile(item, req.user)) return res.status(404).json({ error: '文件不存在或无权访问' });
    return res.json({ item: publicFile(item) });
  }
  res.json({ items: visibleDriveFor(req.user) });
});

app.get('/api/drive/uploads/:id', auth, (req, res) => {
  const session = findUploadSession(req, res);
  if (!session) return;
  if (['initialized', 'uploading', 'ready'].includes(session.status)) {
    try {
      const tempPath = path.join(uploadTempDir, session.tempName);
      const actualSize = fs.statSync(tempPath).size;
      if (actualSize < session.received) {
        session.received = actualSize;
        session.status = actualSize === session.size ? 'ready' : 'uploading';
        store.persist();
      }
    } catch {
      // 缺失的临时文件由后续分片写入错误或取消接口明确反馈。
    }
  }
  res.json({ upload: publicUploadSession(session) });
});

const uploadingParts = new Set();

app.put('/api/drive/uploads/:id', auth, express.raw({ type: 'application/octet-stream', limit: '16mb' }), async (req, res, next) => {
  const session = findUploadSession(req, res);
  if (!session) return;
  if (session.status !== 'initialized' && session.status !== 'uploading') return res.status(409).json({ error: '上传任务已结束', upload: publicUploadSession(session) });
  const offset = Number(req.query.offset ?? session.received);
  const body = Buffer.isBuffer(req.body) ? req.body : Buffer.alloc(0);
  if (!Number.isSafeInteger(offset) || offset !== session.received) return res.status(409).json({ error: '上传偏移已变化，请从 received 位置续传', upload: publicUploadSession(session) });
  if (!body.length || body.length > session.chunkSize) return res.status(400).json({ error: '分片为空或超过约定大小' });
  if (offset + body.length > session.size) return res.status(413).json({ error: '上传内容超过声明大小' });
  const quotaShortage = quotaError(req.user, session.size - session.received, session.id);
  if (quotaShortage) return res.status(507).json({ error: quotaShortage, code: 'USER_QUOTA_EXCEEDED' });
  if (session.directCos) {
    const cos = cosStorage();
    if (!cos.enabled() || !session.cosUploadId || !session.cosKey) return res.status(409).json({ error: '上传任务状态异常，请重新上传' });
    if (offset + body.length < session.size && body.length < 1024 * 1024) {
      return res.status(400).json({ error: '分片过小：除最后一片外每片至少 1MB', upload: publicUploadSession(session) });
    }
    if (uploadingParts.has(session.id)) {
      return res.status(409).json({ error: '分片正在写入，请稍后重试', upload: publicUploadSession(session) });
    }
    uploadingParts.add(session.id);
    try {
      const parts = Array.isArray(session.cosParts) ? session.cosParts : [];
      const partNumber = parts.length + 1;
      const etag = await cos.multipartPut(session.cosKey, session.cosUploadId, partNumber, body);
      session.cosParts = [...parts, { number: partNumber, etag }];
      session.received = offset + body.length;
      session.status = session.received === session.size ? 'ready' : 'uploading';
      session.updatedAt = new Date().toISOString();
      store.persist();
      res.json({ upload: publicUploadSession(session) });
    } catch (error) {
      next(error);
    } finally {
      uploadingParts.delete(session.id);
    }
    return;
  }
  const shortage = diskSpaceError(body.length, session.id);
  if (shortage && !cosStorage().enabled()) return res.status(507).json({ error: shortage, code: 'INSUFFICIENT_STORAGE' });
  const target = path.join(uploadTempDir, session.tempName);
  const fd = fs.openSync(target, 'r+');
  try {
    fs.writeSync(fd, body, 0, body.length, offset);
  } finally {
    fs.closeSync(fd);
  }
  session.received = offset + body.length;
  session.status = session.received === session.size ? 'ready' : 'uploading';
  session.updatedAt = new Date().toISOString();
  store.persist();
  res.json({ upload: publicUploadSession(session) });
});

const completingUploads = new Map();

app.post('/api/drive/uploads/:id/complete', auth, async (req, res, next) => {
  const session = findUploadSession(req, res);
  if (!session) return;
  if (session.status === 'completed' && session.fileId) {
    const existing = data.drive.find((f) => f.id === session.fileId);
    if (!existing) return res.status(410).json({ error: '上传文件记录已不存在，请重新上传' });
    return res.json({ item: publicFile(existing), upload: publicUploadSession(session) });
  }
  if (completingUploads.has(session.id)) {
    const result = await completingUploads.get(session.id).catch(() => null);
    if (result) return res.json(result);
    return res.status(409).json({ error: '文件正在完成校验，请稍后查询任务状态', code: 'UPLOAD_COMPLETING', upload: publicUploadSession(session) });
  }
  if (session.received !== session.size || session.status !== 'ready') return res.status(400).json({ error: '文件尚未接收完整', upload: publicUploadSession(session) });
  const expectedHash = String(req.body?.sha256 || '').toLowerCase();
  if (expectedHash && !/^[a-f0-9]{64}$/.test(expectedHash)) return res.status(400).json({ error: 'SHA-256 格式无效' });
  let resolveCompletion;
  const completion = new Promise((resolve) => { resolveCompletion = resolve; });
  completingUploads.set(session.id, completion);
  try {
    if (session.directCos) {
      // 直传 COS：分片已逐个写入对象存储，这里只需完成多点上传并登记文件记录。
      const cos = cosStorage();
      const parts = [...(session.cosParts || [])].sort((a, b) => Number(a.number) - Number(b.number));
      const expectedParts = Math.ceil(session.size / session.chunkSize);
      if (!cos.enabled() || !session.cosUploadId || !session.cosKey || !session.storedName) {
        return res.status(409).json({ error: '上传任务状态异常，请重新上传', upload: publicUploadSession(session) });
      }
      if (parts.length !== expectedParts) {
        return res.status(400).json({ error: '分片尚未上传完整', upload: publicUploadSession(session) });
      }
      try {
        await cos.multipartComplete(
          session.cosKey,
          session.cosUploadId,
          parts.map(({ number, etag }) => ({ number, etag }))
        );
      } catch (error) {
        // 完成请求超时重试时 COS 可能已合并成功：探测对象大小一致即视为完成，保证接口幂等
        const head = await cos.head(session.cosKey).catch(() => null);
        if (!head || Number(head.size) !== session.size) throw error;
      }
      const item = createStoredFile({
        ownerId: req.user.id,
        name: session.name,
        size: session.size,
        mime: session.mime,
        ext: session.ext,
        storedName: session.storedName,
        cosKey: session.cosKey,
        parentId: session.parentId,
        visibility: session.visibility,
        source: session.source,
        savedToDrive: session.source === 'drive',
        sha256: null
      });
      session.status = 'completed';
      session.fileId = item.id;
      session.updatedAt = new Date().toISOString();
      audit(req.user.id, '大文件上传完成', `${item.name} · ${item.size} bytes · ${session.source}`, clientIp(req));
      store.persist();
      const result = { item: publicFile(item), upload: publicUploadSession(session) };
      resolveCompletion(result);
      return res.json(result);
    }
    const tempPath = path.join(uploadTempDir, session.tempName);
    const hash = createHash('sha256');
    await new Promise((resolve, reject) => {
      const stream = fs.createReadStream(tempPath);
      stream.on('data', (chunk) => hash.update(chunk));
      stream.on('error', (error) => {
        if (error.code === 'ENOENT') {
          const missing = new Error('临时文件已丢失');
          missing.code = 'UPLOAD_TEMP_MISSING';
          reject(missing);
        } else {
          reject(error);
        }
      });
      stream.on('end', resolve);
    });
    if (session.status !== 'ready' || session.received !== session.size) {
      return res.status(409).json({ error: '上传状态已变化，请查询后重试', upload: publicUploadSession(session) });
    }
    const actualHash = hash.digest('hex');
    if (expectedHash && expectedHash !== actualHash) return res.status(422).json({ error: '文件校验失败，请重新上传', code: 'HASH_MISMATCH' });
    const storedName = randomUUID() + '.' + session.ext;
    const cos = cosStorage();
    const cosKey = cos.enabled() ? cos.keyFor(storedName, session.ownerId) : '';
    if (cos.enabled()) {
      let uploadId = session.cosUploadId;
      if (!uploadId) {
        uploadId = await cos.multipartInit(cosKey, cosSafeContentType(session.mime, session.ext));
        session.cosUploadId = uploadId;
        store.persist();
      }
      const known = new Map((session.cosParts || []).map((part) => [Number(part.number), part.etag]));
      const partSize = Math.max(5 * 1024 ** 2, session.chunkSize);
      const totalParts = Math.ceil(session.size / partSize);
      for (let number = 1; number <= totalParts; number += 1) {
        if (known.has(number)) continue;
        const start = (number - 1) * partSize;
        const end = Math.min(session.size, start + partSize);
        const md5 = createHash('md5');
        const chunks = [];
        let read = 0;
        await new Promise((resolve, reject) => {
          const stream = fs.createReadStream(tempPath, { start, end: end - 1 });
          stream.on('data', (chunk) => { chunks.push(chunk); md5.update(chunk); read += chunk.length; });
          stream.on('error', reject);
          stream.on('end', resolve);
        });
        if (read !== end - start) throw new Error('上传临时文件长度不足');
        const etag = await cos.multipartPut(cosKey, uploadId, number, Buffer.concat(chunks));
        known.set(number, etag);
        session.cosParts = [...known.entries()].sort(([a], [b]) => a - b).map(([number, etag]) => ({ number, etag }));
        store.persist();
      }
      await cos.multipartComplete(cosKey, uploadId, [...known.entries()].sort(([a], [b]) => a - b).map(([number, etag]) => ({ number, etag })));
    } else {
      try {
        fs.renameSync(tempPath, path.join(store.uploadDir, storedName));
      } catch (error) {
        if (error.code === 'ENOENT') return res.status(410).json({ error: '临时文件已丢失，请取消任务后重新上传', code: 'UPLOAD_TEMP_MISSING' });
        throw error;
      }
    }
    const item = createStoredFile({
      ownerId: req.user.id,
      name: session.name,
      size: session.size,
      mime: session.mime,
      ext: session.ext,
      storedName,
      cosKey,
      parentId: session.parentId,
      visibility: session.visibility,
      source: session.source,
      savedToDrive: session.source === 'drive',
      sha256: actualHash
    });
    session.status = 'completed';
    session.fileId = item.id;
    session.sha256 = actualHash;
    session.updatedAt = new Date().toISOString();
    audit(req.user.id, '大文件上传完成', `${item.name} · ${item.size} bytes · ${session.source}`, clientIp(req));
    store.persist();
    const result = { item: publicFile(item), upload: publicUploadSession(session) };
    resolveCompletion(result);
    res.json(result);
  } catch (error) {
    if (error.code === 'UPLOAD_TEMP_MISSING') {
      return res.status(410).json({ error: '临时文件已丢失，请取消任务后重新上传', code: 'UPLOAD_TEMP_MISSING' });
    }
    next(error);
  } finally {
    resolveCompletion(null);
    completingUploads.delete(session.id);
  }
});

app.delete('/api/drive/uploads/:id', auth, (req, res) => {
  const session = findUploadSession(req, res);
  if (!session) return;
  if (session.status === 'completed') return res.status(409).json({ error: '已完成的上传不能取消，请在云盘中删除文件' });
  if (session.directCos && session.cosUploadId) {
    const cos = cosStorage();
    if (cos.enabled() && session.cosKey) cos.multipartAbort(session.cosKey, session.cosUploadId).catch(() => {});
  }
  removeUploadTemp(session);
  session.status = 'cancelled';
  session.updatedAt = new Date().toISOString();
  store.persist();
  res.json({ ok: true });
});

async function sendStoredFile(req, res, item, inline = false) {
  const safeInlineMime = /^(image\/(jpeg|png|gif|webp|bmp)|audio\/(mpeg|mp4|ogg|wav|webm)|video\/(mp4|webm)|application\/pdf)$/i.test(item.mime || '');
  const canInline = inline && safeInlineMime;
  const disposition = canInline ? 'inline' : 'attachment';
  const headers = {
    'content-disposition': `${disposition}; filename*=UTF-8''${encodeURIComponent(item.name)}`,
    'content-type': canInline ? (item.mime || 'application/octet-stream') : 'application/octet-stream',
    'x-content-type-options': 'nosniff',
    'content-security-policy': "default-src 'none'; sandbox",
    'cache-control': 'private, max-age=3600'
  };
  const cos = cosStorage();
  const cosKey = item.cosKey || (item.storageClass === 'COS' && item.storedName ? cos.keyFor(item.storedName, item.ownerId) : '');
  let cosError = null;
  if (cos.enabled() && cosKey) {
    try {
      await cos.streamToResponse(cosKey, req, res, headers);
      return;
    } catch (error) {
      if (res.headersSent) return;
      cosError = error;
      // 腾讯云 COS 默认域名禁止分发 .apk / .ipa：内部复制为 .bin + application/octet-stream 后重试。
      const blockedApk = /\.(apk|ipa)$/i.test(cosKey) ||
        /\.(apk|ipa)$/i.test(item.storedName || '') ||
        /(android\.package-archive|ios-app-bundle|itunes)/i.test(item.mime || '');
      if (blockedApk) {
        try {
          const migratedKey = cos.keyFor(item.storedName || `${item.id}.${item.ext || 'bin'}`, item.ownerId);
          if (migratedKey && migratedKey !== cosKey) {
            await cos.copyObject(cosKey, migratedKey, 'application/octet-stream');
            item.cosKey = migratedKey;
            store.persist();
            cos.delete(cosKey).catch(() => {});
            await cos.streamToResponse(migratedKey, req, res, headers);
            return;
          }
        } catch (migrateError) {
          if (res.headersSent) return;
          console.error(JSON.stringify({ level: 'error', msg: 'COS APK 迁移失败', fileId: item.id, error: migrateError.message }));
        }
      }
      if (error.status !== 404 && error.status !== 502) throw error;
    }
  }
  const uploadBase = path.resolve(store.uploadDir);
  const fullPath = path.resolve(uploadBase, item.storedName || '');
  if (!item.storedName || !fullPath.startsWith(`${uploadBase}${path.sep}`) || !fs.existsSync(fullPath)) {
    if (cosError) {
      res.type('text/plain; charset=utf-8');
      console.error(JSON.stringify({ level: 'error', msg: 'COS 文件下载失败', fileId: item.id, cosKey: item.cosKey || cosKey, error: cosError.message }));
      return res.status(502).send(`WEPO 文件：${item.name}\n\n云端文件暂时无法读取，请稍后重试或联系管理员。\n`);
    }
    res.setHeader('Content-Disposition', `attachment; filename*=UTF-8''${encodeURIComponent(item.name)}`);
    res.type('text/plain; charset=utf-8');
    return res.status(404).send(`WEPO 文件：${item.name}\n\n该文件实体缺失，请联系管理员重新上传。\n`);
  }
  for (const [name, value] of Object.entries(headers)) res.setHeader(name, value);
  return res.sendFile(fullPath);
}

app.get('/api/files/:id', auth, async (req, res, next) => {
  try {
    const item = data.drive.find((f) => f.id === req.params.id);
    if (!item || item.type !== 'file') return res.status(404).json({ error: '文件不存在' });
    if (!canAccessFile(item, req.user)) return res.status(403).json({ error: '无权访问该文件' });
    const inline =
      req.query.download === '1'
        ? false
        : /^(image|audio|video)\//.test(item.mime || '') || item.mime === 'application/pdf';
    await sendStoredFile(req, res, item, inline);
  } catch (error) { next(error); }
});

app.get('/api/drive/:id/download', auth, async (req, res, next) => {
  try {
    const item = data.drive.find((f) => f.id === req.params.id);
    if (!item || item.type !== 'file') return res.status(404).json({ error: '文件不存在' });
    if (!canAccessFile(item, req.user)) return res.status(403).json({ error: '无权下载该文件' });
    await sendStoredFile(req, res, item, false);
  } catch (error) { next(error); }
});

// 生成 / 获取云盘文件的分享下载直链（仅文件所有者或管理员可生成；直链无需登录即可下载）。
app.post('/api/drive/:id/share', auth, (req, res) => {
  const item = data.drive.find((f) => f.id === req.params.id && f.type === 'file');
  if (!item) return res.status(404).json({ error: '文件不存在' });
  if (!canAccessFile(item, req.user)) return res.status(403).json({ error: '无权分享该文件' });
  if (item.ownerId !== req.user.id && req.user.role !== 'admin' && req.user.role !== 'exec') {
    return res.status(403).json({ error: '仅文件所有者或管理员可生成分享直链' });
  }
  let token = Object.entries(data.driveShares)
    .find(([, share]) => share && share.fileId === item.id && share.createdBy === req.user.id)?.[0];
  if (!token) {
    token = randomBytes(24).toString('base64url');
    data.driveShares[token] = {
      fileId: item.id,
      createdBy: req.user.id,
      createdAt: new Date().toISOString()
    };
    store.persist();
  }
  const base = (process.env.PUBLIC_BASE_URL || `${req.protocol}://${req.get('host')}`).replace(/\/+$/, '');
  res.json({
    token,
    url: `${base}/api/share/drive/${token}/download`,
    name: item.name,
    size: item.size
  });
});

app.delete('/api/drive/:id/share', auth, (req, res) => {
  const item = data.drive.find((f) => f.id === req.params.id && f.type === 'file');
  if (!item) return res.status(404).json({ error: '文件不存在' });
  if (item.ownerId !== req.user.id && req.user.role !== 'admin' && req.user.role !== 'exec') {
    return res.status(403).json({ error: '无权取消该文件的分享直链' });
  }
  let removed = 0;
  for (const [token, share] of Object.entries(data.driveShares)) {
    if (share && share.fileId === item.id) {
      delete data.driveShares[token];
      removed += 1;
    }
  }
  if (removed > 0) store.persist();
  res.json({ ok: true, removed });
});

// 公开下载直链：无需登录，直接返回文件（下载文件名保持原文件名）。
app.get(['/api/share/drive/:token/download', '/api/share/drive/:token'], async (req, res, next) => {
  try {
    if (!rateLimit(`share-drive:${clientIp(req)}`, 120, 60 * 1000)) {
      return res.status(429).type('text/plain; charset=utf-8').send('请求过于频繁，请稍后再试');
    }
    const share = data.driveShares[req.params.token];
    if (!share) return res.status(404).type('text/plain; charset=utf-8').send('分享链接不存在或已失效');
    const item = data.drive.find((f) => f.id === share.fileId && f.type === 'file');
    if (!item) {
      delete data.driveShares[req.params.token];
      store.persist();
      return res.status(404).type('text/plain; charset=utf-8').send('分享的文件已被删除');
    }
    res.setHeader('X-Robots-Tag', 'noindex, nofollow');
    await sendStoredFile(req, res, item, false);
  } catch (error) { next(error); }
});

app.post('/api/drive/:id/save', auth, (req, res) => {
  const item = data.drive.find((f) => f.id === req.params.id && f.type === 'file');
  if (!item || !canAccessFile(item, req.user)) return res.status(404).json({ error: '文件不存在或无权访问' });
  const parentId = String(req.body?.parentId || '') || null;
  const parentError = parentFolderError(req.user, parentId);
  if (parentError) return res.status(parentError.status).json({ error: parentError.error });
  const isMessageAttachment = item.source === 'message' || item.savedToDrive === false ||
    (!item.source && item.visibility === 'conversation');
  if (isMessageAttachment || (item.ownerId !== req.user.id && req.user.role !== 'admin')) {
    const existing = data.drive.find((other) => other.id !== item.id && other.source === 'drive' &&
      other.savedToDrive === true && other.ownerId === req.user.id && other.sourceFileId === item.id &&
      (other.parentId || null) === parentId);
    if (existing) return res.json({ item: publicFile(existing) });
    const duplicate = {
      ...item,
      id: 'f' + randomUUID().slice(0, 8),
      parentId,
      ownerId: req.user.id,
      createdAt: new Date().toISOString(),
      visibility: 'private',
      source: 'drive',
      savedToDrive: true,
      sourceFileId: item.id
    };
    data.drive.push(duplicate);
    store.persist();
    return res.json({ item: publicFile(duplicate) });
  }
  item.savedToDrive = true;
  item.source = 'drive';
  item.parentId = parentId;
  if (!item.visibility || item.visibility === 'conversation') item.visibility = item.ownerId === req.user.id ? 'private' : item.visibility;
  store.persist();
  res.json({ item: publicFile(item) });
});

app.patch('/api/drive/:id', auth, (req, res) => {
  const item = data.drive.find((f) => f.id === req.params.id);
  if (!item) return res.status(404).json({ error: '文件不存在' });
  if (item.ownerId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '无权修改该文件' });
  const name = String(req.body?.name || '').replace(/[\\/]/g, '-').trim().slice(0, 200);
  if (!name) return res.status(400).json({ error: '名称不能为空' });
  item.name = name;
  audit(req.user.id, '重命名文件', name, clientIp(req));
  store.persist();
  res.json({ item });
});

app.delete('/api/drive/:id', auth, async (req, res, next) => {
  const target = data.drive.find((f) => f.id === req.params.id);
  if (!target) return res.status(404).json({ error: '文件不存在' });
  if (target.ownerId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '无权删除该文件' });
  const ids = new Set([target.id]);
  let changed = true;
  while (changed) {
    changed = false;
    for (const item of data.drive) {
      if (item.parentId && ids.has(item.parentId) && !ids.has(item.id)) {
        ids.add(item.id);
        changed = true;
      }
    }
  }
  if (req.user.role !== 'admin' && req.user.role !== 'exec') {
    const hasOthersFiles = data.drive.some((item) => ids.has(item.id) && item.type === 'file' && item.ownerId !== req.user.id);
    if (hasOthersFiles) return res.status(403).json({ error: '文件夹内包含其他成员的文件，请先由管理员处理' });
  }
  const referencedFileIds = new Set([
    ...data.messages.flatMap((message) => [...messageFileIds(message)]),
    ...data.moments.flatMap((moment) => [...momentFileIds(moment)])
  ]);
  const retainedForMessages = new Set([...ids].filter((id) => referencedFileIds.has(id)));
  // 所有可能失败的权限检查必须先于内存变更；403 不得留下部分修改。
  for (const item of data.drive) {
    if (!retainedForMessages.has(item.id)) continue;
    item.source = 'message';
    item.savedToDrive = false;
    item.parentId = null;
    const onlyMomentReferenced = data.moments.some((moment) => moment.attachmentBound === true && momentFileIds(moment).has(item.id)) &&
      !data.messages.some((message) => messageFileIds(message).has(item.id));
    if (onlyMomentReferenced) {
      item.visibility = 'moment';
    } else {
      item.visibility = 'conversation';
    }
  }
  const remaining = data.drive.filter((item) => !ids.has(item.id) || retainedForMessages.has(item.id));
  const referencedStoredNames = new Set(remaining.map((item) => item.storedName).filter(Boolean));
  try {
    for (const item of data.drive) {
      if (!ids.has(item.id) || retainedForMessages.has(item.id) || !item.storedName || referencedStoredNames.has(item.storedName)) continue;
      const cosKey = item.cosKey || (item.storageClass === 'COS' ? cosStorage().keyFor(item.storedName, item.ownerId) : '');
      if (cosStorage().enabled() && cosKey) await cosStorage().delete(cosKey);
      const file = path.join(store.uploadDir, item.storedName);
      if (fs.existsSync(file)) fs.unlinkSync(file);
    }
  } catch (error) {
    return next(error);
  }
  data.drive = data.drive.filter((f) => !ids.has(f.id) || retainedForMessages.has(f.id));
  const aliveFileIds = new Set(data.drive.filter((f) => f.type === 'file').map((f) => f.id));
  for (const [token, share] of Object.entries(data.driveShares)) {
    if (!share || !aliveFileIds.has(share.fileId)) delete data.driveShares[token];
  }
  audit(req.user.id, '删除文件', target.name);
  store.persist();
  res.json({ deleted: [...ids] });
});

/* ------------------------------ 日程、待办、会议 ------------------------------ */

app.post('/api/events', auth, (req, res) => {
  const { title, start, end, location = '', attendees = [] } = req.body || {};
  if (!title?.trim() || !start) return res.status(400).json({ error: '请填写日程标题与时间' });
  const event = {
    id: 'e' + randomUUID().slice(0, 8),
    title,
    start,
    end: end || start,
    location,
    ownerId: req.user.id,
    attendees: [...new Set([req.user.id, ...attendees])],
    type: '日程'
  };
  data.events.push(event);
  store.persist();
  res.json({ event });
});

app.patch('/api/events/:id', auth, (req, res) => {
  const event = data.events.find((item) => item.id === req.params.id);
  if (!event) return res.status(404).json({ error: '日程不存在' });
  if (event.ownerId !== req.user.id && req.user.role !== 'admin' && req.user.role !== 'exec') {
    return res.status(403).json({ error: '只能修改自己创建的日程' });
  }
  if (typeof req.body?.title === 'string') {
    const title = req.body.title.trim().slice(0, 160);
    if (!title) return res.status(400).json({ error: '日程标题不能为空' });
    event.title = title;
  }
  if (typeof req.body?.start === 'string' && !Number.isNaN(Date.parse(req.body.start))) event.start = new Date(req.body.start).toISOString();
  if (typeof req.body?.end === 'string' && !Number.isNaN(Date.parse(req.body.end))) event.end = new Date(req.body.end).toISOString();
  if (typeof req.body?.location === 'string') event.location = req.body.location.slice(0, 160);
  if (Array.isArray(req.body?.attendees)) {
    event.attendees = [...new Set([event.ownerId, ...req.body.attendees.filter((id) => userById(id))])];
  }
  if (Date.parse(event.end) < Date.parse(event.start)) event.end = event.start;
  store.persist();
  audit(req.user.id, '修改日程', event.title, clientIp(req));
  res.json({ event });
});

app.delete('/api/events/:id', auth, (req, res) => {
  const index = data.events.findIndex((item) => item.id === req.params.id);
  if (index < 0) return res.status(404).json({ error: '日程不存在' });
  const event = data.events[index];
  if (event.ownerId !== req.user.id && req.user.role !== 'admin' && req.user.role !== 'exec') {
    return res.status(403).json({ error: '只能删除自己创建的日程' });
  }
  data.events.splice(index, 1);
  audit(req.user.id, '删除日程', event.title, clientIp(req));
  store.persist();
  res.json({ ok: true, id: event.id });
});

app.post('/api/todos', auth, (req, res) => {
  const { title, due, priority = 'medium', related = '' } = req.body || {};
  if (!title?.trim()) return res.status(400).json({ error: '请填写待办内容' });
  const todo = {
    id: 't' + randomUUID().slice(0, 8),
    title,
    done: false,
    due: due || new Date().toISOString(),
    ownerId: req.user.id,
    priority,
    related
  };
  data.todos.unshift(todo);
  store.persist();
  res.json({ todo });
});

app.patch('/api/todos/:id', auth, (req, res) => {
  const todo = data.todos.find((t) => t.id === req.params.id && t.ownerId === req.user.id);
  if (!todo) return res.status(404).json({ error: '待办不存在' });
  for (const key of ['title', 'due', 'priority', 'related']) {
    if (typeof req.body?.[key] === 'string') todo[key] = req.body[key];
  }
  if (typeof req.body?.done === 'boolean') todo.done = req.body.done;
  store.persist();
  res.json({ todo });
});

app.delete('/api/todos/:id', auth, (req, res) => {
  const before = data.todos.length;
  data.todos = data.todos.filter((t) => !(t.id === req.params.id && t.ownerId === req.user.id));
  store.persist();
  res.json({ deleted: before !== data.todos.length });
});

app.post('/api/meetings', auth, (req, res) => {
  const { title, start, duration = 30, participants = [], password = '', visibility = 'public' } = req.body || {};
  if (!String(title || '').trim() || !start) return res.status(400).json({ error: '请填写会议标题与时间' });
  const meetingPassword = String(password || '').trim();
  if (meetingPassword && meetingPassword.length < 4) {
    return res.status(400).json({ error: '会议密码至少 4 位' });
  }
  const meeting = {
    id: 'mt' + randomUUID().slice(0, 8),
    title: String(title).trim().slice(0, 120),
    start,
    duration: Number(duration) || 30,
    hostId: req.user.id,
    participants: [...new Set([req.user.id, ...participants.filter((id) => userById(id))])],
    status: 'upcoming',
    roomCode: 'WEPO-' + String(Math.floor(1000 + Math.random() * 9000)),
    kind: 'meeting',
    visibility: visibility === 'private' ? 'private' : 'public',
    chat: [],
    ...(meetingPassword ? { passwordHash: hashMeetingPassword(meetingPassword) } : {})
  };
  data.meetings.unshift(meeting);
  store.persist();
  for (const id of meeting.participants) {
    if (id !== req.user.id) {
      notify(id, { type: 'meeting', title: `会议邀请：${meeting.title}`, body: `${new Date(start).toLocaleString('zh-CN')}${meetingPassword ? ' · 需要会议密码' : ''}`, link: `/meetings/${meeting.id}` });
    }
  }
  res.json({ meeting: publicMeeting(meeting) });
});

app.patch('/api/meetings/:id', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (meeting.hostId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅主持人或管理员可编辑会议' });
  }
  if (meeting.status === 'ended') return res.status(400).json({ error: '已结束的会议不能编辑' });
  if (typeof req.body?.title === 'string' && req.body.title.trim()) {
    meeting.title = req.body.title.trim().slice(0, 120);
  }
  if (typeof req.body?.start === 'string' && !Number.isNaN(Date.parse(req.body.start))) {
    meeting.start = new Date(req.body.start).toISOString();
  }
  if (req.body?.duration !== undefined) {
    const duration = Number(req.body.duration);
    if (Number.isFinite(duration) && duration >= 5 && duration <= 1440) meeting.duration = Math.round(duration);
  }
  if (Array.isArray(req.body?.participants)) {
    meeting.participants = [...new Set([meeting.hostId, ...req.body.participants.filter((id) => userById(id) && userById(id).role !== 'bot')])];
  }
  if (req.body?.visibility === 'private' || req.body?.visibility === 'public') {
    meeting.visibility = req.body.visibility;
  }
  if (typeof req.body?.password === 'string') {
    const password = req.body.password.trim();
    if (password && password.length < 4) return res.status(400).json({ error: '会议密码至少 4 位' });
    if (password) meeting.passwordHash = hashMeetingPassword(password);
    else delete meeting.passwordHash;
  }
  if (req.body?.start || req.body?.title) {
    const changed = meeting.participants.filter((id) => id !== req.user.id);
    for (const id of changed) {
      notify(id, { type: 'meeting', title: `会议更新：${meeting.title}`, body: `${new Date(meeting.start).toLocaleString('zh-CN')} · 房间号 ${meeting.roomCode}`, link: `/meetings/${meeting.id}` });
    }
  }
  audit(req.user.id, '编辑会议', meeting.title, clientIp(req));
  store.persist();
  res.json({ meeting: publicMeeting(meeting) });
});

app.delete('/api/meetings/:id', auth, (req, res) => {
  const index = data.meetings.findIndex((m) => m.id === req.params.id);
  if (index < 0) return res.status(404).json({ error: '会议不存在' });
  const meeting = data.meetings[index];
  if (meeting.hostId !== req.user.id && !['admin', 'exec'].includes(req.user.role)) {
    return res.status(403).json({ error: '仅主持人或管理员可删除会议' });
  }
  data.meetings.splice(index, 1);
  audit(req.user.id, '删除会议', meeting.title, clientIp(req));
  store.persist();
  res.json({ ok: true, id: meeting.id });
});

app.post('/api/calls', auth, (req, res) => {
  const { peerId, mode = 'video' } = req.body || {};
  const peer = userById(peerId);
  if (!peer || peer.id === req.user.id) return res.status(400).json({ error: '通话对象无效' });
  const kindLabel = mode === 'audio' ? '语音' : '视频';
  const meeting = {
    id: 'mt' + randomUUID().slice(0, 8),
    title: `与 ${peer.name} 的${kindLabel}通话`,
    start: new Date().toISOString(),
    duration: 60,
    hostId: req.user.id,
    participants: [req.user.id, peer.id],
    status: 'upcoming',
    roomCode: 'WEPO-' + String(Math.floor(1000 + Math.random() * 9000)),
    kind: 'call',
    visibility: 'private',
    mode: mode === 'audio' ? 'audio' : 'video',
    chat: []
  };
  data.meetings.unshift(meeting);
  notify(peer.id, {
    type: 'call',
    title: `${req.user.name} 发起${kindLabel}通话`,
    body: '点击加入通话',
    link: `/meetings/${meeting.id}`
  });
  store.persist();
  res.json({ meeting: publicMeeting(meeting) });
});

app.get('/api/meetings/by-code/:code', auth, (req, res) => {
  const code = String(req.params.code || '').trim().toUpperCase();
  if (!/^WEPO-\d{4,8}$/.test(code)) return res.status(400).json({ error: '房间号格式不正确' });
  const meeting = data.meetings.find((item) => String(item.roomCode || '').toUpperCase() === code);
  if (!meeting) return res.status(404).json({ error: '房间号不存在，请核对后重试' });
  const isParticipant = meeting.participants.includes(req.user.id);
  if (meeting.status === 'ended') return res.status(400).json({ error: '会议已结束' });
  if (!meetingVisibleTo(meeting, req.user)) {
    // 非公开会议仅向主持人、已邀请成员和管理员披露；其他成员不能凭房间号探测。
    return res.status(403).json({ error: '无权访问该会议，请联系主持人发送邀请' });
  }
  res.json({ meeting: publicMeeting(meeting) });
});

app.post('/api/meetings/:id/join', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (meeting.status === 'ended') return res.status(400).json({ error: '会议已结束，无法加入' });
  const isHostOrAdmin = meeting.hostId === req.user.id || req.user.role === 'admin';
  const isParticipant = meeting.participants.includes(req.user.id);
  if (meeting.visibility === 'private' && !isHostOrAdmin && !isParticipant) {
    if (!meeting.passwordHash) return res.status(403).json({ error: '该非公开会议仅限受邀成员加入' });
    const password = String(req.body?.password || '');
    if (!password || hashMeetingPassword(password) !== meeting.passwordHash) {
      return res.status(403).json({ error: '会议密码错误或无权加入' });
    }
  } else if (meeting.passwordHash && !isHostOrAdmin) {
    const password = String(req.body?.password || '');
    if (!password || hashMeetingPassword(password) !== meeting.passwordHash) {
      return res.status(403).json({ error: '会议密码错误' });
    }
  }
  if (!meeting.participants.includes(req.user.id)) {
    meeting.participants.push(req.user.id);
    store.persist();
  }
  res.json({ meeting: publicMeeting(meeting) });
});

app.post('/api/meetings/:id/invite', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (meeting.status === 'ended') return res.status(400).json({ error: '会议已结束' });
  if (!meeting.participants.includes(req.user.id)) return res.status(403).json({ error: '仅参会人可邀请成员' });
  const userIds = Array.isArray(req.body?.userIds) ? req.body.userIds : [];
  const added = [];
  for (const id of userIds) {
    const user = userById(id);
    if (!user || user.role === 'bot' || meeting.participants.includes(id)) continue;
    meeting.participants.push(id);
    added.push(id);
    notify(id, {
      type: 'meeting',
      title: `会议邀请：${meeting.title}`,
      body: `${req.user.name}邀请你加入会议 · 房间号 ${meeting.roomCode}`,
      link: `/meetings/${meeting.id}`
    });
  }
  if (added.length > 0) store.persist();
  res.json({ meeting: publicMeeting(meeting), added });
});

app.post('/api/meetings/:id/chat', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (meeting.status === 'ended') return res.status(400).json({ error: '会议已结束，无法发送消息' });
  if (!meeting.participants.includes(req.user.id) && req.user.role !== 'admin') {
    return res.status(403).json({ error: '仅参会人可发送会议消息' });
  }
  const text = String(req.body?.text || '').trim().slice(0, 1000);
  if (!text) return res.status(400).json({ error: '消息内容不能为空' });
  const item = {
    id: randomUUID(),
    userId: req.user.id,
    name: req.user.name,
    text,
    at: new Date().toISOString()
  };
  meeting.chat = [...(meeting.chat || []), item].slice(-200);
  store.persist();
  const roomId = `meeting-${meeting.id}`;
  const room = rtcRooms.get(roomId);
  const recipients = room ? [...room] : [req.user.id];
  sendToUsers(recipients, { type: 'meeting:chat', roomId, message: item });
  res.json({ message: item });
});

app.post('/api/meetings/:id/notes', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (!meeting.participants.includes(req.user.id) && req.user.role !== 'admin') {
    return res.status(403).json({ error: '无权保存该会议纪要' });
  }
  const notes = String(req.body?.notes || '').slice(0, 20000);
  meeting.notes = notes;
  store.persist();
  res.json({ ok: true });
});

app.post('/api/meetings/:id/end', auth, (req, res) => {
  const meeting = data.meetings.find((m) => m.id === req.params.id);
  if (!meeting) return res.status(404).json({ error: '会议不存在' });
  if (meeting.hostId !== req.user.id) {
    return res.status(403).json({ error: '仅主持人可结束会议' });
  }
  meeting.status = 'ended';
  store.persist();
  const roomId = `meeting-${meeting.id}`;
  const room = rtcRooms.get(roomId);
  if (room) {
    sendToUsers([...room], { type: 'meeting:ended', roomId, meetingId: meeting.id });
    rtcRooms.delete(roomId);
  }
  res.json({ meeting: publicMeeting(meeting) });
});

/* ------------------------------ 搜索 ------------------------------ */

app.get('/api/search', auth, (req, res) => {
  const q = String(req.query.q || '').trim().toLowerCase();
  if (!q) return res.json({ contacts: [], messages: [], documents: [], announcements: [], files: [], approvals: [] });
  const match = (value) => String(value || '').toLowerCase().includes(q);
  const convIds = new Set(visibleConversations(req.user.id).map((c) => c.id));
  res.json({
    contacts: data.users
      .filter((u) => u.role !== 'bot' && publicUser(u, req.user).searchableByViewer && (match(u.name) || match(u.title) || match(u.employeeNo)))
      .slice(0, 8)
      .map((u) => publicUser(u, req.user)),
    messages: data.messages
      .filter((m) => convIds.has(m.conversationId) &&
        visibleMessagesFor(req.user, m.conversationId, [m]).length > 0 &&
        !m.recalled && !m.burnAfterRead && match(m.content))
      .slice(-10)
      .reverse()
      .map(sanitizeMessageForClient),
    documents: visibleDocumentsFor(req.user).filter((d) => match(d.title) || match(d.docNo)).slice(0, 6),
    announcements: visibleAnnouncementsFor(req.user).filter((a) => match(a.title) || match(a.content)).slice(0, 6),
    files: visibleDriveFor(req.user).filter((f) => match(f.name)).slice(0, 8),
    approvals: visibleApprovalsFor(req.user).filter((a) => match(a.title) || match(a.reason)).slice(0, 6)
  });
});

/* ------------------------------ 管理后台 ------------------------------ */

app.get('/api/admin/stats', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const storage = data.drive.reduce((sum, f) => sum + (f.size || 0), 0);
  res.json({
    users: data.users.filter((u) => u.role !== 'bot').length,
    departments: data.departments.length,
    conversations: data.conversations.length,
    groups: data.conversations.filter((c) => c.type === 'group').length,
    messages: data.messages.length,
    pendingApprovals: data.approvals.filter((a) => a.status === 'pending').length,
    pendingDocuments: data.documents.filter((d) => !['已签发', '已归档'].includes(d.status)).length,
    storage,
    online: data.users.filter((u) => u.online).length,
    audit: data.auditLogs.length,
    views: (data.viewLogs || []).length
  });
});

app.get('/api/admin/simulation/status', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权访问' });
  res.json(simulationStatus());
});

app.post('/api/admin/simulation/trigger', auth, async (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权访问' });
  if (!rateLimit(`sim-trigger:${req.user.id}`, 3, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '操作过于频繁，请稍后再试' });
  }
  const queued = await simulationTrigger();
  res.json({ queued });
});

/**
 * 管理员最高权限：一键通过所有待处理审批与公文。
 * 管理员不受节点归属限制；审批并发校验与公文真实签名要求仍然保留。
 */
app.post('/api/admin/approve-pending', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可执行' });
  let approvals = 0;
  let documents = 0;
  for (const instance of data.approvals) {
    if (instance.status !== 'pending') continue;
    let guard = 0;
    while (instance.status === 'pending' && guard++ < 40) {
      const index = instance.steps.findIndex((s) => s.status === 'current' || s.status === 'pending');
      if (index < 0) {
        instance.status = 'approved';
        instance.steps = (instance.steps || []).map((s) => ({ ...s, status: 'approved' }));
        applyApprovedHrAction(instance, req.user, clientIp(req));
        approvals += 1;
        break;
      }
      const step = instance.steps[index];
      instance.revision = Number(instance.revision || 0) + 1;
      step.status = 'approved';
      step.comment = '管理员一键通过';
      step.time = new Date().toISOString();
      const next = instance.steps[index + 1];
      if (next) {
        next.status = 'current';
      } else {
        instance.status = 'approved';
        applyApprovedHrAction(instance, req.user, clientIp(req));
      }
      approvals += 1;
    }
    audit(req.user.id, '管理员一键通过审批', instance.title, clientIp(req));
    broadcastApproval(instance);
    if (instance.applicantId !== req.user.id) {
      notify(instance.applicantId, {
        type: 'approval',
        title: '你的审批已通过',
        body: instance.title,
        link: `/approvals/${instance.id}`
      });
    }
  }
  for (const doc of data.documents) {
    if (['已归档', '已退回'].includes(doc.status)) continue;
    let guard = 0;
    let index = doc.steps.findIndex((s) => s.status === 'current' || s.status === 'waiting');
    while (index >= 0 && guard++ < 40) {
      const step = doc.steps[index];
      step.status = 'done';
      step.time = new Date().toISOString();
      step.comment = '管理员一键通过';
      const next = doc.steps[index + 1];
      if (next) {
        next.status = 'current';
        doc.status = next.name === '归档' ? '待归档' : next.name === '签发' ? '待签发' : '流转中';
      } else {
        doc.status = '已归档';
      }
      index = doc.steps.findIndex((s) => s.status === 'current' || s.status === 'waiting');
      documents += 1;
    }
    audit(req.user.id, '管理员一键归档公文', doc.title, clientIp(req));
  }
  store.persist();
  res.json({ approvals, documents });
});

function auditQueryFilter(query) {
  const keyword = String(query || '').trim().toLowerCase();
  if (!keyword) return data.auditLogs;
  return data.auditLogs.filter((log) => {
    const operator = userById(log.userId)?.name || '';
    const relatedApproval = data.approvals.find((item) => item.title === log.target || item.id === log.target);
    const relatedDocument = data.documents.find((item) => item.title === log.target || item.id === log.target);
    return [log.action, log.target, log.ip, operator, log.userId, relatedApproval?.id, relatedDocument?.id]
      .some((value) => String(value || '').toLowerCase().includes(keyword));
  });
}

app.get('/api/admin/audit/export', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const logs = auditQueryFilter(req.query.q);
  const escape = (value) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const rows = [
    ['时间', '操作人', '动作', '对象', 'IP'].map(escape).join(','),
    ...logs.map((log) =>
      [
        log.createdAt,
        userById(log.userId)?.name || log.userId,
        log.action,
        log.target,
        log.ip
      ]
        .map(escape)
        .join(',')
    )
  ];
  audit(req.user.id, '导出审计日志', `${logs.length} 条${req.query.q ? ` · 筛选 ${String(req.query.q).slice(0, 60)}` : ''}`, clientIp(req));
  store.persist();
  res.setHeader('Content-Type', 'text/csv; charset=utf-8');
  res.setHeader(
    'Content-Disposition',
    `attachment; filename*=UTF-8''${encodeURIComponent(`wepo-audit-${dateKey()}.csv`)}`
  );
  res.send('\uFEFF' + rows.join('\r\n'));
});

app.post('/api/content-view', auth, (req, res) => {
  const type = String(req.body?.type || '').trim();
  const contentId = String(req.body?.id || req.body?.contentId || '').trim();
  if (!VIEW_TYPE_LABELS[type] || !contentId || contentId.length > 120) {
    return res.status(400).json({ error: '浏览内容参数无效' });
  }
  if (!rateLimit(`content-view:${req.user.id}`, 300, 60 * 1000)) {
    return res.status(429).json({ error: '记录过于频繁，请稍后再试' });
  }
  const resolved = resolveContentView(req.user, type, contentId);
  if (!resolved) return res.status(404).json({ error: '内容不存在或无权查看' });
  const logged = recordContentView(req.user, type, contentId, resolved.title, clientIp(req));
  res.json({ ok: true, logged });
});

app.get('/api/admin/audit', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const limit = Math.min(200, Math.max(1, Number(req.query.limit) || 100));
  const offset = Math.max(0, Number(req.query.offset) || 0);
  const filtered = auditQueryFilter(req.query.q);
  res.json({ logs: filtered.slice(offset, offset + limit), total: filtered.length, limit, offset });
});

function viewsQueryFilter(query = {}) {
  const keyword = String(query.q || '').trim().toLowerCase();
  const userId = String(query.userId || '').trim();
  const type = String(query.type || '').trim();
  return (data.viewLogs || []).filter((log) => {
    if (userId && log.userId !== userId) return false;
    if (type && log.type !== type) return false;
    if (!keyword) return true;
    const user = userById(log.userId);
    return [log.title, log.typeLabel, log.type, log.contentId, log.ip, log.userId, user?.name, user?.username, user?.title]
      .some((value) => String(value || '').toLowerCase().includes(keyword));
  });
}

function viewLogVideoFor(log) {
  if (!log || log.type !== 'video') return null;
  return findVideoItem(log.contentId) || null;
}

app.get('/api/admin/views', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const limit = Math.min(300, Math.max(1, Number(req.query.limit) || 100));
  const offset = Math.max(0, Number(req.query.offset) || 0);
  const filtered = viewsQueryFilter(req.query);
  const logs = filtered.slice(offset, offset + limit).map((log) => {
    const user = userById(log.userId);
    const video = viewLogVideoFor(log);
    return {
      ...log,
      userName: user?.name || log.userId,
      userTitle: user?.title || '',
      userUsername: user?.username || '',
      ...(video ? {
        videoUrl: `/api/videos/${encodeURIComponent(video.id)}/stream`,
        sourceVideoUrl: video.video || ''
      } : {})
    };
  });
  res.json({
    logs,
    total: filtered.length,
    limit,
    offset,
    types: Object.entries(VIEW_TYPE_LABELS).map(([value, label]) => ({ value, label }))
  });
});

app.get('/api/admin/views/export', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const logs = viewsQueryFilter(req.query);
  const escape = (value) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const rows = [
    ['时间', '成员', '账号', '内容类型', '标题', '内容ID', '视频URL', 'IP'].map(escape).join(','),
    ...logs.map((log) => {
      const user = userById(log.userId);
      const video = viewLogVideoFor(log);
      return [
        log.createdAt,
        user?.name || log.userId,
        user?.username || '',
        log.typeLabel || VIEW_TYPE_LABELS[log.type] || log.type,
        log.title,
        log.contentId,
        video ? (video.video || `/api/videos/${encodeURIComponent(video.id)}/stream`) : '',
        log.ip
      ].map(escape).join(',');
    })
  ];
  audit(req.user.id, '导出浏览记录', `${logs.length} 条${req.query.q ? ` · 筛选 ${String(req.query.q).slice(0, 60)}` : ''}`, clientIp(req));
  store.persist();
  res.setHeader('Content-Type', 'text/csv; charset=utf-8');
  res.setHeader(
    'Content-Disposition',
    `attachment; filename*=UTF-8''${encodeURIComponent(`wepo-content-views-${dateKey()}.csv`)}`
  );
  res.send('\uFEFF' + rows.join('\r\n'));
});

app.post('/api/admin/users', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const { name, title = '新成员', deptId = 'd2', role = 'employee', employeeNo } = req.body || {};
  if (!String(name || '').trim()) return res.status(400).json({ error: '请填写姓名' });
  if (!['employee', 'manager', 'exec', 'admin'].includes(role)) return res.status(400).json({ error: '角色不合法' });
  if (!data.departments.some((d) => d.id === deptId)) return res.status(400).json({ error: '部门不存在' });
  const nextId = 'u' + (Math.max(0, ...data.users.filter((u) => /^u\d+$/.test(u.id)).map((u) => Number(u.id.slice(1)))) + 1);
  const username = 'user' + nextId.slice(1);
  const initialPassword = randomBytes(9).toString('base64url').slice(0, 10);
  const user = {
    id: nextId,
    name: String(name).trim().slice(0, 60),
    username,
    passwordHash: hashPassword(initialPassword),
    title: String(title).slice(0, 80),
    deptId,
    role,
    employeeNo: employeeNo || `WEPO-${String(80 + data.users.length).padStart(4, '0')}`,
    joinDate: new Date().toISOString().slice(0, 10),
    email: `${username}@wepo.org`,
    phone: '',
    avatarTone: Number(nextId.slice(1)) % 4,
    status: 'active',
    online: false,
    mustChangePassword: true
  };
  data.users.push(user);
  const personalFolder = {
    id: 'f' + randomUUID().slice(0, 8),
    name: `${user.name}的文档`,
    type: 'folder',
    parentId: null,
    ownerId: user.id,
    visibility: 'private',
    createdAt: new Date().toISOString(),
    size: 0
  };
  data.drive.push(personalFolder);
  notify(user.id, {
    type: 'announcement',
    title: '欢迎加入维科生态协会',
    body: `${user.name}，你的账号已开通，个人云盘目录已创建，请在设置中完善手机号并修改初始密码。`,
    link: '/hr'
  });
  syncDepartmentConversations({ notify: true });
  audit(req.user.id, '新增成员', `${user.name} · ${user.title}`, clientIp(req));
  store.persist();
  res.json({ user: publicUser(user, req.user), initialPassword, provisioned: { folderId: personalFolder.id } });
});

app.patch('/api/admin/users/:id', auth, (req, res) => {  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const target = userById(req.params.id);
  if (!target) return res.status(404).json({ error: '用户不存在' });
  if (target.id === req.user.id && (req.body?.status === 'frozen' || (req.body?.role && req.body.role !== 'admin'))) {
    return res.status(400).json({ error: '不能冻结或降级当前登录的管理员' });
  }
  if (typeof req.body?.role === 'string') {
    if (!['employee', 'manager', 'exec', 'admin'].includes(req.body.role)) return res.status(400).json({ error: '角色不合法' });
    target.role = req.body.role;
  }
  if (typeof req.body?.status === 'string') {
    if (!['active', 'frozen'].includes(req.body.status)) return res.status(400).json({ error: '状态不合法' });
    // 先校验解封时间，避免修改内存后才返回 400。
    let freezeUntilIso;
    if (req.body.status === 'frozen' && typeof req.body?.freezeUntil === 'string' && req.body.freezeUntil.trim()) {
      const raw = req.body.freezeUntil.trim();
      const parsed = /^\d{4}-\d{2}-\d{2}$/.test(raw)
        ? Date.parse(`${raw}T00:00:00+08:00`)
        : Date.parse(raw);
      if (!Number.isFinite(parsed)) return res.status(400).json({ error: '解封时间格式不合法' });
      freezeUntilIso = new Date(parsed).toISOString();
    }
    target.status = req.body.status;
    if (target.status === 'frozen') {
      if (typeof req.body?.freezeReason === 'string') {
        target.freezeReason = req.body.freezeReason.trim().slice(0, 200);
      }
      if (!target.freezeReason) target.freezeReason = '违反平台使用规范';
      target.frozenAt = new Date().toISOString();
      if (typeof req.body?.freezeDept === 'string') {
        target.freezeDept = req.body.freezeDept.trim().slice(0, 80);
      }
      if (!target.freezeDept) target.freezeDept = '纪律检查部';
      if (freezeUntilIso) target.frozenUntil = freezeUntilIso;
      else delete target.frozenUntil;
    } else {
      delete target.freezeReason;
      delete target.frozenAt;
      delete target.frozenUntil;
      delete target.freezeDept;
    }
    // 保留登录会话，实时推送状态；客户端立即弹出封禁提示，而不是显示登录失效。
    sendToUsers([target.id], {
      type: 'account:status',
      status: target.status,
      freezeReason: target.freezeReason || null,
      frozenAt: target.frozenAt || null,
      frozenUntil: target.frozenUntil || null,
      freezeDept: target.freezeDept || null
    });
  }
  if (typeof req.body?.deptId === 'string') {
    if (!data.departments.some((d) => d.id === req.body.deptId)) return res.status(400).json({ error: '部门不存在' });
    target.deptId = req.body.deptId;
    syncDepartmentConversations({ notify: true });
  }
  if (typeof req.body?.title === 'string') target.title = req.body.title.slice(0, 80);
  if (req.body?.storageQuota !== undefined) {
    const quota = Number(req.body.storageQuota);
    if (!Number.isSafeInteger(quota) || quota < 0 || quota > 15 * 1024 ** 4) {
      return res.status(400).json({ error: '存储上限必须是 0～15360 GiB 之间的整数' });
    }
    if (quota > 0 && quota < usedStorageBytes(target.id) && target.role !== 'admin' && target.role !== 'exec') {
      return res.status(400).json({ error: `该成员已使用 ${(usedStorageBytes(target.id) / 1024 ** 3).toFixed(2)} GiB，上限不能低于现有用量` });
    }
    target.storageQuota = quota;
  }
  if (data.users.filter((u) => u.role === 'admin').length === 0) {
    return res.status(400).json({ error: '系统至少需要保留一名管理员' });
  }
  audit(req.user.id, '修改权限', `${target.name} · ${target.role} · ${target.status}${target.freezeReason ? ` · ${target.freezeReason}` : ''}`, clientIp(req));
  store.persist();
  res.json({ user: publicUser(target, req.user) });
});

/** 管理员重置成员密码：生成一次性随机初始密码，并让该成员所有登录会话立即失效。 */
app.post('/api/admin/users/:id/reset-password', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const target = userById(req.params.id);
  if (!target) return res.status(404).json({ error: '用户不存在' });
  if (target.id === req.user.id) return res.status(400).json({ error: '请在个人设置中修改自己的密码' });
  const initialPassword = randomBytes(9).toString('base64url').slice(0, 10);
  target.passwordHash = hashPassword(initialPassword);
  target.mustChangePassword = true;
  delete target.password;
  const tokens = Object.entries(data.sessions)
    .filter(([, session]) => session.userId === target.id)
    .map(([token]) => token);
  for (const token of tokens) {
    delete data.sessions[token];
    closeSessionSockets(token);
  }
  audit(req.user.id, '重置成员密码', `${target.name} · 清除 ${tokens.length} 个会话`, clientIp(req));
  store.persist();
  res.json({ user: publicUser(target, req.user), initialPassword, sessions: tokens.length });
});

/** 管理员强制成员下线：清除该成员所有登录会话与实时连接。 */
app.post('/api/admin/users/:id/logout-all', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const target = userById(req.params.id);
  if (!target) return res.status(404).json({ error: '用户不存在' });
  if (target.id === req.user.id) return res.status(400).json({ error: '不能强制当前登录账号下线' });
  const tokens = Object.entries(data.sessions)
    .filter(([, session]) => session.userId === target.id)
    .map(([token]) => token);
  for (const token of tokens) {
    delete data.sessions[token];
    closeSessionSockets(token);
  }
  audit(req.user.id, '强制成员下线', `${target.name} · ${tokens.length} 个会话`, clientIp(req));
  store.persist();
  res.json({ ok: true, sessions: tokens.length });
});

function departmentDescendants(rootId) {
  const result = new Set([rootId]);
  let changed = true;
  while (changed) {
    changed = false;
    for (const dept of data.departments) {
      if (dept.parentId && result.has(dept.parentId) && !result.has(dept.id)) {
        result.add(dept.id);
        changed = true;
      }
    }
  }
  return result;
}

app.post('/api/admin/departments', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const name = String(req.body?.name || '').trim();
  if (!name || name.length > 60) return res.status(400).json({ error: '请填写部门名称（不超过 60 字）' });
  const parentId = '';
  const nextNumber = Math.max(0, ...data.departments.filter((dept) => /^d\d+$/.test(dept.id)).map((dept) => Number(dept.id.slice(1)))) + 1;
  const dept = {
    id: `d${nextNumber}`,
    name,
    parentId: parentId || null,
    leaderId: '',
    memberCount: 0
  };
  data.departments.push(dept);
  audit(req.user.id, '新增部门', dept.name, clientIp(req));
  store.persist();
  res.json({ department: dept });
});

app.patch('/api/admin/departments/:id', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const dept = data.departments.find((item) => item.id === req.params.id);
  if (!dept) return res.status(404).json({ error: '部门不存在' });
  const body = req.body || {};
  if (typeof body.name === 'string') {
    const name = body.name.trim();
    if (!name || name.length > 60) return res.status(400).json({ error: '部门名称不合法' });
    dept.name = name;
  }
  if (Object.prototype.hasOwnProperty.call(body, 'parentId')) {
    // 所有部门均为独立平行组织，不再维护上下级关系。
    dept.parentId = null;
  }
  if (typeof body.leaderId === 'string') {
    const leaderId = body.leaderId.trim();
    if (leaderId && !data.users.some((user) => user.id === leaderId && user.role !== 'bot')) {
      return res.status(400).json({ error: '负责人不存在' });
    }
    dept.leaderId = leaderId;
    syncDepartmentConversations({ notify: true });
  }
  audit(req.user.id, '修改部门', dept.name, clientIp(req));
  store.persist();
  res.json({ department: dept });
});

app.delete('/api/admin/departments/:id', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const dept = data.departments.find((item) => item.id === req.params.id);
  if (!dept) return res.status(404).json({ error: '部门不存在' });
  if (data.departments.length <= 1) return res.status(400).json({ error: '至少需要保留一个部门' });
  if (data.users.some((user) => user.deptId === dept.id && user.role !== 'bot')) {
    return res.status(400).json({ error: '部门下仍有成员，无法删除' });
  }
  data.departments = data.departments.filter((item) => item.id !== dept.id);
  const departmentConv = data.conversations.find((conv) => conv.type === 'group' && conv.departmentId === dept.id);
  if (departmentConv) {
    data.conversations = data.conversations.filter((conv) => conv.id !== departmentConv.id);
    sendToUsers(departmentConv.memberIds || [], { type: 'conversation:removed', conversationId: departmentConv.id });
  }
  audit(req.user.id, '删除部门', dept.name, clientIp(req));
  store.persist();
  res.json({ ok: true });
});

/* ------------------------------ 通知 ------------------------------ */

// 后台值守只拉取轻量通知增量，避免频繁 bootstrap 整个工作区。
app.get('/api/notifications', auth, (req, res) => {
  const requestedLimit = Number.parseInt(req.query.limit, 10);
  const limit = Number.isFinite(requestedLimit) ? Math.min(100, Math.max(1, requestedLimit)) : 30;
  const notifications = data.notifications
    .filter((item) => item.userId === req.user.id)
    .slice(0, limit);
  res.json({ notifications });
});

app.post('/api/notifications/:id/read', auth, (req, res) => {
  const item = data.notifications.find((n) => n.id === req.params.id && n.userId === req.user.id);
  if (item) item.read = true;
  store.persist();
  res.json({ ok: true });
});

app.delete('/api/notifications/:id', auth, (req, res) => {
  const before = data.notifications.length;
  data.notifications = data.notifications.filter((n) => !(n.id === req.params.id && n.userId === req.user.id));
  if (data.notifications.length !== before) store.persist();
  res.json({ ok: true, id: req.params.id });
});

app.post('/api/notifications/read-all', auth, (req, res) => {
  for (const item of data.notifications) {
    if (item.userId === req.user.id) item.read = true;
  }
  store.persist();
  res.json({ ok: true });
});

/* ------------------------------ DING 在线语音 ------------------------------ */

const ttsAudioCache = new Map();
const TTS_CACHE_MAX = 80;

app.post('/api/tts/ding', auth, async (req, res, next) => {
  const text = String(req.body?.text || '').trim().slice(0, 500);
  if (!text) return res.status(400).json({ error: '朗读内容不能为空' });
  const apiKey = String(process.env.WEPO_TTS_API_KEY || '').trim();
  if (!apiKey) return res.status(503).json({ error: '在线语音尚未配置' });
  if (!rateLimit(`ding-tts:${req.user.id}`, 12, 60_000)) {
    return res.status(429).json({ error: '语音播报过于频繁，请稍后再试' });
  }
  const cacheKey = createHash('sha256').update(text).digest('hex');
  const cached = ttsAudioCache.get(cacheKey);
  if (cached && cached.expiresAt > Date.now()) {
    res.set('Content-Type', 'audio/mpeg');
    res.set('Cache-Control', 'private, max-age=86400');
    return res.send(cached.audio);
  }
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 30_000);
  try {
    const response = await fetch('https://fuym.cn/api/open_api.php', {
      method: 'POST',
      signal: controller.signal,
      headers: {
        'Content-Type': 'application/json',
        'X-Api-Key': apiKey
      },
      body: JSON.stringify({
        action: 'tts',
        text,
        text_type: 'plain',
        voice: 'zh-CN-XiaoxiaoNeural',
        output: 'binary',
        format: 'audio-24khz-48kbitrate-mono-mp3',
        rate: '+5%',
        volume: 100
      })
    });
    const contentType = response.headers.get('content-type') || '';
    if (!response.ok || !contentType.startsWith('audio/')) {
      const raw = await response.text();
      let payload = null;
      try { payload = JSON.parse(raw); } catch { /* 非 JSON 错误页 */ }
      if (response.status === 429 || payload?.code === 'RATE_LIMITED') {
        return res.status(429).json({ error: '在线语音繁忙，请稍后重试' });
      }
      if (response.status === 503 || payload?.code === 'MAINTENANCE') {
        return res.status(503).json({ error: '在线语音维护中，请稍后重试' });
      }
      console.error(JSON.stringify({ level: 'error', msg: 'DING TTS 上游失败', status: response.status, code: payload?.code || '', requestId: payload?.request_id || '' }));
      return res.status(502).json({ error: payload?.message || '在线语音合成失败' });
    }
    const audio = Buffer.from(await response.arrayBuffer());
    if (audio.length === 0) return res.status(502).json({ error: '在线语音返回为空' });
    if (ttsAudioCache.size >= TTS_CACHE_MAX) {
      const oldest = ttsAudioCache.keys().next().value;
      if (oldest) ttsAudioCache.delete(oldest);
    }
    ttsAudioCache.set(cacheKey, { audio, expiresAt: Date.now() + 24 * 60 * 60 * 1000 });
    res.set('Content-Type', 'audio/mpeg');
    res.set('Cache-Control', 'private, max-age=86400');
    res.send(audio);
  } catch (error) {
    if (error.name === 'AbortError') return res.status(504).json({ error: '在线语音合成超时' });
    next(error);
  } finally {
    clearTimeout(timeout);
  }
});

/* ------------------------------ 维科视频 ------------------------------ */

const VIDEO_API_ID = String(process.env.VIDEO_API_ID || SMS_API_ID);
const VIDEO_API_KEY = String(process.env.VIDEO_API_KEY || SMS_API_KEY);
const VIDEO_ENDPOINTS = [
  'https://cn.apihz.cn/api/fun/girl.php',
  'https://vip.apihz.cn/api/fun/girl.php',
  'http://101.35.2.25/api/fun/girl.php',
  'http://49.234.56.78/api/fun/girl.php',
  'http://101.34.207.105/api/fun/girl.php',
  'http://110.40.214.5/api/fun/girl.php',
  'http://43.142.181.174/api/fun/girl.php',
  'http://121.4.64.15/api/fun/girl.php',
  'http://43.142.116.240/api/fun/girl.php',
  'http://49.235.116.180/api/fun/girl.php',
  'http://101.34.200.201/api/fun/girl.php',
  'http://43.142.20.137/api/fun/girl.php'
];
const VIDEO_POOL_MIN = 120;
const VIDEO_POOL_TARGET = 160;
// 公共 ID/KEY 限制 20 次/分钟，服务端主动限速到 16 次/分钟，避免触发频控。
const VIDEO_CALLS_PER_MINUTE = 16;
const videoCallTimes = [];

if (!data.videoFeed || !Array.isArray(data.videoFeed.items)) {
  data.videoFeed = { items: [], updatedAt: 0 };
}

async function reserveVideoCallSlot() {
  for (;;) {
    const now = Date.now();
    while (videoCallTimes.length && now - videoCallTimes[0] > 60_000) videoCallTimes.shift();
    if (videoCallTimes.length < VIDEO_CALLS_PER_MINUTE) {
      videoCallTimes.push(now);
      return;
    }
    const wait = 60_000 - (now - videoCallTimes[0]) + 250;
    await new Promise((resolve) => setTimeout(resolve, wait));
  }
}

function cleanVideoUrl(raw) {
  return String(raw || '').trim().replace(/^[`"'\s]+/, '').replace(/[`"'\s]+$/, '');
}

function videoIdFor(url) {
  return 'v' + createHash('sha1').update(url).digest('hex').slice(0, 14);
}

async function fetchUpstreamVideo(endpoint) {
  await reserveVideoCallSlot();
  const query = new URLSearchParams({ id: VIDEO_API_ID, key: VIDEO_API_KEY });
  const response = await fetch(`${endpoint}?${query}`, { signal: AbortSignal.timeout(9000) });
  const payload = await response.json();
  if (!payload || Number(payload.code) !== 200) throw new Error(payload?.msg || '视频接口返回异常');
  const video = cleanVideoUrl(payload.video || payload.videoh);
  if (!video) throw new Error('视频接口未返回地址');
  return { ...payload, video, videoh: cleanVideoUrl(payload.videoh || '') };
}

function pushVideoItem(payload) {
  const id = videoIdFor(payload.video);
  if (data.videoFeed.items.some((item) => item.id === id)) return false;
  data.videoFeed.items.push({
    id,
    video: payload.video,
    videoh: payload.videoh || '',
    desc: String(payload.desc || '').slice(0, 500),
    nickname: String(payload.nickname || '维科视频').slice(0, 80),
    type: String(payload.type || '').slice(0, 80),
    size: Number(payload.size) || 0,
    createTime: String(payload.create_time || ''),
    addedAt: new Date().toISOString(),
    likes: [],
    favorites: [],
    comments: [],
    viewerIds: [],
    views: 0
  });
  return true;
}

let videoPoolTask = null;
async function fillVideoPool(target = VIDEO_POOL_MIN) {
  if (data.videoFeed.items.length >= target) return data.videoFeed.items.length;
  if (videoPoolTask) return videoPoolTask;
  videoPoolTask = (async () => {
    let attempts = 0;
    let missStreak = 0;
    while (data.videoFeed.items.length < target && attempts < 420 && missStreak < 80) {
      const endpoint = VIDEO_ENDPOINTS[attempts % VIDEO_ENDPOINTS.length];
      attempts += 1;
      try {
        const payload = await fetchUpstreamVideo(endpoint);
        if (pushVideoItem(payload)) missStreak = 0;
        else missStreak += 1;
      } catch {
        missStreak += 1;
      }
      if (attempts % 3 === 0) store.persist();
    }
    data.videoFeed.updatedAt = Date.now();
    store.persist();
    return data.videoFeed.items.length;
  })().finally(() => {
    videoPoolTask = null;
  });
  return videoPoolTask;
}

// 启动后预热视频池，并按分钟持续补货，直到达到目标库存
setTimeout(() => {
  fillVideoPool(VIDEO_POOL_MIN).catch((error) => console.warn('[wepo] 视频池预热失败', error.message));
}, 4000);
setInterval(() => {
  if (data.videoFeed.items.length < VIDEO_POOL_TARGET) {
    fillVideoPool(VIDEO_POOL_MIN).catch(() => {});
  }
}, 30_000).unref?.();

function findVideoItem(id) {
  return data.videoFeed.items.find((item) => item.id === id);
}

app.get('/api/videos/feed', auth, async (req, res) => {
  const limit = Math.max(1, Math.min(20, Number(req.query.limit) || 8));
  const exclude = new Set(
    String(req.query.exclude || '')
      .split(',')
      .map((item) => item.trim())
      .filter(Boolean)
  );
  if (data.videoFeed.items.length === 0) {
    await Promise.race([
      fillVideoPool(VIDEO_POOL_MIN),
      new Promise((resolve) => setTimeout(resolve, 6000))
    ]);
  } else if (data.videoFeed.items.length < VIDEO_POOL_MIN) {
    // 已有库存时先服务用户，后台继续补货，避免首屏等待
    fillVideoPool(VIDEO_POOL_MIN).catch(() => {});
  }
  const uid = req.user.id;
  const pool = data.videoFeed.items.filter((item) => !exclude.has(item.id));
  const picked = pool
    .map((item) => {
      const lowExposure = item.viewerIds.length < 2 ? 2 : 0;
      const fresh = item.viewerIds.includes(uid) ? 0 : 1;
      return { item, score: lowExposure * 10 + fresh * 5 + Math.random() * 4 - item.viewerIds.length * 0.1 };
    })
    .sort((a, b) => b.score - a.score)
    .slice(0, limit)
    .map((entry) => entry.item);
  for (const item of picked) {
    item.views += 1;
    if (!item.viewerIds.includes(uid)) {
      item.viewerIds.push(uid);
      if (item.viewerIds.length > 200) item.viewerIds = item.viewerIds.slice(-200);
    }
  }
  store.persist();
  // 只预取列表最前两条，避免整池下载；已缓存或正在下载的条目会自动跳过。
  for (const item of picked.slice(0, 2)) prefetchVideo(item);
  res.json({
    videos: picked.map((item) => serializeVideo(item, uid)),
    poolSize: data.videoFeed.items.length
  });
});

function proxiedVideoUrl(item) {
  return `/api/videos/${encodeURIComponent(item.id)}/stream`;
}

function serializeVideo(item, uid) {
  return {
    id: item.id,
    // 统一走同源 HTTPS 代理，避免 HTTP 上游被混合内容拦截、防盗链和跨域影响。
    video: proxiedVideoUrl(item),
    videoh: item.videoh ? proxiedVideoUrl(item) : '',
    sourceVideo: item.video,
    desc: item.desc,
    nickname: item.nickname,
    type: item.type,
    size: item.size,
    createTime: item.createTime,
    likes: item.likes.length,
    favorites: item.favorites.length,
    comments: item.comments.length,
    liked: item.likes.includes(uid),
    favorited: item.favorites.includes(uid),
    views: item.views
  };
}

app.get('/api/videos/mine', auth, (req, res) => {
  const uid = req.user.id;
  const kind = req.query.kind === 'like' ? 'like' : 'favorite';
  const list = data.videoFeed.items.filter((item) =>
    (kind === 'like' ? item.likes : item.favorites).includes(uid)
  );
  res.json({ videos: list.map((item) => serializeVideo(item, uid)), poolSize: data.videoFeed.items.length });
});

const videoCacheDir = path.join(store.dataDir, 'video-cache');
fs.mkdirSync(videoCacheDir, { recursive: true });
const videoPrefetching = new Set();
const VIDEO_CACHE_MAX_BYTES = 1_500_000_000;
const VIDEO_CACHE_ITEM_MAX_BYTES = 64_000_000;

function videoCacheFile(id) {
  return path.join(videoCacheDir, `${id}.mp4`);
}

function prefetchVideo(item) {
  if (!item || videoPrefetching.has(item.id)) return;
  const file = videoCacheFile(item.id);
  if (fs.existsSync(file) && fs.statSync(file).size > 0) return;
  videoPrefetching.add(item.id);
  const temporary = `${file}.tmp`;
  (async () => {
    const response = await fetch(item.video, {
      signal: AbortSignal.timeout(120_000),
      headers: {
        'User-Agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36'
      }
    });
    if (!response.ok || !response.body) throw new Error(`预取视频源 ${response.status}`);
    const length = Number(response.headers.get('content-length') || 0);
    if (length > VIDEO_CACHE_ITEM_MAX_BYTES) return;
    const writer = fs.createWriteStream(temporary);
    writer.on('error', () => {});
    let written = 0;
    const reader = response.body.getReader();
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      written += value.byteLength;
      if (written > VIDEO_CACHE_ITEM_MAX_BYTES) {
        await reader.cancel().catch(() => {});
        writer.destroy();
        fs.rmSync(temporary, { force: true });
        return;
      }
      if (!writer.write(Buffer.from(value))) await new Promise((resolve) => writer.once('drain', resolve));
    }
    await new Promise((resolve, reject) => writer.end(resolve).on('error', reject));
    fs.renameSync(temporary, file);
    const files = fs.readdirSync(videoCacheDir)
      .filter((name) => name.endsWith('.mp4'))
      .map((name) => {
        const full = path.join(videoCacheDir, name);
        const stat = fs.statSync(full);
        return { full, size: stat.size, mtime: stat.mtimeMs };
      })
      .sort((a, b) => a.mtime - b.mtime);
    let total = files.reduce((sum, entry) => sum + entry.size, 0);
    for (const entry of files) {
      if (total <= VIDEO_CACHE_MAX_BYTES) break;
      fs.rmSync(entry.full, { force: true });
      total -= entry.size;
    }
  })().catch(() => {
    fs.rmSync(temporary, { force: true });
  }).finally(() => videoPrefetching.delete(item.id));
}

function serveCachedVideo(req, res, file, contentType) {
  const stat = fs.statSync(file);
  const range = String(req.headers.range || '');
  const match = /^bytes=(\d*)-(\d*)$/.exec(range);
  let start = 0;
  let end = stat.size - 1;
  let status = 200;
  if (match && (match[1] || match[2])) {
    if (!match[1]) {
      const suffix = Math.min(stat.size, Number(match[2]) || 0);
      start = Math.max(0, stat.size - suffix);
    } else {
      start = Number(match[1]);
      if (match[2]) end = Math.min(end, Number(match[2]));
    }
    if (!Number.isFinite(start) || start < 0 || start > end || start >= stat.size) {
      res.status(416).set({ 'Content-Range': `bytes */${stat.size}` }).end();
      return;
    }
    end = Math.min(end, stat.size - 1);
    status = 206;
  }
  res.status(status).set({
    'Content-Type': contentType,
    'Accept-Ranges': 'bytes',
    'Content-Length': end - start + 1,
    ...(status === 206 ? { 'Content-Range': `bytes ${start}-${end}/${stat.size}` } : {}),
    'Cache-Control': 'private, max-age=86400'
  });
  if (req.method === 'HEAD') return res.end();
  const stream = fs.createReadStream(file, { start, end });
  stream.on('error', () => res.destroy());
  stream.pipe(res);
}

app.get('/api/videos/:id/stream', auth, async (req, res, next) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  const cached = videoCacheFile(item.id);
  if (fs.existsSync(cached) && fs.statSync(cached).size > 0) {
    const contentType = 'video/mp4';
    fs.utimesSync(cached, new Date(), new Date());
    return serveCachedVideo(req, res, cached, contentType);
  }
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 30_000);
  const closeUpstream = () => controller.abort();
  res.on('close', closeUpstream);
  let reader = null;
  let idleTimeout = null;
  const abortIdle = () => controller.abort();
  const armIdleTimeout = () => {
    if (idleTimeout) clearTimeout(idleTimeout);
    idleTimeout = setTimeout(abortIdle, 45_000);
  };
  try {
    const range = req.headers.range;
    const upstream = await fetch(item.video, {
      signal: controller.signal,
      headers: {
        'User-Agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36',
        ...(range ? { Range: range } : {}),
        ...(req.headers.referer ? { Referer: req.headers.referer } : {})
      },
      redirect: 'follow'
    });
    // 30 秒只用于建立连接和等待响应头；开始传输后不能因总时长而切断视频。
    clearTimeout(timeout);
    if (!upstream.ok && upstream.status !== 206) {
      if (upstream.status === 416) {
        res.status(416);
        const contentRange = upstream.headers.get('content-range');
        if (contentRange) res.set('Content-Range', contentRange);
        return res.end();
      }
      return res.status(502).json({ error: `视频源响应异常 ${upstream.status}` });
    }
    const headers = {
      'Content-Type': upstream.headers.get('content-type') || 'video/mp4',
      'Accept-Ranges': upstream.headers.get('accept-ranges') || 'bytes',
      'Cache-Control': 'private, max-age=300',
      'X-Content-Type-Options': 'nosniff'
    };
    for (const name of ['content-length', 'content-range', 'etag', 'last-modified']) {
      const value = upstream.headers.get(name);
      if (value) headers[name] = value;
    }
    // 源站可以忽略 Range 并返回完整 200；此时不能伪造 206 或 Content-Range。
    res.status(upstream.status === 206 ? 206 : 200).set(headers);
    if (req.method === 'HEAD' || !upstream.body) return res.end();
    reader = upstream.body.getReader();
    armIdleTimeout();
    for (;;) {
      const { done, value } = await reader.read();
      armIdleTimeout();
      if (done || res.destroyed || controller.signal.aborted) break;
      if (!res.write(Buffer.from(value))) {
        await new Promise((resolve) => {
          const onDrain = () => finish();
          const onClose = () => finish();
          const onAbort = () => finish();
          const finish = () => {
            res.off('drain', onDrain);
            res.off('close', onClose);
            controller.signal.removeEventListener('abort', onAbort);
            resolve();
          };
          res.once('drain', onDrain);
          res.once('close', onClose);
          controller.signal.addEventListener('abort', onAbort, { once: true });
        });
      }
    }
    if (controller.signal.aborted) {
      if (!res.destroyed) res.destroy();
    } else if (!res.destroyed) {
      res.end();
    }
  } catch (error) {
    if (res.headersSent || res.destroyed) return res.destroy();
    if (error.name === 'AbortError') return res.status(504).json({ error: '视频源连接超时，请重试' });
    next(error);
  } finally {
    clearTimeout(timeout);
    if (idleTimeout) clearTimeout(idleTimeout);
    res.off('close', closeUpstream);
    if (reader) await reader.cancel().catch(() => {});
  }
});

app.get('/api/videos/:id', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  recordContentView(req.user, 'video', item.id, contentViewTitleFor('video', item), clientIp(req));
  res.json({ video: serializeVideo(item, req.user.id) });
});

app.post('/api/videos/:id/like', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  const uid = req.user.id;
  const liked = item.likes.includes(uid);
  item.likes = liked ? item.likes.filter((id) => id !== uid) : [...item.likes, uid];
  store.persist();
  res.json({ liked: !liked, likes: item.likes.length });
});

app.post('/api/videos/:id/favorite', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  const uid = req.user.id;
  const favorited = item.favorites.includes(uid);
  item.favorites = favorited ? item.favorites.filter((id) => id !== uid) : [...item.favorites, uid];
  store.persist();
  res.json({ favorited: !favorited, favorites: item.favorites.length });
});

app.get('/api/videos/:id/comments', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  res.json({
    comments: item.comments.slice(-200).map((comment) => ({
      ...comment,
      name: userById(comment.userId)?.name || '成员'
    })),
    count: item.comments.length
  });
});

app.post('/api/videos/:id/comments', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  const content = String(req.body?.content || '').trim().slice(0, 300);
  if (!content) return res.status(400).json({ error: '评论内容不能为空' });
  if (!rateLimit(`video-comment:${req.user.id}`, 20, 60 * 1000)) {
    return res.status(429).json({ error: '评论过于频繁，请稍后再试' });
  }
  const parentId = req.body?.parentId ? String(req.body.parentId) : null;
  const parent = parentId ? item.comments.find((entry) => entry.id === parentId) : null;
  const comment = {
    id: 'vc' + randomUUID().slice(0, 10),
    userId: req.user.id,
    content,
    createdAt: new Date().toISOString(),
    parentId: parent?.id || null
  };
  item.comments.push(comment);
  if (item.comments.length > 500) item.comments = item.comments.slice(-400);
  store.persist();
  if (parent && parent.userId !== req.user.id) {
    notify(parent.userId, {
      type: 'video',
      title: '你的评论收到新回复',
      body: `${req.user.name}：${content.slice(0, 60)}`,
      link: `/videos/${item.id}`
    });
  }
  res.json({ comment: { ...comment, name: req.user.name }, count: item.comments.length });
});

app.delete('/api/videos/:id/comments/:commentId', auth, (req, res) => {
  const item = findVideoItem(req.params.id);
  if (!item) return res.status(404).json({ error: '视频不存在' });
  const target = item.comments.find((comment) => comment.id === req.params.commentId);
  if (!target) return res.status(404).json({ error: '评论不存在' });
  if (target.userId !== req.user.id && req.user.role !== 'admin') {
    return res.status(403).json({ error: '只能删除自己的评论' });
  }
  const removedIds = new Set([target.id]);
  let changed = true;
  while (changed) {
    changed = false;
    for (const comment of item.comments) {
      if (!removedIds.has(comment.id) && comment.parentId && removedIds.has(comment.parentId)) {
        removedIds.add(comment.id);
        changed = true;
      }
    }
  }
  item.comments = item.comments.filter((comment) => !removedIds.has(comment.id));
  store.persist();
  res.json({ deleted: removedIds.size, count: item.comments.length });
});

/* ------------------------------ 安卓客户端与更新 ------------------------------ */

const releaseDir = path.join(rootDir, 'releases');
fs.mkdirSync(releaseDir, { recursive: true });
const appReleaseFile = path.join(store.dataDir, 'app-release.json');
const DEFAULT_APP_RELEASE = {
  platform: 'android',
  versionCode: 1,
  versionName: '1.0.0',
  apkUrl: '/downloads/wepo-android.apk',
  size: 0,
  sha256: '',
  notes: 'WEPO 安卓客户端首发版本',
  force: false,
  minSupportedVersionCode: 1,
  maxSupportedVersionCode: 0,
  targetUserIds: [],
  publishedAt: null
};

function readAppRelease() {
  try {
    const raw = fs.readFileSync(appReleaseFile, 'utf8').replace(/^\uFEFF/, '');
    const parsed = JSON.parse(raw);
    return {
      ...DEFAULT_APP_RELEASE,
      ...parsed,
      platform: 'android',
      minSupportedVersionCode: Math.max(1, Number(parsed.minSupportedVersionCode) || 1),
      maxSupportedVersionCode: Math.max(0, Number(parsed.maxSupportedVersionCode) || 0),
      targetUserIds: Array.isArray(parsed.targetUserIds) ? parsed.targetUserIds.map(String).filter(Boolean) : []
    };
  } catch {
    return { ...DEFAULT_APP_RELEASE };
  }
}

/** 对外版本清单：隐藏推送名单，避免泄露其他成员账号。 */
function publicRelease(release) {
  const { targetUserIds, ...pub } = release || {};
  return pub;
}

app.get('/api/app/version', (_req, res) => {
  res.json({ ...publicRelease(readAppRelease()), serverTime: new Date().toISOString() });
});

// 登录后的客户端获取更新：按推送名单过滤；未命中名单的用户收不到任何更新
app.get('/api/app/update', auth, (req, res) => {
  const release = readAppRelease();
  const targets = Array.isArray(release.targetUserIds) ? release.targetUserIds.filter(Boolean) : [];
  const eligible = targets.length === 0 || targets.includes(req.user.id);
  if (!eligible) {
    return res.json({
      eligible: false,
      platform: 'android',
      versionCode: 0,
      versionName: '',
      minSupportedVersionCode: release.minSupportedVersionCode,
      maxSupportedVersionCode: release.maxSupportedVersionCode,
      force: false,
      notes: '',
      apkUrl: null,
      size: 0,
      sha256: ''
    });
  }
  res.json({
    ...publicRelease(release),
    eligible: true,
    apkUrl: release.apkUrl || '/downloads/wepo-android.apk'
  });
});

// 管理员读取完整版本配置（含推送名单）
app.get('/api/app/release-config', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可查看版本配置' });
  res.json({ ...readAppRelease(), serverTime: new Date().toISOString() });
});

// 管理员随时调整最低/最高可用版本与推送名单
app.patch('/api/app/policy', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '仅管理员可修改版本策略' });
  const current = readAppRelease();
  const body = req.body || {};
  let minSupported = current.minSupportedVersionCode;
  let maxSupported = current.maxSupportedVersionCode;
  if (body.minSupportedVersionCode !== undefined) {
    const n = Number(body.minSupportedVersionCode);
    if (!Number.isInteger(n) || n < 1) return res.status(400).json({ error: '最低可用版本必须为正整数' });
    minSupported = n;
  }
  if (body.maxSupportedVersionCode !== undefined) {
    const n = Number(body.maxSupportedVersionCode);
    if (!Number.isInteger(n) || n < 0) return res.status(400).json({ error: '最高可用版本必须为非负整数（0 表示不限制）' });
    maxSupported = n;
  }
  if (maxSupported > 0 && maxSupported < minSupported) {
    return res.status(400).json({ error: '最高可用版本不能低于最低可用版本' });
  }
  let targetUserIds = current.targetUserIds;
  if (Array.isArray(body.targetUserIds)) {
    targetUserIds = [...new Set(body.targetUserIds.map((id) => String(id)).filter((id) => userById(id) && userById(id).role !== 'bot'))];
  }
  const next = {
    ...current,
    minSupportedVersionCode: minSupported,
    maxSupportedVersionCode: maxSupported,
    targetUserIds
  };
  fs.writeFileSync(appReleaseFile, JSON.stringify(next, null, 2));
  audit(req.user.id, '修改版本策略', `最低 ${minSupported} · 最高 ${maxSupported || '不限'} · 推送名单 ${targetUserIds.length ? targetUserIds.length + '人' : '全员'}`, clientIp(req));
  store.persist();
  sendToUsers([...sockets.keys()], { type: 'app:update', ...publicRelease(next) });
  res.json({ ...next, serverTime: new Date().toISOString() });
});

app.post('/api/app/release', auth, async (req, res, next) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') {
    return res.status(403).json({ error: '仅管理员可发布客户端版本' });
  }
  const body = req.body || {};
  const versionCode = Number(body.versionCode);
  const versionName = String(body.versionName || '').trim();
  if (!Number.isInteger(versionCode) || versionCode < 1) {
    return res.status(400).json({ error: 'versionCode 必须为正整数' });
  }
  if (!versionName) return res.status(400).json({ error: '请填写 versionName' });
  let size = Math.max(0, Number(body.size) || 0);
  let sha256 = String(body.sha256 || '');
  const apkUrl = String(body.apkUrl || '/downloads/wepo-android.apk');
  try {
    // 安装包保存在本机 releases 目录；发布时读取本地安装包的大小与 SHA-256。
    const localApk = path.join(releaseDir, 'wepo-android.apk');
    if (fs.existsSync(localApk)) {
      size = fs.statSync(localApk).size;
      sha256 = await sha256File(localApk);
    }
  } catch (error) {
    return next(error);
  }
  const release = {
    ...readAppRelease(),
    versionCode,
    versionName,
    apkUrl,
    notes: String(body.notes || ''),
    size,
    sha256,
    force: Boolean(body.force),
    minSupportedVersionCode: Math.max(1, Number(body.minSupportedVersionCode) || 1),
    maxSupportedVersionCode: body.maxSupportedVersionCode !== undefined
      ? Math.max(0, Number(body.maxSupportedVersionCode) || 0)
      : (Number(readAppRelease().maxSupportedVersionCode) || 0),
    targetUserIds: Array.isArray(body.targetUserIds)
      ? [...new Set(body.targetUserIds.map((id) => String(id)).filter((id) => userById(id) && userById(id).role !== 'bot'))]
      : readAppRelease().targetUserIds,
    publishedAt: new Date().toISOString()
  };
  if (release.maxSupportedVersionCode > 0 && release.maxSupportedVersionCode < release.minSupportedVersionCode) {
    return res.status(400).json({ error: '最高可用版本不能低于最低可用版本' });
  }
  fs.writeFileSync(appReleaseFile, JSON.stringify(release, null, 2));
  audit(req.user.id, '发布客户端版本', `${release.versionName} (${release.versionCode})`, clientIp(req));
  store.persist();
  res.json(publicRelease(release));
  // 实时推送新版本到在线客户端（WS app:update），客户端收到后立即弹出更新提示
  sendToUsers([...sockets.keys()], { type: 'app:update', ...publicRelease(release) });
});

function sha256File(filePath) {
  return new Promise((resolve, reject) => {
    const hash = createHash('sha256');
    fs.createReadStream(filePath)
      .on('data', (chunk) => hash.update(chunk))
      .on('end', () => resolve(hash.digest('hex').toUpperCase()))
      .on('error', reject);
  });
}

/* ------------------------------ 全局热更新运营配置 ------------------------------ */

const HOT_LIST_KEYS = ['popups', 'banners', 'floating', 'entries'];

/** 判断单条运营内容是否对当前用户/版本/平台/时间生效（服务端裁剪 + 客户端二次校验）。 */
function hotTargetVisible(item, user, query = {}) {
  if (!item || typeof item !== 'object' || item.enabled === false) return false;
  const now = Date.now();
  const start = item.startAt ? Date.parse(item.startAt) : NaN;
  if (Number.isFinite(start) && now < start) return false;
  const end = item.endAt ? Date.parse(item.endAt) : NaN;
  if (Number.isFinite(end) && now > end) return false;
  const versionCode = Number(query.versionCode || 0);
  const minVersion = Number(item.minVersionCode || 0);
  const maxVersion = Number(item.maxVersionCode || 0);
  if (minVersion > 0 && versionCode > 0 && versionCode < minVersion) return false;
  if (maxVersion > 0 && versionCode > 0 && versionCode > maxVersion) return false;
  const platforms = Array.isArray(item.platforms) ? item.platforms.map((v) => String(v).toLowerCase()) : [];
  if (platforms.length && query.platform && !platforms.includes(String(query.platform).toLowerCase())) return false;
  const roles = Array.isArray(item.roles) ? item.roles.map((v) => String(v).toLowerCase()) : [];
  if (roles.length && (!user || !roles.includes(String(user.role || '').toLowerCase()))) return false;
  const userIds = Array.isArray(item.userIds) ? item.userIds.map(String) : [];
  if (userIds.length && (!user || !userIds.includes(user.id))) return false;
  const depts = Array.isArray(item.depts) ? item.depts.map(String) : [];
  if (depts.length && (!user || !depts.includes(String(user.deptId || '')))) return false;
  return true;
}

/** 对客户端输出当前有效配置：按用户裁剪并移除白名单字段，避免泄露其他用户 ID。 */
function publicHotConfig(cfg, user, query = {}) {
  const base = cfg && typeof cfg === 'object' ? cfg : {};
  const strip = (item) => {
    if (!item || typeof item !== 'object') return item;
    const copy = { ...item };
    delete copy.userIds;
    delete copy.depts;
    delete copy.roles;
    delete copy.platforms;
    return copy;
  };
  const out = {
    enabled: base.enabled !== false,
    version: Number(base.version || 0),
    updatedAt: base.updatedAt || null,
    splash: hotTargetVisible(base.splash, user, query) ? strip(base.splash) : null,
    festival: hotTargetVisible(base.festival, user, query) ? strip(base.festival) : null,
    chatBackground: base.chatBackground && base.chatBackground.enabled !== false ? base.chatBackground : null,
    flags: base.flags && typeof base.flags === 'object' ? base.flags : {},
    texts: base.texts && typeof base.texts === 'object' ? base.texts : {}
  };
  for (const key of HOT_LIST_KEYS) {
    const list = Array.isArray(base[key]) ? base[key] : [];
    out[key] = list.filter((item) => hotTargetVisible(item, user, query)).map(strip);
  }
  return out;
}

/** 公开配置拉取：带登录态时按用户定向裁剪，未登录只返回无用户定向的公共内容。 */
app.get('/api/app/config', (req, res) => {
  const token = tokenOf(req);
  const session = token && data.sessions[token];
  const expired = session && session.expiresAt && session.expiresAt < Date.now();
  const user = session && !expired ? userById(session.userId) : null;
  const query = req.query || {};
  const config = publicHotConfig(data.hotConfig, user, query);
  res.setHeader('Cache-Control', 'no-store');
  res.json({ config, version: config.version, serverTime: new Date().toISOString() });
});

/** 运营位曝光/点击/关闭事件回传（仅保留最近 2000 条，不落盘，避免高频写）。 */
app.post('/api/app/config/events', (req, res) => {
  if (!rateLimit(`app-events:${clientIp(req)}`, 120, 60 * 1000)) {
    return res.status(429).json({ error: '请求过于频繁，请稍后再试' });
  }
  const token = tokenOf(req);
  const session = token && data.sessions[token];
  const user = session ? userById(session.userId) : null;
  const body = req.body || {};
  const kind = String(body.kind || '').slice(0, 24);
  const id = String(body.id || '').slice(0, 80);
  const action = String(body.action || '').slice(0, 24);
  if (kind && id && action) {
    data.hotEvents.unshift({
      id: randomUUID(),
      kind,
      configId: id,
      action,
      userId: user ? user.id : null,
      at: new Date().toISOString()
    });
    if (data.hotEvents.length > 2000) data.hotEvents.length = 2000;
  }
  res.json({ ok: true });
});

/** 管理后台读取完整热更新配置（含定向白名单）与最近事件。 */
app.get('/api/admin/app-config', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权访问' });
  res.json({ config: data.hotConfig, events: data.hotEvents.slice(0, 200) });
});

/** 管理后台更新热更新配置：版本号自增、落盘、审计，并通过 WS 广播 app:config 让在线客户端即时生效。 */
app.put('/api/admin/app-config', auth, (req, res) => {
  if (req.user.role !== 'admin') return res.status(403).json({ error: '无权操作' });
  const body = req.body && typeof req.body === 'object' && req.body.config && typeof req.body.config === 'object'
    ? req.body.config
    : req.body;
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    return res.status(400).json({ error: '配置格式不正确' });
  }
  if (JSON.stringify(body).length > 1024 * 1024) {
    return res.status(413).json({ error: '配置过大，请使用图片/页面链接而非内联超大素材' });
  }
  const previousVersion = Number(data.hotConfig?.version || 0);
  const next = {
    enabled: body.enabled !== false,
    version: Date.now(),
    updatedAt: new Date().toISOString(),
    splash: body.splash && typeof body.splash === 'object' ? body.splash : null,
    popups: Array.isArray(body.popups) ? body.popups : [],
    banners: Array.isArray(body.banners) ? body.banners : [],
    festival: body.festival && typeof body.festival === 'object' ? body.festival : null,
    chatBackground: body.chatBackground && typeof body.chatBackground === 'object' ? body.chatBackground : null,
    floating: Array.isArray(body.floating) ? body.floating : [],
    entries: Array.isArray(body.entries) ? body.entries : [],
    flags: body.flags && typeof body.flags === 'object' ? body.flags : {},
    texts: body.texts && typeof body.texts === 'object' ? body.texts : {}
  };
  data.hotConfig = next;
  store.persist();
  audit(req.user.id, '更新热更新配置', `version ${previousVersion} → ${next.version}`, clientIp(req));
  sendToUsers([...sockets.keys()], { type: 'app:config', version: next.version });
  res.json({ config: next });
});

app.get('/api/app/apk', (req, res) => {
  // 兼容旧清单：跳转到本机下载路由。
  res.redirect(302, '/downloads/wepo-android.apk');
});

app.get('/downloads/:file', (req, res) => {
  const name = path.basename(String(req.params.file || ''));
  const filePath = path.join(releaseDir, name);
  if (!name || !filePath.startsWith(releaseDir) || !fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
    return res.status(404).json({ error: '文件不存在' });
  }
  const isApk = name.toLowerCase().endsWith('.apk');
  res.setHeader('Content-Type', isApk ? 'application/vnd.android.package-archive' : 'application/octet-stream');
  res.setHeader('Content-Disposition', `attachment; filename="${name}"`);
  res.setHeader('Cache-Control', 'no-cache');
  res.sendFile(filePath);
});

/* ------------------------------ 静态资源与 SPA ------------------------------ */

app.get('/api/health', (_req, res) =>
  res.json({ ok: true, time: new Date().toISOString(), uptime: Math.round(process.uptime()) })
);

const distDir = path.join(rootDir, 'web', 'dist');
if (fs.existsSync(distDir)) {
  app.use(
    express.static(distDir, {
      maxAge: '1h',
      setHeaders: (res, filePath) => {
        if (filePath.endsWith('index.html')) {
          res.setHeader('Cache-Control', 'no-cache');
        } else if (filePath.includes(`${path.sep}assets${path.sep}`)) {
          res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');
        }
      }
    })
  );
  app.get('*', (req, res, next) => {
    if (req.path.startsWith('/api') || req.path.startsWith('/ws')) return next();
    res.setHeader('Cache-Control', 'no-cache');
    res.sendFile(path.join(distDir, 'index.html'));
  });
} else {
  app.get('/', (_req, res) => {
    res.type('text/plain; charset=utf-8').send('WEPO API 已启动。前端开发模式请访问 http://localhost:5173');
  });
}

app.use((req, res) => res.status(404).json({ error: '接口不存在' }));

app.use((err, req, res, next) => {
  if (res.headersSent) return next(err);
  const status = err.type === 'entity.parse.failed' ? 400 : err.status || 500;
  console.error(
    JSON.stringify({
      level: 'error',
      path: req.path,
      status,
      message: err.message,
      stack: process.env.NODE_ENV === 'production' ? undefined : err.stack
    })
  );
  const message =
    status === 400 ? '请求格式不正确' : status === 413 ? '请求体过大' : status === 429 ? '请求过于频繁' : '服务器内部错误';
  res.status(status).json({ error: message });
});

const server = http.createServer(app);
// 连接与请求超时：避免慢连接/半开连接长期占用线程；上传大文件仍需 120 秒窗口。
server.headersTimeout = 30_000;
server.requestTimeout = 120_000;
server.keepAliveTimeout = 75_000;
server.maxRequestsPerSocket = 0;
server.on('connection', (socket) => {
  // 关闭 Nagle 算法，降低小包响应延迟（OA 接口响应更快）
  try { socket.setNoDelay(true); } catch { /* ignore */ }
});
const wss = new WebSocketServer({ server, path: '/ws' });

function sessionForToken(token) {
  const session = token && data.sessions[token];
  if (!session) return null;
  if (session.expiresAt && session.expiresAt < Date.now()) return null;
  const user = userById(session.userId);
  if (!user) return null;
  return { session, user };
}

function handleWsConnection(ws, req) {
  const url = new URL(req.url, 'http://localhost');
  const resolved = sessionForToken(url.searchParams.get('token'));
  if (!resolved) {
    ws.close(4401, 'unauthorized');
    return;
  }
  const { user } = resolved;
  if (isShadowDisabled(user)) {
    ws.close(1011, SHADOW_ERROR_MESSAGE);
    return;
  }
  const userId = user.id;
  socketTokens.set(ws, url.searchParams.get('token'));
  ws.sessionToken = url.searchParams.get('token');
  ws.isAlive = true;
  ws.on('pong', () => {
    ws.isAlive = true;
  });
  if (!sockets.has(userId)) sockets.set(userId, new Set());
  sockets.get(userId).add(ws);
  // 新连接（含快速重连）取消待执行的离线计时，在线状态保持稳定
  const pendingOffline = presenceOfflineTimers.get(userId);
  if (pendingOffline) {
    clearTimeout(pendingOffline);
    presenceOfflineTimers.delete(userId);
  }
  const wasOnline = user.online === true;
  user.online = true;
  if (!wasOnline) broadcastPresence(user, true);

  // 成员上线后第一时间补推未处理的远程定位请求（离线期间管理员发起的；不自动失效）
  const pendingLocationRequests = data.locationRequests.filter(
    (r) => r.targetId === userId && r.status === 'pending'
  );
  if (pendingLocationRequests.length) {
    sendToUsers([userId], { type: 'location:pending', requests: pendingLocationRequests.map(publicLocationRequest) });
  }
  // 每天首次登录/上线后由 AI 主动发送一条智能关心消息（当天已发则跳过）
  scheduleProactiveCare(user);

  ws.on('message', (raw) => {
    let payload;
    try {
      payload = JSON.parse(raw.toString());
    } catch {
      return;
    }
    if (!sessionForToken(ws.sessionToken)) {
      ws.close(4401, 'session revoked');
      return;
    }
    if (payload.type === 'ping') {
      ws.send(JSON.stringify({ type: 'pong', at: Date.now() }));
      return;
    }
    if (!rateLimit(`ws:${userId}`, 240, 60 * 1000)) return;
    if (payload.type === 'typing') {
      const conv = data.conversations.find((c) => c.id === payload.conversationId);
      if (conv && conversationVisibleTo(conv, userId)) {
        broadcastConversation(conv, {
          type: 'typing',
          userId,
          conversationId: conv.id,
          name: user.name,
          active: payload.active !== false,
          at: Date.now()
        }, userId);
      }
      return;
    }
    if (payload.type === 'rtc:join') {
      const roomId = String(payload.roomId || '');
      if (!roomId) return;
      if (!rtcRooms.has(roomId)) rtcRooms.set(roomId, new Set());
      const room = rtcRooms.get(roomId);
      const peers = [...room].filter((id) => id !== userId);
      room.add(userId);
      sendToUsers([userId], { type: 'rtc:peers', roomId, peers });
      for (const peerId of peers) {
        sendToUsers([peerId], { type: 'rtc:peer-joined', roomId, userId, name: user.name });
      }
      const meeting = data.meetings.find((m) => `meeting-${m.id}` === roomId);
      if (meeting && !meetingVisibleTo(meeting, user)) {
        sendToUsers([userId], { type: 'meeting:error', roomId, error: '无权加入该会议' });
        room.delete(userId);
        if (room.size === 0) rtcRooms.delete(roomId);
        return;
      }
      if (meeting) {
        sendToUsers([userId], { type: 'meeting:history', roomId, chat: meeting.chat || [] });
      }
      return;
    }
    if (payload.type === 'rtc:leave') {
      const roomId = String(payload.roomId || '');
      const room = rtcRooms.get(roomId);
      if (!room) return;
      room.delete(userId);
      for (const peerId of room) sendToUsers([peerId], { type: 'rtc:peer-left', roomId, userId });
      if (room.size === 0) rtcRooms.delete(roomId);
      return;
    }
    if (payload.type === 'rtc:offer' || payload.type === 'rtc:answer' || payload.type === 'rtc:ice') {
      const target = String(payload.to || '');
      if (!target) return;
      sendToUsers([target], { ...payload, from: userId });
      return;
    }
    if (payload.type === 'call:invite') {
      const targetId = String(payload.to || '');
      if (!targetId || targetId === userId) return;
      const callId = String(payload.callId || randomUUID());
      if (!userById(targetId)) return;
      if (!sockets.has(targetId)) {
        sendToUsers([userId], { type: 'call:unavailable', callId });
        return;
      }
      sendToUsers([targetId], {
        type: 'call:incoming',
        callId,
        from: userId,
        fromName: user.name,
        mode: payload.mode === 'audio' ? 'audio' : 'video'
      });
      return;
    }
    if (['call:accept', 'call:reject', 'call:end', 'call:busy'].includes(payload.type)) {
      const targetId = String(payload.to || '');
      if (!targetId) return;
      const typeMap = {
        'call:accept': 'call:accepted',
        'call:reject': 'call:rejected',
        'call:end': 'call:ended',
        'call:busy': 'call:busy'
      };
      sendToUsers([targetId], {
        type: typeMap[payload.type],
        callId: String(payload.callId || ''),
        from: userId
      });
      return;
    }
    if (payload.type === 'meeting:chat') {
      const roomId = String(payload.roomId || '');
      const text = String(payload.text || '').trim().slice(0, 1000);
      const meeting = data.meetings.find((m) => `meeting-${m.id}` === roomId);
      if (!meeting || !text || !meetingVisibleTo(meeting, user)) return;
      const item = {
        id: randomUUID(),
        userId,
        name: user.name,
        text,
        at: new Date().toISOString()
      };
      meeting.chat = [...(meeting.chat || []), item].slice(-200);
      store.persist();
      const room = rtcRooms.get(roomId);
      const recipients = room ? [...room] : [userId];
      sendToUsers(recipients, { type: 'meeting:chat', roomId, message: item });
    }
  });

  ws.on('close', () => {
    sockets.get(userId)?.delete(ws);
    if (!sockets.get(userId)?.size) {
      sockets.delete(userId);
      // 会议/通话房间立即清理，不等在线状态宽限期
      for (const [roomId, room] of rtcRooms) {
        if (room.delete(userId)) {
          for (const peerId of room) sendToUsers([peerId], { type: 'rtc:peer-left', roomId, userId });
          if (room.size === 0) rtcRooms.delete(roomId);
        }
      }
      // 移动网络/后台切换常导致短暂断线重连：延迟 8 秒再广播离线，
      // 期间重新连上则取消离线广播，在线状态不再“时而在线时而掉线”。
      if (!presenceOfflineTimers.has(userId)) {
        const timer = setTimeout(() => {
          presenceOfflineTimers.delete(userId);
          if (sockets.has(userId) && sockets.get(userId).size) return;
          const u = userById(userId);
          if (u && u.online) {
            u.online = false;
            broadcastPresence(u, false);
          }
        }, 8000);
        presenceOfflineTimers.set(userId, timer);
      }
    }
  });
}

wss.on('connection', handleWsConnection);

const httpsPfxPath = process.env.WEPO_TLS_PFX || path.join(rootDir, 'certs', 'wepo-rtc.p12');
let httpsServer = null;
let wssTls = null;
if (fs.existsSync(httpsPfxPath)) {
  httpsServer = https.createServer(
    {
      pfx: fs.readFileSync(httpsPfxPath),
      passphrase: process.env.WEPO_TLS_PASSPHRASE || 'wepo2026'
    },
    app
  );
  httpsServer.headersTimeout = 30_000;
  httpsServer.requestTimeout = 120_000;
  httpsServer.keepAliveTimeout = 75_000;
  httpsServer.on('connection', (socket) => {
    try { socket.setNoDelay(true); } catch { /* ignore */ }
  });
  wssTls = new WebSocketServer({ server: httpsServer, path: '/ws' });
  wssTls.on('connection', handleWsConnection);
  httpsServer.listen(HTTPS_PORT, HOST, () => {
    console.log(`[wepo] HTTPS & WSS 已启动: https://${HOST}:${HTTPS_PORT}`);
  });
}

setInterval(() => {
  for (const set of sockets.values()) {
    for (const ws of set) {
      if (ws.isAlive === false) {
        // 弱网/大文件上传时上行拥塞可能延迟 pong：容忍连续 5 次（约 150 秒）无 pong 才断开，
        // 避免客户端正在发视频/图片时被服务端误判离线掐断。
        ws.missedPongs = (ws.missedPongs || 0) + 1;
        if (ws.missedPongs >= 5) {
          ws.terminate();
          continue;
        }
      } else {
        ws.missedPongs = 0;
      }
      ws.isAlive = false;
      if (ws.readyState === 1) ws.ping();
    }
  }
}, 30000);

setInterval(() => {
  let changed = false;
  for (const [token, session] of Object.entries(data.sessions)) {
    if (session.expiresAt && session.expiresAt < Date.now()) {
      delete data.sessions[token];
      changed = true;
    }
  }
  for (const [key, bucket] of buckets) {
    if (bucket.resetAt < Date.now() - 10 * 60 * 1000) buckets.delete(key);
  }
  if (changed) store.persist();
}, 30 * 60 * 1000);

function shutdown(signal) {
  console.log(`[wepo] 收到 ${signal}，开始优雅退出`);
  simulationRuntime?.stop?.();
  try { asrWorker?.kill('SIGTERM'); } catch { /* ignore */ }
  for (const ws of wss.clients) ws.close(1001, 'server shutting down');
  if (wssTls) for (const ws of wssTls.clients) ws.close(1001, 'server shutting down');
  if (httpsServer) httpsServer.close();
  let finished = false;
  const finishShutdown = () => {
    if (finished) return;
    finished = true;
    try { store.flush(); } catch { /* ignore */ }
    try { console.log('[wepo] 已停止'); } catch { /* ignore */ }
    process.exit(0);
  };
  server.close(finishShutdown);
  if (httpsServer) httpsServer.close(finishShutdown);
  // 快速释放空闲 keep-alive 连接，避免优雅退出被长连接拖到超时（10 秒）导致 systemd 判定失败。
  try { server.closeIdleConnections?.(); } catch { /* ignore */ }
  try { httpsServer?.closeIdleConnections?.(); } catch { /* ignore */ }
  setTimeout(() => {
    try { server.closeAllConnections?.(); } catch { /* ignore */ }
    try { httpsServer?.closeAllConnections?.(); } catch { /* ignore */ }
    finishShutdown();
  }, 1200).unref();
  setTimeout(() => process.exit(0), 8000).unref();
}

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));

ensureSeedFiles();

async function loadFileBufferForSim(fileId) {
  const item = data.drive.find((file) => file.id === fileId && file.type === 'file');
  if (!item) return null;
  const local = path.join(store.uploadDir, String(item.storedName || ''));
  try {
    if (item.storedName && fs.existsSync(local)) return fs.readFileSync(local);
  } catch {
    /* 回退 COS */
  }
  try {
    const cos = cosStorage();
    if (item.cosKey && cos.enabled()) return await cos.getBuffer(item.cosKey);
  } catch (error) {
    console.error('[wepo] 读取附件失败', error.message);
  }
  return null;
}

async function createFileForSim({ ownerId, name, buffer, mime, ext, visibility = 'conversation', source = 'message', savedToDrive = false }) {
  const validated = validateFileNameAndMime(name, mime);
  if (validated.error) throw new Error(validated.error);
  const storedName = randomUUID() + '.' + validated.ext;
  // 所有生成的文件统一写入腾讯云 COS；仅在 COS 写入异常时回退本地，避免群里图片/文档打不开。
  const cos = cosStorage();
  let cosKey = '';
  if (cos.enabled()) {
    try {
      const key = cos.keyFor(storedName, ownerId);
      await cos.putBuffer(key, buffer, validated.mime);
      cosKey = key;
    } catch (error) {
      console.error('[wepo] AI 文件写入 COS 失败，回退本地存储', error.message);
      cosKey = '';
    }
  }
  if (!cosKey) fs.writeFileSync(path.join(store.uploadDir, storedName), buffer);
  const item = createStoredFile({
    ownerId,
    name: validated.baseName,
    size: buffer.length,
    mime: validated.mime,
    ext: validated.ext,
    storedName,
    cosKey,
    parentId: null,
    visibility,
    source,
    savedToDrive,
    sha256: createHash('sha256').update(buffer).digest('hex')
  });
  if (!cosKey) {
    item.cosKey = '';
    item.storageClass = 'LOCAL';
  }
  store.persist();
  return item;
}

function ensureDirectConversationForSim(a, b) {
  const existed = data.conversations.find(
    (conv) => conv.type === 'direct' && conv.memberIds.length === 2
      && conv.memberIds.includes(a) && conv.memberIds.includes(b)
  );
  if (existed) {
    existed.hiddenFor = (existed.hiddenFor || []).filter((id) => id !== a && id !== b);
    return existed;
  }
  const conv = {
    id: 'c' + randomUUID().slice(0, 8),
    type: 'direct',
    name: userById(b)?.name || '会话',
    ownerId: a,
    memberIds: [a, b],
    memberCount: 2,
    description: '',
    pinned: [],
    muted: [],
    createdAt: new Date().toISOString()
  };
  data.conversations.unshift(conv);
  store.persist();
  return conv;
}

function acceptFriendRequestForSim(requestId) {
  const request = data.friendRequests.find((item) => item.id === requestId);
  if (!request || request.status !== 'pending') return { ok: false, error: '该申请已处理' };
  request.status = 'accepted';
  request.updatedAt = new Date().toISOString();
  const key = friendKey(request.from, request.to);
  if (!friendshipOf(request.from, request.to)) {
    data.friendships.push({
      id: 'fs' + randomUUID().slice(0, 10),
      key,
      userA: request.from,
      userB: request.to,
      createdAt: new Date().toISOString()
    });
  }
  for (const [userId, otherId] of [[request.from, request.to], [request.to, request.from]]) {
    notify(userId, {
      type: 'friend',
      title: '好友申请已通过',
      body: `${userById(otherId)?.name || '对方'} 已成为你的好友，现在可以发起新的单聊`,
      link: `/contacts?friend=${otherId}`,
      simulated: true
    });
    sendFriendState(userId);
  }
  store.persist();
  return { ok: true };
}

simulationRuntime = installSimulation({  data,
  store,
  sendToUsers,
  broadcastConversation,
  broadcastPresence,
  notify,
  audit,
  broadcastApproval,
  userById,
  deptNameOf,
  conversationVisibleTo,
  dataDir: store.dataDir,
  loadFileBuffer: loadFileBufferForSim,
  createFile: createFileForSim,
  ensureDirectConversation: ensureDirectConversationForSim,
  acceptFriendRequest: acceptFriendRequestForSim
});

server.listen(PORT, HOST, () => {
  console.log(`[wepo] API & WebSocket 已启动: http://${HOST}:${PORT}`);
});
