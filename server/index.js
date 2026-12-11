import express from 'express';
import http from 'node:http';
import https from 'node:https';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { randomUUID, randomBytes, scryptSync, timingSafeEqual, createHash, createHmac } from 'node:crypto';
import { inflateSync } from 'node:zlib';
import { WebSocketServer } from 'ws';
import { store } from './store.js';
import { cosStorage } from './cos.js';
import {
  installSimulation,
  simulationOnMessage,
  simulationStatus,
  simulationTrigger
} from './simulation/runtime.js';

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
app.use(
  '/sim-assets',
  express.static(simAssetDir, {
    maxAge: '30d',
    immutable: true,
    fallthrough: true,
    setHeaders: (res) => {
      res.setHeader('Cache-Control', 'public, max-age=2592000, immutable');
      res.setHeader('Cross-Origin-Resource-Policy', 'cross-origin');
    }
  })
);
app.use('/api', (_req, res, next) => {
  res.setHeader('Cache-Control', 'no-store');
  next();
});

const sockets = new Map();
const socketTokens = new WeakMap();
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

function rateLimit(key, limit, windowMs) {
  const now = Date.now();
  const entry = buckets.get(key) || { count: 0, resetAt: now + windowMs };
  if (now > entry.resetAt) {
    entry.count = 0;
    entry.resetAt = now + windowMs;
  }
  entry.count += 1;
  buckets.set(key, entry);
  return entry.count <= limit;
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
  return user.password === password;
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
  const { password, passwordHash, historyClearedAt, readCursors, freezeReason, frozenAt, frozenUntil, freezeDept, ...rest } = user;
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
      await cos.streamToResponse(cosKey, req, res, {
        'content-type': mime,
        'cache-control': 'private, max-age=300',
        'x-content-type-options': 'nosniff'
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
  res.setHeader('Cache-Control', 'private, max-age=300');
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
  return clearHistoryFor(user, conversationId, messages);
}

function messagesForViewer(messages, viewer) {
  if (!viewer) return messages;
  const hideOtherReaders = viewer.settings?.readReceipt === false;
  return messages.map((message) => {
    const readers = message.readBy || [];
    const visibleReaders = readers.filter((userId) => {
      if (userId === viewer.id) return true;
      if (hideOtherReaders) return false;
      return userById(userId)?.settings?.readReceipt !== false;
    });
    const recipients = conversationMembers(
      data.conversations.find((conv) => conv.id === message.conversationId) || { id: message.conversationId }
    ).filter((id) => id !== message.senderId && id !== 'bot');
    const visibleRecipients = recipients.filter((id) => {
      if (id === viewer.id) return true;
      if (hideOtherReaders) return false;
      return userById(id)?.settings?.readReceipt !== false;
    });
    const readCount = visibleRecipients.filter((id) => readers.includes(id)).length;
    return {
      ...message,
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

const createSession = (userId, req) => {
  const token = randomBytes(32).toString('hex');
  data.sessions[token] = {
    userId,
    createdAt: new Date().toISOString(),
    expiresAt: Date.now() + SESSION_TTL,
    userAgent: req ? String(req.headers['user-agent'] || '').slice(0, 240) : '',
    ip: req ? clientIp(req) : ''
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
  if (conv.type === 'group' && conv.allHands) return true;
  const user = userById(userId);
  if (conv.type === 'group' && conv.departmentId) {
    if (!data.departments.some((dept) => dept.id === conv.departmentId)) return false;
    if (['admin', 'exec'].includes(user?.role)) return true;
    return user?.deptId === conv.departmentId;
  }
  if (conv.ownerId === userId) return true;
  return conv.memberIds?.includes(userId);
}

/** 部门群与组织架构保持一致：成员可调岗，群主为部门负责人。 */
function syncDepartmentConversations({ notify = false } = {}) {
  if (!Array.isArray(data.conversations) || !Array.isArray(data.departments)) return false;
  let changed = false;
  for (const dept of data.departments) {
    if (!dept?.id || dept.id === 'd0') continue;
    const memberIds = data.users
      .filter((user) => user.role !== 'bot' && user.deptId === dept.id)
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
    const activeUsers = data.users.filter((user) => user.role !== 'bot' && user.status !== 'frozen').map((user) => user.id);
    const connected = [...sockets.keys()].filter((id) => id !== 'bot');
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
  if (!rateLimit(`login:${ip}:${username}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  const user = data.users.find(
    (u) => (u.username === username || u.name === username || (u.phone && u.phone === username)) && u.role !== 'bot'
  );
  if (!user || !verifyPassword(user, password)) {
    return res.status(401).json({ error: '账号或密码不正确' });
  }
  unfreezeIfExpired(user);
  // 冻结账号允许登录，登录后由客户端展示醒目的封禁状态和冻结原因。
  const token = createSession(user.id, req);
  user.lastLoginAt = new Date().toISOString();
  audit(user.id, '登录平台', 'Web 客户端', ip);
  store.persist();
  res.json({ token, user: publicUser(user, user) });
});

app.post('/api/login/sms/send', async (req, res, next) => {
  const phone = String(req.body?.phone || '').trim();
  if (!PHONE_PATTERN_SERVER.test(phone)) return res.status(400).json({ error: '请填写有效的 11 位手机号' });
  const user = data.users.find((item) => item.phone === phone && item.role !== 'bot');
  if (!user) return res.status(404).json({ error: '该手机号未注册' });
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
  if (!rateLimit(`login-sms:${ip}:${phone}`, 10, 10 * 60 * 1000)) {
    return res.status(429).json({ error: '尝试次数过多，请 10 分钟后再试' });
  }
  const user = data.users.find((item) => item.phone === phone && item.role !== 'bot');
  if (!user) return res.status(404).json({ error: '该手机号未注册' });
  if (!verifySmsCode(phone, code, 'login')) return res.status(400).json({ error: '验证码错误或已过期' });
  unfreezeIfExpired(user);
  const token = createSession(user.id, req);
  user.lastLoginAt = new Date().toISOString();
  audit(user.id, '登录平台', '短信验证码', ip);
  store.persist();
  res.json({ token, user: publicUser(user, user) });
});

app.post('/api/register/:token/sms', async (req, res, next) => {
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

/* ------------------------------ 全球加速单点登录 ------------------------------ */

const ACCEL_BASE = (process.env.ACCEL_BASE || 'https://ga.wepo2021.org').replace(/\/+$/, '');
const ACCEL_SSO_SECRET = process.env.ACCEL_SSO_SECRET || '';
const ACCEL_ADMIN_PASSWORD = process.env.ACCEL_ADMIN_PASSWORD || '';
let accelAdminCookie = '';
let accelAdminExpiresAt = 0;

function normalizeCnPhone(value) {
  let phone = String(value || '').replace(/[^\d+]/g, '');
  if (phone.startsWith('+')) phone = phone.slice(1);
  if (phone.startsWith('0086')) phone = phone.slice(4);
  else if (phone.startsWith('86') && phone.length === 13) phone = phone.slice(2);
  return phone;
}

async function accelAdminLogin() {
  if (!ACCEL_ADMIN_PASSWORD) throw new Error('ACCEL_ADMIN_PASSWORD 未配置');
  if (accelAdminCookie && accelAdminExpiresAt > Date.now() + 60_000) return accelAdminCookie;
  const response = await fetch(`${ACCEL_BASE}/admin/api/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ password: ACCEL_ADMIN_PASSWORD }),
    signal: AbortSignal.timeout(15_000)
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok || payload?.success === false) throw new Error('全球加速管理员登录失败');
  const setCookie = response.headers.getSetCookie?.() || [];
  const rawCookie = setCookie.find((item) => item.startsWith('wepo_admin=')) || '';
  accelAdminCookie = rawCookie.split(';')[0];
  if (!accelAdminCookie) throw new Error('全球加速管理员会话缺失');
  accelAdminExpiresAt = Date.now() + 11 * 3600 * 1000;
  return accelAdminCookie;
}

async function accelAdminRequest(pathname, body, retry = true) {
  const cookie = await accelAdminLogin();
  const response = await fetch(`${ACCEL_BASE}${pathname}`, {
    method: body === undefined ? 'GET' : 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: cookie },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(25_000)
  });
  if (response.status === 401 && retry) {
    accelAdminCookie = '';
    accelAdminExpiresAt = 0;
    return accelAdminRequest(pathname, body, false);
  }
  const payload = await response.json().catch(() => null);
  if (!response.ok || payload?.success === false) {
    const error = new Error(payload?.message || payload?.error || `全球加速管理接口 ${response.status}`);
    error.status = response.status;
    throw error;
  }
  return payload;
}

async function findAccelAccountByPhone(phone) {
  const payload = await accelAdminRequest('/admin/api/users');
  const users = Array.isArray(payload?.data) ? payload.data : (payload?.users || []);
  return users.find((user) => normalizeCnPhone(user.phone) === phone) || null;
}

async function ensureAccelAccountForUser(user) {
  const phone = normalizeCnPhone(user.phone);
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    const error = new Error('当前账号未绑定有效的 11 位手机号');
    error.status = 400;
    throw error;
  }
  let account = await findAccelAccountByPhone(phone);
  if (!account) {
    const baseUsername = `wepo${String(user.id || '').replace(/[^A-Za-z0-9_.@-]/g, '').slice(-20)}`;
    let username = baseUsername.length >= 2 ? baseUsername : `wepo${phone.slice(-8)}`;
    // 用户名与手机号是两个唯一约束；极少冲突时使用手机号后缀生成独立账号。
    for (let suffix = 0; suffix < 5; suffix += 1) {
      const candidate = suffix === 0 ? username : `${baseUsername.slice(0, 24)}${suffix}`;
      try {
        await accelAdminRequest('/admin/api/user/create', {
          username: candidate,
          password: randomBytes(18).toString('base64url'),
          phone,
          full_name: user.name || '',
          position: user.title || '',
          verified: true,
          device_limit: 10
        });
        username = candidate;
        break;
      } catch (error) {
        if (error.status !== 409 || suffix === 4) throw error;
      }
    }
    account = await findAccelAccountByPhone(phone);
    if (!account) throw new Error('全球加速账号创建后未能读取');
  }
  if (account.banned) {
    const error = new Error('该全球加速账号已停用，请联系管理员');
    error.status = 403;
    throw error;
  }
  if (!account.token) throw new Error('全球加速账号缺少会话令牌');
  return account;
}

app.post('/api/accel/session', auth, async (req, res) => {
  if (!req.user.phone) {
    return res.status(400).json({ error: '当前账号未绑定手机号，无法登录全球加速' });
  }
  // 优先使用新版 GA 的手机号 SSO；旧版 GA 没有该路由时，通过管理 API 核对/开通并换取现有 token。
  if (ACCEL_SSO_SECRET) {
    try {
      const response = await fetch(`${ACCEL_BASE}/api/sso/phone`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ phone: normalizeCnPhone(req.user.phone), secret: ACCEL_SSO_SECRET }),
        signal: AbortSignal.timeout(10000)
      });
      if (response.status !== 404) {
        const payload = await response.json().catch(() => null);
        if (response.ok) {
          const token = payload?.token || payload?.access_token || '';
          if (token) return res.json({ token, account: payload.account || payload.data || payload });
        }
        if (response.status !== 401 && response.status !== 403) {
          return res.status(response.status).json({ error: payload?.message || payload?.error || '全球加速登录失败' });
        }
      }
    } catch {
      // 管理 API 仍可作为兜底；网络错误会在下方统一返回可读提示。
    }
  }
  try {
    const account = await ensureAccelAccountForUser(req.user);
    const expiresAt = Number(account.expires_at) || 0;
    const active = !Number(account.banned) && (expiresAt <= 0 || expiresAt > Math.floor(Date.now() / 1000));
    res.json({
      token: account.token,
      account: {
        ...account,
        name: account.full_name || account.name || req.user.name,
        phone: normalizeCnPhone(account.phone),
        // 管理后台只返回 banned=0/1；补全客户端使用的会话状态与套餐展示字段。
        active,
        status: active ? 'active' : (Number(account.banned) ? 'banned' : 'expired'),
        plan_name: account.plan_name || account.plan || 'WEPO GLOBAL'
      }
    });
  } catch (error) {
    const status = Number(error.status) || 502;
    if (status >= 500) {
      console.error(JSON.stringify({ level: 'error', msg: '全球加速账号同步失败', error: error.message }));
    }
    res.status(status).json({ error: status === 502 ? '全球加速服务暂不可用，请稍后重试' : error.message });
  }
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

function boundedMessages(convIds, limitPerConversation = 60, viewer = null) {
  const grouped = new Map();
  for (const message of data.messages) {
    if (!convIds.has(message.conversationId)) continue;
    if (viewer && !visibleMessagesFor(viewer, message.conversationId, [message]).length) continue;
    if (!grouped.has(message.conversationId)) grouped.set(message.conversationId, []);
    grouped.get(message.conversationId).push(message);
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
  const counts = {};
  for (const conv of convs) {
    const readAt = Date.parse(user.readCursors?.[conv.id] || '');
    counts[conv.id] = visibleMessagesFor(user, conv.id, data.messages).filter(
      (m) =>
        m.conversationId === conv.id &&
        m.senderId !== user.id &&
        !m.readBy.includes(user.id) &&
        !(Number.isFinite(readAt) && Date.parse(m.createdAt) <= readAt) &&
        !m.recalled
    ).length;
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
  // 单聊名称按“当前查看者”的对方实时计算：历史数据里保存的是创建者视角的对方名字，不能直接复用。
  const convs = visibleConversations(me.id).map((conv) => {
    if (conv.type !== 'direct') return conv;
    const peerId = (conv.memberIds || []).find((id) => id !== me.id && id !== 'bot');
    const peer = peerId ? userById(peerId) : null;
    return peer ? { ...conv, name: peer.name } : conv;
  });
  const convIds = new Set(convs.map((c) => c.id));
  res.json({
    tenant: data.tenant,
    me: publicUser(me, me),
    users: data.users.map((u) => publicUser(u, me)),
    departments: data.departments,
    conversations: convs,
    messages: messagesForViewer(boundedMessages(convIds, 60, me), me),
    messagePageSize: 60,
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
    friends: friendIds(me.id).map((id) => publicUser(userById(id), me)).filter(Boolean),
    friendRequests: friendRequestsFor(me.id),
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

app.post('/api/keys', auth, (req, res) => {
  const { publicKey } = req.body || {};
  if (!publicKey) return res.status(400).json({ error: '缺少公钥' });
  data.keys[req.user.id] = publicKey;
  store.persist();
  res.json({ ok: true });
});

app.get('/api/keys/:userId', auth, (req, res) => {
  res.json({ publicKey: data.keys[req.params.userId] || null });
});

app.get('/api/conversations/:id/e2e', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  res.json({ e2e: conv.e2e || null });
});

app.post('/api/conversations/:id/e2e', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  const { envelopes, createdBy } = req.body || {};
  if (!envelopes || typeof envelopes !== 'object') return res.status(400).json({ error: '密钥信封格式不正确' });
  if (conv.e2e) return res.status(409).json({ error: '会话密钥已存在', e2e: conv.e2e });
  const sanitized = {};
  for (const [userId, envelope] of Object.entries(envelopes)) {
    if (!userById(userId) || !envelope || typeof envelope !== 'object') continue;
    if (typeof envelope.iv !== 'string' || typeof envelope.data !== 'string') continue;
    sanitized[userId] = { iv: envelope.iv, data: envelope.data };
  }
  if (Object.keys(sanitized).length === 0) return res.status(400).json({ error: '密钥信封为空' });
  conv.e2e = {
    createdBy: userById(createdBy) ? createdBy : req.user.id,
    envelopes: sanitized,
    createdAt: new Date().toISOString()
  };
  audit(req.user.id, '创建会话密钥', conv.name, clientIp(req));
  store.persist();
  res.json({ e2e: conv.e2e });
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
    const existed = data.conversations.find(
      (c) => c.type === 'direct' && c.memberIds.length === 2 && c.memberIds.includes(req.user.id) && c.memberIds.includes(peerId)
    );
    if (existed) {
      existed.hiddenFor = (existed.hiddenFor || []).filter((id) => id !== req.user.id);
      store.persist();
      return res.json({ conversation: existed });
    }
    const peer = userById(peerId);
    if (!peer || peer.role === 'bot') return res.status(400).json({ error: '对方不是可发起单聊的成员' });
    if (!friendshipOf(req.user.id, peerId)) {
      return res.status(403).json({ code: 'FRIEND_REQUIRED', error: '请先添加好友，对方通过后才能发起新的单聊' });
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

app.post('/api/conversations/:id/messages', auth, (req, res) => {
  const conv = data.conversations.find((c) => c.id === req.params.id);
  if (!conv || !conversationVisibleTo(conv, req.user.id)) return res.status(403).json({ error: '无权访问该会话' });
  if (!rateLimit(`message:${req.user.id}`, 120, 60 * 1000)) {
    return res.status(429).json({ error: '发送过于频繁，请稍后再试' });
  }
  const allowedTypes = new Set(['text', 'image', 'video', 'file', 'voice', 'link', 'card']);
  const { type = 'text', content = '', meta = {}, replyTo = null, encrypted = false, iv = null, clientId = null, e2e = null, mentions = [] } = req.body || {};
  if (!allowedTypes.has(type)) return res.status(400).json({ error: '不支持的消息类型' });
  if (typeof content !== 'string' || content.length > 20000) return res.status(400).json({ error: '消息内容过长' });
  if (!content && !meta?.url && !meta?.name && !meta?.duration) return res.status(400).json({ error: '消息内容为空' });
  if (encrypted && (!iv || typeof iv !== 'string')) return res.status(400).json({ error: '加密消息缺少初始化向量' });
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
    if (existed) return res.json({ message: existed, deduped: true });
  }
  const attachment = validateOutgoingAttachment(meta, req.user);
  if (attachment?.status) return res.status(attachment.status).json({ error: attachment.error });
  const message = {
    id: 'm' + randomUUID().slice(0, 10),
    conversationId: conv.id,
    senderId: req.user.id,
    type,
    content,
    meta: attachment
      ? {
          ...meta,
          ...(clientId ? { clientId } : {}),
          fileId: attachment.fileId,
          url: `/api/files/${attachment.fileId}`,
          attachmentBound: true
        }
      : (clientId ? { ...meta, clientId } : meta),
    createdAt: new Date().toISOString(),
    readBy: [req.user.id],
    recalled: false,
    replyTo,
    encrypted: Boolean(encrypted),
    iv,
    e2e: e2e === 'group' ? 'group' : e2e === 'direct' ? 'direct' : null,
    favoritedBy: []
  };
  data.messages.push(message);
  if (data.messages.length > 200000) data.messages = data.messages.slice(-150000);
  const membership = conv.memberIds || [];
  if (!membership.includes(req.user.id) && !isOrganizationGroup(conv)) {
    membership.push(req.user.id);
  }
  store.persist();
  broadcastConversation(conv, { type: 'message:new', message, conversationId: conv.id }, req.user.id);
  sendToUsers([req.user.id], { type: 'message:new', message, conversationId: conv.id });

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

  if (conv.id === 'c11' && req.user.id !== 'bot') {
    setTimeout(() => botReply(conv, content, req.user.id), 1100);
  }

  simulationOnMessage({ conversationId: conv.id, message, senderId: req.user.id, mentions: explicitMentions, mentionAll });

  res.json({ message });
});

function memberIdsFromMentions(content, conv) {
  const ids = [];
  for (const user of data.users) {
    if (content.includes('@' + user.name)) ids.push(user.id);
  }
  return ids.slice(0, 5);
}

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
    // 普通消息始终以服务端原文为准，避免客户端伪造内容。
    if (!message.encrypted) text = message.content;
  }
  text = text.trim();
  if (!text) return res.status(400).json({ error: '暂无可翻译的文字内容' });
  if (text.length > 10000) return res.status(413).json({ error: '消息内容过长，无法翻译' });
  const targetName = target === 'en' ? 'English' : '简体中文';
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

app.post('/api/messages/:id/recall', auth, (req, res) => {
  const message = data.messages.find((m) => m.id === req.params.id);
  if (!message) return res.status(404).json({ error: '消息不存在' });
  if (message.recalled) return res.status(400).json({ error: '消息已撤回' });
  if (message.senderId !== req.user.id && req.user.role !== 'admin') return res.status(403).json({ error: '只能撤回自己的消息' });
  const age = Date.now() - new Date(message.createdAt).getTime();
  if (message.senderId === req.user.id && age > 3 * 60 * 1000) {
    return res.status(400).json({ error: '已超过 3 分钟，无法撤回' });
  }
  message.recalled = true;
  message.content = '';
  message.meta = {};
  message.iv = null;
  store.persist();
  const conv = data.conversations.find((c) => c.id === message.conversationId);
  if (conv) broadcastConversation(conv, { type: 'message:recall', messageId: message.id, conversationId: conv.id });
  res.json({ ok: true });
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
  res.json({ message });
});

app.get('/api/me/favorites', auth, (req, res) => {
  const convIds = new Set(visibleConversations(req.user.id).map((c) => c.id));
  const messages = data.messages
    .filter((m) => convIds.has(m.conversationId) &&
      visibleMessagesFor(req.user, m.conversationId, [m]).length > 0 &&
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
    await cos.streamToResponse(conv.avatarCosKey, req, res, {
      'content-type': conv.avatarMime || 'image/jpeg',
      'cache-control': 'private, max-age=300',
      'x-content-type-options': 'nosniff'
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
  res.json({ shownBy: item.shownBy });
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

const MAX_FILE_SIZE = 15 * 1024 ** 3;
const MIN_FREE_DISK = Math.max(0, Number(process.env.WEPO_MIN_FREE_DISK) || 2 * 1024 ** 3);
const uploadTempDir = path.join(store.uploadDir, '.uploads');
fs.mkdirSync(uploadTempDir, { recursive: true });

function reconcileUploadSessions() {
  let changed = false;
  const validTempNames = new Set();
  for (const session of data.uploadSessions) {
    if (!['initialized', 'uploading', 'ready'].includes(session.status)) continue;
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
  if (session?.tempName) fs.rmSync(path.join(uploadTempDir, session.tempName), { force: true });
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
function createStoredFile({ ownerId, name, size, mime, ext, storedName, cosKey = '', parentId = null, visibility = 'enterprise', source = 'drive', savedToDrive = true, sha256 = null }) {
  const item = {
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
      await cos.putBuffer(cosKey, buffer, validated.mime);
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

app.post('/api/drive/uploads/init', auth, (req, res) => {
  if (!rateLimit(`upload-init:${req.user.id}`, 60, 10 * 60 * 1000)) return res.status(429).json({ error: '上传任务创建过于频繁' });
  const name = String(req.body?.name || '');
  const size = Number(req.body?.size);
  const chunkSize = Math.min(16 * 1024 * 1024, Math.max(256 * 1024, Number(req.body?.chunkSize) || 4 * 1024 * 1024));
  const source = req.body?.source === 'message' ? 'message' : 'drive';
  const parentId = source === 'drive' ? String(req.body?.parentId || '') || null : null;
  const visibility = source === 'message'
    ? 'conversation'
    : inheritedDriveVisibility(parentId, req.body?.visibility);
  if (!Number.isSafeInteger(size) || size <= 0 || size > MAX_FILE_SIZE) return res.status(413).json({ error: `单个文件不能超过 ${MAX_FILE_SIZE / 1024 ** 3} GiB` });
  const validated = validateFileNameAndMime(name, req.body?.mime);
  if (validated.error) return res.status(400).json({ error: validated.error });
  const parentError = parentFolderError(req.user, parentId);
  if (parentError) return res.status(parentError.status).json({ error: parentError.error });
  const quotaShortage = quotaError(req.user, size);
  if (quotaShortage) return res.status(507).json({ error: quotaShortage, code: 'USER_QUOTA_EXCEEDED' });
  const shortage = diskSpaceError(size);
  if (shortage && !cosStorage().enabled()) return res.status(507).json({ error: shortage, code: 'INSUFFICIENT_STORAGE' });
  const session = {
    id: 'up' + randomUUID().replace(/-/g, ''),
    ownerId: req.user.id,
    tempName: randomUUID() + '.part',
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
  fs.writeFileSync(path.join(uploadTempDir, session.tempName), Buffer.alloc(0));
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

app.put('/api/drive/uploads/:id', auth, express.raw({ type: 'application/octet-stream', limit: '16mb' }), (req, res) => {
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
        uploadId = await cos.multipartInit(cosKey, session.mime || 'application/octet-stream');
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
    'cache-control': 'private, max-age=300'
  };
  const cos = cosStorage();
  const cosKey = item.cosKey || (item.storageClass === 'COS' && item.storedName ? cos.keyFor(item.storedName, item.ownerId) : '');
  if (cos.enabled() && cosKey) {
    try {
      await cos.streamToResponse(cosKey, req, res, headers);
      return;
    } catch (error) {
      if (res.headersSent) return;
      if (error.status !== 404 && error.status !== 502) throw error;
    }
  }
  const fullPath = path.join(store.uploadDir, item.storedName || '');
  if (!item.storedName || !fs.existsSync(fullPath)) {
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
        !m.recalled && match(m.content))
      .slice(-10)
      .reverse(),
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
    audit: data.auditLogs.length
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

app.get('/api/admin/audit', auth, (req, res) => {
  if (req.user.role !== 'admin' && req.user.role !== 'exec') return res.status(403).json({ error: '无权访问' });
  const limit = Math.min(200, Math.max(1, Number(req.query.limit) || 100));
  const offset = Math.max(0, Number(req.query.offset) || 0);
  const filtered = auditQueryFilter(req.query.q);
  res.json({ logs: filtered.slice(offset, offset + limit), total: filtered.length, limit, offset });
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
  publishedAt: null
};

function readAppRelease() {
  try {
    const raw = fs.readFileSync(appReleaseFile, 'utf8').replace(/^\uFEFF/, '');
    const parsed = JSON.parse(raw);
    return { ...DEFAULT_APP_RELEASE, ...parsed, platform: 'android' };
  } catch {
    return { ...DEFAULT_APP_RELEASE };
  }
}

app.get('/api/app/version', (_req, res) => {
  res.json({ ...readAppRelease(), serverTime: new Date().toISOString() });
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
    // 安装包由全球加速（GA）分发，不再写入 COS；这里只同步本地文件的大小与哈希。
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
    publishedAt: new Date().toISOString()
  };
  fs.writeFileSync(appReleaseFile, JSON.stringify(release, null, 2));
  audit(req.user.id, '发布客户端版本', `${release.versionName} (${release.versionCode})`, clientIp(req));
  store.persist();
  res.json(release);
  syncReleaseToGa(release).catch((error) => {
    console.error(JSON.stringify({ level: 'error', msg: '同步客户端版本到全球加速失败', error: error.message }));
  });
});

// 把版本清单与安装包同步到全球加速服务器，App 的更新检查与下载都从该服务器获取。
const GA_RELEASE_SECRET = process.env.WEPO_RELEASE_SECRET || '';

function gaAbsoluteApkUrl(apkUrl) {
  const raw = String(apkUrl || '/downloads/wepo-android.apk');
  if (/^https?:\/\//i.test(raw)) return raw;
  // 任何安装包路径都落到 GA 的下载地址，避免再绕回 OA/COS。
  if (raw.startsWith('/api/') || raw === '/downloads/wepo-android.apk') {
    return `${ACCEL_BASE}/downloads/wepo-android.apk`;
  }
  return `${ACCEL_BASE}/${raw.replace(/^\/+/, '')}`;
}

function gaRequest(method, pathname, headers, body) {
  return new Promise((resolve, reject) => {
    const target = new URL(`${ACCEL_BASE}${pathname}`);
    const req = https.request(
      {
        hostname: target.hostname,
        port: target.port || 443,
        path: target.pathname + target.search,
        method,
        headers
      },
      (res) => {
        let text = '';
        res.on('data', (chunk) => (text += chunk));
        res.on('end', () => {
          if (res.statusCode >= 200 && res.statusCode < 300) resolve(text);
          else reject(new Error(`全球加速返回 ${res.statusCode}: ${text.slice(0, 120)}`));
        });
      }
    );
    req.on('error', reject);
    req.setTimeout(120000, () => req.destroy(new Error('全球加速请求超时')));
    if (body) req.write(body);
    req.end();
  });
}

function uploadApkToGa(filePath, size) {
  return new Promise((resolve, reject) => {
    const target = new URL(`${ACCEL_BASE}/api/app/apk`);
    const req = https.request(
      {
        hostname: target.hostname,
        port: target.port || 443,
        path: target.pathname,
        method: 'POST',
        headers: {
          'Content-Type': 'application/vnd.android.package-archive',
          'Content-Length': size,
          'X-Wepo-Release-Secret': GA_RELEASE_SECRET
        }
      },
      (res) => {
        let text = '';
        res.on('data', (chunk) => (text += chunk));
        res.on('end', () => {
          if (res.statusCode >= 200 && res.statusCode < 300) resolve(text);
          else reject(new Error(`安装包上传失败 ${res.statusCode}: ${text.slice(0, 120)}`));
        });
      }
    );
    req.on('error', reject);
    req.setTimeout(600000, () => req.destroy(new Error('安装包上传超时')));
    fs.createReadStream(filePath).pipe(req);
  });
}

function sha256File(filePath) {
  return new Promise((resolve, reject) => {
    const hash = createHash('sha256');
    fs.createReadStream(filePath)
      .on('data', (chunk) => hash.update(chunk))
      .on('end', () => resolve(hash.digest('hex').toUpperCase()))
      .on('error', reject);
  });
}

async function syncReleaseToGa(release) {
  if (!GA_RELEASE_SECRET) return;
  const rawApkUrl = String(release.apkUrl || '');
  const isLocal = !/^https?:\/\//i.test(rawApkUrl);
  let size = Number(release.size) || 0;
  let sha256 = String(release.sha256 || '');
  if (isLocal) {
    // 所有安装包统一上传到全球加速（GA），不再使用 COS。
    const localApk = rawApkUrl.startsWith('/api/app/apk')
      ? path.join(releaseDir, 'wepo-android.apk')
      : path.join(releaseDir, path.basename(rawApkUrl));
    if (!fs.existsSync(localApk) || !fs.statSync(localApk).isFile()) {
      throw new Error('本地安装包不存在，无法同步到全球加速');
    }
    size = fs.statSync(localApk).size;
    sha256 = await sha256File(localApk);
    await uploadApkToGa(localApk, size);
  }
  const payload = JSON.stringify({
    ...release,
    size,
    sha256,
    apkUrl: gaAbsoluteApkUrl(release.apkUrl)
  });
  await gaRequest(
    'POST',
    '/api/app/release',
    {
      'Content-Type': 'application/json',
      'Content-Length': Buffer.byteLength(payload),
      'X-Wepo-Release-Secret': GA_RELEASE_SECRET
    },
    payload
  );
  console.log(JSON.stringify({ level: 'info', msg: '客户端版本已同步到全球加速', versionCode: release.versionCode }));
}

app.get('/api/app/apk', (req, res) => {
  // 兼容旧清单：安装包始终由全球加速服务器分发。
  res.redirect(302, `${ACCEL_BASE}/downloads/wepo-android.apk`);
});

app.get('/downloads/:file', (req, res) => {
  const name = path.basename(String(req.params.file || ''));
  // 安装包统一由全球加速服务器分发；旧版本客户端仍请求本机，这里直接跳转。
  if (name === 'wepo-android.apk') {
    return res.redirect(302, `${ACCEL_BASE}/downloads/${name}`);
  }
  const filePath = path.join(releaseDir, name);
  if (!filePath.startsWith(releaseDir) || !fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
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
  const userId = user.id;
  socketTokens.set(ws, url.searchParams.get('token'));
  ws.sessionToken = url.searchParams.get('token');
  ws.isAlive = true;
  ws.on('pong', () => {
    ws.isAlive = true;
  });
  if (!sockets.has(userId)) sockets.set(userId, new Set());
  sockets.get(userId).add(ws);
  user.online = true;
  broadcastPresence(user, true);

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
      const u = userById(userId);
      if (u) u.online = false;
      if (u) broadcastPresence(u, false);
      for (const [roomId, room] of rtcRooms) {
        if (room.delete(userId)) {
          for (const peerId of room) sendToUsers([peerId], { type: 'rtc:peer-left', roomId, userId });
          if (room.size === 0) rtcRooms.delete(roomId);
        }
      }
    }
  });
}

wss.on('connection', handleWsConnection);

const httpsPfxPath = process.env.WEPO_TLS_PFX || path.join(rootDir, 'certs', 'wepo-rtc.p12');
let httpsServer = null;
let wssTls = null;
if (fs.existsSync(httpsPfxPath)) {
  // 不再内置口令兜底：证书口令必须由部署环境显式提供，避免默认口令泄露后复用。
  const tlsPassphrase = process.env.WEPO_TLS_PASSPHRASE;
  if (!tlsPassphrase) {
    throw new Error('检测到 WEPO_TLS_PFX 证书，但未配置 WEPO_TLS_PASSPHRASE');
  }
  httpsServer = https.createServer(
    {
      pfx: fs.readFileSync(httpsPfxPath),
      passphrase: tlsPassphrase
    },
    app
  );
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
        ws.terminate();
        continue;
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
  for (const ws of wss.clients) ws.close(1001, 'server shutting down');
  if (wssTls) for (const ws of wssTls.clients) ws.close(1001, 'server shutting down');
  if (httpsServer) httpsServer.close();
  server.close(() => {
    store.flush();
    console.log('[wepo] 已停止');
    process.exit(0);
  });
  setTimeout(() => process.exit(1), 10000).unref();
}

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));

ensureSeedFiles();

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
  conversationVisibleTo
});

server.listen(PORT, HOST, () => {
  console.log(`[wepo] API & WebSocket 已启动: http://${HOST}:${PORT}`);
});
