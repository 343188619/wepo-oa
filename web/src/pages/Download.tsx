import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  ArrowLeft,
  ArrowUpRight,
  CalendarCheck,
  Check,
  Cloud,
  Download,
  FileText,
  Lock,
  MessageSquare,
  ShieldCheck,
  Smartphone,
  Users,
  Zap
} from 'lucide-react';
import { toDataURL } from 'qrcode';

type VersionInfo = {
  versionName: string;
  versionCode: number;
  apkUrl: string;
  size: number;
  sha256: string;
  notes: string;
  publishedAt?: string | null;
};

const features = [
  { icon: MessageSquare, title: '实时消息', desc: '万人群同步、已读回执与消息撤回' },
  { icon: CalendarCheck, title: '考勤审批', desc: '定位打卡、审批流转、公文签发' },
  { icon: Cloud, title: '云端资料', desc: '文件、会议纪要与通讯录随身携带' },
  { icon: Zap, title: '高效协同', desc: '即时提醒、待办与日程同步' }
];

const steps = [
  { index: '01', title: '下载安装包', desc: '点击下载或扫码，保存 APK 到手机' },
  { index: '02', title: '允许安装', desc: '首次安装需在系统设置中允许未知来源' },
  { index: '03', title: '登录使用', desc: '使用管理员分配的账号进入工作空间' }
];

function formatSize(bytes: number) {
  if (!bytes) return '—';
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

function formatDate(value?: string | null) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleDateString('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' });
}

