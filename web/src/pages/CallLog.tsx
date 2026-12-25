import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowLeft, Phone, PhoneIncoming, PhoneMissed, PhoneOutgoing, Trash2, Video } from 'lucide-react';
import { useApp } from '../store';
import { useCall } from '../call';
import { Avatar, Btn, Empty, PageHead, Tag } from '../components/UI';
import { formatDateTime } from '../utils';

interface CallRecord {
  id: string;
  peerId: string;
  peerName: string;
  mode: 'audio' | 'video';
  direction: 'out' | 'in';
  outcome: 'connected' | 'missed' | 'declined' | 'canceled';
  duration: number;
  at: string;
}

const OUTCOME_LABEL: Record<string, { label: string; tone: 'ok' | 'danger' | 'neutral' }> = {
  connected: { label: '已接通', tone: 'ok' },
  missed: { label: '未接听', tone: 'danger' },
  declined: { label: '已拒绝', tone: 'danger' },
  canceled: { label: '已取消', tone: 'neutral' }
};

export default function CallLog() {
  const { me, toast, confirm } = useApp();
  const { startCall } = useCall();
  const navigate = useNavigate();
  const storageKey = `wepo.calllog.${me?.id || ''}`;
  const load = (): CallRecord[] => {
    try {
      const raw = JSON.parse(localStorage.getItem(storageKey) || '[]');
      return Array.isArray(raw) ? raw : [];
    } catch {
      return [];
    }
  };
  const [records, setRecords] = useState<CallRecord[]>(load);
  const [filter, setFilter] = useState<'all' | 'missed'>('all');
  const list = filter === 'missed' ? records.filter((item) => item.outcome !== 'connected') : records;

  const clear = () => {
    confirm({
      title: '清空通话记录？',
      message: '将清除当前浏览器保存的通话记录，不影响服务器数据。',
      confirmText: '确认清空',
      danger: true,
      onConfirm: () => {
        localStorage.removeItem(storageKey);
        setRecords([]);
        toast('通话记录已清空', undefined, 'success');
      }
    });
  };

  return (
    <div className="page calllog-page">
      <PageHead
        index="21 / CALL LOG"
        title="通话记录"
        desc="记录当前浏览器发起的语音/视频通话结果（保存在本机，最多保留 100 条），可一键回电。"
        actions={
          <>
            <Btn size="sm" variant="quiet" icon={<Trash2 size={13} />} disabled={records.length === 0} onClick={clear}>清空记录</Btn>
            <Btn size="sm" variant="quiet" icon={<ArrowLeft size={13} />} onClick={() => navigate(-1)}>返回</Btn>
          </>
        }
      />

      <div className="conv-filters" style={{ marginBottom: 12 }}>
        <button className={`filter-btn${filter === 'all' ? ' active' : ''}`} onClick={() => setFilter('all')}>全部 {records.length}</button>
        <button className={`filter-btn${filter === 'missed' ? ' active' : ''}`} onClick={() => setFilter('missed')}>
          未接/拒绝 {records.filter((item) => item.outcome !== 'connected').length}
        </button>
      </div>

      <div className="calllog-list">
        {list.length === 0 ? <Empty title="暂无通话记录" desc="在单聊中发起语音或视频通话后会记录在这里" icon={<Phone size={22} />} /> : null}
        {list.map((record) => {
          const outcome = OUTCOME_LABEL[record.outcome] || OUTCOME_LABEL.canceled;
          return (
            <div key={record.id + record.at} className="member-row calllog-row">
              {record.outcome === 'connected' ? (
                record.direction === 'out' ? <PhoneOutgoing size={16} /> : <PhoneIncoming size={16} />
              ) : (
                <PhoneMissed size={16} color="var(--danger)" />
              )}
              <Avatar name={record.peerName} id={record.peerId} size={34} />
              <div className="grow">
                <strong>{record.peerName}</strong>
                <span>
                  {record.mode === 'video' ? '视频通话' : '语音通话'} · {record.direction === 'out' ? '呼出' : '呼入'}
                  {record.duration > 0 ? ` · ${record.duration}s` : ''} · {formatDateTime(record.at)}
                </span>
              </div>
              <Tag tone={outcome.tone}>{outcome.label}</Tag>
              <div className="row" style={{ gap: 4 }}>
                <Btn size="sm" variant="quiet" icon={<Phone size={12} />} onClick={() => startCall(record.peerId, record.peerName, 'audio')}>语音</Btn>
                <Btn size="sm" variant="quiet" icon={<Video size={12} />} onClick={() => startCall(record.peerId, record.peerName, 'video')}>视频</Btn>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
