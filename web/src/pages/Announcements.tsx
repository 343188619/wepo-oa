import { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, BellRing, CheckCheck, Megaphone, Pencil, Plus, Search } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tag, Textarea } from '../components/UI';
import { formatDateTime, relativeTime } from '../utils';

export default function Announcements() {
  const { data, me, refresh, toast, confirm } = useApp();
  const { id } = useParams();
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [favorited, setFavorited] = useState(false);
  const [form, setForm] = useState({ title: '', content: '', scope: '全员', category: '公司通知', pinned: false, showOnEntry: true, showOnce: true });
  const [editOpen, setEditOpen] = useState(false);
  const [editForm, setEditForm] = useState({ title: '', content: '', scope: '全员', category: '公司通知', pinned: false, showOnEntry: true, showOnce: true });
  const [editBusy, setEditBusy] = useState(false);

  const detail = data?.announcements.find((item) => item.id === id);

  useEffect(() => {
    if (!detail || !me) return;
    api.post('/api/content-view', { type: 'announcement', id: detail.id }).catch(() => undefined);
    if (!detail.readBy.includes(me.id)) {
      api.post(`/api/announcements/${detail.id}/read`).then(() => refresh()).catch(() => undefined);
    }
  }, [detail?.id]);

  useEffect(() => {
    if (!detail) {
      setFavorited(false);
      return;
    }
    try {
      const list = JSON.parse(localStorage.getItem('wepo.favorites') || '[]');
      setFavorited(Array.isArray(list) && list.some((item: any) => item.id === `an-${detail.id}`));
    } catch {
      setFavorited(false);
    }
  }, [detail?.id]);

  const toggleFavorite = () => {
    if (!detail) return;
    const key = 'wepo.favorites';
    let list: any[] = [];
    try {
      const parsed = JSON.parse(localStorage.getItem(key) || '[]');
      list = Array.isArray(parsed) ? parsed : [];
    } catch {
      list = [];
    }
    const id = `an-${detail.id}`;
    const previous = list.find((item) => item.id === id);
    const exists = Boolean(previous);
    const snapshot = previous || {
      id,
      kind: 'announcement',
      text: detail.title,
      at: new Date().toISOString(),
      announcementId: detail.id,
      category: detail.category
    };
    const next = exists ? list.filter((item) => item.id !== id) : [snapshot, ...list];
    localStorage.setItem(key, JSON.stringify(next.slice(0, 100)));
    setFavorited(!exists);
    toast(
      exists ? '已取消收藏' : '已收藏公告',
      exists ? '可在提示消失前撤销' : '可在工具箱-收藏与笔记中查看',
      'success',
      {
        label: '撤销',
        onClick: () => {
          let current: any[] = [];
          try {
            const parsed = JSON.parse(localStorage.getItem(key) || '[]');
            current = Array.isArray(parsed) ? parsed : [];
          } catch {
            current = [];
          }
          const restored = current.filter((item) => item.id !== id);
          restored.push(snapshot);
          localStorage.setItem(key, JSON.stringify(restored.slice(0, 100)));
          setFavorited(exists);
          toast(exists ? '已恢复收藏' : '已取消收藏', undefined, 'success');
        }
      }
    );
  };

  if (!data || !me) return null;

  const total = data.users.filter((u) => u.role !== 'bot').length;

  const list = [...data.announcements]
    .filter((item) => !query.trim() || item.title.includes(query) || item.content.includes(query))
    .sort((a, b) => Number(b.pinned) - Number(a.pinned) || new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());

  const publish = async () => {
    if (!form.title.trim()) {
      toast('请填写公告标题', undefined, 'danger');
      return;
    }
    try {
      await api.post('/api/announcements', form);
      setCreateOpen(false);
      setForm({ title: '', content: '', scope: '全员', category: '公司通知', pinned: false, showOnEntry: true, showOnce: true });
      await refresh();
      toast('公告已发布', '已推送通知给可见范围内的成员', 'success');
    } catch (error: any) {
      toast('发布失败', error.message, 'danger');
    }
  };

  const remove = () => {
    if (!detail) return;
    confirm({
      title: '删除公告',
      message: `「${detail.title}」删除后不可恢复，确认删除？`,
      confirmText: '删除',
      danger: true,
      onConfirm: async () => {
        await api.del(`/api/announcements/${detail.id}`);
        toast('公告已删除', undefined, 'success');
        navigate('/announcements');
        await refresh();
      }
    });
  };

  const openEdit = () => {
    if (!detail) return;
    setEditForm({
      title: detail.title,
      content: detail.content,
      scope: detail.scope,
      category: detail.category,
      pinned: detail.pinned,
      showOnEntry: detail.showOnEntry !== false,
      showOnce: detail.showOnce !== false
    });
    setEditOpen(true);
  };

  const saveEdit = async () => {
    if (!detail || editBusy) return;
    if (!editForm.title.trim()) {
      toast('请填写公告标题', undefined, 'danger');
      return;
    }
    setEditBusy(true);
    try {
      await api.patch(`/api/announcements/${detail.id}`, editForm);
      setEditOpen(false);
      await refresh();
      toast('公告已更新', undefined, 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    } finally {
      setEditBusy(false);
    }
  };

  const ding = async () => {
    if (!detail) return;
    try {
      const result = await api.post<{ dinged: number }>(`/api/announcements/${detail.id}/ding`);
      await refresh();
      toast('催读已发送', `已提醒 ${result.dinged} 位未读成员`, 'success');
    } catch (error: any) {
      toast('催读失败', error.message, 'danger');
    }
  };

  if (detail) {
    const author = data.users.find((u) => u.id === detail.authorId);
    const read = detail.readBy.length;
    return (
      <div className="page">
        <button className="btn btn-quiet btn-sm" onClick={() => navigate('/announcements')} style={{ marginBottom: 16 }}>
          <ArrowLeft size={13} /> 返回公告列表
        </button>

        <div className="announce-layout">
          <article className="announce-detail">
            <div className="row" style={{ gap: 8 }}>
              {detail.pinned ? <Tag tone="acid">置顶</Tag> : null}
              <Tag>{detail.category}</Tag>
              <Tag>{detail.scope}</Tag>
            </div>
            <h1>{detail.title}</h1>
            <div className="row" style={{ gap: 10 }}>
              <Avatar name={author?.name || '未知'} id={detail.authorId} size={32} />
              <div>
                <strong style={{ fontSize: 14 }}>{author?.name}</strong>
                <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                  {formatDateTime(detail.createdAt)} · 已读 {read}/{total}
                </div>
              </div>
            </div>
            <div className="content">{detail.content}</div>
            <div className="row" style={{ gap: 8 }}>
              <Tag tone="ok"><CheckCheck size={10} /> 已读</Tag>
              <Btn size="sm" variant="primary" icon={<BellRing size={13} />} onClick={ding}>DING 催读</Btn>
              <Btn size="sm" onClick={toggleFavorite}>
                {favorited ? '取消收藏' : '收藏'}
              </Btn>
              {me && (detail.authorId === me.id || ['admin', 'exec'].includes(me.role)) ? (
                <>
                  <Btn size="sm" variant="quiet" icon={<Pencil size={12} />} onClick={openEdit}>编辑公告</Btn>
                  <Btn size="sm" variant="quiet" onClick={remove}>删除公告</Btn>
                </>
              ) : null}
            </div>
          </article>

          <Modal
            open={editOpen}
            onClose={() => { if (!editBusy) setEditOpen(false); }}
            title="编辑公告"
            subtitle="修改后将更新公告内容与展示设置"
            width={580}
            footer={
              <>
                <Btn variant="quiet" disabled={editBusy} onClick={() => setEditOpen(false)}>取消</Btn>
                <Btn variant="primary" disabled={editBusy} onClick={() => void saveEdit()}>
                  {editBusy ? '保存中…' : '保存修改'}
                </Btn>
              </>
            }
          >
            <Field label="公告标题" required>
              <Input value={editForm.title} onChange={(event) => setEditForm((prev) => ({ ...prev, title: event.target.value }))} />
            </Field>
            <div className="profile-edit">
              <Field label="发布范围">
                <Select value={editForm.scope} onChange={(event) => setEditForm((prev) => ({ ...prev, scope: event.target.value }))}>
                  <option>全员</option>
                  {data.departments.map((dept) => <option key={dept.id}>{dept.name}</option>)}
                </Select>
              </Field>
              <Field label="分类">
                <Select value={editForm.category} onChange={(event) => setEditForm((prev) => ({ ...prev, category: event.target.value }))}>
                  <option>公司通知</option>
                  <option>制度发布</option>
                  <option>产品动态</option>
                  <option>行政通知</option>
                  <option>全球网络</option>
                </Select>
              </Field>
            </div>
            <Field label="正文" required>
              <Textarea rows={8} value={editForm.content} onChange={(event) => setEditForm((prev) => ({ ...prev, content: event.target.value }))} />
            </Field>
            <div className="toggle-row" style={{ borderBottom: 0 }}>
              <div className="toggle-copy">
                <strong>置顶公告</strong>
                <span>置顶后显示在公告列表与工作台顶部</span>
              </div>
              <button
                type="button"
                className={`switch${editForm.pinned ? ' on' : ''}`}
                onClick={() => setEditForm((prev) => ({ ...prev, pinned: !prev.pinned }))}
                aria-label="置顶公告"
              >
                <i />
              </button>
            </div>
            <div className="toggle-row" style={{ borderBottom: 0 }}>
              <div className="toggle-copy">
                <strong>进入时弹出</strong>
                <span>成员进入 App 或网页时自动展示公告内容</span>
              </div>
              <button
                type="button"
                className={`switch${editForm.showOnEntry ? ' on' : ''}`}
                onClick={() => setEditForm((prev) => ({ ...prev, showOnEntry: !prev.showOnEntry }))}
                aria-label="进入时弹出"
              >
                <i />
              </button>
            </div>
          </Modal>

          <aside className="announce-side">
            <div className="card">
              <span className="eyebrow">READ STATS</span>
              <div style={{ display: 'grid', gap: 4, marginTop: 10 }}>
                <div className="between">
                  <span style={{ fontSize: 13 }}>已读</span>
                  <strong style={{ fontSize: 26, fontWeight: 900 }}>{read}</strong>
                </div>
                <div className="read-progress"><i style={{ width: `${Math.min(100, (read / total) * 100)}%` }} /></div>
                <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                  覆盖率 {Math.round((read / total) * 100)}% · 共 {total} 人
                </span>
              </div>
            </div>
            <div className="card">
              <span className="eyebrow">UNREAD / 未读成员</span>
              <div style={{ marginTop: 8, maxHeight: 320, overflow: 'auto' }}>
                {data.users
                  .filter((u) => u.role !== 'bot' && !detail.readBy.includes(u.id))
                  .map((user) => (
                    <div key={user.id} className="member-row">
                      <Avatar name={user.name} id={user.id} size={26} />
                      <div className="grow">
                        <strong>{user.name}</strong>
                        <span>{user.title}</span>
                      </div>
                    </div>
                  ))}
              </div>
            </div>
          </aside>
        </div>
      </div>
    );
  }

  return (
    <div className="page">
      <PageHead
        index="08 / ANNOUNCEMENT"
        title="公告系统"
        desc="企业与部门公告统一发布，支持定时、置顶、附件与已读统计。未读成员可通过 DING 一键催读。"
        actions={
          <>
            <Tag tone="acid">{data.announcements.filter((a) => !a.readBy.includes(me.id)).length} 条未读</Tag>
            <Btn variant="primary" size="sm" icon={<Plus size={14} />} onClick={() => setCreateOpen(true)}>发布公告</Btn>
          </>
        }
      />

      <div className="row" style={{ gap: 10, marginBottom: 16 }}>
        <div className="conv-search" style={{ width: 300 }}>
          <Search size={13} />
          <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索公告标题或内容" />
        </div>
        <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{list.length} 条公告</span>
      </div>

      {list.length === 0 ? <Empty title="没有找到公告" desc="试试其他关键词" /> : null}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(340px, 1fr))', gap: 12 }}>
        {list.map((item) => {
          const author = data.users.find((u) => u.id === item.authorId);
          const read = item.readBy.length;
          const unread = !item.readBy.includes(me.id);
          return (
            <article key={item.id} className="announce-card" onClick={() => navigate(`/announcements/${item.id}`)} style={{ cursor: 'pointer' }}>
              <div className="row" style={{ gap: 6 }}>
                {item.pinned ? <Tag tone="acid">置顶</Tag> : null}
                <Tag>{item.category}</Tag>
                <Tag>{item.scope}</Tag>
                {unread ? <Tag tone="danger">未读</Tag> : null}
              </div>
              <h3>{item.title}</h3>
              <p>{item.content}</p>
              <div className="read-progress"><i style={{ width: `${Math.min(100, (read / total) * 100)}%` }} /></div>
              <div className="announce-meta">
                <Avatar name={author?.name || '未知'} id={item.authorId} size={20} />
                <span>{author?.name}</span>
                <span>{relativeTime(item.createdAt)}</span>
                <span>已读 {read}/{total}</span>
              </div>
            </article>
          );
        })}
      </div>

      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="发布公告"
        subtitle="发布后将向可见范围内的成员推送通知"
        width={580}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setCreateOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={publish}>发布</Btn>
          </>
        }
      >
        <Field label="公告标题" required>
          <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="关于……的通知" />
        </Field>
        <div className="profile-edit">
          <Field label="发布范围">
            <Select value={form.scope} onChange={(event) => setForm((prev) => ({ ...prev, scope: event.target.value }))}>
              <option>全员</option>
              {(data?.departments || []).map((dept) => (
                <option key={dept.id}>{dept.name}</option>
              ))}
            </Select>
          </Field>
          <Field label="分类">
            <Select value={form.category} onChange={(event) => setForm((prev) => ({ ...prev, category: event.target.value }))}>
              <option>公司通知</option>
              <option>制度发布</option>
              <option>产品动态</option>
              <option>行政通知</option>
              <option>全球网络</option>
            </Select>
          </Field>
        </div>
        <Field label="正文" required>
          <Textarea rows={6} value={form.content} onChange={(event) => setForm((prev) => ({ ...prev, content: event.target.value }))} placeholder="填写公告正文…" />
        </Field>
        <div className="toggle-row" style={{ borderBottom: 0 }}>
          <div className="toggle-copy">
            <strong>置顶公告</strong>
            <span>置顶后显示在公告列表与工作台顶部</span>
          </div>
          <button
            className={`switch${form.pinned ? ' on' : ''}`}
            onClick={() => setForm((prev) => ({ ...prev, pinned: !prev.pinned }))}
            aria-label="置顶公告"
          >
            <i />
          </button>
        </div>
        <div className="toggle-row" style={{ borderBottom: 0 }}>
          <div className="toggle-copy">
            <strong>进入时弹出</strong>
            <span>成员进入 App 或网页时自动展示公告内容</span>
          </div>
          <button
            className={`switch${form.showOnEntry ? ' on' : ''}`}
            onClick={() => setForm((prev) => ({ ...prev, showOnEntry: !prev.showOnEntry }))}
            aria-label="进入时弹出"
          >
            <i />
          </button>
        </div>
        {form.showOnEntry ? (
          <div className="toggle-row" style={{ borderBottom: 0 }}>
            <div className="toggle-copy">
              <strong>仅展示一次</strong>
              <span>关闭后每次进入都会展示，直到成员手动关闭</span>
            </div>
            <button
              className={`switch${form.showOnce ? ' on' : ''}`}
              onClick={() => setForm((prev) => ({ ...prev, showOnce: !prev.showOnce }))}
              aria-label="仅展示一次"
            >
              <i />
            </button>
          </div>
        ) : null}
      </Modal>
    </div>
  );
}
