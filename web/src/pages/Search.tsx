import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Search as SearchIcon } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Empty, PageHead } from '../components/UI';
import type { SearchResult } from '../types';

export default function SearchPage() {
  const [params, setParams] = useSearchParams();
  const initial = params.get('q') || '';
  const [query, setQuery] = useState(initial);
  const [result, setResult] = useState<SearchResult | null>(null);
  const [loading, setLoading] = useState(false);
  const navigate = useNavigate();
  const { data } = useApp();

  useEffect(() => {
    const q = params.get('q') || '';
    setQuery(q);
    if (!q.trim()) {
      setResult(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    const timer = window.setTimeout(() => {
      api.get<SearchResult>(`/api/search?q=${encodeURIComponent(q.trim())}`)
        .then((res) => { if (!cancelled) setResult(res); })
        .catch(() => { if (!cancelled) setResult(null); })
        .finally(() => { if (!cancelled) setLoading(false); });
    }, 220);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [params]);

  const groups = useMemo(() => {
    if (!result) return [];
    return [
      { label: '联系人', items: result.contacts.map((u) => ({ id: u.id, title: u.name, desc: `${u.title} · ${u.employeeNo}`, to: `/contacts?u=${u.id}` })) },
      { label: '消息', items: result.messages.map((m) => ({ id: m.id, title: (m.content || '').slice(0, 48) || '[附件]', desc: data?.users.find((u) => u.id === m.senderId)?.name || '会话记录', to: `/chat/${m.conversationId}` })) },
      { label: '公文', items: result.documents.map((d) => ({ id: d.id, title: d.title, desc: `${d.docNo} · ${d.status}`, to: `/documents/${d.id}` })) },
      { label: '公告', items: result.announcements.map((a) => ({ id: a.id, title: a.title, desc: `${a.category} · ${a.scope}`, to: `/announcements/${a.id}` })) },
      { label: '文件', items: result.files.map((f) => ({ id: f.id, title: f.name, desc: f.type === 'folder' ? '文件夹' : '云盘文件', to: '/drive' })) },
      { label: '审批', items: result.approvals.map((a) => ({ id: a.id, title: a.title, desc: `${a.type} · ${a.status}`, to: `/approvals/${a.id}` })) }
    ].filter((group) => group.items.length > 0);
  }, [result, data?.users]);

  const submit = (value: string) => {
    const next = new URLSearchParams();
    if (value.trim()) next.set('q', value.trim());
    setParams(next, { replace: true });
  };

  return (
    <div className="page search-page">
      <PageHead index="17 / SEARCH" title="全局搜索" desc="搜索联系人、消息、公文、公告、文件与审批。" />
      <form
        className="conv-search search-page-box"
        onSubmit={(event) => {
          event.preventDefault();
          submit(query);
        }}
      >
        <SearchIcon size={15} />
        <input
          value={query}
          autoFocus
          onChange={(event) => setQuery(event.target.value)}
          placeholder="输入关键词后按回车搜索…"
        />
      </form>
      {loading ? <p className="muted pad">正在检索…</p> : null}
      {!loading && query.trim() && groups.length === 0 ? <Empty title={`没有找到「${query.trim()}」相关结果`} desc="换个关键词试试" /> : null}
      {groups.map((group) => (
        <section key={group.label} className="search-group">
          <span className="eyebrow">{group.label} · {group.items.length}</span>
          <div className="search-group-list">
            {group.items.map((item) => (
              <button key={item.id} type="button" className="search-result-item" onClick={() => navigate(item.to)}>
                <strong>{item.title}</strong>
                <span>{item.desc}</span>
              </button>
            ))}
          </div>
        </section>
      ))}
    </div>
  );
}
