import { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { ArrowRight, Check, FileText, PenLine, Printer, Search, Stamp, X } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import ViewTracker from '../components/ViewTracker';
import type { Approval } from '../types';
import { Avatar, Btn, Empty, Field, Input, Modal, PageHead, Select, Tabs, Tag, Textarea } from '../components/UI';
import { formatDateTime, formatMoney, relativeTime } from '../utils';

const STATUS: Record<string, { label: string; tone: 'acid' | 'ok' | 'danger' | 'neutral' }> = {
  pending: { label: '审批中', tone: 'acid' },
  approved: { label: '已通过', tone: 'ok' },
  rejected: { label: '已驳回', tone: 'danger' },
  withdrawn: { label: '已撤回', tone: 'neutral' }
};

const TEMPLATES = [
  { type: '请假', title: '年假申请', icon: '假' },
  { type: '报销', title: '费用报销', icon: '¥' },
  { type: '采购', title: '采购申请', icon: '采' },
  { type: '出差', title: '出差申请', icon: '差' },
  { type: '用印', title: '合同用印', icon: '印' },
  { type: '付款', title: '付款申请', icon: '付' }
];

export default function Approvals() {
  const { data, me, refresh, toast, confirm } = useApp();
  const { id } = useParams();
  const navigate = useNavigate();
  const [tab, setTab] = useState<'todo' | 'mine' | 'done'>('todo');
  const [query, setQuery] = useState('');
  const [comment, setComment] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [batchBusy, setBatchBusy] = useState(false);
  const [transferOpen, setTransferOpen] = useState(false);
  const [signerOpen, setSignerOpen] = useState(false);
  const [actionTarget, setActionTarget] = useState('u2');
  const [actionNote, setActionNote] = useState('');
  const [actionBusy, setActionBusy] = useState(false);
  const [form, setForm] = useState({ type: '请假', title: '', amount: '', reason: '', approver: 'u2' });
  const [templateSteps, setTemplateSteps] = useState<{ name: string; approverName: string }[]>([]);

  useEffect(() => {
    if (!createOpen) return undefined;
    let cancelled = false;
    const params = new URLSearchParams({ type: form.type });
    if (form.amount) params.set('amount', form.amount);
    api
      .get<{ steps: { name: string; approverName: string }[] }>(`/api/approvals/template?${params.toString()}`)
      .then((result) => {
        if (!cancelled) setTemplateSteps(result.steps || []);
      })
      .catch(() => {
        if (!cancelled) setTemplateSteps([]);
      });
    return () => {
      cancelled = true;
    };
  }, [createOpen, form.type, form.amount]);

  if (!data || !me) return null;

  const isMineToApprove = (approval: Approval) => {
    const step = approval.steps.find((s) => s.status === 'current' || s.status === 'pending');
    return approval.status === 'pending' && (step?.approverId === me.id || me.role === 'admin');
  };

  const todo = data.approvals.filter(isMineToApprove);
  const mine = data.approvals.filter((a) => a.applicantId === me.id);
  const done = data.approvals.filter(
    (a) => a.steps.some((s) => s.approverId === me.id && ['approved', 'rejected'].includes(s.status)) && !isMineToApprove(a)
  );

  const currentList = (tab === 'todo' ? todo : tab === 'mine' ? mine : done).filter(
    (a) => !query.trim() || a.title.includes(query) || a.type.includes(query)
  );

  const selected = data.approvals.find((a) => a.id === id) || currentList[0] || null;
  const currentStep = selected?.steps.find((s) => s.status === 'current' || s.status === 'pending');
  const canAct = Boolean(selected && currentStep && (currentStep.approverId === me.id || me.role === 'admin') && selected.status === 'pending');
  const isAdminFinal = Boolean(selected && currentStep && me.role === 'admin' && currentStep.approverId !== me.id && selected.status === 'pending');
  const canWithdraw = Boolean(selected && selected.applicantId === me.id && selected.status === 'pending');
  const canResubmit = Boolean(selected && selected.applicantId === me.id && ['rejected', 'withdrawn'].includes(selected.status));

  const withdrawApproval = () => {
    if (!selected || actionBusy) return;
    confirm({
      title: '撤回这条审批？',
      message: `将撤回「${selected.title}」，当前待处理节点会停止流转。撤回后可重新提交。`,
      confirmText: '确认撤回',
      danger: true,
      onConfirm: async () => {
        setActionBusy(true);
        try {
          await api.post(`/api/approvals/${selected.id}/withdraw`);
          await refresh();
          toast('审批已撤回', '可在“我发起”中重新提交', 'success');
        } catch (error: any) {
          toast('撤回失败', error.message, 'danger');
          throw error;
        } finally {
          setActionBusy(false);
        }
      }
    });
  };

  const resubmitApproval = async () => {
    if (!selected || actionBusy) return;
    setActionBusy(true);
    try {
      await api.post(`/api/approvals/${selected.id}/resubmit`);
      await refresh();
      toast('已重新提交审批', '流程已重新开始', 'success');
    } catch (error: any) {
      toast('重新提交失败', error.message, 'danger');
    } finally {
      setActionBusy(false);
    }
  };

  const act = async (action: 'approve' | 'reject') => {
    if (!selected || actionBusy) return;
    setActionBusy(true);
    try {
      await api.post(`/api/approvals/${selected.id}/action`, {
        action,
        comment,
        stepIndex: selected.steps.findIndex((step) => step.status === 'current' || step.status === 'pending'),
        revision: selected.revision || 0
      });
      setComment('');
      await refresh();
      toast(action === 'approve' ? '审批已通过' : '审批已驳回', selected.title, action === 'approve' ? 'success' : 'danger');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    } finally {
      setActionBusy(false);
    }
  };

  const transfer = async () => {
    if (!selected || actionBusy) return;
    setActionBusy(true);
    try {
      await api.post(`/api/approvals/${selected.id}/transfer`, {
        to: actionTarget,
        comment: actionNote,
        stepIndex: selected.steps.findIndex((step) => step.status === 'current' || step.status === 'pending'),
        revision: selected.revision || 0
      });
      setTransferOpen(false);
      setActionNote('');
      await refresh();
      toast('审批已转交', data.users.find((u) => u.id === actionTarget)?.name, 'success');
    } catch (error: any) {
      toast('转交失败', error.message, 'danger');
    } finally {
      setActionBusy(false);
    }
  };

  const addSigner = async () => {
    if (!selected || actionBusy) return;
    setActionBusy(true);
    try {
      await api.post(`/api/approvals/${selected.id}/add-signer`, {
        userId: actionTarget,
        comment: actionNote,
        stepIndex: selected.steps.findIndex((step) => step.status === 'current' || step.status === 'pending'),
        revision: selected.revision || 0
      });
      setSignerOpen(false);
      setActionNote('');
      await refresh();
      toast('已加签', data.users.find((u) => u.id === actionTarget)?.name, 'success');
    } catch (error: any) {
      toast('加签失败', error.message, 'danger');
    } finally {
      setActionBusy(false);
    }
  };

  const create = async () => {
    if (!form.title.trim()) {
      toast('请填写标题', undefined, 'danger');
      return;
    }
    try {
      const result = await api.post<{ approval: Approval }>('/api/approvals', {
        title: `${form.title} · ${form.type}`,
        type: form.type,
        amount: form.amount ? Number(form.amount) : null,
        reason: form.reason,
        approverIds: [],
        form: {
          类型: form.type,
          金额: form.amount ? `¥${Number(form.amount).toLocaleString()}` : '—',
          事由: form.reason.slice(0, 40) || '—'
        }
      });
      setCreateOpen(false);
      setForm({ type: '请假', title: '', amount: '', reason: '', approver: 'u2' });
      await refresh();
      navigate(`/approvals/${result.approval.id}`);
      toast('已提交审批', '流程已启动', 'success');
    } catch (error: any) {
      toast('提交失败', error.message, 'danger');
    }
  };

  return (
    <div className="page">
      <ViewTracker type="approval" id={selected?.id} />
      <PageHead
        index="06 / APPROVAL"
        title="审批中心"
        desc="可视化表单与流程引擎，支持条件分支、会签、加签、抄送与催办。审批结果自动回写考勤、费控与人事。"
        actions={
          <>
            <Tag tone="acid">{todo.length} 待处理</Tag>
            {me.role === 'admin' ? (
              <Btn
                size="sm"
                variant="quiet"
                disabled={batchBusy}
                onClick={() => confirm({
                  title: '一键通过全部待办',
                  message: '管理员将直接通过所有待审批与待办公文，人事异动会立即生效。此操作会写入审计日志。',
                  confirmText: '全部通过',
                  danger: true,
                  onConfirm: async () => {
                    setBatchBusy(true);
                    try {
                      const result = await api.post<{ approvals: number; documents: number }>('/api/admin/approve-pending');
                      toast('处理完成', `已通过 ${result.approvals} 个审批节点、${result.documents} 个公文节点`, 'success');
                      await refresh();
                    } catch (error: any) {
                      toast('批量处理失败', error.message, 'danger');
                    } finally {
                      setBatchBusy(false);
                    }
                  }
                })}
              >
                {batchBusy ? '处理中…' : '管理员一键通过'}
              </Btn>
            ) : null}
            <Btn variant="primary" size="sm" icon={<PenLine size={14} />} onClick={() => setCreateOpen(true)}>发起审批</Btn>
          </>
        }
      />

      <div className="split-layout">
        <aside className="list-pane">
          <div className="list-pane-head">
            <Tabs
              items={[
                { key: 'todo', label: '待我审批' },
                { key: 'mine', label: '我发起' },
                { key: 'done', label: '已处理' }
              ]}
              value={tab}
              onChange={setTab}
              counts={{ todo: todo.length, mine: mine.length, done: done.length }}
            />
            <div className="conv-search">
              <Search size={13} />
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索审批标题或类型" />
            </div>
          </div>
          <div className="list-scroll">
            {currentList.length === 0 ? <Empty title="暂无审批" desc="当前分类下没有记录" /> : null}
            {currentList.map((approval) => {
              const applicant = data.users.find((u) => u.id === approval.applicantId);
              const status = STATUS[approval.status] || STATUS.pending;
              return (
                <button
                  key={approval.id}
                  className={`approval-item${selected?.id === approval.id ? ' active' : ''}`}
                  onClick={() => navigate(`/approvals/${approval.id}`)}
                >
                  <strong>
                    <span className="nowrap">{approval.title}</span>
                    <Tag tone={status.tone}>{status.label}</Tag>
                  </strong>
                  <p>{approval.reason || '无补充说明'}</p>
                  <div className="meta">
                    <span>{applicant?.name}</span>
                    <span>{approval.type}</span>
                    <span>{relativeTime(approval.createdAt)}</span>
                    {approval.amount ? <span>¥{approval.amount.toLocaleString()}</span> : null}
                  </div>
                </button>
              );
            })}
          </div>
        </aside>

        <section className="detail-pane">
          {!selected ? (
            <Empty title="选择一条审批" desc="查看流程节点、表单与审批意见" />
          ) : (
            <>
              <div className="detail-head">
                <div>
                  <span className="eyebrow">APPROVAL / {selected.id.toUpperCase()}</span>
                  <h2>{selected.title}</h2>
                  <p>
                    {data.users.find((u) => u.id === selected.applicantId)?.name} · {selected.type} · {formatDateTime(selected.createdAt)}
                  </p>
                </div>
                <div className="row" style={{ gap: 8 }}>
                  <Tag tone={(STATUS[selected.status] || STATUS.pending).tone}>{(STATUS[selected.status] || STATUS.pending).label}</Tag>
                  <Btn size="sm" variant="quiet" icon={<Printer size={13} />} onClick={() => window.print()}>打印</Btn>
                </div>
              </div>

              <div className="detail-cols">
                <div>
                  <div className="detail-block">
                    <h4>申请事由</h4>
                    <p>{selected.reason || '—'}</p>
                  </div>

                  {selected.form && Object.keys(selected.form).length > 0 ? (
                    <div style={{ marginTop: 18 }}>
                      <h4 className="eyebrow" style={{ marginBottom: 8 }}>FORM / 表单</h4>
                      <div className="form-grid">
                        {Object.entries(selected.form).map(([key, value]) => (
                          <div className="form-cell" key={key}>
                            <span>{key}</span>
                            <strong>{String(value)}</strong>
                          </div>
                        ))}
                        <div className="form-cell">
                          <span>金额</span>
                          <strong>{formatMoney(selected.amount)}</strong>
                        </div>
                        <div className="form-cell">
                          <span>申请人</span>
                          <strong>{data.users.find((u) => u.id === selected.applicantId)?.name}</strong>
                        </div>
                      </div>
                    </div>
                  ) : null}

                  {canAct ? (
                    <div style={{ marginTop: 18 }}>
                      {isAdminFinal ? (
                        <p className="mono" style={{ fontSize: 11, color: 'var(--danger)', marginBottom: 8 }}>
                          管理员终审 · 当前节点审批人为 {data.users.find((u) => u.id === currentStep?.approverId)?.name || '—'}，你将以管理员身份代为终审
                        </p>
                      ) : null}
                      <Field label="审批意见">
                        <Textarea
                          rows={3}
                          value={comment}
                          onChange={(event) => setComment(event.target.value)}
                          placeholder="填写同意或驳回的理由…"
                        />
                      </Field>
                      <div className="detail-actions">
                        <Btn variant="primary" size="sm" icon={<Check size={13} />} disabled={actionBusy} onClick={() => act('approve')}>{actionBusy ? '处理中…' : '同意'}</Btn>
                        <Btn variant="danger" size="sm" icon={<X size={13} />} onClick={() => confirm({
                          title: '驳回这条审批？',
                          message: `将驳回「${selected.title}」并通知申请人。审批结果不能通过“撤销”恢复，如需继续请重新发起。`,
                          confirmText: '确认驳回',
                          danger: true,
                          onConfirm: () => act('reject')
                        })}>驳回</Btn>
                        <Btn
                          size="sm"
                          variant="quiet"
                          onClick={() => {
                            setActionTarget(data.users.find((u) => u.id !== me.id && u.role !== 'bot')?.id || 'u2');
                            setActionNote('');
                            setTransferOpen(true);
                          }}
                        >
                          转交
                        </Btn>
                        <Btn
                          size="sm"
                          variant="quiet"
                          onClick={() => {
                            setActionTarget(data.users.find((u) => u.id !== me.id && u.role !== 'bot')?.id || 'u2');
                            setActionNote('');
                            setSignerOpen(true);
                          }}
                        >
                          加签
                        </Btn>
                      </div>
                    </div>
                  ) : (
                    <div className="detail-actions" style={{ flexWrap: 'wrap' }}>
                      <span className="mono" style={{ fontSize: 11, color: 'var(--muted)' }}>
                        当前节点：{currentStep ? `${currentStep.name} · ${data.users.find((u) => u.id === currentStep.approverId)?.name}` : selected.status === 'rejected' ? '已驳回' : selected.status === 'withdrawn' ? '已撤回' : '流程已结束'}
                      </span>
                      {selected.status === 'pending' && currentStep ? <Tag tone="acid">处理中</Tag> : null}
                      {isAdminFinal ? <Tag tone="danger">管理员终审</Tag> : null}
                      {canWithdraw ? (
                        <Btn size="sm" variant="quiet" disabled={actionBusy} onClick={withdrawApproval}>
                          撤回审批
                        </Btn>
                      ) : null}
                      {canResubmit ? (
                        <Btn size="sm" variant="primary" disabled={actionBusy} onClick={() => void resubmitApproval()}>
                          {actionBusy ? '提交中…' : '重新提交'}
                        </Btn>
                      ) : null}
                    </div>
                  )}
                </div>

                <div className="detail-block">
                  <h4>FLOW / 审批流程</h4>
                  <div className="timeline">
                    <div className="tl-step done">
                      <span className="tl-dot" />
                      <div className="tl-copy">
                        <strong>提交申请</strong>
                        <span>{data.users.find((u) => u.id === selected.applicantId)?.name} · {formatDateTime(selected.createdAt)}</span>
                      </div>
                    </div>
                    {selected.steps.map((step, index) => (
                      <div
                        key={index}
                        className={`tl-step ${
                          step.status === 'approved'
                            ? 'done'
                            : step.status === 'rejected'
                              ? 'rejected'
                              : step.status === 'current' || step.status === 'pending'
                                ? 'current'
                                : ''
                        }`}
                      >
                        <span className="tl-dot" />
                        <div className="tl-copy">
                          <strong>
                            {step.name}
                            {step.status === 'current' || step.status === 'pending' ? <em className="tl-processing">处理中</em> : null}
                          </strong>
                          <span>
                            {data.users.find((u) => u.id === step.approverId)?.name}
                            {step.time ? ` · ${formatDateTime(step.time)}` : step.status === 'waiting' ? ' · 等待中' : ''}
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
        open={transferOpen}
        onClose={() => setTransferOpen(false)}
        title="转交审批"
        subtitle="当前节点将转交给新的审批人"
        width={480}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setTransferOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={actionBusy} onClick={transfer}>{actionBusy ? '提交中…' : '确认转交'}</Btn>
          </>
        }
      >
        <Field label="转交给">
          <Select value={actionTarget} onChange={(event) => setActionTarget(event.target.value)}>
            {data.users
              .filter((u) => u.role !== 'bot' && u.id !== me.id)
              .map((user) => (
                <option key={user.id} value={user.id}>{user.name} · {user.title}</option>
              ))}
          </Select>
        </Field>
        <Field label="转交说明">
          <Input value={actionNote} onChange={(event) => setActionNote(event.target.value)} placeholder="例如：出差期间由同事代审" />
        </Field>
      </Modal>

      <Modal
        open={signerOpen}
        onClose={() => setSignerOpen(false)}
        title="加签"
        subtitle="在当前节点之后插入一位审批人"
        width={480}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setSignerOpen(false)}>取消</Btn>
            <Btn variant="primary" disabled={actionBusy} onClick={addSigner}>{actionBusy ? '提交中…' : '确认加签'}</Btn>
          </>
        }
      >
        <Field label="加签人">
          <Select value={actionTarget} onChange={(event) => setActionTarget(event.target.value)}>
            {data.users
              .filter((u) => u.role !== 'bot' && u.id !== me.id)
              .map((user) => (
                <option key={user.id} value={user.id}>{user.name} · {user.title}</option>
              ))}
          </Select>
        </Field>
        <Field label="加签说明">
          <Input value={actionNote} onChange={(event) => setActionNote(event.target.value)} placeholder="例如：需要法务补充意见" />
        </Field>
      </Modal>

      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="发起审批"
        subtitle="选择模板并填写表单，提交后自动进入审批流"
        width={560}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setCreateOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={create}>提交审批</Btn>
          </>
        }
      >
        <div className="app-grid" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
          {TEMPLATES.map((template) => (
            <button
              key={template.type}
              className="app-card"
              style={{ minHeight: 84, borderColor: form.type === template.type ? 'var(--ink)' : 'var(--line)', background: form.type === template.type ? 'var(--paper-2)' : 'var(--panel)' }}
              onClick={() => setForm((prev) => ({ ...prev, type: template.type, title: template.title }))}
            >
              <span className="app-icon" style={{ width: 30, height: 30 }}>{template.icon}</span>
              <strong>{template.title}</strong>
            </button>
          ))}
        </div>

        <div className="profile-edit">
          <Field label="审批标题" required>
            <Input value={form.title} onChange={(event) => setForm((prev) => ({ ...prev, title: event.target.value }))} placeholder="例如：年假申请" />
          </Field>
          <Field label="金额（可选）">
            <Input type="number" value={form.amount} onChange={(event) => setForm((prev) => ({ ...prev, amount: event.target.value }))} placeholder="0.00" />
          </Field>
        </div>
        <Field label="申请事由" required>
          <Textarea
            rows={4}
            value={form.reason}
            onChange={(event) => setForm((prev) => ({ ...prev, reason: event.target.value }))}
            placeholder="说明背景、时间与影响范围…"
          />
        </Field>
        <div className="info-block">
          <span className="eyebrow">FLOW PREVIEW</span>
          <p>
            {templateSteps.length
              ? `你 → ${templateSteps.map((step) => `${step.approverName}（${step.name}）`).join(' → ')}`
              : '提交后由系统按审批类型、金额与组织架构自动生成审批链。'}
          </p>
        </div>
      </Modal>
    </div>
  );
}
