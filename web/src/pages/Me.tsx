import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  BadgeCheck,
  Bell,
  ChevronRight,
  Clock3,
  Cloud,
  Image as ImageIcon,
  Info,
  Lock,
  LogOut,
  Monitor,
  Palette,
  Power,
  Search,
  Shield,
  ShieldBan,
  ShieldCheck,
  UserRound,
  Users
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Avatar, Btn, Modal, Tag } from '../components/UI';
import { desktop } from '../desktop';
import { formatDateTime } from '../utils';

/**
 * 我的：与安卓端 MeScreen 对齐——个人封面资料卡、未读/待审批/待办统计、
 * 管理与人事入口、通用与外观/安全与加密/后台与提醒/账号与隐私设置分组、
 * 清除缓存、检查更新、关于、退出登录与组织信息。
 */
export default function Me() {
  const { data, me, refresh, toast, confirm, logout, lang, themeMode } = useApp();
  const navigate = useNavigate();
  const coverRef = useRef<HTMLInputElement>(null);
  const [coverBusy, setCoverBusy] = useState(false);
  const [latestRelease, setLatestRelease] = useState<any | null>(null);
  const [updateOpen, setUpdateOpen] = useState(false);
  const [updateChecking, setUpdateChecking] = useState(false);
  const bridge = desktop();
  const [desktopVersion, setDesktopVersion] = useState('');
  const [desktopAutoStart, setDesktopAutoStart] = useState(false);
  const [desktopBusy, setDesktopBusy] = useState(false);

  useEffect(() => {
    if (bridge) return;
    api.get<any>('/api/app/version').then(setLatestRelease).catch(() => {});
  }, [bridge]);

  useEffect(() => {
    if (!bridge) return;
    bridge.getVersion().then((info) => setDesktopVersion(info?.versionName || '')).catch(() => {});
    bridge.getAutoStart().then((value) => setDesktopAutoStart(Boolean(value))).catch(() => {});
  }, []);

  if (!data || !me) return null;

  const deptName = data.departments.find((dept) => dept.id === me.deptId)?.name || '';
  const roleLabel = me.role === 'admin' ? '管理员' : me.role === 'exec' ? '高管' : '员工';
  const unreadCount = Object.values(data.unreadCounts || {}).reduce((sum, value) => sum + (Number(value) || 0), 0);
  const pendingApprovals = data.approvals.filter(
    (approval) =>
      approval.status === 'pending' &&
      approval.steps.some((step) => (step.status === 'current' || step.status === 'pending') && step.approverId === me.id)
  ).length;
  const openTodos = data.todos.filter((todo) => !todo.done).length;
  const isManager = me.role === 'admin' || me.role === 'exec';
  const themeLabel = themeMode === 'light' ? '浅色' : themeMode === 'dark' ? '深色' : '跟随系统';

  const uploadCover = async (file: File) => {
    if (!file.type.startsWith('image/')) {
      toast('文件类型不支持', '请选择图片文件', 'danger');
      return;
    }
    setCoverBusy(true);
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = async () => {
      try {
        const ratio = 16 / 7;
        const targetW = 1024;
        const targetH = Math.round(targetW / ratio);
        const canvas = document.createElement('canvas');
        canvas.width = targetW;
        canvas.height = targetH;
        const ctx = canvas.getContext('2d');
        if (!ctx) return;
        const sourceRatio = image.width / image.height;
        let sw = image.width;
        let sh = image.height;
        let sx = 0;
        let sy = 0;
        if (sourceRatio > ratio) {
          sw = image.height * ratio;
          sx = (image.width - sw) / 2;
        } else {
          sh = image.width / ratio;
          sy = (image.height - sh) / 2;
        }
        ctx.drawImage(image, sx, sy, sw, sh, 0, 0, targetW, targetH);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.82);
        await api.patch('/api/me', { coverUrl: dataUrl });
        await refresh();
        toast('个人资料背景已更新', undefined, 'success');
      } catch (error: any) {
        toast('更新失败', error.message, 'danger');
      } finally {
        URL.revokeObjectURL(objectUrl);
        setCoverBusy(false);
      }
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      setCoverBusy(false);
      toast('图片读取失败', undefined, 'danger');
    };
    image.src = objectUrl;
  };

  const clearLocalCache = async () => {
    try {
      const keys = typeof caches !== 'undefined' ? await caches.keys() : [];
      await Promise.all(keys.map((key) => caches.delete(key)));
      for (const key of Object.keys(localStorage)) {
        if (key.startsWith('wepo.draft.') || key.startsWith('wepo.pending.')) localStorage.removeItem(key);
      }
      for (const key of Object.keys(sessionStorage)) {
        if (key.startsWith('wepo.hot.') || key.startsWith('wepo.onboarding.')) sessionStorage.removeItem(key);
      }
      toast('缓存已清理', '已清理图片/页面缓存、草稿与待发送临时内容，不影响聊天记录', 'success');
    } catch (error: any) {
      toast('清理失败', error.message, 'danger');
    }
  };

  const checkAppUpdate = async () => {
    if (bridge) {
      if (desktopBusy) return;
      setDesktopBusy(true);
      try {
        const result = await bridge.checkForUpdates();
        if (result.status === 'latest') toast('已是最新版本', `Windows 客户端 v${result.versionName || desktopVersion}`, 'success');
        else if (result.status === 'available' || result.status === 'downloading') toast('发现新版本', `v${result.versionName || ''} 正在下载，完成后会提示安装`, 'default');
        else toast('检查更新失败', result.message || '请检查网络后重试', 'danger');
      } catch (error: any) {
        toast('检查更新失败', error?.message || '请检查网络后重试', 'danger');
      } finally {
        setDesktopBusy(false);
      }
      return;
    }
    if (updateChecking) return;
    setUpdateChecking(true);
    try {
      const info = await api.get<any>('/api/app/version');
      setLatestRelease(info);
      setUpdateOpen(true);
    } catch (error: any) {
      toast('检查更新失败', error.message, 'danger');
    } finally {
      setUpdateChecking(false);
    }
  };

  const toggleDesktopAutoStart = async () => {
    if (!bridge || desktopBusy) return;
    setDesktopBusy(true);
    try {
      const next = !desktopAutoStart;
      const actual = await bridge.setAutoStart(next);
      setDesktopAutoStart(Boolean(actual));
      toast(actual ? '已开启开机自启动' : '已关闭开机自启动', actual ? '下次开机将自动在托盘后台运行并保持在线' : '下次开机不会自动启动', 'success');
    } catch (error: any) {
      toast('设置失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setDesktopBusy(false);
    }
  };

  const settingsRows: Array<{ title: string; subtitle: string; icon: any; to: string }> = [
    {
      title: '通用与外观',
      subtitle: `${lang === 'en' ? 'English' : '简体中文'} · ${themeLabel}`,
      icon: Palette,
      to: '/settings?section=appearance'
    },
    {
      title: '安全与加密',
      subtitle: '端到端加密默认关闭 · 可在会话「更多」中按会话开启',
      icon: Lock,
      to: '/settings?section=crypto'
    },
    {
      title: '后台与提醒',
      subtitle: '消息通知、DING 强提醒与免打扰',
      icon: Bell,
      to: '/settings?section=notice'
    },
    {
      title: '账号与隐私',
      subtitle: '编辑资料、手机号、登录设备、修改密码与隐私',
      icon: UserRound,
      to: '/settings?section=profile'
    }
  ];

  return (
    <div className="page me-page">
      <div className="me-head">
        <div>
          <span className="eyebrow">ME / 我的</span>
          <h1>我的</h1>
          <p>{[me.title, deptName].filter(Boolean).join(' · ') || roleLabel}</p>
        </div>
        <div className="row" style={{ gap: 8 }}>
          <Btn size="sm" variant="quiet" icon={<Search size={14} />} onClick={() => navigate('/search')}>
            搜索
          </Btn>
        </div>
      </div>

      <div className="me-cover" style={me.coverUrl ? { backgroundImage: `url("${me.coverUrl}")` } : undefined}>
        <div className="me-cover-shade" />
        <button
          type="button"
          className="me-cover-change"
          disabled={coverBusy}
          onClick={() => coverRef.current?.click()}
        >
          <ImageIcon size={14} /> {coverBusy ? '上传中…' : '更换背景'}
        </button>
        <input
          ref={coverRef}
          type="file"
          accept="image/*"
          hidden
          onChange={(event) => {
            const file = event.target.files?.[0];
            if (file) void uploadCover(file);
            event.target.value = '';
          }}
        />
        <div className="me-cover-info">
          <Avatar name={me.name} id={me.id} size={70} online />
          <div className="me-cover-copy">
            <strong>
              {me.name}
              {me.verified ? <span className="chat-verified"><BadgeCheck size={18} /></span> : null}
            </strong>
            <span>{[roleLabel, deptName, me.title].filter(Boolean).join(' · ') || '—'}</span>
            {me.phone ? <em>{me.phone}</em> : null}
          </div>
        </div>
      </div>

      <div className="me-stats">
        <button type="button" onClick={() => navigate('/chat')}>
          <b>{unreadCount}</b>
          <span>未读</span>
        </button>
        <button type="button" onClick={() => navigate('/approvals')}>
          <b>{pendingApprovals}</b>
          <span>待审批</span>
        </button>
        <button type="button" onClick={() => navigate('/calendar')}>
          <b>{openTodos}</b>
          <span>待办</span>
        </button>
      </div>

      {bridge ? (
        <div className="me-card me-desktop-entry">
          <button type="button" className="me-row" onClick={() => navigate('/desktop')}>
            <span className="me-row-icon"><Monitor size={18} /></span>
            <span className="grow">
              <strong>Windows 客户端设置</strong>
              <em>无边框窗口、悬浮助手外观与透明度、通知强提醒、后台保活与独立更新</em>
            </span>
            <Tag tone="acid">客户端</Tag>
          </button>
        </div>
      ) : null}

      {isManager ? (
        <div className="me-card">
          <button type="button" className="me-row" onClick={() => navigate('/admin')}>
            <span className="me-row-icon"><Shield size={18} /></span>
            <span className="grow">
              <strong>管理后台</strong>
              <em>{roleLabel} · 成员、部门、注册链接、审计与浏览记录</em>
            </span>
            <ChevronRight size={16} color="var(--faint)" />
          </button>
          <button type="button" className="me-row" onClick={() => navigate('/hr')}>
            <span className="me-row-icon"><Users size={18} /></span>
            <span className="grow">
              <strong>人事中心</strong>
              <em>员工档案、合同到期与人事异动流程</em>
            </span>
            <ChevronRight size={16} color="var(--faint)" />
          </button>
        </div>
      ) : null}

      <div className="me-card">
        {settingsRows.map((row) => (
          <button key={row.title} type="button" className="me-row" onClick={() => navigate(row.to)}>
            <span className="me-row-icon"><row.icon size={18} /></span>
            <span className="grow">
              <strong>{row.title}</strong>
              <em>{row.subtitle}</em>
            </span>
            <ChevronRight size={16} color="var(--faint)" />
          </button>
        ))}
      </div>

      <div className="me-card">
        <button type="button" className="me-row" onClick={() => navigate('/notifications')}>
          <span className="me-row-icon"><Bell size={18} /></span>
          <span className="grow">
            <strong>通知中心</strong>
            <em>审批、公告、@ 提及与系统通知</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
        <button type="button" className="me-row" onClick={() => navigate('/blacklist')}>
          <span className="me-row-icon"><ShieldBan size={18} /></span>
          <span className="grow">
            <strong>黑名单</strong>
            <em>管理已拉黑的成员，可随时解除</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
        <button type="button" className="me-row" onClick={() => navigate('/calls')}>
          <span className="me-row-icon"><Clock3 size={18} /></span>
          <span className="grow">
            <strong>通话记录</strong>
            <em>呼入呼出、未接与一键回电</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
      </div>

      <div className="me-card">
        <button type="button" className="me-row" onClick={() => void clearLocalCache()}>
          <span className="me-row-icon"><Cloud size={18} /></span>
          <span className="grow">
            <strong>清除缓存</strong>
            <em>清理页面与图片缓存、草稿及待发送临时内容，不影响聊天记录</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
        <button type="button" className="me-row" onClick={() => void checkAppUpdate()}>
          <span className="me-row-icon">{bridge ? <Monitor size={18} /> : <ShieldCheck size={18} />}</span>
          <span className="grow">
            <strong>{bridge ? 'Windows 客户端版本' : '版本'}</strong>
            <em>
              {bridge
                ? desktopBusy
                  ? '正在检查更新…'
                  : `Windows v${desktopVersion || '—'} · 点击检查更新`
                : updateChecking
                  ? '正在检查更新…'
                  : latestRelease
                    ? `Android ${latestRelease.versionName}（${latestRelease.versionCode}） · 点击检查更新`
                    : '点击检查更新'}
            </em>
          </span>
          <Tag tone="acid">{bridge ? (desktopBusy ? '检查中' : '检查更新') : (updateChecking ? '检查中' : '检查更新')}</Tag>
        </button>
        {bridge ? (
          <button type="button" className="me-row" onClick={() => void toggleDesktopAutoStart()}>
            <span className="me-row-icon"><Power size={18} /></span>
            <span className="grow">
              <strong>开机自启动</strong>
              <em>开机后自动在系统托盘后台运行并保持在线，除非手动从托盘退出</em>
            </span>
            <Tag tone={desktopAutoStart ? 'acid' : 'neutral'}>{desktopAutoStart ? '已开启' : '已关闭'}</Tag>
          </button>
        ) : null}
        <button type="button" className="me-row" onClick={() => navigate('/settings/about')}>
          <span className="me-row-icon"><Info size={18} /></span>
          <span className="grow">
            <strong>关于</strong>
            <em>组织介绍、版本信息与协议条款</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
        <button type="button" className="me-row" onClick={() => navigate('/help')}>
          <span className="me-row-icon"><Info size={18} /></span>
          <span className="grow">
            <strong>帮助中心</strong>
            <em>使用指南、快捷键与常见问题</em>
          </span>
          <ChevronRight size={16} color="var(--faint)" />
        </button>
      </div>

      <div className="me-signout">
        <Btn
          variant="danger"
          icon={<LogOut size={15} />}
          onClick={() =>
            confirm({
              title: '退出当前账号？',
              message: '退出后需要重新输入账号密码，未发送的草稿和本地未保存内容可能丢失。',
              confirmText: '退出登录',
              danger: true,
              onConfirm: logout
            })
          }
        >
          退出登录
        </Btn>
        <p>退出后会清除本机保存的登录凭据，且无法继续接收消息与 DING。</p>
      </div>

      <footer className="me-footer">
        <strong>维科生态协会 · WEPO</strong>
        <span>以科学与教育，激发积极变革</span>
        <span>青年主导 · 科学赋能 · 立足本土 · 链接全球</span>
        <em>wepo2021.org</em>
      </footer>

      <Modal
        open={updateOpen}
        onClose={() => setUpdateOpen(false)}
        title="客户端更新"
        subtitle={latestRelease ? `最新版本 v${latestRelease.versionName}（${latestRelease.versionCode}）` : ''}
        width={480}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setUpdateOpen(false)}>关闭</Btn>
            {!bridge ? (
              <Btn variant="primary" onClick={() => { setUpdateOpen(false); navigate('/download'); }}>前往下载</Btn>
            ) : null}
          </>
        }
      >
        {latestRelease ? (
          <div style={{ display: 'grid', gap: 10 }}>
            <div className="profile-rows">
              <div className="profile-row"><span>版本名称</span><strong>{latestRelease.versionName}</strong></div>
              <div className="profile-row"><span>版本号</span><strong>{latestRelease.versionCode}</strong></div>
              <div className="profile-row"><span>更新机制</span><strong>{latestRelease.force ? '强制更新' : '可选更新'}</strong></div>
              {latestRelease.publishedAt ? <div className="profile-row"><span>发布时间</span><strong>{formatDateTime(latestRelease.publishedAt)}</strong></div> : null}
            </div>
            <div className="info-block">
              <span className="eyebrow">UPDATE NOTES / 更新说明</span>
              <p style={{ whiteSpace: 'pre-wrap' }}>{latestRelease.notes || '暂无更新说明'}</p>
            </div>
          </div>
        ) : (
          <p className="muted">暂无版本信息</p>
        )}
      </Modal>
    </div>
  );
}
