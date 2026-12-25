import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ShieldBan, UserMinus } from 'lucide-react';
import { useApp } from '../store';
import { api } from '../api';
import { Avatar, Btn, Empty, PageHead, Tag } from '../components/UI';
import type { User } from '../types';

export default function Blacklist() {
  const { toast, confirm } = useApp();
  const navigate = useNavigate();
  const [users, setUsers] = useState<User[]>([]);
  const [loading, setLoading] = useState(true);

  const load = async () => {
    try {
      const result = await api.get<{ blockedIds: string[]; users: User[] }>('/api/blocks');
      setUsers(result.users || []);
    } catch (error: any) {
      toast('读取黑名单失败', error.message, 'danger');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void load();
  }, []);

  const unblock = (user: User) => {
    confirm({
      title: `解除对「${user.name}」的拉黑？`,
      message: '解除后对方可以再次给你发送消息、发起通话与好友申请。',
      confirmText: '解除拉黑',
      danger: false,
      onConfirm: async () => {
        try {
          await api.del(`/api/blocks/${user.id}`);
          setUsers((prev) => prev.filter((item) => item.id !== user.id));
          toast('已解除拉黑', user.name, 'success');
        } catch (error: any) {
          toast('操作失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  return (
    <div className="page">
      <PageHead
        index="15 / BLACKLIST"
        title="黑名单"
        desc="被拉黑的成员无法与你发起新的会话与通话。可在通讯录成员资料或聊天中随时拉黑/解除。"
        actions={<Tag tone="ink">{users.length} 人</Tag>}
      />
      <div className="blacklist-list">
        {loading ? <p className="muted pad">正在读取黑名单…</p> : null}
        {!loading && users.length === 0 ? (
          <Empty title="黑名单为空" desc="在通讯录成员资料页可拉黑成员" icon={<ShieldBan size={22} />} />
        ) : null}
        {users.map((user) => (
          <div key={user.id} className="member-row blacklist-row">
            <Avatar name={user.name} id={user.id} size={38} />
            <div className="grow">
              <strong>{user.name}</strong>
              <span>{user.title}</span>
            </div>
            <div className="row" style={{ gap: 6 }}>
              <Btn size="sm" variant="quiet" onClick={() => navigate(`/contacts?u=${user.id}`)}>资料</Btn>
              <Btn size="sm" icon={<UserMinus size={13} />} onClick={() => unblock(user)}>解除拉黑</Btn>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
