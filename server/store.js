import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createSeed, createCleanSeed } from './seed.js';
import { randomBytes } from 'node:crypto';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');
export const dataDir = process.env.WEPO_DATA_DIR
  ? path.resolve(process.env.WEPO_DATA_DIR)
  : path.join(rootDir, 'data');
export const uploadDir = process.env.WEPO_UPLOAD_DIR
  ? path.resolve(process.env.WEPO_UPLOAD_DIR)
  : path.join(rootDir, 'uploads');
const dbFile = path.join(dataDir, 'db.json');
const backupFile = path.join(dataDir, 'db.json.bak');

fs.mkdirSync(dataDir, { recursive: true });
fs.mkdirSync(uploadDir, { recursive: true });

function load() {
  for (const candidate of [dbFile, backupFile]) {
    if (!fs.existsSync(candidate)) continue;
    try {
      const parsed = JSON.parse(fs.readFileSync(candidate, 'utf8'));
      if (parsed && Array.isArray(parsed.users) && parsed.meta?.version === 1) {
        if (candidate === backupFile) {
          console.warn('[wepo] 主数据文件损坏，已从备份恢复');
          fs.copyFileSync(backupFile, dbFile);
        }
        return parsed;
      }
    } catch (error) {
      console.warn(`[wepo] 数据文件 ${path.basename(candidate)} 读取失败`, error.message);
    }
  }
  const useDemoSeed = process.env.WEPO_SEED === 'demo' || process.env.NODE_ENV === 'test';
  let seeded;
  if (useDemoSeed) {
    seeded = createSeed();
  } else {
    const adminPassword = process.env.ADMIN_PASSWORD || randomBytes(9).toString('base64url');
    if (!process.env.ADMIN_PASSWORD) {
      console.log(`[wepo] 首次启动已生成管理员 ${process.env.ADMIN_USERNAME || 'admin'} 的初始密码: ${adminPassword}`);
    }
    seeded = createCleanSeed({
      adminUsername: process.env.ADMIN_USERNAME || 'admin',
      adminPassword,
      adminName: process.env.ADMIN_NAME || '管理员'
    });
  }
  fs.writeFileSync(dbFile, JSON.stringify(seeded, null, 2));
  return seeded;
}

const data = load();
let timer = null;
let dirty = false;
let lastBackupAt = 0;
const BACKUP_INTERVAL_MS = 5 * 60 * 1000;

function writeNow() {
  if (!dirty) return;
  const tmp = `${dbFile}.tmp`;
  // 使用紧凑 JSON 显著降低序列化 CPU、内存峰值与磁盘写入量，提升高并发下 OA 响应速度。
  fs.writeFileSync(tmp, JSON.stringify(data));
  try {
    // 备份文件不需要每次写入都复制（5MB 数据每次双写 IO 会拖慢主线程），每 5 分钟保留一次兜底备份即可。
    const now = Date.now();
    if (fs.existsSync(dbFile) && now - lastBackupAt > BACKUP_INTERVAL_MS) {
      fs.copyFileSync(dbFile, backupFile);
      lastBackupAt = now;
    }
    fs.renameSync(tmp, dbFile);
    dirty = false;
  } catch (error) {
    // Windows 上目标文件被占用时退回直接覆盖，避免丢数据
    try {
      fs.copyFileSync(tmp, dbFile);
      fs.unlinkSync(tmp);
      dirty = false;
    } catch (fallbackError) {
      console.error('[wepo] 持久化失败', fallbackError.message);
      throw fallbackError;
    }
  }
}

export function persist() {
  dirty = true;
  if (timer) return;
  timer = setTimeout(() => {
    timer = null;
    try {
      writeNow();
    } catch (error) {
      console.error('[wepo] 定时持久化失败', error.message);
    }
  }, 300);
}

export function flush() {
  if (timer) {
    clearTimeout(timer);
    timer = null;
  }
  writeNow();
}

export const store = { data, persist, flush, dbFile, uploadDir, dataDir };
