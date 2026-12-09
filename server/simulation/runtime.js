import { randomUUID } from 'node:crypto';
import {
  SIM_ALL_HANDS_ID,
  SEED_LINES,
  APPROVAL_TEMPLATES,
  personaWarmth,
  personaInitiative
} from './data.js';
import {
  isLlmConfigured,
  generateAmbientBatch,
  generatePersonaReply,
  generateAtAllBatch
} from './llm.js';

const ACTIVE_START_HOUR = 8;
const ACTIVE_END_HOUR = 23;
const MAX_AI_REPLIES_PER_HOUR = Number(process.env.SIMULATION_MAX_REPLIES_PER_HOUR || 80);
const MAX_AMBIENT_CONVERSATIONS_PER_TICK = 2;

let runtime = null;

function chinaClock(date = new Date()) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Shanghai',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false
  }).formatToParts(date);
  const hour = Number(parts.find((part) => part.type === 'hour')?.value || 0);
  const minute = Number(parts.find((part) => part.type === 'minute')?.value || 0);
  return { hour, minute, minutes: hour * 60 + minute };
}

function withinActiveHours() {
  if (process.env.SIMULATION_FORCE === 'true') return true;
  const { minutes } = chinaClock();
  return minutes >= ACTIVE_START_HOUR * 60 && minutes <= ACTIVE_END_HOUR * 60 + 30;
}

function nextMorning() {
  const now = new Date();
  const { hour } = chinaClock(now);
  const target = new Date(now);
  const deltaHours = hour < ACTIVE_START_HOUR ? ACTIVE_START_HOUR - hour : 24 - hour + ACTIVE_START_HOUR;
  target.setTime(now.getTime() + deltaHours * 60 * 60 * 1000);
  target.setMinutes(10 + Math.floor(Math.random() * 25), 0, 0);
  return target;
}

