import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const failures = [];
const swiftFiles = [];
function walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full);
    else if (entry.name.endsWith('.swift')) swiftFiles.push(full);
  }
}
walk(path.join(root, 'WEPO'));
walk(path.join(root, 'WEPOiOSTests'));

for (const file of swiftFiles) {
  const source = fs.readFileSync(file, 'utf8');
  // Basic delimiter scan that ignores strings and line comments.
  let depth = 0;
  let inString = false;
  let escaped = false;
  let lineComment = false;
  for (let i = 0; i < source.length; i++) {
    const ch = source[i], next = source[i + 1];
    if (lineComment) { if (ch === '\n') lineComment = false; continue; }
    if (!inString && ch === '/' && next === '/') { lineComment = true; i++; continue; }
    if (inString && escaped) { escaped = false; continue; }
    if (ch === '"') { inString = !inString; continue; }
    if (inString && ch === '\\') { escaped = true; continue; }
    if (inString) continue;
    if (ch === '{') depth++;
    if (ch === '}') { depth--; if (depth < 0) failures.push(`${file}: unexpected }`); }
  }
  if (depth !== 0) failures.push(`${file}: unbalanced braces depth=${depth}`);
  if (/sk-[A-Za-z0-9]{20,}/.test(source)) failures.push(`${file}: embedded API key`);
  if (source.includes('fatalError("not implemented")')) failures.push(`${file}: placeholder fatalError`);
}

// Bootstrap 的四个核心数组在模型中是非可选默认值；二次 `?` 会导致 Swift 编译错误。
const bootstrapModel = fs.readFileSync(path.join(root, 'WEPO/Core/Models/Models.swift'), 'utf8');
const requiredArrayFields = ['users', 'departments', 'conversations', 'messages'];
for (const field of requiredArrayFields) {
  const declaration = new RegExp(`var\\s+${field}\\s*:\\s*\\[[^\\]]+\\]\\s*=`);
  if (!declaration.test(bootstrapModel)) failures.push(`Bootstrap.${field} must remain a non-optional defaulted array`);
}
for (const file of swiftFiles) {
  const source = fs.readFileSync(file, 'utf8');
  for (const field of requiredArrayFields) {
    if (new RegExp(`bootstrap\\?\\.${field}\\?`).test(source) || new RegExp(`bootstrap\\.${field}\\?`).test(source)) {
      failures.push(`${file}: Bootstrap.${field} is non-optional; remove extra optional chaining`);
    }
  }
}

// 同一 target 内的 internal 顶层类型不能跨文件重名；private/fileprivate 为文件作用域，跳过。
const topLevelTypes = new Map();
for (const file of swiftFiles) {
  const source = fs.readFileSync(file, 'utf8');
  for (const match of source.matchAll(/^(?!\s*(?:private|fileprivate)\b)(?:public\s+|internal\s+)?(?:final\s+)?(?:struct|class|enum|actor|protocol)\s+([A-Za-z_]\w*)/gm)) {
    const name = match[1];
    if (!topLevelTypes.has(name)) topLevelTypes.set(name, []);
    topLevelTypes.get(name).push(path.relative(root, file));
  }
}
for (const [name, files] of topLevelTypes) {
  if (files.length > 1) failures.push(`duplicate top-level type ${name}: ${[...new Set(files)].join(', ')}`);
}

function walkJson(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (!['dist', '_tmp', '.git'].includes(entry.name)) walkJson(full);
    } else if (entry.name.endsWith('.json')) {
      try { JSON.parse(fs.readFileSync(full, 'utf8').replace(/^\uFEFF/, '')); }
      catch (error) { failures.push(`invalid JSON ${path.relative(root, full)}: ${error.message}`); }
    }
  }
}
walkJson(root);

const required = [
  'WEPO/App/WEPOApp.swift',
  'WEPO/Core/Network/API.swift',
  'WEPO/Core/Network/WebSocketClient.swift',
  'WEPO/Core/Storage/KeychainStore.swift',
  'WEPO/Core/Models/Models.swift',
  'WEPO/Core/I18n/I18nDictionary.swift',
  'WEPO/Features/Chat/ChatView.swift',
  'WEPO/Features/Chat/ConversationListView.swift',
  'WEPO/Features/Contacts/ContactsView.swift',
  'WEPO/Features/Profile/MeView.swift',
  'WEPO/Features/WebModules/ModuleWebView.swift',
  'WEPO/Resources/Info.plist',
  'project.yml'
];
for (const relative of required) if (!fs.existsSync(path.join(root, relative))) failures.push(`missing ${relative}`);

const matrix = JSON.parse(fs.readFileSync(path.join(root, 'docs/parity-matrix.json'), 'utf8'));
if (matrix.serverRouteCount !== 131) failures.push(`route baseline changed: ${matrix.serverRouteCount}`);
if (matrix.androidApiMethodCount !== 115) failures.push(`Android API baseline changed: ${matrix.androidApiMethodCount}`);

console.log(`SWIFT_FILES=${swiftFiles.length}`);
console.log(`I18N_BYTES=${fs.statSync(path.join(root, 'WEPO/Core/I18n/I18nDictionary.swift')).size}`);
console.log(`PARITY_ROUTES=${matrix.serverRouteCount} ANDROID_APIS=${matrix.androidApiMethodCount}`);
if (failures.length) {
  console.error(failures.join('\n'));
  process.exit(1);
}
console.log('STATIC_CHECK_PASS');
