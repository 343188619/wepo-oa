import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { ArrowRight, ArrowUpRight, Lock, ShieldCheck, Smartphone, Zap } from 'lucide-react';
import { sendLoginSms } from '../api';
import { useApp } from '../store';
import { desktop } from '../desktop';
import { Btn, Field, Input } from '../components/UI';

export default function Login() {
  const { login, loginSms } = useApp();
  const [mode, setMode] = useState<'password' | 'sms'>('password');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [phone, setPhone] = useState('');
  const [code, setCode] = useState('');
  const [countdown, setCountdown] = useState(0);
  const [smsBusy, setSmsBusy] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!countdown) return;
    const timer = window.setTimeout(() => setCountdown((value) => value - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [countdown]);

  const sendCode = async () => {
    if (smsBusy || countdown > 0) return;
    if (!/^1[3-9]\d{9}$/.test(phone.trim())) {
      setError('请输入有效的 11 位手机号');
      return;
    }
    setSmsBusy(true);
    setError('');
    try {
      await sendLoginSms(phone.trim());
      setCountdown(60);
    } catch (err: any) {
      setError(err.message || '验证码发送失败');
    } finally {
      setSmsBusy(false);
    }
  };

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      if (mode === 'password') await login(username, password);
      else await loginSms(phone.trim(), code.trim());
    } catch (err: any) {
      setError(err.message || '登录失败');
      setBusy(false);
    }
  };

  return (
    <div className="login">
      <section className="login-left">
        <div className="login-top">
          <div className="login-brand">
            <img className="rail-logo" src="/wepo-mark.png" alt="WEPO" />
            <div>
              <strong>WEPO</strong>
              <span>INTERNAL OS / 2026</span>
            </div>
          </div>
          <span className="mono">CHONGQING · GLOBAL</span>
        </div>

        <div className="login-hero">
          <motion.h1
            initial={{ opacity: 0, y: 26 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.9, ease: [0.16, 1, 0.3, 1] }}
          >
            WEPO
            <span>协作引力</span>
            <em>INTERNAL</em>
          </motion.h1>
          <motion.p
            initial={{ opacity: 0, y: 18 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.8, delay: 0.12, ease: [0.16, 1, 0.3, 1] }}
          >
            把沟通、组织与办公收进同一个入口。消息默认加密，万人群实时同步，
            考勤、审批、公文与云盘在同一条工作流里完成。
          </motion.p>
          <div className="login-meta">
            {[
              ['10,000', '超级群成员'],
              ['5', '办公域'],
              ['AES-256', '消息加密']
            ].map(([value, label], index) => (
              <motion.div
                key={label}
                initial={{ opacity: 0, y: 14 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.7, delay: 0.22 + index * 0.08, ease: [0.16, 1, 0.3, 1] }}
              >
                <strong>{value}</strong>
                <span>{label}</span>
              </motion.div>
            ))}
          </div>
        </div>

        <div className="login-marquee">
          <div>
            {Array.from({ length: 2 }).map((_, group) => (
              <span key={group}>
                MESSAGING ✦ ORGANIZATION ✦ ATTENDANCE ✦ APPROVAL ✦ DOCUMENT ✦ CLOUD ✦
                END-TO-END ENCRYPTION ✦ 10K SUPERGROUP ✦ REAL-TIME SYNC ✦
              </span>
            ))}
          </div>
        </div>
      </section>

      <section className="login-right">
        <motion.div
          className="login-card"
          initial={{ opacity: 0, y: 22 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.8, delay: 0.15, ease: [0.16, 1, 0.3, 1] }}
        >
          <div>
            <span className="eyebrow">SIGN IN / 01</span>
            <h2>进入工作空间</h2>
            <p>使用管理员分配的账号登录，或通过注册链接创建账号。</p>
          </div>

          <form
            className="login-form"
            onSubmit={(event) => {
              event.preventDefault();
              submit();
            }}
          >
            <div className="row" style={{ gap: 8, marginBottom: 14 }}>
              <Btn type="button" size="sm" variant={mode === 'password' ? 'primary' : 'quiet'} onClick={() => { setMode('password'); setError(''); }}>
                密码登录
              </Btn>
              <Btn type="button" size="sm" variant={mode === 'sms' ? 'primary' : 'quiet'} onClick={() => { setMode('sms'); setError(''); }}>
                验证码登录
              </Btn>
            </div>
            {mode === 'password' ? (
              <>
                <Field label="用户名">
                  <Input
                    value={username}
                    onChange={(event) => setUsername(event.target.value)}
                    placeholder="请输入用户名"
                    autoComplete="username"
                  />
                </Field>
                <Field label="密码">
                  <Input
                    type="password"
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                    placeholder="请输入密码"
                    autoComplete="current-password"
                  />
                </Field>
              </>
            ) : (
              <>
                <Field label="手机号">
                  <Input
                    value={phone}
                    onChange={(event) => setPhone(event.target.value.replace(/\D/g, '').slice(0, 11))}
                    placeholder="请输入绑定的手机号"
                    autoComplete="tel"
                  />
                </Field>
                <Field label="短信验证码">
                  <div className="row" style={{ gap: 10 }}>
                    <Input
                      value={code}
                      onChange={(event) => setCode(event.target.value.replace(/\D/g, '').slice(0, 6))}
                      placeholder="6 位验证码"
                    />
                    <Btn type="button" size="sm" variant="quiet" onClick={sendCode} disabled={smsBusy || countdown > 0}>
                      {smsBusy ? '发送中…' : countdown > 0 ? `${countdown}s` : '获取验证码'}
                    </Btn>
                  </div>
                </Field>
              </>
            )}
            {error ? <div className="login-error">{error}</div> : null}
            <Btn type="submit" variant="primary" size="lg" icon={<ArrowRight size={15} />} disabled={busy}>
              {busy ? '正在验证…' : mode === 'password' ? '登录平台' : '验证码登录'}
            </Btn>
          </form>

          {!desktop() ? (
            <Link className="login-app-link" to="/download">
              <span className="login-app-icon">
                <Smartphone size={16} />
              </span>
              <span className="login-app-text">
                <strong>下载 WEPO 移动端</strong>
                <span className="mono">ANDROID APP · 官方下载</span>
              </span>
              <ArrowUpRight size={15} className="login-app-arrow" />
            </Link>
          ) : null}

          <div className="login-foot">
            <span><Lock size={10} /> E2E READY</span>
            <span><ShieldCheck size={10} /> 安全加固</span>
            <span><Zap size={10} /> REALTIME</span>
          </div>
          <p className="muted" style={{ fontSize: 12, textAlign: 'center', marginTop: 12 }}>
            没有账号？请联系管理员获取注册链接。
          </p>
          <p className="login-contact">
            WEPO · wepo2021.org · contact@wepo2021.org<br />
            +86 023-8616-1804 · 重庆市两江新区兴盛大道33号内
          </p>
        </motion.div>
      </section>
    </div>
  );
}
