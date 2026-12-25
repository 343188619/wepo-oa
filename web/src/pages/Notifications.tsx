import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bell, CheckCheck, Megaphone, MessageSquare, Trash2, X } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Empty, PageHead, Tag } from '../components/UI';
import { relativeTime } from '../utils';
import type { Notification } from '../types';

const FILTERS: { key: string; label: string; match: (type: string) => boolean }[] = [
  { key: 'all', label: '全部', match: () => true },
  { key: 'ding', label: 'DING', match: (type) => type === 'ding' },
  { key: 'message', label: '消息', match: (type) => type === 'message' || type === 'mention' },
  { key: 'approval', label: '审批公文', match: (type) => type === 'approval' || type === 'document' },
  { key: 'announcement', label: '公告会议', match: (type) => type === 'announcement' || type === 'meeting' },
  { key: 'other', label: '其他', match: (type) => !['ding', 'message', 'mention', 'approval', 'document', 'announcement', 'meeting'].includes(type) }
];

const TYPE_LABEL: Record<string, string> = {
  ding: 'DING',
  message: '消息',
  mention: '提及',
  approval: '审批',
  document: '公文',
  announcement: '公告',
  meeting: '会议',
  friend: '好友'
};

export default function Notifications() {
  const { data, refresh, markNotificationRead, toast } = useApp();
  const navigate = useNavigate();
  const [filter, setFilter] = useState('all');
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [busyId, setBusyId] = useState('');

  useEffect(() => {
    api.get<{ notifications: Notification[] }>('/api/notifications?limit=100')
      .then(() => refresh())
      .catch(() => undefined);
  }, []);

  const list = useMemo(() => {
    const rule = FILTERS.find((item) => item.key === filter) || FILTERS[0];
    return [...(data?.notifications || [])]
      .filter((item) => rule.match(item.type))
      .filter((item) => (unreadOnly ? !item.read : true))
      .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
  }, [data?.notifications, filter, unreadOnly]);

  const unread = (data?.notifications || []).filter((item) => !item.read).length;

  const markAll = async () => {
    try {
      await api.post('/api/notifications/read-all');
      await refresh();
      toast('已全部标为已读', undefined, 'success');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const remove = async (item: Notification) => {
    if (busyId) return;
    setBusyId(item.id);
    try {
      await api.del(`/api/notifications/${item.id}`);
      await refresh();
    } catch (error: any) {
      toast('删除失败', error.message, 'danger');
    } finally {
      setBusyId('');
    }
  };

  const open = async (item: Notification) => {
    try {
      await markNotificationRead(item);
    } catch {
      /* 已读失败不阻塞跳转 */
    }
    if (item.link) navigate(item.link);
  };

  return (
    <div className="page notifications-page">
      <PageHead
        index="14 / NOTIFICATIONS"
        title="通知中心"
        desc="集中查看 DING、审批、公告、会议与好友通知；未读提醒与移动端保持一致。"
        actions={
          <>
            <Tag tone="acid">{unread} 未读</Tag>
            <button className="btn btn-quiet btn-sm" disabled={unread === 0} onClick={markAll}>
              <CheckCheck size={13} /> 全部已读
            </button>
          </>
        }
      />

      <div className="notification-toolbar">
        <div className="conv-filters">
          {FILTERS.map((item) => (
            <button
              key={item.key}
              className={`filter-btn${filter === item.key ? ' active' : ''}`}
              onClick={() => setFilter(item.key)}
            >
              {item.label}
            </button>
          ))}
        </div>
        <button
          type="button"
          className={`filter-btn${unreadOnly ? ' active' : ''}`}
          onClick={() => setUnreadOnly((prev) => !prev)}
        >
          仅看未读
        </button>
      </div>

      <div className="notification-list">
        {list.length === 0 ? (
          <Empty title={unreadOnly ? '没有未读通知' : '暂无通知'} desc="新的提醒会实时出现在这里" icon={<Bell size={22} />} />
        ) : null}
        {list.map((item) => (
          <div key={item.id} className={`notification-item${item.read ? '' : ' is-unread'}${item.type === 'ding' ? ' is-ding' : ''}`}>
            <button type="button" className="notification-main" onClick={() => void open(item)}>
              <span className="notification-icon">
                {item.type === 'ding' ? <Megaphone size={16} /> : item.type === 'announcement' ? <Megaphone size={16} /> : <MessageSquare size={16} />}
              </span>
              <span className="notification-copy">
                <span className="notification-title-row">
                  <strong>{item.title}</strong>
                  <Tag tone={item.type === 'ding' ? 'danger' : item.read ? 'neutral' : 'acid'}>
                    {TYPE_LABEL[item.type] || item.type || '通知'}
                  </Tag>
                  {!item.read ? <i className="notification-unread-dot" /> : null}
                </span>
                <span className="notification-body">{item.body}</span>
                <span className="mono notification-time">
                  {relativeTime(item.createdAt)}
                  {item.senderName ? ` · ${[item.deptName, item.senderTitle, item.senderName].filter(Boolean).join(' / ')}` : ''}
                </span>
              </span>
            </button>
            <div className="notification-actions">
              {!item.read ? (
                <button
                  type="button"
                  className="icon-btn"
                  title="标为已读"
                  onClick={() => void markNotificationRead(item)}
                >
                  <CheckCheck size={14} />
                </button>
              ) : null}
              <button
                type="button"
                className="icon-btn"
                title="删除通知"
                disabled={busyId === item.id}
                onClick={() => void remove(item)}
              >
                {busyId === item.id ? <X size={14} /> : <Trash2 size={14} />}
              </button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
