import { useEffect, useMemo, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  Aperture,
  ArrowUpRight,
  Bell,
  Briefcase,
  CalendarDays,
  ClipboardCheck,
  Clock3,
  Command,
  HardDrive,
  LayoutGrid,
  LogOut,
  Megaphone,
  Menu,
  MessageSquare,
  Moon,
  MoreHorizontal,
  Play,
  ScrollText,
  Search,
  Settings,
  ShieldCheck,
  Sun,
  UserCog,
  Users,
  Video,
  Wrench,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import type { Announcement, SearchResult } from '../types';
import { Avatar, Btn, ConfirmDialog, IconBtn, Modal, Tag, ToastViewport } from './UI';
import { formatDateTime, relativeTime } from '../utils';

const NAV = [
  { to: '/chat', label: '消息', icon: MessageSquare, index: '01' },
  { to: '/contacts', label: '通讯录', icon: Users, index: '02' },
  { to: '/workbench', label: '工作台', icon: LayoutGrid, index: '03' },
  { to: '/videos', label: '维科视频', icon: Play, index: '04' },
  { to: '/moments', label: '朋友圈', icon: Aperture, index: '05' },
  { to: '/drive', label: '云盘', icon: HardDrive, index: '06' },
  { to: '/calendar', label: '日程', icon: CalendarDays, index: '07' }
];

const OFFICE_ITEMS = [
  { to: '/attendance', label: '考勤', icon: Clock3 },
  { to: '/approvals', label: '审批', icon: ClipboardCheck },
  { to: '/documents', label: '公文', icon: ScrollText },
  { to: '/announcements', label: '公告', icon: Megaphone },
  { to: '/meetings', label: '会议', icon: Video }
];

const SYSTEM_BASE = [
  { to: '/hr', label: '人事', icon: UserCog },
  { to: '/tools', label: '工具', icon: Wrench }
];

const SECTION_LABEL: Record<string, string> = {
  '/chat': '消息中心',
  '/contacts': '组织与通讯录',
  '/workbench': '工作台',
  '/moments': '企业朋友圈',
  '/videos': '维科视频',
  '/drive': '云端存储',
  '/calendar': '日程与待办',
  '/attendance': '考勤管理',
  '/approvals': '审批中心',
  '/documents': '公文流转',
  '/announcements': '公告系统',
  '/meetings': '会议协同',
  '/hr': '人事管理',
  '/tools': '工具箱',
  '/settings': '设置',
  '/admin': '管理后台'
};

export default function Layout() {
  const { data, me, theme, toggleTheme, logout, wsState, markNotificationRead, refresh, confirm } = useApp();
  const location = useLocation();
  const navigate = useNavigate();
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [noticeOpen, setNoticeOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [moreOpen, setMoreOpen] = useState(false);
  const [railMenu, setRailMenu] = useState<{ kind: 'office' | 'system'; top: number } | null>(null);
  const noticeRef = useRef<HTMLDivElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  const unread = data?.notifications.filter((n) => !n.read).length || 0;
  const section = SECTION_LABEL[Object.keys(SECTION_LABEL).find((key) => location.pathname.startsWith(key)) || ''] || 'WEPO';
  const immersive = /^\/chat\/[^/]+/.test(location.pathname) || /^\/meetings\/[^/]+/.test(location.pathname);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setPaletteOpen((prev) => !prev);
      }
      if (event.key === 'Escape') {
        setNoticeOpen(false);
        setMenuOpen(false);
        setPaletteOpen(false);
        setMoreOpen(false);
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  useEffect(() => {
    const onClick = (event: MouseEvent) => {
      if (noticeRef.current && !noticeRef.current.contains(event.target as Node)) setNoticeOpen(false);
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) setMenuOpen(false);
    };
    document.addEventListener('mousedown', onClick);
    return () => document.removeEventListener('mousedown', onClick);
  }, []);

  useEffect(() => {
    setNoticeOpen(false);
    setMenuOpen(false);
    setMoreOpen(false);
  }, [location.pathname]);

  if (!data || !me) return null;

  const systemItems = [
    ...SYSTEM_BASE,
    ...(me.role === 'admin' || me.role === 'exec'
      ? [{ to: '/admin', label: '管理', icon: ShieldCheck }]
      : []),
    { to: '/settings', label: '设置', icon: Settings }
  ];
  const officeActive = OFFICE_ITEMS.some((item) => location.pathname.startsWith(item.to));
  const systemActive = systemItems.some((item) => location.pathname.startsWith(item.to));
  const menuItems = railMenu?.kind === 'office' ? OFFICE_ITEMS : systemItems;

  return (
    <div className={`shell${immersive ? ' immersive' : ''}`}>
      <aside className="rail">
        <NavLink to="/workbench" className="rail-brand" aria-label="WEPO 工作台">
          <img className="rail-logo" src="/wepo-mark.png" alt="WEPO" />
          <span className="rail-word">WEPO</span>
        </NavLink>

        <nav className="rail-nav">
          {NAV.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) => `rail-item${isActive ? ' active' : ''}`}
              title={item.label}
            >
              <item.icon size={19} strokeWidth={1.6} />
              <span>{item.label}</span>
              <em>{item.index}</em>
            </NavLink>
          ))}
          <div className="rail-divider" />
          <button
            type="button"
            className={`rail-item rail-group${officeActive ? ' group-active' : ''}`}
            title="办公"
            onClick={(event) => {
              const top = event.currentTarget.getBoundingClientRect().top;
              setRailMenu((prev) => (prev?.kind === 'office' ? null : { kind: 'office', top }));
            }}
          >
            <Briefcase size={19} strokeWidth={1.6} />
            <span>办公</span>
          </button>
          <button
            type="button"
            className={`rail-item rail-group${systemActive ? ' group-active' : ''}`}
            title="更多"
            onClick={(event) => {
              const top = event.currentTarget.getBoundingClientRect().top;
              setRailMenu((prev) => (prev?.kind === 'system' ? null : { kind: 'system', top }));
            }}
          >
            <MoreHorizontal size={19} strokeWidth={1.6} />
            <span>更多</span>
          </button>
        </nav>

        <div className="rail-bottom">
          <IconBtn label={theme === 'light' ? '切换到深色' : '切换到浅色'} onClick={toggleTheme}>
            {theme === 'light' ? <Moon size={17} /> : <Sun size={17} />}
          </IconBtn>
          <NavLink to="/settings" className="rail-avatar" title="设置">
            <Avatar name={me.name} id={me.id} size={34} online />
          </NavLink>
        </div>
      </aside>

      {railMenu ? (
        <>
          <div className="rail-menu-backdrop" onClick={() => setRailMenu(null)} />
          <motion.div
            className="rail-flyout"
            style={{
              top: Math.max(
                80,
                Math.min(railMenu.top, (typeof window === 'undefined' ? 900 : window.innerHeight) - 380)
              )
            }}
            initial={{ opacity: 0, x: -8 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="rail-flyout-head">
              <span className="eyebrow">{railMenu.kind === 'office' ? 'WORK / 办公' : 'SYSTEM / 系统'}</span>
              <strong>{railMenu.kind === 'office' ? '日常办公' : '更多工具'}</strong>
            </div>
            {menuItems.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                className={({ isActive }) => `rail-flyout-item${isActive ? ' active' : ''}`}
                onClick={() => setRailMenu(null)}
              >
                <item.icon size={16} />
                <span>{item.label}</span>
                <ArrowUpRight size={12} />
              </NavLink>
            ))}
          </motion.div>
        </>
      ) : null}

      <div className="shell-main">
        <header className="topbar">
          <div className="topbar-left">
            <span className="mono topbar-brand">WEPO / INTERNAL OS</span>
            <span className="topbar-sep" />
            <strong>{section}</strong>
          </div>
          <div className="topbar-right">
            <button className="search-trigger" onClick={() => setPaletteOpen(true)}>
              <Search size={15} />
              <span>搜索消息、文件、公文</span>
              <kbd>
                <Command size={11} />K
              </kbd>
            </button>
            <span className={`ws-state ${wsState}`} title={wsState === 'online' ? '实时连接正常' : '正在重连'}>
              <i />
              {wsState === 'online' ? 'LIVE' : 'SYNC'}
            </span>
            <div className="popover-wrap" ref={noticeRef}>
              <IconBtn label="通知" onClick={() => setNoticeOpen((prev) => !prev)} active={noticeOpen}>
                <Bell size={17} />
                {unread > 0 ? <b className="badge-count">{unread > 99 ? '99+' : unread}</b> : null}
              </IconBtn>
              <AnimatePresence>
                {noticeOpen ? (
                  <motion.div
                    className="popover notice-pop"
                    initial={{ opacity: 0, y: -6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -4 }}
                    transition={{ duration: 0.18 }}
                  >
                    <div className="popover-head">
                      <div>
                        <span className="eyebrow">NOTIFICATIONS</span>
                        <strong>通知</strong>
                      </div>
                      <div className="row" style={{ gap: 4 }}>
                        <Tag tone="acid">{unread} 未读</Tag>
                        {unread > 0 ? (
                          <button
                            className="btn btn-quiet btn-sm"
                            onClick={async () => {
                              await api.post('/api/notifications/read-all');
                              await refresh();
                            }}
                          >
                            全部已读
                          </button>
                        ) : null}
                      </div>
                    </div>
                    <div className="notice-list">
                      {data.notifications.length === 0 ? <p className="muted pad">暂无通知</p> : null}
                      {data.notifications.slice(0, 12).map((notice) => (
                        <button
                          key={notice.id}
                          className={`notice-item${notice.read ? '' : ' is-unread'}`}
                          onClick={() => {
                            markNotificationRead(notice);
                            setNoticeOpen(false);
                            if (notice.link) navigate(notice.link);
                          }}
                        >
                          <i className="notice-dot" />
                          <div>
                            <strong>{notice.title}</strong>
                            <p>{notice.body}</p>
                            <span className="mono">{relativeTime(notice.createdAt)}</span>
                          </div>
                        </button>
                      ))}
                    </div>
                  </motion.div>
                ) : null}
              </AnimatePresence>
            </div>
            <div className="popover-wrap" ref={menuRef}>
              <button className="user-trigger" onClick={() => setMenuOpen((prev) => !prev)}>
                <Avatar name={me.name} id={me.id} size={30} />
                <span>
                  <strong>{me.name}</strong>
                  <em>{me.title.split('·')[0]}</em>
                </span>
              </button>
              <AnimatePresence>
                {menuOpen ? (
                  <motion.div
                    className="popover user-pop"
                    initial={{ opacity: 0, y: -6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -4 }}
                    transition={{ duration: 0.18 }}
                  >
                    <div className="user-pop-head">
                      <Avatar name={me.name} id={me.id} size={44} />
                      <div>
                        <strong>{me.name}</strong>
                        <span>{me.title}</span>
                        <em className="mono">{me.employeeNo}</em>
                      </div>
                    </div>
                    <button onClick={() => navigate('/settings')}>
                      <Settings size={15} /> 个人设置
                    </button>
                    <button onClick={() => navigate('/contacts?u=' + me.id)}>
                      <Users size={15} /> 我的资料卡
                    </button>
                    <button className="danger" onClick={() => confirm({
                      title: '退出当前账号？',
                      message: '退出后需要重新输入账号密码，未发送的草稿和本地未保存内容可能丢失。',
                      confirmText: '退出登录',
                      danger: true,
                      onConfirm: logout
                    })}>
                      <LogOut size={15} /> 退出登录
                    </button>
                  </motion.div>
                ) : null}
              </AnimatePresence>
            </div>
          </div>
        </header>

        <main className="shell-content">
          <AnimatePresence mode="wait" initial={false}>
            <motion.div
              key={location.pathname}
              className="route-view"
              initial={{ opacity: 0, y: 10 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.24, ease: [0.16, 1, 0.3, 1] }}
            >
              <Outlet />
            </motion.div>
          </AnimatePresence>
        </main>
      </div>

      <AnimatePresence>
        {moreOpen ? (
          <motion.div
            className="mobile-more"
            initial={{ opacity: 0, y: 12 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 10 }}
            transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
          >
            {[{ to: '/calendar', label: '日程', icon: CalendarDays }, ...OFFICE_ITEMS, ...systemItems].map((item) => (
              <NavLink key={item.to} to={item.to} className="mobile-more-item">
                <item.icon size={16} />
                <span>{item.label}</span>
              </NavLink>
            ))}
          </motion.div>
        ) : null}
      </AnimatePresence>

      <nav className="mobile-nav">
        {NAV.slice(0, 5).map((item) => (
          <NavLink key={item.to} to={item.to} className={({ isActive }) => (isActive ? 'active' : '')}>
            <item.icon size={24} strokeWidth={1.7} />
            <span>{item.label}</span>
          </NavLink>
        ))}
        <button className={moreOpen ? 'active' : ''} onClick={() => setMoreOpen((prev) => !prev)}>
          <Menu size={24} strokeWidth={1.7} />
          <span>更多</span>
        </button>
      </nav>

      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} />
      <AnnouncementEntryModal />
      <ConfirmDialog />
      <ToastViewport />
    </div>
  );
}

