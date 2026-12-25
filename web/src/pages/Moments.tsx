import { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Aperture, Heart, ImagePlus, MessageCircle, Pencil, Search, Send, Share2, Trash2, X } from 'lucide-react';
import { useApp } from '../store';
import { api, withFileToken } from '../api';
import type { Moment } from '../types';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tabs, Tag, Textarea } from '../components/UI';
import { ImageViewer } from '../components/ImageViewer';
import { relativeTime } from '../utils';

export default function Moments() {
  const { data, me, refresh, toast, confirm } = useApp();

  const navigate = useNavigate();
  const [tab, setTab] = useState<'all' | 'dept' | 'mine'>('all');
  const [mobileTab, setMobileTab] = useState<'feed' | 'side'>('feed');
  const [query, setQuery] = useState('');
  const [composerOpen, setComposerOpen] = useState(false);
  const [content, setContent] = useState('');
  const [visibility, setVisibility] = useState((me?.settings?.momentsScope ?? true) ? '全员可见' : '仅自己');
  const [images, setImages] = useState<string[]>([]);
  const [comments, setComments] = useState<Record<string, string>>({});
  const [openComments, setOpenComments] = useState<Record<string, boolean>>({});
  const [uploading, setUploading] = useState(false);
  const [coverUploading, setCoverUploading] = useState(false);
  const [editMoment, setEditMoment] = useState<Moment | null>(null);
  const [editContent, setEditContent] = useState('');
  const [editVisibility, setEditVisibility] = useState('全员可见');
  const [editBusy, setEditBusy] = useState(false);
  const [viewer, setViewer] = useState<{ images: { src: string; alt?: string }[]; index: number } | null>(null);
  const imageRef = useRef<HTMLInputElement>(null);
  const coverRef = useRef<HTMLInputElement>(null);

  if (!data || !me) return null;

  const deptName = data.departments.find((d) => d.id === me.deptId)?.name || '';
  const deptMemberIds = new Set(
    data.users.filter((u) => u.deptId === me.deptId).map((u) => u.id)
  );

  const feed = (() => {
    const list = [...data.moments].sort(
      (a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()
    );
    const filtered =
      tab === 'mine'
        ? list.filter((m) => m.authorId === me.id)
        : tab === 'dept'
          ? list.filter((m) => m.visibility === deptName || deptMemberIds.has(m.authorId))
          : list;
    if (!query.trim()) return filtered;
    const keyword = query.trim().toLowerCase();
    return filtered.filter((moment) => {
      const author = data.users.find((user) => user.id === moment.authorId);
      return (
        moment.content.toLowerCase().includes(keyword) ||
        (author?.name || '').toLowerCase().includes(keyword)
      );
    });
  })();

  const openEditMoment = (moment: Moment) => {
    setEditMoment(moment);
    setEditContent(moment.content || '');
    setEditVisibility(moment.visibility || '全员可见');
  };

  const saveEditMoment = async () => {
    if (!editMoment || editBusy) return;
    setEditBusy(true);
    try {
      await api.patch(`/api/moments/${editMoment.id}`, { content: editContent, visibility: editVisibility });
      setEditMoment(null);
      await refresh();
      toast('动态已更新', undefined, 'success');
    } catch (error: any) {
      toast('编辑失败', error.message, 'danger');
    } finally {
      setEditBusy(false);
    }
  };

  const shareMoment = async (moment: Moment) => {
    const author = data.users.find((user) => user.id === moment.authorId)?.name || '同事';
    const text = `${author}的朋友圈：${(moment.content || '[图片动态]').slice(0, 80)}`;
    const link = `${location.origin}/moments`;
    if (navigator.share) {
      try {
        await navigator.share({ title: 'WEPO 朋友圈', text, url: link });
        return;
      } catch {
        /* 用户取消分享时回退复制 */
      }
    }
    try {
      await navigator.clipboard.writeText(`${text} ${link}`);
      toast('动态链接已复制', '可粘贴发送给同事', 'success');
    } catch {
      window.prompt('复制动态链接', `${text} ${link}`);
    }
  };

  const like = async (moment: Moment) => {
    try {
      await api.post(`/api/moments/${moment.id}/like`);
      await refresh();
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const comment = async (moment: Moment) => {
    const text = (comments[moment.id] || '').trim();
    if (!text) return;
    try {
      await api.post(`/api/moments/${moment.id}/comments`, { content: text });
      setComments((prev) => ({ ...prev, [moment.id]: '' }));
      await refresh();
    } catch (error: any) {
      toast('评论失败', error.message, 'danger');
    }
  };

  const pickImages = async (files: FileList | null) => {
    if (!files || files.length === 0) return;
    setUploading(true);
    try {
      const next: string[] = [];
      for (const file of Array.from(files).slice(0, 4)) {
        if (file.size > 12 * 1024 * 1024) {
          toast('图片过大', `${file.name} 超过 12MB`, 'danger');
          continue;
        }
        const dataUrl = await new Promise<string>((resolve, reject) => {
          const reader = new FileReader();
          reader.onload = () => resolve(String(reader.result));
          reader.onerror = reject;
          reader.readAsDataURL(file);
        });
        const { item } = await api.post<{ item: any }>('/api/drive/upload', {
          name: file.name,
          dataUrl,
          parentId: null,
          size: file.size,
          source: 'message',
          visibility: 'conversation'
        });
        if (item.id) next.push(`/api/files/${item.id}`);
      }
      setImages((prev) => [...prev, ...next].slice(0, 4));
    } catch (error: any) {
      toast('上传失败', error.message, 'danger');
    } finally {
      setUploading(false);
    }
  };

  const updateCover = async (file: File | null) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      toast('格式不支持', '请选择图片文件作为封面', 'danger');
      return;
    }
    if (file.size > 12 * 1024 * 1024) {
      toast('图片过大', '封面图不能超过 12MB', 'danger');
      return;
    }
    setCoverUploading(true);
    try {
      const raw = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = reject;
        reader.readAsDataURL(file);
      });
      const compressed = await new Promise<string>((resolve) => {
        const image = new Image();
        image.onload = () => {
          const maxWidth = 1600;
          const maxHeight = 900;
          const ratio = Math.min(1, maxWidth / image.width, maxHeight / image.height);
          const canvas = document.createElement('canvas');
          canvas.width = Math.max(1, Math.round(image.width * ratio));
          canvas.height = Math.max(1, Math.round(image.height * ratio));
          const context = canvas.getContext('2d');
          if (!context) {
            resolve(raw);
            return;
          }
          context.drawImage(image, 0, 0, canvas.width, canvas.height);
          resolve(canvas.toDataURL('image/jpeg', 0.82));
        };
        image.onerror = () => resolve(raw);
        image.src = raw;
      });
      await api.patch('/api/me', { coverUrl: compressed });
      await refresh();
      toast('封面已更新', '朋友圈封面已保存，可随时更换或移除', 'success');
    } catch (error: any) {
      toast('设置封面失败', error.message, 'danger');
    } finally {
      setCoverUploading(false);
      if (coverRef.current) coverRef.current.value = '';
    }
  };

  const removeCover = () => {
    confirm({
      title: '移除朋友圈封面？',
      message: '移除后恢复默认背景，可重新选择图片上传。',
      confirmText: '移除封面',
      danger: true,
      onConfirm: async () => {
        try {
          await api.patch('/api/me', { coverUrl: '' });
          await refresh();
          toast('封面已移除', undefined, 'success');
        } catch (error: any) {
          toast('移除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const removeMoment = (moment: Moment) => {
    confirm({
      title: '删除这条动态？',
      message: '动态、图片和全部评论将一并移除，删除后无法恢复。',
      confirmText: '确认删除动态',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/moments/${moment.id}`);
          await refresh();
          toast('动态已删除', undefined, 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const removeComment = (moment: Moment, commentId: string) => {
    confirm({
      title: '删除这条评论？',
      message: '评论删除后无法恢复。',
      confirmText: '删除评论',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/moments/${moment.id}/comments/${commentId}`);
          await refresh();
          toast('评论已删除', undefined, 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const publish = async () => {
    if (!content.trim() && images.length === 0) {
      toast('内容不能为空', '写点什么或上传一张图片', 'danger');
      return;
    }
    try {
      await api.post('/api/moments', { content, images, visibility });
      setComposerOpen(false);
      setContent('');
      setImages([]);
      await refresh();
      toast('已发布', '动态已同步给可见范围内的成员', 'success');
    } catch (error: any) {
      toast('发布失败', error.message, 'danger');
    }
  };

  const myPosts = data.moments.filter((m) => m.authorId === me.id);
  const likesReceived = myPosts.reduce((sum, m) => sum + m.likes.length, 0);

  return (
    <div className={`page moments-tab-${mobileTab}`}>
      <PageHead
        index="04 / MOMENTS"
        title="企业朋友圈"
        desc="只对组织内部可见的动态流。支持按部门、指定成员设置可见范围，内容进入审核与敏感词过滤。"
        actions={<Btn variant="primary" size="sm" icon={<Aperture size={14} />} onClick={() => setComposerOpen(true)}>发布动态</Btn>}
      />

      <section
        className="moments-cover"
        style={me.coverUrl ? { backgroundImage: `url("${withFileToken(me.coverUrl)}")` } : undefined}
      >
        <div className="moments-cover-inner">
          <button
            type="button"
            className="avatar-link"
            aria-label="查看我的主页"
            onClick={() => navigate(`/contacts?u=${me.id}`)}
          >
            <Avatar name={me.name} id={me.id} size={64} online />
          </button>
          <div className="moments-cover-copy">
            <strong>{me.name}</strong>
            <span>{me.title} · {deptName}</span>
          </div>
          <div className="moments-cover-actions">
            <Btn
              size="sm"
              icon={<ImagePlus size={13} />}
              onClick={() => coverRef.current?.click()}
              disabled={coverUploading}
            >
              {coverUploading ? '上传中…' : me.coverUrl ? '更换封面' : '设置封面'}
            </Btn>
            {me.coverUrl ? (
              <Btn size="sm" variant="quiet" onClick={removeCover}>移除封面</Btn>
            ) : null}
          </div>
        </div>
      </section>
      <input
        ref={coverRef}
        id="cover-upload"
        type="file"
        accept="image/*"
        hidden
        onChange={(event) => updateCover(event.target.files?.[0] || null)}
      />

      <div className="page-tabs">
        <Tabs
          items={[
            { key: 'feed', label: '动态' },
            { key: 'side', label: '我的与发布' }
          ]}
          value={mobileTab}
          onChange={(key) => setMobileTab(key as 'feed' | 'side')}
        />
      </div>

      <div className="moments-layout">
        <div className="moments-feed">
          <div className="between" style={{ marginBottom: 12 }}>
            <div className="conv-search" style={{ width: 280 }}>
              <Search size={13} />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="搜索动态内容或发布人"
              />
            </div>
            <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
              {feed.length} POSTS
            </span>
          </div>
          <Tabs
            items={[
              { key: 'all', label: '全部' },
              { key: 'dept', label: '本部门' },
              { key: 'mine', label: '我的' }
            ]}
            value={tab}
            onChange={setTab}
            counts={{ mine: myPosts.length }}
          />

          <div style={{ display: 'grid', gap: 14, marginTop: 16 }}>
            {feed.length === 0 ? <Empty title="还没有动态" desc="发布第一条，让同事看到你的进展" /> : null}
            {feed.map((moment) => {
              const author = data.users.find((u) => u.id === moment.authorId);
              const liked = moment.likes.includes(me.id);
              return (
                <article key={moment.id} className="moment-card">
                  <div className="moment-head">
                    <button
                      type="button"
                      className="avatar-link"
                      aria-label={`查看${author?.name || '成员'}主页`}
                      onClick={() => navigate(`/contacts?u=${moment.authorId}`)}
                    >
                      <Avatar name={author?.name || '未知'} id={moment.authorId} size={40} online={author?.online} />
                    </button>
                    <div className="grow">
                      <strong>{author?.name || '未知'}</strong>
                      <span>{author?.title} · {relativeTime(moment.createdAt)}</span>
                    </div>
                    <Tag>{moment.visibility}</Tag>
                    {moment.authorId === me.id ? (
                      <button className="icon-btn" aria-label="编辑动态" onClick={() => openEditMoment(moment)}>
                        <Pencil size={13} />
                      </button>
                    ) : null}
                    {moment.authorId === me.id || me.role === 'admin' ? (
                      <button className="icon-btn" aria-label="删除动态" onClick={() => removeMoment(moment)}>
                        <Trash2 size={13} />
                      </button>
                    ) : null}
                  </div>

                  {moment.content ? <p className="moment-text">{moment.content}</p> : null}

                  {moment.images.length > 0 ? (
                    <div className={`moment-images${moment.images.length > 1 ? ' multi' : ''}`}>
                      {moment.images.map((src, index) => (
                        <img
                          key={index}
                          src={withFileToken(src)}
                          alt={`动态图片 ${index + 1}`}
                          loading="lazy"
                          onClick={() =>
                            setViewer({
                              images: moment.images.map((item, itemIndex) => ({
                                src: item,
                                alt: `动态图片 ${itemIndex + 1}`
                              })),
                              index
                            })
                          }
                        />
                      ))}
                    </div>
                  ) : null}

                  <div className="moment-actions">
                    <button className={liked ? 'liked' : ''} onClick={() => like(moment)}>
                      <Heart size={13} /> {moment.likes.length > 0 ? moment.likes.length : '赞'}
                    </button>
                    <button
                      onClick={() =>
                        setOpenComments((prev) => ({ ...prev, [moment.id]: !prev[moment.id] }))
                      }
                    >
                      <MessageCircle size={13} /> {moment.comments.length > 0 ? moment.comments.length : '评论'}
                    </button>
                    <button onClick={() => void shareMoment(moment)}>
                      <Share2 size={13} /> 分享
                    </button>
                    <span className="grow" />
                    <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
                      {moment.likes.slice(0, 4).map((uid) => data.users.find((u) => u.id === uid)?.name).filter(Boolean).join('、')}
                      {moment.likes.length > 4 ? ` 等 ${moment.likes.length} 人` : ''}
                    </span>
                  </div>

                  {moment.comments.length > 0 ? (
                    <div className="comment-list">
                      {moment.comments.map((item) => (
                        <div key={item.id} className="comment">
                          <b>{data.users.find((u) => u.id === item.userId)?.name}</b>
                          {item.content}
                          <button
                            type="button"
                            className="comment-reply"
                            onClick={() => {
                              const name = data.users.find((u) => u.id === item.userId)?.name || '';
                              setOpenComments((prev) => ({ ...prev, [moment.id]: true }));
                              setComments((prev) => ({ ...prev, [moment.id]: `@${name} ` }));
                            }}
                          >
                            回复
                          </button>
                          {item.userId === me.id || moment.authorId === me.id || me.role === 'admin' ? (
                            <button className="icon-btn comment-delete" aria-label="删除评论" onClick={() => removeComment(moment, item.id)}>
                              <X size={10} />
                            </button>
                          ) : null}
                        </div>
                      ))}
                    </div>
                  ) : null}

                  {openComments[moment.id] ? (
                    <div className="comment-form">
                      <input
                        value={comments[moment.id] || ''}
                        onChange={(event) => setComments((prev) => ({ ...prev, [moment.id]: event.target.value }))}
                        onKeyDown={(event) => {
                          if (event.key === 'Enter') comment(moment);
                        }}
                        placeholder="写评论…"
                        autoFocus
                      />
                      <Btn size="sm" icon={<Send size={12} />} onClick={() => comment(moment)}>发送</Btn>
                    </div>
                  ) : null}
                </article>
              );
            })}
          </div>
        </div>

        <aside className="moments-side">
          <div className="side-profile">
            <div className="side-profile-head">
              <button
                type="button"
                className="avatar-link"
                aria-label="查看我的主页"
                onClick={() => navigate(`/contacts?u=${me.id}`)}
              >
                <Avatar name={me.name} id={me.id} size={44} online />
              </button>
              <div>
                <strong>{me.name}</strong>
                <span>{me.title}</span>
              </div>
            </div>
            <div className="side-stat"><span>我的动态</span><b>{myPosts.length}</b></div>
            <div className="side-stat"><span>获得点赞</span><b>{likesReceived}</b></div>
            <div className="side-stat"><span>可见范围</span><b>组织内</b></div>
            <div className="side-stat"><span>内容审核</span><b>已开启</b></div>
          </div>

          <div className="publish-card">
            <span className="mono" style={{ fontSize: 11, letterSpacing: '0.16em' }}>NEW POST</span>
            <strong style={{ fontSize: 20, fontWeight: 900, letterSpacing: '-0.02em' }}>记录今天的工作</strong>
            <p>一条动态，可能比一封邮件更快对齐上下文。</p>
            <button className="btn btn-primary btn-sm" onClick={() => setComposerOpen(true)}>开始编辑</button>
          </div>

          <div className="card">
            <span className="eyebrow">VISIBILITY</span>
            <p style={{ fontSize: 13, color: 'var(--muted)', marginTop: 6, lineHeight: 1.7 }}>
              可见范围支持全员、本部门与仅自己；内容仅在组织内可见。
            </p>
          </div>
        </aside>
      </div>

      <Modal
        open={composerOpen}
        onClose={() => setComposerOpen(false)}
        title="发布动态"
        subtitle="内容仅组织内可见，发布前会经过敏感词检查"
        width={560}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setComposerOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={publish} disabled={uploading}>
              {uploading ? '上传中…' : '发布'}
            </Btn>
          </>
        }
      >
        <div className="row" style={{ gap: 10 }}>
          <Avatar name={me.name} id={me.id} size={38} />
          <div>
            <strong style={{ fontSize: 14 }}>{me.name}</strong>
            <div className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{me.title}</div>
          </div>
        </div>
        <Textarea
          value={content}
          onChange={(event) => setContent(event.target.value)}
          placeholder="分享进展、想法或一张现场照片…"
          rows={6}
          maxLength={1000}
        />
        <Field label="可见范围">
          <Select value={visibility} onChange={(event) => setVisibility(event.target.value)}>
            <option>全员可见</option>
            <option>{deptName}</option>
            <option>仅自己</option>
          </Select>
        </Field>
        <div className="moment-composer-preview">
          {images.map((src, index) => (
            <div key={index} style={{ position: 'relative' }}>
              <img src={withFileToken(src)} alt={`预览 ${index + 1}`} />
              <button
                className="icon-btn"
                style={{ position: 'absolute', top: -8, right: -8, background: 'var(--ink)', color: 'var(--paper)', width: 20, height: 20 }}
                onClick={() => setImages((prev) => prev.filter((_, i) => i !== index))}
              >
                <X size={11} />
              </button>
            </div>
          ))}
          <button className="upload-mini" onClick={() => imageRef.current?.click()} type="button">
            <ImagePlus size={14} /> 添加图片
          </button>
        </div>
        <input
          ref={imageRef}
          type="file"
          accept="image/*"
          multiple
          hidden
          onChange={(event) => pickImages(event.target.files)}
        />
        <p className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
          图片会存入企业云盘 / 朋友圈附件，单张不超过 12MB，最多 4 张。
        </p>
      </Modal>

      <Modal
        open={Boolean(editMoment)}
        onClose={() => { if (!editBusy) setEditMoment(null); }}
        title="编辑动态"
        subtitle="修改后将立即更新到朋友圈"
        width={540}
        footer={
          <>
            <Btn variant="quiet" disabled={editBusy} onClick={() => setEditMoment(null)}>取消</Btn>
            <Btn variant="primary" disabled={editBusy} onClick={() => void saveEditMoment()}>
              {editBusy ? '保存中…' : '保存修改'}
            </Btn>
          </>
        }
      >
        <Textarea rows={6} maxLength={1000} value={editContent} onChange={(event) => setEditContent(event.target.value)} placeholder="编辑动态内容…" />
        <Field label="可见范围">
          <Select value={editVisibility} onChange={(event) => setEditVisibility(event.target.value)}>
            <option>全员可见</option>
            <option>{deptName}</option>
            <option>仅自己</option>
          </Select>
        </Field>
      </Modal>

      {viewer ? (
        <ImageViewer images={viewer.images} index={viewer.index} onClose={() => setViewer(null)} />
      ) : null}
    </div>
  );
}
