import { randomUUID } from 'node:crypto';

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

      default:
        return fail(`未知工具 ${name}`);
    }
  } catch (error) {
    return fail(`工具执行失败：${error.message}`);
  }
}
