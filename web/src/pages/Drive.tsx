import { useEffect, useRef, useState } from 'react';
import {
  ChevronRight,
  Download,
  Eye,
  FileUp,
  Folder,
  FolderPlus,
  HardDrive,
  Home,
  Link2,
  MoreHorizontal,
  Pencil,
  Search,
  Send,
  Trash2,
  Upload
} from 'lucide-react';
import { useApp } from '../store';
import { api, withFileToken } from '../api';
import { MAX_UPLOAD_SIZE, UploadError, cancelUpload, uploadFile } from '../upload';
import type { UploadSession, UploadTask } from '../upload';
import type { Conversation, DriveItem } from '../types';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, SectionLabel, Tabs, Tag, UploadProgressPanel } from '../components/UI';
import { displayName, groupLabel } from '../utils';
import { formatDate, formatSize } from '../utils';

export default function Drive() {
  const { data, me, refresh, toast } = useApp();
  const [parentId, setParentId] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [folderOpen, setFolderOpen] = useState(false);
  const [folderName, setFolderName] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<{ id: string; name: string } | null>(null);
  const [renameTarget, setRenameTarget] = useState<{ id: string; name: string } | null>(null);
  const [renameName, setRenameName] = useState('');
  const [menuId, setMenuId] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [mobileTab, setMobileTab] = useState<'files' | 'storage'>('files');
  const [uploadTasks, setUploadTasks] = useState<UploadTask[]>([]);
  const [previewItem, setPreviewItem] = useState<DriveItem | null>(null);
  const [previewText, setPreviewText] = useState('');
  const [previewLoading, setPreviewLoading] = useState(false);
  const [shareItem, setShareItem] = useState<DriveItem | null>(null);
  const [shareQuery, setShareQuery] = useState('');
  const [shareBusy, setShareBusy] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const uploadControlsRef = useRef(new Map<string, {
    file: File;
    parentId: string | null;
    abort: AbortController;
    session?: UploadSession;
    completed?: boolean;
  }>());
  const refreshTimerRef = useRef<number | undefined>(undefined);

  useEffect(() => {
    if (!menuId) return;
    const close = () => setMenuId(null);
    document.addEventListener('click', close);
    return () => document.removeEventListener('click', close);
  }, [menuId]);

  if (!data || !me) return null;

  const path: { id: string | null; name: string }[] = [{ id: null, name: '全部文件' }];
  let cursor = parentId;
  while (cursor) {
    const item = data.drive.find((f) => f.id === cursor);
    if (!item) break;
    path.unshift({ id: item.id, name: item.name });
    cursor = item.parentId;
  }

  const keyword = query.trim().toLowerCase();

  const pathLabel = (folderId: string | null) => {
    const names: string[] = [];
    let nodeId = folderId;
    let guard = 0;
    while (nodeId && guard < 32) {
      const node = data.drive.find((f) => f.id === nodeId);
      if (!node) break;
      names.unshift(node.name);
      nodeId = node.parentId;
      guard += 1;
    }
    return ['全部文件', ...names].join(' / ');
  };

  const openFolder = (id: string | null) => {
    setParentId(id);
    setQuery('');
  };

  const items = data.drive
    .filter((item) => (keyword ? item.name.toLowerCase().includes(keyword) : item.parentId === parentId))
    .sort((a, b) => (a.type === b.type ? a.name.localeCompare(b.name, 'zh-CN') : a.type === 'folder' ? -1 : 1));

  const used = me.storageUsed ?? data.drive.filter((f) => f.type === 'file').reduce((sum, f) => sum + f.size, 0);
  const total = me.storageQuota && me.storageQuota > 0 ? me.storageQuota : 20 * 1024 * 1024 * 1024;

  const scheduleDriveRefresh = () => {
    if (refreshTimerRef.current) window.clearTimeout(refreshTimerRef.current);
    refreshTimerRef.current = window.setTimeout(() => {
      void refresh().catch(() => undefined);
    }, 350);
  };

  const updateUploadTask = (key: string, patch: Partial<UploadTask>) => {
    setUploadTasks((current) => current.map((task) => task.key === key ? { ...task, ...patch } : task));
  };

  const runUpload = async (key: string) => {
    const control = uploadControlsRef.current.get(key);
    if (!control || control.completed) return;
    updateUploadTask(key, { status: 'uploading', error: undefined, phase: 'uploading' });
    try {
      await uploadFile(control.file, {
        source: 'drive',
        parentId: control.parentId,
        signal: control.abort.signal,
        session: control.session,
        onSession: (session) => {
          control.session = session;
          updateUploadTask(key, { session });
        },
        onProgress: (progress) => updateUploadTask(key, progress)
      });
      control.completed = true;
      control.session = undefined;
      updateUploadTask(key, { status: 'done', percent: 100, loaded: control.file.size, phase: 'processing' });
      scheduleDriveRefresh();
      toast('上传完成', control.file.name, 'success');
    } catch (error: any) {
      control.session = error instanceof UploadError ? error.session || control.session : control.session;
      if (error?.code === 'ABORTED') {
        updateUploadTask(key, { status: 'canceled', error: '上传已取消，服务端临时分片将被清理', session: control.session });
        return;
      }
      updateUploadTask(key, { status: 'error', error: error.message || '上传失败，请重试', session: control.session });
      toast('上传失败', `${control.file.name}：${error.message}`, 'danger');
    }
  };

  const uploadFiles = (files: FileList | File[]) => {
    for (const file of Array.from(files)) {
      if (file.size > MAX_UPLOAD_SIZE) {
        toast('文件过大', `${file.name} 超出可上传范围`, 'danger');
        continue;
      }
      if (!file.size) {
        toast('无法上传空文件', file.name, 'danger');
        continue;
      }
      const key = `drive-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`;
      uploadControlsRef.current.set(key, { file, parentId, abort: new AbortController() });
      setUploadTasks((current) => [
        ...current,
        { key, name: file.name, loaded: 0, total: file.size, percent: 0, speed: 0, status: 'uploading', phase: 'uploading' }
      ]);
      void runUpload(key);
    }
  };

  const retryUpload = (task: UploadTask) => {
    const control = uploadControlsRef.current.get(task.key);
    if (!control) {
      toast('无法继续上传', '请重新选择文件', 'danger');
      return;
    }
    control.abort = new AbortController();
    void runUpload(task.key);
  };

  const cancelDriveUpload = (task: UploadTask) => {
    uploadControlsRef.current.get(task.key)?.abort.abort();
  };

  const dismissUploadTask = (task: UploadTask) => {
    if (task.status === 'uploading' || task.status === 'processing') return;
    if (task.status === 'error') void cancelUpload(task.session);
    uploadControlsRef.current.delete(task.key);
    setUploadTasks((current) => current.filter((item) => item.key !== task.key));
  };

  const createFolder = async () => {
    if (!folderName.trim()) return;
    try {
      await api.post('/api/drive/folder', { name: folderName.trim(), parentId });
      setFolderOpen(false);
      setFolderName('');
      await refresh();
      toast('文件夹已创建', folderName, 'success');
    } catch (error: any) {
      toast('创建失败', error.message, 'danger');
    }
  };

  const remove = async () => {
    if (!deleteTarget) return;
    try {
      await api.del(`/api/drive/${deleteTarget.id}`);
      setDeleteTarget(null);
      await refresh();
      toast('已删除', deleteTarget.name, 'success');
    } catch (error: any) {
      toast('删除失败', error.message, 'danger');
    }
  };

  const rename = async () => {
    if (!renameTarget || !renameName.trim()) return;
    try {
      await api.patch(`/api/drive/${renameTarget.id}`, { name: renameName.trim() });
      setRenameTarget(null);
      setRenameName('');
      await refresh();
      toast('已重命名', renameName, 'success');
    } catch (error: any) {
      toast('重命名失败', error.message, 'danger');
    }
  };

  const fileKind = (item: DriveItem) => {
    const ext = String(item.ext || item.name.split('.').pop() || '').toLowerCase();
    const mime = String(item.mime || '').toLowerCase();
    if (mime.startsWith('image/') || /^(jpg|jpeg|png|gif|webp|bmp|svg)$/.test(ext)) return 'image';
    if (mime.startsWith('video/') || /^(mp4|webm|mov)$/.test(ext)) return 'video';
    if (mime.startsWith('audio/') || /^(mp3|wav|m4a|aac|ogg|flac)$/.test(ext)) return 'audio';
    if (mime === 'application/pdf' || ext === 'pdf') return 'pdf';
    if (mime.startsWith('text/') || /^(txt|md|json|csv|log|xml|yml|yaml|ini)$/.test(ext)) return 'text';
    return 'other';
  };

  const openPreview = async (item: DriveItem) => {
    if (item.type !== 'file') return;
    setPreviewItem(item);
    setPreviewText('');
    if (fileKind(item) === 'text') {
      setPreviewLoading(true);
      try {
        const response = await fetch(withFileToken(`/api/files/${item.id}`));
        if (!response.ok) throw new Error('读取失败');
        const text = await response.text();
        setPreviewText(text.slice(0, 200000));
      } catch (error: any) {
        setPreviewText(`无法读取文本内容：${error.message || '未知错误'}`);
      } finally {
        setPreviewLoading(false);
      }
    }
  };

  const shareToChat = async (conv: Conversation) => {
    if (!shareItem || shareBusy) return;
    setShareBusy(true);
    try {
      const kind = fileKind(shareItem);
      const type = kind === 'image' ? 'image' : kind === 'video' ? 'video' : 'file';
      await api.post(`/api/conversations/${conv.id}/messages`, {
        type,
        content: '',
        meta: {
          name: shareItem.name,
          size: shareItem.size,
          ext: shareItem.ext || shareItem.name.split('.').pop(),
          fileId: shareItem.id,
          url: `/api/files/${shareItem.id}`
        },
        replyTo: null,
        clientId: crypto.randomUUID()
      });
      toast('已分享到聊天', `${shareItem.name} → ${conv.name}`, 'success');
      setShareItem(null);
      setShareQuery('');
    } catch (error: any) {
      toast('分享失败', error.message, 'danger');
    } finally {
      setShareBusy(false);
    }
  };

  const shareFile = async (item: { id: string; name: string }) => {
    try {
      const result = await api.post<{ url: string }>(`/api/drive/${item.id}/share`);
      if (!result.url) throw new Error('未获取到下载直链');
      try {
        await navigator.clipboard.writeText(result.url);
        toast('下载直链已复制', result.url, 'success');
      } catch {
        window.prompt('复制下载直链', result.url);
      }
    } catch (error: any) {
      toast('生成直链失败', error.message || '请稍后重试', 'danger');
    }
  };

  const countIn = (folderId: string) => data.drive.filter((f) => f.parentId === folderId).length;

  return (
    <div className={`page drive-tab-${mobileTab}`}>
      <PageHead
        index="09 / CLOUD"
        title="云端存储"
        desc="消息附件独立保存，不自动进入云盘；云盘支持大文件分片上传、Range 下载、重命名、删除与权限继承。"
        actions={<Tag tone="acid">{formatSize(used)} / 20 GB</Tag>}
      />

      <div className="page-tabs">
        <Tabs
          items={[
            { key: 'files', label: '文件' },
            { key: 'storage', label: '存储与说明' }
          ]}
          value={mobileTab}
          onChange={(key) => setMobileTab(key as 'files' | 'storage')}
        />
      </div>

      <div className="drive-layout">
        <div className="drive-main">
          <div className="drive-toolbar">
            <div className="breadcrumb">
              <button onClick={() => openFolder(null)}><Home size={11} /></button>
              {path.map((node) => (
                <span key={node.id || 'root'} className="row" style={{ gap: 4 }}>
                  <ChevronRight size={10} />
                  <button onClick={() => openFolder(node.id)}>{node.name}</button>
                </span>
              ))}
            </div>
            <div className="row drive-actions" style={{ gap: 6 }}>
              <div className="conv-search drive-search">
                <Search size={12} />
                <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索全部文件" />
              </div>
              <Btn size="sm" icon={<FolderPlus size={13} />} onClick={() => setFolderOpen(true)}>新建文件夹</Btn>
              <Btn size="sm" variant="primary" icon={<Upload size={13} />} onClick={() => fileRef.current?.click()}>上传</Btn>
            </div>
          </div>

          <div
            className={`upload-zone${dragging ? ' dragging' : ''}`}
            style={{ marginBottom: 14, borderColor: dragging ? 'var(--ink)' : undefined, background: dragging ? 'var(--paper-2)' : undefined }}
            onClick={() => fileRef.current?.click()}
            onDragOver={(event) => {
              event.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={(event) => {
              event.preventDefault();
              setDragging(false);
              if (event.dataTransfer.files.length) uploadFiles(event.dataTransfer.files);
            }}
          >
            <FileUp size={20} />
            <strong>拖拽文件到这里，或点击上传</strong>
            <span>单文件不限大小 · 分片直传腾讯云对象存储、真实进度、失败可续传</span>
          </div>

          <UploadProgressPanel
            tasks={uploadTasks}
            onRetry={retryUpload}
            onCancel={cancelDriveUpload}
            onDismiss={dismissUploadTask}
          />

          {items.length === 0 ? (
            keyword ? (
              <Empty title="没有找到文件" desc="换个关键词试试，搜索会覆盖全部目录" />
            ) : (
              <Empty title="这个文件夹是空的" desc="上传文件或新建文件夹开始整理" />
            )
          ) : (
            <div className="drive-grid">
              {items.map((item) => (
                <div
                  key={item.id}
                  className="file-card"
                  onClick={() => {
                    if (item.type === 'folder') {
                      openFolder(item.id);
                    } else {
                      void openPreview(item);
                    }
                  }}
                  onDoubleClick={() => {
                    if (item.type === 'folder') openFolder(item.id);
                    else window.open(withFileToken(`/api/drive/${item.id}/download`), '_blank');
                  }}
                >
                  <div className="file-top">
                    <span className="file-glyph">
                      {item.type === 'folder' ? <Folder size={17} /> : (item.ext || 'FILE').toUpperCase().slice(0, 4)}
                    </span>
                    <div className={`file-actions${menuId === item.id ? ' open' : ''}`}>
                      <button
                        className="icon-btn"
                        title="更多操作"
                        onClick={(event) => {
                          event.stopPropagation();
                          setMenuId(menuId === item.id ? null : item.id);
                        }}
                      >
                        <MoreHorizontal size={13} />
                      </button>
                      {menuId === item.id ? (
                        <div className="file-menu" onClick={(event) => event.stopPropagation()}>
                          {item.type === 'file' ? (
                            <>
                              <button onClick={() => { setMenuId(null); void openPreview(item); }}>
                                <Eye size={12} /> 在线预览
                              </button>
                              <button onClick={() => { setMenuId(null); setShareItem(item); setShareQuery(''); }}>
                                <Send size={12} /> 分享到聊天
                              </button>
                              <a href={withFileToken(`/api/drive/${item.id}/download`)} target="_blank" rel="noreferrer" onClick={() => setMenuId(null)}>
                                <Download size={12} /> 下载
                              </a>
                              <button onClick={() => { setMenuId(null); void shareFile(item); }}>
                                <Link2 size={12} /> 分享下载直链
                              </button>
                            </>
                          ) : (
                            <button onClick={() => { setMenuId(null); openFolder(item.id); }}>
                              <Folder size={12} /> 打开
                            </button>
                          )}
                          <button
                            onClick={() => {
                              setMenuId(null);
                              setRenameTarget({ id: item.id, name: item.name });
                              setRenameName(item.name);
                            }}
                          >
                            <Pencil size={12} /> 重命名
                          </button>
                          <button
                            className="is-danger"
                            onClick={() => {
                              setMenuId(null);
                              setDeleteTarget({ id: item.id, name: item.name });
                            }}
                          >
                            <Trash2 size={12} /> 删除
                          </button>
                        </div>
                      ) : null}
                    </div>
                  </div>
                  <strong>{item.name}</strong>
                  <span>
                    {keyword
                      ? pathLabel(item.parentId)
                      : item.type === 'folder'
                        ? `${countIn(item.id)} 项`
                        : `${formatSize(item.size)} · ${formatDate(item.createdAt)}`}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>

        <aside className="drive-side">
          <div className="storage-card">
            <div className="row" style={{ gap: 8 }}>
              <HardDrive size={16} />
              <strong style={{ fontSize: 14 }}>存储空间</strong>
            </div>
            <div className="storage-bar"><i style={{ width: `${Math.max(2, (used / total) * 100)}%` }} /></div>
            <div className="between">
              <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{formatSize(used)} 已使用</span>
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{formatSize(total)}</span>
            </div>
            <div className="side-stat"><span>文件数量</span><b>{data.drive.filter((f) => f.type === 'file').length}</b></div>
            <div className="side-stat"><span>文件夹</span><b>{data.drive.filter((f) => f.type === 'folder').length}</b></div>
            <div className="side-stat"><span>权限模型</span><b>组织继承</b></div>
          </div>

          <div className="card">
            <SectionLabel index="A">权限说明</SectionLabel>
            <p className="muted" style={{ fontSize: 13, lineHeight: 1.8 }}>
              文件默认继承会话与组织权限；上传会校验类型、扩展名与大小。删除为永久删除，请谨慎操作。
            </p>
          </div>

          <div className="card">
            <SectionLabel index="B">最近上传</SectionLabel>
            {[...data.drive]
              .filter((f) => f.type === 'file')
              .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
              .slice(0, 4)
              .map((file) => (
                <div key={file.id} className="mini-row">
                  <span className="file-badge" style={{ width: 26, height: 26 }}>{(file.ext || 'F').slice(0, 3).toUpperCase()}</span>
                  <div className="grow">
                    <strong>{file.name}</strong>
                    <span>{formatSize(file.size)} · {formatDate(file.createdAt)}</span>
                  </div>
                </div>
              ))}
          </div>
        </aside>
      </div>

      <input
        ref={fileRef}
        type="file"
        multiple
        hidden
        onChange={(event) => {
          if (event.target.files?.length) uploadFiles(event.target.files);
          event.target.value = '';
        }}
      />

      <Modal
        open={folderOpen}
        onClose={() => setFolderOpen(false)}
        title="新建文件夹"
        subtitle={parentId ? `创建在「${path[path.length - 1].name}」下` : '创建在根目录'}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setFolderOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={createFolder}>创建</Btn>
          </>
        }
      >
        <Field label="文件夹名称" required>
          <Input autoFocus value={folderName} onChange={(event) => setFolderName(event.target.value)} placeholder="例如：2026 年度合同" onKeyDown={(event) => event.key === 'Enter' && createFolder()} />
        </Field>
      </Modal>

      <Modal
        open={Boolean(renameTarget)}
        onClose={() => setRenameTarget(null)}
        title="重命名"
        subtitle={renameTarget?.name}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setRenameTarget(null)}>取消</Btn>
            <Btn variant="primary" onClick={rename}>保存</Btn>
          </>
        }
      >
        <Field label="新名称" required>
          <Input
            autoFocus
            value={renameName}
            onChange={(event) => setRenameName(event.target.value)}
            onKeyDown={(event) => event.key === 'Enter' && rename()}
          />
        </Field>
      </Modal>

      <Modal
        open={Boolean(deleteTarget)}
        onClose={() => setDeleteTarget(null)}
        title="删除文件"
        subtitle={deleteTarget?.name}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setDeleteTarget(null)}>取消</Btn>
            <Btn variant="danger" onClick={remove}>确认删除</Btn>
          </>
        }
      >
        <p style={{ fontSize: 14, lineHeight: 1.7 }}>
          删除为永久删除，无法恢复。若为文件夹，其下所有内容将一并删除。
        </p>
      </Modal>

      <Modal
        open={Boolean(previewItem)}
        onClose={() => { setPreviewItem(null); setPreviewText(''); }}
        title={previewItem?.name || '文件预览'}
        subtitle={previewItem ? `${formatSize(previewItem.size)} · ${formatDate(previewItem.createdAt)}` : ''}
        width={860}
        footer={
          <>
            {previewItem ? (
              <Btn
                variant="quiet"
                icon={<Send size={13} />}
                onClick={() => { setShareItem(previewItem); setShareQuery(''); setPreviewItem(null); }}
              >
                分享到聊天
              </Btn>
            ) : null}
            {previewItem ? (
              <Btn
                variant="primary"
                icon={<Download size={13} />}
                onClick={() => window.open(withFileToken(`/api/drive/${previewItem.id}/download`), '_blank')}
              >
                下载
              </Btn>
            ) : null}
          </>
        }
      >
        {previewItem ? (
          <div className="drive-preview">
            {fileKind(previewItem) === 'image' ? (
              <img src={withFileToken(`/api/files/${previewItem.id}`)} alt={previewItem.name} />
            ) : fileKind(previewItem) === 'video' ? (
              <video src={withFileToken(`/api/files/${previewItem.id}`)} controls autoPlay playsInline />
            ) : fileKind(previewItem) === 'audio' ? (
              <div className="drive-preview-audio">
                <strong>{previewItem.name}</strong>
                <audio src={withFileToken(`/api/files/${previewItem.id}`)} controls />
              </div>
            ) : fileKind(previewItem) === 'pdf' ? (
              <iframe title={previewItem.name} src={withFileToken(`/api/files/${previewItem.id}`)} />
            ) : fileKind(previewItem) === 'text' ? (
              <pre className="drive-preview-text">{previewLoading ? '正在加载文本内容…' : previewText}</pre>
            ) : (
              <div className="drive-preview-fallback">
                <span className="file-glyph">{(previewItem.ext || 'FILE').toUpperCase().slice(0, 4)}</span>
                <strong>{previewItem.name}</strong>
                <p>当前格式暂不支持在线预览，请下载后使用本地应用打开。</p>
                <Btn variant="primary" icon={<Download size={13} />} onClick={() => window.open(withFileToken(`/api/drive/${previewItem.id}/download`), '_blank')}>
                  下载文件
                </Btn>
              </div>
            )}
          </div>
        ) : null}
      </Modal>

      <Modal
        open={Boolean(shareItem)}
        onClose={() => { setShareItem(null); setShareQuery(''); }}
        title="分享到聊天"
        subtitle={shareItem ? `选择会话发送「${shareItem.name}」` : ''}
        width={460}
      >
        <div className="conv-search" style={{ marginBottom: 10 }}>
          <Search size={13} />
          <input value={shareQuery} onChange={(event) => setShareQuery(event.target.value)} placeholder="搜索会话" />
        </div>
        <div className="share-chat-list">
          {data.conversations
            .filter((conv) => !shareQuery.trim() || conv.name.includes(shareQuery.trim()))
            .map((conv) => (
              <button
                key={conv.id}
                type="button"
                className="member-row"
                style={{ width: '100%', border: 0, background: 'transparent', padding: '10px 12px', textAlign: 'left' }}
                disabled={shareBusy}
                onClick={() => void shareToChat(conv)}
              >
                <Avatar name={groupLabel(conv.name, conv.type)} id={conv.id} size={34} square={conv.type !== 'direct'} />
                <div className="grow">
                  <strong>{displayName(conv.name)}</strong>
                  <span>{conv.type === 'direct' ? '单聊' : `${conv.memberCount} 人群聊`}</span>
                </div>
                <Send size={14} color="var(--muted)" />
              </button>
            ))}
          {data.conversations.length === 0 ? <p className="muted pad">暂无可发送的会话</p> : null}
        </div>
      </Modal>
    </div>
  );
}
