import { useState, type ReactNode } from 'react';
import {
  Activity,
  Bell,
  Check,
  Copy,
  DownloadCloud,
  FolderOpen,
  Monitor,
  Palette,
  Power,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  Wifi,
  Zap
} from 'lucide-react';
import { useApp } from '../store';
import { useDesktopSettings, useShellStatus } from '../desktopClient';
import type { DesktopSettings } from '../desktop';
import { VerifiedBadge } from '../components/OfficialBadge';

function formatUptime(seconds?: number) {
  const total = Math.max(0, Math.floor(Number(seconds) || 0));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const secs = total % 60;
  if (hours > 0) return `${hours} 小时 ${minutes} 分钟`;
  if (minutes > 0) return `${minutes} 分钟 ${secs} 秒`;
  return `${secs} 秒`;
}

function DsSwitch({
  checked,
  onChange,
  disabled = false,
  label
}: {
  checked: boolean;
  onChange: (next: boolean) => void;
  disabled?: boolean;
  label: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      className={`ds-switch${checked ? ' is-on' : ''}`}
      disabled={disabled}
      onClick={() => onChange(!checked)}
    >
      <i />
    </button>
  );
}

function DsRow({
  icon,
  title,
  desc,
  children
}: {
  icon?: ReactNode;
  title: string;
  desc?: string;
  children?: ReactNode;
}) {
  return (
    <div className="ds-row">
      {icon ? <span className="ds-row-icon">{icon}</span> : null}
      <div className="ds-row-copy">
        <strong>{title}</strong>
        {desc ? <em>{desc}</em> : null}
      </div>
      {children ? <div className="ds-row-control">{children}</div> : null}
    </div>
  );
}

function DsSlider({
  label,
  value,
  min,
  max,
  step,
  unit,
  onChange
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  unit: string;
  onChange: (value: number) => void;
}) {
  return (
    <label className="ds-slider">
      <span className="ds-slider-head">
        <em>{label}</em>
        <b>
          {value}
          {unit}
        </b>
      </span>
      <input type="range" min={min} max={max} step={step} value={value} onChange={(event) => onChange(Number(event.target.value))} />
    </label>
  );
}

