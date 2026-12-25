import { randomUUID } from 'node:crypto';
import { searchWeb, newsDigest } from './websearch.js';

/**
 * 模拟成员可调用的 OA 工具。
 * 只读工具按成员本人的数据权限过滤；写入工具仅限本人待办、日程、记忆和模拟审批。
 */

const MAX_LIST = 10;

function ok(data = {}) {
  return { ok: true, ...data };
}

function fail(error) {
  return { ok: false, error };
}

function clip(value, length = 240) {
  return String(value || '').replace(/\s+/g, ' ').trim().slice(0, length);
}

function parseDate(value) {
  if (!value) return null;
  const time = Date.parse(String(value));
  return Number.isFinite(time) ? new Date(time).toISOString() : null;
}

function deptName(data, deptId) {
  return data.departments?.find((dept) => dept.id === deptId)?.name || '';
}

function personBrief(data, user) {
  if (!user) return null;
  return {
    id: user.id,
    name: user.name,
    title: user.title,
    department: deptName(data, user.deptId),
    employeeNo: user.employeeNo,
    online: Boolean(user.online),
    role: user.role
  };
}

function localTime(persona, timeZone) {
  try {
    return new Intl.DateTimeFormat('zh-CN', {
      timeZone: timeZone || persona.timezone || 'Asia/Shanghai',
      year: 'numeric',
      month: 'long',
      day: 'numeric',
      weekday: 'long',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false
    }).format(new Date());
  } catch {
    return new Date().toISOString();
  }
}

const APPROVAL_TYPES = ['请假', '报销', '采购', '出差', '用印', '付款', '通用'];

