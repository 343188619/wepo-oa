import { useNavigate } from 'react-router-dom';
import { Btn, Empty } from '../components/UI';

export default function NotFound() {
  const navigate = useNavigate();
  return (
    <div className="page" style={{ display: 'grid', placeItems: 'center', minHeight: '70vh' }}>
      <div style={{ textAlign: 'center', display: 'grid', gap: 16, justifyItems: 'center' }}>
        <span className="mono" style={{ fontSize: 10, letterSpacing: '0.22em', color: 'var(--muted)' }}>ERROR / 404</span>
        <h1 style={{ fontSize: 'clamp(64px, 12vw, 150px)', fontWeight: 900, letterSpacing: '-0.06em', lineHeight: 0.85 }}>
          404
        </h1>
        <Empty title="这个页面不存在" desc="链接可能已失效，或内容已被移动" />
        <Btn variant="primary" onClick={() => navigate('/chat')}>返回消息中心</Btn>
      </div>
    </div>
  );
}