function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [result, setResult] = useState<SearchResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [cursor, setCursor] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!open) {
      setQuery('');
      setResult(null);
      setCursor(0);
      return;
    }
    window.setTimeout(() => inputRef.current?.focus(), 60);
  }, [open]);

  useEffect(() => {
    setCursor(0);
  }, [query]);

  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    if (!trimmed) {
      setResult(null);
      return;
    }
    setLoading(true);
    const timer = window.setTimeout(() => {
      api
        .get<SearchResult>(`/api/search?q=${encodeURIComponent(trimmed)}`)
        .then(setResult)
        .catch(() => setResult(null))
        .finally(() => setLoading(false));
    }, 220);
    return () => window.clearTimeout(timer);
  }, [query, open]);

  const groups = useMemo(() => {
    if (!result) return [];
    return [
      { label: '联系人', items: result.contacts.map((u) => ({ id: u.id, title: u.name, desc: u.title, to: `/contacts?u=${u.id}` })) },
      { label: '消息', items: result.messages.map((m) => ({ id: m.id, title: m.content.slice(0, 42), desc: '会话记录', to: `/chat/${m.conversationId}` })) },
      { label: '公文', items: result.documents.map((d) => ({ id: d.id, title: d.title, desc: d.docNo, to: `/documents/${d.id}` })) },
      { label: '公告', items: result.announcements.map((a) => ({ id: a.id, title: a.title, desc: a.category, to: `/announcements/${a.id}` })) },
      { label: '文件', items: result.files.map((f) => ({ id: f.id, title: f.name, desc: f.type === 'folder' ? '文件夹' : '云盘文件', to: '/drive' })) },
      { label: '审批', items: result.approvals.map((a) => ({ id: a.id, title: a.title, desc: a.type, to: `/approvals/${a.id}` })) }
    ].filter((group) => group.items.length > 0);
  }, [result]);

  const flatItems = useMemo(() => groups.flatMap((group) => group.items), [groups]);

  return (
    <AnimatePresence>
      {open ? (
        <motion.div
          className="palette-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) onClose();
          }}
        >
          <motion.div
            className="palette"
            initial={{ y: -14, opacity: 0, scale: 0.99 }}
            animate={{ y: 0, opacity: 1, scale: 1 }}
            exit={{ y: -10, opacity: 0 }}
            transition={{ duration: 0.24, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="palette-input">
              <Search size={18} />
              <input
                ref={inputRef}
                value={query}
                placeholder="搜索消息、联系人、公文、公告、文件…"
                onChange={(event) => setQuery(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'ArrowDown') {
                    event.preventDefault();
                    setCursor((prev) => Math.min(prev + 1, Math.max(0, flatItems.length - 1)));
                  } else if (event.key === 'ArrowUp') {
                    event.preventDefault();
                    setCursor((prev) => Math.max(prev - 1, 0));
                  } else if (event.key === 'Enter') {
                    const item = flatItems[cursor];
                    if (item) {
                      navigate(item.to);
                      onClose();
                    }
                  }
                }}
              />
              {query ? (
                <IconBtn label="清空" onClick={() => setQuery('')}>
                  <X size={15} />
                </IconBtn>
              ) : (
                <kbd>ESC</kbd>
              )}
            </div>
            <div className="palette-body">
              {!query ? (
                <div className="palette-hint">
                  <span className="eyebrow">QUICK JUMP</span>
                  <div className="quick-grid">
                    {[
                      ['消息中心', '/chat'],
                      ['待我审批', '/approvals'],
                      ['公文流转', '/documents'],
                      ['考勤打卡', '/attendance'],
                      ['云端存储', '/drive'],
                      ['管理后台', '/admin']
                    ].map(([label, to]) => (
                      <button
                        key={to}
                        onClick={() => {
                          navigate(to);
                          onClose();
                        }}
                      >
                        {label}
                        <ArrowUpRight size={13} />
                      </button>
                    ))}
                  </div>
                </div>
              ) : loading ? (
                <p className="muted pad">正在检索…</p>
              ) : groups.length === 0 ? (
                <p className="muted pad">没有找到「{query}」相关结果</p>
              ) : (
                (() => {
                  let itemIndex = -1;
                  return groups.map((group) => (
                    <div key={group.label} className="palette-group">
                      <span className="eyebrow">{group.label}</span>
                      {group.items.map((item) => {
                        itemIndex += 1;
                        const activeIndex = itemIndex;
                        return (
                          <button
                            key={item.id}
                            className={`palette-item${cursor === activeIndex ? ' active' : ''}`}
                            onMouseEnter={() => setCursor(activeIndex)}
                            onClick={() => {
                              navigate(item.to);
                              onClose();
                            }}
                          >
                            <div>
                              <strong>{item.title}</strong>
                              <span>{item.desc}</span>
                            </div>
                            <ArrowUpRight size={14} />
                          </button>
                        );
                      })}
                    </div>
                  ));
                })()
              )}
            </div>
            <footer className="palette-foot">
              <span className="mono">↑↓ 浏览 · ENTER 打开 · ESC 关闭</span>
              <span className="mono">{formatDateTime(new Date().toISOString()).slice(0, -5)}</span>
            </footer>
          </motion.div>
        </motion.div>
      ) : null}
    </AnimatePresence>
  );
}

