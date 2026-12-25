import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import {
  CalendarPlus,
  Circle,
  Clock3,
  Copy,
  KeyRound,
  Languages,
  Lock,
  MessageSquare,
  Mic,
  MicOff,
  MonitorUp,
  Pencil,
  PhoneOff,
  Search,
  Send,
  Trash2,
  UserPlus,
  Users,
  Video,
  VideoOff,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import ViewTracker from '../components/ViewTracker';
import { useRtcRoom } from '../useRtcRoom';
import type { Meeting } from '../types';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Tag } from '../components/UI';
import { formatTime, toLocalInput } from '../utils';

const meetingPasswordKey = (meetingId: string) => `wepo.meeting.pwd.${meetingId}`;

export default function Meetings() {
  const { data, me, refresh, toast, confirm } = useApp();
  const { id } = useParams();
  const navigate = useNavigate();
  const [createOpen, setCreateOpen] = useState(false);
  const [editMeeting, setEditMeeting] = useState<Meeting | null>(null);
  const [editBusy, setEditBusy] = useState(false);
  const [editForm, setEditForm] = useState({
    title: '',
    start: '',
    duration: '30',
    participants: [] as string[],
    visibility: 'public' as 'public' | 'private',
    password: ''
  });
  const [joinOpen, setJoinOpen] = useState(false);
  const [joinCode, setJoinCode] = useState('');
  const [query, setQuery] = useState('');
  const [participantQuery, setParticipantQuery] = useState('');
  const [gatePassword, setGatePassword] = useState('');
  const [gateError, setGateError] = useState('');
  const [gateChecking, setGateChecking] = useState(false);
  const [form, setForm] = useState({
    title: '',
    start: toLocalInput(new Date(Date.now() + 3600_000)),
    duration: '30',
    participants: [] as string[],
    password: '',
    visibility: 'public' as 'public' | 'private'
  });

  if (!data || !me) return null;

  if (id) {
    const meeting = data.meetings.find((m) => m.id === id);
    if (!meeting) {
      return (
        <div className="page">
          <Empty title="会议不存在" desc="它可能已经结束" />
          <Btn size="sm" onClick={() => navigate('/meetings')}>返回会议列表</Btn>
        </div>
      );
    }
    const storedPassword = sessionStorage.getItem(meetingPasswordKey(meeting.id)) || '';
    const needsPassword = Boolean(meeting.hasPassword && meeting.hostId !== me.id && !storedPassword);
    if (needsPassword) {
      const verify = async () => {
        const password = gatePassword.trim();
        if (!password) {
          setGateError('请输入会议密码');
          return;
        }
        setGateChecking(true);
        setGateError('');
        try {
          await api.post(`/api/meetings/${meeting.id}/join`, { password });
          sessionStorage.setItem(meetingPasswordKey(meeting.id), password);
          await refresh();
        } catch (error: any) {
          setGateError(error.message || '会议密码错误');
        } finally {
          setGateChecking(false);
        }
      };
      return (
        <div className="page">
          <div className="meeting-gate">
            <span className="eyebrow">PROTECTED MEETING</span>
            <h1>{meeting.title}</h1>
            <p>该会议已设置密码，请输入密码后加入。</p>
            <Field label="会议密码" required>
              <Input
                autoFocus
                type="password"
                value={gatePassword}
                onChange={(event) => setGatePassword(event.target.value)}
                onKeyDown={(event) => event.key === 'Enter' && verify()}
                placeholder="请输入会议密码"
              />
            </Field>
            {gateError ? <p className="meeting-gate-error">{gateError}</p> : null}
            <div className="row" style={{ gap: 8 }}>
              <Btn variant="quiet" onClick={() => navigate('/meetings')}>返回列表</Btn>
              <Btn variant="primary" onClick={verify} disabled={gateChecking}>
                {gateChecking ? '验证中…' : '加入会议'}
              </Btn>
            </div>
          </div>
        </div>
      );
    }
    return <MeetingRoom meeting={meeting} password={storedPassword} />;
  }

  const matches = (meeting: Meeting) => {
    if (!query.trim()) return true;
    const keyword = query.trim().toLowerCase();
    const host = data.users.find((user) => user.id === meeting.hostId)?.name || '';
    return (
      meeting.title.toLowerCase().includes(keyword) ||
      meeting.roomCode.toLowerCase().includes(keyword) ||
      host.toLowerCase().includes(keyword)
    );
  };
  const upcoming = data.meetings.filter((m) => m.status !== 'ended' && m.visibility !== 'private' && matches(m));
  const ended = data.meetings.filter((m) => m.status === 'ended' && m.visibility !== 'private' && matches(m));

  const joinByCode = async () => {
    const code = joinCode.trim().toUpperCase();
    if (!code) {
      toast('请输入房间号', undefined, 'danger');
      return;
    }
    let meeting = data.meetings.find((item) => item.roomCode.toUpperCase() === code);
    if (!meeting) {
      try {
        const result = await api.get<{ meeting: Meeting }>(`/api/meetings/by-code/${encodeURIComponent(code)}`);
        meeting = result.meeting;
      } catch (error: any) {
        toast(error.status === 403 ? '无权加入该会议' : '未找到会议', error.message, 'danger');
        return;
      }
    }
    if (meeting.status === 'ended') {
      toast('会议已结束', '无法加入已结束的会议', 'danger');
      return;
    }
    if (meeting.hasPassword && meeting.hostId !== me.id) {
      setJoinOpen(false);
      setJoinCode('');
      await refresh();
      navigate(`/meetings/${meeting.id}`);
      return;
    }
    try {
      await api.post(`/api/meetings/${meeting.id}/join`);
      setJoinOpen(false);
      setJoinCode('');
      await refresh();
      navigate(`/meetings/${meeting.id}?code=${encodeURIComponent(code)}`);
    } catch (error: any) {
      toast('加入失败', error.message, 'danger');
    }
  };

  const participantCandidates = data.users.filter(
    (user) =>
      user.role !== 'bot' &&
      user.id !== me.id &&
      (!participantQuery.trim() ||
        user.name.includes(participantQuery.trim()) ||
        user.title.includes(participantQuery.trim()))
  );

  const create = async () => {
    if (!form.title.trim()) {
      toast('请填写会议标题', undefined, 'danger');
      return;
    }
    try {
      const result = await api.post<{ meeting: Meeting }>('/api/meetings', {
        title: form.title,
        start: new Date(form.start).toISOString(),
        duration: Number(form.duration),
        participants: form.participants,
        password: form.password,
        visibility: form.visibility
      });
      setCreateOpen(false);
      setForm({ title: '', start: toLocalInput(new Date(Date.now() + 3600_000)), duration: '30', participants: [], password: '', visibility: 'public' });
      setParticipantQuery('');
      await refresh();
      toast('会议已创建', `房间号 ${result.meeting.roomCode}`, 'success');
      navigate(`/meetings/${result.meeting.id}`);
    } catch (error: any) {
      toast('创建失败', error.message, 'danger');
    }
  };

  const openEditMeeting = (meeting: Meeting) => {
    setEditMeeting(meeting);
    setParticipantQuery('');
    setEditForm({
      title: meeting.title,
      start: toLocalInput(new Date(meeting.start)),
      duration: String(meeting.duration || 30),
      participants: [...meeting.participants],
      visibility: meeting.visibility === 'private' ? 'private' : 'public',
      password: ''
    });
  };

  const saveEditMeeting = async () => {
    if (!editMeeting || editBusy) return;
    if (!editForm.title.trim()) {
      toast('请填写会议主题', undefined, 'danger');
      return;
    }
    setEditBusy(true);
    try {
      await api.patch(`/api/meetings/${editMeeting.id}`, {
        title: editForm.title.trim(),
        start: new Date(editForm.start).toISOString(),
        duration: Number(editForm.duration),
        participants: editForm.participants,
        visibility: editForm.visibility,
        ...(editForm.password.trim() ? { password: editForm.password.trim() } : {})
      });
      setEditMeeting(null);
      await refresh();
      toast('会议已更新', editForm.title.trim(), 'success');
    } catch (error: any) {
      toast('更新失败', error.message, 'danger');
    } finally {
      setEditBusy(false);
    }
  };

  const removeMeeting = (meeting: Meeting) => {
    confirm({
      title: `删除会议「${meeting.title}」？`,
      message: '删除后会议将从所有人列表中移除，房间号立即失效且无法恢复。',
      confirmText: '确认删除',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/meetings/${meeting.id}`);
          await refresh();
          toast('会议已删除', meeting.title, 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const card = (meeting: Meeting) => {
    const host = data.users.find((u) => u.id === meeting.hostId);
    const participants = meeting.participants.map((uid) => data.users.find((u) => u.id === uid)).filter(Boolean);
    const canManage = meeting.hostId === me.id || me.role === 'admin' || me.role === 'exec';
    return (
      <article key={meeting.id} className="meeting-card">
        <div className="between">
          <div className="row" style={{ gap: 6 }}>
            <Tag tone={meeting.status === 'ended' ? 'neutral' : 'acid'}>
              {meeting.status === 'ended' ? '已结束' : meeting.kind === 'call' ? '通话' : '即将开始'}
            </Tag>
            {meeting.kind === 'call' ? <Tag>{meeting.mode === 'audio' ? '语音' : '视频'}</Tag> : null}
            {meeting.hasPassword ? <Tag><Lock size={9} /> 密码</Tag> : null}
          </div>
          <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{meeting.roomCode}</span>
        </div>
        <h3>{meeting.title}</h3>
        <div className="meeting-meta">
          <span><Clock3 size={9} /> {formatTime(meeting.start)} · {meeting.duration} 分钟</span>
          <span><Users size={9} /> {meeting.participants.length} 人</span>
        </div>
        <div className="between">
          <div className="meeting-people">
            {participants.slice(0, 5).map((user) => (
              <Avatar key={user!.id} name={user!.name} id={user!.id} size={24} />
            ))}
          </div>
          <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>{host?.name} 主持</span>
        </div>
        <div className="row" style={{ gap: 6 }}>
          <Btn
            size="sm"
            variant={meeting.status === 'ended' ? 'ghost' : 'primary'}
            icon={<Video size={13} />}
            onClick={() => navigate(`/meetings/${meeting.id}`)}
          >
            {meeting.status === 'ended' ? '查看详情' : meeting.kind === 'call' ? '加入通话' : '进入会议'}
          </Btn>
          <Btn size="sm" variant="quiet" onClick={() => { navigator.clipboard?.writeText(meeting.roomCode); toast('房间号已复制', meeting.roomCode, 'success'); }}>
            <Copy size={12} /> 复制房间号
          </Btn>
          {canManage && meeting.status !== 'ended' && meeting.kind !== 'call' ? (
            <>
              <Btn size="sm" variant="quiet" icon={<Pencil size={12} />} onClick={() => openEditMeeting(meeting)}>编辑</Btn>
              <Btn size="sm" variant="quiet" icon={<Trash2 size={12} />} onClick={() => removeMeeting(meeting)}>删除</Btn>
            </>
          ) : null}
        </div>
      </article>
    );
  };

  return (
    <div className="page">
      <PageHead
        index="11 / MEETING"
        title="会议协同"
        desc="基于 WebRTC 的点对点音视频、屏幕共享、实时转写与本地录制。会议聊天与纪要随会议归档。"
        actions={
          <>
            <Btn size="sm" icon={<KeyRound size={13} />} onClick={() => setJoinOpen(true)}>房间号加入</Btn>
            <Btn variant="primary" size="sm" icon={<CalendarPlus size={14} />} onClick={() => setCreateOpen(true)}>新建会议</Btn>
          </>
        }
      />

      <div className="between" style={{ marginBottom: 14 }}>
        <div className="conv-search" style={{ width: 300 }}>
          <Search size={13} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索会议标题、房间号或主持人"
          />
        </div>
        <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
          {upcoming.length + ended.length} MEETINGS
        </span>
      </div>

      <div className="stat-strip" style={{ marginTop: 0, marginBottom: 22 }}>
        {[
          [upcoming.length, '待开始会议'],
          [data.events.filter((e) => new Date(e.start).toDateString() === new Date().toDateString()).length, '今日日程'],
          [data.meetings.reduce((sum, m) => sum + m.participants.length, 0), '累计参会人次'],
          ['P2P', '通话架构']
        ].map(([value, label]) => (
          <div className="stat-cell" key={String(label)}>
            <b>{value}</b>
            <span>{label}</span>
          </div>
        ))}
      </div>

      {upcoming.length === 0 ? <Empty title="没有待开始的会议" desc="创建一个会议，邀请同事加入" /> : null}
      <div className="meeting-grid">{upcoming.map(card)}</div>

      {ended.length > 0 ? (
        <>
          <div className="section-label" style={{ marginTop: 26 }}>
            <span className="mono">HISTORY / 已结束</span>
            <span className="section-line" />
          </div>
          <div className="meeting-grid">{ended.map(card)}</div>
        </>
      ) : null}

      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="新建会议"
        subtitle="创建后生成房间号，可分享给同事通过房间号加入"
        width={560}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setCreateOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={create}>创建会议</Btn>
          </>
        }
      >
        <Field label="会议主题" required>
          <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="例如：wepo 1.0 发布评审" />
        </Field>
        <div className="profile-edit">
          <Field label="开始时间">
            <Input type="datetime-local" value={form.start} onChange={(event) => setForm((prev) => ({ ...prev, start: event.target.value }))} />
          </Field>
          <Field label="时长（分钟）">
            <Input type="number" value={form.duration} onChange={(event) => setForm((prev) => ({ ...prev, duration: event.target.value }))} />
          </Field>
        </div>
        <Field label="会议密码（可选）" hint="4-20 位，留空则无需密码">
          <Input
            type="password"
            value={form.password}
            maxLength={20}
            onChange={(event) => setForm((prev) => ({ ...prev, password: event.target.value }))}
            placeholder="设置后，非主持人加入时需输入密码"
          />
        </Field>
        <Field label="会议可见性" hint="非公开会议不会出现在会议列表，仅可通过房间号或邀请加入">
          <div className="row" style={{ gap: 8 }}>
            <Btn
              size="sm"
              variant={form.visibility === 'public' ? 'primary' : 'quiet'}
              onClick={() => setForm((prev) => ({ ...prev, visibility: 'public' }))}
            >
              公开会议
            </Btn>
            <Btn
              size="sm"
              variant={form.visibility === 'private' ? 'primary' : 'quiet'}
              onClick={() => setForm((prev) => ({ ...prev, visibility: 'private' }))}
            >
              非公开会议
            </Btn>
          </div>
        </Field>
        <Field label="参会人">
          <div className="conv-search" style={{ marginBottom: 8 }}>
            <Search size={12} />
            <input
              value={participantQuery}
              onChange={(event) => setParticipantQuery(event.target.value)}
              placeholder="搜索姓名或职位后勾选邀请"
            />
          </div>
          <div style={{ maxHeight: 220, overflow: 'auto', border: '1px solid var(--line)' }}>
            {participantCandidates.length === 0 ? (
              <p className="muted" style={{ fontSize: 13, padding: 12 }}>没有匹配的成员</p>
            ) : null}
            {participantCandidates.map((user) => {
              const checked = form.participants.includes(user.id);
              return (
                <button
                  key={user.id}
                  className="member-row"
                  style={{ width: '100%', border: 0, background: checked ? 'var(--paper-2)' : 'transparent', padding: '8px 10px', textAlign: 'left' }}
                  onClick={() =>
                    setForm((prev) => ({
                      ...prev,
                      participants: checked
                        ? prev.participants.filter((uid) => uid !== user.id)
                        : [...prev.participants, user.id]
                    }))
                  }
                >
                  <Avatar name={user.name} id={user.id} size={26} online={user.online} />
                  <div className="grow">
                    <strong>{user.name}</strong>
                    <span>{user.title}</span>
                  </div>
                  <span className={`todo-check${checked ? ' done' : ''}`} style={{ display: 'grid' }}>
                    {checked ? <X size={9} /> : null}
                  </span>
                </button>
              );
            })}
          </div>
          <p className="mono" style={{ fontSize: 11, color: 'var(--faint)', marginTop: 6 }}>
            已选择 {form.participants.length} 人
          </p>
        </Field>
      </Modal>

      <Modal
        open={Boolean(editMeeting)}
        onClose={() => { if (!editBusy) setEditMeeting(null); }}
        title="编辑会议"
        subtitle={editMeeting ? `房间号 ${editMeeting.roomCode} · 修改后将通知参会人` : ''}
        width={560}
        footer={
          <>
            <Btn variant="quiet" disabled={editBusy} onClick={() => setEditMeeting(null)}>取消</Btn>
            <Btn variant="primary" disabled={editBusy} onClick={() => void saveEditMeeting()}>
              {editBusy ? '保存中…' : '保存修改'}
            </Btn>
          </>
        }
      >
        <Field label="会议主题" required>
          <Input value={editForm.title} onChange={(event) => setEditForm((prev) => ({ ...prev, title: event.target.value }))} />
        </Field>
        <div className="profile-edit">
          <Field label="开始时间">
            <Input type="datetime-local" value={editForm.start} onChange={(event) => setEditForm((prev) => ({ ...prev, start: event.target.value }))} />
          </Field>
          <Field label="时长（分钟）">
            <Input type="number" value={editForm.duration} onChange={(event) => setEditForm((prev) => ({ ...prev, duration: event.target.value }))} />
          </Field>
        </div>
        <Field label="会议密码" hint={editMeeting?.hasPassword ? '已有密码，留空保持不变' : '4-20 位，留空则无需密码'}>
          <Input
            type="password"
            value={editForm.password}
            maxLength={20}
            onChange={(event) => setEditForm((prev) => ({ ...prev, password: event.target.value }))}
            placeholder={editMeeting?.hasPassword ? '留空保持不变' : '可选'}
          />
        </Field>
        <Field label="会议可见性">
          <div className="row" style={{ gap: 8 }}>
            <Btn size="sm" variant={editForm.visibility === 'public' ? 'primary' : 'quiet'} onClick={() => setEditForm((prev) => ({ ...prev, visibility: 'public' }))}>公开会议</Btn>
            <Btn size="sm" variant={editForm.visibility === 'private' ? 'primary' : 'quiet'} onClick={() => setEditForm((prev) => ({ ...prev, visibility: 'private' }))}>非公开会议</Btn>
          </div>
        </Field>
        <Field label="参会人" hint={`已选 ${editForm.participants.length} 人`}>
          <div className="conv-search" style={{ marginBottom: 8 }}>
            <Search size={12} />
            <input value={participantQuery} onChange={(event) => setParticipantQuery(event.target.value)} placeholder="搜索姓名或职位后增删参会人" />
          </div>
          <div style={{ maxHeight: 210, overflow: 'auto', border: '1px solid var(--line)' }}>
            {participantCandidates.map((user) => {
              const checked = editForm.participants.includes(user.id);
              const isHost = user.id === editMeeting?.hostId;
              return (
                <button
                  key={user.id}
                  type="button"
                  className="member-row"
                  disabled={isHost}
                  style={{ width: '100%', border: 0, background: checked ? 'var(--paper-2)' : 'transparent', padding: '8px 10px', textAlign: 'left' }}
                  onClick={() => setEditForm((prev) => ({
                    ...prev,
                    participants: checked ? prev.participants.filter((uid) => uid !== user.id) : [...prev.participants, user.id]
                  }))}
                >
                  <Avatar name={user.name} id={user.id} size={26} online={user.online} />
                  <div className="grow">
                    <strong>{user.name}{isHost ? ' · 主持人' : ''}</strong>
                    <span>{user.title}</span>
                  </div>
                  <span className={`todo-check${checked ? ' done' : ''}`} style={{ display: 'grid' }}>
                    {checked ? <X size={9} /> : null}
                  </span>
                </button>
              );
            })}
          </div>
        </Field>
      </Modal>

      <Modal
        open={joinOpen}
        onClose={() => setJoinOpen(false)}
        title="通过房间号加入"
        subtitle="输入会议卡片或邀请通知中的房间号"
        width={440}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setJoinOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={joinByCode}>加入会议</Btn>
          </>
        }
      >
        <Field label="房间号" required>
          <Input
            autoFocus
            value={joinCode}
            onChange={(event) => setJoinCode(event.target.value)}
            onKeyDown={(event) => event.key === 'Enter' && joinByCode()}
            placeholder="例如：WEPO-4302"
          />
        </Field>
        <p className="muted" style={{ fontSize: 13, lineHeight: 1.7 }}>
          只要会议尚未结束，输入房间号即可加入。加入后会出现在参会人列表中，并自动接收会议通知。
        </p>
      </Modal>
    </div>
  );
}

interface MeetingChatItem {
  id: string;
  userId: string;
  name: string;
  text: string;
  at: string;
}

function MeetingRoom({ meeting, password }: { meeting: Meeting; password?: string }) {
  const { data, me, toast, onWsEvent, refresh, confirm } = useApp();
  const navigate = useNavigate();
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const [camOn, setCamOn] = useState(meeting.mode !== 'audio');
  const [micOn, setMicOn] = useState(true);
  const [sharing, setSharing] = useState(false);
  const [shareStream, setShareStream] = useState<MediaStream | null>(null);
  const [recording, setRecording] = useState(false);
  const [transcribing, setTranscribing] = useState(false);
  const [transcriptStatus, setTranscriptStatus] = useState('');
  const [interimText, setInterimText] = useState('');
  const [tab, setTab] = useState<'people' | 'chat' | 'notes'>('people');
  const [chat, setChat] = useState<MeetingChatItem[]>(meeting.chat || []);
  const [chatDraft, setChatDraft] = useState('');
  const [chatSending, setChatSending] = useState(false);
  const [notes, setNotes] = useState(
    () => meeting.notes || localStorage.getItem(`wepo.notes.${meeting.id}`) || ''
  );
  const [notesSaving, setNotesSaving] = useState(false);
  const [elapsed, setElapsed] = useState(0);
  const [mediaError, setMediaError] = useState(false);
  const [inviteOpen, setInviteOpen] = useState(false);
  const [inviteQuery, setInviteQuery] = useState('');

  const videoRef = useRef<HTMLVideoElement>(null);
  const cameraStreamRef = useRef<MediaStream | null>(null);
  const shareStreamRef = useRef<MediaStream | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const recognitionRef = useRef<any>(null);
  const transcribingWantedRef = useRef(false);
  const chatEndRef = useRef<HTMLDivElement>(null);
  const roomId = meeting.status === 'ended' ? null : `meeting-${meeting.id}`;

  const { remoteStreams, states, ended, replaceVideoTrack } = useRtcRoom(roomId, localStream);

  const attach = (stream: MediaStream | null) => {
    if (videoRef.current) videoRef.current.srcObject = stream;
  };

  const stopAllTracks = () => {
    cameraStreamRef.current?.getTracks().forEach((track) => track.stop());
    shareStreamRef.current?.getTracks().forEach((track) => track.stop());
    shareStreamRef.current = null;
    transcribingWantedRef.current = false;
    recognitionRef.current?.stop?.();
    if (recorderRef.current?.state === 'recording') {
      try {
        recorderRef.current.stop();
      } catch {
        /* ignore */
      }
    }
  };

  useEffect(() => {
    if (meeting.status === 'ended') return;
    let cancelled = false;
    api.post(`/api/meetings/${meeting.id}/join`, password ? { password } : undefined).catch(() => undefined);
    const wantsVideo = meeting.mode !== 'audio';
    navigator.mediaDevices
      ?.getUserMedia({ video: wantsVideo, audio: true })
      .then((stream) => {
        if (cancelled) {
          stream.getTracks().forEach((track) => track.stop());
          return;
        }
        cameraStreamRef.current = stream;
        setLocalStream(stream);
        attach(stream);
      })
      .catch(() => {
        setMediaError(true);
        toast('无法访问摄像头或麦克风', '请检查浏览器权限，仍可查看会议聊天与纪要', 'danger');
      });
    const timer = window.setInterval(() => setElapsed((prev) => prev + 1), 1000);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
      stopAllTracks();
    };
  }, [meeting.id]);

  useEffect(() => {
    localStorage.setItem(`wepo.notes.${meeting.id}`, notes);
  }, [notes, meeting.id]);

  useEffect(() => {
    if (videoRef.current) {
      videoRef.current.srcObject = sharing && shareStream ? shareStream : localStream;
    }
  }, [sharing, shareStream, localStream]);

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [chat.length, tab]);

  useEffect(() => {
    if (!ended) return;
    toast('会议已结束', '主持人结束了本次会议', 'default');
    window.setTimeout(() => navigate('/meetings'), 1200);
  }, [ended]);

  useEffect(() => {
    return onWsEvent((event) => {
      if (event.roomId !== roomId) return;
      if (event.type === 'meeting:history') {
        setChat(event.chat || []);
      } else if (event.type === 'meeting:chat') {
        setChat((prev) => (prev.some((item) => item.id === event.message.id) ? prev : [...prev, event.message]));
      }
    });
  }, [roomId, onWsEvent]);

  const toggleMic = () => {
    const track = cameraStreamRef.current?.getAudioTracks()[0];
    if (track) track.enabled = !micOn;
    setMicOn((prev) => !prev);
  };

  const toggleCam = () => {
    const track = cameraStreamRef.current?.getVideoTracks()[0];
    if (!track) return;
    track.enabled = !camOn;
    setCamOn((prev) => !prev);
  };

  const stopShare = () => {
    shareStreamRef.current?.getTracks().forEach((track) => track.stop());
    shareStreamRef.current = null;
    setShareStream(null);
    replaceVideoTrack(cameraStreamRef.current?.getVideoTracks()[0] || null);
    attach(cameraStreamRef.current);
    setSharing(false);
  };

  const shareScreen = async () => {
    if (sharing) {
      stopShare();
      return;
    }
    if (!navigator.mediaDevices?.getDisplayMedia) {
      toast('无法共享', '当前浏览器不支持屏幕共享', 'danger');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getDisplayMedia({ video: true });
      shareStreamRef.current = stream;
      const track = stream.getVideoTracks()[0];
      replaceVideoTrack(track);
      setShareStream(stream);
      attach(stream);
      setSharing(true);
      track.addEventListener('ended', stopShare);
      toast('正在共享屏幕', '再次点击按钮可停止共享', 'success');
    } catch (error: any) {
      if (error?.name === 'NotAllowedError') {
        toast('未开始共享', '你取消了屏幕共享', 'default');
      } else {
        toast('共享失败', error?.message || '浏览器未允许屏幕共享', 'danger');
      }
    }
  };

  const toggleRecording = () => {
    if (recording) {
      recorderRef.current?.stop();
      setRecording(false);
      return;
    }
    const stream = cameraStreamRef.current;
    if (!stream) {
      toast('无法录制', '没有可用的本地音视频流', 'danger');
      return;
    }
    try {
      const recorder = new MediaRecorder(stream, { mimeType: 'video/webm' });
      chunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data.size > 0) chunksRef.current.push(event.data);
      };
      recorder.onstop = () => {
        const blob = new Blob(chunksRef.current, { type: 'video/webm' });
        const url = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.download = `${meeting.title}-${Date.now()}.webm`;
        anchor.click();
        URL.revokeObjectURL(url);
        toast('录制已保存', '本地录制文件已下载', 'success');
      };
      recorder.start();
      recorderRef.current = recorder;
      setRecording(true);
      toast('开始录制', '录制我的摄像头与麦克风', 'default');
    } catch {
      toast('无法录制', '当前浏览器不支持 MediaRecorder', 'danger');
    }
  };

  const toggleTranscription = () => {
    if (transcribing) {
      transcribingWantedRef.current = false;
      recognitionRef.current?.stop?.();
      setTranscribing(false);
      setInterimText('');
      setTranscriptStatus('已停止转写');
      return;
    }
    const Recognition = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition;
    if (!Recognition) {
      toast('无法转写', '当前浏览器不支持语音识别，请使用 Chrome 或 Edge', 'danger');
      setTranscriptStatus('当前浏览器不支持语音识别');
      return;
    }
    const recognition = new Recognition();
    recognition.continuous = true;
    recognition.interimResults = true;
    recognition.lang = 'zh-CN';
    recognition.maxAlternatives = 1;
    recognition.onstart = () => {
      setTranscriptStatus('正在聆听，请开始说话…');
    };
    recognition.onresult = (event: any) => {
      let finalText = '';
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i += 1) {
        const text = event.results[i][0]?.transcript || '';
        if (event.results[i].isFinal) finalText += text;
        else interim += text;
      }
      setInterimText(interim);
      if (finalText) {
        setNotes((prev) => `${prev}${prev && !prev.endsWith('\n') ? '\n' : ''}${finalText}`);
        setTranscriptStatus('正在聆听，识别结果已写入纪要');
      }
    };
    recognition.onerror = (event: any) => {
      const messages: Record<string, string> = {
        'not-allowed': '麦克风未授权，请在浏览器地址栏允许麦克风',
        'service-not-allowed': '浏览器禁止了语音识别服务',
        'audio-capture': '未检测到可用的麦克风',
        'no-speech': '没有检测到语音，请靠近麦克风后重试',
        network: '语音识别服务网络不可用，请检查网络后重试',
        aborted: '转写已中止'
      };
      transcribingWantedRef.current = false;
      setTranscribing(false);
      setInterimText('');
      setTranscriptStatus(messages[event.error] || `转写失败：${event.error}`);
      toast('实时转写中断', messages[event.error] || `浏览器返回 ${event.error}`, 'danger');
    };
    recognition.onend = () => {
      if (transcribingWantedRef.current) {
        window.setTimeout(() => {
          if (!transcribingWantedRef.current) return;
          try {
            recognition.start();
          } catch {
            /* 浏览器可能仍处于停止过程，等待下一次 onend 重试 */
          }
        }, 350);
      } else {
        setTranscribing(false);
      }
    };
    transcribingWantedRef.current = true;
    try {
      recognition.start();
      recognitionRef.current = recognition;
      setTranscribing(true);
      setInterimText('');
      setTranscriptStatus('正在启动语音识别…');
      toast('实时转写已开启', '识别结果会写入会议纪要', 'success');
    } catch (error: any) {
      transcribingWantedRef.current = false;
      setTranscribing(false);
      setTranscriptStatus('语音识别启动失败');
      toast('无法启动转写', error?.message || '浏览器拒绝了语音识别', 'danger');
    }
  };

  const sendChat = async () => {
    const text = chatDraft.trim();
    if (!text || chatSending) return;
    if (meeting.status === 'ended') {
      toast('会议已结束', '无法继续发送会议消息', 'danger');
      return;
    }
    setChatSending(true);
    try {
      const result = await api.post<{ message: MeetingChatItem }>(`/api/meetings/${meeting.id}/chat`, { text });
      setChat((prev) => (prev.some((item) => item.id === result.message.id) ? prev : [...prev, result.message]));
      setChatDraft('');
    } catch (error: any) {
      toast('发送失败', error.message, 'danger');
    } finally {
      setChatSending(false);
    }
  };

  const inviteUser = async (userId: string) => {
    try {
      const result = await api.post<{ added: string[] }>(`/api/meetings/${meeting.id}/invite`, { userIds: [userId] });
      await refresh();
      toast(
        result.added.length > 0 ? '邀请已发送' : '该成员已在会议中',
        result.added.length > 0 ? '对方会在通知中心收到会议邀请' : undefined,
        result.added.length > 0 ? 'success' : 'default'
      );
    } catch (error: any) {
      toast('邀请失败', error.message, 'danger');
    }
  };

  const finishLeave = async () => {
    stopAllTracks();
    if (meeting.kind === 'call' && meeting.hostId === me?.id) {
      try {
        await api.post(`/api/meetings/${meeting.id}/end`);
        await refresh();
      } catch {
        /* 离开房间不应被网络错误阻塞，会议列表会在下次刷新同步。 */
      }
    }
    navigate('/meetings');
  };

  const leave = () => {
    if (meeting.kind === 'call' && meeting.hostId === me?.id) {
      confirm({
        title: '结束通话并离开？',
        message: '你是主持人，离开后本次通话将结束，对方也会被移出房间。结束后无法恢复。',
        confirmText: '结束并离开',
        danger: true,
        onConfirm: finishLeave
      });
      return;
    }
    void finishLeave();
  };

  const endMeeting = () => {
    confirm({
      title: '结束这场会议？',
      message: '结束后所有参会人无法继续发言或重新加入，会议纪要仍可查看。此操作不可撤销。',
      confirmText: '确认结束会议',
      danger: true,
      onConfirm: async () => {
        try {
          await api.post(`/api/meetings/${meeting.id}/end`);
          await refresh();
          toast('会议已结束', undefined, 'success');
        } catch (error: any) {
          toast('结束会议失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const formatElapsed = `${String(Math.floor(elapsed / 60)).padStart(2, '0')}:${String(elapsed % 60).padStart(2, '0')}`;
  const connectedPeers = Object.keys(remoteStreams);
  const invited = meeting.participants
    .filter((uid) => uid !== me?.id && !connectedPeers.includes(uid))
    .map((uid) => data?.users.find((u) => u.id === uid))
    .filter(Boolean);
  const showSelfVideo = Boolean((sharing && shareStream) || (camOn && localStream && !mediaError));

  return (
    <div className="room">
      <ViewTracker type="meeting" id={meeting.id} />
      <div className="room-main">
        <div className="room-top">
          <div className="row" style={{ gap: 10 }}>
            <span className="rail-mark" style={{ width: 26, height: 26, fontSize: 15 }}>W</span>
            <strong>{meeting.title}</strong>
            <Tag tone="acid">{meeting.status === 'ended' ? 'ENDED' : 'LIVE'}</Tag>
          </div>
          <div className="row" style={{ gap: 14 }}>
            <span className="mono">{meeting.roomCode}</span>
            <span className="mono">{formatElapsed}</span>
            <span className="mono"><Users size={10} /> {connectedPeers.length + 1}</span>
          </div>
        </div>

        <div className="room-videos">
          <div className={`video-tile self${showSelfVideo ? '' : ' cam-off'}${sharing ? ' sharing' : ''}`}>
            <video
              ref={videoRef}
              autoPlay
              muted
              playsInline
              style={{ display: showSelfVideo ? 'block' : 'none' }}
            />
            {!showSelfVideo ? (
              <div className="video-fallback">
                <Avatar name={me?.name || '我'} id={me?.id} size={52} />
                <span>{sharing ? '正在准备屏幕共享…' : meeting.mode === 'audio' ? '语音通话' : '摄像头已关闭'}</span>
              </div>
            ) : null}
            <span className="tile-name">
              {me?.name}（我）{sharing ? ' · 正在共享屏幕' : ''}
            </span>
            {sharing ? <span className="share-badge">SCREEN</span> : null}
          </div>

          {connectedPeers.map((userId) => (
            <RemoteVideo
              key={userId}
              stream={remoteStreams[userId]}
              name={data?.users.find((u) => u.id === userId)?.name || '成员'}
              connecting={states[userId] !== 'connected'}
            />
          ))}

          {connectedPeers.length === 0 ? (
            <div className="video-tile waiting-tile">
              <div className="video-fallback">
                <Users size={26} />
                <span>等待其他成员加入 · 房间号 {meeting.roomCode}</span>
              </div>
            </div>
          ) : null}
        </div>

        {mediaError ? (
          <div className="room-alert">摄像头或麦克风不可用，你仍可以查看聊天与纪要。</div>
        ) : null}

        <div className="room-controls">
          <button className={`ctrl${micOn ? '' : ' off'}`} onClick={toggleMic} title="麦克风">
            {micOn ? <Mic size={18} /> : <MicOff size={18} />}
          </button>
          {meeting.mode !== 'audio' ? (
            <button className={`ctrl${camOn ? '' : ' off'}`} onClick={toggleCam} title="摄像头">
              {camOn ? <Video size={18} /> : <VideoOff size={18} />}
            </button>
          ) : null}
          <button className={`ctrl${sharing ? ' off' : ''}`} onClick={shareScreen} title="屏幕共享">
            <MonitorUp size={18} />
          </button>
          <button className={`ctrl${recording ? ' danger' : ''}`} onClick={toggleRecording} title="录制">
            {recording ? <Circle size={16} fill="currentColor" /> : <Circle size={18} />}
          </button>
          <button className={`ctrl${transcribing ? ' off' : ''}`} onClick={toggleTranscription} title="实时转写">
            <Languages size={18} />
          </button>
          <button className="ctrl danger" onClick={leave} title="离开会议">
            <PhoneOff size={18} />
          </button>
        </div>
      </div>

      <aside className="room-side">
        <div className="room-side-head">
          <div>
            <span className="mono" style={{ fontSize: 11, letterSpacing: '0.14em', color: 'rgba(242,240,234,.5)' }}>MEETING</span>
            <strong>{meeting.status === 'ended' ? '会议已结束' : '会议进行中'}</strong>
          </div>
          <span className="mono" style={{ fontSize: 11, color: 'var(--acid)' }}>{formatElapsed}</span>
        </div>

        <div className="room-side-tabs">
          {[
            ['people', '参会人'],
            ['chat', '聊天'],
            ['notes', '纪要']
          ].map(([key, label]) => (
            <button key={key} className={tab === key ? 'active' : ''} onClick={() => setTab(key as typeof tab)}>
              {label}
            </button>
          ))}
        </div>

        {tab === 'people' ? (
          <div className="room-side-body">
            <div className="row" style={{ gap: 9 }}>
              <Avatar name={me?.name || '我'} id={me?.id} size={28} />
              <div className="grow">
                <strong style={{ fontSize: 12 }}>
                  {me?.name}（我 · {meeting.hostId === me?.id ? '主持人' : '参会人'}）
                </strong>
                <div className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>{me?.title}</div>
              </div>
              <Mic size={11} color={micOn ? 'var(--acid)' : 'rgba(242,240,234,.45)'} />
            </div>
            {connectedPeers.map((userId) => {
              const user = data?.users.find((u) => u.id === userId);
              return (
                <div key={userId} className="row" style={{ gap: 9 }}>
                  <Avatar name={user?.name || '成员'} id={userId} size={28} />
                  <div className="grow">
                    <strong style={{ fontSize: 12 }}>{user?.name || '成员'}</strong>
                    <div className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>
                      {states[userId] === 'connected' ? '已连接' : '连接中'}
                    </div>
                  </div>
                  <Mic size={11} color="var(--acid)" />
                </div>
              );
            })}
            {invited.map((user) => (
              <div key={user!.id} className="row" style={{ gap: 9, opacity: 0.55 }}>
                <Avatar name={user!.name} id={user!.id} size={28} />
                <div className="grow">
                  <strong style={{ fontSize: 12 }}>{user!.name}</strong>
                  <div className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>未加入</div>
                </div>
              </div>
            ))}
            {meeting.status !== 'ended' ? (
              <div className="room-invite">
                <Btn size="sm" variant="quiet" icon={<UserPlus size={12} />} onClick={() => setInviteOpen((prev) => !prev)}>
                  {inviteOpen ? '收起邀请' : '邀请参会人'}
                </Btn>
                {inviteOpen ? (
                  <>
                    <div className="room-invite-search">
                      <Search size={11} />
                      <input
                        value={inviteQuery}
                        onChange={(event) => setInviteQuery(event.target.value)}
                        placeholder="搜索姓名或职位后邀请"
                      />
                    </div>
                    <div className="room-invite-list">
                      {(data?.users || []).filter(
                        (user) =>
                          user.role !== 'bot' &&
                          !meeting.participants.includes(user.id) &&
                          (!inviteQuery.trim() ||
                            user.name.includes(inviteQuery.trim()) ||
                            user.title.includes(inviteQuery.trim()))
                      ).length === 0 ? (
                        <span className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>没有可邀请的成员</span>
                      ) : null}
                      {(data?.users || [])
                        .filter(
                          (user) =>
                            user.role !== 'bot' &&
                            !meeting.participants.includes(user.id) &&
                            (!inviteQuery.trim() ||
                              user.name.includes(inviteQuery.trim()) ||
                              user.title.includes(inviteQuery.trim()))
                        )
                        .map((user) => (
                          <div key={user.id} className="row" style={{ gap: 9 }}>
                            <Avatar name={user.name} id={user.id} size={26} />
                            <div className="grow">
                              <strong style={{ fontSize: 12 }}>{user.name}</strong>
                              <div className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>{user.title}</div>
                            </div>
                            <Btn size="sm" variant="quiet" onClick={() => inviteUser(user.id)}>邀请</Btn>
                          </div>
                        ))}
                    </div>
                  </>
                ) : null}
              </div>
            ) : null}
            {meeting.hostId === me?.id ? (
              <Btn size="sm" variant="danger" onClick={endMeeting}>
                结束会议
              </Btn>
            ) : null}
          </div>
        ) : tab === 'chat' ? (
          <>
            <div className="room-side-body">
              {chat.length === 0 ? <span className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>还没有消息</span> : null}
              {chat.map((item) => (
                <div key={item.id} className="room-msg">
                  <strong>{item.name} · {new Date(item.at).toLocaleTimeString('zh-CN', { hour12: false })}</strong>
                  <p>{item.text}</p>
                </div>
              ))}
              <div ref={chatEndRef} />
            </div>
            <div className="room-composer">
              <input
                value={chatDraft}
                disabled={meeting.status === 'ended'}
                onChange={(event) => setChatDraft(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault();
                    sendChat();
                  }
                }}
                placeholder={meeting.status === 'ended' ? '会议已结束，无法发送消息' : '发送会议消息…'}
              />
              <button onClick={sendChat} disabled={chatSending || meeting.status === 'ended' || !chatDraft.trim()}>
                <Send size={13} />
              </button>
            </div>
          </>
        ) : (
          <div className="room-side-body">
            <div className="row" style={{ gap: 6 }}>
              <Tag tone={transcribing ? 'acid' : 'neutral'}>{transcribing ? '转写中' : '未转写'}</Tag>
              <Btn size="sm" variant="quiet" onClick={toggleTranscription}>
                {transcribing ? '停止转写' : '开始实时转写'}
              </Btn>
            </div>
            {transcriptStatus ? (
              <span className="mono room-transcript-status">{transcriptStatus}</span>
            ) : null}
            {interimText ? <div className="room-interim">{interimText}</div> : null}
            <textarea
              value={notes}
              onChange={(event) => setNotes(event.target.value)}
              placeholder="会议纪要、决策与待办…"
              style={{
                width: '100%',
                minHeight: 320,
                background: 'transparent',
                border: '1px solid rgba(242,240,234,.18)',
                color: '#f2f0ea',
                padding: 10,
                fontSize: 13,
                lineHeight: 1.8,
                resize: 'vertical',
                outline: 'none'
              }}
            />
            <div className="row" style={{ gap: 8 }}>
              <Btn
                size="sm"
                variant="primary"
                icon={<MessageSquare size={12} />}
                disabled={notesSaving}
                onClick={async () => {
                  setNotesSaving(true);
                  try {
                    await api.post(`/api/meetings/${meeting.id}/notes`, { notes });
                    localStorage.setItem(`wepo.notes.${meeting.id}`, notes);
                    await refresh();
                    toast('纪要已保存', '已随会议归档', 'success');
                  } catch (error: any) {
                    toast('保存失败', error.message, 'danger');
                  } finally {
                    setNotesSaving(false);
                  }
                }}
              >
                {notesSaving ? '保存中…' : '保存纪要'}
              </Btn>
              <span className="mono" style={{ fontSize: 11, color: 'rgba(242,240,234,.45)' }}>
                草稿自动保存在本机
              </span>
            </div>
          </div>
        )}
      </aside>
    </div>
  );
}

function RemoteVideo({ stream, name, connecting }: { stream: MediaStream; name: string; connecting: boolean }) {
  const ref = useRef<HTMLVideoElement>(null);
  useEffect(() => {
    if (ref.current) ref.current.srcObject = stream;
  }, [stream]);
  return (
    <div className="video-tile">
      <video ref={ref} autoPlay playsInline />
      <span className="tile-name">{name}{connecting ? ' · 连接中' : ''}</span>
    </div>
  );
}
