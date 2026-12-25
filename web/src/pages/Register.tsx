import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowRight, ImagePlus, RefreshCw, ShieldCheck } from 'lucide-react';
import { Btn, Field, Input, Select } from '../components/UI';

interface LinkInfo {
  valid: boolean;
  status: 'active' | 'expired' | 'used' | 'revoked';
  expiresAt: string;
  remainingUses: number | null;
  tenant: string;
  deptId: string;
  title: string;
  name: string;
  departments: { id: string; name: string }[];
}

type FormField =
  | 'name'
  | 'phone'
  | 'smsCode'
  | 'username'
  | 'deptId'
  | 'title'
  | 'password'
  | 'confirm'
  | 'avatarUrl'
  | 'coverUrl'
  | 'gender'
  | 'birthDate';

const STATUS_TEXT: Record<string, string> = {
  expired: '该注册链接已过期，请联系管理员重新生成。',
  used: '该注册链接使用次数已用完，请联系管理员重新生成。',
  revoked: '该注册链接已被管理员撤销。'
};

const IMAGE_LIMITS = {
  avatarUrl: { label: '头像', maxBytes: 3 * 1024 * 1024, edge: 480 },
  coverUrl: { label: '封面', maxBytes: 5 * 1024 * 1024, edge: 1600 }
} as const;

function profileImageDataUrl(file: File, kind: keyof typeof IMAGE_LIMITS): Promise<string> {
  const config = IMAGE_LIMITS[kind];
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    return Promise.reject(new Error(`${config.label}仅支持 JPG、PNG 或 WebP 图片`));
  }
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      URL.revokeObjectURL(objectUrl);
      if (!image.naturalWidth || !image.naturalHeight) {
        reject(new Error(`${config.label}文件无效，请重新选择真实图片`));
        return;
      }
      const scale = Math.min(1, config.edge / Math.max(image.naturalWidth, image.naturalHeight));
      const width = Math.max(1, Math.round(image.naturalWidth * scale));
      const height = Math.max(1, Math.round(image.naturalHeight * scale));
      const canvas = document.createElement('canvas');
      canvas.width = width;
      canvas.height = height;
      const context = canvas.getContext('2d');
      if (!context) {
        reject(new Error('当前浏览器无法处理图片，请更换浏览器或图片'));
        return;
      }
      context.fillStyle = '#ffffff';
      context.fillRect(0, 0, width, height);
      context.drawImage(image, 0, 0, width, height);
      let quality = 0.88;
      let dataUrl = canvas.toDataURL('image/jpeg', quality);
      while (dataUrl.length * 0.75 > config.maxBytes && quality > 0.5) {
        quality -= 0.08;
        dataUrl = canvas.toDataURL('image/jpeg', quality);
      }
      if (dataUrl.length * 0.75 > config.maxBytes) {
        reject(new Error(`${config.label}压缩后仍超过 ${config.maxBytes / 1024 / 1024}MB，请换一张图片`));
        return;
      }
      resolve(dataUrl);
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error(`${config.label}文件无效或无法读取，请选择真实图片`));
    };
    image.src = objectUrl;
  });
}

function ageOnUtc(birthDate: string) {
  const birth = new Date(`${birthDate}T00:00:00Z`);
  const now = new Date();
  let age = now.getUTCFullYear() - birth.getUTCFullYear();
  const monthDiff = now.getUTCMonth() - birth.getUTCMonth();
  if (monthDiff < 0 || (monthDiff === 0 && now.getUTCDate() < birth.getUTCDate())) age -= 1;
  return age;
}

