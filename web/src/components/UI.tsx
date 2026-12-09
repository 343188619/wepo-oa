import { useEffect, useState } from 'react';
import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { Check, X, Inbox, RotateCw } from 'lucide-react';
import { useApp } from '../store';
import { withFileToken } from '../api';
import { initials, toneOf, formatSize } from '../utils';
import { formatUploadSpeed } from '../upload';
import type { UploadTask } from '../upload';

export function Avatar({
  name,
  id,
  size = 40,
  online,
  square,
  src
}: {
  name: string;
  id?: string;
  size?: number;
  online?: boolean;
  square?: boolean;
  src?: string;
}) {
  const { data } = useApp();
  const tone = toneOf(id || name);
  const user = id ? data?.users.find((item) => item.id === id) : null;
  const image = src || user?.avatarUrl;
  return (
    <span
      className={`avatar tone-${tone}${square ? ' square' : ''}`}
      style={{ width: size, height: size, fontSize: Math.max(10, size * 0.32) }}
      aria-label={name}
    >
      {image ? <img className="avatar-img" src={withFileToken(image)} alt={name} loading="lazy" decoding="async" /> : initials(name)}
      {online ? <i className="avatar-online" /> : null}
    </span>
  );
}

export function Dot({ active }: { active?: boolean }) {
  return <i className={`pulse-dot${active ? ' on' : ''}`} />;
}

type BtnProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: 'primary' | 'ghost' | 'quiet' | 'acid' | 'danger';
  size?: 'sm' | 'md' | 'lg';
  icon?: ReactNode;
};

export function Btn({ variant = 'ghost', size = 'md', icon, children, className = '', ...rest }: BtnProps) {
  return (
    <button className={`btn btn-${variant} btn-${size} ${className}`.trim()} {...rest}>
      {icon}
      {children ? <span>{children}</span> : null}
    </button>
  );
}

export function IconBtn({
  label,
  active,
  children,
  className = '',
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; active?: boolean }) {
  return (
    <button className={`icon-btn${active ? ' active' : ''} ${className}`.trim()} aria-label={label} title={label} {...rest}>
      {children}
    </button>
  );
}

export function PageHead({
  index,
  title,
  desc,
  actions,
  compact
}: {
  index: string;
  title: string;
  desc?: string;
  actions?: ReactNode;
  compact?: boolean;
}) {
  return (
    <header className={`page-head${compact ? ' compact' : ''}`}>
      <div className="page-head-main">
        <span className="eyebrow">{index}</span>
        <h1>{title}</h1>
        {desc ? <p>{desc}</p> : null}
      </div>
      {actions ? <div className="page-head-actions">{actions}</div> : null}
    </header>
  );
}

export function SectionLabel({ index, children, action }: { index?: string; children: ReactNode; action?: ReactNode }) {
  return (
    <div className="section-label">
      <span className="mono">{index ? `${index} / ` : ''}{children}</span>
      <span className="section-line" />
      {action}
    </div>
  );
}

export function Card({
  children,
  className = '',
  hover,
  onClick
}: {
  children: ReactNode;
  className?: string;
  hover?: boolean;
  onClick?: () => void;
}) {
  return (
    <div className={`card${hover ? ' hoverable' : ''} ${className}`.trim()} onClick={onClick}>
      {children}
    </div>
  );
}

export function Field({ label, hint, error, children, required }: { label: string; hint?: string; error?: string; children: ReactNode; required?: boolean }) {
  return (
    <label className="field">
      <span className="field-label">
        {label}
        {required ? <em>*</em> : null}
        {hint ? <small>{hint}</small> : null}
      </span>
      {children}
      {error ? <span className="field-error" role="alert">{error}</span> : null}
    </label>
  );
}

export function Input(props: InputHTMLAttributes<HTMLInputElement>) {
  const { className = '', ...rest } = props;
  return <input className={`input ${className}`.trim()} {...rest} />;
}

export function Textarea(props: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const { className = '', ...rest } = props;
  return <textarea className={`textarea ${className}`.trim()} rows={4} {...rest} />;
}

export function Select(props: SelectHTMLAttributes<HTMLSelectElement>) {
  const { className = '', children, ...rest } = props;
  return (
    <select className={`select ${className}`.trim()} {...rest}>
      {children}
    </select>
  );
}

