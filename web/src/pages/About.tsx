import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowLeft, Building2, FileText, Mail, MapPin, ShieldCheck } from 'lucide-react';
import { useApp } from '../store';
import { desktop } from '../desktop';
import { api } from '../api';
import { Btn, PageHead, Tag } from '../components/UI';

const AGREEMENTS: { key: string; title: string; body: string }[] = [
  {
    key: 'terms',
    title: '用户协议',
    body: `一、协议范围\n本协议是您与维科办公平台运营方之间就使用 WEPO 维科办公（含网页端、Windows 客户端与移动端）所订立的协议。登录、访问或使用本服务即表示您已阅读并同意本协议。\n\n二、账号与安全\n账号由组织管理员统一创建与分配，仅限本人使用。您应妥善保管账号密码与设备，不得转借他人。发现异常登录应及时修改密码并通知管理员。\n\n三、使用规范\n您承诺遵守国家法律法规与组织规章制度，不得利用本平台传播违法、侵权、骚扰或虚假信息；不得以任何方式干扰平台正常运行或尝试越权访问他人数据。\n\n四、内容与数据\n您发布的公告、审批、公文、云盘文件与聊天内容归您或组织所有。平台仅在提供与维护服务所必需的范围内处理相关数据。\n\n五、服务变更与终止\n因系统维护、升级或不可抗力，平台可能暂停部分服务；管理员可依据组织制度对违规账号采取限制或冻结措施。`
  },
  {
    key: 'privacy',
    title: '隐私政策',
    body: `一、我们收集的信息\n为提供办公协同服务，平台会处理您的姓名、工号、部门、职位、联系方式、头像、设备标识、登录日志以及您主动产生的消息与办公数据。\n\n二、信息使用目的\n上述信息仅用于身份认证、消息送达、组织通讯录展示、审批与考勤等办公功能，以及安全审计与故障排查。\n\n三、信息存储与保护\n数据存储于组织指定的私有化服务器或合规云服务中。单聊与群聊支持端到端加密，服务端仅保存密文；平台采取访问控制、传输加密等措施保护数据安全。\n\n四、信息共享\n除法律法规要求或组织管理需要外，我们不会向第三方提供您的个人信息。\n\n五、您的权利\n您可以查阅、更正个人资料，调整隐私与通知设置，管理登录设备与黑名单，或联系管理员处理账号相关请求。`
  },
  {
    key: 'children',
    title: '儿童个人信息保护规则',
    body: `本平台面向组织内部成员提供办公协同服务，不主动面向未满十四周岁的儿童提供服务。\n\n如组织中有未满十四周岁的成员，其个人信息处理应取得监护人同意，并遵循最小必要原则。\n\n如您发现我们错误收集了儿童个人信息，请联系管理员或平台运营方，我们会在核实后尽快删除。`
  }
];

export default function About() {
  const { data } = useApp();
  const navigate = useNavigate();
  const [open, setOpen] = useState<{ title: string; body: string } | null>(null);
  const [androidVersion, setAndroidVersion] = useState('');
  const [windowsVersion, setWindowsVersion] = useState('');
  const bridge = desktop();
  const tenant = data?.tenant;
  useEffect(() => {
    if (bridge) {
      bridge
        .getVersion()
        .then((info) => setWindowsVersion(info?.versionName || ''))
        .catch(() => {});
      return;
    }
    api
      .get<{ versionName?: string; versionCode?: number }>('/api/app/version')
      .then((info) => setAndroidVersion(info?.versionName ? `${info.versionName}（${info.versionCode}）` : ''))
      .catch(() => {});
  }, [bridge]);

  return (
    <div className="page about-page">
      <PageHead
        index="16 / ABOUT"
        title="关于与协议"
        desc="组织介绍、联系方式与服务协议全文。"
        actions={<Btn size="sm" variant="quiet" icon={<ArrowLeft size={13} />} onClick={() => navigate(-1)}>返回</Btn>}
      />

      <div className="about-grid">
        <section className="card about-card">
          <span className="eyebrow">ORGANIZATION</span>
          <h3><Building2 size={18} /> {tenant?.name || '维科办公'}</h3>
          <p>{tenant?.sub ? `${tenant.sub} · ` : ''}{tenant?.slogan || '让组织协作更简单、更安全、更高效。'}</p>
          <div className="profile-rows">
            <div className="profile-row"><span>成立时间</span><strong>{tenant?.founded || '—'}</strong></div>
            <div className="profile-row"><span>服务域名</span><strong className="mono">{tenant?.domain || 'wepo.local'}</strong></div>
            <div className="profile-row"><span>部署方式</span><strong>私有化部署 · 数据自主可控</strong></div>
            <div className="profile-row">
              <span>版本</span>
              <strong>{bridge ? `Windows 客户端 ${windowsVersion || '—'}` : `Web 3.4.6 · Android ${androidVersion || '—'}`}</strong>
            </div>
          </div>
        </section>

        <section className="card about-card">
          <span className="eyebrow">CONTACT</span>
          <h3><Mail size={18} /> 联系我们</h3>
          <p>如遇账号、权限、数据或安全问题，可通过以下方式联系管理员：</p>
          <div className="profile-rows">
            <div className="profile-row"><span>管理后台</span><strong>应用内「管理后台 → 成员管理」</strong></div>
            <div className="profile-row"><span>服务时间</span><strong>工作日 09:00 — 18:00</strong></div>
            <div className="profile-row"><span>反馈渠道</span><strong>在工作台提交意见或联系部门负责人</strong></div>
          </div>
          <div className="row" style={{ gap: 6, marginTop: 10 }}>
            <Tag tone="acid"><ShieldCheck size={10} /> 端到端加密</Tag>
            <Tag><MapPin size={10} /> 私有化部署</Tag>
          </div>
        </section>

        <section className="card about-card about-agreements">
          <span className="eyebrow">LEGAL</span>
          <h3><FileText size={18} /> 协议与政策</h3>
          <div className="agreement-list">
            {AGREEMENTS.map((item) => (
              <button key={item.key} type="button" onClick={() => setOpen(item)}>
                <span>{item.title}</span>
                <em>查看全文 →</em>
              </button>
            ))}
          </div>
        </section>
      </div>

      {open ? (
        <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) setOpen(null); }}>
          <div className="modal agreement-modal" role="dialog" aria-modal="true">
            <header className="modal-head">
              <div>
                <span className="eyebrow">WEPO / LEGAL</span>
                <h3>{open.title}</h3>
              </div>
              <button className="icon-btn" aria-label="关闭" onClick={() => setOpen(null)}>✕</button>
            </header>
            <div className="modal-body">
              <pre className="agreement-text">{open.body}</pre>
            </div>
            <footer className="modal-foot">
              <Btn variant="primary" onClick={() => setOpen(null)}>我已阅读</Btn>
            </footer>
          </div>
        </div>
      ) : null}
    </div>
  );
}
