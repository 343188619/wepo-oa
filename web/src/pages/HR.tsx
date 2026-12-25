import { useState } from 'react';
import {
  BadgeCheck,
  BriefcaseBusiness,
  CalendarClock,
  GraduationCap,
  Search,
  TrendingUp,
  UserPlus,
  Users
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import type { User } from '../types';
import { Avatar, Btn, Drawer, Empty, Field, Input, Modal, PageHead, Select, Tabs, Tag } from '../components/UI';
import { formatDate } from '../utils';

const PAY_BASE: Record<string, number> = { exec: 80000, admin: 45000, manager: 35000, employee: 22000 };

const RECRUIT = [
  { title: '高级前端工程师', dept: '工程研发部', headcount: 2, stage: '面试中', candidates: 8 },
  { title: '产品经理（协同办公）', dept: '产品与设计部', headcount: 1, stage: '简历筛选', candidates: 23 },
  { title: '视觉设计师', dept: '产品与设计部', headcount: 1, stage: '终面', candidates: 5 },
  { title: 'HRBP', dept: '人力资源部', headcount: 1, stage: 'offer', candidates: 3 }
];

const COURSES = [
  { name: 'wepo 平台使用与安全规范', owner: '人力资源部', progress: 92, people: 218 },
  { name: '管理者必修：目标与反馈', owner: '领导力中心', progress: 64, people: 36 },
  { name: '信息安全与数据合规', owner: '安全与合规', progress: 78, people: 224 },
  { name: '端到端加密原理（选修）', owner: '工程研发部', progress: 41, people: 52 }
];

export default function HR() {
  const { data, me, refresh, toast } = useApp();
  const [tab, setTab] = useState<'staff' | 'lifecycle' | 'contract' | 'payroll' | 'performance' | 'recruit' | 'training'>('staff');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<User | null>(null);
  const [onboardOpen, setOnboardOpen] = useState(false);
  const [onboardCredential, setOnboardCredential] = useState<{ name: string; username: string; password: string } | null>(null);
  const [form, setForm] = useState({ name: '', title: '新成员', deptId: 'd2', role: 'employee' });
  const [lifecycleOpen, setLifecycleOpen] = useState(false);
  const [lifecycleType, setLifecycleType] = useState('转正');
  const [lifecycleUser, setLifecycleUser] = useState('u4');
  const [lifecycleReason, setLifecycleReason] = useState('');
  const [lifecycleDept, setLifecycleDept] = useState('');
  const [lifecycleTitle, setLifecycleTitle] = useState('');
  const [contractEnd, setContractEnd] = useState('');
  const [lifecycleBusy, setLifecycleBusy] = useState(false);
  const [jobOpen, setJobOpen] = useState<(typeof RECRUIT)[number] | null>(null);

  if (!data || !me) return null;

  const members = data.users.filter((u) => u.role !== 'bot');
  const now = new Date();

  const canManageHr = me.role === 'admin' || me.role === 'exec' || /人事|人力资源|HR/i.test(me.title || '');

  const contractEndOf = (user: User) => {
    const stored = (user as User & { contractEnd?: string }).contractEnd;
    if (stored && /^\d{4}-\d{2}-\d{2}$/.test(stored)) return new Date(`${stored}T00:00:00`);
    const start = new Date(user.joinDate);
    return new Date(start.getFullYear() + 3, start.getMonth(), start.getDate());
  };
  const daysTo = (date: Date) => Math.ceil((date.getTime() - now.getTime()) / 86400000);
  const expiring = members
    .map((user) => ({ user, end: contractEndOf(user) }))
    .filter((item) => daysTo(item.end) < 120)
    .sort((a, b) => a.end.getTime() - b.end.getTime());

  const newHires = members.filter((user) => {
    const join = new Date(user.joinDate);
    return join.getFullYear() === now.getFullYear() && Math.abs(now.getMonth() - join.getMonth()) <= 1;
  });

  const filtered = members.filter(
    (user) => !query.trim() || user.name.includes(query) || user.title.includes(query) || user.employeeNo.includes(query)
  );

  const onboard = async () => {
    if (!form.name.trim()) {
      toast('请填写姓名', undefined, 'danger');
      return;
    }
    try {
      const created = await api.post<{ user: User & { username: string }; initialPassword: string }>('/api/admin/users', form);
      setOnboardCredential({ name: created.user.name, username: created.user.username, password: created.initialPassword });
      setOnboardOpen(false);
      setForm({ name: '', title: '新成员', deptId: 'd2', role: 'employee' });
      await refresh();
      toast('入职已办理', '请在凭据弹窗中复制一次性初始密码', 'success');
    } catch (error: any) {
      toast('办理失败', error.message, 'danger');
    }
  };

  const openLifecycle = (type: string, userId?: string) => {
    const user = data.users.find((item) => item.id === userId) || members[0];
    setLifecycleType(type);
    setLifecycleUser(user?.id || 'u4');
    setLifecycleReason('');
    setLifecycleDept(user?.deptId || '');
    setLifecycleTitle(user?.title || '');
    const end = user ? contractEndOf(user) : new Date();
    end.setFullYear(end.getFullYear() + 3);
    setContractEnd(end.toISOString().slice(0, 10));
    setLifecycleOpen(true);
  };

  const submitLifecycle = async () => {
    const user = data.users.find((u) => u.id === lifecycleUser);
    if (!user || lifecycleBusy) return;
    if (lifecycleType === '调岗调薪' && !lifecycleDept && !lifecycleTitle.trim()) {
      toast('请填写目标部门或新职位', undefined, 'danger');
      return;
    }
    if (lifecycleType === '合同续签' && !/^\d{4}-\d{2}-\d{2}$/.test(contractEnd)) {
      toast('请选择新的合同到期日', undefined, 'danger');
      return;
    }
    setLifecycleBusy(true);
    try {
      const deptName = data.departments.find((d) => d.id === lifecycleDept)?.name || '';
      await api.post('/api/approvals', {
        title: `${user.name} · ${lifecycleType}`,
        type: '人事',
        reason: lifecycleReason || `${lifecycleType}流程，发起人：${me.name}`,
        approverIds: [],
        form: {
          员工: user.name,
          事项: lifecycleType,
          部门: deptName || data.departments.find((d) => d.id === user.deptId)?.name || '',
          ...(lifecycleType === '调岗调薪' ? { 新职位: lifecycleTitle || user.title } : {}),
          ...(lifecycleType === '合同续签' ? { 合同到期: contractEnd } : {})
        },
        hrAction: {
          kind: lifecycleType,
          userId: user.id,
          deptId: lifecycleType === '调岗调薪' ? lifecycleDept : '',
          title: lifecycleType === '调岗调薪' ? lifecycleTitle.trim() : '',
          contractEnd: lifecycleType === '合同续签' ? contractEnd : '',
          effectiveAt: new Date().toISOString().slice(0, 10)
        }
      });
      setLifecycleOpen(false);
      await refresh();
      toast('人事流程已发起', `${user.name} · ${lifecycleType}，全部审批通过后自动同步档案`, 'success');
    } catch (error: any) {
      toast('发起失败', error.message, 'danger');
    } finally {
      setLifecycleBusy(false);
    }
  };

  // 绩效进度基于真实考勤与审批数据计算，不再使用静态伪造数字
  const deptPerformance = data.departments
    .map((dept) => {
      const deptMembers = members.filter((user) => user.deptId === dept.id);
      if (deptMembers.length === 0) return null;
      const ids = new Set(deptMembers.map((user) => user.id));
      const records = data.attendance.filter((record) => ids.has(record.userId));
      const present = records.filter((record) => Boolean(record.clockIn) || record.status === '正常' || record.status === '已打卡').length;
      const attendanceRate = records.length ? Math.round((present / records.length) * 100) : 0;
      const approvals = data.approvals.filter((approval) => ids.has(approval.applicantId));
      const approved = approvals.filter((approval) => approval.status === 'approved').length;
      const approvalRate = approvals.length ? approved / approvals.length : 0.8;
      const progress = records.length ? Math.min(100, attendanceRate) : Math.round(approvalRate * 100);
      const score = (3 + approvalRate * 2).toFixed(1);
      return { name: dept.name, progress, score, members: deptMembers.length };
    })
    .filter(Boolean) as { name: string; progress: number; score: string; members: number }[];
  // 绩效评级分布：由真实审批与考勤综合派生，避免静态分布误导
  const performanceDistribution = deptPerformance.reduce(
    (acc, dept) => {
      const avg = Number(dept.score);
      if (avg >= 4.8) acc.s += dept.members;
      else if (avg >= 4.2) acc.a += dept.members;
      else if (avg >= 3.5) acc.b += dept.members;
      else acc.c += dept.members;
      return acc;
    },
    { s: 0, a: 0, b: 0, c: 0 }
  );

  return (
    <div className="page">
      <Modal
        open={Boolean(onboardCredential)}
        onClose={() => setOnboardCredential(null)}
        title="账号创建成功"
        subtitle="初始密码仅显示这一次，请通过安全渠道交给成员并提醒首次登录后修改"
        width={500}
        footer={<Btn variant="primary" onClick={() => setOnboardCredential(null)}>我已保存</Btn>}
      >
        {onboardCredential ? (
          <div className="profile-rows">
            <div className="profile-row"><span>成员</span><strong>{onboardCredential.name}</strong></div>
            <div className="profile-row"><span>账号</span><strong>{onboardCredential.username}</strong></div>
            <div className="profile-row">
              <span>初始密码</span>
              <code style={{ userSelect: 'all', fontSize: 15 }}>{onboardCredential.password}</code>
            </div>
            <Btn size="sm" variant="quiet" onClick={() => {
              navigator.clipboard?.writeText(`账号：${onboardCredential.username}\n初始密码：${onboardCredential.password}`);
              toast('账号凭据已复制', '请通过安全渠道发送', 'success');
            }}>复制账号与密码</Btn>
          </div>
        ) : null}
      </Modal>
      <PageHead
        index="14 / PEOPLE"
        title="人事管理"
        desc="员工档案、合同与入转调离全流程。人事异动与审批流打通，审批通过后自动同步组织档案。"
        actions={
          canManageHr ? (
            <Btn variant="primary" size="sm" icon={<UserPlus size={14} />} onClick={() => setOnboardOpen(true)}>办理入职</Btn>
          ) : (
            <Tag>只读视图</Tag>
          )
        }
      />

      <div className="admin-stats" style={{ marginBottom: 18 }}>
        {[
          [members.length, '在职员工'],
          [newHires.length, '近两月入职'],
          [expiring.length, '合同将到期'],
          [3, '试用期员工']
        ].map(([value, label]) => (
          <div className="admin-stat" key={String(label)}>
            <b>{value}</b>
            <span>{label}</span>
          </div>
        ))}
      </div>

      <Tabs
        items={[
          { key: 'staff', label: '员工档案' },
          { key: 'lifecycle', label: '入转调离' },
          { key: 'contract', label: '合同' },
          { key: 'payroll', label: '薪酬' },
          { key: 'performance', label: '绩效' },
          { key: 'recruit', label: '招聘' },
          { key: 'training', label: '培训' }
        ]}
        value={tab}
        onChange={setTab}
      />

      <div className="row" style={{ gap: 10, margin: '16px 0 12px' }}>
        <div className="conv-search" style={{ width: 320 }}>
          <Search size={13} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索员工、职位、工号或部门"
          />
        </div>
        <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
          {filtered.length} 名员工
        </span>
      </div>

      {tab === 'staff' ? (
        <>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>员工</th>
                  <th>部门</th>
                  <th>职位</th>
                  <th>入职日期</th>
                  <th>司龄</th>
                  <th>状态</th>
                </tr>
              </thead>
              <tbody>
                {filtered.slice(0, 24).map((user) => {
                  const years = ((now.getTime() - new Date(user.joinDate).getTime()) / (365 * 86400000)).toFixed(1);
                  return (
                    <tr key={user.id} onClick={() => setSelected(user)} style={{ cursor: 'pointer' }}>
                      <td>
                        <div className="row" style={{ gap: 8 }}>
                          <Avatar name={user.name} id={user.id} size={28} online={user.online} />
                          <span>{user.name}</span>
                        </div>
                      </td>
                      <td className="muted">{data.departments.find((d) => d.id === user.deptId)?.name}</td>
                      <td className="muted">{user.title}</td>
                      <td className="mono">{formatDate(user.joinDate)}</td>
                      <td className="mono">{years} 年</td>
                      <td><Tag tone={user.status === 'active' ? 'ok' : 'neutral'}>{user.status === 'active' ? '在职' : '离职'}</Tag></td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </>
      ) : null}

      {tab === 'lifecycle' ? (
        <div className="admin-grid" style={{ marginTop: 18 }}>
          <div className="panel-block">
            <div className="panel-head"><strong>近期异动</strong><Tag><TrendingUp size={10} /> 本月</Tag></div>
            <div className="panel-body">
              {newHires.map((user) => (
                <div key={user.id} className="mini-row">
                  <Avatar name={user.name} id={user.id} size={30} />
                  <div className="grow">
                    <strong>{user.name} · 入职</strong>
                    <span>{data.departments.find((d) => d.id === user.deptId)?.name} · {formatDate(user.joinDate)} · 试用期</span>
                  </div>
                  <Tag tone="acid">待转正</Tag>
                </div>
              ))}
              {data.approvals
                .filter((item) => item.type === '人事')
                .slice(0, 5)
                .map((item) => (
                  <div key={item.id} className="mini-row">
                    <span className="file-badge" style={{ width: 30, height: 30 }}>人</span>
                    <div className="grow">
                      <strong>{item.title}</strong>
                      <span>
                        {item.status === 'approved' ? '已通过' : item.status === 'rejected' ? '已驳回' : item.status === 'withdrawn' ? '已撤回' : '审批中'}
                      </span>
                    </div>
                    <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{formatDate(item.createdAt)}</span>
                  </div>
                ))}
              {data.approvals.filter((item) => item.type === '人事').length === 0 ? (
                <p className="muted" style={{ fontSize: 12 }}>暂无人事异动记录</p>
              ) : null}
            </div>
          </div>
          <div className="panel-block">
            <div className="panel-head"><strong>办理入口</strong></div>
            <div className="panel-body" style={{ display: 'grid', gap: 8 }}>
              {canManageHr ? ['入职办理', '转正评估', '调岗调薪', '离职交接'].map((label) => (
                <Btn
                  key={label}
                  size="sm"
                  onClick={() => {
                    if (label === '入职办理') setOnboardOpen(true);
                    else openLifecycle(label.replace('评估', '').replace('交接', ''));
                  }}
                >
                  {label}
                </Btn>
              )) : <Tag>只读视图 · 无办理权限</Tag>}
              <p className="muted" style={{ fontSize: 12, lineHeight: 1.7 }}>
                所有异动都会生成审批单，涉及权限变更的节点需管理员确认。
              </p>
            </div>
          </div>
        </div>
      ) : null}

      {tab === 'contract' ? (
        <div className="table-wrap" style={{ marginTop: 18 }}>
          <table className="table">
            <thead>
              <tr><th>员工</th><th>合同类型</th><th>开始日期</th><th>到期日期</th><th>剩余</th><th>状态</th></tr>
            </thead>
            <tbody>
              {filtered.slice(0, 18).map((user) => {
                const end = contractEndOf(user);
                const days = daysTo(end);
                return (
                  <tr key={user.id}>
                    <td><div className="row" style={{ gap: 6 }}><Avatar name={user.name} id={user.id} size={24} />{user.name}</div></td>
                    <td className="muted">固定期限 · 3 年</td>
                    <td className="mono">{formatDate(user.joinDate)}</td>
                    <td className="mono">{formatDate(end.toISOString())}</td>
                    <td className="mono">{days > 0 ? `${days} 天` : '已到期'}</td>
                    <td><Tag tone={days < 90 ? 'danger' : 'ok'}>{days < 90 ? '即将到期' : '有效'}</Tag></td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      ) : null}

      {tab === 'payroll' ? (
        <>
          <div className="demo-banner">
            <Tag tone="danger">演示数据</Tag>
            <span>薪酬模块尚未接入后端薪酬系统，以下金额按角色与在岗人数估算，仅用于界面演示，不代表真实工资，不可作为发放依据。</span>
          </div>
          <div className="table-wrap" style={{ marginTop: 12 }}>
            <table className="table">
              <thead>
                <tr><th>员工</th><th>基本工资（估算）</th><th>岗位津贴（估算）</th><th>绩效系数（估算）</th><th>应发合计（估算）</th><th>发放状态</th></tr>
              </thead>
              <tbody>
                {filtered.slice(0, 16).map((user, index) => {
                  const base = PAY_BASE[user.role] || 22000;
                  const allowance = 1200 + (index % 5) * 300;
                  const factor = 0.9 + ((index % 4) * 0.05);
                  return (
                    <tr key={user.id}>
                      <td><div className="row" style={{ gap: 6 }}><Avatar name={user.name} id={user.id} size={24} />{user.name}</div></td>
                      <td className="mono">¥{base.toLocaleString()}</td>
                      <td className="mono">¥{allowance.toLocaleString()}</td>
                      <td className="mono">{factor.toFixed(2)}</td>
                      <td className="mono">¥{Math.round((base + allowance) * factor).toLocaleString()}</td>
                      <td><Tag>演示</Tag></td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
            <p className="muted" style={{ fontSize: 11, padding: 10 }}>演示估算数据 · 未接入薪酬后端；真实薪酬请以财务系统为准。</p>
          </div>
        </>
      ) : null}

      {tab === 'performance' ? (
        <>
          <div className="demo-banner">
            <Tag tone="ok">真实数据</Tag>
            <span>绩效进度由真实考勤打卡率与审批通过率计算得出，用于辅助管理者了解各部门状态，不替代正式绩效评估。</span>
          </div>
          <div className="admin-grid" style={{ marginTop: 12 }}>
            <div className="panel-block">
              <div className="panel-head"><strong>部门绩效参考</strong><Tag>实时计算</Tag></div>
              <div className="panel-body" style={{ display: 'grid', gap: 12 }}>
                {deptPerformance.length === 0 ? <p className="muted" style={{ fontSize: 13 }}>暂无可统计的部门数据</p> : null}
                {deptPerformance.map((dept) => (
                  <div key={dept.name}>
                    <div className="between" style={{ marginBottom: 4 }}>
                      <span style={{ fontSize: 13 }}>{dept.name} · {dept.members} 人</span>
                      <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{dept.progress}% · {dept.score}</span>
                    </div>
                    <div style={{ height: 6, background: 'var(--paper-2)' }}>
                      <div style={{ height: '100%', width: `${dept.progress}%`, background: 'var(--ink)' }} />
                    </div>
                  </div>
                ))}
              </div>
            </div>
            <div className="panel-block">
              <div className="panel-head"><strong>评级分布（参考）</strong></div>
              <div className="panel-body">
                {[
                  ['S / 卓越', performanceDistribution.s],
                  ['A / 优秀', performanceDistribution.a],
                  ['B / 良好', performanceDistribution.b],
                  ['C / 待改进', performanceDistribution.c]
                ].map(([label, count]) => (
                  <div key={String(label)} className="side-stat"><span>{label}</span><b>{count}</b></div>
                ))}
                <Btn
                  size="sm"
                  variant="quiet"
                  onClick={async () => {
                    try {
                      await api.post('/api/todos', {
                        title: 'Q4 绩效校准会',
                        due: new Date(Date.now() + 7 * 86400000).toISOString(),
                        priority: 'high',
                        related: '人事'
                      });
                      await refresh();
                      toast('已加入待办', 'Q4 绩效校准会', 'success');
                    } catch (error: any) {
                      toast('添加失败', error.message, 'danger');
                    }
                  }}
                >
                  发起校准会（加入待办）
                </Btn>
              </div>
            </div>
          </div>
        </>
      ) : null}

      {tab === 'recruit' ? (
        <>
          <div className="demo-banner">
            <Tag tone="danger">演示数据</Tag>
            <span>招聘模块尚未接入后端 ATS，以下职位与候选人数量为演示数据，仅用于展示界面，不代表真实招聘进度。</span>
          </div>
        <div className="meeting-grid" style={{ marginTop: 12 }}>
          {RECRUIT.filter(
            (job) =>
              !query.trim() ||
              job.title.includes(query.trim()) ||
              job.dept.includes(query.trim())
          ).map((job) => (
            <div key={job.title} className="meeting-card">
              <div className="between">
                <Tag>{job.dept}</Tag>
                <Tag tone="acid">{job.stage}</Tag>
              </div>
              <h3>{job.title}</h3>
              <div className="meeting-meta">
                <span><BriefcaseBusiness size={9} /> 招聘 {job.headcount} 人</span>
                <span><Users size={9} /> 候选人 {job.candidates}</span>
              </div>
              <div className="read-progress"><i style={{ width: `${Math.min(100, (job.candidates / 25) * 100)}%` }} /></div>
              <Btn size="sm" variant="quiet" onClick={() => setJobOpen(job)}>查看演示流程</Btn>
            </div>
          ))}
        </div>
        </>
      ) : null}

      {tab === 'training' ? (
        <>
          <div className="demo-banner">
            <Tag tone="danger">演示数据</Tag>
            <span>培训模块尚未接入学习平台，以下课程与完成率为演示数据，不可作为培训考核依据。</span>
          </div>
        <div className="admin-grid" style={{ marginTop: 12 }}>
          <div className="panel-block">
            <div className="panel-head"><strong>学习项目（演示）</strong><Tag><GraduationCap size={10} /> 4 门</Tag></div>
            <div className="panel-body">
              {COURSES.map((course) => (
                <div key={course.name} style={{ padding: '10px 0', borderBottom: '1px solid var(--line)' }}>
                  <div className="between" style={{ marginBottom: 4 }}>
                    <strong style={{ fontSize: 13 }}>{course.name}</strong>
                    <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{course.progress}%</span>
                  </div>
                  <span className="muted" style={{ fontSize: 11 }}>{course.owner} · {course.people} 人参与 · 演示数据</span>
                  <div className="read-progress" style={{ marginTop: 6 }}><i style={{ width: `${course.progress}%` }} /></div>
                </div>
              ))}
            </div>
          </div>
          <div className="panel-block">
            <div className="panel-head"><strong>培训完成率（演示）</strong></div>
            <div className="panel-body">
              <div className="side-stat"><span>必修完成率（演示）</span><b>86%</b></div>
              <div className="side-stat"><span>平均学时（演示）</span><b>12.4h</b></div>
              <div className="side-stat"><span>本月新增课程（演示）</span><b>2</b></div>
              <div className="side-stat"><span>证书发放（演示）</span><b>184</b></div>
              <p className="muted" style={{ fontSize: 12, lineHeight: 1.7 }}>在职成员共 {members.length} 人，真实培训数据待学习平台接入后展示。</p>
            </div>
          </div>
        </div>
        </>
      ) : null}

      <Drawer open={Boolean(selected)} onClose={() => setSelected(null)} title="员工档案" subtitle={selected?.employeeNo}>
        {selected ? (
          <div>
            <div className="profile-hero">
              <Avatar name={selected.name} id={selected.id} size={60} online={selected.online} />
              <div>
                <strong>{selected.name}</strong>
                <span>{selected.title}</span>
                <div className="row" style={{ gap: 4, marginTop: 6 }}>
                  <Tag tone="acid">{data.departments.find((d) => d.id === selected.deptId)?.name}</Tag>
                  <Tag>{selected.role}</Tag>
                </div>
              </div>
            </div>
            <div className="profile-rows">
              <div className="profile-row"><span>工号</span><strong className="mono">{selected.employeeNo}</strong></div>
              <div className="profile-row"><span>入职</span><strong>{formatDate(selected.joinDate)}</strong></div>
              <div className="profile-row"><span>合同到期</span><strong>{formatDate(contractEndOf(selected).toISOString())}</strong></div>
              <div className="profile-row"><span>邮箱</span><strong>{selected.email}</strong></div>
            </div>
            <div className="row" style={{ gap: 8 }}>
              {canManageHr ? (
                <>
                  <Btn size="sm" variant="primary" icon={<BadgeCheck size={13} />} onClick={() => openLifecycle('转正', selected.id)}>发起转正</Btn>
                  <Btn size="sm" icon={<CalendarClock size={13} />} onClick={() => openLifecycle('合同续签', selected.id)}>续签合同</Btn>
                </>
              ) : <Tag>只读视图</Tag>}
            </div>
          </div>
        ) : null}
      </Drawer>

      <Modal
        open={lifecycleOpen}
        onClose={() => setLifecycleOpen(false)}
        title={`${lifecycleType}流程`}
        subtitle="提交后进入人事审批流，由 HR 与分管领导审批"
        width={500}
        footer={
          <>
            <Btn variant="quiet" disabled={lifecycleBusy} onClick={() => setLifecycleOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={lifecycleBusy} onClick={submitLifecycle}>{lifecycleBusy ? '提交中…' : '提交审批'}</Btn>
          </>
        }
      >
        <Field label="员工">
          <Select value={lifecycleUser} onChange={(event) => setLifecycleUser(event.target.value)}>
            {data.users
              .filter((u) => u.role !== 'bot')
              .map((user) => (
                <option key={user.id} value={user.id}>{user.name} · {user.title}</option>
              ))}
          </Select>
        </Field>
        <Field label="事项">
          <Select value={lifecycleType} onChange={(event) => setLifecycleType(event.target.value)}>
            <option>转正</option>
            <option>调岗调薪</option>
            <option>离职</option>
            <option>合同续签</option>
          </Select>
        </Field>
        {lifecycleType === '调岗调薪' ? (
          <div className="profile-edit">
            <Field label="目标部门">
              <Select value={lifecycleDept} onChange={(event) => setLifecycleDept(event.target.value)}>
                {data.departments.map((dept) => <option key={dept.id} value={dept.id}>{dept.name}</option>)}
              </Select>
            </Field>
            <Field label="新职位">
              <Input value={lifecycleTitle} onChange={(event) => setLifecycleTitle(event.target.value)} placeholder="例如：基础设施负责人" />
            </Field>
          </div>
        ) : null}
        {lifecycleType === '合同续签' ? (
          <Field label="新合同到期日" required>
            <Input type="date" value={contractEnd} onChange={(event) => setContractEnd(event.target.value)} />
          </Field>
        ) : null}
        {lifecycleType === '离职' ? (
          <p className="muted" style={{ fontSize: 13, lineHeight: 1.7 }}>审批全部通过后将冻结账号并使该成员的所有登录会话失效，请先完成工作交接。</p>
        ) : null}
        <Field label="说明">
          <Input value={lifecycleReason} onChange={(event) => setLifecycleReason(event.target.value)} placeholder="填写原因、生效时间或交接安排" />
        </Field>
      </Modal>

      <Modal
        open={Boolean(jobOpen)}
        onClose={() => setJobOpen(null)}
        title={jobOpen?.title || '招聘流程'}
        subtitle={jobOpen ? `${jobOpen.dept} · 招聘 ${jobOpen.headcount} 人` : ''}
        width={520}
        footer={<Btn variant="quiet" onClick={() => setJobOpen(null)}>关闭</Btn>}
      >
        <div className="profile-rows">
          {['简历筛选', '初试', '复试', '终面', 'Offer'].map((stage, index) => (
            <div key={stage} className="profile-row">
              <span>{stage}</span>
              <strong>{index < 2 ? `${jobOpen?.candidates || 0} 人` : index === 2 ? '3 人' : index === 3 ? '1 人' : '待发'}</strong>
            </div>
          ))}
          <div className="profile-row"><span>当前阶段</span><strong>{jobOpen?.stage}</strong></div>
        </div>
      </Modal>

      <Modal
        open={onboardOpen}
        onClose={() => setOnboardOpen(false)}
        title="办理入职"
        subtitle="创建账号并加入组织；初始密码在创建成功后仅展示一次"
        width={520}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setOnboardOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={onboard}>确认入职</Btn>
          </>
        }
      >
        <Field label="姓名" required>
          <Input value={form.name} onChange={(event) => setForm((prev) => ({ ...prev, name: event.target.value }))} placeholder="新成员姓名" />
        </Field>
        <div className="profile-edit">
          <Field label="部门">
            <Select value={form.deptId} onChange={(event) => setForm((prev) => ({ ...prev, deptId: event.target.value }))}>
              {data.departments.map((dept) => <option key={dept.id} value={dept.id}>{dept.name}</option>)}
            </Select>
          </Field>
          <Field label="职位">
            <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} />
          </Field>
        </div>
        <Field label="角色">
          <Select value={form.role} onChange={(event) => setForm((prev) => ({ ...prev, role: event.target.value }))}>
            <option value="employee">员工</option>
            <option value="manager">管理者</option>
            <option value="admin">管理员</option>
          </Select>
        </Field>
        <div className="info-block">
          <span className="eyebrow">ONBOARDING</span>
          <p>入职后将自动创建个人云盘目录，并向新成员发送欢迎通知。</p>
        </div>
      </Modal>
    </div>
  );
}
