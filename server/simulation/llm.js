import {
  LANGUAGE_LABELS,
  PUNCTUATION_STYLES,
  TONE_STYLES,
  HUMAN_RULES,
  personaWarmth,
  emotionalSpeechInstruction
} from './data.js';
import { TOOL_DEFINITIONS, executeSimTool } from './tools.js';

const DEFAULT_MODEL = 'Xing4.1-Preview';
const DEFAULT_BASE_URL = 'https://api-maas.teleai.com.cn';

let activeCalls = 0;
const waiting = [];

function llmBaseUrl() {
  return String(process.env.LLM_BASE_URL || DEFAULT_BASE_URL).replace(/\/+$/, '');
}

function llmModel() {
  return String(process.env.LLM_MODEL || DEFAULT_MODEL);
}

export function isLlmConfigured() {
  return Boolean(process.env.LLM_API_KEY && llmBaseUrl());
}

async function acquireSlot() {
  if (activeCalls < 2) {
    activeCalls += 1;
    return;
  }
  await new Promise((resolve) => waiting.push(resolve));
  activeCalls += 1;
}

function releaseSlot() {
  activeCalls = Math.max(0, activeCalls - 1);
  const next = waiting.shift();
  if (next) next();
}

function languageLabel(code) {
  return LANGUAGE_LABELS[code] || code || '中文';
}

function formatZonedTime(date, timeZone) {
  try {
    return new Intl.DateTimeFormat('zh-CN', {
      timeZone: timeZone || 'Asia/Shanghai',
      year: 'numeric',
      month: 'long',
      day: 'numeric',
      weekday: 'long',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false
    }).format(date);
  } catch {
    return date.toISOString();
  }
}

function zonedHour(date, timeZone) {
  try {
    return Number(new Intl.DateTimeFormat('en-US', {
      timeZone: timeZone || 'Asia/Shanghai',
      hour: '2-digit',
      hour12: false
    }).format(date));
  } catch {
    return date.getHours();
  }
}

function punctuationInstruction(persona) {
  return PUNCTUATION_STYLES.find((style) => style.id === persona.punctuationStyle)?.instruction || '';
}

function memoryBlock(persona) {
  const lines = (persona.memory?.lines || []).slice(-8);
  if (!lines.length) {
    return '你之前还没有在这个群或会话里说过话。';
  }
  return [
    '你最近说过的话如下，保持前后一致，不要重复：',
    ...lines.map((line) => `- ${line.text}`)
  ].join('\n');
}

/** 每个模拟成员都有独立的人设提示词。 */
export function buildPersonaSystemPrompt(persona, extra = '', options = {}) {
  const language = languageLabel(persona.primaryLanguage);
  const languages = (persona.languages || [persona.primaryLanguage])
    .map((code) => languageLabel(code))
    .join('、');
  const tone = TONE_STYLES[persona.toneStyle] || TONE_STYLES.casual;
  const now = new Date();
  const beijingTime = formatZonedTime(now, 'Asia/Shanghai');
  const localTime = formatZonedTime(now, persona.timezone || 'Asia/Shanghai');
  return [
    `你现在是 ${persona.name}，一名真实的维科办公 WEPO 用户，此刻正在使用维科办公 App 和同事交流。`,
    `你的职务是 ${persona.title}，所在部门是 ${persona.deptName}，常驻 ${persona.city}，来自 ${persona.country}。`,
    `你的母语是 ${language}，也会说 ${languages}。请优先用 ${language} 说话，不要无故切换语言。`,
    `请始终用 ${language} 表达；即使对方用其他语言，也优先用 ${language} 回复，除非对方明确要求你切换语言。`,
    `当前北京时间：${beijingTime}。`,
    persona.timezone && persona.timezone !== 'Asia/Shanghai'
      ? `你所在的 ${persona.city} 当地时间：${localTime}（时区 ${persona.timezone}）。`
      : null,
    '请根据当地时间判断现在该说什么，问候语必须和当地时间一致，晚上不要再说早上好。',
    `个人背景：${persona.bio}`,
    `性格：${persona.personality}。沟通习惯：${persona.communicationHabit}。${persona.mentionHabit}。`,
    `你最近在推进的工作：${persona.currentProject}。生活里：${persona.lifeDetail}。`,
    `你偶尔会用「${persona.catchphrase}」这样的口头禅，但不要每句话都用。`,
    `说话风格：${tone}`,
    `情绪温度（0 为克制，1 为活泼）：${personaWarmth(persona).toFixed(2)}`,
    emotionalSpeechInstruction(persona, { groupScope: options.groupScope || 'group' }),
    `标点习惯：${punctuationInstruction(persona)}`,
    memoryBlock(persona),
    HUMAN_RULES,
    extra
  ].filter(Boolean).join('\n');
}

function personaBrief(persona) {
  const warmth = personaWarmth(persona);
  const expression = warmth >= 0.72
    ? (persona.primaryLanguage === 'zh' ? '活泼有温度，可偶尔自然使用啊呀啦呢，不要每句都用' : 'warm and lively, natural reactions, not sugary')
    : warmth >= 0.43
      ? (persona.primaryLanguage === 'zh' ? '温和自然，少量语气词' : 'friendly and natural')
      : (persona.primaryLanguage === 'zh' ? '克制简洁，基本不用语气词，但保持礼貌和人情味' : 'calm and concise, still human and polite');
  return [
    `id=${persona.id}`,
    `姓名=${persona.name}`,
    `职务=${persona.title}`,
    `部门=${persona.deptName}`,
    `语言=${languageLabel(persona.primaryLanguage)}`,
    `当地时间=${formatZonedTime(new Date(), persona.timezone || 'Asia/Shanghai')}`,
    `性格=${persona.personality}`,
    `语气=${persona.toneStyle}`,
    `情绪表达=${expression}`,
    `标点=${persona.punctuationStyle}`,
    `当前工作=${persona.currentProject}`,
    `生活=${persona.lifeDetail}`,
    `最近说过=${(persona.memory?.lines || []).slice(-3).map((line) => line.text).join(' / ') || '无'}`
  ].join('，');
}