export function Toggle({
  checked,
  onChange,
  label,
  desc
}: {
  checked: boolean;
  onChange: (value: boolean) => void;
  label: string;
  desc?: string;
}) {
  return (
    <div className="toggle-row">
      <div className="toggle-copy">
        <strong>{label}</strong>
        {desc ? <span>{desc}</span> : null}
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        className={`switch${checked ? ' on' : ''}`}
        onClick={() => onChange(!checked)}
      >
        <motion.i layout transition={{ type: 'spring', stiffness: 500, damping: 32 }} />
      </button>
    </div>
  );
}

export function Tabs<T extends string>({
  items,
  value,
  onChange,
  counts
}: {
  items: { key: T; label: string }[];
  value: T;
  onChange: (key: T) => void;
  counts?: Partial<Record<T, number>>;
}) {
  return (
    <div className="tabs" role="tablist">
      {items.map((item) => (
        <button
          key={item.key}
          role="tab"
          aria-selected={value === item.key}
          className={`tab${value === item.key ? ' active' : ''}`}
          onClick={() => onChange(item.key)}
        >
          {item.label}
          {counts?.[item.key] ? <em>{counts[item.key]}</em> : null}
        </button>
      ))}
    </div>
  );
}

export function Empty({ title, desc, icon }: { title: string; desc?: string; icon?: ReactNode }) {
  return (
    <div className="empty">
      <div className="empty-icon">{icon || <Inbox size={22} strokeWidth={1.4} />}</div>
      <strong>{title}</strong>
      {desc ? <span>{desc}</span> : null}
    </div>
  );
}

export function Tag({
  children,
  tone = 'neutral'
}: {
  children: ReactNode;
  tone?: 'neutral' | 'acid' | 'danger' | 'ok' | 'ink';
}) {
  return <span className={`tag tag-${tone}`}>{children}</span>;
}

export function Modal({
  open,
  title,
  subtitle,
  onClose,
  children,
  footer,
  width = 520
}: {
  open: boolean;
  title: string;
  subtitle?: string;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  width?: number;
}) {
  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKey);
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', onKey);
      document.body.style.overflow = previous;
    };
  }, [open, onClose]);

  return (
    <AnimatePresence>
      {open ? (
        <motion.div
          className="modal-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18 }}
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) onClose();
          }}
        >
          <motion.div
            className="modal"
            style={{ maxWidth: width }}
            initial={{ y: 18, opacity: 0, scale: 0.985 }}
            animate={{ y: 0, opacity: 1, scale: 1 }}
            exit={{ y: 10, opacity: 0, scale: 0.99 }}
            transition={{ duration: 0.28, ease: [0.16, 1, 0.3, 1] }}
          >
            <header className="modal-head">
              <div>
                <span className="eyebrow">WEPO / FORM</span>
                <h3>{title}</h3>
                {subtitle ? <p>{subtitle}</p> : null}
              </div>
              <IconBtn label="关闭" onClick={onClose}>
                <X size={18} />
              </IconBtn>
            </header>
            <div className="modal-body">{children}</div>
            {footer ? <footer className="modal-foot">{footer}</footer> : null}
          </motion.div>
        </motion.div>
      ) : null}
    </AnimatePresence>
  );
}

export function Drawer({
  open,
  title,
  subtitle,
  onClose,
  children,
  width = 460
}: {
  open: boolean;
  title: string;
  subtitle?: string;
  onClose: () => void;
  children: ReactNode;
  width?: number;
}) {
  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  return (
    <AnimatePresence>
      {open ? (
        <motion.div
          className="drawer-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) onClose();
          }}
        >
          <motion.aside
            className="drawer"
            style={{ width }}
            initial={{ x: 40, opacity: 0 }}
            animate={{ x: 0, opacity: 1 }}
            exit={{ x: 40, opacity: 0 }}
            transition={{ duration: 0.3, ease: [0.16, 1, 0.3, 1] }}
          >
            <header className="drawer-head">
              <div>
                <span className="eyebrow">WEPO / DETAIL</span>
                <h3>{title}</h3>
                {subtitle ? <p>{subtitle}</p> : null}
              </div>
              <IconBtn label="关闭" onClick={onClose}>
                <X size={18} />
              </IconBtn>
            </header>
            <div className="drawer-body">{children}</div>
          </motion.aside>
        </motion.div>
      ) : null}
    </AnimatePresence>
  );
}

