import { useEffect, useState } from 'react';
import { Ban, Building2, Copy, KeyRound, Link2, LogOut, MapPin, Search, ShieldCheck, UserPlus, Users } from 'lucide-react';
import { useApp } from '../store';
import { api, getToken } from '../api';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tabs, Tag, Textarea } from '../components/UI';
import { formatDateTime, formatSize, relativeTime, wgs84ToGcj02 } from '../utils';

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

type ViewLog = {
  id: string;
  userId: string;
  userName?: string;
  userTitle?: string;
  userUsername?: string;
  type: string;
  typeLabel: string;
  contentId: string;
  title: string;
  ip: string;
  videoUrl?: string;
  sourceVideoUrl?: string;
  createdAt: string;
};

export default function Admin() {
  const { data, me, refresh, toast, confirm } = useApp();
  const [tab, setTab] = useState<'overview' | 'members' | 'org' | 'audit' | 'views' | 'register' | 'hot' | 'location' | 'release'>('overview');
  const [hotText, setHotText] = useState('');
  const [hotEvents, setHotEvents] = useState<any[]>([]);
  const [hotBusy, setHotBusy] = useState(false);
  const [hotLoading, setHotLoading] = useState(false);
  const [releaseInfo, setReleaseInfo] = useState<any | null>(null);
  const [releaseLoading, setReleaseLoading] = useState(false);
  const [releaseBusy, setReleaseBusy] = useState(false);
  const [releaseForm, setReleaseForm] = useState({
    versionCode: '',
    versionName: '',
    notes: '',
    force: false,
    minSupportedVersionCode: '1',
    maxSupportedVersionCode: '0'
  });
  const [query, setQuery] = useState('');
  const [auditQuery, setAuditQuery] = useState('');
  const [auditLogs, setAuditLogs] = useState<Array<{ id: string; userId: string; action: string; target: string; ip: string; createdAt: string }>>([]);
  const [auditTotal, setAuditTotal] = useState(0);
  const [auditLoading, setAuditLoading] = useState(false);
  const [viewQuery, setViewQuery] = useState('');
  const [viewType, setViewType] = useState('');
  const [viewUserId, setViewUserId] = useState('');
  const [viewTypes, setViewTypes] = useState<Array<{ value: string; label: string }>>([]);
  const [viewLogs, setViewLogs] = useState<ViewLog[]>([]);
  const [viewTotal, setViewTotal] = useState(0);
  const [viewLoading, setViewLoading] = useState(false);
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
  const [addMemberOpen, setAddMemberOpen] = useState(false);
  const [addMemberBusy, setAddMemberBusy] = useState(false);
  const [addMemberForm, setAddMemberForm] = useState({ name: '', title: '新成员', deptId: 'd2', role: 'employee', employeeNo: '' });
  const [credential, setCredential] = useState<{ name: string; username: string; password: string; note?: string } | null>(null);
  const [memberBusyId, setMemberBusyId] = useState('');

  const createMember = async () => {
    if (addMemberBusy) return;
    if (!addMemberForm.name.trim()) {
      toast('请填写姓名', undefined, 'danger');
      return;
    }
    setAddMemberBusy(true);
    try {
      const result = await api.post<{ user: any; initialPassword: string }>('/api/admin/users', {
        name: addMemberForm.name.trim(),
        title: addMemberForm.title.trim() || '新成员',
        deptId: addMemberForm.deptId,
        role: addMemberForm.role,
        ...(addMemberForm.employeeNo.trim() ? { employeeNo: addMemberForm.employeeNo.trim() } : {})
      });
      setAddMemberOpen(false);
      setAddMemberForm({ name: '', title: '新成员', deptId: 'd2', role: 'employee', employeeNo: '' });
      await refresh();
      setCredential({
        name: result.user?.name || addMemberForm.name.trim(),
        username: result.user?.username || '',
        password: result.initialPassword,
        note: '请将初始账号密码安全告知成员，首次登录后需修改密码。'
      });
      toast('成员已创建', '请复制一次性初始密码', 'success');
    } catch (error: any) {
      toast('创建失败', error.message, 'danger');
    } finally {
      setAddMemberBusy(false);
    }
  };

  const resetMemberPassword = (user: { id: string; name: string }) => {
    confirm({
      title: `重置「${user.name}」的密码？`,
      message: '将生成新的随机初始密码，并使该成员所有已登录设备立即下线，需要重新登录并修改密码。',
      confirmText: '确认重置',
      danger: true,
      onConfirm: async () => {
        setMemberBusyId(user.id);
        try {
          const result = await api.post<{ user: any; initialPassword: string }>(`/api/admin/users/${user.id}/reset-password`);
          setCredential({ name: user.name, username: result.user?.username || '', password: result.initialPassword, note: '旧密码立即失效，该成员所有设备已被强制下线。' });
          toast('密码已重置', user.name, 'success');
        } catch (error: any) {
          toast('重置失败', error.message, 'danger');
          throw error;
        } finally {
          setMemberBusyId('');
        }
      }
    });
  };

  const forceLogoutMember = (user: { id: string; name: string }) => {
    confirm({
      title: `强制「${user.name}」下线？`,
      message: '该成员在所有浏览器与移动端的登录会话会立即失效，需要重新输入密码登录。',
      confirmText: '强制下线',
      danger: true,
      onConfirm: async () => {
        setMemberBusyId(user.id);
        try {
          const result = await api.post<{ sessions: number }>(`/api/admin/users/${user.id}/logout-all`);
          toast('已强制下线', `${user.name} · 清除 ${result.sessions ?? 0} 个会话`, 'success');
        } catch (error: any) {
          toast('操作失败', error.message, 'danger');
          throw error;
        } finally {
          setMemberBusyId('');
        }
      }
    });
  };

  const copyCredential = async () => {
    if (!credential) return;
    const text = `账号：${credential.username}\n初始密码：${credential.password}`;
    try {
      await navigator.clipboard.writeText(text);
      toast('已复制账号密码', undefined, 'success');
    } catch {
      window.prompt('复制账号密码', text);
    }
  };

  useEffect(() => {
    if (tab !== 'hot') return;
    let cancelled = false;
    setHotLoading(true);
    api.get<{ config: any; events: any[] }>('/api/admin/app-config')
      .then((result) => {
        if (cancelled) return;
        setHotText(JSON.stringify(result.config || {}, null, 2));
        setHotEvents(result.events || []);
      })
      .catch((error: any) => toast('读取运营配置失败', error.message, 'danger'))
      .finally(() => { if (!cancelled) setHotLoading(false); });
    return () => { cancelled = true; };
  }, [tab]);

  const saveHotConfig = async () => {
    if (hotBusy) return;
    let parsed: any;
    try {
      parsed = JSON.parse(hotText);
    } catch {
      toast('JSON 格式不正确', '请检查配置内容后再保存', 'danger');
      return;
    }
    setHotBusy(true);
    try {
      const result = await api.put<{ config: any }>('/api/admin/app-config', { config: parsed });
      setHotText(JSON.stringify(result.config, null, 2));
      toast('运营配置已保存', '在线客户端会实时生效', 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    } finally {
      setHotBusy(false);
    }
  };

  const loadRelease = async () => {
    setReleaseLoading(true);
    try {
      const info = await api.get<any>('/api/app/release-config');
      setReleaseInfo(info);
      setReleaseForm({
        versionCode: String(info.versionCode || ''),
        versionName: info.versionName || '',
        notes: info.notes || '',
        force: Boolean(info.force),
        minSupportedVersionCode: String(info.minSupportedVersionCode || 1),
        maxSupportedVersionCode: String(info.maxSupportedVersionCode || 0)
      });
    } catch (error: any) {
      toast('读取版本配置失败', error.message, 'danger');
    } finally {
      setReleaseLoading(false);
    }
  };

  useEffect(() => {
    if (tab !== 'release' || me?.role !== 'admin') return;
    void loadRelease();
  }, [tab, me?.role]);

  const saveReleasePolicy = async () => {
    if (releaseBusy) return;
    const min = Number(releaseForm.minSupportedVersionCode);
    const max = Number(releaseForm.maxSupportedVersionCode);
    if (!Number.isInteger(min) || min < 1) {
      toast('最低可用版本必须为正整数', undefined, 'danger');
      return;
    }
    if (!Number.isInteger(max) || max < 0) {
      toast('最高可用版本必须为非负整数（0 表示不限制）', undefined, 'danger');
      return;
    }
    setReleaseBusy(true);
    try {
      await api.patch('/api/app/policy', { minSupportedVersionCode: min, maxSupportedVersionCode: max });
      toast('版本策略已更新', `最低 ${min} · 最高 ${max || '不限'}，已实时推送到在线客户端`, 'success');
      await loadRelease();
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    } finally {
      setReleaseBusy(false);
    }
  };

  const publishRelease = async () => {
    if (releaseBusy) return;
    const versionCode = Number(releaseForm.versionCode);
    const versionName = releaseForm.versionName.trim();
    if (!Number.isInteger(versionCode) || versionCode < 1) {
      toast('versionCode 必须为正整数', undefined, 'danger');
      return;
    }
    if (!versionName) {
      toast('请填写版本名称', undefined, 'danger');
      return;
    }
    confirm({
      title: `发布客户端版本 ${versionName}？`,
      message: `版本号 ${versionCode}${releaseForm.force ? '，本次为强制更新' : ''}。发布后会立即推送给在线客户端；请确保服务器 releases/wepo-android.apk 已替换为新安装包。`,
      confirmText: '确认发布',
      onConfirm: async () => {
        setReleaseBusy(true);
        try {
          await api.post('/api/app/release', {
            versionCode,
            versionName,
            notes: releaseForm.notes.trim(),
            force: releaseForm.force,
            minSupportedVersionCode: Number(releaseForm.minSupportedVersionCode) || 1,
            maxSupportedVersionCode: Number(releaseForm.maxSupportedVersionCode) || 0
          });
          toast('版本已发布', `${versionName}（${versionCode}）`, 'success');
          await loadRelease();
        } catch (error: any) {
          toast('发布失败', error.message, 'danger');
          throw error;
        } finally {
          setReleaseBusy(false);
        }
      }
    });
  };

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

  useEffect(() => {
    if (tab !== 'views') return;
    let cancelled = false;
    setViewLoading(true);
    const timer = window.setTimeout(() => {
      const params = new URLSearchParams({ limit: '200' });
      if (viewQuery.trim()) params.set('q', viewQuery.trim());
      if (viewType) params.set('type', viewType);
      if (viewUserId) params.set('userId', viewUserId);
      api.get<{ logs: ViewLog[]; total: number; types: Array<{ value: string; label: string }> }>(`/api/admin/views?${params.toString()}`)
        .then((result) => {
          if (cancelled) return;
          setViewLogs(result.logs || []);
          setViewTotal(result.total || 0);
          if (Array.isArray(result.types) && result.types.length > 0) setViewTypes(result.types);
        })
        .catch((error: any) => toast('浏览记录加载失败', error.message, 'danger'))
        .finally(() => { if (!cancelled) setViewLoading(false); });
    }, 280);
    return () => { cancelled = true; window.clearTimeout(timer); };
  }, [tab, viewQuery, viewType, viewUserId]);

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
          ...(me.role === 'admin' ? [{ key: 'location' as const, label: '远程定位' }] : []),
          ...(me.role === 'admin' ? [{ key: 'register' as const, label: '注册链接' }] : []),
          ...(me.role === 'admin' ? [{ key: 'hot' as const, label: '运营配置' }] : []),
          ...(me.role === 'admin' ? [{ key: 'release' as const, label: '版本发布' }] : []),
          { key: 'views', label: '浏览记录' },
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
                <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{data.departments.length} DEPARTMENTS</span>
              </div>
              <div className="panel-body" style={{ display: 'grid', gap: 10 }}>
                {deptStats.map((dept) => (
                  <div key={dept.id}>
                    <div className="between" style={{ marginBottom: 4 }}>
                      <span style={{ fontSize: 13 }}>{dept.name}</span>
                      <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{dept.memberCount}</span>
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
                      <span className="file-badge" style={{ width: 26, height: 26, fontSize: 11 }}>{approval.type.slice(0, 1)}</span>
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
                      <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{relativeTime(log.createdAt)}</span>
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
          <div className="row" style={{ gap: 10, margin: '16px 0', flexWrap: 'wrap' }}>
            <div className="conv-search" style={{ width: 300 }}>
              <Search size={13} />
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索姓名、职位或工号" />
            </div>
            <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{filteredMembers.length} MEMBERS</span>
            <span className="grow" />
            {me.role === 'admin' ? (
              <Btn size="sm" variant="primary" icon={<UserPlus size={13} />} onClick={() => setAddMemberOpen(true)}>
                新增成员
              </Btn>
            ) : null}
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
                  <th>操作</th>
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
                          style={{ border: 0, background: 'none', cursor: 'pointer', fontSize: 12, padding: '4px 0 0', textAlign: 'left', maxWidth: 150 }}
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
                        <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                          {(Number(user.storageUsed || 0) / 1024 ** 3).toFixed(2)}
                        </span>
                        <span style={{ fontSize: 11, color: 'var(--faint)' }}>/</span>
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
                    <td>
                      <div className="row" style={{ gap: 4, flexWrap: 'wrap' }}>
                        <Btn
                          size="sm"
                          variant="quiet"
                          icon={<KeyRound size={12} />}
                          disabled={memberBusyId === user.id || user.id === me.id}
                          title={user.id === me.id ? '请通过个人设置修改自己的密码' : '生成新的随机初始密码并强制下线'}
                          onClick={() => resetMemberPassword(user)}
                        >
                          重置密码
                        </Btn>
                        <Btn
                          size="sm"
                          variant="quiet"
                          icon={<LogOut size={12} />}
                          disabled={memberBusyId === user.id || user.id === me.id}
                          title={user.id === me.id ? '不能强制当前账号下线' : '使该成员所有登录设备失效'}
                          onClick={() => forceLogoutMember(user)}
                        >
                          强制下线
                        </Btn>
                      </div>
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
              <p className="muted" style={{ fontSize: 12, margin: 0 }}>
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
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{links.length} LINKS</span>
            </div>
            <div className="panel-body" style={{ display: 'grid', gap: 10 }}>
              {linksLoading ? <span className="muted" style={{ fontSize: 12 }}>正在加载…</span> : null}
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
                        <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                          {link.usedCount}/{link.maxUses} 人 · {link.name || '姓名自选'} · {data.departments.find((dept) => dept.id === link.deptId)?.name || '自选部门'}{link.title ? ` · ${link.title}` : ''}
                        </span>
                      </div>
                      <div
                        className="mono"
                        style={{ fontSize: 11, marginTop: 4, wordBreak: 'break-all', color: 'var(--ink)' }}
                      >
                        {link.url}
                      </div>
                      <span style={{ fontSize: 11, color: 'var(--faint)' }}>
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

      {tab === 'views' ? (
        <>
          <div className="between" style={{ margin: '16px 0 10px', gap: 10, flexWrap: 'wrap' }}>
            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              <div className="conv-search" style={{ width: 280 }}>
                <Search size={13} />
                <input
                  value={viewQuery}
                  onChange={(event) => setViewQuery(event.target.value)}
                  placeholder="搜索成员、标题、类型或 IP"
                />
              </div>
              <Select value={viewType} onChange={(event) => setViewType(event.target.value)} style={{ width: 130 }}>
                <option value="">全部类型</option>
                {(viewTypes.length > 0 ? viewTypes : [
                  { value: 'video', label: '视频' },
                  { value: 'announcement', label: '公告' },
                  { value: 'document', label: '公文' },
                  { value: 'approval', label: '审批' },
                  { value: 'meeting', label: '会议' },
                  { value: 'moment', label: '动态' }
                ]).map((item) => (
                  <option key={item.value} value={item.value}>{item.label}</option>
                ))}
              </Select>
              <Select value={viewUserId} onChange={(event) => setViewUserId(event.target.value)} style={{ width: 180 }}>
                <option value="">全部成员</option>
                {data.users
                  .filter((user) => user.role !== 'bot')
                  .map((user) => (
                    <option key={user.id} value={user.id}>{user.name} · {user.title || user.username}</option>
                  ))}
              </Select>
              <Btn
                size="sm"
                variant="quiet"
                onClick={async () => {
                  try {
                    const params = new URLSearchParams();
                    if (viewQuery.trim()) params.set('q', viewQuery.trim());
                    if (viewType) params.set('type', viewType);
                    if (viewUserId) params.set('userId', viewUserId);
                    const response = await fetch(`/api/admin/views/export?${params.toString()}`, {
                      headers: { Authorization: `Bearer ${getToken()}` }
                    });
                    if (!response.ok) throw new Error('导出失败');
                    const blob = await response.blob();
                    const url = URL.createObjectURL(blob);
                    const anchor = document.createElement('a');
                    anchor.href = url;
                    anchor.download = `wepo-content-views-${new Date().toISOString().slice(0, 10)}.csv`;
                    anchor.click();
                    URL.revokeObjectURL(url);
                    toast('浏览记录已导出', 'CSV 文件已开始下载', 'success');
                  } catch (error: any) {
                    toast('导出失败', error.message, 'danger');
                  }
                }}
              >
                导出浏览记录
              </Btn>
            </div>
            <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
              {viewLoading ? '加载中…' : `${viewTotal} VIEWS`}
            </span>
          </div>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>成员</th>
                  <th>类型</th>
                  <th>浏览内容标题</th>
                  <th>IP</th>
                </tr>
              </thead>
              <tbody>
                {viewLogs.map((log) => (
                  <tr key={log.id}>
                    <td className="mono">{formatDateTime(log.createdAt)}</td>
                    <td>
                      <div className="row" style={{ gap: 6 }}>
                        <Avatar name={log.userName || '未知'} id={log.userId} size={22} />
                        <div>
                          <div>{log.userName || log.userId}</div>
                          {log.userTitle || log.userUsername ? (
                            <div className="muted" style={{ fontSize: 11 }}>{log.userTitle || log.userUsername}</div>
                          ) : null}
                        </div>
                      </div>
                    </td>
                    <td><Tag>{log.typeLabel || log.type}</Tag></td>
                    <td>
                      <div>{log.title}</div>
                      {log.type === 'video' && log.videoUrl ? (
                        <div style={{ marginTop: 4, display: 'grid', gap: 3 }}>
                          <div className="row" style={{ gap: 10, flexWrap: 'wrap' }}>
                            <a
                              href={`${log.videoUrl}?token=${encodeURIComponent(getToken() || '')}`}
                              target="_blank"
                              rel="noreferrer"
                              style={{ fontSize: 12, color: 'var(--ink)', textDecoration: 'underline' }}
                            >
                              查看视频
                            </a>
                            {log.sourceVideoUrl ? (
                              <button
                                type="button"
                                onClick={() => {
                                  navigator.clipboard.writeText(log.sourceVideoUrl || '')
                                    .then(() => toast('视频 URL 已复制', log.sourceVideoUrl, 'success'))
                                    .catch(() => toast('复制失败', undefined, 'danger'));
                                }}
                                style={{ border: 'none', background: 'none', padding: 0, fontSize: 12, color: 'var(--muted)', textDecoration: 'underline', cursor: 'pointer' }}
                              >
                                复制视频 URL
                              </button>
                            ) : null}
                          </div>
                          {log.sourceVideoUrl ? (
                            <span className="mono" style={{ fontSize: 11, color: 'var(--muted)', wordBreak: 'break-all' }}>
                              {log.sourceVideoUrl}
                            </span>
                          ) : null}
                        </div>
                      ) : null}
                    </td>
                    <td className="mono">{log.ip}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {!viewLoading && viewLogs.length === 0 ? (
              <Empty title="暂无浏览记录" desc="成员打开视频、公告、公文、审批或会议后会记录在这里" />
            ) : null}
          </div>
        </>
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
            <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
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
            <strong style={{ fontSize: 14 }}>审计与数据留存</strong>
            <p className="muted" style={{ fontSize: 12, marginTop: 3 }}>
              所有管理操作、审批、文件访问与成员浏览的视频/公告/公文等内容标题均写入审计记录，默认留存 180 天，支持按人员、类型、对象与时间导出。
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
      {tab === 'location' && me.role === 'admin' ? (
        <RemoteLocationPanel members={members} meId={me.id} toast={toast} />
      ) : null}

      {tab === 'hot' && me.role === 'admin' ? (
        <div className="card" style={{ marginTop: 18, display: 'grid', gap: 12 }}>
          <div className="between" style={{ flexWrap: 'wrap', gap: 8 }}>
            <div>
              <span className="eyebrow">HOT CONFIG / 运营热更新</span>
              <h3 style={{ margin: '4px 0 0', fontSize: 18 }}>开屏、弹窗、横幅、挂件、入口、聊天背景与节日装饰</h3>
              <p className="muted" style={{ fontSize: 13, marginTop: 4 }}>
                保存后版本号自动递增并通过 WebSocket 推送；客户端按时间窗、角色、用户与部门定向展示。
              </p>
            </div>
            <div className="row" style={{ gap: 8 }}>
              <Btn size="sm" variant="quiet" disabled={hotLoading} onClick={() => setTab('overview')}>返回概览</Btn>
              <Btn size="sm" variant="quiet" onClick={() => {
                try {
                  const parsed = JSON.parse(hotText || '{}');
                  const shell = {
                    enabled: parsed.enabled !== false,
                    splash: null, popups: [], banners: [], festival: null, chatBackground: null, floating: [], entries: [], flags: {}, texts: {}
                  };
                  setHotText(JSON.stringify(shell, null, 2));
                } catch {
                  toast('当前内容无法解析', undefined, 'danger');
                }
              }}>填入模板</Btn>
              <Btn size="sm" variant="primary" disabled={hotBusy} onClick={() => void saveHotConfig()}>
                {hotBusy ? '保存中…' : '保存并推送'}
              </Btn>
            </div>
          </div>
          <textarea
            className="textarea hot-config-editor"
            rows={20}
            spellCheck={false}
            value={hotText}
            onChange={(event) => setHotText(event.target.value)}
            placeholder={hotLoading ? '正在读取配置…' : ''}
          />
          <div className="info-block">
            <span className="eyebrow">FIELDS</span>
            <p style={{ lineHeight: 1.9 }}>
              splash：{'{ id,title,desc,imageUrl,linkUrl,duration }'} · popups/banners/floating/entries：数组，每项支持 title、desc、content、imageUrl、linkUrl、buttonText、force、countdown、enabled、startAt、endAt、roles、userIds、depts · chatBackground：{'{ imageUrl }'} · festival：{'{ title,imageUrl,linkUrl }'}
            </p>
          </div>
          {hotEvents.length > 0 ? (
            <div>
              <span className="eyebrow">RECENT EVENTS / {hotEvents.length}</span>
              <div className="hot-event-list">
                {hotEvents.slice(0, 12).map((event: any) => (
                  <div key={event.id} className="mini-row">
                    <div className="grow">
                      <strong>{event.kind} · {event.action}</strong>
                      <span>{data.users.find((u) => u.id === event.userId)?.name || '匿名'} · {formatDateTime(event.at)}</span>
                    </div>
                    <Tag>{event.configId}</Tag>
                  </div>
                ))}
              </div>
            </div>
          ) : null}
        </div>
      ) : null}
      {tab === 'release' && me.role === 'admin' ? (
        <div className="card" style={{ marginTop: 18, display: 'grid', gap: 14 }}>
          <div className="between" style={{ flexWrap: 'wrap', gap: 8 }}>
            <div>
              <span className="eyebrow">APP RELEASE / 客户端版本</span>
              <h3 style={{ margin: '4px 0 0', fontSize: 18 }}>安卓客户端版本发布与最低可用版本策略</h3>
              <p className="muted" style={{ fontSize: 13, marginTop: 4 }}>
                发布后实时推送给在线客户端；最低可用版本以下会强制更新，旧版本客户端被拦截。
              </p>
            </div>
            <Btn size="sm" variant="quiet" disabled={releaseLoading || releaseBusy} onClick={() => void loadRelease()}>
              {releaseLoading ? '读取中…' : '刷新'}
            </Btn>
          </div>

          {releaseInfo ? (
            <div className="profile-rows">
              <div className="profile-row"><span>当前线上版本</span><strong>{releaseInfo.versionName}（{releaseInfo.versionCode}）</strong></div>
              <div className="profile-row"><span>最低可用版本</span><strong>{releaseInfo.minSupportedVersionCode}</strong></div>
              <div className="profile-row"><span>最高可用版本</span><strong>{releaseInfo.maxSupportedVersionCode || '不限制'}</strong></div>
              <div className="profile-row"><span>更新机制</span><strong>{releaseInfo.force ? '强制更新' : '可选更新'}</strong></div>
              <div className="profile-row"><span>发布时间</span><strong>{releaseInfo.publishedAt ? formatDateTime(releaseInfo.publishedAt) : '—'}</strong></div>
              <div className="profile-row"><span>安装包大小</span><strong>{releaseInfo.size ? formatSize(releaseInfo.size) : '—'}</strong></div>
              <div className="profile-row"><span>SHA-256</span><strong className="mono" style={{ fontSize: 11, wordBreak: 'break-all' }}>{releaseInfo.sha256 || '—'}</strong></div>
            </div>
          ) : (
            <p className="muted" style={{ fontSize: 13 }}>{releaseLoading ? '正在读取版本配置…' : '暂无版本配置'}</p>
          )}

          <div className="panel-block">
            <div className="panel-head"><strong>可用版本策略</strong></div>
            <div className="panel-body" style={{ display: 'grid', gap: 12 }}>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10 }}>
                <Field label="最低可用 versionCode" hint="低于该版本的客户端必须强制更新">
                  <Input
                    value={releaseForm.minSupportedVersionCode}
                    onChange={(event) => setReleaseForm((prev) => ({ ...prev, minSupportedVersionCode: event.target.value.replace(/[^\d]/g, '') }))}
                    placeholder="例如 2026122405"
                  />
                </Field>
                <Field label="最高可用 versionCode" hint="0 表示不限制最高版本">
                  <Input
                    value={releaseForm.maxSupportedVersionCode}
                    onChange={(event) => setReleaseForm((prev) => ({ ...prev, maxSupportedVersionCode: event.target.value.replace(/[^\d]/g, '') }))}
                    placeholder="0"
                  />
                </Field>
              </div>
              <div className="row" style={{ gap: 8 }}>
                <Btn size="sm" variant="primary" disabled={releaseBusy} onClick={() => void saveReleasePolicy()}>
                  {releaseBusy ? '保存中…' : '保存策略并推送'}
                </Btn>
              </div>
            </div>
          </div>

          <div className="panel-block">
            <div className="panel-head"><strong>发布新版本</strong></div>
            <div className="panel-body" style={{ display: 'grid', gap: 12 }}>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10 }}>
                <Field label="版本名称 versionName" required>
                  <Input
                    value={releaseForm.versionName}
                    onChange={(event) => setReleaseForm((prev) => ({ ...prev, versionName: event.target.value }))}
                    placeholder="例如 3.4.6"
                  />
                </Field>
                <Field label="版本号 versionCode" required hint="必须为递增的正整数">
                  <Input
                    value={releaseForm.versionCode}
                    onChange={(event) => setReleaseForm((prev) => ({ ...prev, versionCode: event.target.value.replace(/[^\d]/g, '') }))}
                    placeholder="例如 2026122406"
                  />
                </Field>
              </div>
              <Field label="更新说明">
                <Textarea
                  value={releaseForm.notes}
                  onChange={(event) => setReleaseForm((prev) => ({ ...prev, notes: event.target.value }))}
                  placeholder="本次更新内容，会展示在客户端更新弹窗中"
                />
              </Field>
              <label className="row" style={{ gap: 8, fontSize: 14, cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={releaseForm.force}
                  onChange={(event) => setReleaseForm((prev) => ({ ...prev, force: Boolean(event.target.checked) }))}
                />
                <span>强制更新（客户端必须更新后才能继续使用）</span>
              </label>
              <div className="row" style={{ gap: 8 }}>
                <Btn size="sm" variant="primary" disabled={releaseBusy} onClick={() => void publishRelease()}>
                  {releaseBusy ? '发布中…' : '发布并推送'}
                </Btn>
              </div>
              <p className="muted" style={{ fontSize: 12, lineHeight: 1.8 }}>
                发布前请先将新安装包上传并覆盖服务器 <span className="mono">/opt/wepo-oa/releases/wepo-android.apk</span>，服务端会自动读取安装包大小与 SHA-256 并写入版本清单。
              </p>
            </div>
          </div>
        </div>
      ) : null}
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
        <div className="muted" style={{ fontSize: 13, marginTop: 8 }}>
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
      <Modal
        open={addMemberOpen}
        title="新增成员"
        subtitle="直接创建组织账号并生成一次性初始密码；成员首次登录后需修改密码"
        onClose={() => { if (!addMemberBusy) setAddMemberOpen(false); }}
        footer={
          <div className="row" style={{ gap: 8, justifyContent: 'flex-end' }}>
            <Btn variant="quiet" disabled={addMemberBusy} onClick={() => setAddMemberOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={addMemberBusy} onClick={() => void createMember()}>
              {addMemberBusy ? '创建中…' : '创建成员并生成密码'}
            </Btn>
          </div>
        }
      >
        <div style={{ display: 'grid', gap: 12 }}>
          <Field label="姓名" required>
            <Input autoFocus value={addMemberForm.name} onChange={(event) => setAddMemberForm((prev) => ({ ...prev, name: event.target.value }))} placeholder="成员真实姓名" />
          </Field>
          <div className="profile-edit">
            <Field label="职位">
              <Input value={addMemberForm.title} onChange={(event) => setAddMemberForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="例如：产品经理" />
            </Field>
            <Field label="工号" hint="留空自动生成">
              <Input value={addMemberForm.employeeNo} onChange={(event) => setAddMemberForm((prev) => ({ ...prev, employeeNo: event.target.value }))} placeholder="WEPO-XXXX" />
            </Field>
          </div>
          <div className="profile-edit">
            <Field label="部门" required>
              <Select value={addMemberForm.deptId} onChange={(event) => setAddMemberForm((prev) => ({ ...prev, deptId: event.target.value }))}>
                {data.departments.map((dept) => (
                  <option key={dept.id} value={dept.id}>{dept.name}</option>
                ))}
              </Select>
            </Field>
            <Field label="角色">
              <Select value={addMemberForm.role} onChange={(event) => setAddMemberForm((prev) => ({ ...prev, role: event.target.value }))}>
                <option value="employee">员工</option>
                <option value="manager">管理者</option>
                <option value="exec">高管</option>
                <option value="admin">管理员</option>
              </Select>
            </Field>
          </div>
          <div className="info-block">
            <span className="eyebrow">PROVISION</span>
            <p>创建后自动生成用户名、个人云盘目录并同步组织群成员；可随时重置密码或强制下线。</p>
          </div>
        </div>
      </Modal>
      <Modal
        open={Boolean(credential)}
        title="账号凭据（仅显示一次）"
        subtitle={credential?.name ? `成员：${credential.name}` : ''}
        onClose={() => setCredential(null)}
        footer={
          <div className="row" style={{ gap: 8, justifyContent: 'flex-end' }}>
            <Btn variant="quiet" icon={<Copy size={13} />} onClick={() => void copyCredential()}>复制账号密码</Btn>
            <Btn variant="primary" onClick={() => setCredential(null)}>我已保存</Btn>
          </div>
        }
      >
        {credential ? (
          <div style={{ display: 'grid', gap: 10 }}>
            {credential.note ? <p className="muted" style={{ fontSize: 13, lineHeight: 1.7, margin: 0 }}>{credential.note}</p> : null}
            <div className="credential-box">
              <div><span>用户名</span><strong className="mono">{credential.username}</strong></div>
              <div><span>初始密码</span><strong className="mono">{credential.password}</strong></div>
            </div>
            <p className="muted" style={{ fontSize: 12, margin: 0 }}>关闭后无法再次查看初始密码，如遗失可重新重置密码。</p>
          </div>
        ) : null}
      </Modal>
    </div>
  );
}

type LocationReport = {
  ok?: boolean;
  error?: string | null;
  lat?: number | null;
  lng?: number | null;
  accuracy?: number | null;
  altitude?: number | null;
  address?: string | null;
  capturedAt?: string;
  reportedAt?: string;
  provider?: string | null;
  battery?: { level?: number | null; charging?: boolean; status?: string | null; temperature?: number | null };
  wifi?: { connected?: boolean; ssid?: string | null; ip?: string | null; rssi?: number | null };
  network?: { type?: string | null; airplaneMode?: boolean };
  device?: { brand?: string | null; model?: string | null; android?: string | null; appVersion?: string | null; screenOn?: boolean; locked?: boolean };
};

type LocationRequestItem = {
  id: string;
  targetId: string;
  targetName: string;
  requesterName?: string;
  note?: string;
  status: string;
  error?: string | null;
  createdAt?: string;
  deliveredAt?: string | null;
  revokedAt?: string | null;
  report?: LocationReport | null;
};

/**
 * 管理后台 · 远程定位（与 App 端管理后台能力对齐）：
 * 管理员选择成员发起定位 → 成员 App 在线立即上报 / 离线待上线后自动上报一次位置与手机状态；
 * 支持撤销未完成请求、查看历史记录、定位详情与高德地图链接。
 */
function RemoteLocationPanel({
  members,
  meId,
  toast
}: {
  members: any[];
  meId: string;
  toast: (title: string, body?: string, kind?: 'default' | 'success' | 'danger') => void;
}) {
  const candidates = members.filter((u) => u.role !== 'bot' && u.id !== meId);
  const [selectedId, setSelectedId] = useState('');
  const [note, setNote] = useState('');
  const [requests, setRequests] = useState<LocationRequestItem[]>([]);
  const [location, setLocation] = useState<LocationReport | null>(null);
  const [online, setOnline] = useState<boolean | null>(null);
  const [loading, setLoading] = useState(false);
  const [requesting, setRequesting] = useState(false);
  const [revokingId, setRevokingId] = useState('');
  const [error, setError] = useState('');
  const [tick, setTick] = useState(0);
  const selected = candidates.find((u) => u.id === selectedId) || null;

  useEffect(() => {
    let cancelled = false;
    let timer: number | undefined;
    const load = async () => {
      try {
        const res = await api.get<{ requests: LocationRequestItem[]; location?: LocationReport | null; online?: boolean | null }>(
          `/api/location/requests?limit=30${selectedId ? `&userId=${encodeURIComponent(selectedId)}` : ''}`
        );
        if (cancelled) return;
        setRequests(res.requests || []);
        setLocation(res.location || null);
        setOnline(typeof res.online === 'boolean' ? res.online : null);
        setError('');
        setLoading(false);
        if ((res.requests || []).some((r) => r.status === 'pending')) {
          timer = window.setTimeout(load, 3000);
        }
      } catch (e: any) {
        if (cancelled) return;
        setError(e?.message || '定位记录加载失败');
        setLoading(false);
      }
    };
    setLoading(true);
    void load();
    return () => {
      cancelled = true;
      if (timer) window.clearTimeout(timer);
    };
  }, [selectedId, tick]);

  const requestLocation = async () => {
    if (!selected || requesting) return;
    setRequesting(true);
    try {
      const res = await api.post<{ request: LocationRequestItem; online?: boolean }>('/api/location/request', {
        userId: selected.id,
        note: note.trim()
      });
      setRequests((prev) => [res.request, ...prev.filter((r) => r.id !== res.request.id)]);
      toast('已发起定位', res.online ? '对方在线，将立即上报位置' : '对方当前离线，上线后会自动上报', 'success');
      setTick((v) => v + 1);
    } catch (e: any) {
      toast('发起定位失败', e?.message || '请稍后重试', 'danger');
    } finally {
      setRequesting(false);
    }
  };

  const revokeRequest = async (item: LocationRequestItem) => {
    if (revokingId) return;
    setRevokingId(item.id);
    try {
      const res = await api.post<{ request: LocationRequestItem }>(`/api/location/requests/${item.id}/revoke`);
      setRequests((prev) => prev.map((r) => (r.id === item.id ? res.request : r)));
      toast('已撤销该定位请求', undefined, 'success');
      setTick((v) => v + 1);
    } catch (e: any) {
      toast('撤销失败', e?.message || '请稍后重试', 'danger');
    } finally {
      setRevokingId('');
    }
  };

  const latestPending = requests.find((r) => r.status === 'pending') || null;
  const report: LocationReport | null =
    requests.find((r) => r.report && typeof r.report.lat === 'number' && typeof r.report.lng === 'number')?.report ||
    (location && typeof location.lat === 'number' && typeof location.lng === 'number' ? location : null);
  const hasCoords = Boolean(report && typeof report.lat === 'number' && typeof report.lng === 'number');
  // 上报坐标为 GPS WGS-84；高德地图使用 GCJ-02，打开链接前先转换，避免定位点偏移数百米
  const gcjReport = report && typeof report.lat === 'number' && typeof report.lng === 'number'
    ? wgs84ToGcj02(report.lat, report.lng)
    : null;
  const amapPosition = gcjReport
    ? `${gcjReport.lng.toFixed(6)},${gcjReport.lat.toFixed(6)}`
    : report && typeof report.lat === 'number' && typeof report.lng === 'number'
      ? `${report.lng.toFixed(6)},${report.lat.toFixed(6)}`
      : '';
  const targetName = selected?.name || requests[0]?.targetName || '成员';

  return (
    <div style={{ display: 'grid', gap: 14, marginTop: 18 }}>
      <div className="panel-block">
        <div className="panel-head">
          <strong><MapPin size={14} style={{ verticalAlign: -2, marginRight: 6 }} />远程定位</strong>
          <Tag tone="acid">ADMIN</Tag>
        </div>
        <div className="panel-body" style={{ display: 'grid', gap: 12 }}>
          <p className="muted" style={{ fontSize: 13, lineHeight: 1.7, margin: 0 }}>
            只有管理员发起定位后，成员手机 App 才会采集并上报一次位置、电量、Wi-Fi 与设备状态；成员离线时请求会一直保留，上线后第一时间自动上报。
          </p>
          <div style={{ display: 'grid', gridTemplateColumns: 'minmax(180px, 260px) 1fr auto', gap: 10, alignItems: 'end' }}>
            <Field label="选择成员">
              <Select value={selectedId} onChange={(event) => { setSelectedId(event.target.value); setRequests([]); setLocation(null); }}>
                <option value="">全部成员 / 最近记录</option>
                {candidates.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.name}{u.deptName ? ` · ${u.deptName}` : ''}{u.online ? '（在线）' : '（离线）'}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="备注（可选）">
              <Input value={note} maxLength={100} onChange={(event) => setNote(event.target.value)} placeholder="例如：确认外勤位置" />
            </Field>
            <Btn variant="primary" disabled={!selected || requesting} onClick={() => void requestLocation()}>
              {requesting ? '正在发起…' : '发起定位'}
            </Btn>
          </div>
          {error ? <span style={{ color: 'var(--danger)', fontSize: 13 }}>{error}</span> : null}

          {selectedId && latestPending ? (
            <div className="panel-block" style={{ margin: 0 }}>
              <div className="panel-body between" style={{ gap: 10 }}>
                <div>
                  <strong style={{ fontSize: 14 }}>正在等待对方上报位置…</strong>
                  <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
                    {online
                      ? '对方当前在线，通常数秒内完成上报；请求不会自动失效。'
                      : '对方当前离线，将在其上线后第一时间自动上报；请求不会自动失效。'}
                  </div>
                </div>
                <Btn size="sm" variant="danger" disabled={revokingId === latestPending.id} onClick={() => void revokeRequest(latestPending)}>
                  {revokingId === latestPending.id ? '撤销中…' : '撤销'}
                </Btn>
              </div>
            </div>
          ) : null}

          {selectedId ? (
            hasCoords && report ? (
              <div className="panel-block" style={{ margin: 0 }}>
                <div className="panel-head">
                  <strong>{targetName} · 最新位置</strong>
                  <a
                    className="mono"
                    style={{ fontSize: 12, color: 'var(--acid)' }}
                    target="_blank"
                    rel="noreferrer"
                    href={`https://uri.amap.com/marker?position=${amapPosition}&name=${encodeURIComponent(targetName)}&coordinate=gaode&callnative=0`}
                  >
                    在高德地图打开 ↗
                  </a>
                </div>
                <div className="panel-body" style={{ display: 'grid', gap: 8, fontSize: 13, lineHeight: 1.7 }}>
                  <div>
                    <strong>坐标（GPS / WGS-84）：</strong>{report.lat?.toFixed(6)}, {report.lng?.toFixed(6)}
                    {report.accuracy ? `（精度 ±${Math.round(report.accuracy)} 米）` : ''}
                    {gcjReport ? (
                      <span className="muted"> · 高德坐标（GCJ-02 已校正）：{gcjReport.lat.toFixed(6)}, {gcjReport.lng.toFixed(6)}</span>
                    ) : null}
                  </div>
                  {report.address ? <div><strong>地址：</strong>{report.address}</div> : null}
                  <div><strong>上报时间：</strong>{report.capturedAt ? formatDateTime(report.capturedAt) : '—'}{report.provider ? ` · ${report.provider}` : ''}</div>
                  <div>
                    <strong>设备状态：</strong>
                    {[
                      report.battery?.level != null ? `电量 ${report.battery.level}%${report.battery.charging ? '（充电中）' : ''}` : '',
                      report.battery?.temperature != null ? `电池温度 ${report.battery.temperature}℃` : '',
                      report.network?.type ? `网络 ${report.network.type}${report.network.airplaneMode ? '·飞行模式' : ''}` : '',
                      report.wifi?.connected ? `Wi-Fi ${report.wifi.ssid || ''}` : 'Wi-Fi 未连接',
                      report.device?.brand || report.device?.model ? `${report.device?.brand || ''} ${report.device?.model || ''}` : '',
                      report.device?.android ? `Android ${report.device.android}` : '',
                      report.device?.appVersion ? `App ${report.device.appVersion}` : '',
                      report.device?.screenOn != null ? (report.device.screenOn ? '屏幕点亮' : '屏幕关闭') : '',
                      report.device?.locked != null ? (report.device.locked ? '已锁屏' : '未锁屏') : ''
                    ].filter(Boolean).join(' · ') || '—'}
                  </div>
                </div>
              </div>
            ) : (
              <Empty title="暂无位置上报" desc="点击「发起定位」，成员 App 上报后会显示精确坐标与手机状态" />
            )
          ) : null}
        </div>
      </div>

      <div className="panel-block">
        <div className="panel-head">
          <strong>定位记录</strong>
          <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{loading ? 'LOADING…' : `${requests.length} 条`}</span>
        </div>
        <div className="panel-body" style={{ display: 'grid', gap: 8 }}>
          {requests.length === 0 && !loading ? (
            <Empty title="暂无定位记录" desc="选择成员并发起远程定位后，记录会显示在这里" />
          ) : null}
          {requests.map((item) => {
            const statusText = item.status === 'pending' ? '等待上报' : item.status === 'delivered' ? '已上报' : item.status === 'failed' ? '上报失败' : item.status === 'revoked' ? '已撤销' : item.status;
            const tone = item.status === 'pending' ? 'acid' : item.status === 'delivered' ? 'neutral' : item.status === 'failed' ? 'danger' : 'neutral';
            return (
              <div key={item.id} className="between" style={{ gap: 10, padding: '8px 10px', border: '1px solid var(--line)', borderRadius: 10 }}>
                <div style={{ display: 'grid', gap: 3 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                    <strong style={{ fontSize: 14 }}>{item.targetName}</strong>
                    <Tag tone={tone as any}>{statusText}</Tag>
                    {item.note ? <span className="muted" style={{ fontSize: 12 }}>备注：{item.note}</span> : null}
                  </div>
                  <span className="muted" style={{ fontSize: 12 }}>
                    {item.requesterName ? `发起人 ${item.requesterName} · ` : ''}
                    {item.createdAt ? formatDateTime(item.createdAt) : ''}
                    {item.report?.address ? ` · ${item.report.address}` : item.error ? ` · ${item.error}` : ''}
                  </span>
                </div>
                <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                  {item.status !== 'delivered' && item.status !== 'revoked' ? (
                    <Btn size="sm" variant="quiet" disabled={revokingId === item.id} onClick={() => void revokeRequest(item)}>
                      {revokingId === item.id ? '撤销中…' : '撤销'}
                    </Btn>
                  ) : null}
                  {item.targetId && candidates.some((u) => u.id === item.targetId) ? (
                    <Btn size="sm" variant="quiet" onClick={() => { setSelectedId(item.targetId); setRequests([]); setLocation(null); }}>
                      查看
                    </Btn>
                  ) : null}
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}
