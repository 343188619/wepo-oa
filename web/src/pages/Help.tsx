import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowLeft, BellRing, Command, HardDrive, KeyRound, MessageSquare, Phone, Search, ShieldCheck, Sparkles, Users } from 'lucide-react';
import { useApp } from '../store';
import { Btn, PageHead, Tag } from '../components/UI';

const FAQ: { q: string; a: string }[] = [
  { q: '收不到 DING 强提醒或没有声音？', a: '请确认浏览器允许该站点播放声音与发送通知（地址栏左侧的站点设置），并在「设置 → 通知与提醒」中开启「DING 强提醒声音」「DING 语音播报」与「浏览器桌面通知」。首次播放可能需要点击页面任意位置以解除浏览器自动播放限制。' },
  { q: '端到端加密如何工作？', a: '每个账号在当前浏览器生成 ECDH P-256 身份密钥对，私钥只保存在本机，公钥按设备注册到服务端。单聊与群聊使用 AES-256-GCM 加密，服务端仅保存密文。清除浏览器数据会丢失本机私钥。' },
  { q: '为什么有些消息显示「无法解密」？', a: '可能是对方设备密钥尚未同步或本机私钥被清除。请让发送方保持在线，系统会自动补齐设备信封；如仍失败，可请对方重新发送。' },
  { q: '如何在手机浏览器退出登录？', a: '点击底部「更多」→ 面板顶部红色「退出登录」按钮；也可以进入「设置 → 关于与协议」或「设置」页面底部点击退出登录。' },
  { q: '文件预览支持哪些格式？', a: '云盘支持图片、视频、音频、PDF 与常见文本文件在线预览，其他格式会提示下载后使用本地应用打开。' },
  { q: '拉黑后对方还能联系我吗？', a: '不能。拉黑后对方无法给你发送消息、发起通话与好友申请，可在「黑名单」中随时解除。' }
];

const GUIDES = [
  { icon: MessageSquare, title: '消息', points: ['Enter 发送，Shift+Enter 换行', '长按/右键消息打开菜单', '点击引用跳转原消息', '多选后可合并转发为聊天记录'] },
  { icon: BellRing, title: 'DING 强提醒', points: ['任意页面弹出酒红鎏金提醒', '自动语音播报部门、职务、姓名与内容', '可重播语音，确认后停止', '设置中可关闭声音或语音'] },
  { icon: Phone, title: '通话', points: ['单聊发起语音/视频通话', '来电全屏振铃，可接听或拒绝', '未接来电生成卡片，一键回电', '设置中可控制振铃与提示音'] },
  { icon: BellRing, title: '通知中心', points: ['按 DING/消息/审批/公告筛选', '支持单条已读、删除', '全部已读一键清理', '点击通知直达对应页面'] },
  { icon: HardDrive, title: '云盘', points: ['拖拽或点击上传，大文件分片续传', '点击文件在线预览', '分享到聊天或生成下载直链', '真实配额显示'] },
  { icon: Users, title: '群管理', points: ['修改群名称、公告、头像', '设置/取消管理员', '移出成员、解散群聊', '群主/管理员权限自动校验'] },
  { icon: ShieldCheck, title: '安全', points: ['端到端加密默认开启', '拉黑/解除在黑名单管理', '登录设备可远程下线', '修改密码后其他设备失效'] },
  { icon: KeyRound, title: '快捷键', points: ['⌘/Ctrl + K 全局搜索', 'Esc 关闭弹窗与菜单', 'Ctrl/⌘ + Enter 全屏输入发送', '↑↓ 选择搜索结果'] }
];

export default function Help() {
  const { toast } = useApp();
  const navigate = useNavigate();
  const [q, setQ] = useState('');
  const [openIndex, setOpenIndex] = useState<number | null>(0);
  const keyword = q.trim();
  const faqs = keyword ? FAQ.filter((item) => item.q.includes(keyword) || item.a.includes(keyword)) : FAQ;

  return (
    <div className="page help-page">
      <PageHead
        index="18 / HELP"
        title="帮助中心"
        desc="使用指南、快捷键与常见问题。可随时在设置中重新打开新手引导。"
        actions={
          <>
            <Btn size="sm" variant="quiet" icon={<ArrowLeft size={13} />} onClick={() => navigate(-1)}>返回</Btn>
            <Btn
              size="sm"
              variant="primary"
              icon={<Sparkles size={13} />}
              onClick={() => {
                window.dispatchEvent(new Event('wepo:onboarding'));
                toast('已打开新手引导', undefined, 'success');
              }}
            >
              重新查看新手引导
            </Btn>
          </>
        }
      />

      <section className="card help-search-card">
        <span className="eyebrow">QUICK SEARCH</span>
        <div className="conv-search" style={{ marginTop: 8 }}>
          <Search size={14} />
          <input value={q} onChange={(event) => setQ(event.target.value)} placeholder="搜索常见问题…" />
        </div>
        <div className="row" style={{ gap: 6, marginTop: 10, flexWrap: 'wrap' }}>
          <Tag tone="acid"><Command size={10} /> ⌘/Ctrl + K 全局搜索</Tag>
          <Tag><ShieldCheck size={10} /> 端到端加密</Tag>
          <Tag><MessageSquare size={10} /> 消息必达</Tag>
        </div>
      </section>

      <div className="help-grid">
        {GUIDES.map((guide) => (
          <section key={guide.title} className="card help-card">
            <h3><guide.icon size={17} /> {guide.title}</h3>
            <ul>
              {guide.points.map((point) => <li key={point}>{point}</li>)}
            </ul>
          </section>
        ))}
      </div>

      <section className="help-faq">
        <span className="eyebrow">FAQ / 常见问题</span>
        {faqs.length === 0 ? <p className="muted pad">没有找到相关问题，请尝试其他关键词。</p> : null}
        {faqs.map((item) => {
          const index = FAQ.indexOf(item);
          const open = openIndex === index;
          return (
            <div key={item.q} className={`faq-item${open ? ' open' : ''}`}>
              <button type="button" onClick={() => setOpenIndex(open ? null : index)}>
                <strong>{item.q}</strong>
                <span>{open ? '−' : '+'}</span>
              </button>
              {open ? <p>{item.a}</p> : null}
            </div>
          );
        })}
      </section>
    </div>
  );
}
