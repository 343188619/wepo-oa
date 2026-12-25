import { useEffect, useState } from 'react';
import { Check, Clock3, MapPin, RefreshCw, Search, ShieldCheck } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Btn, Card, PageHead, SectionLabel, Tabs, Tag } from '../components/UI';
import { dateKey, daysInMonth, startWeekday, WEEKDAYS } from '../utils';

export default function Attendance() {
  const { data, me, refresh, toast } = useApp();
  const [now, setNow] = useState(new Date());
  const [month, setMonth] = useState(() => new Date());
  const [busy, setBusy] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const [recordQuery, setRecordQuery] = useState('');
  const [recordStatus, setRecordStatus] = useState('all');
  const [mobileTab, setMobileTab] = useState<'clock' | 'records'>('clock');

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  if (!data || !me) return null;

  const records = data.attendance;
  const today = dateKey(now);
  const todayRecord = records.find((r) => r.date === today);
  const clockedIn = Boolean(todayRecord?.clockIn);
  const clockedOut = Boolean(todayRecord?.clockOut);

  const clock = async (type: 'in' | 'out', field = false) => {
    setBusy(true);
    try {
      let position: GeolocationPosition | null = null;
      try {
        position = await new Promise<GeolocationPosition>((resolve, reject) => {
          navigator.geolocation.getCurrentPosition(resolve, reject, {
            enableHighAccuracy: true,
            timeout: 10000,
            maximumAge: 0
          });
        });
      } catch {
        if (!field) {
          toast('定位失败', '无法获取当前位置，可使用外勤打卡', 'danger');
          return;
        }
      }
      const result = await api.post<{ record: any; distance: number | null }>('/api/attendance/clock', {
        type,
        field,
        latitude: position?.coords.latitude,
        longitude: position?.coords.longitude,
        accuracy: position?.coords.accuracy
      });
      await refresh();
      toast(
        type === 'in' ? '上班打卡成功' : '下班打卡成功',
        `${result.record.clockIn || result.record.clockOut} · ${result.record.location}`,
        'success'
      );
    } catch (error: any) {
      toast('打卡失败', error.message, 'danger');
    } finally {
      setBusy(false);
    }
  };

  const year = month.getFullYear();
  const monthIndex = month.getMonth();
  const totalDays = daysInMonth(year, monthIndex);
  const offset = startWeekday(year, monthIndex);

  const monthRecords = records.filter((r) => {
    const d = new Date(r.date);
    return d.getFullYear() === year && d.getMonth() === monthIndex;
  });

  const stats = (() => {
    const work = monthRecords.filter((r) => r.status !== '休息');
    const normal = work.filter((r) => r.status === '正常' || r.status === '打卡中').length;
    const late = work.filter((r) => r.status === '迟到').length;
    const rest = monthRecords.filter((r) => r.status === '休息').length;
    const durations = work
      .filter((r) => r.clockIn && r.clockOut)
      .map((r) => {
        const [inH, inM] = r.clockIn!.split(':').map(Number);
        const [outH, outM] = r.clockOut!.split(':').map(Number);
        return outH + outM / 60 - (inH + inM / 60);
      });
    const avg = durations.length ? durations.reduce((a, b) => a + b, 0) / durations.length : 0;
    return { normal, late, rest, avg: avg.toFixed(1), days: work.length };
  })();

  const selectedRecord = selected ? records.find((r) => r.date === selected) : null;
  const filteredRecords = monthRecords
    .filter((record) => recordStatus === 'all' || record.status === recordStatus)
    .filter((record) => !recordQuery.trim() || record.date.includes(recordQuery.trim()))
    .sort((a, b) => b.date.localeCompare(a.date));

  return (
    <div className={`page att-tab-${mobileTab}`}>
      <PageHead
        index="05 / ATTENDANCE"
        title="考勤管理"
        desc="GPS、Wi-Fi、蓝牙与人脸多方式打卡，异常自动进入审批流。考勤数据与请假、加班、薪酬联动。"
        actions={<Tag tone="acid">本月出勤 {stats.normal} 天</Tag>}
      />

      <div className="page-tabs">
        <Tabs
          items={[
            { key: 'clock', label: '打卡' },
            { key: 'records', label: '打卡记录' }
          ]}
          value={mobileTab}
          onChange={(key) => setMobileTab(key as 'clock' | 'records')}
        />
      </div>

      <div className="att-clock">
        <section className="clock-hero">
        <div>
          <span className="eyebrow">LIVE CLOCK · {now.toLocaleDateString('zh-CN', { weekday: 'long' })}</span>
          <div className="clock-time">
            {now.toLocaleTimeString('zh-CN', { hour12: false, hour: '2-digit', minute: '2-digit', second: '2-digit' })}
          </div>
          <div className="clock-sub">
            <span>工作班次 09:00 — 18:00</span>
            <span><MapPin size={10} /> 重庆总部 · 18F</span>
            <span><ShieldCheck size={10} /> 定位校验已开启</span>
          </div>
          <div className="row" style={{ gap: 14, marginTop: 14 }}>
            <span className="mono" style={{ fontSize: 12, color: 'var(--muted)' }}>
              上班 {todayRecord?.clockIn || '--:--'}
            </span>
            <span className="mono" style={{ fontSize: 12, color: 'var(--muted)' }}>
              下班 {todayRecord?.clockOut || '--:--'}
            </span>
            <Tag tone={todayRecord?.status === '迟到' ? 'danger' : 'ok'}>
              {todayRecord?.status || '未打卡'}
            </Tag>
          </div>
        </div>
        <div style={{ display: 'grid', gap: 8, justifyItems: 'center' }}>
          <button
            className="clock-btn"
            disabled={busy || clockedOut}
            onClick={() => clock(clockedIn ? 'out' : 'in')}
          >
            {clockedOut ? (
              <>
                <Check size={20} />
                今日完成
                <small>{todayRecord?.clockOut}</small>
              </>
            ) : clockedIn ? (
              <>
                <Clock3 size={20} />
                下班打卡
                <small>GPS</small>
              </>
            ) : (
              <>
                <Clock3 size={20} />
                上班打卡
                <small>GPS</small>
              </>
            )}
          </button>
          <Btn size="sm" variant="quiet" onClick={() => clock(clockedIn ? 'out' : 'in', true)} disabled={busy || clockedOut}>
            外勤{clockedIn ? '下班' : '上班'}打卡
          </Btn>
        </div>
      </section>

      <div className="att-grid">
        <div className="cal-card">
          <div className="cal-head">
            <div className="row" style={{ gap: 8 }}>
              <strong>{year} 年 {monthIndex + 1} 月</strong>
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>ATTENDANCE</span>
            </div>
            <div className="row" style={{ gap: 2 }}>
              <Btn size="sm" variant="quiet" onClick={() => setMonth(new Date(year, monthIndex - 1, 1))}>←</Btn>
              <Btn size="sm" variant="quiet" onClick={() => setMonth(new Date())}>本月</Btn>
              <Btn size="sm" variant="quiet" onClick={() => setMonth(new Date(year, monthIndex + 1, 1))}>→</Btn>
            </div>
          </div>
          <div className="cal-weekdays">
            {WEEKDAYS.map((day) => <span key={day}>{day}</span>)}
          </div>
          <div className="cal-grid">
            {Array.from({ length: offset }).map((_, index) => (
              <div key={`blank-${index}`} className="cal-cell other" />
            ))}
            {Array.from({ length: totalDays }).map((_, index) => {
              const day = index + 1;
              const key = `${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
              const record = monthRecords.find((r) => r.date === key);
              const isToday = key === today;
              return (
                <button
                  key={key}
                  className={`cal-cell${isToday ? ' today' : ''}`}
                  style={{ border: '0', borderRight: '1px solid var(--line)', borderBottom: '1px solid var(--line)', background: selected === key ? 'var(--paper-2)' : 'transparent' }}
                  onClick={() => setSelected(key)}
                >
                  <span className="num">{day}</span>
                  {record ? (
                    <span className={`mark ${record.status === '迟到' ? 'mark-late' : record.status === '休息' ? 'mark-off' : 'mark-normal'}`}>
                      {record.status === '打卡中' ? '进行中' : record.status}
                    </span>
                  ) : null}
                </button>
              );
            })}
          </div>
        </div>

        <div>
          <div className="att-summary">
            {[
              [stats.normal, '正常出勤'],
              [stats.late, '迟到次数'],
              [stats.rest, '休息天数'],
              [`${stats.avg}h`, '平均工时']
            ].map(([value, label]) => (
              <div className="att-summary-cell" key={String(label)}>
                <b>{value}</b>
                <span>{label}</span>
              </div>
            ))}
          </div>

          <Card className="" >
            <SectionLabel index="A">打卡详情</SectionLabel>
            {selectedRecord ? (
              <div className="profile-rows" style={{ marginTop: 0 }}>
                <div className="profile-row"><span>日期</span><strong>{selectedRecord.date}</strong></div>
                <div className="profile-row"><span>上班</span><strong>{selectedRecord.clockIn || '—'}</strong></div>
                <div className="profile-row"><span>下班</span><strong>{selectedRecord.clockOut || '—'}</strong></div>
                <div className="profile-row"><span>状态</span><strong>{selectedRecord.status}</strong></div>
                <div className="profile-row"><span>方式</span><strong>{selectedRecord.method || '—'}</strong></div>
                <div className="profile-row"><span>地点</span><strong>{selectedRecord.location || '—'}</strong></div>
              </div>
            ) : (
              <p className="muted" style={{ fontSize: 13, lineHeight: 1.7 }}>
                点击日历中的日期查看打卡明细。迟到、缺卡会在当天自动生成补卡待办。
              </p>
            )}
          </Card>

          <Card className="card" >
            <SectionLabel index="B">考勤规则</SectionLabel>
            <div className="profile-rows" style={{ marginTop: 0 }}>
              <div className="profile-row"><span>班次</span><strong>固定班 09:00 — 18:00</strong></div>
              <div className="profile-row"><span>打卡范围</span><strong>办公区 500 米（GPS）</strong></div>
              <div className="profile-row"><span>有效方式</span><strong>GPS 定位 / 外勤</strong></div>
              <div className="profile-row"><span>异常处理</span><strong>自动触发补卡审批</strong></div>
            </div>
            <Btn size="sm" variant="quiet" icon={<RefreshCw size={12} />} onClick={() => refresh()}>刷新考勤数据</Btn>
          </Card>
        </div>
      </div>
      </div>

      <div className="att-records">
        <SectionLabel index="03">本月打卡记录</SectionLabel>
      <div className="row" style={{ gap: 8, marginBottom: 10, flexWrap: 'wrap' }}>
        <div className="conv-search" style={{ width: 240 }}>
          <Search size={13} />
          <input
            value={recordQuery}
            onChange={(event) => setRecordQuery(event.target.value)}
            placeholder="按日期搜索，例如 12-03"
          />
        </div>
        <select className="role-select" value={recordStatus} onChange={(event) => setRecordStatus(event.target.value)}>
          <option value="all">全部状态</option>
          <option value="正常">正常</option>
          <option value="迟到">迟到</option>
          <option value="休息">休息</option>
          <option value="打卡中">打卡中</option>
        </select>
        <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>{filteredRecords.length} RECORDS</span>
      </div>
      <div className="table-wrap">
        <table className="table">
          <thead>
            <tr>
              <th>日期</th>
              <th>上班</th>
              <th>下班</th>
              <th>状态</th>
              <th>方式</th>
              <th>地点</th>
            </tr>
          </thead>
          <tbody>
            {filteredRecords.slice(0, 31).map((record) => (
              <tr key={record.id}>
                <td className="mono">{record.date}</td>
                <td className="mono">{record.clockIn || '—'}</td>
                <td className="mono">{record.clockOut || '—'}</td>
                <td>
                  <Tag tone={record.status === '迟到' ? 'danger' : record.status === '休息' ? 'neutral' : 'ok'}>
                    {record.status}
                  </Tag>
                </td>
                <td>{record.method || '—'}</td>
                <td className="muted">{record.location || '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      </div>
    </div>
  );
}
