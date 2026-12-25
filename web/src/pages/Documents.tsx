import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { Archive, Check, Download, FilePlus2, Paperclip, PenLine, Printer, RotateCcw, Search, Stamp, X } from 'lucide-react';
import { useApp } from '../store';
import { api, withFileToken } from '../api';
import { uploadFile } from '../upload';
import ViewTracker from '../components/ViewTracker';
import type { DocumentAttachment, DocumentItem } from '../types';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tag, Textarea } from '../components/UI';
import { formatDateTime, formatSize, relativeTime } from '../utils';

const normalizeAttachments = (list: unknown): DocumentAttachment[] => {
  if (!Array.isArray(list)) return [];
  return list.map((item) => {
    if (typeof item === 'string') return { name: item };
    const record = item as Record<string, unknown>;
    return {
      name: String(record.name || '附件'),
      url: record.url ? String(record.url) : undefined,
      fileId: record.fileId ? String(record.fileId) : undefined,
      size: Number(record.size) || undefined,
      ext: record.ext ? String(record.ext) : undefined
    };
  });
};

const STATUS_TONE: Record<string, 'acid' | 'ok' | 'danger' | 'neutral'> = {
  拟稿: 'neutral',
  核稿: 'acid',
  会签中: 'acid',
  待签发: 'acid',
  待归档: 'acid',
  流转中: 'acid',
  办理中: 'acid',
  已签发: 'ok',
  已归档: 'ok',
  已退回: 'danger'
};

