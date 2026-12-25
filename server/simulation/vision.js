import { randomUUID } from 'node:crypto';

const CACHE = new Map();
const MAX_IMAGE_BYTES = 8 * 1024 * 1024;
let warned = new Map();

function targetFrom(prefix) {
  const base = String(process.env[`${prefix}_BASE_URL`] || (prefix === 'VISION' ? process.env.LLM_BASE_URL : '') || '').replace(/\/+$/, '');
  const key = process.env[`${prefix}_API_KEY`] || (prefix === 'VISION' ? process.env.LLM_API_KEY : '') || '';
  const model = process.env[`${prefix}_MODEL`] || '';
  if (!base || !key || !model) return null;
  return {
    label: prefix === 'VISION' ? '主视觉' : '备用视觉',
    provider: String(process.env[`${prefix}_PROVIDER`] || 'openai').toLowerCase(),
    base,
    key,
    model,
    path: process.env[`${prefix}_CHAT_PATH`] || '/v1/chat/completions',
    appId: process.env[`${prefix}_APP_ID`] || ''
  };
}

function visionTargets() {
  return [targetFrom('VISION'), targetFrom('VISION_FALLBACK')].filter(Boolean);
}

export function visionReady() {
  return visionTargets().length > 0;
}

export function visionProviders() {
  return visionTargets().map((target) => `${target.label}:${target.model}@${target.base.replace(/^https?:\/\//, '')}`);
}

function cacheKey(fileId, buffer) {
  return `${fileId || ''}:${buffer.length}:${buffer.subarray(0, 64).toString('base64').slice(0, 24)}`;
}

async function callVision(target, prompt, dataUrl, { maxTokens = 700, timeoutMs = 45000 }) {
  const content = [
    { type: 'text', text: prompt },
    { type: 'image_url', image_url: { url: dataUrl } }
  ];
  const body = {
    temperature: 0.2,
    max_tokens: Math.min(6000, Math.max(64, Number(maxTokens) || 700)),
    messages: [{ role: 'user', content }],
    chat_template_kwargs: { enable_thinking: false }
  };
  if (target.path.includes('telemm')) {
    body.traceId = randomUUID().replace(/-/g, '').toUpperCase();
    body.timestamp = Math.floor(Date.now() / 1000);
    body.model = 'TeleAI/TeleMM';
  } else {
    body.model = target.model;
  }
  const headers = {
    'Content-Type': 'application/json',
    Authorization: `Bearer ${target.key}`
  };
  if (target.appId) headers['X-APP-ID'] = target.appId;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(target.base + target.path, {
      method: 'POST',
      headers,
      body: JSON.stringify(body),
      signal: controller.signal
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`HTTP_${response.status} ${text.slice(0, 160)}`);
    }
    const data = await response.json();
    return String(data?.choices?.[0]?.message?.content || '').trim();
  } finally {
    clearTimeout(timer);
  }
}

/**
 * 读图。默认优先电信星辰多模态（Xing-VL2.0 / TeleMM），未开通或调用失败时自动回退到备用视觉模型，
 * 保证群里发的截图始终有人看得懂。
 */
export async function describeImage({ fileId = '', buffer, mime = 'image/png', name = '图片', timeoutMs = 45000 }) {
  if (!buffer || !buffer.length) return '';
  if (buffer.length > MAX_IMAGE_BYTES) return '';
  const key = cacheKey(fileId, buffer);
  const hit = CACHE.get(key);
  if (hit && Date.now() - hit.at < 30 * 60 * 1000) return hit.text;
  const targets = visionTargets();
  if (!targets.length) return '';
  const dataUrl = `data:${mime || 'image/png'};base64,${buffer.toString('base64')}`;
  const prompt = [
    '请仔细看这张图片，用中文给出可直接用于工作聊天的描述：',
    '1) 图中的文字尽量逐条识别（界面、聊天、表格、文档、票据都要读出来）；',
    '2) 画面里有什么人/物/场景，发生了什么；',
    '3) 如果是截图，说明是哪个应用或页面、关键数据与结论。',
    '只描述你真实看到的内容，不要猜测，不要评价，控制在 300 字以内。'
  ].join('\n');
  for (const target of targets) {
    try {
      const text = await callVision(target, prompt, dataUrl, { timeoutMs });
      if (text) {
        CACHE.set(key, { at: Date.now(), text });
        if (CACHE.size > 300) {
          const oldest = [...CACHE.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, 80);
          for (const [oldKey] of oldest) CACHE.delete(oldKey);
        }
        return text;
      }
    } catch (error) {
      const mark = `${target.label}:${String(error.message).slice(0, 40)}`;
      if (!warned.has(target.label) || Date.now() - warned.get(target.label) > 10 * 60 * 1000) {
        warned.set(target.label, Date.now());
        console.error('[wepo] 读图失败，尝试下一个视觉通道', name, mark);
      }
    }
  }
  return '';
}
