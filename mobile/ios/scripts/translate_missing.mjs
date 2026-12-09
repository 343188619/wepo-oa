import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const inputPath = path.join(root, 'scripts/i18n-data/i18n-missing.json');
const outputPath = path.join(root, 'scripts/i18n-data/i18n-extra.json');
const endpoint = 'https://api.lmuai.com/v1/chat/completions';
const apiKey = process.env.WEPO_LLM_API_KEY;
if (!apiKey) {
  console.error('缺少环境变量 WEPO_LLM_API_KEY；不要把密钥写入文件。');
  process.exit(2);
}
const entries = JSON.parse(fs.readFileSync(inputPath, 'utf8'));
const cache = fs.existsSync(outputPath) ? JSON.parse(fs.readFileSync(outputPath, 'utf8')) : {};
const pending = entries.map((item) => item.value).filter((value) => cache[value] === undefined);

function sleep(ms) { return new Promise((resolve) => setTimeout(resolve, ms)); }

async function translateBatch(values) {
  const response = await fetch(endpoint, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model: 'deepseek-v4.1-flash',
      temperature: 0.1,
      max_tokens: 12000,
      chat_template_kwargs: { enable_thinking: false },
      messages: [
        { role: 'system', content: '你是企业办公 App 的专业本地化翻译。把简体中文界面文案翻译成简洁、自然、一致的美式英语。保留 {{0}}、%lld、%@、%lf 等占位符、Markdown、URL、正则、品牌名 WEPO、文件扩展名和换行。不要翻译仅用于服务端枚举的中文（若不确定，仍给出直译）。只输出 JSON 对象，键为原文，值为英文；不要代码块。' },
        { role: 'user', content: JSON.stringify(values) }
      ]
    })
  });
  if (!response.ok) throw new Error(`LLM HTTP ${response.status}: ${(await response.text()).slice(0, 300)}`);
  const data = await response.json();
  const text = data?.choices?.[0]?.message?.content || '';
  const cleaned = text.replace(/^```(?:json)?\s*/i, '').replace(/\s*```$/, '');
  const start = cleaned.indexOf('{');
  const end = cleaned.lastIndexOf('}');
  if (start < 0 || end <= start) throw new Error('LLM 未返回 JSON 对象');
  return JSON.parse(cleaned.slice(start, end + 1));
}

for (let index = 0; index < pending.length; index += 24) {
  const batch = pending.slice(index, index + 24);
  let attempt = 0;
  for (;;) {
    try {
      const result = await translateBatch(batch);
      for (const value of batch) {
        if (typeof result[value] === 'string' && result[value].trim()) cache[value] = result[value].trim();
      }
      console.log(`TRANSLATED ${Math.min(index + batch.length, pending.length)}/${pending.length}`);
      break;
    } catch (error) {
      attempt += 1;
      if (attempt >= 3) {
        console.error('BATCH_FAILED', index, error.message);
        break;
      }
      await sleep(1500 * attempt);
    }
  }
  fs.writeFileSync(outputPath, JSON.stringify(cache, null, 2));
  await sleep(250);
}
fs.writeFileSync(outputPath, JSON.stringify(cache, null, 2));
console.log(`EXTRA_TRANSLATIONS=${Object.keys(cache).length}`);
