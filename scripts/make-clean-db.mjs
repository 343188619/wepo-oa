import fs from 'node:fs';
import path from 'node:path';
import { randomBytes, scryptSync } from 'node:crypto';
import { createCleanSeed } from '../server/seed.js';

const [, , outPath, username = 'admin', password = ''] = process.argv;
if (!outPath || !password) {
  console.error('用法: node scripts/make-clean-db.mjs <输出路径> <管理员用户名> <管理员密码>');
  process.exit(1);
}

const seed = createCleanSeed({ adminUsername: username, adminPassword: password });
for (const user of seed.users) {
  if (user.password !== undefined) {
    if (user.password) {
      const salt = randomBytes(16).toString('hex');
      user.passwordHash = `scrypt$${salt}$${scryptSync(String(user.password), salt, 64).toString('hex')}`;
    }
    delete user.password;
  }
}

fs.mkdirSync(path.dirname(outPath), { recursive: true });
fs.writeFileSync(outPath, JSON.stringify(seed, null, 2));
console.log(`已生成干净数据: ${outPath}`);
