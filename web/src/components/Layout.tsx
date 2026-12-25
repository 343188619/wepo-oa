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
  HelpCircle,
  LayoutGrid,
  LogOut,
  Megaphone,
  MessageSquare,
  Monitor,
  Moon,
  MoreHorizontal,
  Phone,
  ScrollText,
  Search,
  Settings,
  ShieldBan,
  ShieldCheck,
  Sun,
  User,
  UserCog,
  Users,
  Video,
  Wrench,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { desktop } from '../desktop';
import type { Announcement, SearchResult } from '../types';
import { Avatar, Btn, ConfirmDialog, IconBtn, Modal, Tag, ToastViewport } from './UI';
import OnboardingGuide from './OnboardingGuide';
import {
  DesktopWindowControls,
  handleTitlebarDoubleClick,
  handleTitlebarMouseDown
} from './DesktopChrome';
import { formatDateTime, relativeTime } from '../utils';

const NAV = [
  { to: '/chat', label: '消息', icon: MessageSquare, index: '01' },
  { to: '/contacts', label: '通讯录', icon: Users, index: '02' },
  { to: '/workbench', label: '工作台', icon: LayoutGrid, index: '03' },
  { to: '/moments', label: '朋友圈', icon: Aperture, index: '05' },
  { to: '/drive', label: '云盘', icon: HardDrive, index: '06' },
  { to: '/calendar', label: '日程', icon: CalendarDays, index: '07' }
];

/** 移动端底部主导航：与安卓 App 端底部 Tab 保持一致（消息/通讯录/工作台/我的）。 */
const MOBILE_NAV = [
  { to: '/chat', label: '消息', icon: MessageSquare },
  { to: '/contacts', label: '通讯录', icon: Users },
  { to: '/workbench', label: '工作台', icon: LayoutGrid }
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
  '/assistant': '维科 AI',
  '/calls': '通话记录',
  '/moments': '企业朋友圈',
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
  '/admin': '管理后台',
  '/notifications': '通知中心',
  '/blacklist': '黑名单',
  '/about': '关于与协议',
  '/search': '全局搜索',
  '/help': '帮助中心',
  '/me': '我的',
  '/desktop': 'Windows 客户端'
};

