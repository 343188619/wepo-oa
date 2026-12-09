import { useEffect, useState } from 'react';
import { Ban, Building2, Copy, Link2, Search, ShieldCheck, Users } from 'lucide-react';
import { useApp } from '../store';
import { api, getToken } from '../api';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tabs, Tag, Textarea } from '../components/UI';
import { formatDateTime, formatSize, relativeTime } from '../utils';

type RegisterLink = {
  id: string;
  url: string;
  createdAt: string;
  expiresAt: string;
  maxUses: number;
  usedCount: number;
  deptId: string;
  title: string;
  name?: string;
  status: 'active' | 'expired' | 'used' | 'revoked';
};

const LINK_STATUS: Record<string, { label: string; tone: 'acid' | 'neutral' | 'danger' }> = {
  active: { label: '可用', tone: 'acid' },
  expired: { label: '已过期', tone: 'neutral' },
  used: { label: '已用完', tone: 'neutral' },
  revoked: { label: '已撤销', tone: 'danger' }
};

export default function Admin() {
  const { data, me, refresh, toast, confirm } = useApp();
  const [tab, setTab] = useState<'overview' | 'members' | 'org' | 'audit' | 'register'>('overview');
  const [query, setQuery] = useState('');
  const [auditQuery, setAuditQuery] = useState('');
  const [auditLogs, setAuditLogs] = useState<Array<{ id: string; userId: string; action: string; target: string; ip: string; createdAt: string }>>([]);
  const [auditTotal, setAuditTotal] = useState(0);
  const [auditLoading, setAuditLoading] = useState(false);
  const [orgQuery, setOrgQuery] = useState('');
  const [links, setLinks] = useState<RegisterLink[]>([]);
  const [linkDept, setLinkDept] = useState('');
  const [linkName, setLinkName] = useState('');
  const [linkTitle, setLinkTitle] = useState('');
  const [linkHours, setLinkHours] = useState('24');
  const [linkUses, setLinkUses] = useState('1');
  const [linkBusy, setLinkBusy] = useState(false);
  const [linksLoading, setLinksLoading] = useState(false);
  const [deptModal, setDeptModal] = useState(false);
  const [editingDept, setEditingDept] = useState<{ id: string; name: string; parentId: string | null; leaderId: string } | null>(null);
  const [deptName, setDeptName] = useState('');
  const [deptParent, setDeptParent] = useState('');
  const [deptLeader, setDeptLeader] = useState('');
  const [deptBusy, setDeptBusy] = useState(false);
  const [freezeTarget, setFreezeTarget] = useState<{ id: string; name: string; freezeReason?: string } | null>(null);
  const [freezeReason, setFreezeReason] = useState('');
  const [freezeBusy, setFreezeBusy] = useState(false);

  useEffect(() => {
    if (tab !== 'audit') return;
    let cancelled = false;
    setAuditLoading(true);
    const timer = window.setTimeout(() => {
      api.get<{ logs: typeof auditLogs; total: number }>(`/api/admin/audit?limit=200&q=${encodeURIComponent(auditQuery)}`)
        .then((result) => {
          if (!cancelled) {
            setAuditLogs(result.logs || []);
            setAuditTotal(result.total || 0);
          }
        })
        .catch((error: any) => toast('审计加载失败', error.message, 'danger'))
        .finally(() => { if (!cancelled) setAuditLoading(false); });
    }, 280);
    return () => { cancelled = true; window.clearTimeout(timer); };
  }, [tab, auditQuery]);

  useEffect(() => {
    if (tab !== 'register') return;
    setLinksLoading(true);
    api
      .get<{ links: RegisterLink[] }>('/api/admin/register-links')
      .then((payload) => setLinks(payload.links || []))
      .catch((error: any) => toast('加载失败', error.message, 'danger'))
      .finally(() => setLinksLoading(false));
  }, [tab]);

  if (!data || !me) return null;

  if (me.role !== 'admin' && me.role !== 'exec') {
    return (
      <div className="page">
        <PageHead index="13 / ADMIN" title="管理后台" desc="仅平台管理员与高管可访问。" />
        <Empty title="没有访问权限" desc="如需权限请联系平台管理员" icon={<ShieldCheck size={22} />} />
      </div>
    );
  }

  const members = data.users.filter((u) => u.role !== 'bot');
  const storage = data.drive.reduce((sum, f) => sum + f.size, 0);
  const pendingApprovals = data.approvals.filter((a) => a.status === 'pending');
  const pendingDocs = data.documents.filter((d) => !['已签发', '已归档'].includes(d.status));

  const changeRole = (userId: string, role: string) => {
    const member = data.users.find((u) => u.id === userId);
    const apply = async () => {
      try {
        await api.patch(`/api/admin/users/${userId}`, { role });
        await refresh();
        toast('权限已更新', `${member?.name} → ${role}`, 'success');
      } catch (error: any) {
        toast('更新失败', error.message, 'danger');
        throw error;
      }
    };
    if (role === 'admin' || role === 'exec') {
      confirm({
        title: `将 ${member?.name || '该成员'} 设为${role === 'admin' ? '管理员' : '高管'}？`,
        message: role === 'admin' ? '管理员可管理成员、部门、注册链接并发布客户端版本，请确认授权范围。' : '高管可查看管理后台、审计日志及全部审批和公文。',
        confirmText: '确认授权',
        danger: false,
        onConfirm: apply
      });
    } else {
      void apply();
    }
  };

  const changeQuota = async (userId: string, raw: string) => {
    const member = data.users.find((u) => u.id === userId);
    const gib = Number(raw);
    if (!Number.isFinite(gib) || gib < 0) {
      toast('存储上限无效', '请输入不小于 0 的整数（GiB）', 'danger');
      return;
    }
    const current = Math.round(Number(member?.storageQuota || 0) / 1024 ** 3);
    if (gib === current) return;
    try {
      await api.patch(`/api/admin/users/${userId}`, { storageQuota: Math.round(gib * 1024 ** 3) });
      await refresh();
      toast('存储上限已更新', `${member?.name} → ${gib} GiB`, 'success');
    } catch (error: any) {
      toast('更新失败', error.message, 'danger');
    }
  };

  const changeStatus = (userId: string, status: string) => {
    const member = data.users.find((u) => u.id === userId);
    if (status === 'frozen') {
      setFreezeTarget({ id: userId, name: member?.name || '该成员', freezeReason: (member as any)?.freezeReason || '' });
      setFreezeReason((member as any)?.freezeReason || '');
      return;
    }
    void (async () => {
      try {
        await api.patch(`/api/admin/users/${userId}`, { status: 'active' });
        await refresh();
        toast('成员已恢复在职', member?.name, 'success');
      } catch (error: any) {
        toast('更新失败', error.message, 'danger');
      }
    })();
  };

  const confirmFreeze = async () => {
    if (!freezeTarget || freezeBusy) return;
    const reason = freezeReason.trim().slice(0, 200);
    if (!reason) {
      toast('请填写冻结原因', '原因会以大号红色提示展示给该成员', 'danger');
      return;
    }
    setFreezeBusy(true);
    try {
      await api.patch(`/api/admin/users/${freezeTarget.id}`, { status: 'frozen', freezeReason: reason });
      await refresh();
      toast('成员已冻结', `${freezeTarget.name} · ${reason}`, 'success');
      setFreezeTarget(null);
      setFreezeReason('');
    } catch (error: any) {
      toast('冻结失败', error.message, 'danger');
    } finally {
      setFreezeBusy(false);
    }
  };

  const copyLink = async (url: string) => {
    try {
      await navigator.clipboard.writeText(url);
      toast('已复制注册链接', '发送给成员即可注册账号', 'success');
    } catch {
      window.prompt('复制注册链接', url);
    }
  };

  const createLink = async () => {
    if (linkBusy) return;
    setLinkBusy(true);
    try {
      const payload = await api.post<{ link: RegisterLink }>('/api/admin/register-links', {
        deptId: linkDept,
        name: linkName.trim(),
        title: linkTitle.trim(),
        expiresInHours: Number(linkHours),
        maxUses: Number(linkUses)
      });
      setLinks((current) => [payload.link, ...current]);
      await copyLink(payload.link.url);
      toast('注册链接已生成', `${payload.link.maxUses} 次 · ${linkHours} 小时有效`, 'success');
    } catch (error: any) {
      toast('生成失败', error.message, 'danger');
    } finally {
      setLinkBusy(false);
    }
  };

  const revokeLink = (link: RegisterLink) => {
    confirm({
      title: '撤销这条注册链接？',
      message: `链接「${link.title || '成员注册'}」撤销后立即失效，且不能通过“撤销操作”恢复；如仍需邀请成员，请生成新链接。`,
      confirmText: '确认撤销链接',
      danger: true,
      onConfirm: async () => {
        try {
          const payload = await api.post<{ link: RegisterLink }>(`/api/admin/register-links/${link.id}/revoke`);
          setLinks((current) => current.map((item) => (item.id === link.id ? payload.link : item)));
          toast('链接已撤销', '该链接将无法继续注册', 'success');
        } catch (error: any) {
          toast('撤销失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const openDeptModal = (dept?: { id: string; name: string; parentId: string | null; leaderId: string }) => {
    setEditingDept(dept || null);
    setDeptName(dept?.name || '');
    setDeptParent(dept?.parentId || '');
    setDeptLeader(dept?.leaderId || '');
    setDeptModal(true);
  };

  const saveDept = async () => {
    if (!deptName.trim()) {
      toast('请填写部门名称', '', 'danger');
      return;
    }
    setDeptBusy(true);
    try {
      if (editingDept) {
        await api.patch(`/api/admin/departments/${editingDept.id}`, {
          name: deptName.trim(),
          parentId: deptParent,
          leaderId: deptLeader
        });
        toast('部门已更新', deptName.trim(), 'success');
      } else {
        await api.post('/api/admin/departments', {
          name: deptName.trim(),
          parentId: deptParent,
          leaderId: deptLeader
        });
        toast('部门已新增', deptName.trim(), 'success');
      }
      setDeptModal(false);
      await refresh();
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    } finally {
      setDeptBusy(false);
    }
  };

  const removeDept = (dept: { id: string; name: string }) => {
    confirm({
      title: `删除部门「${dept.name}」？`,
      message: '只有部门下没有成员和下级部门时才能删除。删除后不提供数据恢复，需要时可重新创建同名部门。',
      confirmText: '确认删除',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/admin/departments/${dept.id}`);
          toast('部门已删除', dept.name, 'success');
          await refresh();
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const filteredMembers = members.filter((user) =>
      !query.trim() ||
      user.name.includes(query) ||
      user.title.includes(query) ||
      user.employeeNo.toLowerCase().includes(query.toLowerCase())
  );

  const positionNames = new Set(['主席（理事长）', '主席', '副主席', '秘书长']);
  const orgDepartments = data.departments.filter((dept) => !positionNames.has(dept.name));

  const filteredDepts = orgDepartments.filter((dept) => {
    if (!orgQuery.trim()) return true;
    const leader = data.users.find((user) => user.id === dept.leaderId)?.name || '';
    return dept.name.includes(orgQuery.trim()) || leader.includes(orgQuery.trim());
  });

  const deptStats = orgDepartments
    .map((dept) => ({
      ...dept,
      actual: members.filter((u) => u.deptId === dept.id).length
    }))
    .sort((a, b) => b.memberCount - a.memberCount);

  const maxDept = Math.max(...deptStats.map((d) => d.memberCount), 1);

  return (
    <div className="page">
      <PageHead
        index="13 / ADMIN"
        title="管理后台"
        desc="组织、成员、权限与审计。所有管理操作写入不可篡改的审计日志，支持合规导出。"
        actions={<Tag tone="acid">ADMIN ONLY</Tag>}
      />

      <Tabs
        items={[
          { key: 'overview', label: '概览' },
          { key: 'members', label: '成员' },
          { key: 'org', label: '组织' },
          ...(me.role === 'admin' ? [{ key: 'register' as const, label: '注册链接' }] : []),
          { key: 'audit', label: '审计日志' }
        ]}
        value={tab}
        onChange={setTab}
      />

      {tab === 'overview' ? (
        <>
          <div className="admin-stats" style={{ marginTop: 18 }}>
            {[
              [members.length, '成员总数'],
              [data.conversations.length, '会话总数'],
              [pendingApprovals.length + pendingDocs.length, '待处理事项'],
              [formatSize(storage), '存储占用']
            ].map(([value, label]) => (
              <div className="admin-stat" key={String(label)}>
                <b>{value}</b>
                <span>{label}</span>
              </div>
            ))}
          </div>

          <div className="admin-grid">
            <div className="panel-block">
              <div className="panel-head">
                <strong>部门人员分布</strong>
                <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>{data.departments.length} DEPARTMENTS</span>
              </div>
              <div className="panel-body" style={{ display: 'grid', gap: 10 }}>
                {deptStats.map((dept) => (
                  <div key={dept.id}>
                    <div className="between" style={{ marginBottom: 4 }}>
                      <span style={{ fontSize: 11 }}>{dept.name}</span>
                      <span className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>{dept.memberCount}</span>
                    </div>
                    <div style={{ height: 6, background: 'var(--paper-2)' }}>
                      <div style={{ height: '100%', width: `${(dept.memberCount / maxDept) * 100}%`, background: dept.id === me.deptId ? 'var(--acid)' : 'var(--ink)' }} />
                    </div>
                  </div>
                ))}
              </div>
            </div>

            <div style={{ display: 'grid', gap: 14 }}>
              <div className="panel-block">
                <div className="panel-head">
                  <strong>待处理审批</strong>
                  <Tag tone="acid">{pendingApprovals.length}</Tag>
                </div>
                <div className="panel-body">
                  {pendingApprovals.slice(0, 5).map((approval) => (
                    <div key={approval.id} className="mini-row">
                      <span className="file-badge" style={{ width: 26, height: 26, fontSize: 8 }}>{approval.type.slice(0, 1)}</span>
                      <div className="grow">
                        <strong>{approval.title}</strong>
                        <span>{data.users.find((u) => u.id === approval.applicantId)?.name} · {relativeTime(approval.createdAt)}</span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div className="panel-block">
                <div className="panel-head">
                  <strong>最近操作</strong>
                </div>
                <div className="panel-body">
                  {data.auditLogs.slice(0, 5).map((log) => (
                    <div key={log.id} className="mini-row">
                      <div className="grow">
                        <strong>{log.action} · {log.target}</strong>
                        <span>{data.users.find((u) => u.id === log.userId)?.name} · {log.ip}</span>
                      </div>
                      <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>{relativeTime(log.createdAt)}</span>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        </>
      ) : null}

      {tab === 'members' ? (
        <>
          <div className="row" style={{ gap: 10, margin: '16px 0' }}>
            <div className="conv-search" style={{ width: 300 }}>
              <Search size={13} />
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索姓名、职位或工号" />
            </div>
            <span className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>{filteredMembers.length} MEMBERS</span>
            <span className="grow" />
          </div>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>成员</th>
                  <th>部门</th>
                  <th>职位</th>
                  <th>工号</th>
                  <th>状态</th>
                  <th>存储用量 / 上限（GiB）</th>
                  <th>角色</th>
                </tr>
              </thead>
              <tbody>
                {filteredMembers.map((user) => (
                  <tr key={user.id}>
                    <td>
                      <div className="row" style={{ gap: 8 }}>
                        <Avatar name={user.name} id={user.id} size={28} online={user.online} />
                        <span>{user.name}</span>
                      </div>
                    </td>
                    <td className="muted">{data.departments.find((d) => d.id === user.deptId)?.name}</td>
                    <td className="muted">{user.title}</td>
                    <td className="mono">{user.employeeNo}</td>
                    <td>
                      <select
                        className="role-select"
                        value={user.status === 'active' ? 'active' : 'frozen'}
                        disabled={user.id === me.id}
                        title={user.id === me.id ? '不能冻结当前登录账号' : '切换账号状态'}
                        onChange={(event) => changeStatus(user.id, event.target.value)}
                      >
                        <option value="active">在职</option>
                        <option value="frozen">冻结</option>
                      </select>
                      {user.status === 'frozen' ? (
                        <button
                          type="button"
                          className="muted"
                          style={{ border: 0, background: 'none', cursor: 'pointer', fontSize: 10, padding: '4px 0 0', textAlign: 'left', maxWidth: 150 }}
                          title={(user as any).freezeReason || '设置冻结原因'}
                          onClick={() => {
                            setFreezeTarget({ id: user.id, name: user.name, freezeReason: (user as any).freezeReason || '' });
                            setFreezeReason((user as any).freezeReason || '');
                          }}
                        >
                          {(user as any).freezeReason || '设置冻结原因'}
                        </button>
                      ) : null}
                    </td>
                    <td>
                      <div className="row" style={{ gap: 6, alignItems: 'center' }}>
                        <span className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>
                          {(Number(user.storageUsed || 0) / 1024 ** 3).toFixed(2)}
                        </span>
                        <span style={{ fontSize: 9, color: 'var(--faint)' }}>/</span>
                        <input
                          className="role-select"
                          style={{ width: 64 }}
                          type="number"
                          min={0}
                          step={1}
                          defaultValue={user.storageQuota ? Math.round(user.storageQuota / 1024 ** 3) : 20}
                          disabled={user.role === 'admin' || user.role === 'exec'}
                          title={user.role === 'admin' || user.role === 'exec' ? '管理员与高管不限制容量' : '输入个人云盘上限（GiB），失焦保存；0 表示不可上传'}
                          onBlur={(event) => changeQuota(user.id, event.target.value)}
                        />
                      </div>
                    </td>
                    <td>
                      <select className="role-select" value={user.role} onChange={(event) => changeRole(user.id, event.target.value)}>
                        <option value="employee">员工</option>
                        <option value="manager">管理者</option>
                        <option value="exec">高管</option>
                        <option value="admin">管理员</option>
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      ) : null}

      {tab === 'org' ? (
        <div className="admin-grid" style={{ marginTop: 18 }}>
          <div className="panel-block">
            <div className="panel-head">
              <strong>组织架构</strong>
              <div className="row" style={{ gap: 6 }}>
                <Tag><Building2 size={10} /> {data.departments.length} 个部门</Tag>
                <Btn size="sm" variant="quiet" onClick={() => openDeptModal()}>新增部门</Btn>
              </div>
            </div>
            <div className="panel-body">
              <div className="conv-search" style={{ marginBottom: 10 }}>
                <Search size={13} />
                <input
                  value={orgQuery}
                  onChange={(event) => setOrgQuery(event.target.value)}
                  placeholder="搜索部门或负责人"
                />
              </div>
              {filteredDepts.map((dept) => {
                const leader = data.users.find((u) => u.id === dept.leaderId);
                return (
                  <div key={dept.id} className="mini-row">
                    <div className="grow">
                      <strong>{dept.name}</strong>
                      <span>负责人 {leader?.name || '未指定'} · {dept.memberCount} 人</span>
                    </div>
                    <Tag>独立部门</Tag>
                    <Btn size="sm" variant="quiet" onClick={() => openDeptModal(dept)}>编辑</Btn>
                    <Btn size="sm" variant="quiet" onClick={() => removeDept(dept)}>删除</Btn>
                  </div>
                );
              })}
            </div>
          </div>
          <div className="panel-block">
            <div className="panel-head"><strong>角色分布</strong></div>
            <div className="panel-body">
              {['admin', 'exec', 'manager', 'employee'].map((role) => {
                const count = members.filter((u) => u.role === role).length;
                const label = { admin: '管理员', exec: '高管', manager: '管理者', employee: '员工' }[role];
                return (
                  <div key={role} className="side-stat">
                    <span>{label}</span>
                    <b>{count}</b>
                  </div>
                );
              })}
              <div className="side-stat"><span>在线成员</span><b>{members.filter((u) => u.online).length}</b></div>
            </div>
          </div>
        </div>
      ) : null}

      {tab === 'register' ? (
        <div className="admin-grid" style={{ marginTop: 18 }}>
          <div className="panel-block">
            <div className="panel-head">
              <strong>生成注册链接</strong>
              <Tag tone="acid">INVITE</Tag>
            </div>
            <div className="panel-body" style={{ display: 'grid', gap: 12 }}>
              <p className="muted" style={{ fontSize: 10, margin: 0 }}>
                生成专属链接后发送给成员，成员可自助设置用户名与密码加入组织。链接默认仅员工角色，可设置有效期与使用次数。
              </p>
              <Field label="预设姓名">
                <Input
                  value={linkName}
                  maxLength={60}
                  onChange={(event) => setLinkName(event.target.value)}
                  placeholder="可选，填写后注册页锁定姓名"
                />
              </Field>
              <Field label="预设部门">
                <Select value={linkDept} onChange={(event) => setLinkDept(event.target.value)}>
                  <option value="">由成员自行选择</option>
                  {data.departments.map((dept) => (
                    <option key={dept.id} value={dept.id}>{dept.name}</option>
                  ))}
                </Select>
              </Field>
              <Field label="职位">
                <Input
                  value={linkTitle}
                  onChange={(event) => setLinkTitle(event.target.value)}
                  placeholder="例如 产品经理，注册时自动带入"
                />
              </Field>
              <Field label="有效期">
                <Select value={linkHours} onChange={(event) => setLinkHours(event.target.value)}>
                  <option value="1">1 小时</option>
                  <option value="24">24 小时</option>
                  <option value="72">3 天</option>
                  <option value="168">7 天</option>
                  <option value="720">30 天</option>
                </Select>
              </Field>
              <Field label="可注册人数">
                <Select value={linkUses} onChange={(event) => setLinkUses(event.target.value)}>
                  <option value="1">1 人（一次性）</option>
                  <option value="5">5 人</option>
                  <option value="10">10 人</option>
                  <option value="50">50 人</option>
                </Select>
              </Field>
              <Btn variant="primary" icon={<Link2 size={14} />} onClick={createLink} disabled={linkBusy}>
                {linkBusy ? '正在生成…' : '生成并复制链接'}
              </Btn>
            </div>
          </div>

          <div className="panel-block">
            <div className="panel-head">
              <strong>已生成链接</strong>
              <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>{links.length} LINKS</span>
            </div>
            <div className="panel-body" style={{ display: 'grid', gap: 10 }}>
              {linksLoading ? <span className="muted" style={{ fontSize: 10 }}>正在加载…</span> : null}
              {!linksLoading && links.length === 0 ? (
                <Empty title="暂无注册链接" desc="生成链接后发送给成员即可注册" icon={<Link2 size={20} />} />
              ) : null}
              {links.map((link) => {
                const status = LINK_STATUS[link.status] || LINK_STATUS.expired;
                return (
                  <div key={link.id} className="mini-row" style={{ alignItems: 'flex-start' }}>
                    <div className="grow" style={{ minWidth: 0 }}>
                      <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                        <Tag tone={status.tone}>{status.label}</Tag>
                        <span className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>
                          {link.usedCount}/{link.maxUses} 人 · {link.name || '姓名自选'} · {data.departments.find((dept) => dept.id === link.deptId)?.name || '自选部门'}{link.title ? ` · ${link.title}` : ''}
                        </span>
                      </div>
                      <div
                        className="mono"
                        style={{ fontSize: 9, marginTop: 4, wordBreak: 'break-all', color: 'var(--ink)' }}
                      >
                        {link.url}
                      </div>
                      <span style={{ fontSize: 9, color: 'var(--faint)' }}>
                        有效至 {formatDateTime(link.expiresAt)}
                      </span>
                    </div>
                    <div className="row" style={{ gap: 4 }}>
                      <Btn size="sm" variant="quiet" icon={<Copy size={12} />} onClick={() => copyLink(link.url)}>
                        复制
                      </Btn>
                      {link.status === 'active' ? (
                        <Btn size="sm" variant="quiet" icon={<Ban size={12} />} onClick={() => revokeLink(link)}>
                          撤销
                        </Btn>
                      ) : null}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      ) : null}

      {tab === 'audit' ? (
        <>
          <div className="between" style={{ margin: '16px 0 10px' }}>
            <div className="conv-search" style={{ width: 300 }}>
              <Search size={13} />
              <input
                value={auditQuery}
                onChange={(event) => setAuditQuery(event.target.value)}
                placeholder="搜索操作人、动作、对象或 IP"
              />
            </div>
            <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>
              {auditLoading ? '搜索中…' : `${auditTotal} LOGS`}
            </span>
          </div>
          <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>时间</th>
                <th>操作人</th>
                <th>动作</th>
                <th>对象</th>
                <th>IP</th>
              </tr>
            </thead>
            <tbody>
              {auditLogs.slice(0, 200).map((log) => (
                <tr key={log.id}>
                  <td className="mono">{formatDateTime(log.createdAt)}</td>
                  <td>
                    <div className="row" style={{ gap: 6 }}>
                      <Avatar name={data.users.find((u) => u.id === log.userId)?.name || '未知'} id={log.userId} size={22} />
                      <span>{data.users.find((u) => u.id === log.userId)?.name || '未知'}</span>
                    </div>
                  </td>
                  <td><Tag>{log.action}</Tag></td>
                  <td className="muted">{log.target}</td>
                  <td className="mono">{log.ip}</td>
                </tr>
              ))}
            </tbody>
          </table>
          </div>
        </>
      ) : null}

      <div className="section-label" style={{ marginTop: 26 }}>
        <span className="mono">SECURITY / 合规</span>
        <span className="section-line" />
      </div>
      <div className="card">
        <div className="row" style={{ gap: 10 }}>
          <ShieldCheck size={18} />
          <div className="grow">
            <strong style={{ fontSize: 12 }}>审计与数据留存</strong>
            <p className="muted" style={{ fontSize: 10, marginTop: 3 }}>
              所有管理操作、审批与文件访问均写入审计日志，默认留存 180 天，支持按人员、对象与时间导出。
            </p>
          </div>
          <Btn
            size="sm"
            variant="quiet"
            onClick={async () => {
              try {
                const response = await fetch(`/api/admin/audit/export?q=${encodeURIComponent(auditQuery)}`, {
                  headers: { Authorization: `Bearer ${getToken()}` }
                });
                if (!response.ok) throw new Error('导出失败');
                const blob = await response.blob();
                const url = URL.createObjectURL(blob);
                const anchor = document.createElement('a');
                anchor.href = url;
                anchor.download = `wepo-audit-${new Date().toISOString().slice(0, 10)}.csv`;
                anchor.click();
                URL.revokeObjectURL(url);
                toast('审计日志已导出', 'CSV 文件已开始下载', 'success');
              } catch (error: any) {
                toast('导出失败', error.message, 'danger');
              }
            }}
          >
            导出日志
          </Btn>
        </div>
      </div>
      <Modal
        open={Boolean(freezeTarget)}
        title={`冻结 ${freezeTarget?.name || '该成员'}`}
        subtitle="冻结后对方仍可登录，但所有界面都会显示大号红色封禁提示；原因会实时推送。"
        onClose={() => { if (!freezeBusy) setFreezeTarget(null); }}
        footer={
          <div className="row" style={{ gap: 8, justifyContent: 'flex-end' }}>
            <Btn variant="quiet" onClick={() => setFreezeTarget(null)} disabled={freezeBusy}>取消</Btn>
            <Btn variant="danger" onClick={confirmFreeze} disabled={freezeBusy}>
              {freezeBusy ? '提交中…' : '确认冻结'}
            </Btn>
          </div>
        }
      >
        <Field label="冻结原因" required hint="最多 200 字，将展示给被冻结成员">
          <Textarea
            value={freezeReason}
            maxLength={200}
            onChange={(event) => setFreezeReason(event.target.value)}
            placeholder="例如：严重违反平台使用规范，暂停账号使用，等待复核"
            autoFocus
          />
        </Field>
        <div className="muted" style={{ fontSize: 11, marginTop: 8 }}>
          不填写时服务端会使用默认原因“违反平台使用规范”；建议写清楚具体事项和后续处理方式。
        </div>
      </Modal>
      <Modal
        open={deptModal}
        title={editingDept ? '编辑部门' : '新增部门'}
        subtitle="部门层级与负责人会同步到通讯录、注册链接与成员资料"
        onClose={() => setDeptModal(false)}
        footer={
          <div className="row" style={{ gap: 8, justifyContent: 'flex-end' }}>
            <Btn variant="quiet" onClick={() => setDeptModal(false)}>取消</Btn>
            <Btn variant="primary" onClick={saveDept} disabled={deptBusy}>
              {deptBusy ? '保存中…' : '保存'}
            </Btn>
          </div>
        }
      >
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="部门名称" required>
            <Input value={deptName} onChange={(event) => setDeptName(event.target.value)} placeholder="例如 项目管理部" />
          </Field>
          <Field label="组织关系">
            <Input value="独立部门（平行组织，无上下级）" disabled />
          </Field>
          <Field label="负责人">
            <Select value={deptLeader} onChange={(event) => setDeptLeader(event.target.value)}>
              <option value="">未指定</option>
              {data.users
                .filter((user) => user.role !== 'bot')
                .map((user) => (
                  <option key={user.id} value={user.id}>{user.name} · {user.title}</option>
                ))}
            </Select>
          </Field>
        </div>
      </Modal>
    </div>
  );
}
