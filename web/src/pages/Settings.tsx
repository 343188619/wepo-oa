import { useEffect, useRef, useState } from 'react';
import {
  Bell,
  BellRing,
  Check,
  Fingerprint,
  Globe2,
  Image as ImageIcon,
  Info,
  KeyRound,
  Laptop,
  Lock,
  LogOut,
  Monitor,
  Moon,
  Palette,
  Phone,
  ShieldBan,
  ShieldCheck,
  Smartphone,
  Sun,
  UserRound,
  Volume2
} from 'lucide-react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useApp } from '../store';
import { desktop } from '../desktop';
import { api } from '../api';
import { encryptionEnabled, ensureIdentity, fingerprint, setEncryptionEnabled } from '../crypto';
import { Avatar, Btn, Field, Input, Modal, PageHead, Tag, Toggle } from '../components/UI';
import { formatDate, formatDateTime } from '../utils';
import { notifyPermission, playDingFallback, playDingSpeech, requestNotifyPermission } from '../sound';

type SectionKey = 'profile' | 'privacy' | 'notice' | 'security' | 'crypto' | 'appearance' | 'about' | 'android';

const SECTIONS: { key: SectionKey; label: string; icon: any }[] = [
  { key: 'profile', label: '个人资料', icon: UserRound },
  { key: 'privacy', label: '隐私与黑名单', icon: ShieldCheck },
  { key: 'notice', label: '通知与提醒', icon: Bell },
  { key: 'security', label: '账号安全', icon: Fingerprint },
  { key: 'crypto', label: '加密设置', icon: KeyRound },
  { key: 'appearance', label: '外观与语言', icon: Palette },
  { key: 'about', label: '关于与协议', icon: Info }
];