export default function DownloadPage() {
  const [info, setInfo] = useState<VersionInfo | null>(null);
  const [qr, setQr] = useState('');

  useEffect(() => {
    let alive = true;
    fetch('/api/app/version?platform=android')
      .then((response) => response.json())
      .then((data: VersionInfo) => {
        if (alive && data && data.versionName) setInfo(data);
      })
      .catch(() => {
        /* 版本接口不可用时仍可下载当前安装包 */
      });
    return () => {
      alive = false;
    };
  }, []);

  const apkHref = info?.apkUrl || '/downloads/wepo-android.apk';
  const qrTarget = /^https?:\/\//i.test(apkHref)
    ? apkHref
    : (typeof window !== 'undefined' ? new URL(apkHref, window.location.origin).toString() : apkHref);

  useEffect(() => {
    let alive = true;
    toDataURL(qrTarget, {
      width: 260,
      margin: 1,
      errorCorrectionLevel: 'M',
      color: { dark: '#0d0d0d', light: '#fbfaf6' }
    })
      .then((url) => {
        if (alive) setQr(url);
      })
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, [qrTarget]);

  return (
    <div className="dl-page">
      <div className="dl-wrap">
        <header className="dl-top">
          <Link className="dl-brand" to="/login">
            <img className="rail-logo" src="/wepo-mark.png" alt="WEPO" />
            <div>
              <strong>WEPO</strong>
              <span>MOBILE / ANDROID</span>
            </div>
          </Link>
          <Link className="dl-back" to="/login">
            <ArrowLeft size={13} />
            返回登录
          </Link>
        </header>

        <section className="dl-hero">
          <div className="dl-copy">
            <motion.span
              className="eyebrow"
              initial={{ opacity: 0, y: 14 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.6, ease: [0.16, 1, 0.3, 1] }}
            >
              WEPO MOBILE / 02
            </motion.span>
            <motion.h1
              className="dl-title"
              initial={{ opacity: 0, y: 24 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.9, delay: 0.06, ease: [0.16, 1, 0.3, 1] }}
            >
              WEPO
              <span>移动办公</span>
              <em>APP</em>
            </motion.h1>
            <motion.p
              className="dl-sub"
              initial={{ opacity: 0, y: 16 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.8, delay: 0.16, ease: [0.16, 1, 0.3, 1] }}
            >
              把消息、考勤、审批、公文与云盘装进口袋。安装包由 WEPO 办公服务器直接分发，
              下载安装后登录即可同步工作空间。
            </motion.p>

            <motion.div
              className="dl-actions"
              initial={{ opacity: 0, y: 16 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.8, delay: 0.24, ease: [0.16, 1, 0.3, 1] }}
            >
              <a className="dl-download" href={apkHref} download>
                <span className="dl-download-icon">
                  <Download size={20} />
                </span>
                <span className="dl-download-text">
                  <strong>下载安卓安装包</strong>
                  <small className="mono">
                    ANDROID APK · {info ? formatSize(info.size) : '官方安装包'}
                  </small>
                </span>
                <ArrowUpRight size={16} className="dl-download-arrow" />
              </a>

              <div className="dl-qr">
                <div className="dl-qr-code">
                  {qr ? <img src={qr} alt="扫码下载 WEPO App" /> : <Smartphone size={26} />}
                </div>
                <div className="dl-qr-text">
                  <strong>手机扫码安装</strong>
                  <span className="mono">SCAN TO INSTALL</span>
                </div>
              </div>
            </motion.div>

            <motion.div
              className="dl-meta"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.8, delay: 0.34 }}
            >
              <div>
                <strong>{info?.versionName || '2.5.3'}</strong>
                <span className="mono">VERSION</span>
              </div>
              <div>
                <strong>{formatSize(info?.size || 0)}</strong>
                <span className="mono">PACKAGE</span>
              </div>
              <div>
                <strong>{formatDate(info?.publishedAt)}</strong>
                <span className="mono">UPDATED</span>
              </div>
              <div>
                <strong>Android 7.0+</strong>
                <span className="mono">SYSTEM</span>
              </div>
            </motion.div>
          </div>

          <motion.div
            className="dl-device"
            initial={{ opacity: 0, y: 30, rotate: -2 }}
            animate={{ opacity: 1, y: 0, rotate: 0 }}
            transition={{ duration: 1, delay: 0.2, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="dl-phone">
              <div className="dl-phone-screen">
                <div className="dl-phone-status mono">
                  <span>9:41</span>
                  <span>WEPO / 5G</span>
                </div>
                <div className="dl-phone-head">
                  <div>
                    <span className="mono">MESSAGES / 消息</span>
                    <strong>工作台</strong>
                  </div>
                  <span className="dl-phone-avatar">林</span>
                </div>
                <div className="dl-phone-search mono">搜索同事、群聊与文件</div>
                <div className="dl-phone-list">
                  {[
                    ['战略委员会', '本周例会纪要已同步', '3'],
                    ['产品研发部', '安装包 2.5.3 已发布', '1'],
                    ['行政与人事', '考勤报表已生成', ''],
                    ['产品公告', '新版客户端已发布', '']
                  ].map(([name, text, badge], index) => (
                    <div className={`dl-phone-row${index === 0 ? ' active' : ''}`} key={name}>
                      <span className="dl-phone-dot">{name.slice(0, 1)}</span>
                      <div>
                        <strong>{name}</strong>
                        <span>{text}</span>
                      </div>
                      {badge ? <em className="mono">{badge}</em> : null}
                    </div>
                  ))}
                </div>
                <div className="dl-phone-tab">
                  <span className="active">
                    <MessageSquare size={13} />
                  </span>
                  <span><Users size={13} /></span>
                  <span><FileText size={13} /></span>
                  <span><Cloud size={13} /></span>
                </div>
              </div>
            </div>
            <span className="dl-device-tag mono">
              ANDROID · {info?.versionName || '2.5.3'}
            </span>
          </motion.div>
        </section>

        <section className="dl-features">
          {features.map(({ icon: Icon, title, desc }) => (
            <div className="dl-feature" key={title}>
              <span className="dl-feature-icon">
                <Icon size={16} />
              </span>
              <strong>{title}</strong>
              <p>{desc}</p>
            </div>
          ))}
        </section>

        <section className="dl-steps">
          {steps.map(({ index, title, desc }) => (
            <div className="dl-step" key={index}>
              <span className="dl-step-index mono">{index}</span>
              <div>
                <strong>{title}</strong>
                <p>{desc}</p>
              </div>
            </div>
          ))}
        </section>

        <section className="dl-notes">
          <div className="dl-notes-head">
            <span className="eyebrow">RELEASE NOTES / 更新说明</span>
            <span className="mono">
              {info ? `BUILD ${info.versionCode}` : 'BUILD 16'}
            </span>
          </div>
          <p>{info?.notes || '版本检查与安装包均从 WEPO 办公服务器获取。'}</p>
          <div className="dl-notes-foot">
            <span className="mono">
              <Lock size={11} /> 官方签名 · 安全安装
            </span>
            <span className="mono">
              <ShieldCheck size={11} /> SHA-256 {info?.sha256 ? `${info.sha256.slice(0, 16)}…` : '—'}
            </span>
            <span className="mono">
              <Check size={11} /> org.wepo2021.app
            </span>
          </div>
        </section>

        <footer className="dl-foot">
          <span>WEPO INTERNAL OS · 2026</span>
          <span className="mono">CHONGQING · WEPO OFFICE</span>
        </footer>
      </div>
    </div>
  );
}
