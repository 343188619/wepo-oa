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

function recentMessagesBlock(messages, resolveName) {
  if (!messages.length) return '群里暂时还没有新消息。';
  return messages
    .slice(-16)
    .map((message) => `${message.id} | ${resolveName(message.senderId)}：${String(message.content || '').slice(0, 160)}${message.replyTo ? ` [引用 ${message.replyTo}]` : ''}`)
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

function preferredToolChoice(trigger) {
  const text = String(trigger || '');
  const rules = [
    [/几点|现在时间|北京时间|当地时间|日期|星期/u, 'get_current_time'],
    [/通讯录|手机号|电话|联系方式|找谁|哪个部门/u, 'search_contacts'],
    [/我的资料|个人资料|工号|入职/u, 'get_my_profile'],
    [/聊天记录|之前说|上次说|前面说|翻一下/u, 'search_current_chat'],
    [/考勤|打卡|迟到|早退/u, 'get_my_attendance'],
    [/公告|通知|周报要求/u, 'list_announcements'],
    [/云盘|文件|资料|文档|附件/u, 'search_drive'],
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
  groupScope = 'group'
}) {
  if (!isLlmConfigured()) return null;
  const quotedText = quotedMessage?.content
    || (triggerMessage?.replyTo
      ? recentMessages.find((message) => message.id === triggerMessage.replyTo)?.content
      : null);
  const quotedSender = quotedMessage ? resolveName?.(quotedMessage.senderId) : null;
  const system = buildPersonaSystemPrompt(
    persona,
    [
      '你正在回复一条刚刚收到的消息。先判断对方是在布置工作、求助、分享好消息、吐槽疲惫还是普通闲聊，再决定回应事情还是先回应情绪；不要用同一种收到、同意、已处理敷衍所有消息。',
      '只输出你要发出去的那句话，不要解释你的思路。',
      allowMention
        ? '如果自然，可以在开头@一下对方；但不要为了@而@，也不要每句话都@。'
        : '这条回复不要@任何人。',
      '你可以调用工具核实通讯录、聊天记录、待办、日程、考勤、审批、公告和云盘。',
      '涉及具体事实、时间、进度或文件时，先查工具再回答，不要凭空编造。',
      '对方明确请你帮忙建待办、建日程或提交申请时才执行写入；普通聊天不要主动写数据。',
      '如果工具没有查到，就自然地说还没查到或需要确认，不要假装已经办好。',
      quotedText ? '对方这条消息明确引用了你或某位成员之前的发言，你必须先回应被引用的内容，再回答新问题。' : '',
      extraInstruction
    ].filter(Boolean).join('\n'),
    { groupScope }
  );
  const contextLines = recentMessagesBlock(recentMessages, resolveName);
  const user = [
    '最近的聊天上下文（每行包含消息 id，可用 get_recent_chat/get_current_chat 核实）：',
    contextLines,
    '',
    triggerMessage?.id ? `需要直接回应的消息 id：${triggerMessage.id}` : '',
    `${triggerSenderName}刚刚说：${String(trigger || '').slice(0, 500)}`,
    quotedText ? `这条消息引用了${quotedSender ? `${quotedSender}之前` : '之前'}的发言，原文是：${String(quotedText).slice(0, 700)}` : '',
    `请直接回答${triggerSenderName}这句话，不要误去回复上下文里的其他人。只用 ${languageLabel(persona.primaryLanguage)} 回复。`
  ].filter(Boolean).join('\n');

  const history = [
    { role: 'system', content: system },
    { role: 'user', content: user }
  ];
  const usedTools = [];
  const toolCtx = { ...(toolContext || {}), persona, writeConsumed: false };
  try {
    let response = await chatWithRetry(history, {
      temperature: 0.85,
      maxTokens: 500,
      timeoutMs: 45000,
      tools: TOOL_DEFINITIONS,
      toolChoice: preferredToolChoice(trigger)
    });

    // 最多两轮工具调用，防止模型陷入循环或反复查数据。
    for (let round = 0; round < 2; round += 1) {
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
        history.push({
          role: 'tool',
          tool_call_id: call.id,
          content: JSON.stringify(result).slice(0, 12000)
        });
      }
      response = await chatWithRetry(history, {
        temperature: 0.85,
        maxTokens: 320,
        timeoutMs: 45000,
        tools: round === 0 ? TOOL_DEFINITIONS : null,
        toolChoice: 'auto'
      });
    }

    let text = sanitizeHumanText(contentOf(response), persona, { maxLength: 300, knownNames });
    if (text && needsTranslation(text, persona)) {
      text = await translateToTarget(text, persona);
    }
    // 翻译失败时返回 null，由运行时使用该成员母语的本地情绪回复兜底。
    if (!text || needsTranslation(text, persona)) return null;
    return { text, toolCalls: usedTools };
  } catch (error) {
    console.error('[wepo] 生成模拟回复失败', error.message);
    return null;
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
