import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Aperture,
  Bell,
  CalendarDays,
  Check,
  ClipboardCheck,
  Clock3,
  HardDrive,
  Megaphone,
  Sparkles,
  MessageSquare,
  ScrollText,
  Search,
  Settings,
  ShieldBan,
  ShieldCheck,
  UserCog,
  Users,
  Video,
  Wrench
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Avatar, Btn, Card, Empty, PageHead, SectionLabel, Tabs, Tag } from '../components/UI';
import { formatTime, greeting, relativeTime } from '../utils';

const APP_GROUPS = [
  {
    key: 'collab',
    title: '沟通协作',
    index: '01',
    items: [
      { label: '消息中心', desc: '单聊、群聊、万人群', to: '/chat', icon: MessageSquare },
      { label: '组织通讯录', desc: '部门、成员与账号状态', to: '/contacts', icon: Users },
      { label: '企业朋友圈', desc: '动态、互动、部门圈', to: '/moments', icon: Aperture },
      { label: '云端存储', desc: '个人盘与企业盘', to: '/drive', icon: HardDrive },
      { label: '视频会议', desc: '会议、直播、纪要', to: '/meetings', icon: Video },
      { label: '日程待办', desc: '日历、任务、提醒', to: '/calendar', icon: CalendarDays }
    ]
  },
  {
    key: 'workflow',
    title: '办公流程',
    index: '02',
    items: [
      { label: '考勤打卡', desc: '打卡、排班、假期', to: '/attendance', icon: Clock3 },
      { label: '审批中心', desc: '请假、报销、采购', to: '/approvals', icon: ClipboardCheck },
      { label: '公文流转', desc: '发文、收文、签报', to: '/documents', icon: ScrollText },
      { label: '公告系统', desc: '全员与部门公告', to: '/announcements', icon: Megaphone }
    ]
  },
  {
    key: 'people',
    title: '组织与人事',
    index: '03',
    items: [
      { label: '人事管理', desc: '档案、合同、绩效、招聘', to: '/hr', icon: UserCog },
      { label: 'AI 助手', desc: '待办梳理、公告总结与问答', to: '/assistant', icon: Sparkles },
      { label: '工具箱', desc: '扫一扫、收藏、传输助手', to: '/tools', icon: Wrench }
    ]
  },
  {
    key: 'system',
    title: '系统',
    index: '04',
    items: [
      { label: '通话记录', desc: '呼入呼出、未接与一键回电', to: '/calls', icon: MessageSquare },
      { label: '通知中心', desc: '审批、公告、@ 提及与系统通知', to: '/notifications', icon: Bell },
      { label: '黑名单', desc: '已拉黑成员管理，可随时解除', to: '/blacklist', icon: ShieldBan },
      { label: '帮助中心', desc: '使用指南、快捷键与常见问题', to: '/help', icon: Search },
      { label: '关于与协议', desc: '组织介绍、版本信息与协议条款', to: '/settings/about', icon: ShieldCheck },
      { label: '管理后台', desc: '成员、权限、审计', to: '/admin', icon: ShieldCheck, adminOnly: true },
      { label: '个人设置', desc: '隐私、安全、外观', to: '/settings', icon: Settings }
    ]
  }
];