function randomBetween(min, max) {
  return min + Math.random() * (max - min);
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

function shuffle(list) {
  const copy = [...list];
  for (let i = copy.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

export class SimulationRuntime {
  constructor(ctx) {
    this.ctx = ctx;
    this.data = ctx.data;
    this.store = ctx.store;
    this.enabled = process.env.SIMULATION_ENABLED === 'true' && process.env.NODE_ENV !== 'test';
    this.timer = null;
    this.ticking = false;
    this.batchBusy = false;
    this.atAllBusy = false;
    this.replyTimers = new Set();
    this.replyWindowStart = Date.now();
    this.replyWindowCount = 0;
    this.lastReplyAt = new Map();
    this.fallbackCursor = new Map();
  }

  state() {
    if (!this.data.simulation || typeof this.data.simulation !== 'object') {
      this.data.simulation = {};
    }
    const state = this.data.simulation;
    if (!state.personas || typeof state.personas !== 'object') state.personas = {};
    if (!Array.isArray(state.queue)) state.queue = [];
    if (!state.stats || typeof state.stats !== 'object') {
      state.stats = { ambient: 0, replies: 0, approvals: 0, toolCalls: 0 };
    }
    if (state.personaMigrationVersion !== 2 && state.personas && typeof state.personas === 'object') {
      let changed = false;
      for (const persona of Object.values(state.personas)) {
        if (!persona || typeof persona !== 'object') continue;
        if (!Number.isFinite(Number(persona.warmth))) {
          persona.warmth = personaWarmth(persona);
          changed = true;
        }
        if (persona.initiativeVersion !== 2) {
          persona.initiative = personaInitiative(persona);
          persona.initiativeVersion = 2;
          changed = true;
        }
      }
      state.personaMigrationVersion = 2;
      // 升级后尽快安排第一轮，避免继续等待旧版本留下的长间隔。
      state.nextBatchAt = new Date(Date.now() + 15_000).toISOString();
      if (changed) this.store.persist();
    }
    return state;
  }

  personas() {
    return this.state().personas;
  }

  knownNames(conversation = null) {
    const memberIds = conversation?.memberIds ? new Set(conversation.memberIds) : null;
    return this.data.users
      .filter((user) => user && user.role !== 'bot' && user.status !== 'frozen')
      .filter((user) => !memberIds || memberIds.has(user.id) || conversation?.allHands)
      .map((user) => user.name);
  }

  isAwake(persona) {
    if (!persona) return false;
    const hour = Number(
      new Intl.DateTimeFormat('en-US', {
        timeZone: persona.timezone || 'Asia/Shanghai',
        hour: '2-digit',
        hour12: false
      }).format(new Date())
    );
    return hour >= 7 && hour < 24;
  }

  /** 回复前后保持在线，避免成员正在发言却显示离线。 */
  awaken(userId, holdMs = 20 * 60 * 1000) {
    const user = this.ctx.userById(userId);
    const persona = this.personas()[userId];
    if (!user?.simulated || !persona) return;
    persona.presenceHoldUntil = Date.now() + holdMs;
    persona.presenceHeld = true;
    if (!user.online) {
      user.online = true;
      this.ctx.broadcastPresence?.(user, true);
      this.store.persist();
    }
  }

  simUsers() {
    return this.data.users.filter((user) => user?.simulated && user.status !== 'frozen' && user.role !== 'bot');
  }

  isSimulated(id) {
    return Boolean(this.data.users.find((user) => user.id === id)?.simulated);
  }

  resolveName(name) {
    return this.data.users.find((user) => user.name === name) || null;
  }

  senderName(id) {
    return this.ctx.userById(id)?.name || '同事';
  }

  adminId() {
    return (
      this.data.users.find((user) => user.role === 'admin' && !user.simulated)?.id ||
      this.data.users.find((user) => user.role === 'admin')?.id ||
      'u1'
    );
  }

  financeId() {
    const fromSeed = this.state().leaders?.d10;
    if (fromSeed) return fromSeed;
    return this.data.users.find((user) => user.simulated && user.deptId === 'd10' && user.role === 'manager')?.id || this.adminId();
  }

  deptLeaderId(deptId) {
    const fromSeed = this.state().leaders?.[deptId];
    if (fromSeed) return fromSeed;
    return (
      this.data.users.find((user) => user.simulated && user.deptId === deptId && user.role === 'manager')?.id ||
      this.data.users.find((user) => user.deptId === deptId && user.role === 'manager' && !user.simulated)?.id ||
      this.financeId()
    );
  }

  start() {
    if (!this.enabled) {
      console.log('[wepo] 模拟组织未启用（SIMULATION_ENABLED 不为 true）');
      return this;
    }
    const state = this.state();
    if (!Object.keys(state.personas).length) {
      console.warn('[wepo] 模拟组织尚未播种，跳过运行时');
      return this;
    }
    if (!this.data.conversations.some((conv) => conv.id === SIM_ALL_HANDS_ID)) {
      console.warn('[wepo] 未找到全员群，跳过模拟运行时');
      return this;
    }
    this.initializePresence();
    this.timer = setInterval(() => this.tick(), 20_000);
    this.timer.unref?.();
    setTimeout(() => this.tick(), 3_000).unref?.();
    console.log(
      `[wepo] 模拟组织已启用：${Object.keys(state.personas).length} 人，LLM=${isLlmConfigured() ? '已配置' : '未配置，使用本地语料'}`
    );
    return this;
  }

  stop() {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    for (const timer of this.replyTimers) clearTimeout(timer);
    this.replyTimers.clear();
  }

  initializePresence() {
    const state = this.state();
    if (state.presenceInitialized) return;
    const users = this.simUsers();
    const target = Math.min(users.length, 70 + Math.floor(Math.random() * 45));
    shuffle(users)
      .slice(0, target)
      .forEach((user) => {
        user.online = true;
      });
    state.presenceInitialized = true;
    this.store.persist();
  }

  recentMessages(conversationId, limit = 16) {
    return this.data.messages
      .filter((message) => message.conversationId === conversationId && !message.recalled)
      .slice(-limit);
  }

  simMembers(conversation) {
    if (!conversation) return [];
    if (conversation.allHands) return this.simUsers();
    const ids = new Set(conversation.memberIds || []);
    return this.simUsers().filter((user) => ids.has(user.id));
  }

  mentionUsers(content, explicitIds = []) {
    const ids = new Set();
    for (const id of explicitIds) {
      const user = this.ctx.userById(String(id));
      if (user && user.id !== 'bot') ids.add(user.id);
    }
    const text = String(content || '');
    for (const user of this.data.users) {
      if (!user || user.role === 'bot') continue;
      if (text.includes(`@${user.name}`)) ids.add(user.id);
    }
    return [...ids].map((id) => this.ctx.userById(id)).filter(Boolean);
  }

  canReply(conversationId, personaId = '') {
    const now = Date.now();
    if (now - this.replyWindowStart > 60 * 60 * 1000) {
      this.replyWindowStart = now;
      this.replyWindowCount = 0;
    }
    if (this.replyWindowCount >= MAX_AI_REPLIES_PER_HOUR) return false;
    const key = `${conversationId}:${personaId || 'any'}`;
    const last = this.lastReplyAt.get(key) || 0;
    if (now - last < 5_000) return false;
    this.replyWindowCount += 1;
    this.lastReplyAt.set(key, now);
    return true;
  }

  deliver({ userId, text, conversationId = SIM_ALL_HANDS_ID, meta = {}, replyTo = null }) {
    const conversation = this.data.conversations.find((conv) => conv.id === conversationId);
    const user = this.ctx.userById(userId);
    if (!conversation || !user || !text) return null;
    this.awaken(userId);
    const message = {
      id: 'm' + randomUUID().slice(0, 10),
      conversationId: conversation.id,
      senderId: userId,
      type: 'text',
      content: text,
      meta: { ...meta, simulated: true },
      simulated: true,
      createdAt: new Date().toISOString(),
      readBy: [userId],
      recalled: false,
      ...(replyTo ? { replyTo } : {})
    };
    this.data.messages.push(message);
    if (this.data.messages.length > 200000) this.data.messages = this.data.messages.slice(-150000);

    const persona = this.personas()[userId];
    if (persona) {
      persona.memory = persona.memory || { lines: [], topics: [], lastSpokeAt: null };
      persona.memory.lines = [...(persona.memory.lines || []), {
        at: message.createdAt,
        conversationId: conversation.id,
        text
      }].slice(-40);
      persona.memory.lastSpokeAt = message.createdAt;
    }
    this.state().stats.ambient += 1;
    this.store.persist();

    // 先显示正在输入，再推送消息，让群聊更像真人。
    this.ctx.broadcastConversation(
      conversation,
      {
        type: 'typing',
        userId,
        conversationId: conversation.id,
        name: user.name,
        active: true,
        at: Date.now()
      },
      userId
    );

    const mentioned = this.mentionUsers(text);
    for (const target of mentioned) {
      if (target.simulated || target.id === userId) continue;
      this.ctx.notify?.(target.id, {
        type: 'mention',
        title: `${user.name}在「${conversation.name}」提到了你`,
        body: text.slice(0, 60),
        link: `/chat/${conversation.id}`,
        simulated: true
      });
    }

    setTimeout(() => {
      this.ctx.broadcastConversation(
        conversation,
        { type: 'message:new', message, conversationId: conversation.id },
        userId
      );
      this.ctx.sendToUsers([userId], { type: 'message:new', message, conversationId: conversation.id });
      this.onMessage({ conversationId: conversation.id, message, senderId: userId, mentions: mentioned.map((user) => user.id) });
    }, 1200).unref?.();

    return message;
  }

  scheduleReply(personaOrUser, conversation, triggerMessage, { depth = 1, allowMention = true } = {}) {
    const persona = this.personas()[personaOrUser?.id] || personaOrUser;
    if (!persona?.primaryLanguage || !conversation || !this.canReply(conversation.id, persona.id)) return;
    this.awaken(persona.id);
    const delay = randomBetween(2500, 8500);
    const timer = setTimeout(async () => {
      this.replyTimers.delete(timer);
      const fresh = this.data.messages.find((message) => message.id === triggerMessage.id);
      if (!fresh || fresh.recalled) return;
      const quotedMessage = fresh.replyTo
        ? this.data.messages.find((message) => message.id === fresh.replyTo) || null
        : null;
      this.ctx.broadcastConversation(
        conversation,
        {
          type: 'typing',
          userId: persona.id,
          conversationId: conversation.id,
          name: persona.name,
          active: true,
          at: Date.now()
        },
        persona.id
      );
      const result = await generatePersonaReply({
        persona,
        trigger: fresh.content,
        triggerSenderName: this.senderName(fresh.senderId),
        triggerMessage: fresh,
        quotedMessage,
        recentMessages: [
          ...this.recentMessages(conversation.id, 14),
          ...this.data.messages.filter((message) => message.id && fresh.replyTo === message.id)
        ].filter((message, index, list) => list.findIndex((item) => item.id === message.id) === index).slice(-16),
        resolveName: (name) => this.resolveName(name),
        knownNames: this.knownNames(conversation),
        allowMention,
        groupScope: conversation.departmentId ? 'department' : conversation.allHands ? 'allHands' : 'group',
        toolContext: {
          data: this.data,
          store: this.store,
          conversation,
          audit: this.ctx.audit,
          submitApproval: (input) => this.createApprovalForPersona(persona, input)
        }
      });
      const canUseLocalEmotionReply = ['zh', 'en'].includes(persona.primaryLanguage);
      const text = result?.text || (canUseLocalEmotionReply
        ? this.localReply(persona, fresh.content)
        : this.fallbackLines(persona));
      if (!text) return;
      if (result?.toolCalls?.length) {
        this.state().stats.toolCalls = (this.state().stats.toolCalls || 0) + result.toolCalls.length;
        this.store.persist();
      }
      this.state().stats.replies += 1;
      this.deliver({
        userId: persona.id,
        text,
        conversationId: conversation.id,
        replyTo: fresh.id,
        meta: {
          simThreadDepth: depth,
          replyTo: fresh.id,
          ...(result.toolCalls?.length ? { tools: result.toolCalls.map((item) => item.name) } : {})
        }
      });
    }, delay);
    this.replyTimers.add(timer);
  }

  onMessage({ conversationId, message, senderId, mentions = [], mentionAll = false }) {
    if (!this.enabled || !message) return;
    const conversation = this.data.conversations.find((conv) => conv.id === conversationId);
    if (!conversation) return;
    const sender = this.ctx.userById(senderId);
    if (!sender) return;
    const senderIsSimulated = Boolean(sender.simulated);
    const depth = Number(message.meta?.simThreadDepth || 0);
    // @所有人 的确认消息不再触发额外接龙。
    if (message.meta?.simAtAllJob) return;
    const mentioned = this.mentionUsers(message.content, mentions);
    const mentionedSim = mentioned.filter((user) => user.simulated && user.id !== senderId);
    const quoted = message.replyTo
      ? this.data.messages.find((item) => item.id === message.replyTo)
      : null;
    const quotedSim = quoted?.senderId && quoted.senderId !== senderId && this.isSimulated(quoted.senderId)
      ? this.ctx.userById(quoted.senderId)
      : null;
    const quotedSelf = quoted?.senderId === senderId;
    const personas = this.personas();

    if (conversation.type === 'direct') {
      if (senderIsSimulated) return;
      const peerId = (conversation.memberIds || []).find((id) => id !== senderId && id !== 'bot');
      const peer = this.ctx.userById(peerId);
      if (peer?.simulated && personas[peer.id]) {
        const bias = Number(personas[peer.id].replyBias) || 0.7;
        if (Math.random() < bias) {
          this.scheduleReply(peer, conversation, message, { depth: depth + 1, allowMention: false });
        }
      }
      return;
    }

    if (senderIsSimulated) {
      // AI 之间只在明确 @ 或引用对方消息时继续对话，避免无限接龙。
      if (depth >= 2) return;
      const targeted = quotedSim ? [quotedSim] : mentionedSim;
      if (targeted.length) {
        const awakeTargeted = targeted.filter((user) => this.isAwake(this.personas()[user.id]));
        if (!awakeTargeted.length) return;
        const responder = pick(awakeTargeted);
        if (quotedSim || Math.random() < 0.78) {
          this.scheduleReply(responder, conversation, message, {
            depth: depth + 1,
            allowMention: depth + 1 < 2
          });
        }
        return;
      }
      const aiFollowupProbability = conversation.departmentId ? 0.16 : conversation.allHands ? 0.1 : 0.06;
      if (depth === 0 && Math.random() < aiFollowupProbability) {
        const candidates = this.activeCandidates(conversation, senderId);
        if (candidates.length) {
          this.scheduleReply(this.pickResponsiveCandidate(candidates), conversation, message, {
            depth: depth + 1,
            allowMention: false
          });
        }
      }
      return;
    }

    if (mentionAll && (conversation.allHands || conversation.departmentId)) {
      this.startAtAllResponses(conversation, message, sender);
      return;
    }

    // 真实用户引用或 @ 了模拟成员：被引用/被 @ 的人优先回复。
    const targetedSim = quotedSim ? [quotedSim] : mentionedSim;
    if (targetedSim.length) {
      // 引用自己的消息通常是补充说明，不必强制 AI 再答一遍；引用 AI 则必须回应。
      if (quotedSelf && !mentionedSim.length) return;
      const responders = shuffle(targetedSim).slice(0, 2);
      for (const responder of responders) {
        this.scheduleReply(responder, conversation, message, {
          depth: depth + 1,
          allowMention: true
        });
      }
      return;
    }

    // 没有被 @ 时，让成员根据主动性接话；部门群比全员群更容易形成连续讨论。
    const candidates = this.activeCandidates(conversation, senderId);
    if (!candidates.length) return;
    const baseProbability = conversation.allHands ? 0.3 : conversation.departmentId ? 0.42 : 0.14;
    const activeSpeaker = this.data.messages
      .filter((item) => item.conversationId === conversation.id)
      .slice(-6)
      .some((item) => item.senderId && item.senderId !== senderId && !this.isSimulated(item.senderId));
    const probability = Math.min(0.72, baseProbability * (activeSpeaker ? 1.12 : 1));
    if (Math.random() < probability) {
      this.scheduleReply(this.pickResponsiveCandidate(candidates), conversation, message, {
        depth: depth + 1,
        allowMention: false
      });
    }
  }

  activeCandidates(conversation, excludeUserId = '') {
    return this.simMembers(conversation).filter((user) => {
      if (user.id === excludeUserId) return false;
      const persona = this.personas()[user.id];
      return persona && this.isAwake(persona);
    });
  }

  pickResponsiveCandidate(candidates) {
    if (!candidates.length) return null;
    const ranked = candidates
      .map((user) => {
        const persona = this.personas()[user.id];
        const initiative = personaInitiative(persona);
        const onlineBoost = user.online ? 0.12 : 0;
        // 保留 35% 纯随机性，避免总是最活跃的几个人回复。
        const score = Math.random() * 0.65 + initiative * 0.35 + onlineBoost;
        return { user, score };
      })
      .sort((a, b) => b.score - a.score);
    const shortlist = ranked.slice(0, Math.min(3, ranked.length));
    return pick(shortlist).user;
  }

  localReply(persona, trigger = '') {
    const zh = persona?.primaryLanguage === 'zh';
    const warmth = personaWarmth(persona);
    const text = String(trigger || '');
    if (/谢谢|感谢|辛苦/u.test(text)) {
      return zh
        ? pick(warmth >= 0.65 ? ['不客气啦，应该的', '没事呀，后面有问题随时说', '辛苦你啦，一起弄完就好'] : ['不客气，应该的', '没事，后续有问题随时沟通'])
        : pick(['You are welcome.', 'No problem, happy to help.', 'Anytime.']);
    }
    if (/累|疲惫|加班|压力大|撑不住/u.test(text)) {
      return zh
        ? pick(warmth >= 0.65 ? ['辛苦啦，先缓口气，别一个人硬扛', '这段时间确实不容易，需要搭把手就说呀', '先喝口水休息一下，我这边能帮你分担一点'] : ['辛苦了，注意节奏，需要协调可以在群里说', '先休息一下，具体困难我们一起看'])
        : pick(['Take a breather. Let us know if you need a hand.', 'That sounds tough. We can help coordinate.']);
    }
    if (/好消息|通过了|搞定|完成了|上线了|中标|获奖/u.test(text)) {
      return zh
        ? pick(warmth >= 0.65 ? ['太好了呀，辛苦大家', '不错嘛，这阵子的努力没白费', '好消息！终于可以松口气啦'] : ['好消息，辛苦各位', '收到，结果不错，后续同步下进展'])
        : pick(['Great news, well done everyone.', 'Nice work, appreciate the update.']);
    }
    if (/请假|报销|审批|合同|预算|合规|风险/u.test(text)) {
      return zh
        ? pick(['收到，我先核对一下流程和材料，稍后回复你', '这个要按流程确认下，我看完在群里同步', '好的，具体以审批和财务要求为准，我帮你跟进'])
        : pick(['Noted. I will check the process and come back shortly.', 'Let me verify the requirements first and update here.']);
    }
    if (/\?|？|吗|怎么|如何|能不能|方便/u.test(text)) {
      return zh
        ? pick(warmth >= 0.65 ? ['这个我确认一下哈，稍后给你准信', '我先看下具体情况，等会儿回复你呀', '可以呀，你把相关信息发我，我来跟进'] : ['我确认一下具体情况，稍后回复', '可以，我先核实再同步', '收到，我看下相关信息'])
        : pick(['Let me check and get back to you shortly.', 'Could you share the details? I will follow up.', 'I will verify and update here.']);
    }
    return zh
      ? pick(warmth >= 0.72
        ? ['收到啦，我这边跟进一下', '好呀，我看完在群里说', '明白啦，辛苦你同步', '可以的，我稍后确认下']
        : warmth >= 0.43
          ? ['收到，我这边跟进一下', '好的，我看完在群里同步', '明白，辛苦', '可以，我稍后确认']
          : ['收到，我跟进', '好的，稍后同步', '明白', '可以，我确认后回复'])
      : pick(['Got it, I will follow up.', 'Noted, I will update here shortly.', 'Understood, thanks.', 'I will check and get back to you.']);
  }

  fallbackLines(persona) {
    const hour = Number(
      new Intl.DateTimeFormat('en-US', {
        timeZone: persona.timezone || 'Asia/Shanghai',
        hour: '2-digit',
        hour12: false
      }).format(new Date())
    );
    let lines = SEED_LINES[persona.primaryLanguage] || SEED_LINES.en;
    if (hour >= 12) {
      lines = lines.filter((line) => !/早上好|早安|Good morning|Bom dia|おはよう|Guten Morgen|Bonjour à tous|Buenos días|Доброе утро|صباح الخير/i.test(line));
    }
    if (hour < 18) {
      lines = lines.filter((line) => !/晚安|Good night|Boa noite|おやすみ|Gute Nacht|Bonsoir|Buenas noches|Добрый вечер/i.test(line));
    }
    if (!lines.length) lines = SEED_LINES[persona.primaryLanguage] || SEED_LINES.en;
    const cursor = this.fallbackCursor.get(persona.id) || 0;
    this.fallbackCursor.set(persona.id, cursor + 1);
    return lines[cursor % lines.length];
  }

  conversationLastActivity(conversationId) {
    let latest = 0;
    for (let i = this.data.messages.length - 1; i >= 0; i -= 1) {
      const message = this.data.messages[i];
      if (message?.conversationId === conversationId && !message.recalled) {
        latest = new Date(message.createdAt).getTime() || 0;
        break;
      }
    }
    const queued = this.state().queue || [];
    for (const item of queued) {
      if (item.conversationId !== conversationId) continue;
      latest = Math.max(latest, new Date(item.at).getTime() || 0);
    }
    return latest;
  }

  selectAmbientConversations(departmentConversations, allHands) {
    const state = this.state();
    const sortedDepartments = [...departmentConversations].sort(
      (a, b) => this.conversationLastActivity(a.id) - this.conversationLastActivity(b.id)
    );
    // 在最久未活跃的前几个部门中随机，既公平又不会像机械轮询。
    const leastRecent = shuffle(sortedDepartments.slice(0, Math.min(5, sortedDepartments.length)));
    const allHandsIdle = allHands && Date.now() - this.conversationLastActivity(allHands.id) > 2.5 * 60 * 60 * 1000;
    const includeAllHands = Boolean(allHands && (allHandsIdle || Math.random() < 0.22));
    const selected = [];
    if (includeAllHands) selected.push(allHands);
    for (const conversation of leastRecent) {
      if (selected.length >= MAX_AMBIENT_CONVERSATIONS_PER_TICK) break;
      if (!selected.some((item) => item.id === conversation.id)) selected.push(conversation);
    }
    if (selected.length < MAX_AMBIENT_CONVERSATIONS_PER_TICK && allHands && !selected.includes(allHands)) {
      selected.push(allHands);
    }
    state.lastAmbientSelection = selected.map((conversation) => conversation.id);
    return selected;
  }

  async generateAmbientForConversation(conversation, state, now) {
    const useDepartment = Boolean(conversation.departmentId);
    const allPersonas = Object.values(this.personas());
    const personas = useDepartment ? this.simMembers(conversation) : allPersonas;
    const awake = personas.filter((persona) => this.isAwake(persona));
    const pool = awake.length >= 3 ? awake : personas;
    const count = useDepartment
      ? Math.min(3 + Math.floor(Math.random() * 3), Math.max(2, pool.length))
      : Math.min(8 + Math.floor(Math.random() * 5), Math.max(3, pool.length));
    // 主动性更高的人略优先，但保留随机性，避免固定几个“话痨”刷屏。
    const sample = shuffle(pool)
      .map((persona) => ({ persona, score: Math.random() * (1.45 - personaInitiative(persona) * 0.55) }))
      .sort((a, b) => a.score - b.score)
      .slice(0, Math.min(count + 4, pool.length))
      .map((item) => item.persona);
    const recent = this.recentMessages(conversation.id, 18);
    const knownNames = useDepartment
      ? this.data.users.filter((user) => user.deptId === conversation.departmentId && user.role !== 'bot').map((user) => user.name)
      : this.knownNames();
    let messages = await generateAmbientBatch({
      personas: sample,
      recentMessages: recent,
      resolveName: (name) => this.resolveName(name),
      knownNames,
      count,
      conversationName: conversation.name,
      department: useDepartment
    });
    if (!messages.length) {
      messages = sample.slice(0, count).map((persona) => ({
        userId: persona.id,
        text: this.fallbackLines(persona)
      }));
    }
    let offset = randomBetween(35, 105) * 1000;
    let queued = 0;
    for (const item of messages) {
      const persona = this.personas()[item.userId];
      if (!persona) continue;
      const at = new Date(now + offset);
      if (chinaClock(at).minutes > ACTIVE_END_HOUR * 60 + 30) break;
      state.queue.push({
        at: at.toISOString(),
        userId: persona.id,
        text: item.text,
        conversationId: conversation.id
      });
      queued += 1;
      offset += randomBetween(2.2, 5.2) * 60 * 1000;
    }
    return queued;
  }

  async enqueueBatch(force = false) {
    if (this.batchBusy) return 0;
    const state = this.state();
    if (!force && !withinActiveHours()) {
      state.nextBatchAt = nextMorning().toISOString();
      this.store.persist();
      return 0;
    }
    this.batchBusy = true;
    try {
      const allPersonas = Object.values(this.personas());
      if (!allPersonas.length) return 0;
      const departmentConversations = this.data.conversations.filter(
        (conv) => conv.type === 'group' && conv.departmentId && this.simMembers(conv).length >= 3
      );
      const allHands = this.data.conversations.find((conv) => conv.id === SIM_ALL_HANDS_ID) || null;
      const conversations = this.selectAmbientConversations(departmentConversations, allHands);
      if (!conversations.length) return 0;
      const now = Date.now();
      let total = 0;
      for (const conversation of conversations) {
        total += await this.generateAmbientForConversation(conversation, state, now + total * 60_000);
      }
      state.lastBatchAt = new Date().toISOString();
      state.nextBatchAt = new Date(now + randomBetween(28, 40) * 60 * 1000).toISOString();
      this.store.persist();
      return total;
    } catch (error) {
      console.error('[wepo] 模拟发言批次生成失败', error.message);
      state.nextBatchAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();
      this.store.persist();
      return 0;
    } finally {
      this.batchBusy = false;
    }
  }

  processQueue() {
    const state = this.state();
    if (!withinActiveHours()) {
      if (state.queue.length) {
        const next = nextMorning();
        for (const item of state.queue) {
          item.at = new Date(Math.max(new Date(item.at).getTime(), next.getTime())).toISOString();
        }
        this.store.persist();
      }
      return;
    }
    const now = Date.now();
    const due = state.queue
      .filter((item) => new Date(item.at).getTime() <= now)
      .slice(0, 2);
    if (!due.length) return;
    const delivered = new Set(due);
    for (const item of due) {
      this.deliver(item);
    }
    state.queue = state.queue.filter((item) => !delivered.has(item));
    this.store.persist();
  }

  async maybeGenerateBatch() {
    const state = this.state();
    if (state.queue.length > 4) return;
    const nextAt = state.nextBatchAt ? new Date(state.nextBatchAt).getTime() : 0;
    if (nextAt && nextAt > Date.now()) return;
    await this.enqueueBatch();
  }

  approvalComment(persona, approved) {
    const zh = persona?.primaryLanguage === 'zh';
    if (approved) {
      return zh
        ? pick(['同意，按计划推进。', '材料齐全，可以执行。', '没问题，注意时间节点。', '同意，后续记得归档。'])
        : pick(['Approved, please proceed.', 'Looks fine to me.', 'Approved, keep me posted.', 'Agreed, go ahead.']);
    }
    return zh
      ? pick(['信息还不够完整，请补充后再提交。', '时间安排需要再协调一下。', '预算依据不充分，先放一放。'])
      : pick(['Could you add more details before resubmitting?', 'The timing needs adjustment.', 'The budget needs more justification.']);
  }

  createApprovalForPersona(persona, input = {}) {
    const adminId = this.adminId();
    const pendingForAdmin = this.data.approvals.filter(
      (approval) => approval.status === 'pending' && approval.steps.some(
        (step) => step.approverId === adminId && (step.status === 'pending' || step.status === 'current')
      )
    ).length;
    const routeToAdmin = pendingForAdmin < 30 && ['请假', '报销', '采购', '出差', '付款'].includes(input.type) && Math.random() < 0.65;
    const firstApprover = routeToAdmin ? adminId : this.deptLeaderId(persona.deptId);
    const financeId = this.financeId();
    const steps = [
      { name: routeToAdmin ? '分管领导' : '直属主管', approverId: firstApprover, status: 'pending', comment: '', time: null },
      {
        name: '财务复核',
        approverId: financeId === firstApprover ? adminId : financeId,
        status: 'waiting',
        comment: '',
        time: null
      }
    ];
    const approval = {
      id: 'a' + randomUUID().slice(0, 8),
      title: `${persona.name} · ${input.title}`.slice(0, 140),
      type: input.type,
      applicantId: persona.id,
      amount: input.amount ?? null,
      reason: String(input.reason || '').slice(0, 1000),
      status: 'pending',
      revision: 0,
      steps,
      createdAt: new Date().toISOString(),
      form: input.form && typeof input.form === 'object' ? input.form : {},
      hrAction: null,
      simulated: true,
      createdByTool: true
    };
    this.data.approvals.unshift(approval);
    this.state().stats.approvals += 1;
    this.ctx.notify?.(firstApprover, {
      type: 'approval',
      title: `${persona.name}提交了${input.type}审批`,
      body: approval.title,
      link: `/approvals/${approval.id}`,
      simulated: true
    });
    this.ctx.audit?.(persona.id, '提交审批', approval.title, 'sim');
    this.ctx.broadcastApproval?.(approval);
    this.store.persist();
    return approval;
  }

  createApproval() {
    const state = this.state();
    const users = this.simUsers();
    if (!users.length) return null;
    const applicant = pick(users);
    const persona = this.personas()[applicant.id];
    if (!persona) return null;
    const templates = APPROVAL_TEMPLATES[persona.primaryLanguage === 'zh' ? 'zh' : 'en'];
    const template = pick(templates);
    const adminId = this.adminId();
    const u1Pending = this.data.approvals.filter(
      (approval) =>
        approval.status === 'pending' &&
        approval.steps.some((step) => step.approverId === adminId && (step.status === 'current' || step.status === 'pending'))
    ).length;
    const routeToAdmin = u1Pending < 30 && Math.random() < 0.85;
    const firstApprover = routeToAdmin ? adminId : this.deptLeaderId(applicant.deptId);
    const financeId = this.financeId();
    const amount = ['报销', '采购', '付款'].includes(template.type) ? 500 + Math.floor(Math.random() * 48000) : null;
    const title = `${applicant.name} · ${template.titles[0]}`;
    const steps = [
      { name: routeToAdmin ? '分管领导' : '直属主管', approverId: firstApprover, status: 'pending', comment: '', time: null },
      {
        name: '财务复核',
        approverId: financeId === firstApprover ? this.adminId() : financeId,
        status: 'waiting',
        comment: '',
        time: null
      }
    ];
    const approval = {
      id: 'a' + randomUUID().slice(0, 8),
      title,
      type: template.type,
      applicantId: applicant.id,
      amount,
      reason: template.reason,
      status: 'pending',
      revision: 0,
      steps,
      createdAt: new Date().toISOString(),
      form: template.form,
      hrAction: null,
      simulated: true
    };
    this.data.approvals.unshift(approval);
    state.stats.approvals += 1;
    this.ctx.notify?.(firstApprover, {
      type: 'approval',
      title: `${applicant.name}提交了${template.type}审批`,
      body: title,
      link: `/approvals/${approval.id}`,
      simulated: true
    });
    this.ctx.audit?.(applicant.id, '提交审批', title, 'sim');
    this.ctx.broadcastApproval?.(approval);
    this.store.persist();
    return approval;
  }

  advanceApproval(approval) {
    const index = approval.steps.findIndex((step) => step.status === 'current' || step.status === 'pending');
    if (index < 0) return;
    const step = approval.steps[index];
    if (!this.isSimulated(step.approverId)) return;
    const persona = this.personas()[step.approverId];
    const approved = Math.random() > 0.12;
    step.status = approved ? 'approved' : 'rejected';
    step.comment = this.approvalComment(persona, approved);
    step.time = new Date().toISOString();
    if (approved) {
      const next = approval.steps.slice(index + 1).find((item) => item.status === 'waiting');
      if (next) {
        next.status = 'pending';
        if (this.isSimulated(next.approverId)) {
          // 留给下一次 tick 自动处理，形成真实的审批节奏。
        } else {
          this.ctx.notify?.(next.approverId, {
            type: 'approval',
            title: `审批待处理：${approval.title}`,
            body: '上一步已通过，等待你的处理',
            link: `/approvals/${approval.id}`,
            simulated: true
          });
        }
      } else {
        approval.status = 'approved';
      }
    } else {
      approval.status = 'rejected';
    }
    if (approval.status !== 'pending') {
      const applicant = this.ctx.userById(approval.applicantId);
      if (applicant && !applicant.simulated) {
        this.ctx.notify?.(applicant.id, {
          type: 'approval',
          title: approval.status === 'approved' ? '你的审批已通过' : '你的审批被驳回',
          body: approval.title,
          link: `/approvals/${approval.id}`,
          simulated: true
        });
      }
    }
    this.ctx.audit?.(step.approverId, approved ? '审批通过' : '审批驳回', approval.title, 'sim');
    this.ctx.broadcastApproval?.(approval);
    this.store.persist();
  }

  startAtAllResponses(conversation, triggerMessage, sender) {
    const state = this.state();
    if (!state.atAllJobs || typeof state.atAllJobs !== 'object') state.atAllJobs = {};
    if (!state.atAllQueue) state.atAllQueue = [];
    const jobId = triggerMessage.id;
    if (state.atAllJobs[jobId]?.status === 'running' || state.atAllJobs[jobId]?.status === 'done') return;
    const users = this.simMembers(conversation);
    state.atAllJobs[jobId] = {
      status: 'running',
      triggerId: jobId,
      conversationId: conversation.id,
      createdAt: new Date().toISOString(),
      total: users.length,
      completed: 0,
      nextIndex: 0
    };
    const existing = new Set(state.atAllQueue.map((item) => `${item.jobId}:${item.userId}`));
    for (const user of users) {
      const key = `${jobId}:${user.id}`;
      if (existing.has(key)) continue;
      state.atAllQueue.push({
        jobId,
        userId: user.id,
        conversationId: conversation.id,
        triggerContent: triggerMessage.content,
        triggerSenderName: sender.name,
        replyTo: triggerMessage.id,
        at: new Date(Date.now() + randomBetween(1500, 20000)).toISOString(),
        status: 'pending'
      });
    }
    this.store.persist();
    this.processAtAllQueue();
  }

  async processAtAllQueue() {
    if (this.atAllBusy) return;
    const state = this.state();
    const pending = (state.atAllQueue || []).filter((item) => item.status === 'pending');
    if (!pending.length) return;
    // 只处理已到发送时间的批次；其余成员按 at 时间错峰生成。
    const dueItems = pending.filter((item) => !item.at || new Date(item.at).getTime() <= Date.now());
    if (!dueItems.length) return;
    this.atAllBusy = true;
    try {
      // 每批 12 人，避免一次请求过大；不同批次错开发送，形成持续几分钟的响应潮。
      const due = dueItems.slice(0, 12);
      const byJob = new Map();
      for (const item of due) {
        const list = byJob.get(item.jobId) || [];
        list.push(item);
        byJob.set(item.jobId, list);
      }
      for (const [jobId, items] of byJob) {
        const conversationId = items[0].conversationId || state.atAllJobs[jobId]?.conversationId || SIM_ALL_HANDS_ID;
        const conversation = this.data.conversations.find((conv) => conv.id === conversationId);
        if (!conversation) {
          for (const item of items) item.status = 'failed';
          continue;
        }
        const personas = items.map((item) => this.personas()[item.userId]).filter(Boolean);
        const replies = await generateAtAllBatch({
          personas,
          trigger: items[0].triggerContent,
          triggerSenderName: items[0].triggerSenderName,
          knownNames: this.knownNames(conversation),
          conversationName: conversation.name,
          department: Boolean(conversation.departmentId),
          groupScope: conversation.departmentId ? 'department' : 'allHands',
          batchIndex: Number(state.atAllJobs[jobId]?.nextIndex || 0)
        });
        for (const reply of replies) {
          const item = items.find((candidate) => candidate.userId === reply.userId);
          if (!item) continue;
          this.deliver({
            userId: reply.userId,
            text: reply.text,
            conversationId,
            replyTo: item.replyTo,
            meta: { simAtAllJob: jobId, simThreadDepth: 1 }
          });
          item.status = 'done';
          item.completedAt = new Date().toISOString();
          const job = state.atAllJobs[jobId];
          if (job) job.completed = Number(job.completed || 0) + 1;
        }
        const job = state.atAllJobs[jobId];
        if (job) {
          job.nextIndex = Number(job.nextIndex || 0) + 1;
          if (Number(job.completed || 0) >= Number(job.total || 0)) {
            job.status = 'done';
            job.finishedAt = new Date().toISOString();
          }
        }
      }
      state.atAllQueue = state.atAllQueue.filter((item) => item.status === 'pending');
      this.store.persist();
    } catch (error) {
      console.error('[wepo] @所有人队列处理失败', error.message);
      for (const item of pending.slice(0, 12)) {
        item.attempts = Number(item.attempts || 0) + 1;
        item.at = new Date(Date.now() + 20000).toISOString();
        if (item.attempts >= 3) item.status = 'failed';
      }
      this.store.persist();
    } finally {
      this.atAllBusy = false;
    }
  }

  approvalsTick() {
    const state = this.state();
    const now = Date.now();
    for (const approval of this.data.approvals) {
      if (!approval.simulated || approval.status !== 'pending') continue;
      if (now - new Date(approval.createdAt).getTime() < 6 * 60 * 1000) continue;
      const current = approval.steps.find((step) => step.status === 'current' || step.status === 'pending');
      if (!current || !this.isSimulated(current.approverId)) continue;
      if (Math.random() < 0.28) this.advanceApproval(approval);
    }
    const nextAt = state.nextApprovalAt ? new Date(state.nextApprovalAt).getTime() : 0;
    if ((!nextAt || nextAt <= now) && withinActiveHours()) {
      this.createApproval();
      state.nextApprovalAt = new Date(now + randomBetween(2.5, 4) * 60 * 60 * 1000).toISOString();
      this.store.persist();
    } else if (!nextAt) {
      state.nextApprovalAt = new Date(now + randomBetween(1.5, 3) * 60 * 60 * 1000).toISOString();
      this.store.persist();
    }
  }

  presenceTick() {
    const state = this.state();
    const last = state.lastPresenceAt ? new Date(state.lastPresenceAt).getTime() : 0;
    if (Date.now() - last < 10 * 60 * 1000) return;
    const users = this.simUsers();
    if (!users.length) return;
    const now = Date.now();
    // 刚回复过的成员保持在线，不参与随机离线。
    for (const user of users) {
      const persona = this.personas()[user.id];
      if (persona?.presenceHoldUntil && Number(persona.presenceHoldUntil) > now && !user.online) {
        user.online = true;
        this.ctx.broadcastPresence?.(user, true);
      }
    }
    const online = users.filter((user) => user.online);
    const toggles = shuffle(users).slice(0, 8 + Math.floor(Math.random() * 7));
    for (const user of toggles) {
      const persona = this.personas()[user.id];
      if (persona?.presenceHoldUntil && Number(persona.presenceHoldUntil) > now) continue;
      const shouldBeOnline = online.length < 65 ? true : online.length > 125 ? false : Math.random() < 0.55;
      if (user.online === shouldBeOnline) continue;
      user.online = shouldBeOnline;
      this.ctx.broadcastPresence?.(user, shouldBeOnline);
    }
    state.lastPresenceAt = new Date().toISOString();
    this.store.persist();
  }

  async tick() {
    if (!this.enabled || this.ticking) return;
    this.ticking = true;
    try {
      this.processQueue();
      await this.maybeGenerateBatch();
      await this.processAtAllQueue();
      this.approvalsTick();
      this.presenceTick();
    } catch (error) {
      console.error('[wepo] 模拟运行时异常', error.message);
    } finally {
      this.ticking = false;
    }
  }

  status() {
    const state = this.state();
    return {
      enabled: this.enabled,
      llmConfigured: isLlmConfigured(),
      personas: Object.keys(state.personas).length,
      queue: state.queue.length,
      nextBatchAt: state.nextBatchAt || null,
      nextApprovalAt: state.nextApprovalAt || null,
      lastBatchAt: state.lastBatchAt || null,
      personaMigrationVersion: state.personaMigrationVersion || 0,
      lastAmbientSelection: state.lastAmbientSelection || [],
      stats: state.stats,
      online: this.data.users.filter((user) => user?.simulated && user.online).length
    };
  }

  trigger() {
    return this.enqueueBatch(true);
  }
}

export function installSimulation(ctx) {
  if (runtime) return runtime;
  runtime = new SimulationRuntime(ctx);
  runtime.start();
  return runtime;
}

export function simulationOnMessage(input) {
  runtime?.onMessage(input);
}

export function simulationStatus() {
  return runtime?.status() || { enabled: false };
}

export function simulationTrigger() {
  return runtime ? runtime.trigger() : Promise.resolve(0);
}
