import { useEffect, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import {
  BellRing,
  Check,
  ChevronRight,
  Command,
  HardDrive,
  KeyRound,
  LayoutGrid,
  MessageSquare,
  Phone,
  ShieldCheck,
  Users
} from 'lucide-react';
import { useApp } from '../store';
import { Btn } from './UI';

const STEPS = [
  {
    icon: LayoutGrid,
    kicker: 'WELCOME',
    title: '欢迎使用 WEPO 维科办公',
    desc: '消息、通话、考勤、审批、公文、云盘、会议与朋友圈都在同一处协作。接下来用 1 分钟了解核心能力，之后可在「设置 → 关于与协议」重新查看。'
  },
  {
    icon: MessageSquare,
    kicker: 'MESSAGES',
    title: '消息与强提醒',
    desc: '单聊与群聊默认启用端到端加密。消息支持引用跳转、多选合并转发、翻译、语音转文字与全文搜索；长按或右键消息可以打开完整操作菜单。'
  },
  {
    icon: BellRing,
    kicker: 'DING',
    title: 'DING 强提醒 · 消息必达',
    desc: '收到 DING 时无论停留在哪个页面都会弹出酒红鎏金全屏提醒，并播放语音播报与桌面通知。在设置中可分别控制提示音、语音播报与免打扰时段。'
  },
  {
    icon: Phone,
    kicker: 'CALLS',
    title: '音视频通话与未接来电',
    desc: '单聊可直接发起语音/视频通话，来电会全屏振铃。未接、拒绝或取消会在会话中生成未接来电卡片，可一键语音回电、视频回电或发消息。'
  },
  {
    icon: Users,
    kicker: 'GROUPS & SAFETY',
    title: '群管理与黑名单',
    desc: '群主与管理员可修改群名称、群公告、群头像，设置管理员、移出成员或解散群聊。通讯录成员资料页支持拉黑与解除，黑名单可随时统一管理。'
  },
  {
    icon: LayoutGrid,
    kicker: 'WORKBENCH',
    title: '工作台与办公全流程',
    desc: '审批支持撤回、重新提交、转交与加签；考勤支持定位打卡与月历统计；日程待办支持优先级与多选参会人；公文支持手写签名、退回后编辑重提与附件。'
  },
  {
    icon: HardDrive,
    kicker: 'DRIVE & TOOLS',
    title: '云盘与工具箱',
    desc: '云盘支持拖拽分片上传、断点续传、在线预览与一键分享到聊天；工具箱提供扫码、二维码、收藏笔记与文件传输助手。全局搜索 ⌘/Ctrl + K 可搜索消息、联系人、公文、公告、文件与审批。'
  },
  {
    icon: KeyRound,
    kicker: 'SECURITY',
    title: '安全与隐私',
    desc: '端到端加密默认开启，密钥仅保存在本机；消息翻译与 DING 语音在服务端处理。请在设置中开启浏览器桌面通知，离开页面时也能及时收到提醒。'
  }
];

export default function OnboardingGuide() {
  const { me } = useApp();
  const [open, setOpen] = useState(false);
  const [step, setStep] = useState(0);

  useEffect(() => {
    if (!me) return;
    const key = `wepo.onboarding.${me.id}.v1`;
    try {
      if (localStorage.getItem(key) !== '1') {
        setStep(0);
        setOpen(true);
      }
    } catch {
      /* 隐私模式下忽略 */
    }
    const replay = () => {
      setStep(0);
      setOpen(true);
    };
    window.addEventListener('wepo:onboarding', replay);
    return () => window.removeEventListener('wepo:onboarding', replay);
  }, [me?.id]);

  const finish = () => {
    if (me) {
      try {
        localStorage.setItem(`wepo.onboarding.${me.id}.v1`, '1');
      } catch {
        /* ignore */
      }
    }
    setOpen(false);
  };

  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'ArrowRight') setStep((value) => Math.min(STEPS.length - 1, value + 1));
      if (event.key === 'ArrowLeft') setStep((value) => Math.max(0, value - 1));
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open]);

  const current = STEPS[step];
  const last = step === STEPS.length - 1;

  return (
    <AnimatePresence>
      {open && current ? (
        <motion.div
          className="onboarding-overlay"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
        >
          <motion.div
            className="onboarding-card"
            initial={{ y: 20, opacity: 0, scale: 0.98 }}
            animate={{ y: 0, opacity: 1, scale: 1 }}
            exit={{ y: 12, opacity: 0 }}
            transition={{ duration: 0.28, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="onboarding-top">
              <span className="onboarding-brand">WEPO / GUIDE</span>
              <div className="onboarding-progress">
                {STEPS.map((_, index) => (
                  <i key={index} className={index <= step ? 'on' : ''} />
                ))}
              </div>
              <span className="mono onboarding-stepno">{step + 1} / {STEPS.length}</span>
            </div>
            <div className="onboarding-body">
              <span className="onboarding-icon">
                <current.icon size={30} strokeWidth={1.6} />
              </span>
              <span className="eyebrow">{current.kicker}</span>
              <h2>{current.title}</h2>
              <p>{current.desc}</p>
              {step === STEPS.length - 1 ? (
                <div className="onboarding-shortcuts">
                  <span><Command size={12} /> ⌘/Ctrl + K 全局搜索</span>
                  <span><ShieldCheck size={12} /> 端到端加密默认开启</span>
                  <span><BellRing size={12} /> 桌面通知需授权</span>
                </div>
              ) : null}
            </div>
            <footer className="onboarding-actions">
              <button type="button" className="btn btn-quiet btn-sm" onClick={() => setStep((value) => Math.max(0, value - 1))} disabled={step === 0}>
                上一步
              </button>
              <span className="onboarding-tip">{step < 2 ? '首次使用引导 · 请完整阅读' : '可使用键盘 ← → 切换步骤'}</span>
              {last ? (
                <Btn variant="primary" icon={<Check size={13} />} onClick={finish}>开始使用</Btn>
              ) : (
                <Btn variant="primary" icon={<ChevronRight size={13} />} onClick={() => setStep((value) => Math.min(STEPS.length - 1, value + 1))}>
                  下一步
                </Btn>
              )}
            </footer>
          </motion.div>
        </motion.div>
      ) : null}
    </AnimatePresence>
  );
}
