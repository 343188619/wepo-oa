import { useCallback, useEffect, useMemo, useRef, useState, type PointerEvent as ReactPointerEvent, type ReactNode } from 'react';
import {
  ArrowUp,
  ArrowUpRight,
  ChevronDown,
  ExternalLink,
  Loader2,
  RotateCcw,
  SlidersHorizontal,
  Sparkles,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { desktop, type DesktopSettings } from '../desktop';
import { useDesktopSettings } from '../desktopClient';
import type { Approval, Message, Todo } from '../types';
import { Avatar } from './UI';
import { BlueVSeal } from './OfficialBadge';
import { DesktopResizeHandles } from './DesktopChrome';

const FALLBACK_TERMS = [
  '维科 AI 可依据你的指令提供信息查询、消息总结、提醒、起草与待办服务。',
  '你同意授权维科 AI 在你的账号权限范围内访问、读取、分析个人数据与相关办公数据。',
  '涉及发送消息、审批、加好友等操作，以你的明确指令为准。'
];

type FeedKind = 'approval' | 'todo' | 'schedule' | 'announcement' | 'document' | 'notice' | 'friend';

interface FeedItem {
  id: string;
  kind: FeedKind;
  title: string;
  meta: string;
  route: string;
}

function fmtDue(due?: string) {
  if (!due) return '无截止';
  const date = new Date(due);
  if (Number.isNaN(date.getTime())) return due;
  const now = new Date();
  const target = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const diff = Math.round((target - today) / 86400000);
  if (diff < 0) return `逾期 ${Math.abs(diff)} 天`;
  if (diff === 0) return '今天截止';
  if (diff === 1) return '明天截止';
  return `${date.getMonth() + 1}月${date.getDate()}日截止`;
}

function fmtSchedule(ms: number) {
  const date = new Date(ms);
  const now = new Date();
  const hhmm = `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
  if (date.toDateString() === now.toDateString()) return `今天 ${hhmm}`;
  const tomorrow = new Date(now.getTime() + 86400000);
  if (date.toDateString() === tomorrow.toDateString()) return `明天 ${hhmm}`;
  return `${date.getMonth() + 1}月${date.getDate()}日 ${hhmm}`;
}

function formatClock(iso?: string) {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

function renderInline(text: string, keyPrefix: string): ReactNode[] {
  const nodes: ReactNode[] = [];
  const pattern = /(\*\*[^*]+\*\*|`[^`]+`)/g;
  let last = 0;
  let match: RegExpExecArray | null;
  let index = 0;
  while ((match = pattern.exec(text))) {
    if (match.index > last) nodes.push(text.slice(last, match.index));
    const token = match[0];
    if (token.startsWith('**')) nodes.push(<strong key={`${keyPrefix}-b${index}`}>{token.slice(2, -2)}</strong>);
    else nodes.push(<code key={`${keyPrefix}-c${index}`}>{token.slice(1, -1)}</code>);
    index += 1;
    last = pattern.lastIndex;
  }
  if (last < text.length) nodes.push(text.slice(last));
  return nodes;
}

function renderMarkdown(content: string): ReactNode[] {
  const lines = String(content || '').replace(/\r\n/g, '\n').split('\n');
  const blocks: ReactNode[] = [];
  let listItems: string[] = [];
  let codeLines: string[] = [];
  let inCode = false;

  const flushList = () => {
    if (listItems.length > 0) {
      const key = `ul-${blocks.length}`;
      blocks.push(
        <ul key={key}>
          {listItems.map((item, i) => (
            <li key={`${key}-${i}`}>{renderInline(item, `${key}-${i}`)}</li>
          ))}
        </ul>
      );
      listItems = [];
    }
  };
  const flushCode = () => {
    if (codeLines.length > 0 || inCode) {
      blocks.push(<pre key={`pre-${blocks.length}`}>{codeLines.join('\n')}</pre>);
      codeLines = [];
    }
  };

  lines.forEach((raw, lineIndex) => {
    const line = raw.trimEnd();
    if (/^\s*```/.test(line)) {
      if (inCode) {
        flushCode();
        inCode = false;
      } else {
        flushList();
        inCode = true;
      }
      return;
    }
    if (inCode) {
      codeLines.push(raw);
      return;
    }
    if (/^\s*[-*]\s+/.test(line) || /^\s*\d+[.)]\s+/.test(line)) {
      listItems.push(line.replace(/^\s*([-*]|\d+[.)])\s+/, ''));
      return;
    }
    flushList();
    if (!line.trim()) return;
    if (/^#{1,4}\s+/.test(line)) {
      blocks.push(<h5 key={`h-${lineIndex}`}>{renderInline(line.replace(/^#{1,4}\s+/, ''), `h-${lineIndex}`)}</h5>);
      return;
    }
    if (/^>\s?/.test(line)) {
      blocks.push(<blockquote key={`q-${lineIndex}`}>{renderInline(line.replace(/^>\s?/, ''), `q-${lineIndex}`)}</blockquote>);
      return;
    }
    blocks.push(<p key={`p-${lineIndex}`}>{renderInline(line, `p-${lineIndex}`)}</p>);
  });
  flushList();
  if (inCode) flushCode();
  return blocks;
}

/**
 * 独立悬浮助手窗口（/desktop-assistant）：
 * 无边框、始终置顶，独立于客户端主窗口；关闭主窗口后仍可悬浮。
 * 克制精致的紧凑卡片：WEPO 标识 + 维科生态协会 + 姓名/部门/职务 + 常任理事会官方认证蓝 V 徽章 + 待办数据 + AI 助手。
 */
export default function FloatingAssistantWindow() {
  const bridge = desktop();
  const { data, me, toast, refresh, wsState, aiStreams, typing } = useApp();
  const { settings, updateSettings } = useDesktopSettings();

  const [view, setView] = useState<'compact' | 'ai'>('compact');
  const [filter, setFilter] = useState<'all' | FeedKind>('all');
  const [tuneOpen, setTuneOpen] = useState(false);
  const [consent, setConsent] = useState<boolean | null>(null);
  const [terms, setTerms] = useState<string[]>([]);
  const [consentBusy, setConsentBusy] = useState(false);
  const [prompts, setPrompts] = useState<string[]>([]);
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const [optimistic, setOptimistic] = useState('');
  const [, setMinuteTick] = useState(0);

  const tuneRef = useRef<HTMLDivElement>(null);
  const bodyRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  // 独立窗口：初始化紧凑几何，并监听主窗口登录态变化（localStorage 同源共享）
  useEffect(() => {
    if (!bridge) return;
    void bridge.setAssistantExpanded(false).catch(() => {});
    document.documentElement.classList.add('wepo-assistant-window');
    document.documentElement.classList.remove('wepo-cold-boot');
  }, [bridge]);

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === 'wepo.token') window.location.reload();
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  useEffect(() => {
    const timer = window.setInterval(() => setMinuteTick((value) => value + 1), 60000);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    if (!tuneOpen) return undefined;
    const onDown = (event: MouseEvent) => {
      if (tuneRef.current && !tuneRef.current.contains(event.target as Node)) setTuneOpen(false);
    };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, [tuneOpen]);

  // AI 条款与快捷指令
  useEffect(() => {
    if (view !== 'ai') return undefined;
    let cancelled = false;
    setConsent(null);
    api
      .get<{ agreed: boolean; terms?: string[] }>('/api/assistant/consent')
      .then((result) => {
        if (cancelled) return;
        setConsent(Boolean(result?.agreed));
        setTerms(Array.isArray(result?.terms) && result.terms.length > 0 ? result.terms : FALLBACK_TERMS);
      })
      .catch(() => {
        if (!cancelled) {
          setConsent(true);
          setTerms(FALLBACK_TERMS);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [view]);

  useEffect(() => {
    if (view !== 'ai' || consent !== true) return undefined;
    let cancelled = false;
    api
      .get<{ prompts?: string[] }>('/api/assistant/quick-prompts')
      .then((result) => {
        if (cancelled) return;
        const list = Array.isArray(result?.prompts)
          ? result.prompts.filter((item) => typeof item === 'string' && item.trim())
          : [];
        setPrompts(list.slice(0, 5));
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [view, consent]);

  const deptName = useMemo(() => {
    if (!data || !me) return '';
    return data.departments.find((dept) => dept.id === me.deptId)?.name || '';
  }, [data?.departments, me?.deptId]);

  const pendingApprovals = useMemo<Approval[]>(() => {
    if (!data || !me) return [];
    return data.approvals
      .filter((approval) => {
        if (approval.status !== 'pending') return false;
        const step = approval.steps.find((item) => item.status === 'current' || item.status === 'pending');
        return step?.approverId === me.id || me.role === 'admin';
      })
      .sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || '')));
  }, [data?.approvals, me?.id, me?.role]);

  const openTodos = useMemo<Todo[]>(() => {
    if (!data) return [];
    const rank: Record<string, number> = { high: 0, medium: 1, low: 2 };
    return data.todos
      .filter((todo) => !todo.done)
      .sort((a, b) => (rank[a.priority] ?? 1) - (rank[b.priority] ?? 1) || String(a.due || '').localeCompare(String(b.due || '')));
  }, [data?.todos]);

  const schedule = useMemo(() => {
    if (!data || !me) return [] as Array<{ id: string; title: string; start: number; meta: string; kind: 'event' | 'meeting' }>;
    const nowMs = Date.now();
    const entries: Array<{ id: string; title: string; start: number; meta: string; kind: 'event' | 'meeting' }> = [];
    (data.events || []).forEach((ev) => {
      const start = new Date(ev.start).getTime();
      const end = new Date(ev.end).getTime();
      if (Number.isNaN(start)) return;
      if (!(Number.isNaN(end) ? start >= nowMs : end >= nowMs)) return;
      entries.push({ id: `e-${ev.id}`, title: ev.title, start, meta: ev.location || ev.type || '日程', kind: 'event' });
    });
    (data.meetings || []).forEach((meeting) => {
      const start = new Date(meeting.start).getTime();
      if (Number.isNaN(start) || meeting.status === 'ended') return;
      const involved = meeting.hostId === me.id || (meeting.participants || []).includes(me.id);
      if (!involved) return;
      const duration = Number(meeting.duration) || 0;
      if (start + duration * 60000 < nowMs) return;
      entries.push({ id: `m-${meeting.id}`, title: meeting.title, start, meta: meeting.mode === 'audio' ? '语音会议' : '视频会议', kind: 'meeting' });
    });
    return entries.sort((a, b) => a.start - b.start).slice(0, 3);
  }, [data?.events, data?.meetings, me?.id]);

  const unreadMessages = useMemo(
    () => Object.values(data?.unreadCounts || {}).reduce((sum, value) => sum + (Number(value) || 0), 0),
    [data?.unreadCounts]
  );
  const unreadTodoList = useMemo(() => (data?.notifications || []).filter((item) => !item.read), [data?.notifications]);
  const unreadNotices = unreadTodoList.length;
  const unreadAnnouncementList = useMemo(
    () =>
      (data?.announcements || [])
        .filter((item) => !(item.readBy || []).includes(me?.id || ''))
        .sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || ''))),
    [data?.announcements, me?.id]
  );
  const unreadAnnouncements = unreadAnnouncementList.length;
  const pendingDocuments = useMemo(
    () =>
      (data?.documents || [])
        .filter((doc) => (doc.steps || []).some((step) => step.status === 'current' && step.userId === me?.id))
        .sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || ''))),
    [data?.documents, me?.id]
  );
  const onlineColleagues = useMemo(
    () => (data?.users || []).filter((user) => user.online && user.role !== 'bot').length,
    [data?.users]
  );
  const incomingFriendRequests = useMemo(
    () => (data?.friendRequests || []).filter((item) => item.direction === 'incoming' && item.status === 'pending'),
    [data?.friendRequests]
  );
  const attendanceRecord = useMemo(() => {
    if (!data || !me) return null;
    const now = new Date();
    const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    const mine = (data.attendance || []).filter((item) => item.userId === me.id);
    return mine.find((item) => String(item.date || '').slice(0, 10) === today) || null;
  }, [data?.attendance, me?.id]);

  const feedAll = useMemo<FeedItem[]>(() => {
    if (!data || !me) return [];
    const list: FeedItem[] = [];
    const shortDate = (iso?: string) => {
      if (!iso) return '';
      const date = new Date(iso);
      if (Number.isNaN(date.getTime())) return '';
      return `${date.getMonth() + 1}月${date.getDate()}日`;
    };
    pendingApprovals.forEach((approval) => {
      const applicant = data.users.find((user) => user.id === approval.applicantId)?.name || '同事';
      list.push({
        id: `a-${approval.id}`,
        kind: 'approval',
        title: approval.title,
        meta: `待审批 · ${applicant} · ${approval.type}${approval.amount ? ` · ¥${Number(approval.amount).toLocaleString()}` : ''}`,
        route: `/approvals/${approval.id}`
      });
    });
    openTodos.forEach((todo) => {
      const priority = todo.priority === 'high' ? '紧急' : todo.priority === 'low' ? '低' : '普通';
      list.push({
        id: `t-${todo.id}`,
        kind: 'todo',
        title: todo.title,
        meta: `待处理 · ${fmtDue(todo.due)} · ${priority}`,
        route: '/calendar'
      });
    });
    schedule.forEach((entry) => {
      list.push({
        id: `s-${entry.id}`,
        kind: 'schedule',
        title: entry.title,
        meta: `日程 · ${fmtSchedule(entry.start)} · ${entry.meta}`,
        route: entry.kind === 'meeting' ? `/meetings/${entry.id.replace(/^m-/, '')}` : '/calendar'
      });
    });
    unreadAnnouncementList.forEach((announcement) => {
      list.push({
        id: `n-${announcement.id}`,
        kind: 'announcement',
        title: announcement.title,
        meta: `待阅公告 · ${announcement.category || '公告'} · ${shortDate(announcement.createdAt)}`,
        route: `/announcements/${announcement.id}`
      });
    });
    pendingDocuments.forEach((doc) => {
      list.push({
        id: `d-${doc.id}`,
        kind: 'document',
        title: doc.title,
        meta: `待办公文 · ${doc.type || '公文'}${doc.docNo ? ` · ${doc.docNo}` : ''}`,
        route: `/documents/${doc.id}`
      });
    });
    unreadTodoList.slice(0, 6).forEach((notice) => {
      list.push({
        id: `o-${notice.id}`,
        kind: 'notice',
        title: notice.title,
        meta: `未读通知${notice.body ? ` · ${notice.body}` : ''}`,
        route: notice.link || '/notifications'
      });
    });
    incomingFriendRequests.forEach((request) => {
      list.push({
        id: `f-${request.id}`,
        kind: 'friend',
        title: `来自 ${request.fromUser?.name || '同事'} 的好友申请`,
        meta: `好友申请 · ${request.message || '请求添加你为好友'}`,
        route: '/contacts'
      });
    });
    return list;
  }, [data, me, pendingApprovals, openTodos, schedule, unreadAnnouncementList, pendingDocuments, unreadTodoList, incomingFriendRequests]);

  const feed = useMemo<FeedItem[]>(
    () => (filter === 'all' ? feedAll : feedAll.filter((item) => item.kind === filter)),
    [feedAll, filter]
  );

  const feedCounts = useMemo(() => {
    const counts: Record<string, number> = { all: feedAll.length };
    feedAll.forEach((item) => {
      counts[item.kind] = (counts[item.kind] || 0) + 1;
    });
    return counts;
  }, [feedAll]);

  const aiConv = useMemo(
    () => data?.conversations.find((conv) => conv.ai === true || (conv.memberIds || []).includes('bot')),
    [data?.conversations]
  );
  const rawMessages = useMemo(() => {
    if (!data || !aiConv) return [] as Message[];
    return (data.messages || [])
      .filter((message) => message.conversationId === aiConv.id && message.type !== 'system' && !message.recalled)
      .slice(-40);
  }, [data?.messages, aiConv?.id]);
  const streamText = aiConv ? aiStreams[aiConv.id] || '' : '';
  const botTyping = Boolean(
    aiConv &&
      typing &&
      typing.conversationId === aiConv.id &&
      (typing.userId === 'bot' || String(typing.name || '').includes('AI'))
  );

  const scrollAiBody = useCallback(() => {
    const body = bodyRef.current;
    if (body) body.scrollTop = body.scrollHeight;
  }, []);

  useEffect(() => {
    if (view === 'ai') scrollAiBody();
  }, [view, rawMessages.length, streamText, botTyping, optimistic, consent, scrollAiBody]);

  useEffect(() => {
    if (optimistic && rawMessages.some((message) => message.senderId === me?.id && message.content === optimistic)) {
      setOptimistic('');
    }
  }, [rawMessages, optimistic, me?.id]);

  if (!bridge) {
    return <div className="faw-boot">WEPO 悬浮助手仅可在 Windows 客户端中使用</div>;
  }
  if (!me || !data) {
    return <div className="faw-boot" />;
  }

  const roleLabel = me.role === 'admin' ? '管理员' : me.role === 'exec' ? '高管' : me.role === 'manager' ? '主管' : '成员';
  const startDrag = (event: ReactPointerEvent<HTMLElement>) => {
    if (event.button !== 0) return;
    if ((event.target as Element).closest('button, a, input, textarea, select, [data-no-drag]')) return;
    event.preventDefault();
    bridge.startWindowDrag();
  };

  const openMain = (route: string) => {
    void bridge.openInMain(route).catch(() => {});
  };

  const closeAssistant = () => {
    setTuneOpen(false);
    void updateSettings({ assistantEnabled: false }).catch(() => {});
  };

  const switchView = (next: 'compact' | 'ai') => {
    setTuneOpen(false);
    setView(next);
    void bridge.setAssistantExpanded(next === 'ai').catch(() => {});
  };

  const agreeConsent = async () => {
    if (consentBusy) return;
    setConsentBusy(true);
    try {
      const result = await api.post<{ agreed: boolean; terms?: string[] }>('/api/assistant/consent', { agreed: true });
      setConsent(Boolean(result?.agreed ?? true));
      if (Array.isArray(result?.terms) && result.terms.length > 0) setTerms(result.terms);
    } catch (error: any) {
      toast('授权失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setConsentBusy(false);
    }
  };

  const buildContext = () => {
    const lines = [
      `当前时间：${new Date().toLocaleString('zh-CN', { hour12: false })}`,
      `当前用户：${me.name} · ${me.title}${deptName ? ' · ' + deptName : ''}`,
      `待我审批 ${pendingApprovals.length} 条：${pendingApprovals.slice(0, 5).map((item) => item.title).join('、') || '无'}`,
      `未完成待办 ${openTodos.length} 条：${openTodos.slice(0, 5).map((item) => item.title).join('、') || '无'}`,
      `未读消息 ${unreadMessages} 条，未读通知 ${unreadNotices} 条`
    ];
    return lines.join('\n').slice(0, 1600);
  };

  const send = async (override?: string) => {
    const text = String(typeof override === 'string' ? override : input).trim();
    if (!text || sending || !aiConv) return;
    if (consent !== true) {
      toast('请先同意 AI 助手条款', '同意服务条款并授权个人数据后才能使用 AI 助手', 'default');
      return;
    }
    setInput('');
    setSending(true);
    setOptimistic(text);
    try {
      await api.post(`/api/conversations/${aiConv.id}/messages`, {
        type: 'text',
        content: text,
        meta: {},
        replyTo: null,
        clientId: crypto.randomUUID(),
        mentions: [],
        assistantContext: buildContext()
      });
      if (wsState !== 'online') await refresh();
      if (inputRef.current) inputRef.current.style.height = 'auto';
    } catch (error: any) {
      setOptimistic('');
      setInput(text);
      toast('发送失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setSending(false);
    }
  };

  const opacityPercent = Math.round(settings.assistantOpacity * 100);
  const applyPreset = (w: number, h: number) => {
    void updateSettings({ assistantWidth: w, assistantHeight: h, assistantX: null, assistantY: null }).catch(() => {});
  };
  const showWelcome = consent === true && rawMessages.length === 0 && !streamText && !botTyping && !optimistic;

  return (
    <>
    <div className={`faw${view === 'ai' ? ' is-ai' : ''}`}>
      <div className="faw-top" onPointerDown={startDrag}>
        <span className="faw-brand">
          <img src="/wepo-mark.png" alt="WEPO" />
          <b>WEPO</b>
          <em>维科生态协会</em>
        </span>
        <span className="faw-top-right" data-no-drag>
          <span className="faw-live" title="实时在线">
            <i />
          </span>
          {view === 'compact' ? (
            <button
              type="button"
              className={`faw-icon${tuneOpen ? ' is-active' : ''}`}
              title="外观与尺寸"
              onClick={() => setTuneOpen((value) => !value)}
            >
              <SlidersHorizontal size={12} />
            </button>
          ) : (
            <button type="button" className="faw-icon" title="收起为悬浮助手" onClick={() => switchView('compact')}>
              <ChevronDown size={14} />
            </button>
          )}
          <button type="button" className="faw-icon faw-icon-close" title="关闭悬浮助手" onClick={closeAssistant}>
            <X size={13} />
          </button>
        </span>
      </div>

      {view === 'compact' ? (
        <>
          <div className="faw-id" onPointerDown={startDrag}>
            <div className="faw-avatar">
              <Avatar name={me.name} id={me.id} size={36} online />
              <i />
            </div>
            <div className="faw-id-copy">
              <div className="faw-name">
                <strong>{me.name}</strong>
                {me.verified ? <BlueVSeal size={14} /> : null}
              </div>
              <div className="faw-role">
                <span>{me.title || roleLabel}</span>
                <i />
                <span>{deptName || '维科生态协会'}</span>
              </div>
            </div>
          </div>

          <div className="faw-verify" title="常任理事会官方认证">
            <BlueVSeal size={13} />
            <span>常任理事会 · 官方认证</span>
            <em>OFFICIAL VERIFIED</em>
          </div>

          <div className="faw-stats">
            <button type="button" onClick={() => openMain('/approvals')}>
              <b className={pendingApprovals.length > 0 ? 'is-accent' : ''}>{pendingApprovals.length}</b>
              <span>待审批</span>
            </button>
            <button type="button" onClick={() => openMain('/calendar')}>
              <b className={openTodos.length > 0 ? 'is-accent' : ''}>{openTodos.length}</b>
              <span>待处理</span>
            </button>
            <button type="button" onClick={() => openMain('/announcements')}>
              <b className={unreadAnnouncements > 0 ? 'is-accent' : ''}>{unreadAnnouncements}</b>
              <span>待阅公告</span>
            </button>
            <button type="button" onClick={() => openMain('/calendar')}>
              <b>{schedule.length}</b>
              <span>日程</span>
            </button>
          </div>

          <div className="faw-tabs">
            {(
              [
                ['all', '全部'],
                ['approval', '审批'],
                ['todo', '待办'],
                ['schedule', '日程'],
                ['announcement', '公告'],
                ['document', '公文'],
                ['notice', '通知'],
                ['friend', '好友']
              ] as Array<[string, string]>
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                className={filter === key ? 'is-active' : ''}
                onClick={() => setFilter(key as 'all' | FeedKind)}
              >
                {label}
                <b>{feedCounts[key] || 0}</b>
              </button>
            ))}
          </div>

          <div className="faw-list">
            {feed.length === 0 ? (
              <div className="faw-empty">
                <BlueVSeal size={18} />
                <span>{filter === 'all' ? '暂无待批、待办与待阅数据' : '该分类暂无待处理数据'}</span>
              </div>
            ) : (
              feed.map((item) => (
                <button key={item.id} type="button" className="faw-item" onClick={() => openMain(item.route)}>
                  <i className={`faw-item-dot is-${item.kind}`} />
                  <span className="faw-item-main">
                    <strong>{item.title}</strong>
                    <em>{item.meta}</em>
                  </span>
                  <ArrowUpRight size={11} />
                </button>
              ))
            )}
          </div>

          <div className="faw-overview">
            <button type="button" onClick={() => openMain('/chat')}>
              <span>未读</span>
              <b>{unreadMessages}</b>
            </button>
            <i />
            <button type="button" onClick={() => openMain('/notifications')}>
              <span>通知</span>
              <b>{unreadNotices}</b>
            </button>
            <i />
            <button type="button" onClick={() => openMain('/contacts')}>
              <span>在线</span>
              <b>{onlineColleagues}</b>
            </button>
            <i />
            <button type="button" onClick={() => openMain('/attendance')}>
              <span>考勤</span>
              <b className={attendanceRecord?.clockIn ? 'is-ok' : ''}>
                {attendanceRecord?.clockIn ? '已签到' : '未签到'}
              </b>
            </button>
          </div>

          <footer className="faw-foot">
            <span className="faw-foot-brand">WEPO · 维科生态协会</span>
            <button type="button" className="faw-ai-btn" onClick={() => switchView('ai')}>
              <Sparkles size={13} />
              <span>AI 助手</span>
              <ArrowUpRight size={12} />
            </button>
          </footer>

          {tuneOpen ? (
            <div className="faw-tune" ref={tuneRef} data-no-drag>
              <div className="faw-tune-head">
                <strong>外观与尺寸</strong>
                <span>{opacityPercent}%</span>
              </div>
              <label className="faw-slider">
                <span>透明度</span>
                <input
                  type="range"
                  min={35}
                  max={100}
                  step={1}
                  value={opacityPercent}
                  onChange={(event) => void updateSettings({ assistantOpacity: Number(event.target.value) / 100 })}
                />
              </label>
              <div className="faw-presets">
                <button type="button" onClick={() => applyPreset(232, 352)}>
                  简洁
                </button>
                <button type="button" onClick={() => applyPreset(248, 384)}>
                  标准
                </button>
                <button type="button" onClick={() => applyPreset(288, 448)}>
                  宽松
                </button>
              </div>
              <div className="faw-tune-actions">
                <button
                  type="button"
                  onClick={() => void updateSettings({ assistantX: null, assistantY: null, aiX: null, aiY: null })}
                >
                  <RotateCcw size={11} /> 重置位置
                </button>
                <button type="button" onClick={() => openMain('/desktop')}>
                  客户端设置
                </button>
              </div>
            </div>
          ) : null}
        </>
      ) : (
        <>
          <div className="faw-ai-head" onPointerDown={startDrag}>
            <div className="faw-ai-title">
              <span className="faw-ai-orb">
                <Sparkles size={14} />
              </span>
              <div>
                <strong>维科 AI 智能体</strong>
                <em className={botTyping || streamText ? 'is-thinking' : ''}>
                  <i />
                  {botTyping || streamText ? '正在思考与生成…' : '在线 · 智能协同就绪'}
                </em>
              </div>
            </div>
            <button
              type="button"
              className="faw-ai-open"
              data-no-drag
              onClick={() => {
                if (aiConv) openMain(`/chat/${aiConv.id}`);
              }}
            >
              消息中心 <ExternalLink size={11} />
            </button>
          </div>

          <div className="faw-ai-body" ref={bodyRef}>
            {consent === null ? (
              <div className="faw-ai-loading">
                <Loader2 size={15} className="spin" />
                <span>正在校验 AI 服务授权…</span>
              </div>
            ) : null}

            {consent === false ? (
              <div className="faw-consent">
                <div className="faw-consent-head">
                  <BlueVSeal size={22} />
                  <strong>使用维科 AI 前请同意服务条款</strong>
                </div>
                <div className="faw-terms">
                  {terms.map((term, index) => (
                    <p key={index}>
                      <b>{String(index + 1).padStart(2, '0')}</b>
                      <span>{term}</span>
                    </p>
                  ))}
                </div>
                <div className="faw-consent-actions">
                  <button type="button" className="faw-ghost" onClick={() => switchView('compact')}>
                    暂不同意
                  </button>
                  <button type="button" className="faw-primary" disabled={consentBusy} onClick={() => void agreeConsent()}>
                    {consentBusy ? '授权中…' : '同意并授权'}
                  </button>
                </div>
              </div>
            ) : null}

            {consent === true && showWelcome ? (
              <div className="faw-welcome">
                <div className="faw-welcome-seal">
                  <BlueVSeal size={26} />
                </div>
                <strong>你好，{me.name}</strong>
                <p>维科 AI 可为你查询、总结、起草与代办办公事项。</p>
                {prompts.length > 0 ? (
                  <div className="faw-prompt-list">
                    {prompts.slice(0, 4).map((prompt) => (
                      <button key={prompt} type="button" onClick={() => void send(prompt)}>
                        <span>{prompt}</span>
                        <ArrowUp size={11} />
                      </button>
                    ))}
                  </div>
                ) : null}
              </div>
            ) : null}

            {consent === true && !showWelcome ? (
              <div className="faw-messages">
                {rawMessages.map((message) => {
                  const isUser = message.senderId === me.id;
                  if (message.type !== 'text' && !isUser) return null;
                  return (
                    <div key={message.id} className={`faw-msg${isUser ? ' is-user' : ' is-bot'}`}>
                      {!isUser ? (
                        <span className="faw-msg-avatar">
                          <BlueVSeal size={14} />
                        </span>
                      ) : null}
                      <div className="faw-msg-main">
                        <div className="faw-msg-content">{isUser ? <p>{message.content}</p> : renderMarkdown(message.content)}</div>
                        <span className="faw-msg-time">
                          {isUser ? '我' : '维科 AI'} · {formatClock(message.createdAt)}
                        </span>
                      </div>
                    </div>
                  );
                })}
                {optimistic && !rawMessages.some((message) => message.senderId === me.id && message.content === optimistic) ? (
                  <div className="faw-msg is-user is-optimistic">
                    <div className="faw-msg-main">
                      <div className="faw-msg-content">
                        <p>{optimistic}</p>
                      </div>
                      <span className="faw-msg-time">我 · 发送中</span>
                    </div>
                  </div>
                ) : null}
                {streamText ? (
                  <div className="faw-msg is-bot is-streaming">
                    <span className="faw-msg-avatar">
                      <BlueVSeal size={14} />
                    </span>
                    <div className="faw-msg-main">
                      <div className="faw-msg-content">
                        {renderMarkdown(streamText)}
                        <i className="faw-cursor" />
                      </div>
                      <span className="faw-msg-time">维科 AI · 生成中</span>
                    </div>
                  </div>
                ) : null}
                {botTyping && !streamText ? (
                  <div className="faw-msg is-bot is-thinking">
                    <span className="faw-msg-avatar">
                      <BlueVSeal size={14} />
                    </span>
                    <div className="faw-thinking">
                      <i />
                      <i />
                      <i />
                      <span>正在分析并规划操作…</span>
                    </div>
                  </div>
                ) : null}
              </div>
            ) : null}
          </div>

          {consent === true ? (
            <footer className="faw-ai-foot">
              {prompts.length > 0 && !showWelcome ? (
                <div className="faw-ai-chips">
                  {prompts.slice(0, 4).map((prompt) => (
                    <button key={prompt} type="button" onClick={() => void send(prompt)}>
                      {prompt}
                    </button>
                  ))}
                </div>
              ) : null}
              <div className="faw-composer">
                <textarea
                  ref={inputRef}
                  rows={1}
                  value={input}
                  placeholder={aiConv ? '向维科 AI 下达指令…' : 'AI 会话尚未就绪'}
                  disabled={!aiConv}
                  onChange={(event) => {
                    setInput(event.target.value);
                    const el = event.currentTarget;
                    el.style.height = 'auto';
                    el.style.height = `${Math.min(84, el.scrollHeight)}px`;
                  }}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                      event.preventDefault();
                      void send();
                    }
                  }}
                />
                <button
                  type="button"
                  className="faw-send"
                  disabled={sending || !input.trim() || !aiConv}
                  onClick={() => void send()}
                  title="发送（Enter）"
                >
                  {sending ? <Loader2 size={13} className="spin" /> : <ArrowUp size={14} />}
                </button>
              </div>
            </footer>
          ) : null}
        </>
      )}
    </div>
    <DesktopResizeHandles />
    </>
  );
}
