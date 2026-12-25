import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  Building2,
  Check,
  ChevronRight,
  Clock3,
  Mail,
  MessageSquare,
  Phone,
  Search,
  ShieldBan,
  UserMinus,
  UserPlus,
  Users,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { useCall } from '../call';
import { ApiError, api, withFileToken } from '../api';
import type { Conversation, FriendRequest, FriendSearchUser, User } from '../types';
import { Avatar, Btn, Drawer, Empty, Field, Modal, PageHead, Tag, Textarea } from '../components/UI';
import { formatDate } from '../utils';

const ROLE_LABEL: Record<string, string> = {
  admin: '平台管理员',
  exec: '高管',
  manager: '管理者',
  employee: '员工',
  bot: '助手'
};

type ContactView = 'org' | 'friends' | 'requests';

function ageFromBirthDate(value?: string) {
  if (!value || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null;
  const birth = new Date(`${value}T00:00:00Z`);
  if (Number.isNaN(birth.getTime())) return null;
  const now = new Date();
  let age = now.getUTCFullYear() - birth.getUTCFullYear();
  const monthDiff = now.getUTCMonth() - birth.getUTCMonth();
  if (monthDiff < 0 || (monthDiff === 0 && now.getUTCDate() < birth.getUTCDate())) age -= 1;
  return age >= 0 && age <= 100 ? age : null;
}

export default function Contacts() {
  const { data, me, refresh, toast, confirm } = useApp();
  const { startCall: startDirectCall } = useCall();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [dept, setDept] = useState('all');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<User | null>(null);
  const [deptOpen, setDeptOpen] = useState(false);
  const [view, setView] = useState<ContactView>(
    params.get('friends') === 'requests' ? 'requests' : params.get('friends') === 'friends' || params.get('friend') ? 'friends' : 'org'
  );
  const [friendQuery, setFriendQuery] = useState('');
  const [searchResults, setSearchResults] = useState<FriendSearchUser[]>([]);
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState('');
  const [searched, setSearched] = useState(false);
  const [requestTarget, setRequestTarget] = useState<User | null>(null);
  const [requestMessage, setRequestMessage] = useState('');
  const [requestError, setRequestError] = useState('');
  const [requestBusy, setRequestBusy] = useState(false);
  const [actionBusy, setActionBusy] = useState('');
  const [blockedIds, setBlockedIds] = useState<string[]>([]);

  useEffect(() => {
    api.get<{ blockedIds: string[] }>('/api/blocks')
      .then((result) => setBlockedIds(result.blockedIds || []))
      .catch(() => undefined);
  }, []);

  const toggleBlock = (user: User) => {
    const blocked = blockedIds.includes(user.id);
    confirm({
      title: blocked ? `解除对「${user.name}」的拉黑？` : `拉黑「${user.name}」？`,
      message: blocked
        ? '解除后对方可以再次给你发送消息、发起通话与好友申请。'
        : '拉黑后对方无法给你发送消息与发起通话，你也将不再收到对方的好友申请。可随时在黑名单中解除。',
      confirmText: blocked ? '解除拉黑' : '确认拉黑',
      danger: !blocked,
      onConfirm: async () => {
        try {
          if (blocked) {
            await api.del(`/api/blocks/${user.id}`);
            setBlockedIds((prev) => prev.filter((id) => id !== user.id));
            toast('已解除拉黑', user.name, 'success');
          } else {
            const result = await api.post<{ blockedIds: string[] }>('/api/blocks', { userId: user.id });
            setBlockedIds(result.blockedIds || [...blockedIds, user.id]);
            toast('已拉黑', `${user.name} 无法再联系你`, 'success');
          }
        } catch (error: any) {
          toast('操作失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const friends = useMemo(() => data?.friends || [], [data?.friends]);
  const requests = data?.friendRequests || [];
  const incomingPending = requests.filter((request) => request.status === 'pending' && request.direction === 'incoming');
  const outgoingPending = requests.filter((request) => request.status === 'pending' && request.direction === 'outgoing');

  useEffect(() => {
    const social = params.get('friends');
    if (social === 'requests' || social === 'friends') setView(social);
    else if (params.get('friend')) setView('friends');
    const target = params.get('u') || params.get('friend');
    if (target && data) {
      const user = data.users.find((item) => item.id === target) || friends.find((item) => item.id === target);
      if (user) setSelected(user);
    } else {
      setSelected(null);
    }
  }, [params, data?.users, friends]);

  const deptTree = useMemo(() => {
    if (!data) return { rows: [] };
    // 所有部门均为独立平行组织；主席/副主席/秘书长是职位而非部门。
    const positionNames = new Set(['主席（理事长）', '主席', '副主席', '秘书长']);
    return {
      rows: data.departments
        .filter((d) => !positionNames.has(d.name))
        .map((d) => ({ id: d.id, name: d.name, depth: 0, count: d.memberCount }))
    };
  }, [data]);

  if (!data || !me) return null;

  const deptIdsOf = (id: string): string[] => {
    const ids = [id];
    let changed = true;
    while (changed) {
      changed = false;
      for (const d of data.departments) {
        if (d.parentId && ids.includes(d.parentId) && !ids.includes(d.id)) {
          ids.push(d.id);
          changed = true;
        }
      }
    }
    return ids;
  };

  const visibleUsers = data.users
    .filter((user) => user.role !== 'bot')
    .filter((user) => (dept === 'all' ? true : deptIdsOf(dept).includes(user.deptId)))
    .filter((user) => !query.trim() || (user.searchableByViewer !== false && (user.name.includes(query) || user.title.includes(query) || user.employeeNo.toLowerCase().includes(query.toLowerCase()))))
    .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'));

  const isFriend = (userId: string) => friends.some((user) => user.id === userId);
  const incomingRequestFor = (userId: string) => incomingPending.find((request) => request.from === userId);
  const outgoingRequestFor = (userId: string) => outgoingPending.find((request) => request.to === userId);

  const changeView = (next: ContactView) => {
    setView(next);
    setSelected(null);
    const nextParams = new URLSearchParams();
    if (next !== 'org') nextParams.set('friends', next);
    setParams(nextParams);
  };

  const openProfile = (user: User) => {
    setSelected(user);
    const next = new URLSearchParams(params);
    next.delete('friend');
    next.set('u', user.id);
    if (view !== 'org') next.set('friends', view);
    setParams(next);
  };

  const closeProfile = () => {
    setSelected(null);
    const next = new URLSearchParams();
    if (view !== 'org') next.set('friends', view);
    setParams(next);
  };

  const openFriendRequest = (user: User) => {
    setRequestTarget(user);
    setRequestMessage('');
    setRequestError('');
  };

  const handleAddClick = (user: User) => {
    if (incomingRequestFor(user.id)) {
      changeView('requests');
      return;
    }
    openFriendRequest(user);
  };

  const searchFriends = async (event?: React.FormEvent) => {
    event?.preventDefault();
    const keyword = friendQuery.trim();
    if (keyword.length < 2) {
      setSearchError('请输入至少 2 位手机号、用户名或姓名');
      setSearchResults([]);
      setSearched(true);
      return;
    }
    setSearching(true);
    setSearchError('');
    try {
      const result = await api.get<{ users: FriendSearchUser[] }>(`/api/friends/search?q=${encodeURIComponent(keyword)}`);
      setSearchResults(result.users || []);
      setSearched(true);
    } catch (error: any) {
      setSearchError(error.message || '搜索失败，请稍后重试');
      setSearchResults([]);
      setSearched(true);
    } finally {
      setSearching(false);
    }
  };

  const sendFriendRequest = async () => {
    if (!requestTarget || requestBusy) return;
    if (requestMessage.length > 200) {
      setRequestError('申请留言不能超过 200 字');
      return;
    }
    setRequestBusy(true);
    setRequestError('');
    try {
      await api.post('/api/friends/requests', { to: requestTarget.id, message: requestMessage.trim() });
      toast('好友申请已发送', `等待 ${requestTarget.name} 确认`, 'success');
      setRequestTarget(null);
      await refresh();
      if (searched && friendQuery.trim().length >= 2) await searchFriends();
    } catch (error: any) {
      setRequestError(error.message || '申请发送失败，请稍后重试');
      if (error instanceof ApiError && error.status === 409) await refresh().catch(() => undefined);
    } finally {
      setRequestBusy(false);
    }
  };

  const respondRequest = async (request: FriendRequest, action: 'accept' | 'reject' | 'withdraw') => {
    const key = `${request.id}:${action}`;
    if (actionBusy) return;
    setActionBusy(key);
    try {
      await api.post(`/api/friends/requests/${request.id}/${action}`);
      await refresh();
      toast(
        action === 'accept' ? '已添加为好友' : action === 'reject' ? '已拒绝申请' : '已撤回申请',
        action === 'accept' ? '现在可以发起新的单聊' : undefined,
        action === 'accept' ? 'success' : 'default'
      );
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    } finally {
      setActionBusy('');
    }
  };

  const removeFriend = (user: User) => {
    confirm({
      title: `删除好友「${user.name}」？`,
      message: '删除后历史单聊与消息仍会保留，但之后发起新单聊需要重新发送好友申请。此操作不可撤销。',
      confirmText: '确认删除好友',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/friends/${encodeURIComponent(user.id)}`);
          await refresh();
          toast('好友已删除', '历史会话未删除', 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const startChat = async (user: User) => {
    try {
      const result = await api.post<{ conversation: Conversation }>('/api/conversations', {
        type: 'direct',
        memberIds: [user.id]
      });
      await refresh();
      setSelected(null);
      navigate(`/chat/${result.conversation.id}`);
    } catch (error: any) {
      if (error instanceof ApiError && error.code === 'FRIEND_REQUIRED') {
        const incoming = incomingRequestFor(user.id);
        const outgoing = outgoingRequestFor(user.id);
        toast('需要先成为好友', error.message, 'danger', {
          label: incoming ? '处理申请' : outgoing ? '查看申请' : '申请好友',
          onClick: () => {
            if (incoming || outgoing) changeView('requests');
            else openFriendRequest(user);
          }
        }, 9000);
      } else {
        toast('无法发起会话', error.message, 'danger');
      }
    }
  };

  const startCall = (user: User) => {
    startDirectCall(user.id, user.name, 'audio');
  };

  const requestUser = (request: FriendRequest) => request.direction === 'incoming' ? request.fromUser : request.toUser;
  const statusTag = (request: FriendRequest) => {
    if (request.status === 'accepted') return <Tag tone="ok">已接受</Tag>;
    if (request.status === 'rejected') return <Tag tone="danger">已拒绝</Tag>;
    if (request.direction === 'incoming') return <Tag tone="acid">待处理</Tag>;
    return <Tag><Clock3 size={10} /> 待确认</Tag>;
  };

  const renderUserActions = (user: User, compact = false) => {
    const friend = isFriend(user.id);
    const incoming = incomingRequestFor(user.id);
    const outgoing = outgoingRequestFor(user.id);
    return (
      <div className="row friend-actions" style={{ gap: 6, flexWrap: 'wrap' }}>
        {friend ? (
          <>
            <Btn size="sm" variant="primary" icon={<MessageSquare size={13} />} onClick={() => startChat(user)}>发消息</Btn>
            <Btn size="sm" icon={<UserMinus size={13} />} onClick={() => removeFriend(user)}>删除</Btn>
          </>
        ) : incoming ? (
          <Btn size="sm" variant="primary" icon={<Check size={13} />} onClick={() => changeView('requests')}>处理申请</Btn>
        ) : outgoing ? (
          <Btn size="sm" disabled icon={<Clock3 size={13} />}>等待验证</Btn>
        ) : (
          <Btn size="sm" variant={compact ? 'ghost' : 'primary'} icon={<UserPlus size={13} />} onClick={() => handleAddClick(user)}>加好友</Btn>
        )}
        {!compact ? <Btn size="sm" icon={<Phone size={13} />} onClick={() => startCall(user)}>语音</Btn> : null}
      </div>
    );
  };

  return (
    <div className="page">
      <PageHead
        index="02 / ORGANIZATION"
        title="组织与通讯录"
        desc="浏览全部成员、管理好友与申请。组织公开资料不会因非好友关系被隐藏，新单聊需双方成为好友。"
        actions={
          <>
            <Tag tone="acid">{data.users.filter((u) => u.role !== 'bot').length} 名成员</Tag>
            <Btn size="sm" icon={<ShieldBan size={14} />} onClick={() => navigate('/blacklist')}>黑名单{blockedIds.length ? ` (${blockedIds.length})` : ''}</Btn>
            <Btn size="sm" icon={<MessageSquare size={14} />} onClick={() => navigate('/chat')}>发起会话</Btn>
          </>
        }
      />

      <div className="contact-view-tabs" role="tablist">
        <button role="tab" aria-selected={view === 'org'} className={view === 'org' ? 'active' : ''} onClick={() => changeView('org')}>
          <Building2 size={13} /> 组织通讯录
        </button>
        <button role="tab" aria-selected={view === 'friends'} className={view === 'friends' ? 'active' : ''} onClick={() => changeView('friends')}>
          <Users size={13} /> 我的好友 <em>{friends.length}</em>
        </button>
        <button role="tab" aria-selected={view === 'requests'} className={view === 'requests' ? 'active' : ''} onClick={() => changeView('requests')}>
          <UserPlus size={13} /> 好友申请 {incomingPending.length ? <em>{incomingPending.length}</em> : null}
        </button>
      </div>

      {view === 'org' ? (
        <>
          <div className="contacts-mobile-org">
            <button className="org-trigger" onClick={() => setDeptOpen(true)}>
              <Building2 size={14} />
              <span>{dept === 'all' ? '全部成员' : data.departments.find((d) => d.id === dept)?.name}</span>
              <ChevronRight size={13} style={{ marginLeft: 'auto', transform: 'rotate(90deg)' }} />
            </button>
            <span className="mono">{visibleUsers.length} 人</span>
          </div>

          <div className="contacts-layout">
            <aside className="dept-pane">
              <button className={`dept-item${dept === 'all' ? ' active' : ''}`} onClick={() => setDept('all')}>
                <span className="row" style={{ gap: 7 }}><Building2 size={13} /> 全部成员</span>
                <em>{data.users.filter((u) => u.role !== 'bot').length}</em>
              </button>
              {deptTree.rows?.map((row) => (
                <button
                  key={row.id}
                  className={`dept-item${dept === row.id ? ' active' : ''}${row.depth > 0 ? ' dept-child' : ''}`}
                  onClick={() => setDept(row.id)}
                >
                  <span className="row" style={{ gap: 6 }}>
                    {row.depth > 0 ? <ChevronRight size={11} /> : null}
                    {row.name}
                  </span>
                  <em>{row.count}</em>
                </button>
              ))}
            </aside>

            <section className="contact-main">
              <div className="contact-toolbar">
                <div className="conv-search">
                  <Search size={13} />
                  <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索姓名、职位或工号" />
                </div>
                <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{visibleUsers.length} RESULTS</span>
                <span className="grow" />
                <Tag><Users size={10} /> {dept === 'all' ? '全组织' : data.departments.find((d) => d.id === dept)?.name}</Tag>
              </div>

              <div className="contact-scroll">
                {visibleUsers.length === 0 ? (
                  <Empty title="没有匹配的成员" desc="尝试更换部门或关键词" />
                ) : (
                  <div className="person-grid">
                    {visibleUsers.map((user) => {
                      const department = data.departments.find((d) => d.id === user.deptId);
                      return (
                        <button
                          key={user.id}
                          className="person-card"
                          style={{ textAlign: 'left', border: '1px solid var(--line)' }}
                          onClick={() => openProfile(user)}
                        >
                          <Avatar name={user.name} id={user.id} size={40} online={user.online} />
                          <div className="grow">
                            <strong>{user.name}</strong>
                            <span>{user.title}</span>
                            <div className="person-tags">
                              <Tag>{department?.name}</Tag>
                              {isFriend(user.id) ? <Tag tone="ok">好友</Tag> : user.role !== 'employee' ? <Tag tone="ink">{ROLE_LABEL[user.role]}</Tag> : null}
                            </div>
                          </div>
                          <ChevronRight size={14} className="muted" />
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            </section>
          </div>
        </>
      ) : (
        <div className="contacts-layout contacts-social-layout">
          <section className="contact-main">
            <div className="contact-toolbar">
              <form className="conv-search friend-search-form" onSubmit={searchFriends}>
                <Search size={13} />
                <input
                  value={friendQuery}
                  onChange={(event) => setFriendQuery(event.target.value)}
                  placeholder="搜索手机号 / 用户名 / 姓名（至少 2 字）"
                />
              </form>
              <Btn size="sm" variant="primary" onClick={() => void searchFriends()} disabled={searching}>
                {searching ? '搜索中…' : '搜索成员'}
              </Btn>
            </div>
            <div className="contact-scroll social-scroll">
              {searchError ? <p className="form-error" style={{ marginTop: 0 }}>{searchError}</p> : null}
              {searched && friendQuery.trim() ? (
                <section className="social-section">
                  <div className="social-section-head">
                    <strong>搜索结果</strong>
                    <span className="mono">{searchResults.length} PEOPLE</span>
                  </div>
                  {searchResults.length === 0 ? <Empty title="没有找到可添加的成员" desc="请检查手机号、用户名或姓名，以及对方的搜索隐私设置" /> : (
                    <div className="person-grid">
                      {searchResults.map((user) => (
                        <div className="person-card friend-card" key={user.id}>
                          <button className="person-main" onClick={() => openProfile(user)}>
                            <Avatar name={user.name} id={user.id} size={40} online={user.online} />
                            <div className="grow">
                              <strong>{user.name}</strong>
                              <span>{user.username} · {user.title}</span>
                              <div className="person-tags"><Tag>{data.departments.find((d) => d.id === user.deptId)?.name}</Tag></div>
                            </div>
                          </button>
                          {renderUserActions(user, true)}
                        </div>
                      ))}
                    </div>
                  )}
                </section>
              ) : null}

              {view === 'friends' ? (
                <section className="social-section">
                  <div className="social-section-head">
                    <strong>我的好友</strong>
                    <span className="mono">{friends.length} FRIENDS</span>
                  </div>
                  {friends.length === 0 ? (
                    <Empty title="还没有好友" desc="在上方搜索手机号、用户名或姓名，发送好友申请" icon={<UserPlus size={22} />} />
                  ) : (
                    <div className="person-grid">
                      {friends.map((user) => (
                        <div className="person-card friend-card" key={user.id}>
                          <button className="person-main" onClick={() => openProfile(user)}>
                            <Avatar name={user.name} id={user.id} size={40} online={user.online} />
                            <div className="grow">
                              <strong>{user.name}</strong>
                              <span>{user.title} · {data.departments.find((d) => d.id === user.deptId)?.name}</span>
                            </div>
                          </button>
                          {renderUserActions(user, true)}
                        </div>
                      ))}
                    </div>
                  )}
                </section>
              ) : (
                <div className="request-sections">
                  <section className="social-section">
                    <div className="social-section-head">
                      <strong>收到的申请</strong>
                      <span className="mono">{incomingPending.length} PENDING</span>
                    </div>
                    {incomingPending.length === 0 ? <Empty title="没有待处理的申请" desc="新的好友申请会通过通知和实时更新显示" /> : (
                      <div className="request-list">
                        {incomingPending.map((request) => {
                          const user = request.fromUser;
                          return (
                            <div className="request-row" key={request.id}>
                              <button className="person-main" onClick={() => openProfile(user)}>
                                <Avatar name={user?.name || '成员'} id={user?.id} size={40} />
                                <div className="grow">
                                  <strong>{user?.name || request.from}</strong>
                                  <span>{user?.title || '成员'} · {formatDate(request.createdAt)}</span>
                                  {request.message ? <p className="request-message">{request.message}</p> : null}
                                </div>
                              </button>
                              <div className="row" style={{ gap: 6 }}>
                                <Btn size="sm" variant="primary" icon={<Check size={13} />} disabled={actionBusy === `${request.id}:accept`} onClick={() => void respondRequest(request, 'accept')}>接受</Btn>
                                <Btn size="sm" icon={<X size={13} />} disabled={actionBusy === `${request.id}:reject`} onClick={() => void respondRequest(request, 'reject')}>拒绝</Btn>
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </section>

                  <section className="social-section">
                    <div className="social-section-head">
                      <strong>发出的申请</strong>
                      <span className="mono">{outgoingPending.length} PENDING</span>
                    </div>
                    {outgoingPending.length === 0 ? <p className="muted social-empty-line">暂无等待对方确认的申请。</p> : (
                      <div className="request-list">
                        {outgoingPending.map((request) => {
                          const user = request.toUser;
                          return (
                            <div className="request-row" key={request.id}>
                              <button className="person-main" onClick={() => openProfile(user)}>
                                <Avatar name={user?.name || '成员'} id={user?.id} size={40} />
                                <div className="grow">
                                  <strong>{user?.name || request.to}</strong>
                                  <span>{formatDate(request.createdAt)}</span>
                                  {request.message ? <p className="request-message">{request.message}</p> : null}
                                </div>
                              </button>
                              <Btn size="sm" disabled={actionBusy === `${request.id}:withdraw`} onClick={() => void respondRequest(request, 'withdraw')}>撤回申请</Btn>
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </section>

                  <section className="social-section">
                    <div className="social-section-head"><strong>申请记录</strong></div>
                    {requests.filter((request) => request.status !== 'pending').length === 0 ? (
                      <p className="muted social-empty-line">已接受和已拒绝的申请会显示在这里。</p>
                    ) : (
                      <div className="request-list">
                        {requests.filter((request) => request.status !== 'pending').map((request) => {
                          const user = requestUser(request);
                          return (
                            <div className="request-row history-row" key={request.id}>
                              <button className="person-main" onClick={() => user && openProfile(user)}>
                                <Avatar name={user?.name || '成员'} id={user?.id} size={34} />
                                <div className="grow">
                                  <strong>{user?.name || '成员'}</strong>
                                  <span>{request.direction === 'incoming' ? '收到的申请' : '发出的申请'} · {formatDate(request.updatedAt || request.createdAt)}</span>
                                </div>
                              </button>
                              {statusTag(request)}
                              {request.status === 'accepted' && user ? (
                                <Btn size="sm" icon={<MessageSquare size={12} />} onClick={() => startChat(user)}>发消息</Btn>
                              ) : null}
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </section>
                </div>
              )}
            </div>
          </section>
        </div>
      )}

      <Drawer open={deptOpen} onClose={() => setDeptOpen(false)} title="组织架构" subtitle="按部门筛选成员">
        <div className="org-list">
          <button className={dept === 'all' ? 'active' : ''} onClick={() => { setDept('all'); setDeptOpen(false); }}>
            <span className="row" style={{ gap: 7 }}><Building2 size={13} /> 全部成员</span>
            <em>{data.users.filter((u) => u.role !== 'bot').length}</em>
          </button>
          {deptTree.rows.map((row) => (
            <button
              key={row.id}
              className={dept === row.id ? 'active' : ''}
              style={{ paddingLeft: 12 + row.depth * 14 }}
              onClick={() => { setDept(row.id); setDeptOpen(false); }}
            >
              <span className="row" style={{ gap: 6 }}>
                {row.depth > 0 ? <ChevronRight size={11} /> : null}
                {row.name}
              </span>
              <em>{row.count}</em>
            </button>
          ))}
        </div>
      </Drawer>

      <Drawer open={Boolean(selected)} onClose={closeProfile} title="成员资料" subtitle={selected?.employeeNo}>
        {selected ? (
          <div>
            {selected.coverUrl ? <div className="profile-cover" style={{ backgroundImage: `url("${withFileToken(selected.coverUrl)}")` }} /> : null}
            <div className="profile-hero">
              <Avatar name={selected.name} id={selected.id} size={64} online={selected.online} />
              <div>
                <strong>{selected.name}</strong>
                <span>{selected.title}</span>
                <div className="row" style={{ gap: 4, marginTop: 6 }}>
                  <Tag tone="acid">{ROLE_LABEL[selected.role]}</Tag>
                  {isFriend(selected.id) ? <Tag tone="ok">好友</Tag> : null}
                  {blockedIds.includes(selected.id) ? <Tag tone="danger"><ShieldBan size={9} /> 已拉黑</Tag> : null}
                  {selected.online ? <Tag tone="ok">在线</Tag> : <Tag>离线</Tag>}
                </div>
              </div>
            </div>

            <div className="profile-rows">
              <div className="profile-row"><span>部门</span><strong>{data.departments.find((d) => d.id === selected.deptId)?.name}</strong></div>
              <div className="profile-row"><span>工号</span><strong className="mono">{selected.employeeNo}</strong></div>
              <div className="profile-row"><span>邮箱</span><strong>{selected.email}</strong></div>
              <div className="profile-row"><span>手机</span><strong>{selected.phone}</strong></div>
              {selected.gender ? <div className="profile-row"><span>性别</span><strong>{selected.gender}</strong></div> : null}
              {selected.birthDate ? <div className="profile-row"><span>生日</span><strong>{selected.birthDate}{ageFromBirthDate(selected.birthDate) !== null ? ` · ${ageFromBirthDate(selected.birthDate)} 岁` : ''}</strong></div> : null}
              <div className="profile-row"><span>入职</span><strong>{formatDate(selected.joinDate)}</strong></div>
              <div className="profile-row"><span>角色</span><strong>{ROLE_LABEL[selected.role]}</strong></div>
            </div>

            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              {isFriend(selected.id) ? (
                <Btn variant="primary" size="sm" icon={<MessageSquare size={13} />} onClick={() => startChat(selected)}>发消息</Btn>
              ) : incomingRequestFor(selected.id) ? (
                <Btn variant="primary" size="sm" icon={<Check size={13} />} onClick={() => changeView('requests')}>处理好友申请</Btn>
              ) : outgoingRequestFor(selected.id) ? (
                <Btn size="sm" disabled icon={<Clock3 size={13} />}>好友申请待确认</Btn>
              ) : (
                <Btn variant="primary" size="sm" icon={<UserPlus size={13} />} onClick={() => openFriendRequest(selected)}>申请好友</Btn>
              )}
              {isFriend(selected.id) ? <Btn size="sm" icon={<UserMinus size={13} />} onClick={() => removeFriend(selected)}>删除好友</Btn> : null}
              <Btn size="sm" icon={<Phone size={13} />} onClick={() => startCall(selected)}>语音</Btn>
              <Btn size="sm" icon={<Mail size={13} />} onClick={() => { window.location.href = `mailto:${selected.email}`; }}>邮件</Btn>
              {selected.id !== me?.id ? (
                <Btn
                  size="sm"
                  variant={blockedIds.includes(selected.id) ? 'quiet' : 'danger'}
                  icon={<ShieldBan size={13} />}
                  onClick={() => toggleBlock(selected)}
                >
                  {blockedIds.includes(selected.id) ? '解除拉黑' : '拉黑'}
                </Btn>
              ) : null}
            </div>

            <div className="info-block" style={{ marginTop: 16 }}>
              <span className="eyebrow">SECURITY</span>
              <p>成员账号由统一身份中心管理。删除好友不会删除历史会话；新建单聊需重新通过好友验证。</p>
            </div>
          </div>
        ) : null}
      </Drawer>

      <Modal
        open={Boolean(requestTarget)}
        onClose={() => requestBusy ? undefined : setRequestTarget(null)}
        title={`申请添加 ${requestTarget?.name || '好友'}`}
        subtitle="申请通过后，双方可以发起新的单聊"
        width={460}
        footer={
          <>
            <Btn variant="quiet" disabled={requestBusy} onClick={() => setRequestTarget(null)}>取消</Btn>
            <Btn variant="primary" icon={<UserPlus size={14} />} disabled={requestBusy} onClick={sendFriendRequest}>
              {requestBusy ? '发送中…' : '发送申请'}
            </Btn>
          </>
        }
      >
        <Field label="申请留言" hint={`${requestMessage.length}/200`} error={requestError}>
          <Textarea
            value={requestMessage}
            maxLength={200}
            rows={4}
            onChange={(event) => { setRequestMessage(event.target.value); setRequestError(''); }}
            placeholder="例如：你好，我是产品部的张三，想添加你为好友。"
          />
        </Field>
      </Modal>
    </div>
  );
}