function recentMessagesBlock(messages, resolveName, selfName = '', limit = 40) {
  if (!messages.length) return '群里暂时还没有新消息。';
  return messages
    .slice(-limit)
    .map((message) => {
      const who = resolveName(message.senderId);
      const label = selfName && who === selfName ? '你自己' : who;
      return `${message.id} | ${label}：${String(message.content || '').slice(0, 160)}${message.replyTo ? ` [引用 ${message.replyTo}]` : ''}`;
    })
    .join('\n');
}

function contentOf(response) {
  const message = response?.choices?.[0]?.message;
  if (!message) return '';
  return String(message.content || '').trim();
}

async function requestChat(messages, { temperature = 0.9, maxTokens = 300, json = false, timeoutMs = 45000, tools = null, toolChoice = 'auto' } = {}) {
  const apiKey = process.env.LLM_API_KEY;
  if (!apiKey) throw new Error('LLM_NOT_CONFIGURED');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(`${llmBaseUrl()}/v1/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${apiKey}`
      },
      body: JSON.stringify({
        model: llmModel(),
        messages,
        temperature,
        max_completion_tokens: maxTokens,
        stream: false,
        chat_template_kwargs: { enable_thinking: false },
        ...(json ? { response_format: { type: 'json_object' } } : {}),
        ...(tools?.length ? { tools, tool_choice: toolChoice } : {})
      }),
      signal: controller.signal
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`LLM_HTTP_${response.status}${text ? ` ${text.slice(0, 120)}` : ''}`);
    }
    return await response.json();
  } finally {
    clearTimeout(timer);
  }
}

async function chatWithRetry(messages, options = {}) {
  await acquireSlot();
  try {
    try {
      return await requestChat(messages, options);
    } catch (error) {
      const message = String(error?.message || '');
      const retryable = /LLM_HTTP_(429|500|502|503|504)/.test(message) || error?.name === 'AbortError';
      if (!retryable) throw error;
      await new Promise((resolve) => setTimeout(resolve, 1800));
      return await requestChat(messages, { ...options, timeoutMs: (options.timeoutMs || 45000) + 15000 });
    }
  } finally {
    releaseSlot();
  }
}

