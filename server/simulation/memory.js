import fs from 'node:fs';
import path from 'node:path';

const SECTIONS = ['长期事实', '关系与偏好', '近期事件', '承诺与待办'];
const LIMITS = { 长期事实: 50, 关系与偏好: 40, 近期事件: 80, 承诺与待办: 30 };

function tsLabel(date = new Date()) {
  const parts = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', hour12: false
  }).formatToParts(date);
  const get = (type) => parts.find((part) => part.type === type)?.value || '';
  return `${get('year')}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}`;
}

function memoryDir(dataDir) {
  const dir = path.join(dataDir || 'data', 'ai-memory');
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

function fileOf(dataDir, personaId, scope = '') {
  const safeScope = String(scope || '').replace(/[^\w-]/g, '_').slice(0, 40);
  const name = `${String(personaId || 'unknown').replace(/[^\w-]/g, '_')}${safeScope ? `--${safeScope}` : ''}.md`;
  return path.join(memoryDir(dataDir), name);
}

function defaultBody(persona) {
  const name = persona?.name || '成员';
  return [
    `# ${name} 的记忆`,
    '',
    '## 长期事实',
    persona?.bio ? `- ${String(persona.bio).slice(0, 180)}` : '',
    persona?.currentProject ? `- 最近在推进：${String(persona.currentProject).slice(0, 120)}` : '',
    persona?.lifeDetail ? `- 生活：${String(persona.lifeDetail).slice(0, 120)}` : '',
    '',
    '## 关系与偏好',
    '',
    '## 近期事件',
    '',
    '## 承诺与待办',
    ''
  ].filter((line) => line !== '' || true).join('\n');
}

export function ensureMemory(dataDir, persona, scope = '') {
  const file = fileOf(dataDir, persona?.id, scope);
  if (!fs.existsSync(file)) {
    fs.writeFileSync(file, defaultBody(persona), 'utf8');
  }
  return file;
}

export function readMemory(dataDir, persona, scope = '') {
  try {
    return fs.readFileSync(ensureMemory(dataDir, persona, scope), 'utf8');
  } catch {
    return '';
  }
}

function parseSections(text) {
  const map = Object.fromEntries(SECTIONS.map((name) => [name, []]));
  let current = null;
  for (const raw of String(text || '').split(/\r?\n/)) {
    const line = raw.trim();
    const heading = line.match(/^##\s+(.+)$/u);
    if (heading) {
      current = SECTIONS.includes(heading[1].trim()) ? heading[1].trim() : null;
      continue;
    }
    if (current && line.startsWith('- ')) map[current].push(line);
  }
  return map;
}

function render(persona, sections) {
  const head = `# ${persona?.name || '成员'} 的记忆`;
  const blocks = [head, ''];
  for (const name of SECTIONS) {
    blocks.push(`## ${name}`);
    blocks.push(...sections[name]);
    blocks.push('');
  }
  return blocks.join('\n');
}

export function appendMemory(dataDir, persona, section, line, { limit = null, scope = '' } = {}) {
  const target = SECTIONS.includes(section) ? section : '近期事件';
  const clean = String(line || '').replace(/\s+/g, ' ').trim().slice(0, 220);
  if (!clean) return false;
  const text = readMemory(dataDir, persona, scope);
  const sections = parseSections(text);
  const entry = `- ${tsLabel()} ${clean}`;
  if (sections[target].some((item) => item.replace(/^- \S+ \S+ /, '') === clean)) return false;
  sections[target].push(entry);
  const cap = limit || LIMITS[target] || 60;
  if (sections[target].length > cap) sections[target] = sections[target].slice(-cap);
  const file = fileOf(dataDir, persona?.id, scope);
  const tmp = `${file}.tmp`;
  fs.writeFileSync(tmp, render(persona, sections), 'utf8');
  fs.renameSync(tmp, file);
  return true;
}

function bigrams(text) {
  const value = String(text || '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');
  const set = new Set();
  for (let i = 0; i < value.length - 1; i += 1) set.add(value.slice(i, i + 2));
  return set;
}

export function memoryExcerpt(dataDir, persona, { keywords = '', limit = 22, maxChars = 2200, scope = '' } = {}) {
  const sections = parseSections(readMemory(dataDir, persona, scope));
  const query = bigrams(keywords);
  const weights = { 长期事实: 3, 关系与偏好: 3.5, 承诺与待办: 2.5, 近期事件: 1 };
  const scored = [];
  for (const name of SECTIONS) {
    sections[name].forEach((line, index) => {
      const grams = bigrams(line);
      let overlap = 0;
      for (const gram of grams) if (query.has(gram)) overlap += 1;
      const recency = index / Math.max(1, sections[name].length);
      scored.push({ name, line, score: overlap * 2 + weights[name] + recency });
    });
  }
  scored.sort((a, b) => b.score - a.score);
  const picked = [];
  let chars = 0;
  for (const item of scored) {
    if (picked.length >= limit) break;
    if (chars + item.line.length > maxChars) continue;
    picked.push(item);
    chars += item.line.length;
  }
  const grouped = Object.fromEntries(SECTIONS.map((name) => [name, []]));
  for (const item of picked) grouped[item.name].push(item.line);
  const lines = [];
  for (const name of SECTIONS) {
    if (!grouped[name].length) continue;
    lines.push(`【${name}】`);
    lines.push(...grouped[name]);
  }
  return lines.join('\n');
}

export function rememberPersonaFact(dataDir, persona, fact) {
  return appendMemory(dataDir, persona, '长期事实', fact);
}

/** 全局记忆 + 当前会话（或私聊对象）专属记忆，分层喂给模型，避免把对 A 说的话用在对 B 身上。 */
export function layeredMemory(dataDir, persona, { keywords = '', scope = '', globalLimit = 14, scopeLimit = 20, maxChars = 2600 } = {}) {
  const parts = [];
  const global = memoryExcerpt(dataDir, persona, { keywords, limit: globalLimit, maxChars: Math.round(maxChars * 0.45) });
  if (global) parts.push(`【本人全局记忆】\n${global}`);
  if (scope) {
    const scoped = memoryExcerpt(dataDir, persona, { keywords, limit: scopeLimit, maxChars: Math.round(maxChars * 0.55), scope });
    if (scoped) parts.push(`【这个会话/对方的专属记忆】\n${scoped}`);
  }
  return parts.join('\n\n');
}

/** 用压缩后的段落整体替换记忆内容，供定期“整理记忆”使用。 */
export function rewriteMemory(dataDir, persona, sections = {}, { preserveEvents = true, scope = '' } = {}) {
  const current = parseSections(readMemory(dataDir, persona, scope));
  const next = { ...current };
  for (const name of ['长期事实', '关系与偏好', '承诺与待办']) {
    if (Array.isArray(sections[name])) {
      next[name] = sections[name]
        .map((line) => String(line || '').replace(/\s+/g, ' ').trim())
        .filter(Boolean)
        .slice(0, LIMITS[name])
        .map((line) => (line.startsWith('- ') ? line : `- ${line}`));
    }
  }
  if (!preserveEvents) next['近期事件'] = [];
  const file = fileOf(dataDir, persona?.id, scope);
  const tmp = `${file}.tmp`;
  fs.writeFileSync(tmp, render(persona, next), 'utf8');
  fs.renameSync(tmp, file);
  return true;
}
