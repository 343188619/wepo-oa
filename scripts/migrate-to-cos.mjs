import fs from 'node:fs';
import path from 'node:path';
import { CosStorage } from '../server/cos.js';

const rootDir = path.resolve(import.meta.dirname, '..');
try {
  if (typeof process.loadEnvFile === 'function') process.loadEnvFile(path.join(rootDir, '.env'));
} catch {
  /* .env 可选 */
}

const dataDir = process.env.WEPO_DATA_DIR ? path.resolve(process.env.WEPO_DATA_DIR) : path.join(rootDir, 'data');
const uploadDir = process.env.WEPO_UPLOAD_DIR ? path.resolve(process.env.WEPO_UPLOAD_DIR) : path.join(rootDir, 'uploads');
const dbFile = path.join(dataDir, 'db.json');
const cos = new CosStorage({
  secretId: process.env.COS_SECRET_ID || '',
  secretKey: process.env.COS_SECRET_KEY || '',
  bucket: process.env.COS_BUCKET || '',
  region: process.env.COS_REGION || '',
  prefix: process.env.COS_PREFIX || 'wepo'
});

if (!cos.enabled()) {
  console.error('缺少 COS_SECRET_ID/COS_SECRET_KEY/COS_BUCKET/COS_REGION');
  process.exit(1);
}
if (!fs.existsSync(dbFile)) {
  console.error(`数据文件不存在: ${dbFile}`);
  process.exit(1);
}

const raw = fs.readFileSync(dbFile, 'utf8');
const db = JSON.parse(raw.replace(/^\uFEFF/, ''));
const stamp = new Date().toISOString().replace(/[:.]/g, '-');
fs.writeFileSync(`${dbFile}.pre-cos-${stamp}.bak`, raw);
console.log(`备份: ${dbFile}.pre-cos-${stamp}.bak`);

const summary = { files: 0, filesSkipped: 0, filesMissing: 0, avatars: 0, covers: 0, failed: [] };

for (const item of db.drive || []) {
  if (item.type !== 'file' || !item.storedName) continue;
  if (item.storageClass === 'COS' && item.cosKey) { summary.filesSkipped += 1; continue; }
  const localPath = path.join(uploadDir, item.storedName);
  if (!fs.existsSync(localPath)) {
    summary.filesMissing += 1;
    summary.failed.push({ id: item.id, name: item.name, reason: '本地实体缺失' });
    continue;
  }
  try {
    const buffer = fs.readFileSync(localPath);
    const key = cos.keyFor(item.storedName, item.ownerId);
    await cos.putBuffer(key, buffer, item.mime || 'application/octet-stream');
    item.cosKey = key;
    item.storageClass = 'COS';
    if (!item.sha256) item.sha256 = (await import('node:crypto')).createHash('sha256').update(buffer).digest('hex');
    summary.files += 1;
    console.log(`已迁移文件 ${item.name} -> ${key}`);
  } catch (error) {
    summary.failed.push({ id: item.id, name: item.name, reason: error.message });
  }
}

for (const user of db.users || []) {
  for (const kind of ['avatar', 'cover']) {
    const field = kind === 'avatar' ? 'avatarUrl' : 'coverUrl';
    const keyField = kind === 'avatar' ? 'avatarCosKey' : 'coverCosKey';
    const mimeField = kind === 'avatar' ? 'avatarMime' : 'coverMime';
    const value = user[field];
    if (typeof value !== 'string' || !value.startsWith('data:image/')) continue;
    const match = /^data:image\/(jpeg|png|webp);base64,([\s\S]+)$/.exec(value);
    if (!match) continue;
    try {
      const buffer = Buffer.from(match[2].replace(/\s/g, ''), 'base64');
      const key = `${cos.prefix}/users/${user.id}/${kind}-${Date.now()}.${match[1]}`;
      await cos.putBuffer(key, buffer, `image/${match[1]}`);
      user[field] = `/api/users/${user.id}/${kind}`;
      user[keyField] = key;
      user[mimeField] = `image/${match[1]}`;
      user.profileImageVersion = (Number(user.profileImageVersion) || 0) + 1;
      summary[kind === 'avatar' ? 'avatars' : 'covers'] += 1;
      console.log(`已迁移${kind === 'avatar' ? '头像' : '封面'} ${user.name} -> ${key}`);
    } catch (error) {
      summary.failed.push({ userId: user.id, avatar: kind === 'avatar', reason: error.message });
    }
  }
}

fs.writeFileSync(dbFile, JSON.stringify(db, null, 2));
console.log(JSON.stringify(summary, null, 2));
console.log('迁移完成。本地 uploads 文件保留，确认线上可读后再手动清理。');
