import { useState } from 'react';
import { CalendarPlus, Check, Clock3, MapPin, Pencil, Plus, Search, Trash2, Users } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import type { EventItem } from '../types';
import { Btn, Empty, Field, Input, Modal, PageHead, SectionLabel, Tabs, Tag } from '../components/UI';
import { dateKey, daysInMonth, formatTime, startWeekday, toLocalInput, WEEKDAYS } from '../utils';

export default function CalendarPage() {
  const { data, me, refresh, toast, confirm } = useApp();
  const [month, setMonth] = useState(() => new Date());
  const [selected, setSelected] = useState(() => dateKey());
  const [eventQuery, setEventQuery] = useState('');
  const [eventOpen, setEventOpen] = useState(false);
  const [editingEvent, setEditingEvent] = useState<EventItem | null>(null);
  const [eventBusy, setEventBusy] = useState(false);
  const [todoDraft, setTodoDraft] = useState('');
  const [todoPriority, setTodoPriority] = useState<'high' | 'medium' | 'low'>('medium');
  const [todoDue, setTodoDue] = useState(() => toLocalInput(new Date(Date.now() + 24 * 3600_000)).slice(0, 10));
  const [mobileTab, setMobileTab] = useState<'calendar' | 'agenda'>('calendar');
  const [form, setForm] = useState({
    title: '',
    start: toLocalInput(new Date(Date.now() + 3600_000)),
    duration: '60',
    location: '',
    attendees: [] as string[]
  });

  if (!data || !me) return null;

  const year = month.getFullYear();
  const monthIndex = month.getMonth();
  const total = daysInMonth(year, monthIndex);
  const offset = startWeekday(year, monthIndex);
  const today = dateKey();

  const eventsOf = (key: string) =>
    data.events
      .filter((event) => dateKey(new Date(event.start)) === key)
      .sort((a, b) => new Date(a.start).getTime() - new Date(b.start).getTime());

  const selectedEvents = eventsOf(selected);
  const todos = data.todos;
  const openTodos = todos.filter((t) => !t.done);
  const keyword = eventQuery.trim().toLowerCase();
  const matchedEvents = keyword
    ? data.events
        .filter(
          (event) =>
            event.title.toLowerCase().includes(keyword) ||
            event.location.toLowerCase().includes(keyword)
        )
        .sort((a, b) => new Date(a.start).getTime() - new Date(b.start).getTime())
        .slice(0, 8)
    : [];
  const matchedTodos = keyword
    ? todos.filter((todo) => todo.title.toLowerCase().includes(keyword)).slice(0, 5)
    : [];

  const jumpTo = (value: string) => {
    const date = new Date(value);
    setMonth(new Date(date.getFullYear(), date.getMonth(), 1));
    setSelected(dateKey(date));
    setEventQuery('');
  };

  const openCreateEvent = () => {
    setEditingEvent(null);
    setForm({ title: '', start: toLocalInput(new Date(Date.now() + 3600_000)), duration: '60', location: '', attendees: [me.id] });
    setEventOpen(true);
  };

  const openEditEvent = (event: EventItem) => {
    const start = new Date(event.start);
    const duration = Math.max(15, Math.round((new Date(event.end).getTime() - start.getTime()) / 60000));
    setEditingEvent(event);
    setForm({
      title: event.title,
      start: toLocalInput(start),
      duration: String(duration),
      location: event.location || '',
      attendees: event.attendees?.length ? [...event.attendees] : [me.id]
    });
    setEventOpen(true);
  };

  const saveEvent = async () => {
    if (!form.title.trim() || eventBusy) {
      if (!form.title.trim()) toast('请填写日程标题', undefined, 'danger');
      return;
    }
    setEventBusy(true);
    try {
      const start = new Date(form.start);
      const end = new Date(start.getTime() + Number(form.duration) * 60000);
      const payload = {
        title: form.title,
        start: start.toISOString(),
        end: end.toISOString(),
        location: form.location,
        attendees: form.attendees.length ? form.attendees : [me.id]
      };
      if (editingEvent) await api.patch(`/api/events/${editingEvent.id}`, payload);
      else await api.post('/api/events', payload);
      setEventOpen(false);
      setEditingEvent(null);
      setForm({ title: '', start: toLocalInput(new Date(Date.now() + 3600_000)), duration: '60', location: '', attendees: [] });
      await refresh();
      setSelected(dateKey(start));
      toast(editingEvent ? '日程已更新' : '日程已创建', form.title, 'success');
    } catch (error: any) {
      toast(editingEvent ? '更新失败' : '创建失败', error.message, 'danger');
    } finally {
      setEventBusy(false);
    }
  };

  const removeEvent = (event: EventItem) => {
    confirm({
      title: '删除这条日程？',
      message: `「${event.title}」将从所有参与人的日历中移除，删除后无法恢复。已关联的会议、待办不会被删除。`,
      confirmText: '确认删除日程',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/events/${event.id}`);
          await refresh();
          toast('日程已删除', event.title, 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const addTodo = async () => {
    if (!todoDraft.trim()) return;
    try {
      const due = todoDue ? new Date(`${todoDue}T18:00:00`).toISOString() : new Date().toISOString();
      await api.post('/api/todos', {
        title: todoDraft.trim(),
        due,
        priority: todoPriority,
        related: '日程'
      });
      setTodoDraft('');
      setTodoPriority('medium');
      await refresh();
      toast('待办已添加', undefined, 'success');
    } catch (error: any) {
      toast('添加失败', error.message, 'danger');
    }
  };

  const updateTodoPriority = async (id: string, priority: string) => {
    try {
      await api.patch(`/api/todos/${id}`, { priority });
      await refresh();
    } catch (error: any) {
      toast('更新优先级失败', error.message, 'danger');
    }
  };

  const priorityLabel = (priority: string) =>
    priority === 'high' ? '高' : priority === 'low' ? '低' : '中';
  const priorityTone = (priority: string) =>
    priority === 'high' ? 'danger' : priority === 'low' ? 'neutral' : 'acid';

  const toggleTodo = async (id: string, done: boolean) => {
    try {
      await api.patch(`/api/todos/${id}`, { done });
      await refresh();
      toast(done ? '待办已完成' : '待办已重新打开', undefined, 'success');
    } catch (error: any) {
      toast('更新失败', error.message, 'danger');
    }
  };

  const removeTodo = (todo: { id: string; title: string }) => {
    confirm({
      title: '删除这条待办？',
      message: `「${todo.title}」删除后无法恢复。若只是暂时不处理，可保留为未完成。`,
      confirmText: '确认删除',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/todos/${todo.id}`);
          await refresh();
          toast('待办已删除', undefined, 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  return (
    <div className={`page cal-tab-${mobileTab}`}>
      <PageHead
        index="10 / CALENDAR"
        title="日程与待办"
        desc="个人与部门日历、会议室联动、任务待办统一管理。会议可一键转为待办，事项完成后自动归档。"
        actions={<Btn variant="primary" size="sm" icon={<CalendarPlus size={14} />} onClick={openCreateEvent}>新建日程</Btn>}
      />

      <div className="between" style={{ marginBottom: 14 }}>
        <div className="conv-search" style={{ width: 300 }}>
          <Search size={13} />
          <input
            value={eventQuery}
            onChange={(event) => setEventQuery(event.target.value)}
            placeholder="搜索日程标题、地点或待办"
          />
        </div>
        <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
          {eventQuery ? `${matchedEvents.length + matchedTodos.length} RESULTS` : `${data.events.length} EVENTS`}
        </span>
      </div>

      {keyword ? (
        <div className="card" style={{ marginBottom: 14, display: 'grid', gap: 2 }}>
          {matchedEvents.length === 0 && matchedTodos.length === 0 ? (
            <span className="muted" style={{ fontSize: 13 }}>没有匹配的日程或待办</span>
          ) : null}
          {matchedEvents.map((event) => (
            <button
              key={event.id}
              className="agenda-item"
              style={{ border: 0, background: 'transparent', textAlign: 'left', width: '100%' }}
              onClick={() => jumpTo(event.start)}
            >
              <span className="agenda-time">{new Date(event.start).toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' })}</span>
              <div>
                <strong>{event.title}</strong>
                <span>{formatTime(event.start)} · {event.location || '未设置地点'}</span>
              </div>
            </button>
          ))}
          {matchedTodos.map((todo) => (
            <button
              key={todo.id}
              className="agenda-item"
              style={{ border: 0, background: 'transparent', textAlign: 'left', width: '100%' }}
              onClick={() => jumpTo(todo.due)}
            >
              <span className="agenda-time">待办</span>
              <div>
                <strong>{todo.title}</strong>
                <span>{new Date(todo.due).toLocaleDateString('zh-CN')} · {todo.related}</span>
              </div>
            </button>
          ))}
        </div>
      ) : null}

      <div className="page-tabs">
        <Tabs
          items={[
            { key: 'calendar', label: '日历' },
            { key: 'agenda', label: '日程与待办' }
          ]}
          value={mobileTab}
          onChange={(key) => setMobileTab(key as 'calendar' | 'agenda')}
        />
      </div>

      <div className="calendar-layout">
        <div className="month-card">
          <div className="month-head">
            <div className="row" style={{ gap: 10 }}>
              <strong>{year}.{String(monthIndex + 1).padStart(2, '0')}</strong>
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>CALENDAR</span>
            </div>
            <div className="row" style={{ gap: 2 }}>
              <Btn size="sm" variant="quiet" onClick={() => setMonth(new Date(year, monthIndex - 1, 1))}>←</Btn>
              <Btn size="sm" variant="quiet" onClick={() => { setMonth(new Date()); setSelected(today); }}>今天</Btn>
              <Btn size="sm" variant="quiet" onClick={() => setMonth(new Date(year, monthIndex + 1, 1))}>→</Btn>
            </div>
          </div>
          <div className="month-weekdays">
            {WEEKDAYS.map((day) => <span key={day}>{day}</span>)}
          </div>
          <div className="month-grid">
            {Array.from({ length: offset }).map((_, index) => (
              <div key={`blank-${index}`} className="day-cell other" />
            ))}
            {Array.from({ length: total }).map((_, index) => {
              const day = index + 1;
              const key = `${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
              const dayEvents = eventsOf(key);
              return (
                <div
                  key={key}
                  className={`day-cell${key === today ? ' today' : ''}`}
                  style={{ background: key === selected ? 'var(--paper-2)' : undefined, cursor: 'pointer' }}
                  onClick={() => setSelected(key)}
                >
                  <span className="num">{day}</span>
                  {dayEvents.slice(0, 3).map((event) => (
                    <button key={event.id} className="event-chip" title={event.title}>
                      {formatTime(event.start)} {event.title}
                    </button>
                  ))}
                  {dayEvents.length > 3 ? <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>+{dayEvents.length - 3}</span> : null}
                </div>
              );
            })}
          </div>
        </div>

        <aside style={{ display: 'grid', gap: 14 }}>
          <div className="card">
            <div className="between">
              <div>
                <span className="eyebrow">AGENDA</span>
                <strong style={{ display: 'block', fontSize: 17, marginTop: 2 }}>
                  {new Date(selected).toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' })}
                </strong>
              </div>
              <Tag tone="acid">{selectedEvents.length} 场</Tag>
            </div>
            <div style={{ marginTop: 10 }}>
              {selectedEvents.length === 0 ? (
                <Empty title="这一天没有安排" desc="点击「新建日程」添加" />
              ) : (
                selectedEvents.map((event: EventItem) => (
                  <div key={event.id} className="agenda-item">
                    <span className="agenda-time">{formatTime(event.start)}</span>
                    <div className="grow">
                      <strong>{event.title}</strong>
                      <span><MapPin size={9} /> {event.location || '未设置地点'} · {event.attendees.length} 人</span>
                    </div>
                    {(event.ownerId === me.id || me.role === 'admin' || me.role === 'exec') ? (
                      <div className="row" style={{ gap: 2 }}>
                        <button className="icon-btn" aria-label="编辑日程" onClick={() => openEditEvent(event)}>
                          <Pencil size={12} />
                        </button>
                        <button className="icon-btn" aria-label="删除日程" onClick={() => removeEvent(event)}>
                          <Trash2 size={12} />
                        </button>
                      </div>
                    ) : null}
                  </div>
                ))
              )}
            </div>
          </div>

          <div className="card">
            <SectionLabel index="B">待办清单</SectionLabel>
            <div className="comment-form" style={{ marginTop: 0, marginBottom: 8, flexWrap: 'wrap' }}>
              <input
                value={todoDraft}
                onChange={(event) => setTodoDraft(event.target.value)}
                onKeyDown={(event) => event.key === 'Enter' && addTodo()}
                placeholder="添加一项待办…"
                style={{ flex: '1 1 150px' }}
              />
              <select
                className="role-select"
                value={todoPriority}
                onChange={(event) => setTodoPriority(event.target.value as 'high' | 'medium' | 'low')}
                title="待办优先级"
              >
                <option value="high">高优先级</option>
                <option value="medium">中优先级</option>
                <option value="low">低优先级</option>
              </select>
              <input
                type="date"
                className="role-select"
                value={todoDue}
                onChange={(event) => setTodoDue(event.target.value)}
                title="截止日期"
                style={{ width: 128 }}
              />
              <Btn size="sm" icon={<Plus size={12} />} onClick={addTodo}>添加</Btn>
            </div>
            {openTodos.length === 0 ? (
              <p className="muted" style={{ fontSize: 13 }}>今天的待办都完成了。</p>
            ) : (
              openTodos
                .slice()
                .sort((a, b) => {
                  const order: Record<string, number> = { high: 0, medium: 1, low: 2 };
                  const diff = (order[a.priority] ?? 1) - (order[b.priority] ?? 1);
                  if (diff !== 0) return diff;
                  return new Date(a.due).getTime() - new Date(b.due).getTime();
                })
                .map((todo) => (
                <div key={todo.id} className="todo-item">
                  <button className="todo-check" onClick={() => toggleTodo(todo.id, true)} aria-label="完成">
                    <Check size={9} />
                  </button>
                  <div className="grow">
                    <strong>{todo.title}</strong>
                    <span><Clock3 size={8} /> {new Date(todo.due).toLocaleDateString('zh-CN')} · {todo.related}</span>
                  </div>
                  {todo.priority === 'high' ? <Tag tone="danger">紧急</Tag> : null}
                  {todo.priority === 'low' ? <Tag>低</Tag> : null}
                  <select
                    className="role-select"
                    style={{ width: 66 }}
                    value={todo.priority || 'medium'}
                    title="调整优先级"
                    onChange={(event) => void updateTodoPriority(todo.id, event.target.value)}
                  >
                    <option value="high">高</option>
                    <option value="medium">中</option>
                    <option value="low">低</option>
                  </select>
                  <button className="icon-btn" aria-label="删除待办" onClick={() => removeTodo(todo)}>
                    <Trash2 size={12} />
                  </button>
                </div>
              ))
            )}
            {todos.filter((t) => t.done).map((todo) => (
              <div key={todo.id} className="todo-item" style={{ opacity: 0.68 }}>
                <button className="todo-check" onClick={() => toggleTodo(todo.id, false)} aria-label="重新打开">
                  <Check size={9} />
                </button>
                <div className="grow">
                  <strong style={{ textDecoration: 'line-through' }}>{todo.title}</strong>
                  <span>已完成 · {new Date(todo.due).toLocaleDateString('zh-CN')}</span>
                </div>
                <button className="icon-btn" aria-label="删除已完成待办" onClick={() => removeTodo(todo)}>
                  <Trash2 size={12} />
                </button>
              </div>
            ))}
          </div>

          <div className="card">
            <SectionLabel index="C">今日概览</SectionLabel>
            <div className="side-stat"><span>今日日程</span><b>{eventsOf(today).length}</b></div>
            <div className="side-stat"><span>未完成待办</span><b>{openTodos.length}</b></div>
            <div className="side-stat"><span>会议时长</span><b>{eventsOf(today).reduce((sum, event) => sum + (new Date(event.end).getTime() - new Date(event.start).getTime()) / 60000, 0)} 分</b></div>
          </div>
        </aside>
      </div>

      <Modal
        open={eventOpen}
        onClose={() => { if (!eventBusy) setEventOpen(false); }}
        title={editingEvent ? '编辑日程' : '新建日程'}
        subtitle={editingEvent ? '修改后会立即同步到参与人的日历' : '创建后可邀请参会人并同步到日历'}
        width={540}
        footer={
          <>
            <Btn variant="quiet" disabled={eventBusy} onClick={() => setEventOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={eventBusy} onClick={saveEvent}>{eventBusy ? '保存中…' : editingEvent ? '保存修改' : '创建日程'}</Btn>
          </>
        }
      >
        <Field label="日程标题" required>
          <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="例如：产品与设计评审" />
        </Field>
        <div className="profile-edit">
          <Field label="开始时间">
            <Input type="datetime-local" value={form.start} onChange={(event) => setForm((prev) => ({ ...prev, start: event.target.value }))} />
          </Field>
          <Field label="时长（分钟）">
            <Input type="number" value={form.duration} onChange={(event) => setForm((prev) => ({ ...prev, duration: event.target.value }))} />
          </Field>
        </div>
        <Field label="地点">
          <Input value={form.location} onChange={(event) => setForm((prev) => ({ ...prev, location: event.target.value }))} placeholder="会议室 A / 线上" />
        </Field>
        <Field label="参会人" hint={`已选 ${form.attendees.length} 人`}>
          <div className="attendee-picker">
            {data.users
              .filter((user) => user.role !== 'bot')
              .map((user) => {
                const checked = form.attendees.includes(user.id);
                return (
                  <button
                    key={user.id}
                    type="button"
                    className={`attendee-chip${checked ? ' checked' : ''}`}
                    onClick={() => setForm((prev) => ({
                      ...prev,
                      attendees: prev.attendees.includes(user.id)
                        ? prev.attendees.filter((id) => id !== user.id)
                        : [...prev.attendees, user.id]
                    }))}
                  >
                    <span className="attendee-chip-box">{checked ? <Check size={9} /> : null}</span>
                    <span>{user.name}</span>
                    <em>{user.title}</em>
                  </button>
                );
              })}
          </div>
        </Field>
        <p className="muted" style={{ fontSize: 12, lineHeight: 1.7 }}>
          <Users size={10} /> 可多选参会人；保存后会同步到所有参与人的日历，被邀请成员可在日程中看到该安排。
        </p>
      </Modal>
    </div>
  );
}
