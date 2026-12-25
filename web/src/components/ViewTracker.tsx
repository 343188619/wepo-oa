import { useEffect } from 'react';
import { api } from '../api';

/** 上报当前用户浏览的内容（视频、公告、公文、审批、会议等），供后台浏览审计查看。 */
export default function ViewTracker({ type, id }: { type: string; id?: string | null }) {
  useEffect(() => {
    const contentId = String(id || '').trim();
    if (!contentId) return;
    api.post('/api/content-view', { type, id: contentId }).catch(() => undefined);
  }, [type, id]);
  return null;
}