export default function Register() {
  const { token = '' } = useParams();
  const [info, setInfo] = useState<LinkInfo | null>(null);
  const [loadError, setLoadError] = useState('');
  const [loading, setLoading] = useState(true);
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [smsCode, setSmsCode] = useState('');
  const [countdown, setCountdown] = useState(0);
  const [smsBusy, setSmsBusy] = useState(false);
  const [username, setUsername] = useState('');
  const [deptId, setDeptId] = useState('');
  const [title, setTitle] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const [coverUrl, setCoverUrl] = useState('');
  const [gender, setGender] = useState('');
  const [birthDate, setBirthDate] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<FormField, string>>>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [imageBusy, setImageBusy] = useState<'avatarUrl' | 'coverUrl' | ''>('');
  const [done, setDone] = useState(false);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    fetch(`/api/register/${encodeURIComponent(token)}`)
      .then(async (response) => {
        const payload = await response.json().catch(() => null);
        if (!response.ok) throw new Error(payload?.error || '注册链接无效');
        if (!alive) return;
        setInfo(payload);
        setName(payload.name || '');
        setDeptId(payload.deptId || '');
        setTitle(payload.title || '');
      })
      .catch((err) => alive && setLoadError(err.message || '注册链接无效'))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [token]);

  const setFieldError = (field: FormField, message: string) => {
    setFieldErrors((current) => ({ ...current, [field]: message }));
  };

  useEffect(() => {
    if (!countdown) return;
    const timer = window.setTimeout(() => setCountdown((value) => value - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [countdown]);

  const sendRegisterCode = async () => {
    if (smsBusy || countdown > 0) return;
    if (!/^1[3-9]\d{9}$/.test(phone.trim())) {
      setError('请填写有效的 11 位手机号');
      return;
    }
    setSmsBusy(true);
    setError('');
    try {
      const response = await fetch(`/api/register/${encodeURIComponent(token)}/sms`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ phone: phone.trim() })
      });
      const payload = await response.json().catch(() => null);
      if (!response.ok) throw new Error(payload?.error || '验证码发送失败');
      setCountdown(60);
    } catch (err: any) {
      setError(err.message || '验证码发送失败');
    } finally {
      setSmsBusy(false);
    }
  };

  const chooseImage = async (file: File | undefined, kind: 'avatarUrl' | 'coverUrl') => {
    if (!file) return;
    setImageBusy(kind);
    setFieldError(kind, '');
    try {
      const dataUrl = await profileImageDataUrl(file, kind);
      if (kind === 'avatarUrl') setAvatarUrl(dataUrl);
      else setCoverUrl(dataUrl);
    } catch (err: any) {
      setFieldError(kind, err.message || '图片处理失败，请重试');
    } finally {
      setImageBusy('');
    }
  };

  const submit = async () => {
    if (busy || imageBusy) return;
    setError('');
    const errors: Partial<Record<FormField, string>> = {};
    const birthValid = /^\d{4}-\d{2}-\d{2}$/.test(birthDate) &&
      !Number.isNaN(new Date(`${birthDate}T00:00:00Z`).getTime()) &&
      new Date(`${birthDate}T00:00:00Z`).toISOString().slice(0, 10) === birthDate;

    if (!info?.name && !name.trim()) errors.name = '请填写真实姓名';
    if (!/^1[3-9]\d{9}$/.test(phone)) errors.phone = '请填写有效的 11 位手机号';
    if (!/^\d{6}$/.test(smsCode)) errors.smsCode = '请填写手机短信验证码';
    if (!/^[a-z][a-z0-9._-]{2,23}$/.test(username)) errors.username = '3-24 位，字母开头，可含数字、点、下划线或短横线';
    if (!info?.deptId && !deptId) errors.deptId = '请选择所属部门';
    if (!info?.title && !title.trim()) errors.title = '请填写职位';
    if (password.length < 8 || password.length > 64) errors.password = '密码长度需为 8-64 位';
    if (password !== confirm) errors.confirm = '两次输入的密码不一致';
    if (!avatarUrl) errors.avatarUrl = '请上传头像';
    if (!coverUrl) errors.coverUrl = '请上传封面';
    if (!gender) errors.gender = '请选择性别';
    if (!birthValid) errors.birthDate = '请填写有效的出生日期';
    else {
      const age = ageOnUtc(birthDate);
      if (birthDate > new Date().toISOString().slice(0, 10) || age < 0) errors.birthDate = '出生日期不能晚于今天';
      else if (age < 18) errors.birthDate = '企业成员需年满 18 周岁';
      else if (age > 100) errors.birthDate = '出生日期超出有效范围';
    }

    setFieldErrors(errors);
    const firstError = Object.values(errors)[0];
    if (firstError) {
      setError(firstError);
      return;
    }

    setBusy(true);
    try {
      const response = await fetch(`/api/register/${encodeURIComponent(token)}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: info?.name || name.trim(),
          phone,
          smsCode,
          username,
          password,
          deptId: info?.deptId || deptId,
          title: info?.title || title.trim(),
          avatarUrl,
          coverUrl,
          gender,
          birthDate
        })
      });
      const payload = await response.json().catch(() => null);
      if (!response.ok) {
        const message = payload?.error || '注册失败，请稍后重试';
        if (/头像/.test(message)) setFieldError('avatarUrl', message);
        else if (/封面/.test(message)) setFieldError('coverUrl', message);
        else if (/性别/.test(message)) setFieldError('gender', message);
        else if (/出生|年满|年龄/.test(message)) setFieldError('birthDate', message);
        else if (/姓名/.test(message)) setFieldError('name', message);
        else if (/验证码/.test(message)) setFieldError('smsCode', message);
        else if (/手机/.test(message)) setFieldError('phone', message);
        else if (/用户名/.test(message)) setFieldError('username', message);
        else if (/部门/.test(message)) setFieldError('deptId', message);
        else if (/职位/.test(message)) setFieldError('title', message);
        else if (/密码/.test(message)) setFieldError('password', message);
        throw new Error(message);
      }
      setDone(true);
    } catch (err: any) {
      setError(err.message || '注册失败，请稍后重试');
    } finally {
      setBusy(false);
    }
  };

  const disabled = loading || !info?.valid || done;
  const today = new Date().toISOString().slice(0, 10);

  return (
    <div className="login register-page">
      <section className="login-right">
        <div className="login-card register-card" style={{ maxWidth: 560 }}>
          <div>
            <span className="eyebrow">JOIN / WEPO</span>
            <h2>{done ? '注册成功' : '创建账号'}</h2>
            <p>
              {done
                ? '账号已创建，请使用刚才设置的用户名和密码登录。'
                : info?.valid
                  ? `${info.tenant} · 通过管理员邀请链接加入`
                  : '使用管理员提供的专属链接注册企业账号。'}
            </p>
          </div>

          {loading ? <div className="muted" style={{ fontSize: 13 }}>正在验证注册链接…</div> : null}

          {!loading && (loadError || (info && !info.valid)) ? (
            <div className="login-error">{loadError || STATUS_TEXT[info?.status || 'revoked']}</div>
          ) : null}

          {!loading && info && info.valid && !done ? (
            <>
              {info.remainingUses !== null ? (
                <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                  剩余可用次数 {info.remainingUses} · 有效期至 {new Date(info.expiresAt).toLocaleString()}
                </div>
              ) : null}
              <div className="login-form">
                <div className="register-image-grid">
                  <div className="field">
                    <span className="field-label">头像 <em>*</em><small>≤ 3MB</small></span>
                    <label className={`profile-image-picker avatar-picker${avatarUrl ? ' has-image' : ''}`}>
                      <input
                        type="file"
                        accept="image/jpeg,image/png,image/webp"
                        hidden
                        disabled={Boolean(imageBusy)}
                        onChange={(event) => {
                          void chooseImage(event.target.files?.[0], 'avatarUrl');
                          event.target.value = '';
                        }}
                      />
                      {avatarUrl ? <img src={avatarUrl} alt="头像预览" /> : <><ImagePlus size={20} /><span>{imageBusy === 'avatarUrl' ? '处理中…' : '选择头像'}</span></>}
                    </label>
                    {fieldErrors.avatarUrl ? <span className="field-error" role="alert">{fieldErrors.avatarUrl}</span> : null}
                  </div>
                  <div className="field">
                    <span className="field-label">个人封面 <em>*</em><small>≤ 5MB</small></span>
                    <label className={`profile-image-picker cover-picker${coverUrl ? ' has-image' : ''}`}>
                      <input
                        type="file"
                        accept="image/jpeg,image/png,image/webp"
                        hidden
                        disabled={Boolean(imageBusy)}
                        onChange={(event) => {
                          void chooseImage(event.target.files?.[0], 'coverUrl');
                          event.target.value = '';
                        }}
                      />
                      {coverUrl ? <img src={coverUrl} alt="封面预览" /> : <><ImagePlus size={20} /><span>{imageBusy === 'coverUrl' ? '处理中…' : '选择封面'}</span></>}
                    </label>
                    {fieldErrors.coverUrl ? <span className="field-error" role="alert">{fieldErrors.coverUrl}</span> : null}
                  </div>
                </div>

                <div className="register-form-grid">
                  <Field label="姓名" required error={fieldErrors.name}>
                    <Input
                      value={name}
                      readOnly={Boolean(info.name)}
                      className={info.name ? 'locked-input' : ''}
                      onChange={(event) => setName(event.target.value)}
                      placeholder="请输入真实姓名"
                    />
                  </Field>
                  <Field label="性别" required error={fieldErrors.gender}>
                    <Select value={gender} onChange={(event) => setGender(event.target.value)}>
                      <option value="">请选择</option>
                      <option value="男">男</option>
                      <option value="女">女</option>
                      <option value="其他">其他</option>
                    </Select>
                  </Field>
                  <Field label="出生日期" required error={fieldErrors.birthDate} hint="须年满 18 周岁">
                    <Input type="date" value={birthDate} max={today} onChange={(event) => setBirthDate(event.target.value)} />
                  </Field>
                  <Field label="手机号" required error={fieldErrors.phone}>
                    <Input
                      value={phone}
                      onChange={(event) => setPhone(event.target.value.replace(/\s/g, ''))}
                      placeholder="11 位手机号"
                      inputMode="tel"
                      autoComplete="tel"
                    />
                  </Field>
                  <Field label="短信验证码" required error={fieldErrors.smsCode}>
                    <div className="row" style={{ gap: 10 }}>
                      <Input
                        value={smsCode}
                        onChange={(event) => setSmsCode(event.target.value.replace(/\D/g, '').slice(0, 6))}
                        placeholder="6 位验证码"
                        inputMode="numeric"
                      />
                      <Btn
                        type="button"
                        size="sm"
                        variant="quiet"
                        onClick={sendRegisterCode}
                        disabled={smsBusy || countdown > 0}
                      >
                        {smsBusy ? '发送中…' : countdown > 0 ? `${countdown}s` : '获取验证码'}
                      </Btn>
                    </div>
                  </Field>
                  <Field label="用户名" required error={fieldErrors.username} hint="3-24 位，字母开头">
                    <Input
                      value={username}
                      onChange={(event) => setUsername(event.target.value)}
                      placeholder="例如 zhangsan"
                      autoComplete="username"
                    />
                  </Field>
                  <Field label="所属部门" required={!info.deptId} error={fieldErrors.deptId}>
                    {info.deptId ? (
                      <Input value={info.departments.find((dept) => dept.id === info.deptId)?.name || ''} readOnly className="locked-input" />
                    ) : (
                      <Select value={deptId} onChange={(event) => setDeptId(event.target.value)}>
                        <option value="">请选择部门</option>
                        {info.departments.map((dept) => (
                          <option key={dept.id} value={dept.id}>{dept.name}</option>
                        ))}
                      </Select>
                    )}
                  </Field>
                  <Field label="职位" required={!info.title} error={fieldErrors.title}>
                    <Input
                      value={title}
                      readOnly={Boolean(info.title)}
                      className={info.title ? 'locked-input' : ''}
                      onChange={(event) => setTitle(event.target.value)}
                      placeholder="例如 产品经理"
                    />
                  </Field>
                  <Field label="设置密码" required error={fieldErrors.password} hint="8-64 位">
                    <Input
                      type="password"
                      value={password}
                      onChange={(event) => setPassword(event.target.value)}
                      placeholder="请输入密码"
                      autoComplete="new-password"
                    />
                  </Field>
                  <Field label="确认密码" required error={fieldErrors.confirm}>
                    <Input
                      type="password"
                      value={confirm}
                      onChange={(event) => setConfirm(event.target.value)}
                      placeholder="再次输入密码"
                      autoComplete="new-password"
                    />
                  </Field>
                </div>
                {error ? <div className="login-error" role="alert">{error}</div> : null}
                <Btn
                  variant="primary"
                  size="lg"
                  icon={busy ? <RefreshCw size={15} className="spin" /> : <ArrowRight size={15} />}
                  disabled={busy || Boolean(imageBusy) || disabled}
                  onClick={submit}
                >
                  {busy ? '正在创建…' : imageBusy ? '正在处理图片…' : '创建账号'}
                </Btn>
              </div>
            </>
          ) : null}

          {done ? (
            <Link className="btn btn-primary btn-lg" to="/login">
              前往登录
            </Link>
          ) : null}

          {!done ? (
            <div className="login-foot">
              <span><ShieldCheck size={10} /> 安全注册</span>
              <span className="grow" />
              <Link to="/login" style={{ fontSize: 12 }}>返回登录</Link>
            </div>
          ) : null}
        </div>
      </section>
    </div>
  );
}