export function ToastViewport() {
  const { toasts, dismissToast } = useApp();
  const [undoBusyId, setUndoBusyId] = useState<number | null>(null);
  return (
    <div className="toast-wrap" aria-live="polite">
      <AnimatePresence>
        {toasts.map((toast) => (
          <motion.div
            key={toast.id}
            className={`toast toast-${toast.kind}`}
            initial={{ opacity: 0, y: -8, scale: 0.98 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -6, scale: 0.99 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <span className="toast-mark">{toast.kind === 'success' ? <Check size={14} /> : null}</span>
            <div>
              <strong>{toast.title}</strong>
              {toast.body ? <p>{toast.body}</p> : null}
            </div>
            {toast.action ? (
              <button
                type="button"
                className="toast-action"
                disabled={undoBusyId === toast.id}
                onClick={async () => {
                  setUndoBusyId(toast.id);
                  try {
                    await toast.action?.onClick();
                    dismissToast(toast.id);
                  } catch {
                    // 错误提示由具体操作负责；保留 Toast 以便重试。
                  } finally {
                    setUndoBusyId(null);
                  }
                }}
              >
                {undoBusyId === toast.id ? '恢复中…' : toast.action.label}
              </button>
            ) : null}
            <IconBtn label="关闭提示" onClick={() => dismissToast(toast.id)}>
              <X size={14} />
            </IconBtn>
          </motion.div>
        ))}
      </AnimatePresence>
    </div>
  );
}

export function UploadProgressPanel({
  tasks,
  onRetry,
  onCancel,
  onDismiss,
  className = ''
}: {
  tasks: UploadTask[];
  onRetry?: (task: UploadTask) => void;
  onCancel?: (task: UploadTask) => void;
  onDismiss?: (task: UploadTask) => void;
  className?: string;
}) {
  if (tasks.length === 0) return null;
  return (
    <div className={`upload-progress-panel${className ? ` ${className}` : ''}`} aria-live="polite">
      {tasks.map((task) => (
        <div className={`upload-task upload-task-${task.status}`} key={task.key}>
          <div className="upload-task-head">
            <strong title={task.name}>{task.name}</strong>
            <span className="mono">
              {task.status === 'error' ? '上传失败' : task.status === 'done' ? '已完成' : task.status === 'canceled' ? '已取消' : task.phase === 'processing' ? '校验并完成…' : `${task.percent}%`}
            </span>
            {task.status === 'done' || task.status === 'canceled' ? (
              <IconBtn label="移除记录" onClick={() => onDismiss?.(task)}><X size={12} /></IconBtn>
            ) : null}
          </div>
          {task.status !== 'error' ? (
            <div className="upload-progress-track"><i style={{ width: `${task.percent}%` }} /></div>
          ) : null}
          <div className="upload-task-meta">
            <span>
              {formatSize(Math.min(task.loaded, task.total))} / {formatSize(task.total)}
              {task.status === 'uploading' && task.speed > 0 ? ` · ${formatUploadSpeed(task.speed)}` : ''}
            </span>
            <span className="grow" />
            {task.status === 'error' && onRetry ? (
              <button type="button" className="upload-task-action" onClick={() => onRetry(task)}>
                <RotateCw size={11} /> 重试
              </button>
            ) : null}
            {task.status === 'uploading' && task.phase !== 'processing' && onCancel ? (
              <button type="button" className="upload-task-action" onClick={() => onCancel(task)}>取消</button>
            ) : null}
            {task.status === 'error' && onDismiss ? (
              <button type="button" className="upload-task-action" onClick={() => onDismiss(task)}>关闭</button>
            ) : null}
          </div>
          {task.error ? <p className="upload-task-error">{task.error}</p> : null}
        </div>
      ))}
    </div>
  );
}

export function ConfirmDialog() {
  const { confirmState: options, closeConfirm, runConfirm } = useApp();
  if (!options) return null;
  return (
    <Modal
      open
      title={options.title}
      subtitle="请确认本次操作"
      onClose={closeConfirm}
      width={440}
      footer={
        <>
          <Btn variant="quiet" disabled={options.busy} onClick={closeConfirm}>{options.cancelText || '取消'}</Btn>
          <Btn variant={options.danger === false ? 'primary' : 'danger'} disabled={options.busy} onClick={runConfirm}>
            {options.busy ? '处理中…' : options.confirmText || '确认'}
          </Btn>
        </>
      }
    >
      <div className="confirm-message">{options.message}</div>
      {options.error ? <p className="form-error" role="alert">{options.error}</p> : null}
    </Modal>
  );
}
