import { useEffect, useRef, useState } from 'react';
import {
  Bell,
  Check,
  Fingerprint,
  KeyRound,
  Laptop,
  Lock,
  Moon,
  Palette,
  ShieldCheck,
  Smartphone,
  Sun,
  UserRound
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { encryptionEnabled, ensureIdentity, fingerprint, setEncryptionEnabled } from '../crypto';
import { Avatar, Btn, Field, Input, Modal, PageHead, Tag, Toggle } from '../components/UI';
import { formatDate } from '../utils';

type SectionKey = 'profile' | 'privacy' | 'notice' | 'security' | 'crypto' | 'appearance' | 'android';

const SECTIONS: { key: SectionKey; label: string; icon: any }[] = [
  { key: 'profile', label: '个人资料', icon: UserRound },
  { key: 'privacy', label: '隐私设置', icon: ShieldCheck },
  { key: 'notice', label: '通知偏好', icon: Bell },
  { key: 'security', label: '账号安全', icon: Fingerprint },
  { key: 'crypto', label: '加密设置', icon: KeyRound },
  { key: 'appearance', label: '外观', icon: Palette }
];

export default function Settings() {
  const { data, me, refresh, toast, confirm, theme, toggleTheme, followSystem, setFollowSystem } = useApp();
  const [section, setSection] = useState<SectionKey>('profile');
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
    dnd: stored.noticeDnd ?? false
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
  const avatarRef = useRef<HTMLInputElement>(null);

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
      await api.patch('/api/me', { settings: payload });
      await refresh();
      toast(message, undefined, 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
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
              <div className="row" style={{ gap: 14, marginBottom: 18 }}>
                <Avatar name={me.name} id={me.id} size={64} online />
                <div>
                  <strong style={{ fontSize: 15 }}>{me.name}</strong>
                  <div className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>{me.employeeNo} · {formatDate(me.joinDate)} 入职</div>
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
              </div>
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
            </section>
          ) : null}

          {section === 'notice' ? (
            <section className="settings-section">
              <h3>通知偏好</h3>
              <p>选择哪些事件会通过应用内与桌面推送提醒你。</p>
              <Toggle
                label="新消息通知"
                desc="单聊与群聊的新消息提醒"
                checked={notice.message}
                onChange={(value) => {
                  setNotice((prev) => ({ ...prev, message: value }));
                  saveSettings({ noticeMessage: value });
                }}
              />
              <Toggle
                label="审批与公文"
                desc="待你处理的审批、公文节点提醒"
                checked={notice.approval}
                onChange={(value) => {
                  setNotice((prev) => ({ ...prev, approval: value }));
                  saveSettings({ noticeApproval: value });
                }}
              />
              <Toggle
                label="公告与 DING"
                desc="全员公告、部门通知与催读"
                checked={notice.announcement}
                onChange={(value) => {
                  setNotice((prev) => ({ ...prev, announcement: value }));
                  saveSettings({ noticeAnnouncement: value });
                }}
              />
              <Toggle
                label="免打扰时段"
                desc="22:00 — 08:00 仅保留 DING 电话提醒"
                checked={notice.dnd}
                onChange={(value) => {
                  setNotice((prev) => ({ ...prev, dnd: value }));
                  saveSettings({ noticeDnd: value });
                }}
              />
            </section>
          ) : null}

          {section === 'security' ? (
            <section className="settings-section">
              <h3>账号安全</h3>
              <p>登录设备、两步验证与远程下线。异常登录会触发安全通知。</p>
              <span className="eyebrow">ACTIVE DEVICES</span>
              <div style={{ marginTop: 6 }}>
                {sessions.length === 0 ? <p className="muted" style={{ fontSize: 10 }}>正在读取登录设备…</p> : null}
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
              <div className="row" style={{ gap: 8, marginTop: 16 }}>
                <Btn size="sm" variant="quiet" onClick={() => setPasswordOpen(true)}>修改密码</Btn>
              </div>
            </section>
          ) : null}

          {section === 'crypto' ? (
            <section className="settings-section">
              <h3>加密设置</h3>
              <p>单聊默认端到端加密，服务端只保存密文；群聊使用传输加密与群密钥。</p>
              <div className="row" style={{ gap: 10, padding: '14px 0', borderBottom: '1px solid var(--line)' }}>
                <span className="app-icon" style={{ width: 38, height: 38 }}><Lock size={17} /></span>
                <div className="grow">
                  <strong style={{ fontSize: 12 }}>单聊端到端加密</strong>
                  <div className="mono" style={{ fontSize: 8, color: 'var(--muted)' }}>AES-256-GCM · 会话级密钥派生</div>
                </div>
                <Tag tone={e2e ? 'ok' : 'danger'}>{e2e ? '已启用' : '已关闭'}</Tag>
              </div>
              <Toggle
                label="默认加密新消息"
                desc="关闭后新消息将以明文传输，建议仅在可信内网临时关闭"
                checked={e2e}
                onChange={(value) => {
                  setE2e(value);
                  setEncryptionEnabled(value);
                  toast(value ? '端到端加密已开启' : '端到端加密已关闭', value ? '新消息将只保存密文' : '新消息将以明文存储', value ? 'success' : 'danger');
                }}
              />
              <div className="info-block" style={{ marginTop: 16 }}>
                <span className="eyebrow">KEY STATUS</span>
                <p>当前设备密钥已生成并保存在本地。企业合规托管未开启，管理员无法解密你的保密会话。</p>
                <div className="row" style={{ gap: 6 }}>
                  <KeyRound size={12} />
                  <span className="mono" style={{ fontSize: 8, color: 'var(--muted)' }}>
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
              <h3>外观</h3>
              <p>瑞士国际主义设计语言：纸白、墨黑与荧光绿，零圆角与细线结构。</p>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                <button
                  className="card"
                  style={{ textAlign: 'left', borderColor: theme === 'light' ? 'var(--ink)' : 'var(--line)', cursor: 'pointer', background: '#f4f2ed', color: '#0d0d0d' }}
                  onClick={() => theme !== 'light' && toggleTheme()}
                >
                  <div className="row" style={{ gap: 8 }}><Sun size={16} /><strong style={{ fontSize: 12 }}>纸白 · LIGHT</strong></div>
                  <p style={{ fontSize: 10, marginTop: 8, opacity: 0.6 }}>暖纸底 · 墨黑文字 · 荧光绿强调</p>
                  {theme === 'light' ? <Tag tone="acid">当前</Tag> : null}
                </button>
                <button
                  className="card"
                  style={{ textAlign: 'left', borderColor: theme === 'dark' ? 'var(--ink)' : 'var(--line)', cursor: 'pointer', background: '#0f1216', color: '#f2f0ea' }}
                  onClick={() => theme !== 'dark' && toggleTheme()}
                >
                  <div className="row" style={{ gap: 8 }}><Moon size={16} /><strong style={{ fontSize: 12 }}>墨夜 · DARK</strong></div>
                  <p style={{ fontSize: 10, marginTop: 8, opacity: 0.6 }}>深色底 · 暖白文字 · 同色强调</p>
                  {theme === 'dark' ? <Tag tone="acid">当前</Tag> : null}
                </button>
              </div>
              <div style={{ marginTop: 18 }}>
                <Toggle label="跟随系统外观" desc="根据操作系统自动切换明暗模式" checked={followSystem} onChange={setFollowSystem} />
                <Toggle label="减少动效" desc="降低页面切换与列表动画幅度" checked={stored.reduceMotion ?? false} onChange={(value) => saveSettings({ reduceMotion: value })} />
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
                  <strong className="mono" style={{ fontSize: 10 }}>{android.getServerUrl()}</strong>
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

          <section className="settings-section" style={{ marginTop: 0 }}>
            <div className="between">
              <div>
                <h3 style={{ marginBottom: 2 }}>{data.tenant.name}</h3>
                <p style={{ fontSize: 10, color: 'var(--muted)' }}>{data.tenant.sub} · {data.tenant.domain} · 私有化部署</p>
              </div>
              <div className="row" style={{ gap: 6 }}>
                <Tag><Check size={9} /> 安全加固</Tag>
                <Tag>v1.0.0</Tag>
              </div>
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