/** 进入应用时展示未读公告；支持“仅展示一次”与服务端已展示记录。 */
function AnnouncementEntryModal() {
  const { data, me, refresh } = useApp();
  const location = useLocation();
  const navigate = useNavigate();
  const [current, setCurrent] = useState<Announcement | null>(null);
  const shownRef = useRef<Set<string>>(new Set());

  useEffect(() => {
    if (!data || !me) return;
    if (location.pathname.startsWith('/announcements')) {
      setCurrent(null);
      return;
    }
    const candidate = [...data.announcements]
      .sort((a, b) => Number(b.pinned) - Number(a.pinned) || new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
      .find((item) => {
        if (item.showOnEntry === false || item.authorId === me.id || shownRef.current.has(item.id)) return false;
        if (item.showOnce !== false) return !(item.shownBy || []).includes(me.id) && !item.readBy.includes(me.id);
        try {
          return !sessionStorage.getItem(`wepo.announce.seen.${item.id}`);
        } catch {
          return true;
        }
      });
    setCurrent(candidate || null);
  }, [data?.announcements, me?.id, location.pathname]);

  const close = async (view: boolean) => {
    const item = current;
    if (!item) return;
    shownRef.current.add(item.id);
    if (item.showOnce === false) {
      try {
        sessionStorage.setItem(`wepo.announce.seen.${item.id}`, '1');
      } catch {
        /* 忽略隐私模式异常 */
      }
    }
    setCurrent(null);
    await Promise.allSettled([
      api.post(`/api/announcements/${item.id}/shown`),
      api.post(`/api/announcements/${item.id}/read`)
    ]);
    await refresh();
    if (view) navigate(`/announcements/${item.id}`);
  };

  return (
    <Modal
      open={Boolean(current)}
      onClose={() => close(false)}
      title="公告"
      subtitle={current ? `${current.category} · ${current.scope}` : ''}
      width={560}
      footer={
        <>
          <Btn variant="quiet" onClick={() => close(false)}>我知道了</Btn>
          <Btn variant="primary" onClick={() => close(true)}>查看公告</Btn>
        </>
      }
    >
      {current ? (
        <div style={{ display: 'grid', gap: 10 }}>
          <h3 style={{ margin: 0, fontSize: 20 }}>{current.title}</h3>
          <div className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>
            {formatDateTime(current.createdAt)}
          </div>
          <div style={{ maxHeight: 320, overflowY: 'auto', fontSize: 13, lineHeight: 1.8, whiteSpace: 'pre-wrap' }}>
            {current.content}
          </div>
        </div>
      ) : null}
    </Modal>
  );
}