export default function Settings() {
  const {
    data, me, refresh, toast, confirm,
    themeMode, setThemeMode, lang, setLang, updateSettings, logout
  } = useApp();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const querySection = searchParams.get('section') as SectionKey | null;
  const [section, setSection] = useState<SectionKey>(
    querySection && SECTIONS.some((item) => item.key === querySection) ? querySection : 'profile'
  );
  useEffect(() => {
    if (querySection && SECTIONS.some((item) => item.key === querySection)) setSection(querySection);
  }, [querySection]);
  const [notifyState, setNotifyState] = useState<string>(() => notifyPermission());
  const [profile, setProfile] = useState({
    name: me?.name || '',
    title: me?.title || '',
    phone: me?.phone || '',
    email: me?.email || ''
  });
  const stored = (me?.settings || {}) as Record<string, any>;
  const [phoneCode, setPhoneCode] = useState('');
  const [phoneCountdown, setPhoneCountdown] = useState(0);
  const [phoneSmsBusy, setPhoneSmsBusy] = useState(false);
  const [privacy, setPrivacy] = useState({
    phoneVisible: stored.phoneVisible ?? false,
    searchable: stored.searchable ?? true,
    onlineStatus: stored.onlineStatus ?? true,
    readReceipt: stored.readReceipt ?? true,
    momentsScope: stored.momentsScope ?? true
  });
  const [notice, setNotice] = useState({
    message: stored.noticeMessage ?? true,
    approval: stored.noticeApproval ?? true,
    announcement: stored.noticeAnnouncement ?? true,
    dnd: stored.noticeDnd ?? false,
    sound: stored.noticeSound ?? true,
    dingSound: stored.dingSound ?? true,
    dingTts: stored.dingTts ?? true,
    autoDownload: stored.autoDownloadMedia ?? false
  });
  const [e2e, setE2e] = useState(encryptionEnabled());  const [sessions, setSessions] = useState<
    { id: string; createdAt: string; expiresAt: number; userAgent: string; ip: string; current: boolean }[]
  >([]);
  const [passwordOpen, setPasswordOpen] = useState(false);
  const [passwordBusy, setPasswordBusy] = useState(false);
  const [passwordForm, setPasswordForm] = useState({ current: '', next: '', confirm: '' });

  const android = (window as any).WepoAndroid as
    | {
        getVersionName: () => string;
        getVersionCode: () => number;
        getServerUrl: () => string;
        checkUpdate: () => void;
        openServerSettings: () => void;
      }
    | undefined;
  const sections = android
    ? [...SECTIONS, { key: 'android' as SectionKey, label: '安卓客户端', icon: Smartphone }]
    : SECTIONS;
  const [cryptoInfoOpen, setCryptoInfoOpen] = useState(false);
  const [keyFingerprint, setKeyFingerprint] = useState('');
  const [latestRelease, setLatestRelease] = useState<any | null>(null);
  const [updateOpen, setUpdateOpen] = useState(false);
  const [updateChecking, setUpdateChecking] = useState(false);
  const bridge = desktop();
  const isDesktopClient = Boolean(bridge);
  const [desktopVersion, setDesktopVersion] = useState('');

  useEffect(() => {
    if (bridge) {
      bridge
        .getVersion()
        .then((info) => setDesktopVersion(info?.versionName || ''))
        .catch(() => {});
      return;
    }
    api.get<any>('/api/app/version').then(setLatestRelease).catch(() => {});
  }, [bridge]);

  const checkAppUpdate = async () => {
    if (bridge) {
      if (updateChecking) return;
      setUpdateChecking(true);
      try {
        const result = await bridge.checkForUpdates();
        if (result.status === 'latest') toast('已是最新版本', `Windows 客户端 v${result.versionName || desktopVersion || ''}`, 'success');
        else if (result.status === 'available' || result.status === 'downloading') toast('发现新版本', `v${result.versionName || ''} 正在下载，可前往「Windows 客户端设置」安装`, 'default');
        else toast('检查更新失败', result.message || '请检查网络后重试', 'danger');
      } catch (error: any) {
        toast('检查更新失败', error?.message || '请检查网络后重试', 'danger');
      } finally {
        setUpdateChecking(false);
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
  const avatarRef = useRef<HTMLInputElement>(null);
  const coverRef = useRef<HTMLInputElement>(null);

  const uploadCover = async (file: File) => {
    if (!file.type.startsWith('image/')) {
      toast('文件类型不支持', '请选择图片文件', 'danger');
      return;
    }
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = async () => {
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
      URL.revokeObjectURL(objectUrl);
      try {
        await api.patch('/api/me', { coverUrl: dataUrl });
        await refresh();
        toast('封面已更新', undefined, 'success');
      } catch (error: any) {
        toast('更新失败', error.message, 'danger');
      }
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      toast('图片读取失败', undefined, 'danger');
    };
    image.src = objectUrl;
  };

  const uploadAvatar = async (file: File) => {
    if (!file.type.startsWith('image/')) {
      toast('文件类型不支持', '请选择图片文件', 'danger');
      return;
    }
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = async () => {
      const size = Math.min(image.width, image.height);
      const canvas = document.createElement('canvas');
      canvas.width = 256;
      canvas.height = 256;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(
        image,
        (image.width - size) / 2,
        (image.height - size) / 2,
        size,
        size,
        0,
        0,
        256,
        256
      );
      const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
      URL.revokeObjectURL(objectUrl);
      try {
        await api.patch('/api/me', { avatarUrl: dataUrl });
        await refresh();
        toast('头像已更新', undefined, 'success');
      } catch (error: any) {
        toast('更新失败', error.message, 'danger');
      }
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      toast('图片读取失败', undefined, 'danger');
    };
    image.src = objectUrl;
  };

  useEffect(() => {
    if (!me) return;
    let cancelled = false;
    api
      .get<{ sessions: typeof sessions }>('/api/me/sessions')
      .then((result) => {
        if (!cancelled) setSessions(result.sessions);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [me?.id]);

  useEffect(() => {
    if (!me) return;
    let cancelled = false;
    ensureIdentity(me.id)
      .then((publicKey) => fingerprint([publicKey]))
      .then((value) => {
        if (!cancelled) setKeyFingerprint(value);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [me?.id]);

  if (!data || !me) return null;

  useEffect(() => {
    if (!phoneCountdown) return;
    const timer = window.setTimeout(() => setPhoneCountdown((value) => value - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [phoneCountdown]);

  const sendPhoneCode = async () => {
    if (!me || phoneSmsBusy || phoneCountdown > 0) return;
    const nextPhone = profile.phone.trim();
    if (!/^1[3-9]\d{9}$/.test(nextPhone)) {
      toast('手机号无效', '请填写有效的 11 位手机号', 'danger');
      return;
    }
    if (nextPhone === me.phone) {
      toast('无需验证', '新手机号与当前手机号相同', 'danger');
      return;
    }
    setPhoneSmsBusy(true);
    try {
      await api.post('/api/me/phone/sms', { phone: nextPhone });
      setPhoneCountdown(60);
      toast('验证码已发送', '请留意短信', 'success');
    } catch (error: any) {
      toast('发送失败', error.message, 'danger');
    } finally {
      setPhoneSmsBusy(false);
    }
  };

  const saveProfile = async () => {
    if (!me) return;
    const phoneChanged = profile.phone.trim() !== me.phone;
    if (phoneChanged && !/^\d{6}$/.test(phoneCode.trim())) {
      toast('请先验证新手机号', '填写短信验证码后再保存', 'danger');
      return;
    }
    try {
      await api.patch('/api/me', phoneChanged ? { ...profile, smsCode: phoneCode.trim() } : profile);
      await refresh();
      if (phoneChanged) {
        setPhoneCode('');
        setPhoneCountdown(0);
      }
      toast('资料已更新', undefined, 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    }
  };

  const saveSettings = async (payload: Record<string, unknown>, message = '设置已保存') => {
    try {
      await updateSettings(payload);
      toast(message, undefined, 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    }
  };

  const toggleNotice = (key: keyof typeof notice, value: boolean, serverKey: string, label: string) => {
    setNotice((prev) => ({ ...prev, [key]: value }));
    void saveSettings({ [serverKey]: value }, `${label}${value ? '已开启' : '已关闭'}`);
  };

  const askNotifyPermission = async () => {
    const result = await requestNotifyPermission();
    setNotifyState(result);
    if (result === 'granted') {
      toast('桌面通知已开启', '离开页面时也能收到新消息与 DING 提醒', 'success');
      void saveSettings({ browserNotify: true });
    } else if (result === 'denied') {
      toast('通知权限被拒绝', '请在浏览器地址栏的站点设置中允许通知', 'danger');
    } else if (result === 'unsupported') {
      toast('当前浏览器不支持桌面通知', '可使用移动端 App 获取强提醒', 'default');
    } else if (result === 'default') {
      toast('尚未授权', '请在浏览器弹窗中点击“允许”', 'default');
    }
  };

  const changePassword = async () => {
    if (passwordForm.next.length < 8) {
      toast('密码过短', '新密码至少 8 位', 'danger');
      return;
    }
    if (passwordForm.next !== passwordForm.confirm) {
      toast('两次输入不一致', '请重新确认新密码', 'danger');
      return;
    }
    setPasswordBusy(true);
    try {
      await api.post('/api/me/password', {
        currentPassword: passwordForm.current,
        newPassword: passwordForm.next
      });
      setPasswordOpen(false);
      setPasswordForm({ current: '', next: '', confirm: '' });
      toast('密码已更新', '其他设备需要重新登录', 'success');
    } catch (error: any) {
      toast('修改失败', error.message, 'danger');
    } finally {
      setPasswordBusy(false);
    }
  };

  return (
    <div className="page">
      <PageHead
        index="12 / SETTINGS"
        title="设置"
        desc="个人资料、隐私、通知、安全与加密策略。所有设置仅对当前账号生效，企业策略优先于个人设置。"
        actions={<Tag tone="acid">v1.0.0</Tag>}
      />

      <div className="settings-layout">
        <nav className="settings-nav">
          {sections.map((item) => (
            <button key={item.key} className={section === item.key ? 'active' : ''} onClick={() => setSection(item.key)}>
              <item.icon size={14} /> {item.label}
            </button>
          ))}
        </nav>

        <div>
          {section === 'profile' ? (
            <section className="settings-section">
              <h3>个人资料</h3>
              <p>这些信息会展示在通讯录、会话与审批流中。</p>
              {me.coverUrl ? <div className="profile-cover settings-cover" style={{ backgroundImage: `url("${me.coverUrl}")` }} /> : null}
              <div className="row" style={{ gap: 14, marginBottom: 18 }}>
                <Avatar name={me.name} id={me.id} size={64} online />
                <div>
                  <strong style={{ fontSize: 17 }}>{me.name}</strong>
                  <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{me.employeeNo} · {formatDate(me.joinDate)} 入职</div>
                  <div className="row" style={{ gap: 6, marginTop: 6 }}>
                    <Tag tone="acid">{me.role === 'admin' ? '管理员' : me.role === 'exec' ? '高管' : '成员'}</Tag>
                    <Tag>{data.departments.find((d) => d.id === me.deptId)?.name}</Tag>
                  </div>
                </div>
              </div>
              <div className="profile-edit">
                <Field label="姓名"><Input value={profile.name} onChange={(event) => setProfile((prev) => ({ ...prev, name: event.target.value }))} /></Field>
                <Field label="职位"><Input value={profile.title} onChange={(event) => setProfile((prev) => ({ ...prev, title: event.target.value }))} /></Field>
                <Field label="手机"><Input value={profile.phone} onChange={(event) => setProfile((prev) => ({ ...prev, phone: event.target.value.replace(/\D/g, '').slice(0, 11) }))} /></Field>
                {me && profile.phone.trim() !== me.phone ? (
                  <Field label="新手机号验证码">
                    <div className="row" style={{ gap: 10 }}>
                      <Input value={phoneCode} onChange={(event) => setPhoneCode(event.target.value.replace(/\D/g, '').slice(0, 6))} placeholder="6 位验证码" />
                      <Btn size="sm" variant="quiet" onClick={sendPhoneCode} disabled={phoneSmsBusy || phoneCountdown > 0}>
                        {phoneSmsBusy ? '发送中…' : phoneCountdown > 0 ? `${phoneCountdown}s` : '获取验证码'}
                      </Btn>
                    </div>
                  </Field>
                ) : null}
                <Field label="邮箱"><Input value={profile.email} onChange={(event) => setProfile((prev) => ({ ...prev, email: event.target.value }))} /></Field>
              </div>
              <div className="row" style={{ marginTop: 16 }}>
                <Btn variant="primary" size="sm" onClick={saveProfile}>保存资料</Btn>
                <Btn size="sm" variant="quiet" onClick={() => avatarRef.current?.click()}>更换头像</Btn>
                {me.avatarUrl ? (
                  <Btn
                    size="sm"
                    variant="quiet"
                    onClick={() => confirm({
                      title: '移除当前头像？',
                      message: '移除后将恢复为姓名首字头像，可随时重新上传。',
                      confirmText: '移除头像',
                      danger: true,
                      onConfirm: async () => {
                        try {
                          await api.patch('/api/me', { avatarUrl: '' });
                          await refresh();
                          toast('头像已移除', undefined, 'success');
                        } catch (error: any) {
                          toast('移除失败', error.message, 'danger');
                          throw error;
                        }
                      }
                    })}
                  >
                    移除头像
                  </Btn>
                ) : null}
                <Btn size="sm" variant="quiet" onClick={() => coverRef.current?.click()}>
                  <ImageIcon size={12} /> {me.coverUrl ? '更换封面' : '上传封面'}
                </Btn>
                {me.coverUrl ? (
                  <Btn
                    size="sm"
                    variant="quiet"
                    onClick={() => confirm({
                      title: '移除个人封面？',
                      message: '移除后资料卡将不再显示封面背景图。',
                      confirmText: '移除封面',
                      danger: true,
                      onConfirm: async () => {
                        try {
                          await api.patch('/api/me', { coverUrl: '' });
                          await refresh();
                          toast('封面已移除', undefined, 'success');
                        } catch (error: any) {
                          toast('移除失败', error.message, 'danger');
                          throw error;
                        }
                      }
                    })}
                  >
                    移除封面
                  </Btn>
                ) : null}
              </div>
              <p className="muted" style={{ fontSize: 12, marginTop: 10, lineHeight: 1.7 }}>
                头像与封面仅支持图片格式，会上传裁剪后保存；封面建议使用 16:7 横图。
              </p>
            </section>
          ) : null}

          {section === 'privacy' ? (
            <section className="settings-section">
              <h3>隐私设置</h3>
              <p>控制他人如何找到你，以及你的在线与已读状态如何展示。</p>
              <Toggle
                label="公开手机号"
                desc="关闭后仅组织管理员可见，通讯录展示脱敏号码"
                checked={privacy.phoneVisible}
                onChange={(value) => {
                  setPrivacy((prev) => ({ ...prev, phoneVisible: value }));
                  saveSettings({ ...privacy, phoneVisible: value });
                }}
              />
              <Toggle
                label="允许通过姓名/工号搜索到我"
                desc="关闭后仅共同群聊成员可搜索"
                checked={privacy.searchable}
                onChange={(value) => {
                  setPrivacy((prev) => ({ ...prev, searchable: value }));
                  saveSettings({ ...privacy, searchable: value });
                }}
              />
              <Toggle
                label="展示在线状态"
                desc="关闭后不显示「在线 / 离开」"
                checked={privacy.onlineStatus}
                onChange={(value) => {
                  setPrivacy((prev) => ({ ...prev, onlineStatus: value }));
                  saveSettings({ ...privacy, onlineStatus: value });
                }}
              />
              <Toggle
                label="发送已读回执"
                desc="关闭后对方看不到你的已读状态，你也看不到对方的"
                checked={privacy.readReceipt}
                onChange={(value) => {
                  setPrivacy((prev) => ({ ...prev, readReceipt: value }));
                  saveSettings({ ...privacy, readReceipt: value });
                }}
              />
              <Toggle
                label="朋友圈默认范围"
                desc="关闭后默认仅自己可见，每次发布需手动选择"
                checked={privacy.momentsScope}
                onChange={(value) => {
                  setPrivacy((prev) => ({ ...prev, momentsScope: value }));
                  saveSettings({ ...privacy, momentsScope: value });
                }}
              />
              <div className="settings-link-row">
                <div>
                  <strong>黑名单管理</strong>
                  <span>查看已拉黑成员并解除拉黑</span>
                </div>
                <Btn size="sm" variant="quiet" icon={<ShieldBan size={13} />} onClick={() => navigate('/blacklist')}>打开黑名单</Btn>
              </div>
            </section>
          ) : null}

          {section === 'notice' ? (
            <section className="settings-section">
              <h3>通知与提醒</h3>
              <p>与移动端保持一致：通知开关即时生效并保存到账号，桌面通知需授权浏览器通知权限。</p>
              <div className="notice-permission-card">
                <div className="row" style={{ gap: 8 }}>
                  <Monitor size={16} />
                  <div className="grow">
                    <strong>浏览器桌面通知</strong>
                    <span>
                      当前状态：
                      {notifyState === 'granted' ? '已授权（离开页面也能收到）' : notifyState === 'denied' ? '已被浏览器拒绝' : notifyState === 'unsupported' ? '当前浏览器不支持' : '尚未授权'}
                    </span>
                  </div>
                </div>
                {notifyState !== 'granted' ? (
                  <Btn size="sm" variant="primary" onClick={() => void askNotifyPermission()}>
                    {notifyState === 'denied' ? '重新检查权限' : '开启桌面通知'}
                  </Btn>
                ) : (
                  <Tag tone="ok"><Check size={9} /> 已开启</Tag>
                )}
              </div>
              <Toggle
                label="新消息通知"
                desc="单聊与群聊的新消息提醒（含桌面通知）"
                checked={notice.message}
                onChange={(value) => toggleNotice('message', value, 'noticeMessage', '新消息通知')}
              />
              <Toggle
                label="审批与公文"
                desc="待你处理的审批、公文节点提醒"
                checked={notice.approval}
                onChange={(value) => toggleNotice('approval', value, 'noticeApproval', '审批与公文通知')}
              />
              <Toggle
                label="公告与 DING"
                desc="全员公告、部门通知与催读"
                checked={notice.announcement}
                onChange={(value) => toggleNotice('announcement', value, 'noticeAnnouncement', '公告与 DING 通知')}
              />
              <Toggle
                label="新消息提示音"
                desc="收到非 DING 新消息时播放提示音（移动端为系统提示音）"
                checked={notice.sound}
                onChange={(value) => toggleNotice('sound', value, 'noticeSound', '新消息提示音')}
              />
              <Toggle
                label="DING 强提醒声音"
                desc="收到 DING 时弹出全屏提醒并播放声音，移动端与网页端逻辑一致"
                checked={notice.dingSound}
                onChange={(value) => toggleNotice('dingSound', value, 'dingSound', 'DING 强提醒声音')}
              />
              <Toggle
                label="DING 语音播报"
                desc="收到 DING 时朗读发送人部门、职务、姓名与内容；关闭后仅播放提示音"
                checked={notice.dingTts}
                onChange={(value) => toggleNotice('dingTts', value, 'dingTts', 'DING 语音播报')}
              />
              <Toggle
                label="免打扰时段"
                desc="22:00 — 08:00 仅保留 DING 与会议提醒"
                checked={notice.dnd}
                onChange={(value) => toggleNotice('dnd', value, 'noticeDnd', '免打扰时段')}
              />
              <Toggle
                label="自动下载媒体"
                desc="Wi-Fi 下自动下载聊天中的图片与视频（网页端仅作为偏好同步）"
                checked={notice.autoDownload}
                onChange={(value) => toggleNotice('autoDownload', value, 'autoDownloadMedia', '自动下载媒体')}
              />
              <div className="row" style={{ gap: 8, marginTop: 12 }}>
                <Btn
                  size="sm"
                  variant="quiet"
                  icon={<Volume2 size={13} />}
                  onClick={() => playDingFallback()}
                >
                  试听提示音
                </Btn>
                <Btn
                  size="sm"
                  variant="quiet"
                  icon={<BellRing size={13} />}
                  onClick={() => { void playDingSpeech('DING 强提醒测试，请及时处理待办事项'); }}
                >
                  测试 DING 语音
                </Btn>
              </div>
            </section>
          ) : null}

          {section === 'security' ? (
            <section className="settings-section">
              <h3>账号安全</h3>
              <p>登录设备、两步验证与远程下线。异常登录会触发安全通知。</p>
              <span className="eyebrow">ACTIVE DEVICES</span>
              <div style={{ marginTop: 6 }}>
                {sessions.length === 0 ? <p className="muted" style={{ fontSize: 12 }}>正在读取登录设备…</p> : null}
                {sessions.map((session) => (
                  <div key={session.id} className="device-row">
                    <div className="row" style={{ gap: 10 }}>
                      {/Mobile|Android|iPhone/i.test(session.userAgent) ? <Smartphone size={18} /> : <Laptop size={18} />}
                      <div>
                        <strong>{session.userAgent.split(')')[0].replace('Mozilla/5.0', '').trim().slice(0, 46) || '未知设备'}</strong>
                        <span>
                          {session.ip || '内网'} · {formatDate(session.createdAt)} 登录
                        </span>
                      </div>
                    </div>
                    {session.current ? (
                      <Tag tone="ok">当前设备</Tag>
                    ) : (
                      <Btn
                        size="sm"
                        variant="quiet"
                        onClick={() => confirm({
                          title: '将这台设备下线？',
                          message: '该设备上的登录状态会立即失效，需要重新输入账号密码。不能通过撤销恢复原登录状态。',
                          confirmText: '确认下线',
                          danger: true,
                          onConfirm: async () => {
                            try {
                              await api.del(`/api/me/sessions/${session.id}`);
                              setSessions((prev) => prev.filter((item) => item.id !== session.id));
                              toast('设备已下线', '该设备需要重新登录', 'success');
                            } catch (error: any) {
                              toast('下线失败', error.message, 'danger');
                              throw error;
                            }
                          }
                        })}
                      >
                        下线
                      </Btn>
                    )}
                  </div>
                ))}
              </div>
              <div className="row" style={{ gap: 8, marginTop: 16, flexWrap: 'wrap' }}>
                <Btn size="sm" variant="quiet" onClick={() => setPasswordOpen(true)}>修改密码</Btn>
                <Btn size="sm" variant="quiet" icon={<ShieldBan size={13} />} onClick={() => navigate('/blacklist')}>黑名单管理</Btn>
                <Btn size="sm" variant="quiet" icon={<Phone size={13} />} onClick={() => navigate('/calls')}>通话记录</Btn>
                <Btn size="sm" variant="quiet" icon={<Info size={13} />} onClick={() => navigate('/settings/about')}>关于与协议</Btn>
              </div>
            </section>
          ) : null}

          {section === 'crypto' ? (
            <section className="settings-section">
              <h3>加密设置</h3>
              <p>端到端加密默认关闭，消息以普通方式传输；仅在具体会话的「更多」中手动开启后才加密。单聊必须双方都开启；群聊由群主或管理员开启。</p>
              <div className="row" style={{ gap: 10, padding: '14px 0', borderBottom: '1px solid var(--line)' }}>
                <span className="app-icon" style={{ width: 38, height: 38 }}><Lock size={17} /></span>
                <div className="grow">
                  <strong style={{ fontSize: 14 }}>端到端加密（按会话开启）</strong>
                  <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>AES-256-GCM · 会话级密钥派生</div>
                </div>
                <Tag tone="neutral">默认关闭</Tag>
              </div>
              <div className="info-block" style={{ marginTop: 12 }}>
                <span className="eyebrow">HOW TO ENABLE</span>
                <p>
                  打开任意单聊或群聊 → 点击右上角「更多」→ 选择「开启端到端加密」。
                  单聊需双方都开启后生效；群聊仅群主、群管理员或平台管理员可开启；开启后消息只保存密文。
                </p>
              </div>
              <div className="info-block" style={{ marginTop: 16 }}>
                <span className="eyebrow">KEY STATUS</span>
                <p>当前设备密钥已生成并保存在本地。企业合规托管未开启，管理员无法解密你的保密会话。</p>
                <div className="row" style={{ gap: 6 }}>
                  <KeyRound size={12} />
                  <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                    FINGERPRINT · {keyFingerprint || '正在生成…'}
                  </span>
                </div>
              </div>
              <div className="row" style={{ gap: 8, marginTop: 14 }}>
                <Btn size="sm" variant="quiet" onClick={() => setCryptoInfoOpen(true)}>查看加密说明</Btn>
              </div>
            </section>
          ) : null}

          {section === 'appearance' ? (
            <section className="settings-section">
              <h3>外观与语言</h3>
              <p>与移动端保持一致的主题策略：支持跟随系统、浅色、深色三种模式；语言切换即时生效并保存到账号。</p>
              <div className="theme-mode-grid">
                <button
                  type="button"
                  className={`theme-mode-card${themeMode === 'system' ? ' active' : ''}`}
                  onClick={() => setThemeMode('system')}
                >
                  <div className="row" style={{ gap: 8 }}><Monitor size={16} /><strong>跟随系统</strong></div>
                  <p>根据操作系统自动切换明暗模式</p>
                  {themeMode === 'system' ? <Tag tone="acid">当前</Tag> : null}
                </button>
                <button
                  type="button"
                  className={`theme-mode-card light${themeMode === 'light' ? ' active' : ''}`}
                  onClick={() => setThemeMode('light')}
                >
                  <div className="row" style={{ gap: 8 }}><Sun size={16} /><strong>纸白 · LIGHT</strong></div>
                  <p>暖纸底 · 墨黑文字 · 荧光绿强调</p>
                  {themeMode === 'light' ? <Tag tone="acid">当前</Tag> : null}
                </button>
                <button
                  type="button"
                  className={`theme-mode-card dark${themeMode === 'dark' ? ' active' : ''}`}
                  onClick={() => setThemeMode('dark')}
                >
                  <div className="row" style={{ gap: 8 }}><Moon size={16} /><strong>墨夜 · DARK</strong></div>
                  <p>深色底 · 暖白文字 · 同色强调</p>
                  {themeMode === 'dark' ? <Tag tone="acid">当前</Tag> : null}
                </button>
              </div>
              <div style={{ marginTop: 18 }}>
                <Toggle label="减少动效" desc="降低页面切换与列表动画幅度" checked={stored.reduceMotion ?? false} onChange={(value) => saveSettings({ reduceMotion: value })} />
                <Toggle label="固定装饰纹样" desc="保持品牌装饰纹样显示（与移动端一致，默认开启）" checked={true} onChange={() => toast('装饰纹样已固定开启', '与移动端保持一致', 'default')} />
                <div className="settings-link-row">
                  <div className="row" style={{ gap: 8 }}>
                    <Globe2 size={15} />
                    <div>
                      <strong>语言 / Language</strong>
                      <span>简体中文 · English（导航与设置优先切换）</span>
                    </div>
                  </div>
                  <div className="row" style={{ gap: 6 }}>
                    <Btn size="sm" variant={lang === 'zh' ? 'primary' : 'quiet'} onClick={() => { setLang('zh'); toast('已切换为简体中文', undefined, 'success'); }}>简体中文</Btn>
                    <Btn size="sm" variant={lang === 'en' ? 'primary' : 'quiet'} onClick={() => { setLang('en'); toast('Switched to English', undefined, 'success'); }}>English</Btn>
                  </div>
                </div>
              </div>
            </section>
          ) : null}

          {section === 'about' ? (
            <section className="settings-section">
              <h3>关于与协议</h3>
              <p>组织介绍、联系方式、用户协议、隐私政策与儿童个人信息保护规则。</p>
              <div className="profile-rows">
                <div className="profile-row"><span>当前版本</span><strong>{isDesktopClient ? `Windows 客户端 v${desktopVersion || '—'}` : 'Web 3.4.6'}</strong></div>
                {!isDesktopClient ? (
                  <div className="profile-row"><span>安卓客户端最新版</span><strong>{latestRelease ? `${latestRelease.versionName}（${latestRelease.versionCode}）` : '读取中…'}</strong></div>
                ) : null}
                <div className="profile-row"><span>组织</span><strong>{data.tenant.name}</strong></div>
                <div className="profile-row"><span>部署</span><strong>私有化部署 · {data.tenant.domain}</strong></div>
              </div>
              <div className="settings-link-row">
                <div>
                  <strong>用户协议、隐私政策与联系方式</strong>
                  <span>查看三份协议全文与组织联系方式</span>
                </div>
                <Btn size="sm" variant="quiet" icon={<Info size={13} />} onClick={() => navigate('/settings/about')}>查看</Btn>
              </div>
              <div className="settings-link-row">
                <div>
                  <strong>检查客户端更新</strong>
                  <span>{isDesktopClient ? '检查 Windows 客户端新版本并后台下载校验' : '查看安卓客户端最新版本与更新说明'}</span>
                </div>
                <div className="row" style={{ gap: 6 }}>
                  {isDesktopClient ? (
                    <Btn size="sm" variant="quiet" onClick={() => navigate('/desktop')}>客户端设置</Btn>
                  ) : null}
                  <Btn size="sm" variant="quiet" disabled={updateChecking} onClick={() => void checkAppUpdate()}>
                    {updateChecking ? '检查中…' : '检查更新'}
                  </Btn>
                </div>
              </div>
              <div className="settings-link-row">
                <div>
                  <strong>帮助中心与新手引导</strong>
                  <span>使用指南、快捷键（⌘/Ctrl + K）、DING 强提醒与常见问题</span>
                </div>
                <div className="row" style={{ gap: 6 }}>
                  <Btn
                    size="sm"
                    variant="quiet"
                    onClick={() => {
                      window.dispatchEvent(new Event('wepo:onboarding'));
                      toast('已打开新手引导', undefined, 'success');
                    }}
                  >
                    重看引导
                  </Btn>
                  <Btn size="sm" variant="quiet" onClick={() => navigate('/help')}>帮助中心</Btn>
                </div>
              </div>
              <div className="settings-link-row">
                <div>
                  <strong>退出登录</strong>
                  <span>退出后需要重新输入账号密码，未发送草稿可能丢失</span>
                </div>
                <Btn
                  size="sm"
                  variant="danger"
                  icon={<LogOut size={13} />}
                  onClick={() => confirm({
                    title: '退出当前账号？',
                    message: '退出后需要重新输入账号密码，未发送的草稿和本地未保存内容可能丢失。',
                    confirmText: '退出登录',
                    danger: true,
                    onConfirm: logout
                  })}
                >
                  退出登录
                </Btn>
              </div>
            </section>
          ) : null}

          {section === 'android' && android ? (
            <section className="settings-section">
              <h3>安卓客户端</h3>
              <p>当前运行于 WEPO 安卓客户端，支持应用内检查更新与服务器切换。</p>
              <div className="profile-rows">
                <div className="profile-row">
                  <span>当前版本</span>
                  <strong>v{android.getVersionName()}（{android.getVersionCode()}）</strong>
                </div>
                <div className="profile-row">
                  <span>服务器</span>
                  <strong className="mono" style={{ fontSize: 12 }}>{android.getServerUrl()}</strong>
                </div>
                <div className="profile-row">
                  <span>更新机制</span>
                  <strong>强制更新 / 可选更新</strong>
                </div>
              </div>
              <div className="row" style={{ gap: 8, marginTop: 16 }}>
                <Btn variant="primary" size="sm" onClick={() => android.checkUpdate()}>检查更新</Btn>
                <Btn size="sm" variant="quiet" onClick={() => android.openServerSettings()}>服务器设置</Btn>
              </div>
            </section>
          ) : null}

          <section className="settings-section settings-logout-section" style={{ marginTop: 0 }}>
            <div className="between">
              <div>
                <h3 style={{ marginBottom: 2 }}>{data.tenant.name}</h3>
                <p style={{ fontSize: 12, color: 'var(--muted)' }}>{data.tenant.sub} · {data.tenant.domain} · 私有化部署</p>
              </div>
              <div className="row" style={{ gap: 6 }}>
                <Tag><Check size={9} /> 安全加固</Tag>
                <Tag>v3.4.0</Tag>
              </div>
            </div>
            <div className="settings-quick-links">
              <Link to="/notifications" className="btn btn-quiet btn-sm"><Bell size={13} /> 通知中心</Link>
              <Link to="/blacklist" className="btn btn-quiet btn-sm"><ShieldBan size={13} /> 黑名单</Link>
              <Link to="/settings/about" className="btn btn-quiet btn-sm"><Info size={13} /> 关于与协议</Link>
              <Link to="/help" className="btn btn-quiet btn-sm"><Info size={13} /> 帮助中心</Link>
              <Link to="/calls" className="btn btn-quiet btn-sm"><Phone size={13} /> 通话记录</Link>
              <button
                type="button"
                className="btn btn-danger btn-sm settings-logout-btn"
                onClick={() => confirm({
                  title: '退出当前账号？',
                  message: '退出后需要重新输入账号密码，未发送的草稿和本地未保存内容可能丢失。',
                  confirmText: '退出登录',
                  danger: true,
                  onConfirm: logout
                })}
              >
                <LogOut size={13} /> 退出登录
              </button>
            </div>
          </section>
        </div>
      </div>

      <Modal
        open={passwordOpen}
        onClose={() => setPasswordOpen(false)}
        title="修改密码"
        subtitle="更新后其他设备上的会话将失效"
        width={460}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setPasswordOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={changePassword} disabled={passwordBusy}>
              {passwordBusy ? '正在更新…' : '确认修改'}
            </Btn>
          </>
        }
      >
        <Field label="当前密码" required>
          <Input
            type="password"
            value={passwordForm.current}
            onChange={(event) => setPasswordForm((prev) => ({ ...prev, current: event.target.value }))}
            autoComplete="current-password"
          />
        </Field>
        <Field label="新密码" hint="至少 8 位" required>
          <Input
            type="password"
            value={passwordForm.next}
            onChange={(event) => setPasswordForm((prev) => ({ ...prev, next: event.target.value }))}
            autoComplete="new-password"
          />
        </Field>
        <Field label="确认新密码" required>
          <Input
            type="password"
            value={passwordForm.confirm}
            onChange={(event) => setPasswordForm((prev) => ({ ...prev, confirm: event.target.value }))}
            autoComplete="new-password"
          />
        </Field>
      </Modal>

      <input
        ref={avatarRef}
        type="file"
        accept="image/*"
        hidden
        onChange={(event) => {
          const file = event.target.files?.[0];
          if (file) uploadAvatar(file);
          event.target.value = '';
        }}
      />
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

      <Modal
        open={updateOpen}
        onClose={() => setUpdateOpen(false)}
        title="客户端更新"
        subtitle={latestRelease ? `最新版本 v${latestRelease.versionName}（${latestRelease.versionCode}）` : ''}
        width={480}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setUpdateOpen(false)}>关闭</Btn>
            {!isDesktopClient ? (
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
              {latestRelease.size ? <div className="profile-row"><span>安装包大小</span><strong>{(Number(latestRelease.size) / 1024 / 1024).toFixed(1)} MB</strong></div> : null}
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

      <Modal
        open={cryptoInfoOpen}
        onClose={() => setCryptoInfoOpen(false)}
        title="端到端加密说明"
        subtitle="密钥仅保存在本机，服务端无法解密消息内容"
        width={540}
        footer={<Btn variant="primary" onClick={() => setCryptoInfoOpen(false)}>知道了</Btn>}
      >
        <div className="info-block">
          <span className="eyebrow">IDENTITY</span>
          <p>每个账号在当前浏览器生成 ECDH P-256 身份密钥对，公钥注册到服务端，私钥只保存在本机 localStorage。</p>
        </div>
        <div className="info-block">
          <span className="eyebrow">DIRECT / 单聊</span>
          <p>双方使用各自私钥与对方公钥协商 AES-256-GCM 会话密钥。服务端只保存密文、初始化向量与时间戳。</p>
        </div>
        <div className="info-block">
          <span className="eyebrow">GROUP / 群聊</span>
          <p>首次发送时生成随机群密钥，并用每位成员的公钥通过 ECDH 包装成独立密钥信封。成员登录注册公钥后即可解密。</p>
        </div>
        <div className="info-block">
          <span className="eyebrow">LIMITS</span>
          <p>清除浏览器数据会丢失本机私钥，历史密文将无法恢复；多设备需要各自的设备密钥。万人群为兼顾审计与实时性采用传输加密。</p>
        </div>
        <div className="profile-row">
          <span>当前设备指纹</span>
          <strong className="mono">{keyFingerprint || '生成中'}</strong>
        </div>
      </Modal>
    </div>
  );
}