export default function DesktopSettings() {
  const { toast, confirm } = useApp();
  const { bridge, settings, updateSettings } = useDesktopSettings();
  const { status, refresh } = useShellStatus(5000);
  const [checking, setChecking] = useState(false);
  const [installing, setInstalling] = useState(false);
  const [busyKey, setBusyKey] = useState('');

  if (!bridge) {
    return (
      <div className="page ds-page">
        <div className="ds-browser-fallback">
          <span className="eyebrow">WEPO / WINDOWS CLIENT</span>
          <h1>Windows 客户端专属设置</h1>
          <p>当前正在浏览器中访问，此页面用于管理 WEPO 维科办公 Windows 客户端的窗口、悬浮助手、通知、保活与独立更新。</p>
          <p>请下载并安装 Windows 客户端后使用本页面。</p>
        </div>
      </div>
    );
  }

  const patch = async (key: keyof DesktopSettings, value: any, message?: string) => {
    setBusyKey(String(key));
    try {
      await updateSettings({ [key]: value } as Partial<DesktopSettings>);
      if (message) toast(message, undefined, 'success');
      void refresh();
    } catch (error: any) {
      toast('设置失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setBusyKey('');
    }
  };

  const checkUpdates = async () => {
    if (checking) return;
    setChecking(true);
    try {
      const result = await bridge.checkForUpdates();
      if (result.status === 'latest') {
        toast('已是最新版本', `Windows 客户端 v${result.versionName || status?.versionName || ''}`, 'success');
      } else if (result.status === 'available' || result.status === 'downloading') {
        toast('发现新版本', `v${result.versionName || ''} 正在下载，完成后可在本页一键安装`, 'default');
      } else {
        toast('检查更新失败', result.message || '请检查网络后重试', 'danger');
      }
      void refresh();
    } catch (error: any) {
      toast('检查更新失败', error?.message || '请检查网络后重试', 'danger');
    } finally {
      setChecking(false);
    }
  };

  const installPending = async () => {
    if (installing) return;
    setInstalling(true);
    try {
      const result = await bridge.installUpdate();
      if (result.started) {
        toast('正在安装更新', `即将重启并完成 v${result.versionName || ''} 静默升级`, 'default');
      } else {
        toast('暂无可安装更新', '请先检查更新并等待下载完成', 'default');
      }
      void refresh();
    } catch (error: any) {
      toast('启动安装失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setInstalling(false);
    }
  };

  const resetAll = () => {
    confirm({
      title: '恢复默认客户端设置？',
      message: '将重置悬浮助手外观与位置、通知提醒、启动动画、开机自启动等客户端选项；不会影响聊天记录与账号数据。',
      confirmText: '恢复默认',
      onConfirm: async () => {
        await updateSettings({
          autoStart: true,
          splashEnabled: true,
          assistantEnabled: true,
          assistantOpacity: 0.96,
          assistantWidth: 248,
          assistantHeight: 384,
          assistantX: null,
          assistantY: null,
          aiWidth: 420,
          aiHeight: 560,
          aiX: null,
          aiY: null,
          callAlertEnabled: true,
          dingAlertEnabled: true,
          nativeToastEnabled: true
        });
        toast('已恢复默认客户端设置', undefined, 'success');
        void refresh();
      }
    });
  };

  const copyDiagnostics = async () => {
    try {
      const payload = JSON.stringify(
        {
          version: status?.versionName,
          versionCode: status?.versionCode,
          packaged: status?.packaged,
          pid: status?.pid,
          webviewVersion: status?.webviewVersion,
          online: status?.online,
          dataDir: status?.dataDir,
          logsDir: status?.logsDir,
          settings
        },
        null,
        2
      );
      await navigator.clipboard.writeText(payload);
      toast('诊断信息已复制', '可粘贴发送给技术支持用于排查问题', 'success');
    } catch {
      toast('复制失败', '当前环境无法访问剪贴板', 'danger');
    }
  };

  const opacityPercent = Math.round((settings.assistantOpacity || 0.94) * 100);
  const heroOnline = status ? status.online : true;
  const downloading = Boolean(status?.update?.downloading);
  const pending = Boolean(status?.update?.pending);
  const updateProgress = Number(status?.update?.progress || 0);

  return (
    <div className="page ds-page">
      <section className="ds-hero">
        <div className="ds-hero-deco" aria-hidden="true">
          <svg viewBox="0 0 420 260" className="ds-hero-globe">
            <circle cx="300" cy="130" r="118" />
            <ellipse cx="300" cy="130" rx="118" ry="34" />
            <ellipse cx="300" cy="130" rx="118" ry="72" />
            <ellipse cx="300" cy="130" rx="118" ry="106" />
            <ellipse cx="300" cy="130" rx="44" ry="118" />
            <ellipse cx="300" cy="130" rx="82" ry="118" />
            <ellipse cx="300" cy="130" rx="160" ry="46" transform="rotate(-20 300 130)" strokeDasharray="60 10 4 10" />
            <circle cx="188" cy="112" r="3" />
            <circle cx="352" cy="168" r="2.6" />
            <path d="M188 112 L300 130 L352 168" />
          </svg>
          <div className="ds-hero-glow" />
        </div>
        <div className="ds-hero-main">
          <span className="eyebrow">WEPO / WINDOWS CLIENT PROFESSIONAL</span>
          <h1>
            Windows 客户端
            <span className="ds-hero-ver">v{status?.versionName || '—'}</span>
          </h1>
          <p>定制无边框高性能外壳 · 内嵌 WebView2 深度权限与桌面能力 · 全球视野启动体验 · 极致后台保活在线</p>
          <div className="ds-hero-chips">
            <span className={`ds-chip ${heroOnline ? 'is-acid' : 'is-warn'}`}>
              <i />
              {heroOnline ? '实时在线' : '网络重连中'}
            </span>
            <span className="ds-chip">BUILD {status?.versionCode || '—'}</span>
            <span className="ds-chip">{status?.packaged ? '正式安装版' : '开发调试版'}</span>
            <span className="ds-chip">无边框定制窗口</span>
            <span className="ds-chip">ALWAYS ONLINE</span>
          </div>
        </div>
        <div className="ds-hero-seal">
          <VerifiedBadge label="常任理事会 · 官方认证" size={26} tone="dark" />
          <span className="ds-hero-seal-meta">WEPO INTERNAL OS · SECURE CHANNEL</span>
        </div>
      </section>

      <div className="ds-grid">
        <section className="ds-card ds-span-2">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <Sparkles size={17} />
            </span>
            <div>
              <span className="eyebrow">FLOATING ASSISTANT</span>
              <h2>悬浮助手</h2>
            </div>
            <span className={`ds-tag ${settings.assistantEnabled ? 'is-acid' : ''}`}>{settings.assistantEnabled ? '已启用' : '已关闭'}</span>
          </div>
          <DsRow
            icon={<Sparkles size={15} />}
            title="启用悬浮助手"
            desc="独立无边框置顶悬浮窗口，独立于客户端主窗口：关闭主窗口后仍可悬浮；展示 WEPO 维科生态协会标识、姓名、部门、职务与常任理事会官方认证蓝 V 徽章，以及待审批、待处理、日程与数据概览，并可展开维科 AI 智能助手"
          >
            <DsSwitch
              label="启用悬浮助手"
              checked={settings.assistantEnabled}
              disabled={busyKey === 'assistantEnabled'}
              onChange={(next) => void patch('assistantEnabled', next, next ? '悬浮助手已开启' : '悬浮助手已关闭')}
            />
          </DsRow>
          <div className="ds-assistant-tuning">
            <DsSlider
              label="悬浮助手透明度"
              value={opacityPercent}
              min={35}
              max={100}
              step={1}
              unit="%"
              onChange={(value) => void updateSettings({ assistantOpacity: value / 100 })}
            />
            <DsSlider
              label="悬浮助手宽度"
              value={settings.assistantWidth}
              min={224}
              max={360}
              step={4}
              unit="px"
              onChange={(value) => void updateSettings({ assistantWidth: value })}
            />
            <DsSlider
              label="悬浮助手高度"
              value={settings.assistantHeight}
              min={320}
              max={560}
              step={8}
              unit="px"
              onChange={(value) => void updateSettings({ assistantHeight: value })}
            />
            <DsSlider
              label="AI 悬浮窗口宽度"
              value={settings.aiWidth}
              min={360}
              max={640}
              step={4}
              unit="px"
              onChange={(value) => void updateSettings({ aiWidth: value })}
            />
            <DsSlider
              label="AI 悬浮窗口高度"
              value={settings.aiHeight}
              min={420}
              max={760}
              step={10}
              unit="px"
              onChange={(value) => void updateSettings({ aiHeight: value })}
            />
          </div>
          <div className="ds-actions-row">
            <span className="ds-actions-label">快捷尺寸</span>
            <button
              type="button"
              className="ds-mini-btn"
              onClick={() => {
                void updateSettings({ assistantWidth: 232, assistantHeight: 352, assistantOpacity: 0.96 });
                toast('已切换为简洁尺寸', undefined, 'success');
              }}
            >
              简洁
            </button>
            <button
              type="button"
              className="ds-mini-btn"
              onClick={() => {
                void updateSettings({ assistantWidth: 248, assistantHeight: 384, assistantOpacity: 0.96 });
                toast('已切换为标准尺寸', undefined, 'success');
              }}
            >
              标准
            </button>
            <button
              type="button"
              className="ds-mini-btn"
              onClick={() => {
                void updateSettings({ assistantWidth: 288, assistantHeight: 448, assistantOpacity: 0.96 });
                toast('已切换为宽松尺寸', undefined, 'success');
              }}
            >
              宽松
            </button>
            <button
              type="button"
              className="ds-mini-btn"
              onClick={() => {
                void updateSettings({ assistantX: null, assistantY: null, aiX: null, aiY: null });
                toast('悬浮窗口位置已重置', undefined, 'success');
              }}
            >
              <RotateCcw size={13} /> 重置位置
            </button>
          </div>
          <p className="ds-hint">
            悬浮助手是独立于客户端主窗口的无边框置顶悬浮窗：可直接拖动卡片顶部移动位置、拖动窗口边缘调整大小，关闭客户端主窗口后仍保持悬浮；关闭悬浮助手后可在本页或托盘菜单随时重新开启，外观与位置自动保存到本机客户端设置。
          </p>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <Palette size={17} />
            </span>
            <div>
              <span className="eyebrow">APPEARANCE &amp; LAUNCH</span>
              <h2>外观与启动</h2>
            </div>
          </div>
          <DsRow icon={<Zap size={15} />} title="冷启动全球视野启动动画" desc="完全冷启动时展示全球视野启动动画；开机托盘后台启动与日常热启动不会播放">
            <DsSwitch
              label="冷启动启动动画"
              checked={settings.splashEnabled}
              disabled={busyKey === 'splashEnabled'}
              onChange={(next) => void patch('splashEnabled', next, next ? '已开启冷启动动画' : '已关闭冷启动动画')}
            />
          </DsRow>
          <DsRow icon={<Monitor size={15} />} title="无边框定制窗口" desc="自绘最小化 / 最大化 / 还原 / 关闭按钮，顶栏可拖动、窗口边缘可缩放，适配 Windows 11 圆角">
            <span className="ds-tag is-acid">已启用</span>
          </DsRow>
          <DsRow icon={<ShieldCheck size={15} />} title="关闭按钮行为" desc="关闭窗口或 Alt+F4 会隐藏到系统托盘并保持后台持续在线；如需完全退出请使用托盘菜单「退出 WEPO」">
            <span className="ds-tag">隐藏到托盘</span>
          </DsRow>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <Bell size={17} />
            </span>
            <div>
              <span className="eyebrow">ALERTS &amp; TOAST</span>
              <h2>通知与强提醒</h2>
            </div>
          </div>
          <DsRow icon={<Bell size={15} />} title="来电弹窗置顶与闪烁" desc="收到语音 / 视频来电时自动将客户端置顶到最前并闪烁任务栏，同时弹出系统来电通知">
            <DsSwitch
              label="来电弹窗置顶与闪烁"
              checked={settings.callAlertEnabled}
              onChange={(next) => void patch('callAlertEnabled', next, next ? '已开启来电弹窗提醒' : '已关闭来电弹窗提醒')}
            />
          </DsRow>
          <DsRow icon={<Sparkles size={15} />} title="DING 强提醒" desc="收到 DING 时置顶弹窗、闪烁并发送高优先级系统通知">
            <DsSwitch
              label="DING 强提醒"
              checked={settings.dingAlertEnabled}
              onChange={(next) => void patch('dingAlertEnabled', next, next ? '已开启 DING 强提醒' : '已关闭 DING 强提醒')}
            />
          </DsRow>
          <DsRow icon={<Bell size={15} />} title="原生系统通知（Toast）" desc="通过 Windows 系统通知中心展示消息、审批、公告与更新提醒，点击通知可直接唤醒客户端">
            <DsSwitch
              label="原生系统通知"
              checked={settings.nativeToastEnabled}
              onChange={(next) => void patch('nativeToastEnabled', next, next ? '已开启原生系统通知' : '已关闭原生系统通知')}
            />
          </DsRow>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <Power size={17} />
            </span>
            <div>
              <span className="eyebrow">AUTOSTART &amp; KEEPALIVE</span>
              <h2>自启动与后台保活</h2>
            </div>
          </div>
          <DsRow icon={<Power size={15} />} title="开机自启动" desc="登录 Windows 后自动以隐藏窗口方式启动到托盘，完全在线并接收消息、来电与 DING">
            <DsSwitch
              label="开机自启动"
              checked={settings.autoStart}
              disabled={busyKey === 'autoStart'}
              onChange={(next) => void patch('autoStart', next, next ? '已开启开机自启动' : '已关闭开机自启动')}
            />
          </DsRow>
          <DsRow icon={<Wifi size={15} />} title="网络与连接保活" desc="每 15 秒探测 OA 服务健康状态；系统休眠唤醒、断网恢复与窗口隐藏时自动唤醒渲染层并保持 WebSocket 心跳与重连">
            <span className={`ds-tag ${heroOnline ? 'is-acid' : ''}`}>{heroOnline ? '保活运行中' : '重连中'}</span>
          </DsRow>
          <DsRow icon={<ShieldCheck size={15} />} title="防休眠与在线保障" desc="后台持续声明系统防空闲休眠，阻止渲染层后台节流；除非在托盘菜单手动退出，否则客户端始终保持在线">
            <span className="ds-tag is-acid">已启用</span>
          </DsRow>
          <div className="ds-actions-row">
            <button
              type="button"
              className="ds-btn"
              onClick={() => {
                bridge.reloadApp();
                toast('正在刷新界面并重新连接…', undefined, 'default');
              }}
            >
              <RefreshCw size={14} /> 重新连接并刷新
            </button>
          </div>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <DownloadCloud size={17} />
            </span>
            <div>
              <span className="eyebrow">UPDATE CHANNEL</span>
              <h2>独立更新</h2>
            </div>
            <span className={`ds-tag ${pending ? 'is-acid' : ''}`}>{pending ? '更新已就绪' : downloading ? '下载中' : '自动检查'}</span>
          </div>
          <div className="ds-version-row">
            <div>
              <span className="eyebrow">CURRENT VERSION</span>
              <strong>v{status?.versionName || '—'}</strong>
              <em>BUILD {status?.versionCode || '—'}</em>
            </div>
            <div className="ds-version-pending">
              {pending ? (
                <>
                  <span className="eyebrow">PENDING UPDATE</span>
                  <strong>v{status?.update?.pendingVersion || '—'}</strong>
                  <em>已通过 SHA-256 完整性校验</em>
                </>
              ) : downloading ? (
                <>
                  <span className="eyebrow">DOWNLOADING</span>
                  <strong>{updateProgress}%</strong>
                  <em>正在后台下载安装包</em>
                </>
              ) : (
                <>
                  <span className="eyebrow">CHANNEL</span>
                  <strong>STABLE</strong>
                  <em>每 2 小时自动检查 · 独立安装清单</em>
                </>
              )}
            </div>
          </div>
          {downloading ? (
            <div className="ds-progress">
              <i style={{ width: `${Math.max(4, updateProgress)}%` }} />
            </div>
          ) : null}
          <div className="ds-actions-row">
            <button type="button" className="ds-btn ds-btn-primary" disabled={checking} onClick={() => void checkUpdates()}>
              <RefreshCw size={14} className={checking ? 'spin' : ''} /> {checking ? '正在检查更新…' : '检查更新'}
            </button>
            {pending ? (
              <button type="button" className="ds-btn ds-btn-acid" disabled={installing} onClick={() => void installPending()}>
                <DownloadCloud size={14} /> {installing ? '正在启动安装…' : `立即安装 v${status?.update?.pendingVersion || ''}`}
              </button>
            ) : null}
          </div>
          <p className="ds-hint">
            客户端使用独立 Windows 更新机制：自动拉取发布清单，后台下载并校验 SHA-256，静默覆盖安装后自动恢复窗口状态重启；无需浏览器或应用商店。
          </p>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <Activity size={17} />
            </span>
            <div>
              <span className="eyebrow">RUNTIME DIAGNOSTICS</span>
              <h2>运行状态</h2>
            </div>
            <span className={`ds-tag ${heroOnline ? 'is-acid' : ''}`}>{heroOnline ? '在线' : '重连中'}</span>
          </div>
          <div className="ds-facts">
            <div>
              <span>实时连接</span>
              <strong>{heroOnline ? '在线 · 持续保活' : '网络重连中'}</strong>
            </div>
            <div>
              <span>本次运行时长</span>
              <strong>{formatUptime(status?.uptime)}</strong>
            </div>
            <div>
              <span>WebView2 内核</span>
              <strong>{status?.webviewVersion || 'Microsoft Edge WebView2'}</strong>
            </div>
            <div>
              <span>客户端内核</span>
              <strong>{status?.packaged ? '正式安装版' : '开发调试版'}</strong>
            </div>
            <div>
              <span>进程 PID</span>
              <strong>{status?.pid || '—'}</strong>
            </div>
            <div>
              <span>开机自启动</span>
              <strong>{settings.autoStart ? '已开启（隐藏窗口启动）' : '已关闭'}</strong>
            </div>
          </div>
          <div className="ds-paths">
            <div>
              <span>可执行文件</span>
              <code title={status?.exePath}>{status?.exePath || '—'}</code>
            </div>
            <div>
              <span>数据目录</span>
              <code title={status?.dataDir}>{status?.dataDir || '—'}</code>
            </div>
            <div>
              <span>日志目录</span>
              <code title={status?.logsDir}>{status?.logsDir || '—'}</code>
            </div>
          </div>
          <div className="ds-actions-row">
            <button type="button" className="ds-btn" onClick={() => bridge.openDataDir()}>
              <FolderOpen size={14} /> 打开数据目录
            </button>
            <button type="button" className="ds-btn" onClick={() => bridge.openLogsDir()}>
              <FolderOpen size={14} /> 打开日志目录
            </button>
            <button type="button" className="ds-btn" onClick={() => void copyDiagnostics()}>
              <Copy size={14} /> 复制诊断信息
            </button>
          </div>
        </section>

        <section className="ds-card">
          <div className="ds-card-head">
            <span className="ds-card-icon">
              <SlidersHorizontal size={17} />
            </span>
            <div>
              <span className="eyebrow">MAINTENANCE</span>
              <h2>重置与维护</h2>
            </div>
          </div>
          <DsRow icon={<RotateCcw size={15} />} title="恢复默认客户端设置" desc="重置悬浮助手外观与位置、通知提醒、启动动画、开机自启动等客户端选项">
            <button type="button" className="ds-btn ds-btn-danger" onClick={resetAll}>
              <RotateCcw size={14} /> 恢复默认
            </button>
          </DsRow>
          <DsRow icon={<Check size={15} />} title="数据与隐私" desc="客户端设置仅保存在本机 %APPDATA%\WEPO；聊天记录、审批与账号数据仍由组织服务器统一安全存储">
            <span className="ds-tag">本地保存</span>
          </DsRow>
          <DsRow icon={<ShieldCheck size={15} />} title="安全权限" desc="摄像头、麦克风、定位、通知与剪贴板等 WebView 权限已由外壳统一授予并持久化，与网页端保持同等功能体验">
            <span className="ds-tag is-acid">全部已授予</span>
          </DsRow>
        </section>
      </div>
    </div>
  );
}