export default function Documents() {
  const { data, me, refresh, toast, confirm } = useApp();
  const { id } = useParams();
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'todo' | 'archived'>('all');
  const [comment, setComment] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [signatureOpen, setSignatureOpen] = useState(false);
  const [hasInk, setHasInk] = useState(false);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const attachmentRef = useRef<HTMLInputElement>(null);
  const [form, setForm] = useState({ title: '', type: '发文', secrecy: '内部', content: '' });
  const [formAttachments, setFormAttachments] = useState<DocumentAttachment[]>([]);
  const [uploadingAttachment, setUploadingAttachment] = useState(false);
  const [resubmitOpen, setResubmitOpen] = useState(false);
  const [resubmitBusy, setResubmitBusy] = useState(false);
  const [resubmitForm, setResubmitForm] = useState({ title: '', content: '', attachments: [] as DocumentAttachment[] });
  const resubmitAttachmentRef = useRef<HTMLInputElement>(null);

  const uploadAttachments = async (files: FileList | File[], target: 'create' | 'resubmit') => {
    if (uploadingAttachment) return;
    setUploadingAttachment(true);
    try {
      const uploaded: DocumentAttachment[] = [];
      for (const file of Array.from(files)) {
        const item = await uploadFile(file, { source: 'drive', visibility: 'private' });
        uploaded.push({
          name: item.name || file.name,
          fileId: item.id,
          url: `/api/files/${item.id}`,
          size: item.size || file.size,
          ext: item.ext || file.name.split('.').pop()
        });
      }
      if (target === 'create') setFormAttachments((prev) => [...prev, ...uploaded]);
      else setResubmitForm((prev) => ({ ...prev, attachments: [...prev.attachments, ...uploaded] }));
      toast('附件已上传', `${uploaded.length} 个文件`, 'success');
    } catch (error: any) {
      toast('附件上传失败', error.message, 'danger');
    } finally {
      setUploadingAttachment(false);
    }
  };

  const openResubmit = (doc: DocumentItem) => {
    setResubmitForm({
      title: doc.title,
      content: doc.content || '',
      attachments: normalizeAttachments(doc.attachments)
    });
    setResubmitOpen(true);
  };

  const resubmitDoc = async () => {
    if (!selected || resubmitBusy) return;
    if (!resubmitForm.title.trim()) {
      toast('请填写公文标题', undefined, 'danger');
      return;
    }
    setResubmitBusy(true);
    try {
      await api.post(`/api/documents/${selected.id}/resubmit`, {
        title: resubmitForm.title.trim(),
        content: resubmitForm.content,
        attachments: resubmitForm.attachments
      });
      setResubmitOpen(false);
      await refresh();
      toast('公文已重新提交', '流程已重新开始', 'success');
    } catch (error: any) {
      toast('重新提交失败', error.message, 'danger');
    } finally {
      setResubmitBusy(false);
    }
  };

  if (!data || !me) return null;

  const isTodo = (doc: DocumentItem) => {
    const step = doc.steps.find((s) => s.status === 'current' || s.status === 'waiting');
    return Boolean(step && (step.userId === me.id || me.role === 'admin'));
  };

  const filtered = data.documents.filter((doc) => {
    if (filter === 'todo' && !isTodo(doc)) return false;
    if (filter === 'archived' && doc.status !== '已归档' && doc.status !== '已签发') return false;
    if (query.trim() && !doc.title.includes(query) && !doc.docNo.includes(query)) return false;
    return true;
  });

  const selected = data.documents.find((doc) => doc.id === id) || filtered[0] || null;
  const currentStep = selected?.steps.find((s) => s.status === 'current' || s.status === 'waiting');
  const canAct = Boolean(selected && currentStep && (currentStep.userId === me.id || me.role === 'admin') && selected.status !== '已归档');

  const act = async (action: 'approve' | 'reject', signature?: string) => {
    if (!selected) return;
    try {
      await api.post(`/api/documents/${selected.id}/action`, { action, comment, signature });
      setComment('');
      setSignatureOpen(false);
      await refresh();
      toast(action === 'approve' ? '已流转至下一节点' : '公文已退回', selected.title, action === 'approve' ? 'success' : 'danger');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const create = async () => {
    if (!form.title.trim()) {
      toast('请填写公文标题', undefined, 'danger');
      return;
    }
    try {
      const result = await api.post<{ document: DocumentItem }>('/api/documents', { ...form, attachments: formAttachments });
      setCreateOpen(false);
      setForm({ title: '', type: '发文', secrecy: '内部', content: '' });
      setFormAttachments([]);
      await refresh();
      navigate(`/documents/${result.document.id}`);
      toast('公文已创建', '已进入拟稿节点', 'success');
    } catch (error: any) {
      toast('创建失败', error.message, 'danger');
    }
  };

  const actionLabel = currentStep?.name === '签发' ? '签发'
    : currentStep?.name === '归档' ? '归档'
      : currentStep?.name === '核稿' ? '通过核稿'
        : currentStep?.name === '拟办' ? '完成拟办'
          : currentStep?.name === '批办' ? '完成批办'
            : currentStep?.name === '承办' ? '承办完成'
              : currentStep?.name === '登记' ? '登记完成'
                : '同意会签';

  useEffect(() => {
    if (!signatureOpen) return;
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.lineWidth = 2.5;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#0d0d0d';
    setHasInk(false);
    let drawing = false;
    const point = (event: PointerEvent) => {
      const rect = canvas.getBoundingClientRect();
      return {
        x: ((event.clientX - rect.left) * canvas.width) / rect.width,
        y: ((event.clientY - rect.top) * canvas.height) / rect.height
      };
    };
    const down = (event: PointerEvent) => {
      drawing = true;
      const position = point(event);
      ctx.beginPath();
      ctx.moveTo(position.x, position.y);
      canvas.setPointerCapture(event.pointerId);
      setHasInk(true);
    };
    const move = (event: PointerEvent) => {
      if (!drawing) return;
      const position = point(event);
      ctx.lineTo(position.x, position.y);
      ctx.stroke();
    };
    const up = () => {
      drawing = false;
    };
    canvas.addEventListener('pointerdown', down);
    canvas.addEventListener('pointermove', move);
    canvas.addEventListener('pointerup', up);
    canvas.addEventListener('pointerleave', up);
    return () => {
      canvas.removeEventListener('pointerdown', down);
      canvas.removeEventListener('pointermove', move);
      canvas.removeEventListener('pointerup', up);
      canvas.removeEventListener('pointerleave', up);
    };
  }, [signatureOpen]);

  return (
    <div className="page">
      <ViewTracker type="document" id={selected?.id} />
      <PageHead
        index="07 / DOCUMENT"
        title="公文流转"
        desc="发文、收文与签报分流程流转：拟稿/登记、核稿/拟办、会签/批办、签发/承办、归档。支持密级、退回重提与完整流转记录。"
        actions={
          <>
            <Tag tone="acid">{data.documents.filter((d) => d.status !== '已归档').length} 件在办</Tag>
            <Btn variant="primary" size="sm" icon={<FilePlus2 size={14} />} onClick={() => setCreateOpen(true)}>新建公文</Btn>
          </>
        }
      />

      <div className="split-layout">
        <aside className="list-pane">
          <div className="list-pane-head">
            <div className="conv-filters">
              {[
                ['all', '全部'],
                ['todo', '待我处理'],
                ['archived', '已签发']
              ].map(([key, label]) => (
                <button
                  key={key}
                  className={`filter-btn${filter === key ? ' active' : ''}`}
                  onClick={() => setFilter(key as typeof filter)}
                >
                  {label}
                </button>
              ))}
            </div>
            <div className="conv-search">
              <Search size={13} />
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索标题或文号" />
            </div>
          </div>
          <div className="list-scroll">
            {filtered.length === 0 ? <Empty title="暂无公文" desc="换个筛选条件试试" /> : null}
            {filtered.map((doc) => (
              <button
                key={doc.id}
                className={`approval-item${selected?.id === doc.id ? ' active' : ''}`}
                onClick={() => navigate(`/documents/${doc.id}`)}
              >
                <strong>
                  <span className="nowrap">{doc.title}</span>
                  <Tag tone={STATUS_TONE[doc.status] || 'neutral'}>{doc.status}</Tag>
                </strong>
                <p>{doc.docNo}</p>
                <div className="meta">
                  <span>{doc.type}</span>
                  <span>{doc.secrecy}</span>
                  <span>{relativeTime(doc.createdAt)}</span>
                </div>
              </button>
            ))}
          </div>
        </aside>

        <section className="detail-pane">
          {!selected ? (
            <Empty title="选择一份公文" desc="查看正文、流程节点与签发记录" />
          ) : (
            <>
              <div className="doc-toolbar">
                <div>
                  <span className="eyebrow">OFFICIAL DOCUMENT</span>
                  <h2 style={{ fontSize: 22, fontWeight: 900, marginTop: 4 }}>{selected.docNo}</h2>
                </div>
                <div className="row" style={{ gap: 6 }}>
                  <Tag tone={STATUS_TONE[selected.status] || 'neutral'}>{selected.status}</Tag>
                  <Tag>{selected.secrecy}</Tag>
                  <Btn size="sm" variant="quiet" icon={<Printer size={13} />} onClick={() => window.print()}>打印</Btn>
                </div>
              </div>

              <div className="doc-sheet">
                <div className="doc-secret">
                  <span>{selected.secrecy === '秘密' ? '秘密 ★ 一年' : selected.secrecy === '内部' ? '内部文件' : '公开文件'}</span>
                  <span>WEPO / {selected.type}</span>
                </div>
                <h1>{selected.title}</h1>
                <div className="doc-no">{selected.docNo}</div>
                <div className="doc-body">{selected.content}</div>
                <div className="doc-sign">
                  <div>
                    <div>{data.tenant.name}</div>
                    <div>{formatDateTime(selected.createdAt).slice(0, 11)}</div>
                    <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 8 }}>
                      {selected.signature ? (
                        <img className="doc-signature" src={selected.signature} alt="签发签名" />
                      ) : ['已签发', '已归档'].includes(selected.status) ? (
                        <div className="seal">WEPO<br />公文专用章</div>
                      ) : null}
                    </div>
                  </div>
                </div>
              </div>

              <div className="detail-cols" style={{ marginTop: 20 }}>
                <div>
                  <h4 className="eyebrow">DETAIL</h4>
                  <div className="profile-rows" style={{ marginTop: 6 }}>
                    <div className="profile-row"><span>拟稿人</span><strong>{data.users.find((u) => u.id === selected.authorId)?.name}</strong></div>
                    <div className="profile-row"><span>紧急程度</span><strong>{selected.secrecy === '秘密' ? '特急' : '普通'}</strong></div>
                    <div className="profile-row"><span>附件</span><strong>{selected.attachments.length} 个</strong></div>
                    <div className="profile-row"><span>当前节点</span><strong>{currentStep?.name || '已办结'}</strong></div>
                  </div>
                  {normalizeAttachments(selected.attachments).map((attachment, index) => {
                    const href = attachment.url
                      ? withFileToken(attachment.url)
                      : attachment.fileId
                        ? withFileToken(`/api/files/${attachment.fileId}`)
                        : '';
                    const content = (
                      <>
                        <span className="file-badge">{(attachment.ext || 'FILE').toUpperCase().slice(0, 4)}</span>
                        <div>
                          <strong>{attachment.name}</strong>
                          <span>{attachment.size ? formatSize(attachment.size) : '归档附件'}{href ? ' · 点击下载' : ''}</span>
                        </div>
                        {href ? <Download size={14} style={{ marginLeft: 'auto' }} /> : null}
                      </>
                    );
                    return href ? (
                      <a
                        key={`${attachment.name}-${index}`}
                        className="msg-file"
                        style={{ marginTop: 8 }}
                        href={href}
                        target="_blank"
                        rel="noreferrer"
                        download={attachment.name}
                      >
                        {content}
                      </a>
                    ) : (
                      <div key={`${attachment.name}-${index}`} className="msg-file" style={{ marginTop: 8 }}>
                        {content}
                      </div>
                    );
                  })}

                  {selected.status === '已退回' && (selected.authorId === me.id || me.role === 'admin') ? (
                    <div className="detail-actions" style={{ marginBottom: 8 }}>
                      <Btn variant="primary" size="sm" icon={<RotateCcw size={13} />} onClick={() => openResubmit(selected)}>
                        编辑并重新提交
                      </Btn>
                    </div>
                  ) : null}

                  {canAct ? (
                    <div style={{ marginTop: 16 }}>
                      <Field label="审批意见">
                        <Textarea rows={3} value={comment} onChange={(event) => setComment(event.target.value)} placeholder="填写核稿、会签或签发意见…" />
                      </Field>
                      <div className="detail-actions">
                        <Btn
                          variant="primary"
                          size="sm"
                          icon={<Stamp size={13} />}
                          onClick={() => {
                            if (currentStep?.name === '签发') setSignatureOpen(true);
                            else act('approve');
                          }}
                        >
                          {actionLabel}
                        </Btn>
                        <Btn variant="danger" size="sm" icon={<X size={13} />} onClick={() => confirm({
                          title: '退回这份公文？',
                          message: `「${selected.title}」将退回拟稿/上一节点，流转结果不可通过撤销恢复。`,
                          confirmText: '确认退回',
                          danger: true,
                          onConfirm: () => act('reject')
                        })}>退回</Btn>
                        <Btn size="sm" variant="quiet" icon={<Archive size={13} />} onClick={() => confirm({
                          title: '归档这份公文？',
                          message: '归档后公文将作为正式档案保存，不能在当前流程中继续修改。',
                          confirmText: '确认归档',
                          danger: false,
                          onConfirm: () => act('approve')
                        })}>归档</Btn>
                      </div>
                    </div>
                  ) : (
                    <div className="detail-actions">
                      <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                        {selected.status === '已归档' ? '该公文已归档，可在档案库中检索。' : `当前节点：${currentStep?.name} · ${data.users.find((u) => u.id === currentStep?.userId)?.name}`}
                      </span>
                    </div>
                  )}
                </div>

                <div className="detail-block">
                  <h4>FLOW / 流转记录</h4>
                  <div className="timeline">
                    {selected.steps.map((step, index) => (
                      <div
                        key={index}
                        className={`tl-step ${
                          step.status === 'done' ? 'done' : step.status === 'rejected' ? 'rejected' : step.status === 'current' ? 'current' : ''
                        }`}
                      >
                        <span className="tl-dot" />
                        <div className="tl-copy">
                          <strong>{step.name}</strong>
                          <span>
                            {data.users.find((u) => u.id === step.userId)?.name}
                            {step.time ? ` · ${formatDateTime(step.time)}` : step.status === 'current' ? ' · 处理中' : ' · 等待中'}
                          </span>
                          {step.comment ? <p>{step.comment}</p> : null}
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            </>
          )}
        </section>
      </div>

      <Modal
        open={signatureOpen}
        onClose={() => setSignatureOpen(false)}
        title="签发签名"
        subtitle="在下方区域手写签名，确认后将写入公文"
        width={580}
        footer={
          <>
            <Btn
              variant="quiet"
              onClick={() => {
                const canvas = canvasRef.current;
                const ctx = canvas?.getContext('2d');
                if (canvas && ctx) ctx.clearRect(0, 0, canvas.width, canvas.height);
                setHasInk(false);
              }}
            >
              清除
            </Btn>
            <Btn variant="quiet" onClick={() => setSignatureOpen(false)}>取消</Btn>
            <Btn
              variant="primary"
              disabled={!hasInk}
              onClick={() => {
                const canvas = canvasRef.current;
                if (!canvas) return;
                act('approve', canvas.toDataURL('image/png'));
              }}
            >
              确认签发
            </Btn>
          </>
        }
      >
        <canvas ref={canvasRef} width={1040} height={400} className="signature-canvas" />
        <p className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
          签名数据仅保存在公文记录中，用于内部签批留痕。
        </p>
      </Modal>

      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="新建公文"
        subtitle="创建后将进入拟稿节点，按核稿、签发、归档顺序流转"
        width={600}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setCreateOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={create}>创建并提交</Btn>
          </>
        }
      >
        <Field label="公文标题" required>
          <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="关于……的通知" />
        </Field>
        <div className="profile-edit">
          <Field label="公文类型">
            <Select value={form.type} onChange={(event) => setForm((prev) => ({ ...prev, type: event.target.value }))}>
              <option>发文</option>
              <option>收文</option>
              <option>签报</option>
            </Select>
          </Field>
          <Field label="密级">
            <Select value={form.secrecy} onChange={(event) => setForm((prev) => ({ ...prev, secrecy: event.target.value }))}>
              <option>公开</option>
              <option>内部</option>
              <option>秘密</option>
            </Select>
          </Field>
        </div>
        <Field label="正文">
          <Textarea rows={6} value={form.content} onChange={(event) => setForm((prev) => ({ ...prev, content: event.target.value }))} placeholder="填写公文正文…" />
        </Field>
        <Field label="附件" hint={`${formAttachments.length} 个`}>
          <div className="doc-attachment-box">
            {formAttachments.map((attachment, index) => (
              <div key={`${attachment.name}-${index}`} className="doc-attachment-row">
                <Paperclip size={12} />
                <span className="grow">{attachment.name}</span>
                {attachment.size ? <em>{formatSize(attachment.size)}</em> : null}
                <button
                  type="button"
                  className="icon-btn"
                  aria-label="移除附件"
                  onClick={() => setFormAttachments((prev) => prev.filter((_, i) => i !== index))}
                >
                  <X size={12} />
                </button>
              </div>
            ))}
            <Btn size="sm" variant="quiet" icon={<Paperclip size={12} />} disabled={uploadingAttachment} onClick={() => attachmentRef.current?.click()}>
              {uploadingAttachment ? '上传中…' : '添加附件'}
            </Btn>
            <input
              ref={attachmentRef}
              type="file"
              multiple
              hidden
              onChange={(event) => {
                if (event.target.files?.length) void uploadAttachments(event.target.files, 'create');
                event.target.value = '';
              }}
            />
          </div>
        </Field>
        <div className="info-block">
          <span className="eyebrow">FORMAT</span>
          <p>创建后自动生成唯一文号与流转记录；签发节点需要手写签名，退回后可修改并重新提交。</p>
        </div>
      </Modal>

      <Modal
        open={resubmitOpen}
        onClose={() => { if (!resubmitBusy) setResubmitOpen(false); }}
        title="编辑并重新提交公文"
        subtitle={selected ? `文号 ${selected.docNo} · 退回后重新流转` : ''}
        width={620}
        footer={
          <>
            <Btn variant="quiet" disabled={resubmitBusy} onClick={() => setResubmitOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={resubmitBusy} onClick={() => void resubmitDoc()}>
              {resubmitBusy ? '提交中…' : '重新提交'}
            </Btn>
          </>
        }
      >
        <Field label="公文标题" required>
          <Input value={resubmitForm.title} onChange={(event) => setResubmitForm((prev) => ({ ...prev, title: event.target.value }))} />
        </Field>
        <Field label="正文">
          <Textarea rows={8} value={resubmitForm.content} onChange={(event) => setResubmitForm((prev) => ({ ...prev, content: event.target.value }))} placeholder="修改公文正文…" />
        </Field>
        <Field label="附件" hint={`${resubmitForm.attachments.length} 个`}>
          <div className="doc-attachment-box">
            {resubmitForm.attachments.map((attachment, index) => (
              <div key={`${attachment.name}-${index}`} className="doc-attachment-row">
                <Paperclip size={12} />
                <span className="grow">{attachment.name}</span>
                {attachment.size ? <em>{formatSize(attachment.size)}</em> : null}
                <button
                  type="button"
                  className="icon-btn"
                  aria-label="移除附件"
                  onClick={() => setResubmitForm((prev) => ({ ...prev, attachments: prev.attachments.filter((_, i) => i !== index) }))}
                >
                  <X size={12} />
                </button>
              </div>
            ))}
            <Btn size="sm" variant="quiet" icon={<Paperclip size={12} />} disabled={uploadingAttachment} onClick={() => resubmitAttachmentRef.current?.click()}>
              {uploadingAttachment ? '上传中…' : '添加附件'}
            </Btn>
            <input
              ref={resubmitAttachmentRef}
              type="file"
              multiple
              hidden
              onChange={(event) => {
                if (event.target.files?.length) void uploadAttachments(event.target.files, 'resubmit');
                event.target.value = '';
              }}
            />
          </div>
        </Field>
        <div className="info-block">
          <span className="eyebrow">RESUBMIT</span>
          <p>重新提交后流程将从拟稿节点重新开始，历史审批意见会保留在流转记录中。</p>
        </div>
      </Modal>
    </div>
  );
}