export default function Workbench() {
  const { data, me, refresh, toast, appConfig } = useApp();
  const navigate = useNavigate();
  const [appQuery, setAppQuery] = useState('');
  const [mobileTab, setMobileTab] = useState<'apps' | 'notices' | 'more'>('apps');

  if (!data || !me) return null;
  const today = new Date();
  const todayKey = today.toDateString();

  const unread = data.messages.filter(
    (m) => m.senderId !== me.id && !m.readBy.includes(me.id) && !m.recalled
  ).length;
  const pending = data.approvals.filter(
    (a) =>
      a.status === 'pending' &&
      a.steps.some((s) => (s.status === 'current' || s.status === 'pending') && s.approverId === me.id)
  ).length;
  const todoCount = data.todos.filter((t) => !t.done).length;
  const meetingCount = data.meetings.filter(
    (m) => new Date(m.start).toDateString() === todayKey && m.status === 'upcoming'
  ).length;
  const stats = { unread, pending, todos: todoCount, meetings: meetingCount };
  const visibleGroups = APP_GROUPS.map((group) => ({
    ...group,
    items: group.items.filter(
      (app) =>
        (!app.adminOnly || me.role === 'admin' || me.role === 'exec') &&
        (!appQuery.trim() ||
          app.label.includes(appQuery.trim()) ||
          app.desc.includes(appQuery.trim()))
    )
  })).filter((group) => group.items.length > 0);

  const todayEvents = data.events
    .filter((event) => new Date(event.start).toDateString() === todayKey)
    .sort((a, b) => new Date(a.start).getTime() - new Date(b.start).getTime());

  const toggleTodo = async (todoId: string, done: boolean) => {
    try {
      await api.patch(`/api/todos/${todoId}`, { done });
      await refresh();
    } catch (error: any) {
      toast('更新失败', error.message, 'danger');
    }
  };

  const deptName = data.departments.find((d) => d.id === me.deptId)?.name || '';
  const hotEntries = (appConfig?.entries || []).filter(
    (item) => item && item.enabled !== false && (!appQuery.trim() || String(item.title || item.text || '').includes(appQuery.trim()))
  );
  const openHotEntry = (item: any) => {
    const link = String(item?.linkUrl || item?.url || item?.link || '');
    if (!link) return;
    if (/^https?:\/\//i.test(link)) window.open(link, '_blank', 'noreferrer');
    else navigate(link);
  };

  return (
    <div className={`page wb-tab-${mobileTab}`}>
      <section className="hero">
        <div className="hero-copy">
          <span className="eyebrow">WORKSPACE / 03 · {deptName}</span>
          <h1>
            {greeting()}，<em>{me.name}</em>
          </h1>
          <p>
            今天有 {stats.pending} 条审批、{stats.todos} 项待办与 {stats.meetings} 场会议。
            所有工作流都在 wepo 内闭环，不需要切换到其他系统。
          </p>
          <div className="row" style={{ gap: 8, marginTop: 4 }}>
            <Btn variant="primary" size="sm" onClick={() => navigate('/chat')}>进入消息</Btn>
            <Btn size="sm" onClick={() => navigate('/approvals')}>处理审批</Btn>
          </div>
        </div>
        <div className="hero-meta">
          <div className="hero-date">
            <strong>{today.getDate()}</strong>
            <span>{today.toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', weekday: 'long' })}</span>
          </div>
        </div>
      </section>

      <div className="stat-strip">
        {[
          [stats.unread, '未读消息', 'UNREAD'],
          [stats.pending, '待我审批', 'PENDING'],
          [stats.todos, '未完成待办', 'TODOS'],
          [stats.meetings, '今日会议', 'MEETINGS']
        ].map(([value, label, en]) => (
          <div className="stat-cell" key={String(en)}>
            <b>{String(value).padStart(2, '0')}</b>
            <span>{label} / {en}</span>
          </div>
        ))}
      </div>

      <div className="page-tabs">
        <Tabs
          items={[
            { key: 'apps', label: '应用' },
            { key: 'notices', label: '公告' },
            { key: 'more', label: '日程待办' }
          ]}
          value={mobileTab}
          onChange={(key) => setMobileTab(key as 'apps' | 'notices' | 'more')}
        />
      </div>

      <div className="workbench-grid">
        <div>
          <div className="wb-apps">
            <div className="between" style={{ marginBottom: 4 }}>
              <div className="conv-search" style={{ width: 270 }}>
                <Search size={13} />
                <input
                  value={appQuery}
                  onChange={(event) => setAppQuery(event.target.value)}
                  placeholder="搜索应用，例如：审批、会议、云盘"
                />
              </div>
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
                {visibleGroups.reduce((sum, group) => sum + group.items.length, 0)} APPS
              </span>
            </div>

            {visibleGroups.length === 0 ? (
              <Empty title="没有匹配的应用" desc="换个关键词试试" />
            ) : (
              visibleGroups.map((group) => (
                <div key={group.key}>
                  <SectionLabel index={group.index}>{group.title}</SectionLabel>
                  <div className="app-grid">
                    {group.items.map((app) => (
                      <button key={app.label} className="app-card" onClick={() => navigate(app.to)}>
                        <span className="app-icon">
                          <app.icon size={18} strokeWidth={1.5} />
                        </span>
                        <div>
                          <strong>{app.label}</strong>
                          <span>{app.desc}</span>
                        </div>
                      </button>
                    ))}
                  </div>
                </div>
              ))
            )}
            {hotEntries.length > 0 ? (
              <div>
                <SectionLabel index="05">运营入口</SectionLabel>
                <div className="app-grid">
                  {hotEntries.map((item, index) => (
                    <button key={String(item.id || index)} className="app-card hot-app-card" onClick={() => openHotEntry(item)}>
                      <span className="app-icon">
                        {item.imageUrl ? <img src={item.imageUrl} alt="" /> : <Megaphone size={18} strokeWidth={1.5} />}
                      </span>
                      <div>
                        <strong>{item.title || item.text || '活动'}</strong>
                        <span>{item.desc || item.content || '点击查看详情'}</span>
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            ) : null}
          </div>

          <div className="wb-notices">
            <SectionLabel index="05">最新公告</SectionLabel>
            <div style={{ display: 'grid', gap: 10 }}>
              {[...data.announcements]
                .sort((a, b) => Number(b.pinned) - Number(a.pinned) || new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
                .slice(0, 3)
                .map((item) => (
                  <Card key={item.id} hover onClick={() => navigate(`/announcements/${item.id}`)}>
                    <div className="between">
                      <div className="row" style={{ gap: 8 }}>
                        {item.pinned ? <Tag tone="acid">置顶</Tag> : null}
                        <Tag>{item.category}</Tag>
                        <strong style={{ fontSize: 15 }}>{item.title}</strong>
                      </div>
                      <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
                        {relativeTime(item.createdAt)}
                      </span>
                    </div>
                    <p className="muted" style={{ fontSize: 13, marginTop: 6, lineHeight: 1.7 }}>
                      {item.content.slice(0, 70)}…
                    </p>
                  </Card>
                ))}
            </div>
          </div>
        </div>

        <aside className="side-column wb-side">
          <Card>
            <SectionLabel index="A">今日日程</SectionLabel>
            {todayEvents.length === 0 ? (
              <Empty title="今天没有会议" desc="享受一段完整的专注时间" />
            ) : (
              <div className="agenda">
                {todayEvents.map((event) => (
                  <button key={event.id} className="agenda-item" style={{ border: 0, background: 'transparent', textAlign: 'left', width: '100%' }} onClick={() => navigate('/calendar')}>
                    <span className="agenda-time">{formatTime(event.start)}</span>
                    <div>
                      <strong>{event.title}</strong>
                      <span>{event.location} · {event.attendees.length} 人</span>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </Card>

          <Card>
            <SectionLabel index="B">我的待办</SectionLabel>
            {data.todos.filter((t) => !t.done).length === 0 ? (
              <Empty title="待办已清空" desc="今天的任务全部完成" />
            ) : (
              data.todos
                .filter((t) => !t.done)
                .slice(0, 6)
                .map((todo) => (
                  <div key={todo.id} className="todo-item">
                    <button className="todo-check" onClick={() => toggleTodo(todo.id, true)} aria-label="完成待办">
                      <Check size={9} />
                    </button>
                    <div className="grow">
                      <strong>{todo.title}</strong>
                      <span>{relativeTime(todo.due)} · {todo.related}</span>
                    </div>
                    {todo.priority === 'high' ? <Tag tone="danger">紧急</Tag> : null}
                  </div>
                ))
            )}
            <Btn size="sm" variant="quiet" onClick={() => navigate('/calendar')}>查看全部 →</Btn>
          </Card>

          <Card>
            <SectionLabel index="C">组织概览</SectionLabel>
            <div className="row" style={{ gap: 10, marginBottom: 10 }}>
              <Avatar name={me.name} id={me.id} size={38} online />
              <div className="grow">
                <strong style={{ fontSize: 14 }}>{me.name}</strong>
                <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{me.employeeNo} · {me.title}</div>
              </div>
            </div>
            <div className="side-stat"><span>组织成员</span><b>{data.users.filter((u) => u.role !== 'bot').length}</b></div>
            <div className="side-stat"><span>部门数量</span><b>{data.departments.length}</b></div>
            <div className="side-stat"><span>会话总数</span><b>{data.conversations.length}</b></div>
            <div className="side-stat"><span>云盘文件</span><b>{data.drive.filter((f) => f.type === 'file').length}</b></div>
          </Card>
        </aside>
      </div>
    </div>
  );
}
