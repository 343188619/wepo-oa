import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useApp } from '../store';

/**
 * 网页版 AI 助手与安卓端保持一致：直接进入消息中心里的「维科 AI」会话，
 * 享受流式输出、思考/生成动画、已读状态、快捷指令、Markdown 与本地明文上下文能力。
 */
export default function Assistant() {
  const { data } = useApp();
  const navigate = useNavigate();
  const aiConv = data?.conversations.find((conv) => conv.ai === true || (conv.memberIds || []).includes('bot'));

  useEffect(() => {
    navigate(aiConv ? `/chat/${aiConv.id}` : '/chat', { replace: true });
  }, [aiConv?.id, navigate]);

  return (
    <div className="boot">
      <img className="boot-logo" src="/wepo-mark.png" alt="WEPO" />
      <span className="mono">WEPO / AI</span>
    </div>
  );
}