export default function Layout() {
  const { data, me, theme, toggleTheme, logout, wsState, markNotificationRead, refresh, confirm, appConfig } = useApp();
  const location = useLocation();
  const navigate = useNavigate();
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [noticeOpen, setNoticeOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [railMenu, setRailMenu] = useState<{ kind: 'office' | 'system'; top: number } | null>(null);
  const [closedBanners, setClosedBanners] = useState<Record<string, boolean>>({});
  const [hotPopup, setHotPopup] = useState<any | null>(null);
  const [hotCountdown, setHotCountdown] = useState(0);
  const [splash, setSplash] = useState<any | null>(null);
  const [floatPos, setFloatPos] = useState<{ x: number; y: number } | null>(null);
  const floatDragRef = useRef<{ dx: number; dy: number; moved: boolean } | null>(null);
  const floatMovedRef = useRef(false);
  const noticeRef = useRef<HTMLDivElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  const navItems = NAV;
  const mobileNavItems = MOBILE_NAV;
  const unread = data?.notifications.filter((n) => !n.read).length || 0;
  const unreadMessages = Object.values(data?.unreadCounts || {}).reduce((sum, value) => sum + (Number(value) || 0), 0);
  const section = SECTION_LABEL[Object.keys(SECTION_LABEL).find((key) => location.pathname.startsWith(key)) || ''] || 'WEPO';
  const immersive = /^\/chat\/[^/]+/.test(location.pathname) || /^\/meetings\/[^/]+/.test(location.pathname);

  // 标签页未读角标（Windows 桌面外壳同步到托盘）
  useEffect(() => {
    const total = unreadMessages + unread;
    document.title = total > 0 ? `(${total > 99 ? '99+' : total}) WEPO 维科办公` : 'WEPO 维科办公';
    desktop()?.setUnread(total);
    return () => {
      document.title = 'WEPO 维科办公';
    };
  }, [unreadMessages, unread]);

  // 热更新弹窗：按配置版本与频控决定是否展示
  useEffect(() => {
    if (!appConfig || appConfig.enabled === false) {
      setHotPopup(null);
      return;
    }
    const list = (appConfig.popups || []).filter((item) => item && item.enabled !== false);
    if (list.length === 0) {
      setHotPopup(null);
      return;
    }
    const candidate = list.find((item) => {
      const key = `wepo.hot.popup.${item.id || item.title || 'p'}.${appConfig.version || 0}`;
      try {
        return !sessionStorage.getItem(key);
      } catch {
        return true;
      }
    });
    if (!candidate) {
      setHotPopup(null);
      return;
    }
    const key = `wepo.hot.popup.${candidate.id || candidate.title || 'p'}.${appConfig.version || 0}`;
    try {
      sessionStorage.setItem(key, '1');
    } catch {
      /* ignore */
    }
    setHotPopup(candidate);
    setHotCountdown(Number(candidate.countdown) > 0 ? Number(candidate.countdown) : 0);
  }, [appConfig?.version]);

  useEffect(() => {
    if (!hotPopup || hotCountdown <= 0) return;
    const timer = window.setInterval(() => {
      setHotCountdown((value) => {
        if (value <= 1) {
          window.clearInterval(timer);
          if (!hotPopup.force) setHotPopup(null);
          return 0;
        }
        return value - 1;
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [hotPopup, hotCountdown > 0]);

  // 开屏运营位：每个配置版本每个会话展示一次
  useEffect(() => {
    if (!appConfig || appConfig.enabled === false) {
      setSplash(null);
      return;
    }
    const item = appConfig.splash;
    if (!item || item.enabled === false) {
      setSplash(null);
      return;
    }
    const key = `wepo.hot.splash.${appConfig.version || 0}`;
    try {
      if (sessionStorage.getItem(key) === '1') return;
      sessionStorage.setItem(key, '1');
    } catch {
      /* ignore */
    }
    setSplash(item);
    const duration = Math.min(12000, Math.max(1200, Number(item.duration) || 2400));
    const timer = window.setTimeout(() => setSplash(null), duration);
    return () => window.clearTimeout(timer);
  }, [appConfig?.version]);

  // 悬浮挂件拖动
  useEffect(() => {
    const move = (event: PointerEvent) => {
      const drag = floatDragRef.current;
      if (!drag) return;
      floatMovedRef.current = true;
      setFloatPos({
        x: Math.max(8, Math.min(window.innerWidth - 72, event.clientX - drag.dx)),
        y: Math.max(60, Math.min(window.innerHeight - 120, event.clientY - drag.dy))
      });
    };
    const up = () => {
      floatDragRef.current = null;
      window.setTimeout(() => { floatMovedRef.current = false; }, 60);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
    return () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
    };
  }, []);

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
  }, [location.pathname]);

  if (!data || !me) return null;

  const systemItems = [
    ...SYSTEM_BASE,
    { to: '/notifications', label: '通知中心', icon: Bell },
    { to: '/blacklist', label: '黑名单', icon: ShieldBan },
    { to: '/help', label: '帮助中心', icon: HelpCircle },
    { to: '/settings/about', label: '关于', icon: ShieldCheck },
    ...(me.role === 'admin' || me.role === 'exec'
      ? [{ to: '/admin', label: '管理', icon: ShieldCheck }]
      : []),
    { to: '/me', label: '我的', icon: User },
    ...(desktop() ? [{ to: '/desktop', label: 'Windows 客户端', icon: Monitor }] : []),
    { to: '/settings', label: '设置', icon: Settings }
  ];
  const banners = (appConfig?.banners || []).filter(
    (item, index) => item && item.enabled !== false && !closedBanners[String(item.id || index)]
  );
  const floating = (appConfig?.floating || []).filter((item) => item && item.enabled !== false);
  const festival = appConfig?.festival && appConfig.festival.enabled !== false ? appConfig.festival : null;
  const openHotLink = (link?: string) => {
    if (!link) return;
    if (/^https?:\/\//i.test(link)) window.open(link, '_blank', 'noreferrer');
    else navigate(link);
  };
  const officeActive = OFFICE_ITEMS.some((item) => location.pathname.startsWith(item.to));
  const systemActive = systemItems.some((item) => location.pathname.startsWith(item.to));
  const menuItems = railMenu?.kind === 'office' ? OFFICE_ITEMS : systemItems;
  const mineActive = location.pathname.startsWith('/me') || ['/settings', '/notifications', '/blacklist', '/help', '/about', '/calls'].some((path) => location.pathname.startsWith(path));

  return (
    <div className={`shell${immersive ? ' immersive' : ''}`}>
      <aside className="rail">
        <NavLink to="/workbench" className="rail-brand" aria-label="WEPO 工作台">
          <img className="rail-logo" src="/wepo-mark.png" alt="WEPO" />
          <span className="rail-word">WEPO</span>
        </NavLink>

        <nav className="rail-nav">
          {navItems.map((item) => (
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
          <NavLink to="/me" className="rail-avatar" title="我的">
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
        <header
          className={`topbar${desktop() ? ' topbar-desktop' : ''}`}
          onMouseDown={desktop() ? handleTitlebarMouseDown : undefined}
          onDoubleClick={desktop() ? handleTitlebarDoubleClick : undefined}
        >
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
                    <button
                      className="notice-more-btn"
                      onClick={() => {
                        setNoticeOpen(false);
                        navigate('/notifications');
                      }}
                    >
                      查看全部通知中心 →
                    </button>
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
                    <button onClick={() => navigate('/notifications')}>
                      <Bell size={15} /> 通知中心 {unread > 0 ? <em className="user-pop-badge">{unread}</em> : null}
                    </button>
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
            <DesktopWindowControls />
          </div>
        </header>

        {banners.length > 0 ? (
          <div className="hot-banners">
            {banners.map((banner, index) => {
              const key = String(banner.id || index);
              const link = String(banner.linkUrl || banner.url || banner.link || '');
              return (
                <div key={key} className="hot-banner">
                  {banner.imageUrl ? <img src={banner.imageUrl} alt="" /> : null}
                  <div className="hot-banner-copy">
                    <strong>{banner.title || banner.text || '公告'}</strong>
                    {banner.desc || banner.content ? <span>{banner.desc || banner.content}</span> : null}
                  </div>
                  {link ? (
                    <button type="button" className="hot-banner-cta" onClick={() => openHotLink(link)}>
                      {banner.buttonText || '查看'} →
                    </button>
                  ) : null}
                  {banner.dismissible !== false ? (
                    <button
                      type="button"
                      className="hot-banner-close"
                      aria-label="关闭横幅"
                      onClick={() => setClosedBanners((prev) => ({ ...prev, [key]: true }))}
                    >
                      <X size={13} />
                    </button>
                  ) : null}
                </div>
              );
            })}
          </div>
        ) : null}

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

      <nav className="mobile-nav">
        {mobileNavItems.map((item) => (
          <NavLink key={item.to} to={item.to} className={({ isActive }) => (isActive ? 'active' : '')}>
            <item.icon size={24} strokeWidth={1.7} />
            <span>{item.label}</span>
          </NavLink>
        ))}
        <NavLink to="/me" className={() => (mineActive ? 'active' : '')}>
          <User size={24} strokeWidth={1.7} />
          <span>我的</span>
        </NavLink>
      </nav>

      {splash ? (
        <div
          className="hot-splash"
          style={splash.imageUrl ? { backgroundImage: `url("${splash.imageUrl}")` } : undefined}
          onClick={() => {
            if (splash.linkUrl || splash.url || splash.link) openHotLink(String(splash.linkUrl || splash.url || splash.link));
            setSplash(null);
          }}
        >
          <div className="hot-splash-copy">
            <span className="eyebrow">WEPO</span>
            <strong>{splash.title || '维科办公'}</strong>
            {splash.desc || splash.text || splash.content ? <span>{splash.desc || splash.text || splash.content}</span> : null}
            <span className="mono hot-splash-skip">点击跳过</span>
          </div>
        </div>
      ) : null}

      {festival ? (
        <button
          type="button"
          className="hot-festival"
          title={festival.title || '节日装饰'}
          onClick={() => openHotLink(String(festival.linkUrl || festival.url || festival.link || ''))}
        >
          {festival.imageUrl ? <img src={festival.imageUrl} alt="" /> : null}
          <span>{festival.title || festival.text || '节日快乐'}</span>
        </button>
      ) : null}

      {floating.length > 0 ? (
        <div
          className={`hot-floating${floatPos ? ' floating' : ''}`}
          style={floatPos ? { left: floatPos.x, top: floatPos.y, right: 'auto', bottom: 'auto' } : undefined}
        >
          <span
            className="hot-floating-grip"
            title="拖动挂件"
            onPointerDown={(event) => {
              const rect = (event.currentTarget.parentElement as HTMLElement).getBoundingClientRect();
              floatDragRef.current = { dx: event.clientX - rect.left, dy: event.clientY - rect.top, moved: false };
              setFloatPos({ x: rect.left, y: rect.top });
            }}
          >
            ⠿
          </span>
          {floating.map((item, index) => (
            <button
              key={String(item.id || index)}
              type="button"
              className="hot-floating-item"
              onClick={() => {
                if (floatMovedRef.current) return;
                openHotLink(String(item.linkUrl || item.url || item.link || ''));
              }}
            >
              {item.imageUrl ? <img src={item.imageUrl} alt="" /> : <span className="hot-floating-dot" />}
              <span>{item.title || item.text || '活动'}</span>
            </button>
          ))}
        </div>
      ) : null}

      {hotPopup ? (
        <div className="hot-popup-backdrop">
          <motion.div
            className="hot-popup"
            initial={{ opacity: 0, y: 16, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            transition={{ duration: 0.24, ease: [0.16, 1, 0.3, 1] }}
          >
            {hotPopup.imageUrl ? <img className="hot-popup-img" src={hotPopup.imageUrl} alt="" /> : null}
            <span className="eyebrow">WEPO / NOTICE</span>
            <h3>{hotPopup.title || '通知'}</h3>
            <p>{hotPopup.content || hotPopup.desc || hotPopup.text || ''}</p>
            <div className="hot-popup-actions">
              {hotPopup.linkUrl || hotPopup.url || hotPopup.link ? (
                <Btn
                  variant="primary"
                  onClick={() => {
                    const link = String(hotPopup.linkUrl || hotPopup.url || hotPopup.link);
                    setHotPopup(null);
                    openHotLink(link);
                  }}
                >
                  {hotPopup.buttonText || '查看详情'}
                </Btn>
              ) : null}
              {!hotPopup.force ? (
                <Btn variant="quiet" onClick={() => setHotPopup(null)}>
                  {hotCountdown > 0 ? `稍后查看 (${hotCountdown}s)` : '我知道了'}
                </Btn>
              ) : null}
            </div>
            {hotPopup.force ? <span className="mono hot-popup-force">必须确认后继续</span> : null}
          </motion.div>
        </div>
      ) : null}
      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} />
      <AnnouncementEntryModal />
      <OnboardingGuide />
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
          <h3 style={{ margin: 0, fontSize: 22 }}>{current.title}</h3>
          <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
            {formatDateTime(current.createdAt)}
          </div>
          <div style={{ maxHeight: 320, overflowY: 'auto', fontSize: 15, lineHeight: 1.8, whiteSpace: 'pre-wrap' }}>
            {current.content}
          </div>
        </div>
      ) : null}
    </Modal>
  );
}
