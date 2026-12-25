import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { BellRing, Download, ShieldAlert, Volume2 } from 'lucide-react';
import { useApp } from '../store';
import { desktop } from '../desktop';
import { playDingSpeech } from '../sound';
import { Btn } from './UI';
import { formatDateTime } from '../utils';

/** 全局强提醒：账号冻结、DING 强提醒、版本更新推送。 */
export default function GlobalOverlays() {
  const { accountStatus, dingAlerts, dismissDingAlert, updateInfo, dismissUpdate, logout, me, toast } = useApp();
  const isDesktopClient = Boolean(desktop());
  return (
    <>
      {accountStatus?.status === 'frozen' ? (
        <div className="frozen-overlay" role="alertdialog" aria-modal="true" aria-label="账号已被冻结">
          <div className="frozen-card">
            <span className="frozen-icon"><ShieldAlert size={34} /></span>
            <span className="eyebrow">ACCOUNT FROZEN / 账号冻结</span>
            <h2>账号已被冻结</h2>
            <p className="frozen-reason">{accountStatus.freezeReason || '违反平台使用规范'}</p>
            <div className="frozen-meta">
              {accountStatus.freezeDept ? <span>处理部门：{accountStatus.freezeDept}</span> : null}
              {accountStatus.frozenAt ? <span>冻结时间：{formatDateTime(accountStatus.frozenAt)}</span> : null}
              {accountStatus.frozenUntil ? <span>解封时间：{formatDateTime(accountStatus.frozenUntil)}</span> : null}
            </div>
            <p className="frozen-tip">冻结期间无法发送消息、处理审批或使用办公功能。如有异议请联系管理员或{accountStatus.freezeDept || '纪律检查部'}。</p>
            <div className="frozen-actions">
              <Btn variant="quiet" onClick={() => toast('账号状态已同步', '解除冻结后会自动恢复所有功能', 'default')}>我知道了</Btn>
              <Btn variant="danger" onClick={() => { void logout(); }}>退出登录</Btn>
            </div>
            {me ? <span className="mono frozen-user">{me.name} · {me.employeeNo}</span> : null}
          </div>
        </div>
      ) : null}

      {dingAlerts.length > 0 ? (
        <DingAlertCard
          alert={dingAlerts[0]}
          count={dingAlerts.length}
          onDismiss={() => dismissDingAlert(dingAlerts[0].id)}
        />
      ) : null}

      {updateInfo && !isDesktopClient ? (
        <div className="frozen-overlay update-overlay" role="dialog" aria-modal="true" aria-label="发现新版本">
          <div className="frozen-card update-card">
            <span className="frozen-icon" style={{ background: 'var(--acid-soft)', color: 'var(--ink)', borderColor: 'var(--line-strong)' }}>
              <Download size={30} />
            </span>
            <span className="eyebrow">UPDATE / 版本更新</span>
            <h2>发现新版本 v{updateInfo.versionName || ''}</h2>
            <p className="frozen-reason" style={{ color: 'var(--ink)', background: 'var(--paper-2)', borderColor: 'var(--line)' }}>
              {updateInfo.notes || '已发布新的客户端版本，建议尽快更新以获取最新功能与安全修复。'}
            </p>
            <div className="frozen-meta">
              {updateInfo.versionCode ? <span>版本号：{updateInfo.versionCode}</span> : null}
              {updateInfo.publishedAt ? <span>发布时间：{formatDateTime(updateInfo.publishedAt)}</span> : null}
              {updateInfo.force ? <span>此版本为强制更新</span> : null}
            </div>
            <div className="frozen-actions">
              {!updateInfo.force ? (
                <Btn variant="quiet" onClick={dismissUpdate}>稍后提醒</Btn>
              ) : null}
              <Btn variant="primary" onClick={() => { window.location.href = '/download'; }}>前往下载</Btn>
            </div>
          </div>
        </div>
      ) : null}
    </>
  );
}

function DingAlertCard({ alert, count, onDismiss }: { alert: { id: string; title: string; body: string; senderName?: string; senderTitle?: string; deptName?: string; link?: string; at: number }; count: number; onDismiss: () => void }) {
  const navigate = useNavigate();
  const [replaying, setReplaying] = useState(false);

  useEffect(() => {
    const original = document.title;
    let flip = false;
    const timer = window.setInterval(() => {
      flip = !flip;
      document.title = flip ? '● DING 强提醒 · WEPO' : 'WEPO';
    }, 700);
    return () => {
      window.clearInterval(timer);
      document.title = original;
    };
  }, [alert.id]);

  const senderLine = [alert.deptName, alert.senderTitle, alert.senderName].filter(Boolean).join(' · ');
  const body = String(alert.body || '').replace(/^【DING】/, '');

  const replay = async () => {
    if (replaying) return;
    setReplaying(true);
    try {
      await playDingSpeech(`${alert.deptName || ''}${alert.senderTitle || ''}${alert.senderName || ''}，${body || alert.title}`);
    } finally {
      setReplaying(false);
    }
  };

  return (
    <div className="ding-overlay" role="alertdialog" aria-modal="true" aria-label="DING 强提醒">
      <div className="ding-card">
        <div className="ding-card-glow" />
        <header className="ding-card-head">
          <span className="ding-seal"><BellRing size={18} /></span>
          <div>
            <span className="ding-kicker">WEPO · DING 强提醒 / 紧急</span>
            <strong>{alert.title}</strong>
          </div>
          {count > 1 ? <span className="ding-count">还有 {count - 1} 条</span> : null}
        </header>
        <div className="ding-body">
          {senderLine ? <span className="ding-sender">{senderLine}</span> : null}
          <p className="ding-text">{body || alert.title}</p>
          <span className="ding-time">{new Date(alert.at).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })}</span>
        </div>
        <footer className="ding-actions">
          <button type="button" className="ding-btn ghost" onClick={() => void replay()}>
            <Volume2 size={14} /> {replaying ? '播放中…' : '重播语音'}
          </button>
          <button type="button" className="ding-btn ghost" onClick={onDismiss}>我知道了</button>
          <button
            type="button"
            className="ding-btn primary"
            onClick={() => {
              onDismiss();
              if (alert.link) navigate(alert.link);
            }}
          >
            查看并回复
          </button>
        </footer>
        <span className="ding-foot">请尽快确认，DING 会持续提醒直到你处理</span>
      </div>
    </div>
  );
}