export const TOOL_DEFINITIONS = [
  {
    type: 'function',
    function: {
      name: 'get_current_time',
      description: '获取当前北京时间、成员所在城市的当地时间和星期。',
      parameters: { type: 'object', properties: {}, additionalProperties: false }
    }
  },
  {
    type: 'function',
    function: {
      name: 'search_contacts',
      description: '按姓名、职务、部门或工号搜索组织通讯录。',
      parameters: {
        type: 'object',
        properties: { query: { type: 'string', description: '搜索关键词，可为空' } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'get_my_profile',
      description: '查看自己的职务、部门、工号、入职日期和直属负责人。',
      parameters: { type: 'object', properties: {}, additionalProperties: false }
    }
  },
  {
    type: 'function',
    function: {
      name: 'get_recent_chat',
      description: '读取当前会话最近的聊天记录，用于理解上下文或核对对方说过的话。',
      parameters: {
        type: 'object',
        properties: { limit: { type: 'integer', minimum: 1, maximum: 20 } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'search_current_chat',
      description: '在当前会话中按关键词搜索历史消息。',
      parameters: {
        type: 'object',
        properties: { query: { type: 'string' } },
        required: ['query'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'get_my_todos',
      description: '查看自己的待办事项。',
      parameters: {
        type: 'object',
        properties: { includeDone: { type: 'boolean' } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'get_my_schedule',
      description: '查看自己未来若干天的日程和会议。',
      parameters: {
        type: 'object',
        properties: { days: { type: 'integer', minimum: 1, maximum: 30 } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'get_my_attendance',
      description: '查看自己最近的考勤记录。',
      parameters: {
        type: 'object',
        properties: { days: { type: 'integer', minimum: 1, maximum: 14 } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'list_my_approvals',
      description: '查看自己发起的或等待自己审批的申请。',
      parameters: {
        type: 'object',
        properties: {
          scope: { type: 'string', enum: ['all', 'mine', 'waiting'] }
        },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'list_announcements',
      description: '查看全员或本部门最新公告。',
      parameters: { type: 'object', properties: {}, additionalProperties: false }
    }
  },
  {
    type: 'function',
    function: {
      name: 'search_drive',
      description: '搜索自己有权查看的企业云盘文件。',
      parameters: {
        type: 'object',
        properties: { query: { type: 'string' } },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'remember_fact',
      description: '记住一条未来仍需使用的事实、约定或偏好，例如同事的项目安排。',
      parameters: {
        type: 'object',
        properties: { fact: { type: 'string', description: '一条简洁的事实，最多 160 字' } },
        required: ['fact'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'create_todo',
      description: '为自己创建一条待办。只有对方明确要求或工作确实需要时才调用。',
      parameters: {
        type: 'object',
        properties: {
          title: { type: 'string' },
          due: { type: 'string', description: 'ISO 8601 时间，最好带时区偏移；可省略' },
          priority: { type: 'string', enum: ['low', 'medium', 'high'] },
          related: { type: 'string' }
        },
        required: ['title'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'complete_todo',
      description: '把自己的某条待办标记为已完成。',
      parameters: {
        type: 'object',
        properties: { id: { type: 'string' } },
        required: ['id'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'create_calendar_event',
      description: '创建自己的日程，可邀请本组织同事。时间必须是带时区的 ISO 8601。',
      parameters: {
        type: 'object',
        properties: {
          title: { type: 'string' },
          start: { type: 'string' },
          end: { type: 'string' },
          location: { type: 'string' },
          attendeeNames: { type: 'array', items: { type: 'string' } }
        },
        required: ['title', 'start'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'submit_approval',
      description: '提交一条真实的模拟审批申请，例如请假、报销、采购、出差、用印、付款。',
      parameters: {
        type: 'object',
        properties: {
          type: { type: 'string', enum: APPROVAL_TYPES },
          title: { type: 'string' },
          reason: { type: 'string' },
          amount: { type: 'number' },
          form: { type: 'object', description: '审批表单字段和值，保持简短' }
        },
        required: ['type', 'title', 'reason'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'search_web',
      description: '联网搜索网页。需要了解实时信息、新闻、资料、价格、政策或你不确定的事实时调用；返回标题、链接和摘要。',
      parameters: {
        type: 'object',
        properties: {
          query: { type: 'string', description: '搜索词，具体一些，例如“2026年12月 人工智能 新闻”' }
        },
        required: ['query'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'today_news',
      description: '获取今天的最新新闻摘要。对方问“最近发生了什么/今天新闻/有什么新鲜事”时调用。',
      parameters: {
        type: 'object',
        properties: {
          topic: { type: 'string', description: '可选主题，例如 科技、财经、体育、国际' }
        },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'look_at_image',
      description: '查看并理解聊天里的图片（识别文字、界面、数据、场景）。当对方发图或提到之前发过的图片时调用。',
      parameters: {
        type: 'object',
        properties: {
          messageId: { type: 'string', description: '可选，图片消息 id；不填则看当前会话最近一张图片' }
        },
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'make_image',
      description: '生成一张图片并发送到当前聊天。适合做工作速览卡片、数据条形图、通知海报。生成后会作为图片消息发出。',
      parameters: {
        type: 'object',
        properties: {
          kind: { type: 'string', enum: ['card', 'chart'], description: 'card=文字卡片，chart=条形图' },
          title: { type: 'string' },
          subtitle: { type: 'string' },
          lines: { type: 'array', items: { type: 'string' }, description: 'card 的要点，最多 10 条' },
          labels: { type: 'array', items: { type: 'string' }, description: 'chart 的标签' },
          values: { type: 'array', items: { type: 'number' }, description: 'chart 的数值' },
          unit: { type: 'string', description: 'chart 数值单位，例如 次、万元' },
          caption: { type: 'string', description: '随图片发送的一句说明，自然口语' }
        },
        required: ['kind', 'title'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'make_document',
      description: '生成办公文件并发送到当前聊天：docx 文档、xlsx 表格、pdf、csv、txt、md。生成后会作为文件消息发出。',
      parameters: {
        type: 'object',
        properties: {
          kind: { type: 'string', enum: ['docx', 'xlsx', 'pdf', 'csv', 'txt', 'md'] },
          title: { type: 'string' },
          paragraphs: { type: 'array', items: { type: 'string' }, description: '正文段落，docx/pdf/txt/md 使用' },
          tables: {
            type: 'array',
            description: 'docx/pdf 里的表格，最多 4 个',
            items: {
              type: 'object',
              properties: {
                headers: { type: 'array', items: { type: 'string' } },
                rows: { type: 'array', items: { type: 'array', items: { type: 'string' } } }
              },
              additionalProperties: false
            }
          },
          columns: { type: 'array', items: { type: 'string' }, description: 'xlsx 表头' },
          rows: { type: 'array', description: 'xlsx/csv 数据行', items: { type: 'array', items: {} } },
          caption: { type: 'string', description: '随文件发送的一句说明' }
        },
        required: ['kind', 'title'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'send_direct_message',
      description: '给某位同事发起或继续私聊，发送一条消息。仅限好友；不是好友时会先发好友申请。',
      parameters: {
        type: 'object',
        properties: {
          name: { type: 'string', description: '对方姓名' },
          text: { type: 'string', description: '要私聊发送的内容' }
        },
        required: ['name', 'text'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'add_friend',
      description: '向某位同事发送好友申请。对方明确希望加好友、或工作确实需要长期联系时调用。',
      parameters: {
        type: 'object',
        properties: {
          name: { type: 'string' },
          note: { type: 'string', description: '申请留言，自然一句话' }
        },
        required: ['name'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'accept_friend',
      description: '通过某位同事发来的好友申请。',
      parameters: {
        type: 'object',
        properties: { name: { type: 'string' } },
        required: ['name'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'update_memory',
      description: '把值得长期记住的信息写进自己的 memory.md。只记录事实、关系、偏好、承诺与待办，不要记录寒暄。',
      parameters: {
        type: 'object',
        properties: {
          section: { type: 'string', enum: ['长期事实', '关系与偏好', '近期事件', '承诺与待办'] },
          line: { type: 'string', description: '一句话，例如“张伟负责华东渠道，周三前要预算表”' }
        },
        required: ['section', 'line'],
        additionalProperties: false
      }
    }
  },
  {
    type: 'function',
    function: {
      name: 'search_history',
      description: '翻查自己参与过的历史聊天，找以前的约定、文件、说法或上下文。',
      parameters: {
        type: 'object',
        properties: {
          query: { type: 'string', description: '关键词，例如 预算、上线时间、发票' },
          limit: { type: 'number', description: '最多返回条数，1-10' }
        },
        required: ['query'],
        additionalProperties: false
      }
    }
  }
];

export async function executeSimTool(name, args = {}, ctx) {
  const { data, persona, conversation } = ctx || {};
  if (!data || !persona) return fail('工具上下文不可用');
  const user = data.users.find((item) => item.id === persona.id);
  if (!user) return fail('成员不存在');

  try {
    switch (name) {
      case 'get_current_time':
        return ok({
          beijingTime: localTime(persona, 'Asia/Shanghai'),
          localTime: localTime(persona, persona.timezone),
          timezone: persona.timezone
        });

      case 'search_contacts': {
        const query = clip(args.query, 40).toLowerCase();
        const list = data.users
          .filter((item) => item.role !== 'bot' && item.status !== 'frozen')
          .filter((item) => {
            if (!query) return true;
            return [item.name, item.title, item.employeeNo, deptName(data, item.deptId)]
              .some((value) => String(value || '').toLowerCase().includes(query));
          })
          .slice(0, 8)
          .map((item) => personBrief(data, item));
        return ok({ contacts: list });
      }

      case 'get_my_profile': {
        const leader = data.departments.find((dept) => dept.id === user.deptId)?.leaderId;
        return ok({
          profile: {
            ...personBrief(data, user),
            joinDate: user.joinDate,
            email: user.email,
            city: persona.city,
            country: persona.country,
            languages: persona.languages,
            currentProject: persona.currentProject,
            leader: leader ? personBrief(data, data.users.find((item) => item.id === leader)) : null
          }
        });
      }

      case 'get_recent_chat': {
        const limit = Math.min(20, Math.max(1, Number(args.limit) || 12));
        const messages = data.messages
          .filter((message) => message.conversationId === conversation?.id && !message.recalled)
          .slice(-limit)
          .map((message) => ({
            id: message.id,
            sender: data.users.find((item) => item.id === message.senderId)?.name || '成员',
            content: clip(message.content, 500),
            createdAt: message.createdAt,
            replyTo: message.replyTo || null,
            quotedContent: message.replyTo
              ? clip(data.messages.find((item) => item.id === message.replyTo)?.content || '', 300)
              : null
          }));
        return ok({ messages });
      }

      case 'search_current_chat': {
        const query = clip(args.query, 40).toLowerCase();
        if (!query) return fail('请提供搜索关键词');
        const messages = data.messages
          .filter((message) => message.conversationId === conversation?.id && !message.recalled)
          .filter((message) => String(message.content || '').toLowerCase().includes(query))
          .slice(-MAX_LIST)
          .map((message) => ({
            sender: data.users.find((item) => item.id === message.senderId)?.name || '成员',
            content: clip(message.content, 400),
            createdAt: message.createdAt
          }));
        return ok({ messages });
      }

      case 'get_my_todos': {
        const todos = data.todos
          .filter((todo) => todo.ownerId === persona.id && (args.includeDone || !todo.done))
          .slice(0, MAX_LIST)
          .map((todo) => ({
            id: todo.id,
            title: todo.title,
            done: Boolean(todo.done),
            due: todo.due,
            priority: todo.priority,
            related: todo.related
          }));
        return ok({ todos });
      }

      case 'get_my_schedule': {
        const days = Math.min(30, Math.max(1, Number(args.days) || 7));
        const until = Date.now() + days * 86400000;
        const events = data.events
          .filter((event) => event.ownerId === persona.id || (event.attendees || []).includes(persona.id))
          .filter((event) => Date.parse(event.start) >= Date.now() - 86400000 && Date.parse(event.start) <= until)
          .slice(0, MAX_LIST)
          .map((event) => ({
            kind: '日程',
            title: event.title,
            start: event.start,
            end: event.end,
            location: event.location
          }));
        const meetings = data.meetings
          .filter((meeting) => meeting.hostId === persona.id || (meeting.participants || []).includes(persona.id))
          .filter((meeting) => Date.parse(meeting.start) >= Date.now() - 86400000 && Date.parse(meeting.start) <= until)
          .slice(0, MAX_LIST)
          .map((meeting) => ({
            kind: '会议',
            title: meeting.title,
            start: meeting.start,
            duration: meeting.duration,
            roomCode: meeting.roomCode,
            status: meeting.status
          }));
        return ok({ schedule: [...events, ...meetings].sort((a, b) => Date.parse(a.start) - Date.parse(b.start)).slice(0, MAX_LIST) });
      }

      case 'get_my_attendance': {
        const days = Math.min(14, Math.max(1, Number(args.days) || 7));
        const since = Date.now() - days * 86400000;
        const records = data.attendance
          .filter((record) => record.userId === persona.id)
          .filter((record) => Date.parse(`${record.date}T00:00:00+08:00`) >= since)
          .slice(-MAX_LIST)
          .map((record) => ({
            date: record.date,
            clockIn: record.clockIn,
            clockOut: record.clockOut,
            status: record.status,
            location: record.location
          }));
        return ok({ records });
      }

      case 'list_my_approvals': {
        const scope = args.scope || 'all';
        const approvals = data.approvals
          .filter((approval) => {
            const mine = approval.applicantId === persona.id;
            const waiting = approval.steps.some((step) => step.approverId === persona.id && (step.status === 'pending' || step.status === 'current'));
            if (scope === 'mine') return mine;
            if (scope === 'waiting') return waiting;
            return mine || waiting;
          })
          .slice(0, MAX_LIST)
          .map((approval) => {
            const current = approval.steps.find((step) => step.status === 'pending' || step.status === 'current');
            return {
              id: approval.id,
              title: approval.title,
              type: approval.type,
              status: approval.status,
              amount: approval.amount,
              createdAt: approval.createdAt,
              currentApprover: current ? data.users.find((item) => item.id === current.approverId)?.name : null,
              myRole: approval.applicantId === persona.id ? 'applicant' : 'approver'
            };
          });
        return ok({ approvals });
      }

      case 'list_announcements': {
        const department = deptName(data, persona.deptId);
        const announcements = data.announcements
          .filter((item) => item.scope === '全员' || item.scope === department)
          .slice(0, 5)
          .map((item) => ({
            id: item.id,
            title: item.title,
            category: item.category,
            createdAt: item.createdAt,
            content: clip(item.content, 700)
          }));
        return ok({ announcements });
      }

      case 'search_drive': {
        const query = clip(args.query, 40).toLowerCase();
        const files = data.drive
          .filter((item) => item.ownerId === persona.id || item.visibility === 'enterprise')
          .filter((item) => !query || String(item.name || '').toLowerCase().includes(query))
          .slice(-MAX_LIST)
          .reverse()
          .map((item) => ({
            id: item.id,
            name: item.name,
            type: item.type,
            size: item.size,
            mime: item.mime,
            owner: data.users.find((userItem) => userItem.id === item.ownerId)?.name || null,
            createdAt: item.createdAt
          }));
        return ok({ files });
      }

      case 'remember_fact': {
        const fact = clip(args.fact, 160);
        if (!fact) return fail('记忆内容不能为空');
        persona.memory = persona.memory || { lines: [], topics: [], facts: [], lastSpokeAt: null };
        persona.memory.facts = Array.isArray(persona.memory.facts) ? persona.memory.facts : [];
        if (!persona.memory.facts.includes(fact)) persona.memory.facts.push(fact);
        persona.memory.facts = persona.memory.facts.slice(-30);
        ctx.store?.persist();
        return ok({ remembered: fact });
      }

      case 'create_todo': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        const title = clip(args.title, 120);
        if (!title) return fail('待办标题不能为空');
        const due = args.due ? parseDate(args.due) : new Date(Date.now() + 24 * 3600000).toISOString();
        if (args.due && !due) return fail('截止时间格式无效，请使用带时区的 ISO 8601');
        const todo = {
          id: 't' + randomUUID().slice(0, 8),
          title,
          done: false,
          due,
          ownerId: persona.id,
          priority: ['low', 'medium', 'high'].includes(args.priority) ? args.priority : 'medium',
          related: clip(args.related, 60),
          simulated: true
        };
        data.todos.unshift(todo);
        ctx.writeConsumed = true;
        ctx.audit?.(persona.id, '创建待办', title, 'sim');
        ctx.store?.persist();
        return ok({ todo });
      }

      case 'complete_todo': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        const todo = data.todos.find((item) => item.id === args.id && item.ownerId === persona.id);
        if (!todo) return fail('未找到自己的这条待办');
        todo.done = true;
        todo.completedAt = new Date().toISOString();
        ctx.writeConsumed = true;
        ctx.store?.persist();
        return ok({ todo: { id: todo.id, title: todo.title, done: true } });
      }

      case 'create_calendar_event': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        const title = clip(args.title, 120);
        const start = parseDate(args.start);
        if (!title || !start) return fail('日程标题或开始时间无效');
        const end = parseDate(args.end) || new Date(Date.parse(start) + 3600000).toISOString();
        const names = Array.isArray(args.attendeeNames) ? args.attendeeNames.slice(0, 8) : [];
        const attendees = names
          .map((name) => data.users.find((item) => item.name === clip(name, 40)))
          .filter(Boolean)
          .map((item) => item.id);
        const event = {
          id: 'e' + randomUUID().slice(0, 8),
          title,
          start,
          end: Date.parse(end) > Date.parse(start) ? end : new Date(Date.parse(start) + 3600000).toISOString(),
          location: clip(args.location, 120),
          ownerId: persona.id,
          attendees: [...new Set([persona.id, ...attendees])],
          type: '日程',
          simulated: true
        };
        data.events.push(event);
        ctx.writeConsumed = true;
        ctx.audit?.(persona.id, '创建日程', title, 'sim');
        ctx.store?.persist();
        return ok({ event });
      }

      case 'submit_approval': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        if (!APPROVAL_TYPES.includes(args.type)) return fail('审批类型不合法');
        const title = clip(args.title, 120);
        const reason = clip(args.reason, 1000);
        if (!title || !reason) return fail('审批标题和事由不能为空');
        if (typeof ctx.submitApproval !== 'function') return fail('审批服务暂不可用');
        const approval = ctx.submitApproval({
          type: args.type,
          title,
          reason,
          amount: Number.isFinite(Number(args.amount)) ? Number(args.amount) : null,
          form: args.form && typeof args.form === 'object' ? args.form : {}
        });
        ctx.writeConsumed = true;
        return ok({
          approval: {
            id: approval.id,
            title: approval.title,
            status: approval.status,
            currentStep: approval.steps.find((step) => step.status === 'pending' || step.status === 'current')?.name || null
          }
        });
      }

      case 'search_web': {
        const query = clip(args.query, 120);
        if (!query) return fail('搜索词不能为空');
        return ok(await searchWeb(query, { limit: 5 }));
      }

      case 'today_news': {
        return ok(await newsDigest(clip(args.topic, 40), { limit: 6 }));
      }

      case 'look_at_image': {
        if (typeof ctx.describeImageMessage !== 'function') return fail('读图服务暂不可用');
        const description = await ctx.describeImageMessage(clip(args.messageId, 40));
        return description ? ok({ description }) : fail('当前会话里没有可查看的图片');
      }

      case 'make_image':
      case 'make_document': {
        if (ctx.artifactConsumed) return fail('本轮已经发过一个文件了');
        if (typeof ctx.makeArtifact !== 'function') return fail('文件生成服务暂不可用');
        const isImage = name === 'make_image';
        const allowedDoc = ['docx', 'xlsx', 'pdf', 'csv', 'txt', 'md'];
        const kind = isImage
          ? (['card', 'chart'].includes(args.kind) ? args.kind : 'card')
          : (allowedDoc.includes(args.kind) ? args.kind : 'docx');
        const spec = {
          kind,
          title: clip(args.title, 80),
          subtitle: clip(args.subtitle, 80),
          lines: Array.isArray(args.lines) ? args.lines.slice(0, 10).map((v) => clip(v, 120)) : [],
          labels: Array.isArray(args.labels) ? args.labels.slice(0, 10).map((v) => clip(v, 40)) : [],
          values: Array.isArray(args.values) ? args.values.slice(0, 10).map((v) => Number(v) || 0) : [],
          unit: clip(args.unit, 12),
          paragraphs: Array.isArray(args.paragraphs) ? args.paragraphs.slice(0, 60).map((v) => clip(v, 800)) : [],
          tables: Array.isArray(args.tables) ? args.tables.slice(0, 4) : [],
          columns: Array.isArray(args.columns) ? args.columns.slice(0, 26).map((v) => clip(v, 60)) : [],
          rows: Array.isArray(args.rows) ? args.rows.slice(0, 2000) : []
        };
        const artifact = await ctx.makeArtifact(spec, clip(args.caption, 200));
        if (!artifact) return fail('文件生成失败，可能内容过大');
        ctx.artifactConsumed = true;
        return ok({ artifact, note: '文件将在本轮回复中发送' });
      }

      case 'send_direct_message': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        if (typeof ctx.sendDirectMessage !== 'function') return fail('私聊服务暂不可用');
        const result = await ctx.sendDirectMessage(clip(args.name, 40), clip(args.text, 800));
        ctx.writeConsumed = true;
        return result?.sent ? ok({ sent: true, conversationId: result.conversationId }) : ok(result || { sent: false });
      }

      case 'add_friend': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        if (typeof ctx.addFriend !== 'function') return fail('好友服务暂不可用');
        const result = ctx.addFriend(clip(args.name, 40), clip(args.note, 120));
        ctx.writeConsumed = true;
        return result?.ok ? ok(result) : fail(result?.error || '添加好友失败');
      }

      case 'accept_friend': {
        if (ctx.writeConsumed) return fail('本轮最多执行一项外部操作');
        if (typeof ctx.acceptFriend !== 'function') return fail('好友服务暂不可用');
        const result = ctx.acceptFriend(clip(args.name, 40));
        ctx.writeConsumed = true;
        return result?.ok ? ok(result) : fail(result?.error || '通过好友申请失败');
      }

      case 'update_memory': {
        if (typeof ctx.updateMemory !== 'function') return fail('记忆服务暂不可用');
        const section = ['长期事实', '关系与偏好', '近期事件', '承诺与待办'].includes(args.section)
          ? args.section : '长期事实';
        const line = clip(args.line, 200);
        if (!line) return fail('记忆内容不能为空');
        ctx.updateMemory(section, line);
        return ok({ remembered: line, section });
      }

      case 'search_history': {
        if (typeof ctx.searchHistory !== 'function') return fail('历史检索暂不可用');
        const limit = Math.min(10, Math.max(1, Number(args.limit) || 6));
        const messages = ctx.searchHistory(clip(args.query, 80), limit);
        return ok({ messages });
      }

      default:
        return fail(`未知工具 ${name}`);
    }
  } catch (error) {
    return fail(`工具执行失败：${error.message}`);
  }
}