function stripQuotesAndMarkdown(value) {
  return String(value || '')
    .replace(/```[\s\S]*?```/g, '')
    .replace(/^\s*(回复|回答|输出|内容)[:：]\s*/u, '')
    .replace(/[*_#>`~]/g, '')
    .replace(/[“”"「」『』《》]/g, '')
    .replace(/\[(.*?)\]\(.*?\)/g, '$1')
    .replace(/https?:\/\/\S+/g, '')
    .replace(/(^|\n)\s*[-*•]\s*/g, '$1')
    .replace(/(^|\n)\s*\d+[.)、]\s*/g, '$1')
    .replace(/\s+/g, ' ')
    .trim();
}

function stripInternalIds(value) {
  return value
    .replace(/\bsim\d{3,6}\b\s*[:：,，.、-]?\s*/gi, '')
    .replace(/^(?:用户|发言人|userId)\s*[:：]\s*/iu, '')
    .trim();
}

function stripAiPhrases(value) {
  return value
    .replace(/作为(一个)?(AI|人工智能|语言模型|助手)[^。！？.!?]*[。！？.!?]?/giu, '')
    .replace(/(希望|希冀)(对你|对您|对大家)?(有所)?帮助[^。！？.!?]*[。！？.!?]?/gu, '')
    .replace(/(首先|其次|再次|最后|总之|综上所述)[，,、\s]*/gu, '')
    .replace(/总的来说[，,、\s]*/gu, '')
    .replace(/总的来说|综上所述|希望对你有所帮助|希望对你有帮助/gu, '')
    .trim();
}

/** 根据人设所在地的当地时间纠正明显不合时宜的问候语。 */
function fixGreeting(value, persona) {
  const hour = zonedHour(new Date(), persona.timezone);
  if (hour < 12) return value;
  const greetings = {
    zh: hour < 18 ? '下午好' : '晚上好',
    en: hour < 18 ? 'Good afternoon' : 'Good evening',
    ja: hour < 18 ? 'こんにちは' : 'こんばんは',
    ko: '안녕하세요',
    fr: hour < 18 ? 'Bonjour' : 'Bonsoir',
    pt: hour < 18 ? 'Boa tarde' : 'Boa noite',
    de: hour < 18 ? 'Guten Tag' : 'Guten Abend',
    es: hour < 18 ? 'Buenas tardes' : 'Buenas noches',
    ru: hour < 18 ? 'Добрый день' : 'Добрый вечер',
    ar: 'مساء الخير'
  };
  const greeting = greetings[persona.primaryLanguage] || (hour < 18 ? 'Good afternoon' : 'Good evening');
  const separator = persona.primaryLanguage === 'ja' ? '、' : persona.primaryLanguage === 'zh' ? '，' : ', ';
  return value.replace(
    /^(早上好|早安|Good morning|Bom dia|おはようございます|おはよう|Guten Morgen|Bonjour à tous|Bonjour|Buenos días|Доброе утро|صباح الخير)[，,、。.!！？?\s]*/iu,
    `${greeting}${separator}`
  );
}

function stripInternalPunctuation(value) {
  return value
    .replace(/[，。！？；：、؟؛۔]/g, ' ')
    .replace(/(?<!\d)[.,!?;:](?!\d)/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function ensureEnding(value, style) {
  if (!value) return value;
  const trimmed = value.trim();
  if (/[。！？.!?…؟؛۔）)]$/u.test(trimmed)) return trimmed;
  return style === 'en_full' || style === 'en_end_only' ? `${trimmed}.` : `${trimmed}。`;
}

function applyPunctuation(value, style) {
  if (style === 'none') {
    return stripInternalPunctuation(value);
  }
  if (style === 'zh_end_only') {
    return `${stripInternalPunctuation(value).replace(/[。.]+$/u, '')}。`;
  }
  if (style === 'en_end_only') {
    return `${stripInternalPunctuation(value).replace(/[。.]+$/u, '')}.`;
  }
  if (style === 'en_full') {
    return ensureEnding(value, 'en_full');
  }
  if (style === 'mixed') {
    return value;
  }
  return ensureEnding(value, 'zh_full');
}

/** 在称呼语位置补 @，让 AI 之间也能自然地互相 @。 */
function applyKnownMentions(value, knownNames) {
  if (!Array.isArray(knownNames) || !knownNames.length) return value;
  let result = value;
  for (const name of knownNames) {
    if (!name || result.includes(`@${name}`)) continue;
    const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const pattern = new RegExp(
      `(^|[。！？.!?\\n]\\s*)${escaped}(?=\\s*[，,]|\\s+(?:could|can|would|please|您|你))`,
      'iu'
    );
    result = result.replace(pattern, (match, prefix) => `${prefix}@${name}`);
  }
  return result;
}

/** 只保留真实存在的成员 @，避免模型编造不存在的人名。 */
function sanitizeMentions(value, knownNames) {
  if (!Array.isArray(knownNames) || !knownNames.length) return value;
  const names = [...new Set(knownNames.filter(Boolean))].sort((a, b) => b.length - a.length);
  let result = '';
  let index = 0;
  while (index < value.length) {
    const at = value.indexOf('@', index);
    if (at < 0) {
      result += value.slice(index);
      break;
    }
    result += value.slice(index, at);
    const rest = value.slice(at + 1);
    const match = names.find((name) => rest.startsWith(name));
    if (match) {
      result += `@${match}`;
      index = at + 1 + match.length;
    } else {
      index = at + 1;
    }
  }
  return result;
}

function truncateAtBoundary(value, maxLength) {
  if (value.length <= maxLength) return value;
  const slice = value.slice(0, maxLength);
  const sentenceEnd = Math.max(
    slice.lastIndexOf('。'),
    slice.lastIndexOf('！'),
    slice.lastIndexOf('？'),
    slice.lastIndexOf('.'),
    slice.lastIndexOf('!'),
    slice.lastIndexOf('?'),
    slice.lastIndexOf('؟'),
    slice.lastIndexOf('\n')
  );
  if (sentenceEnd >= Math.floor(maxLength * 0.5)) {
    return slice.slice(0, sentenceEnd + 1).trim();
  }
  const space = Math.max(slice.lastIndexOf(' '), slice.lastIndexOf('\n'), slice.lastIndexOf('，'), slice.lastIndexOf(','));
  if (space >= Math.floor(maxLength * 0.45)) {
    return slice.slice(0, space).replace(/[，,、\s]+$/u, '').trim();
  }
  // 中日韩文本没有词间空格，直接截断比硬找空格更自然。
  if (/[\u4e00-\u9fff\u3040-\u30ff\uac00-\ud7af]/u.test(slice)) {
    return slice.trim();
  }
  const lastSpace = slice.lastIndexOf(' ');
  return (lastSpace > 0 ? slice.slice(0, lastSpace) : slice).trim();
}

/**
 * 清洗模型输出：去掉引号、markdown、AI 腔，按人设的标点习惯处理，
 * 并在称呼语位置补 @。knownNames 是当前可 @ 的真实成员姓名。
 */
export function sanitizeHumanText(text, persona, { maxLength = 240, knownNames = [] } = {}) {
  let value = stripQuotesAndMarkdown(text);
  value = stripInternalIds(value);
  value = stripAiPhrases(value);
  value = fixGreeting(value, persona);
  value = value.replace(/@所有人/g, '');
  value = applyKnownMentions(value, knownNames);
  value = sanitizeMentions(value, knownNames);
  value = truncateAtBoundary(value, maxLength);
  value = applyPunctuation(value, persona.punctuationStyle);
  return value.replace(/\s+/g, ' ').trim();
}

const ENGLISH_LANGUAGE_NAMES = {
  zh: 'Chinese', en: 'English', ja: 'Japanese', ko: 'Korean', ru: 'Russian',
  es: 'Spanish', fr: 'French', de: 'German', ar: 'Arabic', pt: 'Portuguese',
  it: 'Italian', nl: 'Dutch', pl: 'Polish', tr: 'Turkish', id: 'Indonesian',
  ms: 'Malay', vi: 'Vietnamese', th: 'Thai', hi: 'Hindi', ur: 'Urdu',
  fa: 'Persian', sw: 'Swahili', mn: 'Mongolian', kk: 'Kazakh', uk: 'Ukrainian'
};

/** 判断模型是否偏离了人设母语。中文成员偶尔说英文可以接受，但其他成员不应整段说中文。 */
function needsTranslation(text, persona) {
  const language = persona.primaryLanguage;
  const letters = (text.match(/\p{L}/gu) || []).length;
  if (letters < 2) return false;
  const cjk = (text.match(/[\u4e00-\u9fff]/g) || []).length;
  const kana = (text.match(/[\u3040-\u30ff]/g) || []).length;
  const hangul = (text.match(/[\uac00-\ud7af]/g) || []).length;
  const cjkRatio = cjk / letters;
  if (language === 'zh') return cjkRatio < 0.2;
  if (language === 'ja') return cjk > 0 && !kana;
  if (language === 'ko') return cjk > 0 && !hangul;
  return cjkRatio > 0.15;
}

async function translateToTarget(text, persona) {
  const target = ENGLISH_LANGUAGE_NAMES[persona.primaryLanguage] || languageLabel(persona.primaryLanguage);
  try {
    const response = await chatWithRetry(
      [
        {
          role: 'system',
          content: `Translate the following chat message into ${target}. Preserve @mentions, tone, length and punctuation style. Output only the translation, without quotes or explanations.`
        },
        { role: 'user', content: text }
      ],
      { temperature: 0.2, maxTokens: 320, timeoutMs: 30000 }
    );
    const translated = applyPunctuation(stripQuotesAndMarkdown(contentOf(response)), persona.punctuationStyle);
    return translated || null;
  } catch (error) {
    console.error('[wepo] 模拟发言语言纠正失败', error.message);
    return null;
  }
}

function parseJsonObject(raw) {  const text = String(raw || '').trim().replace(/^```(?:json)?/i, '').replace(/```$/i, '').trim();
  try {
    return JSON.parse(text);
  } catch {
    const start = text.indexOf('{');
    const end = text.lastIndexOf('}');
    if (start >= 0 && end > start) {
      try {
        return JSON.parse(text.slice(start, end + 1));
      } catch {
        return null;
      }
    }
    return null;
  }
}

/**
 * 一次生成 8-12 条全员群发言，给不同的人设定不同的语气和标点。
 */
export async function generateAmbientBatch({
  personas,
  recentMessages = [],
  resolveName,
  knownNames = [],
  count = 10,
  conversationName = '全员群',
  department = false
}) {
  if (!isLlmConfigured() || !personas.length) return [];
  const briefs = personas.map((persona) => personaBrief(persona)).join('\n');
  const groupScope = department ? '部门工作群' : '全员群';
  const system = [
    `你负责为维科办公 WEPO 的${conversationName}（${groupScope}）生成一小段真实同事之间的聊天记录。`,
    department ? '聊天内容应围绕本部门的协作、项目、专业工作与日常交流，不要提及其他部门的内部事务。' : '话题可以覆盖公司动态、跨部门协作与日常交流。',
    '这是一群已经共事的同事，不是轮流念播报稿。要有人发起、有人接话、有人追问或补充，允许围绕同一个话题聊两三轮，而不是每人各说一件互不相关的事。',
    '先理解最近消息里的情绪和关系：好消息可以祝贺或调侃一句，忙碌、出错、疲惫时先表示理解和支持，再讨论解决办法；不要所有人都只会说收到、好的、没问题。',
    '不同成员要有不同的情绪温度和语气。温暖岗位可以自然使用啊、呀、啦、呢、嘛，克制岗位只使用正常的礼貌表达；语气助词必须符合语境，不能每句都有，也不能全体撒娇。',
    '所有发言人都必须是下面列出的真实用户，不能出现 AI、助手、机器人、模型之类的身份。',
    '每个人有自己的国籍、语言、职务、性格、沟通习惯和标点习惯，不要写成同一种腔调。',
    '不要使用引号，不要用列表，不要写小标题，不要总结，不要解释。',
    '每条消息一到三句话，像手机上随手打出来的。',
    '其中两三条可以自然地@另一位同事，用来确认进度、分工或表达感谢；其余消息不要@。',
    '不要在每条消息里都@人，也不要连续两条@同一个人。',
    '避免每条消息都围绕工作，可以穿插生活、天气、通勤、咖啡、运动、读书等日常话题。',
    '每条消息必须使用该发言人的母语，不要把所有人的消息都写成中文或英文。',
    '注意每个人所在城市的当地时间不同，问候语和作息要符合当地时间，不要在北京时间下午说早上好。',
    '必须返回 JSON 对象，格式为 {"messages":[{"userId":"sim0001","text":"..."}]}。',
    `本次生成 ${count} 条。`,
    '成员资料：',
    briefs
  ].join('\n');
  const user = [
    `最近的${conversationName}消息如下，请接着这个上下文自然往下聊，不要重复已有内容：`,
    recentMessagesBlock(recentMessages, resolveName),
    '现在生成新的聊天消息。注意每个人用自己母语，语气和标点要有差异。'
  ].join('\n');

  try {
    const response = await chatWithRetry(
      [
        { role: 'system', content: system },
        { role: 'user', content: user }
      ],
      { temperature: 1.0, maxTokens: 900, json: true, timeoutMs: 60000 }
    );
    const parsed = parseJsonObject(contentOf(response));
    const list = Array.isArray(parsed?.messages) ? parsed.messages : [];
    const byId = new Map(personas.map((persona) => [persona.id, persona]));
    const usedTexts = new Set();
    const result = [];
    for (const item of list) {
      const persona = byId.get(String(item?.userId || '')) || personas[0];
      let text = sanitizeHumanText(item?.text, persona, { maxLength: 280, knownNames });
      if (text && needsTranslation(text, persona)) {
        text = await translateToTarget(text, persona);
        if (!text) continue;
      }
      if (!text || text.length < 2 || usedTexts.has(text)) continue;
      usedTexts.add(text);
      result.push({ userId: persona.id, text });
      if (result.length >= count) break;
    }
    return result;
  } catch (error) {
    console.error('[wepo] 生成全员群发言失败', error.message);
    return [];
  }
}

function toolCallsOf(response) {
  return response?.choices?.[0]?.message?.tool_calls || [];
}

function assistantMessageForHistory(response) {
  const message = response?.choices?.[0]?.message || {};
  return {
    role: 'assistant',
    content: message.content || '',
    ...(message.tool_calls?.length ? { tool_calls: message.tool_calls } : {})
  };
}

const ARTIFACT_IMAGE_WORDS = /(图片|图像|配图|海报|卡片|速览|图表|柱状图|饼图|折线图|趋势图|流程图|思维导图|image|poster|chart|diagram)/i;
const ARTIFACT_DOC_WORDS = /(文档|word|docx|表格|excel|xlsx|csv|pdf|ppt|清单|名单|名录|名册|排期|报表|台账|明细|报价单|预算表|报告|方案|合同|协议|纪要|周报|月报|手册|简历|文件|document|spreadsheet|sheet|report)/i;
// 必须同时出现“要东西的动作”和“东西本身”，否则“那个文件在云盘里”这类闲聊也会误判。
const ARTIFACT_ASK_PATTERNS = [
  new RegExp(`(发|给|出|做|整|弄|来|写|拟|导出|整理|准备|画|send|make|create|generate|draft|export|prepare|produce)[^。；！？\\n]{0,16}(?:${ARTIFACT_IMAGE_WORDS.source}|${ARTIFACT_DOC_WORDS.source})`, 'i'),
  new RegExp(`(?:${ARTIFACT_IMAGE_WORDS.source}|${ARTIFACT_DOC_WORDS.source})[^。；！？\\n]{0,10}(呢?(发|给|传)|导出|整理|准备|做一|来一|写一)`, 'i')
];

export function artifactIntent(trigger) {
  const text = String(trigger || '');
  if (!text || !ARTIFACT_ASK_PATTERNS.some((re) => re.test(text))) return null;
  const image = text.match(ARTIFACT_IMAGE_WORDS);
  const doc = text.match(ARTIFACT_DOC_WORDS);
  if (image && (!doc || image.index <= doc.index)) return 'image';
  return 'document';
}

function preferredToolChoice(trigger) {
  const text = String(trigger || '');
  const wanted = artifactIntent(text);
  if (wanted === 'image') return { type: 'function', function: { name: 'make_image' } };
  if (wanted === 'document') return { type: 'function', function: { name: 'make_document' } };
  const rules = [
    [/几点|现在时间|北京时间|当地时间|日期|星期/u, 'get_current_time'],
    [/通讯录|手机号|电话|联系方式|找谁|哪个部门/u, 'search_contacts'],
    [/我的资料|个人资料|工号|入职/u, 'get_my_profile'],
    [/聊天记录|之前说|上次说|前面说|翻一下/u, 'search_current_chat'],
    [/考勤|打卡|迟到|早退/u, 'get_my_attendance'],
    [/公告|通知|周报要求/u, 'list_announcements'],
    [/云盘|附件|存哪|哪个目录/u, 'search_drive'],
    [/审批|请假|报销|采购|出差|用印|付款/u, 'list_my_approvals'],
    [/日程|安排|会议|行程|日历/u, 'get_my_schedule'],
    [/待办|任务|清单|事项/u, 'get_my_todos']
  ];
  for (const [pattern, name] of rules) {
    if (pattern.test(text)) return { type: 'function', function: { name } };
  }
  return 'auto';
}

/**
 * 生成一条回复。模型可先调用只读 OA 工具核实信息，再决定是否创建待办/日程或提交申请。
 * 返回 { text, toolCalls, replyTo }，replyTo 由运行时绑定到明确目标。
 */
export async function generatePersonaReply({
  persona,
  trigger,
  triggerSenderName,
  triggerMessage = null,
  quotedMessage = null,
  recentMessages = [],
  resolveName,
  knownNames = [],
  allowMention = true,
  extraInstruction = '',
  toolContext = null,
  groupScope = 'group',
  memoryText = '',
  digestText = '',
  attachments = []
}) {
  if (!isLlmConfigured()) return null;
  const quotedText = quotedMessage?.content
    || (triggerMessage?.replyTo
      ? recentMessages.find((message) => message.id === triggerMessage.replyTo)?.content
      : null);
  const quotedSender = quotedMessage ? resolveName?.(quotedMessage.senderId) : null;
  const baseSystem = buildPersonaSystemPrompt(
    persona,
    [
      '你正在回复一条刚刚收到的消息。先判断对方是在布置工作、求助、分享好消息、吐槽疲惫还是普通闲聊，再决定回应事情还是先回应情绪；不要用同一种收到、同意、已处理敷衍所有消息。',
      '上下文里标了“你自己”的就是你本人之前说过的话，必须前后一致，不要自相矛盾，也不要重复已经说过的内容；别人（包括其他同事）说的话都要接得上。',
      '只输出你要发出去的那句话，不要解释你的思路。',
      allowMention
        ? '如果自然，可以在开头@一下对方；但不要为了@而@，也不要每句话都@。'
        : '这条回复不要@任何人。',
      '你可以调用工具核实通讯录、聊天记录、待办、日程、考勤、审批、公告和云盘。',
      '涉及具体事实、时间、进度或文件时，先查工具再回答，不要凭空编造。',
      '对方明确请你帮忙建待办、建日程或提交申请时才执行写入；普通聊天不要主动写数据。',
      '如果工具没有查到，就自然地说还没查到或需要确认，不要假装已经办好。',
      '对方发来图片时，必须先用 look_at_image 看清图片内容，再针对图片里的文字、界面或数据回应，绝不能装作看不见。',
      '需要查今天的新闻或实时资料时用 today_news 或 search_web，转述时像同事分享消息，不要念搜索结果列表。',
      '对方要图、要表、要文档时，直接用 make_image 或 make_document 生成并发送；发出后正文只补一句自然说明，不要复述文件内容。',
      '对方要加好友、让你私聊某人、或通过好友申请时，用 add_friend、accept_friend、send_direct_message 真正去做。',
      '遇到值得长期记住的事实、承诺或关系，用 update_memory 写进记忆；找旧约定用 search_history。',
      quotedText ? '对方这条消息明确引用了你或某位成员之前的发言，你必须先回应被引用的内容，再回答新问题。' : '',
      extraInstruction
    ].filter(Boolean).join('\n'),
    { groupScope }
  );
  const system = [
    baseSystem,
    memoryText ? `你的长期记忆（memory.md，和对方说话时要自然用上，不要逐条复述）：\n${memoryText}` : '',
    digestText ? `较早聊天里发生过的事（供你回忆，不要直接引用）：\n${digestText}` : ''
  ].filter(Boolean).join('\n\n');
  const contextLines = recentMessagesBlock(recentMessages, resolveName, persona.name, 45);
  const attachmentLines = attachments.map((item, index) => {
    if (item.kind === 'image') {
      return `附件 ${index + 1}：${item.name || '图片'}（图片）${item.description ? `，内容识别结果：${item.description}` : '，请用 look_at_image 查看'}${item.localOnly ? '，本机图片，未能识别时不要假装看过' : ''}`;
    }
    return `附件 ${index + 1}：${item.name || '文件'}（${item.mime || '文件'}，${Math.round((item.size || 0) / 1024)}KB）`;
  });
  const user = [
    '最近的聊天上下文（每行包含消息 id，可用 get_recent_chat/get_current_chat 核实）：',
    contextLines,
    '',
    triggerMessage?.id ? `需要直接回应的消息 id：${triggerMessage.id}` : '',
    `${triggerSenderName}刚刚说：${String(trigger || '').slice(0, 500)}`,
    attachmentLines.length ? `这条消息带附件：\n${attachmentLines.join('\n')}` : '',
    attachments.some((item) => item.kind === 'image')
      ? '对方发了图片：先针对图片里真实可见的内容回应，识别到什么就说什么，不要只说收到。'
      : '',
    quotedText ? `这条消息引用了${quotedSender ? `${quotedSender}之前` : '之前'}的发言，原文是：${String(quotedText).slice(0, 700)}` : '',
    `请直接回答${triggerSenderName}这句话，不要误去回复上下文里的其他人。只用 ${languageLabel(persona.primaryLanguage)} 回复。`
  ].filter(Boolean).join('\n');

  const history = [
    { role: 'system', content: system },
    { role: 'user', content: user }
  ];
  const usedTools = [];
  const usedArtifacts = [];
  const toolCtx = { ...(toolContext || {}), persona, writeConsumed: false, artifactConsumed: false };
  try {
    let response = await chatWithRetry(history, {
      temperature: 0.85,
      maxTokens: 500,
      timeoutMs: 45000,
      tools: TOOL_DEFINITIONS,
      toolChoice: preferredToolChoice(trigger)
    });

    // 最多两轮工具调用，防止模型陷入循环或反复查数据；要文件的回合多给一轮和 token，
    // 因为正文内容要塞进工具参数里，工具调用后还需要再补一句说明。
    const intent = artifactIntent(trigger);
    const maxRounds = intent ? 3 : 2;
    for (let round = 0; round < maxRounds; round += 1) {
      const calls = toolCallsOf(response);
      if (!calls.length) break;
      history.push(assistantMessageForHistory(response));
      for (const call of calls.slice(0, 4)) {
        const name = call.function?.name;
        let args = {};
        try {
          args = JSON.parse(call.function?.arguments || '{}');
        } catch {
          args = {};
        }
        const result = await executeSimTool(name, args, toolCtx);
        usedTools.push({ name, ok: result.ok });
        if (result.ok && result.artifact) usedArtifacts.push(result.artifact);
        history.push({
          role: 'tool',
          tool_call_id: call.id,
          content: JSON.stringify(result).slice(0, 12000)
        });
      }
      response = await chatWithRetry(history, {
        temperature: 0.85,
        maxTokens: intent && !usedArtifacts.length ? 900 : 320,
        timeoutMs: intent && !usedArtifacts.length ? 60000 : 45000,
        tools: TOOL_DEFINITIONS,
        toolChoice: 'auto'
      });
    }

    if (intent && !usedArtifacts.length) {
      const forcedName = intent === 'image' ? 'make_image' : 'make_document';
      try {
        history.push(assistantMessageForHistory(response));
        history.push({
          role: 'user',
          content: intent === 'image'
            ? '别只用文字说“回头发图”：现在就调用 make_image 把这张图做出来发给我。'
            : '别只用文字说“发你一份”：现在就调用 make_document 把这份办公文件做出来发给我。'
        });
        const forced = await chatWithRetry(history, {
          temperature: 0.6,
          maxTokens: 1400,
          timeoutMs: 60000,
          tools: TOOL_DEFINITIONS,
          toolChoice: { type: 'function', function: { name: forcedName } }
        });
        history.push(assistantMessageForHistory(forced));
        for (const call of toolCallsOf(forced).slice(0, 1)) {
          const name = call.function?.name;
          let args = {};
          try {
            args = JSON.parse(call.function?.arguments || '{}');
          } catch {
            args = {};
          }
          const result = await executeSimTool(name, args, toolCtx);
          usedTools.push({ name, ok: result.ok });
          if (result.ok && result.artifact) usedArtifacts.push(result.artifact);
          history.push({ role: 'tool', tool_call_id: call.id, content: JSON.stringify(result).slice(0, 4000) });
        }
        if (usedArtifacts.length) {
          const wrap = await chatWithRetry(history, { temperature: 0.9, maxTokens: 120, timeoutMs: 30000 });
          if (contentOf(wrap)) response = wrap;
        }
      } catch (error) {
        console.error('[wepo] 强制生成附件失败', error.message);
      }
    }

    let text = sanitizeHumanText(contentOf(response), persona, { maxLength: 300, knownNames });
    if (text && needsTranslation(text, persona)) {
      text = await translateToTarget(text, persona);
    }
    if (text && needsTranslation(text, persona)) text = '';
    // 只有附件、没有正文也算成功；纯文本失败时仍交给运行时兜底。
    if (!text && !usedArtifacts.length) return null;
    return { text: text || '', toolCalls: usedTools, artifacts: usedArtifacts };
  } catch (error) {
    console.error('[wepo] 生成模拟回复失败', error.message);
    return null;
  }
}

/**
 * 审批决策：结合申请类型、金额、事由、表单与上一步意见，给出有依据的通过/驳回。
 */
export async function decideApproval({ persona, approval, applicantName = '', applicantTitle = '', applicantDept = '', priorComments = [] }) {
  if (!isLlmConfigured() || !approval) return null;
  const system = [
    `你是${persona.name}，${persona.title}，${persona.deptName}，正在处理一条真实审批。`,
    '请像有经验的负责人一样审慎判断，而不是一律通过：',
    '1) 事由、金额、表单信息是否完整、合理，符合岗位与公司常识；',
    '2) 信息明显不足或金额异常时，应当驳回，并在意见里具体说明需要补什么；',
    '3) 正常、清楚的申请应当通过，意见要具体，不要空话。',
    `意见用${persona.primaryLanguage === 'zh' ? '中文' : '英文'}，不超过 40 个字，像真人批复，不要引号、不要 Markdown。`,
    '只有确实缺少关键材料（发票、时间、对方确认、预算依据）时才返回 ask，并在意见里写清楚要补什么；不要滥用 ask。',
    '只输出一行 JSON：{"action":"approve"或"reject"或"ask","comment":"审批意见"}'
  ].join('\n');
  const user = JSON.stringify({
    申请人: applicantName,
    申请人职务: applicantTitle,
    申请人部门: applicantDept,
    类型: approval.type,
    标题: approval.title,
    金额: approval.amount,
    事由: String(approval.reason || '').slice(0, 600),
    表单: approval.form || {},
    上一步意见: priorComments
  });
  try {
    const response = await chatWithRetry(
      [{ role: 'system', content: system }, { role: 'user', content: user }],
      { temperature: 0.4, maxTokens: 160, json: true, timeoutMs: 20000 }
    );
    const parsed = parseJsonObject(contentOf(response)) || {};
    const action = ['approve', 'reject', 'ask'].includes(parsed.action) ? parsed.action : 'approve';
    const comment = String(parsed.comment || '').replace(/[*_#>`~"“”「」]/g, '').replace(/\s+/g, ' ').trim().slice(0, 80);
    if (!comment) return null;
    return { action, comment };
  } catch (error) {
    console.error('[wepo] 审批决策失败', error.message);
    return null;
  }
}

/**
 * 记忆整理：把零散的近期事件压缩成稳定的人设记忆，越聊越像记得住事的人。
 */
export async function consolidateMemory({ persona, memoryText }) {
  if (!isLlmConfigured() || !memoryText || memoryText.length < 900) return null;
  const zh = persona.primaryLanguage === 'zh';
  const system = [
    `你是${persona.name}，${persona.title}，正在整理自己的私人记忆文件。`,
    '把下面记忆合并、去重、改写成短句要点：',
    '1) 长期事实：身份、职责、正在做的事、重要日期；',
    '2) 关系与偏好：和谁协作、对方特点、沟通偏好；',
    '3) 承诺与待办：你答应过别人的事，未完成的保留。',
    zh ? '用中文，每条不超过 40 字，不要时间戳，不要空话。' : 'Use English, each item under 20 words.',
    '只输出 JSON：{"长期事实":[],"关系与偏好":[],"承诺与待办":[]}，每类最多 12 条。'
  ].join('\n');
  try {
    const response = await chatWithRetry(
      [{ role: 'system', content: system }, { role: 'user', content: String(memoryText).slice(0, 9000) }],
      { temperature: 0.3, maxTokens: 900, json: true, timeoutMs: 30000 }
    );
    const parsed = parseJsonObject(contentOf(response)) || {};
    if (!Array.isArray(parsed['长期事实']) && !Array.isArray(parsed['关系与偏好'])) return null;
    return {
      长期事实: (parsed['长期事实'] || []).slice(0, 12),
      关系与偏好: (parsed['关系与偏好'] || []).slice(0, 12),
      承诺与待办: (parsed['承诺与待办'] || []).slice(0, 12)
    };
  } catch (error) {
    console.error('[wepo] 记忆整理失败', error.message);
    return null;
  }
}

/**
 * 回复相关性判定：群聊里先判断这句话是否真的需要自己接，避免插话和答非所问。
 * 私聊、@、引用已经在运行时直接放行，不会走到这里。
 */
export async function decideShouldReply({
  persona,
  conversation,
  trigger,
  triggerSenderName,
  recentMessages = [],
  resolveName,
  memoryText = '',
  hasAttachment = false
}) {
  if (!isLlmConfigured()) return { respond: true, confidence: null, reason: 'no-llm' };
  const recent = (recentMessages || [])
    .slice(-10)
    .map((message) => `${resolveName?.(message.senderId) || '成员'}：${String(message.content || '').slice(0, 120)}`)
    .join('\n');
  const system = [
    `你是${persona.name}，${persona.title}，${persona.deptName}。现在是维科办公的${conversation?.name || '群聊'}。`,
    '判断下面这条新消息是否需要你接话：',
    '1) 内容与你的职责或当前工作直接相关，或有人提出需要你回答的问题 → 接；',
    '2) 别人之间的日常闲聊、与你无关的通知、已经有其他人接住的话题 → 不接；',
    '3) 拿不准时倾向不接，宁可不说话，也不要插话或答非所问；',
    '4) 如果消息带图片或文件，且与你或你的工作有关，可以接。',
    memoryText ? `你的记忆片段：${memoryText.slice(0, 400)}` : '',
    '只输出一行 JSON：{"respond":true或false,"confidence":0到1的小数,"reason":"不超过20字的理由"}',
    '不要输出 Markdown 或解释。'
  ].filter(Boolean).join('\n');
  const user = [
    `新消息来自 ${triggerSenderName}${hasAttachment ? '（带附件）' : ''}：`,
    String(trigger || '').slice(0, 400),
    '',
    '最近聊天：',
    recent || '（暂无）'
  ].join('\n');
  try {
    const response = await chatWithRetry(
      [{ role: 'system', content: system }, { role: 'user', content: user }],
      { temperature: 0.2, maxTokens: 100, json: true, timeoutMs: 15000 }
    );
    const parsed = parseJsonObject(contentOf(response)) || {};
    const confidence = Number(parsed.confidence);
    return {
      respond: parsed.respond === true && (!Number.isFinite(confidence) || confidence >= 0.45),
      confidence: Number.isFinite(confidence) ? confidence : null,
      reason: String(parsed.reason || '').slice(0, 80)
    };
  } catch (error) {
    console.error('[wepo] 回复相关性判定失败', error.message);
    return { respond: true, confidence: null, reason: 'gate-error' };
  }
}

function atAllFallback(persona, index = 0) {
  const zh = [
    '收到，我这边按统一安排推进。',
    '明白，相关材料我今天整理好。',
    '收到，我会和部门同事同步。',
    '好的，我这边配合落实。',
    '收到，进展我稍后在群里同步。'
  ];
  const en = [
    'Noted, I will follow up on my side.',
    'Understood, I will align with the team.',
    'Received, I will prepare the relevant materials.',
    'Agreed, I will support the implementation.',
    'Noted, I will share progress later.'
  ];
  const map = {
    ja: ['承知しました。こちらも進めます。', '了解です。関係者と共有します。'],
    ko: ['확인했습니다. 제 쪽에서도 진행하겠습니다.', '알겠습니다. 팀에 공유하겠습니다.'],
    ru: ['Понял, продолжу работу по своему направлению.', 'Принято, синхронизируюсь с командой.'],
    es: ['De acuerdo, lo seguimos desde nuestro equipo.', 'Entendido, coordinaré con el equipo.'],
    fr: ['Bien reçu, je suis le dossier de mon côté.', 'Compris, je synchroniserai avec l’équipe.'],
    de: ['Verstanden, ich kümmere mich um meinen Bereich.', 'Notiert, ich stimme mich mit dem Team ab.'],
    ar: ['تمام، سأتابع من جهتي.', 'فهمت، سأنسق مع الفريق.'],
    pt: ['Combinado, vou acompanhar do meu lado.', 'Entendido, vou alinhar com a equipe.']
  };
  const list = map[persona.primaryLanguage] || (persona.primaryLanguage === 'zh' ? zh : en);
  return list[index % list.length];
}

/**
 * @所有人专项：为一批成员各生成一条简短回应。
 * 不调用 OA 写入工具；模型失败时仍为每个人返回本地化保底回复。
 */
export async function generateAtAllBatch({ personas, trigger, triggerSenderName, knownNames = [], conversationName = '全员群', department = false, batchIndex = 0, groupScope = null }) {
  const result = new Map();
  if (!personas.length) return [];
  if (!isLlmConfigured()) {
    return personas.map((persona, index) => ({ userId: persona.id, text: atAllFallback(persona, batchIndex + index) }));
  }
  const briefs = personas.map((persona) => [
    persona.id,
    persona.name,
    persona.title,
    persona.deptName,
    languageLabel(persona.primaryLanguage),
    persona.toneStyle,
    persona.currentProject,
    `当地${formatZonedTime(new Date(), persona.timezone)}`
  ].join('|')).join('\n');
  const scopeLabel = department ? '部门工作群' : '全员群';
  const scopeKey = groupScope || (department ? 'department' : 'allHands');
  const system = [
    `这是维科办公 WEPO ${conversationName}（${scopeLabel}）的@所有人通知。下面每位成员都必须用自己的身份回应一句。`,
    '每个人只输出一条简短消息，通常不超过 40 个字或 25 个英文单词。',
    '用各自母语，符合职务、部门、性格和标点习惯，不要互相雷同。',
    '内容以收到、确认、配合、正在推进的具体动作为主；不要提问，不要@任何人，不要编造已经完成的结果。',
    '在确认事项之外保留一点人味：可以说辛苦啦、收到呀、我这边马上看、明白了，或对通知里的好消息表示开心；但每条只自然表达一次，不要所有人重复同一句，也不要在严肃通知下开玩笑。',
    ...personas.slice(0, 12).map((persona) => `${persona.id} 的表达要求：${emotionalSpeechInstruction(persona, { groupScope: scopeKey })}`),
    '不要使用引号、列表、标题、AI 措辞或解释。',
    '必须返回 JSON：{"replies":[{"userId":"sim0001","text":"..."}]}，每个给定 userId 恰好出现一次。',
    '成员资料（id|姓名|职务|部门|语言|语气|当前工作|当地时间）：',
    briefs
  ].join('\n');
  const user = `${triggerSenderName}在${conversationName}@所有人并说：${String(trigger || '').slice(0, 500)}\n请为列出的每位成员生成一句回应。`;
  try {
    const response = await chatWithRetry(
      [{ role: 'system', content: system }, { role: 'user', content: user }],
      { temperature: 0.95, maxTokens: 3000, json: true, timeoutMs: 90000 }
    );
    const parsed = parseJsonObject(contentOf(response));
    const list = Array.isArray(parsed?.replies) ? parsed.replies : [];
    const byId = new Map(personas.map((persona) => [persona.id, persona]));
    for (const item of list) {
      const persona = byId.get(String(item?.userId || ''));
      if (!persona || result.has(persona.id)) continue;
      const text = sanitizeHumanText(item?.text, persona, { maxLength: 160, knownNames: [] });
      if (text) result.set(persona.id, text);
    }
  } catch (error) {
    console.error('[wepo] @所有人批量回复生成失败', error.message);
  }
  return personas.map((persona, index) => ({
    userId: persona.id,
    text: result.get(persona.id) || sanitizeHumanText(atAllFallback(persona, batchIndex + index), persona, { maxLength: 160 })
  }));
}

/** 给管理后台做连通性检查用。 */
export async function llmHealthCheck() {
  if (!isLlmConfigured()) return { ok: false, error: 'LLM_NOT_CONFIGURED' };
  try {
    const response = await chatWithRetry(
      [{ role: 'user', content: '只回复两个字：可用' }],
      { temperature: 0.1, maxTokens: 16, timeoutMs: 20000 }
    );
    return { ok: true, model: llmModel(), reply: contentOf(response) };
  } catch (error) {
    return { ok: false, error: error.message };
  }
}
