import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const iosRoot = path.join(root, 'WEPO');
const stringsPath = path.join(iosRoot, 'Resources/en.lproj/Localizable.strings');
const table = fs.readFileSync(stringsPath, 'utf8');
const known = new Set();
for (const match of table.matchAll(/^"((?:\\.|[^"\\])*)"\s*=/gm)) {
  known.add(match[1].replace(/\\n/g, '\n').replace(/\\"/g, '"').replace(/\\\\/g, '\\'));
}

const files = [];
function walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full);
    else if (entry.name.endsWith('.swift') && entry.name !== 'I18nDictionary.swift') files.push(full);
  }
}
walk(iosRoot);

const missing = [];
for (const file of files) {
  const lines = fs.readFileSync(file, 'utf8').split('\n');
  lines.forEach((line, index) => {
    for (const match of line.matchAll(/ "((?:\\.|[^"\\])*[\u3400-\u9fff](?:\\.|[^"\\])*)"/g)) {
      const raw = match[1];
      if (raw.includes('\\(')) continue;
      const value = raw.replace(/\\n/g, '\n').replace(/\\"/g, '"').replace(/\\\\/g, '\\');
      if (known.has(value)) continue;
      // 仅作为数据写入服务端的枚举值不要求翻译；先全部列出供人工筛选。
      missing.push({ file: path.relative(root, file), line: index + 1, value });
    }
  });
}

const grouped = new Map();
for (const item of missing) {
  if (!grouped.has(item.value)) grouped.set(item.value, []);
  grouped.get(item.value).push(`${item.file}:${item.line}`);
}
const sorted = [...grouped.entries()].sort((a, b) => b[1].length - a[1].length);
const dataDir = path.join(root, 'scripts/i18n-data');
fs.mkdirSync(dataDir, { recursive: true });
fs.writeFileSync(path.join(dataDir, 'i18n-missing.json'), JSON.stringify(sorted.map(([value, locations]) => ({ value, locations })), null, 2));
console.log(`MISSING_LITERALS=${sorted.length} OCCURRENCES=${missing.length}`);
for (const [value, locations] of sorted.slice(0, 160)) {
  console.log(`${JSON.stringify(value)}  ${locations.slice(0, 3).join(', ')}`);
}
