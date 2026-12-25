import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import zlib from 'node:zlib';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);
const CHROME = process.env.CHROME_BIN || 'google-chrome';

/* ------------------------------- ZIP 基础 ------------------------------- */

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let i = 0; i < 256; i += 1) {
    let c = i;
    for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[i] = c >>> 0;
  }
  return table;
})();

function crc32(buffer) {
  let crc = 0xffffffff;
  for (const byte of buffer) crc = CRC_TABLE[(crc ^ byte) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}

function createZip(entries) {
  const locals = [];
  const centrals = [];
  let offset = 0;
  for (const entry of entries) {
    const name = Buffer.from(entry.name, 'utf8');
    const raw = Buffer.isBuffer(entry.data) ? entry.data : Buffer.from(String(entry.data), 'utf8');
    const deflated = zlib.deflateRawSync(raw);
    const useDeflate = deflated.length < raw.length;
    const body = useDeflate ? deflated : raw;
    const method = useDeflate ? 8 : 0;
    const crc = crc32(raw);

    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(0x0800, 6);
    local.writeUInt16LE(method, 8);
    local.writeUInt16LE(0, 10);
    local.writeUInt16LE(0x21, 12);
    local.writeUInt32LE(crc, 14);
    local.writeUInt32LE(body.length, 18);
    local.writeUInt32LE(raw.length, 22);
    local.writeUInt16LE(name.length, 26);
    local.writeUInt16LE(0, 28);
    locals.push(local, name, body);

    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(20, 4);
    central.writeUInt16LE(20, 6);
    central.writeUInt16LE(0x0800, 8);
    central.writeUInt16LE(method, 10);
    central.writeUInt16LE(0, 12);
    central.writeUInt16LE(0x21, 14);
    central.writeUInt32LE(crc, 16);
    central.writeUInt32LE(body.length, 20);
    central.writeUInt32LE(raw.length, 24);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt16LE(0, 30);
    central.writeUInt16LE(0, 32);
    central.writeUInt16LE(0, 34);
    central.writeUInt16LE(0, 36);
    central.writeUInt32LE(0, 38);
    central.writeUInt32LE(offset, 42);
    centrals.push(central, name);

    offset += 30 + name.length + body.length;
  }
  const centralStart = offset;
  const centralBuf = Buffer.concat(centrals);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(0, 4);
  end.writeUInt16LE(0, 6);
  end.writeUInt16LE(entries.length, 8);
  end.writeUInt16LE(entries.length, 10);
  end.writeUInt32LE(centralBuf.length, 12);
  end.writeUInt32LE(centralStart, 16);
  end.writeUInt16LE(0, 20);
  return Buffer.concat([...locals, centralBuf, end]);
}

/* ------------------------------- 文本处理 ------------------------------- */

function escXml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function escHtml(value) {
  return escXml(value).replace(/\n/g, '<br>');
}

function normTitle(value, fallback = '未命名') {
  const text = String(value || '').replace(/[\\/:*?"<>|\[\]\r\n]+/g, ' ').trim().slice(0, 60);
  return text || fallback;
}

function normTextList(value, max = 24) {
  if (!Array.isArray(value)) return [];
  return value.map((item) => String(item == null ? '' : item).trim()).filter(Boolean).slice(0, max);
}

/* ------------------------------- DOCX ------------------------------- */

function docxParagraph(text, style = '') {
  const pPr = style ? `<w:pPr><w:pStyle w:val="${style}"/></w:pPr>` : '';
  return `<w:p>${pPr}<w:r><w:t xml:space="preserve">${escXml(text)}</w:t></w:r></w:p>`;
}

function docxTable(table) {
  const headers = normTextList(table?.headers, 8);
  const rows = Array.isArray(table?.rows) ? table.rows.slice(0, 60) : [];
  const colCount = Math.max(headers.length, ...rows.map((row) => (Array.isArray(row) ? row.length : 0)), 1);
  const cell = (text, header = false) => {
    const bold = header ? '<w:rPr><w:b/></w:rPr>' : '';
    return `<w:tc><w:p><w:r>${bold}<w:t xml:space="preserve">${escXml(text)}</w:t></w:r></w:p></w:tc>`;
  };
  const border = '<w:tblBorders><w:top w:val="single" w:sz="4" w:color="CCCCCC"/><w:left w:val="single" w:sz="4" w:color="CCCCCC"/><w:bottom w:val="single" w:sz="4" w:color="CCCCCC"/><w:right w:val="single" w:sz="4" w:color="CCCCCC"/><w:insideH w:val="single" w:sz="4" w:color="DDDDDD"/><w:insideV w:val="single" w:sz="4" w:color="DDDDDD"/></w:tblBorders>';
  const headerRow = headers.length
    ? `<w:tr>${Array.from({ length: colCount }, (_, i) => cell(headers[i] || '', true)).join('')}</w:tr>`
    : '';
  const bodyRows = rows.map((row) => `<w:tr>${Array.from({ length: colCount }, (_, i) => cell(Array.isArray(row) ? row[i] : '')).join('')}</w:tr>`).join('');
  return `<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/>${border}</w:tblPr>${headerRow}${bodyRows}</w:tbl>`;
}

export function buildDocx({ title = '文档', paragraphs = [], tables = [] }) {
  const body = [];
  body.push(docxParagraph(normTitle(title), 'Title'));
  for (const para of normTextList(paragraphs, 80)) body.push(docxParagraph(para));
  for (const table of (Array.isArray(tables) ? tables : []).slice(0, 6)) body.push(docxTable(table));
  body.push('<w:p/>');
  const documentXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>${body.join('')}<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr></w:body>
</w:document>`;
  const styles = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:eastAsia="Microsoft YaHei"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults>
<w:style w:type="paragraph" w:styleId="Normal"><w:name w:val="Normal"/><w:pPr><w:spacing w:after="120" w:line="320" w:lineRule="auto"/></w:pPr></w:style>
<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="40"/></w:rPr><w:pPr><w:spacing w:after="240"/></w:pPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="30"/></w:rPr></w:style>
</w:styles>`;
  const contentTypes = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>
</Types>`;
  const rels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
</Relationships>`;
  const docRels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>`;
  const now = new Date().toISOString();
  const core = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
<dc:title>${escXml(title)}</dc:title><dc:creator>WEPO</dc:creator><dcterms:created xsi:type="dcterms:W3CDTF">${now}</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">${now}</dcterms:modified>
</cp:coreProperties>`;
  const app = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>WEPO</Application></Properties>`;
  return createZip([
    { name: '[Content_Types].xml', data: contentTypes },
    { name: '_rels/.rels', data: rels },
    { name: 'word/document.xml', data: documentXml },
    { name: 'word/styles.xml', data: styles },
    { name: 'word/_rels/document.xml.rels', data: docRels },
    { name: 'docProps/core.xml', data: core },
    { name: 'docProps/app.xml', data: app }
  ]);
}

/* ------------------------------- XLSX ------------------------------- */

function colName(index) {
  let value = index + 1;
  let name = '';
  while (value > 0) {
    const mod = (value - 1) % 26;
    name = String.fromCharCode(65 + mod) + name;
    value = Math.floor((value - 1) / 26);
  }
  return name;
}

export function buildXlsx({ title = '表格', columns = [], rows = [] }) {
  const headers = normTextList(columns, 26);
  const body = (Array.isArray(rows) ? rows : []).slice(0, 2000);
  const width = Math.max(headers.length, ...body.map((row) => (Array.isArray(row) ? row.length : 0)), 1);
  const cellXml = (ref, value, header = false) => {
    const style = header ? ' s="1"' : '';
    if (typeof value === 'number' && Number.isFinite(value)) {
      return `<c r="${ref}"${style}><v>${value}</v></c>`;
    }
    const text = String(value == null ? '' : value);
    return `<c r="${ref}"${style} t="inlineStr"><is><t xml:space="preserve">${escXml(text)}</t></is></c>`;
  };
  const sheetRows = [];
  if (headers.length) {
    sheetRows.push(`<row r="1">${Array.from({ length: width }, (_, i) => cellXml(`${colName(i)}1`, headers[i] || '', true)).join('')}</row>`);
  }
  body.forEach((row, r) => {
    sheetRows.push(`<row r="${r + 2}">${Array.from({ length: width }, (_, i) => cellXml(`${colName(i)}${r + 2}`, Array.isArray(row) ? row[i] : '')).join('')}</row>`);
  });
  const cols = Array.from({ length: width }, (_, i) => `<col min="${i + 1}" max="${i + 1}" width="${i === 0 ? 22 : 18}" customWidth="1"/>`).join('');
  const sheet = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<cols>${cols}</cols><sheetData>${sheetRows.join('')}</sheetData>
</worksheet>`;
  const styles = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<fonts count="2"><font><sz val="11"/><name val="Microsoft YaHei"/></font><font><b/><sz val="11"/><name val="Microsoft YaHei"/></font></fonts>
<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE8F5EE"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs>
</styleSheet>`;
  const workbook = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="${escXml(normTitle(title, 'Sheet1').slice(0, 30))}" sheetId="1" r:id="rId1"/></sheets>
</workbook>`;
  const workbookRels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>`;
  const contentTypes = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>`;
  const rels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>`;
  return createZip([
    { name: '[Content_Types].xml', data: contentTypes },
    { name: '_rels/.rels', data: rels },
    { name: 'xl/workbook.xml', data: workbook },
    { name: 'xl/_rels/workbook.xml.rels', data: workbookRels },
    { name: 'xl/worksheets/sheet1.xml', data: sheet },
    { name: 'xl/styles.xml', data: styles }
  ]);
}

/* ------------------------------- HTML 渲染 ------------------------------- */

function baseCss(theme = 'dark') {
  const dark = theme !== 'light';
  const bg = dark
    ? 'radial-gradient(1200px 720px at 12% -10%, rgba(125,247,163,.20), transparent 55%), radial-gradient(900px 600px at 95% 110%, rgba(90,167,255,.18), transparent 60%), linear-gradient(160deg,#0b0f14,#121a22 60%,#0a0d11)'
    : 'linear-gradient(160deg,#f7f9fb,#eef3f7)';
  const fg = dark ? '#f2f7f4' : '#111820';
  const mut = dark ? 'rgba(226,238,232,.68)' : 'rgba(24,36,44,.62)';
  const line = dark ? 'rgba(255,255,255,.10)' : 'rgba(0,0,0,.08)';
  const card = dark ? 'rgba(255,255,255,.045)' : 'rgba(255,255,255,.72)';
  return `*{box-sizing:border-box}html,body{margin:0;padding:0;background:${bg};color:${fg};
font-family:"Noto Sans CJK SC","Microsoft YaHei","PingFang SC",sans-serif;-webkit-font-smoothing:antialiased}
.wrap{padding:64px 72px}.card{border:1px solid ${line};background:${card};border-radius:28px;padding:44px 48px;
box-shadow:0 30px 80px rgba(0,0,0,.35)}.kicker{font-size:18px;letter-spacing:.32em;color:#7DF7A3;font-weight:800;text-transform:uppercase}
h1{font-size:56px;line-height:1.12;margin:18px 0 10px;letter-spacing:-.02em}h2{font-size:26px;margin:0 0 18px;color:${mut};font-weight:600}
.line{display:flex;gap:18px;align-items:flex-start;padding:16px 0;border-top:1px solid ${line};font-size:26px;line-height:1.5}
.line b{color:#7DF7A3}.dot{width:12px;height:12px;border-radius:50%;background:#7DF7A3;margin-top:12px;flex:none;box-shadow:0 0 18px rgba(125,247,163,.8)}
.foot{margin-top:26px;font-size:18px;color:${mut}.bar{height:26px;border-radius:13px;background:linear-gradient(90deg,#7DF7A3,#5AA7FF);box-shadow:0 0 24px rgba(125,247,163,.25)}
.row{display:grid;grid-template-columns:240px 1fr 130px;gap:22px;align-items:center;margin:18px 0;font-size:24px}
.row .lab{text-align:right;color:${mut}}.row .val{font-variant-numeric:tabular-nums;text-align:right;font-weight:700}`;
}

function cardHtml({ title, subtitle = '', lines = [], footer = '', theme = 'dark' }) {
  const items = normTextList(lines, 12).map((line) => `<div class="line"><div class="dot"></div><div>${escHtml(line)}</div></div>`).join('');
  return `<!doctype html><html><head><meta charset="utf-8"><style>${baseCss(theme)}</style></head>
<body><div class="wrap"><div class="card"><div class="kicker">WEPO · 维科办公</div>
<h1>${escHtml(title || '工作速览')}</h1>${subtitle ? `<h2>${escHtml(subtitle)}</h2>` : ''}
${items}<div class="foot">${escHtml(footer || new Date().toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai' }))}</div>
</div></div></body></html>`;
}

function chartHtml({ title, subtitle = '', labels = [], values = [], unit = '', theme = 'dark' }) {
  const labs = normTextList(labels, 10);
  const nums = (Array.isArray(values) ? values : []).slice(0, 10).map((v) => Number(v) || 0);
  const max = Math.max(1, ...nums);
  const rows = labs.map((label, i) => {
    const value = nums[i] || 0;
    const width = Math.max(2, Math.round((value / max) * 100));
    return `<div class="row"><div class="lab">${escHtml(label)}</div><div><div class="bar" style="width:${width}%"></div></div><div class="val">${value}${escHtml(unit)}</div></div>`;
  }).join('');
  return `<!doctype html><html><head><meta charset="utf-8"><style>${baseCss(theme)}</style></head>
<body><div class="wrap"><div class="card"><div class="kicker">WEPO · 数据图表</div>
<h1>${escHtml(title || '数据概览')}</h1>${subtitle ? `<h2>${escHtml(subtitle)}</h2>` : ''}${rows}
<div class="foot">数据来源：会话上下文 · ${escHtml(new Date().toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai' }))}</div>
</div></div></body></html>`;
}

function paperHtml({ title, paragraphs = [], tables = [] }) {
  const body = normTextList(paragraphs, 80).map((p) => `<p>${escHtml(p)}</p>`).join('');
  const table = (Array.isArray(tables) ? tables : []).slice(0, 6).map((t) => {
    const headers = normTextList(t?.headers, 8);
    const rows = Array.isArray(t?.rows) ? t.rows.slice(0, 60) : [];
    return `<table>${headers.length ? `<thead><tr>${headers.map((h) => `<th>${escHtml(h)}</th>`).join('')}</tr></thead>` : ''}
<tbody>${rows.map((row) => `<tr>${(Array.isArray(row) ? row : []).map((cell) => `<td>${escHtml(cell)}</td>`).join('')}</tr>`).join('')}</tbody></table>`;
  }).join('');
  return `<!doctype html><html><head><meta charset="utf-8"><style>
body{font-family:"Noto Sans CJK SC","Microsoft YaHei",sans-serif;color:#111;margin:0;padding:0;font-size:14px;line-height:1.8}
.page{padding:56px 62px}h1{font-size:26px;margin:0 0 18px}h2{font-size:18px;margin:18px 0 8px}
p{margin:8px 0;white-space:pre-wrap}table{width:100%;border-collapse:collapse;margin:12px 0;font-size:13px}
th,td{border:1px solid #bbb;padding:7px 9px;text-align:left}th{background:#f0f4f2}
.foot{color:#666;font-size:12px;margin-top:26px}</style></head>
<body><div class="page"><h1>${escHtml(title || '文档')}</h1>${body}${table}
<div class="foot">由维科办公 AI 同事生成 · ${escHtml(new Date().toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai' }))}</div>
</div></body></html>`;
}

async function chromeShot(html, { width, height, tmpDir }) {
  const dir = tmpDir || fs.mkdtempSync(path.join(os.tmpdir(), 'wepo-shot-'));
  fs.mkdirSync(dir, { recursive: true });
  const base = `wepo-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  const htmlPath = path.join(dir, `${base}.html`);
  const outPath = path.join(dir, `${base}.png`);
  fs.writeFileSync(htmlPath, html, 'utf8');
  try {
    await execFileAsync(CHROME, [
      '--headless=new', '--no-sandbox', '--disable-gpu', '--disable-dev-shm-usage', '--hide-scrollbars',
      `--window-size=${width},${height}`, `--screenshot=${outPath}`,
      `file://${htmlPath.replace(/\\/g, '/')}`
    ], { timeout: 45000, maxBuffer: 1024 * 1024 });
    const buffer = fs.readFileSync(outPath);
    if (!buffer.length) throw new Error('截图失败');
    return buffer;
  } finally {
    fs.rmSync(htmlPath, { force: true });
    fs.rmSync(outPath, { force: true });
  }
}

async function chromePdf(html, { tmpDir }) {
  const dir = tmpDir || fs.mkdtempSync(path.join(os.tmpdir(), 'wepo-pdf-'));
  fs.mkdirSync(dir, { recursive: true });
  const base = `wepo-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  const htmlPath = path.join(dir, `${base}.html`);
  const outPath = path.join(dir, `${base}.pdf`);
  fs.writeFileSync(htmlPath, html, 'utf8');
  try {
    await execFileAsync(CHROME, [
      '--headless=new', '--no-sandbox', '--disable-gpu', '--disable-dev-shm-usage', '--no-pdf-header-footer',
      `--print-to-pdf=${outPath}`, `file://${htmlPath.replace(/\\/g, '/')}`
    ], { timeout: 45000, maxBuffer: 1024 * 1024 });
    const buffer = fs.readFileSync(outPath);
    if (!buffer.length) throw new Error('PDF 生成失败');
    return buffer;
  } finally {
    fs.rmSync(htmlPath, { force: true });
    fs.rmSync(outPath, { force: true });
  }
}

function stamp() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}-${pad(d.getHours())}${pad(d.getMinutes())}`;
}

export function chromeReady() {
  return Boolean(CHROME);
}

/**
 * 生成可发送的附件。图片走 HTML+Chrome 截图，办公文件走纯 JS 打包。
 * 返回 { buffer, name, mime, ext, messageType }
 */
export async function buildArtifact(spec = {}, { tmpDir } = {}) {
  const kind = String(spec.kind || 'card').toLowerCase();
  const title = normTitle(spec.title || '工作文件');
  const fileName = `${title}-${stamp()}`;
  if (kind === 'card' || kind === 'image' || kind === 'poster') {
    const lines = normTextList(spec.lines, 12);
    const height = Math.min(2400, 620 + lines.length * 96);
    const buffer = await chromeShot(cardHtml({
      title: spec.title || '工作速览', subtitle: spec.subtitle, lines,
      footer: spec.footer, theme: spec.theme
    }), { width: 1080, height, tmpDir });
    return { buffer, name: `${fileName}.png`, mime: 'image/png', ext: 'png', messageType: 'image' };
  }
  if (kind === 'chart') {
    const labels = normTextList(spec.labels, 10);
    const buffer = await chromeShot(chartHtml({
      title: spec.title || '数据图表', subtitle: spec.subtitle,
      labels, values: spec.values, unit: spec.unit || '', theme: spec.theme
    }), { width: 1080, height: Math.max(620, 420 + labels.length * 78), tmpDir });
    return { buffer, name: `${fileName}.png`, mime: 'image/png', ext: 'png', messageType: 'image' };
  }
  if (kind === 'docx') {
    return {
      buffer: buildDocx({ title, paragraphs: spec.paragraphs, tables: spec.tables }),
      name: `${fileName}.docx`,
      mime: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
      ext: 'docx', messageType: 'file'
    };
  }
  if (kind === 'xlsx') {
    return {
      buffer: buildXlsx({ title, columns: spec.columns, rows: spec.rows }),
      name: `${fileName}.xlsx`,
      mime: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      ext: 'xlsx', messageType: 'file'
    };
  }
  if (kind === 'pdf') {
    const buffer = await chromePdf(paperHtml({ title, paragraphs: spec.paragraphs, tables: spec.tables }), { tmpDir });
    return { buffer, name: `${fileName}.pdf`, mime: 'application/pdf', ext: 'pdf', messageType: 'file' };
  }
  if (kind === 'md' || kind === 'markdown') {
    const paragraphs = normTextList(spec.paragraphs, 80);
    const body = [`# ${title}`, '', ...paragraphs].join('\n');
    return { buffer: Buffer.from(body, 'utf8'), name: `${fileName}.md`, mime: 'text/markdown', ext: 'md', messageType: 'file' };
  }
  if (kind === 'csv') {
    const rows = Array.isArray(spec.rows) ? spec.rows : [];
    const csv = rows.map((row) => (Array.isArray(row) ? row : [row])
      .map((cell) => `"${String(cell == null ? '' : cell).replace(/"/g, '""')}"`).join(',')).join('\n');
    return { buffer: Buffer.from('\uFEFF' + csv, 'utf8'), name: `${fileName}.csv`, mime: 'text/csv', ext: 'csv', messageType: 'file' };
  }
  const paragraphs = normTextList(spec.paragraphs, 80);
  const text = [`${title}`, '', ...paragraphs].join('\n');
  return { buffer: Buffer.from(text, 'utf8'), name: `${fileName}.txt`, mime: 'text/plain', ext: 'txt', messageType: 'file' };
}
