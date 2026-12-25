import { randomUUID } from 'node:crypto';

const now = Date.now();
const ago = (minutes) => new Date(now - minutes * 60000).toISOString();
const dayISO = (offsetDays, hour = 9, minute = 0) => {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  d.setHours(hour, minute, 0, 0);
  return d.toISOString();
};

const img = (prompt, size = 'landscape_4_3') =>
  `https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=${encodeURIComponent(prompt)}&image_size=${size}`;

const users = [
  ['u1', '林知远', 'linzhiyuan', '产品总监 · 平台管理员', 'd3', 'admin', 'WEPO-0007', '2023-03-12'],
  ['u2', '顾清和', 'guqinghe', '首席执行官', 'd1', 'exec', 'WEPO-0001', '2022-09-01'],
  ['u3', '苏晚晴', 'suwanqing', '人力资源业务伙伴', 'd8', 'manager', 'WEPO-0012', '2023-05-20'],
  ['u4', '陈一鸣', 'chenyiming', '前端工程师', 'd4', 'employee', 'WEPO-0031', '2024-02-18'],
  ['u5', '周叙', 'zhouxu', '后端工程师', 'd4', 'employee', 'WEPO-0034', '2024-03-04'],
  ['u6', '沈蓝', 'shenlan', '视觉设计师', 'd3', 'employee', 'WEPO-0026', '2023-11-06'],
  ['u7', '陆屿', 'luyu', '项目经理', 'd3', 'manager', 'WEPO-0018', '2023-07-17'],
  ['u8', '程野', 'chengye', '基础设施工程师', 'd4', 'employee', 'WEPO-0040', '2024-06-11'],
  ['u9', '许知意', 'xuzhiyi', '品牌内容负责人', 'd5', 'manager', 'WEPO-0021', '2023-08-28'],
  ['u10', '江照', 'jiangzhao', '财务经理', 'd9', 'manager', 'WEPO-0015', '2023-06-05'],
  ['u11', '白露', 'bailu', '行政主管', 'd10', 'manager', 'WEPO-0009', '2022-12-15'],
  ['u12', '韩松', 'hansong', '法务顾问', 'd9', 'employee', 'WEPO-0044', '2024-09-02'],
  ['u13', '温言', 'wenyan', '用户研究员', 'd3', 'employee', 'WEPO-0051', '2025-01-13'],
  ['u14', '顾南', 'gunan', 'Android 工程师', 'd4', 'employee', 'WEPO-0053', '2025-02-24'],
  ['u15', '叶青', 'yeqing', '测试工程师', 'd4', 'employee', 'WEPO-0055', '2025-03-10'],
  ['u16', '宋屿', 'songyu', '运营专员', 'd6', 'employee', 'WEPO-0058', '2025-04-07'],
  ['u17', '唐宁', 'tangning', '生态合作经理', 'd6', 'manager', 'WEPO-0033', '2024-04-15'],
  ['u18', '姜禾', 'jianghe', '青年网络协调人', 'd7', 'manager', 'WEPO-0029', '2023-10-09'],
  ['u19', '方既白', 'fangjibai', '数据分析师', 'd4', 'employee', 'WEPO-0060', '2025-05-19'],
  ['u20', '秦朗', 'qinlang', '产品经理', 'd3', 'employee', 'WEPO-0062', '2025-06-03'],
  ['u21', '夏至', 'xiazhi', '招聘专员', 'd8', 'employee', 'WEPO-0064', '2025-07-01'],
  ['u22', '商陆', 'shanglu', '运维工程师', 'd4', 'employee', 'WEPO-0066', '2025-08-11'],
  ['u23', '简宁', 'jianning', '内容编辑', 'd5', 'employee', 'WEPO-0068', '2025-09-08'],
  ['u24', '池鱼', 'chiyu', '法务助理', 'd9', 'employee', 'WEPO-0070', '2025-10-20']
].map(([id, name, username, title, deptId, role, employeeNo, joinDate]) => ({
  id,
  name,
  username,
  password: 'wepo2026',
  title,
  deptId,
  role,
  employeeNo,
  joinDate,
  email: `${username}@wepo.org`,
  phone: `138${String(10000000 + Number(id.slice(1)) * 137).slice(-8)}`,
  avatarTone: Number(id.slice(1)) % 4,
  status: 'active',
  online: ['u1', 'u2', 'u3', 'u4', 'u6', 'u7'].includes(id)
}));

users.push({
  id: 'bot',
  name: 'WEPO 助手',
  username: 'assistant',
  password: '',
  title: '平台内置助手',
  deptId: 'd2',
  role: 'bot',
  employeeNo: 'BOT-0001',
  joinDate: '2026-01-01',
  email: 'assistant@wepo.org',
  phone: '',
  avatarTone: 3,
  status: 'active',
  online: true
});

const departments = [
  { id: 'd1', name: '总裁办', parentId: null, leaderId: 'u2', memberCount: 6 },
  { id: 'd2', name: '数字科技中心', parentId: 'd1', leaderId: 'u1', memberCount: 48 },
  { id: 'd3', name: '产品与设计部', parentId: 'd2', leaderId: 'u1', memberCount: 16 },
  { id: 'd4', name: '工程研发部', parentId: 'd2', leaderId: 'u5', memberCount: 32 },
  { id: 'd5', name: '品牌与体验中心', parentId: 'd1', leaderId: 'u9', memberCount: 12 },
  { id: 'd6', name: '环保科技事业部', parentId: 'd1', leaderId: 'u17', memberCount: 64 },
  { id: 'd7', name: '全球青年网络', parentId: 'd1', leaderId: 'u18', memberCount: 128 },
  { id: 'd8', name: '人力资源部', parentId: 'd1', leaderId: 'u3', memberCount: 9 },
  { id: 'd9', name: '财务与法务部', parentId: 'd1', leaderId: 'u10', memberCount: 7 },
  { id: 'd10', name: '行政运营部', parentId: 'd1', leaderId: 'u11', memberCount: 11 }
];

const conversations = [
  {
    id: 'c1',
    type: 'group',
    name: 'WEPO 全员群',
    ownerId: 'u2',
    memberIds: ['u1', 'u2', 'u3', 'u4', 'u5', 'u6', 'u7', 'u8', 'u9', 'u10', 'u11', 'u12'],
    memberCount: 10000,
    allHands: true,
    description: '全球成员 10,000 人 · 全员公告与重要同步',
    announcement: '全员群所有成员均可发言；重要通知请同步发布至公告系统。',
    pinned: ['u1'],
    muted: [],
    createdAt: ago(60 * 24 * 400)
  },
  {
    id: 'c2',
    type: 'group',
    name: '产品与设计部',
    ownerId: 'u1',
    memberIds: ['u1', 'u3', 'u6', 'u7', 'u13', 'u20'],
    memberCount: 6,
    description: '产品、设计、研究协同',
    announcement: '每周一 10:00 设计评审，材料提前一天上传云盘。',
    pinned: ['u1'],
    muted: [],
    createdAt: ago(60 * 24 * 260)
  },
  {
    id: 'c3',
    type: 'group',
    name: 'Alpha 项目攻坚组',
    ownerId: 'u7',
    memberIds: ['u1', 'u4', 'u5', 'u6', 'u7', 'u8', 'u15'],
    memberCount: 7,
    description: 'wepo 1.0 核心链路攻坚',
    announcement: '每日 09:30 站会，阻塞项当天升级。',
    pinned: [],
    muted: [],
    createdAt: ago(60 * 24 * 60)
  },
  {
    id: 'c4',
    type: 'group',
    name: 'Q4 战略研讨会',
    ownerId: 'u2',
    memberIds: ['u1', 'u2', 'u3', 'u7', 'u9', 'u10', 'u17'],
    memberCount: 7,
    description: 'Q4 目标与资源分配',
    announcement: '会议材料已上传企业云盘 / 战略研讨 / Q4。',
    pinned: [],
    muted: [],
    createdAt: ago(60 * 24 * 30)
  },
  {
    id: 'c5',
    type: 'group',
    name: '行政与制度通知',
    ownerId: 'u11',
    memberIds: ['u1', 'u2', 'u3', 'u10', 'u11', 'u12'],
    memberCount: 6,
    description: '制度、假期、办公服务',
    announcement: '报修与访客登记请使用工作台应用。',
    pinned: [],
    muted: ['u1'],
    createdAt: ago(60 * 24 * 300)
  },
  { id: 'c6', type: 'direct', name: '顾清和', ownerId: 'u2', memberIds: ['u1', 'u2'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 200) },
  { id: 'c7', type: 'direct', name: '苏晚晴', ownerId: 'u3', memberIds: ['u1', 'u3'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 180) },
  { id: 'c8', type: 'direct', name: '陈一鸣', ownerId: 'u4', memberIds: ['u1', 'u4'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 150) },
  { id: 'c9', type: 'direct', name: '沈蓝', ownerId: 'u6', memberIds: ['u1', 'u6'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 140) },
  { id: 'c10', type: 'direct', name: '江照', ownerId: 'u10', memberIds: ['u1', 'u10'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 120) },
  { id: 'c11', type: 'system', name: 'WEPO 助手', ownerId: 'u1', memberIds: ['u1', 'bot'], memberCount: 2, description: '平台内置助手，可查询考勤、审批与会议', pinned: ['u1'], muted: [], createdAt: ago(60 * 24 * 90) },
  { id: 'c12', type: 'direct', name: '陆屿', ownerId: 'u7', memberIds: ['u1', 'u7'], memberCount: 2, description: '', pinned: [], muted: [], createdAt: ago(60 * 24 * 80) }
];

const msg = (id, conversationId, senderId, content, minutes, extra = {}) => ({
  id,
  conversationId,
  senderId,
  type: 'text',
  content,
  createdAt: ago(minutes),
  readBy: extra.readBy || ['u1', senderId],
  recalled: false,
  ...extra
});

const messages = [
  msg('m101', 'c1', 'u2', '各位伙伴，Q4 全员大会定于本月 18 日 14:00，采用线上 + 重庆主会场同步进行。请各部门负责人于本周五前提交 3 分钟回顾材料。', 60 * 26, { readBy: ['u2'] }),
  msg('m102', 'c1', 'u11', '会议链接与分会场安排已更新在公告系统，请在「全员公告」中查看。', 60 * 25, { readBy: ['u2', 'u11'] }),
  msg('m103', 'c1', 'u18', '全球青年网络的伙伴们可以申请线上发言席位，截止时间为本周四 18:00。', 60 * 24, { readBy: ['u2', 'u11', 'u18'] }),
  msg('m104', 'c1', 'u9', '本次大会主视觉已定稿，荧光绿与纸白的组合，稍后在朋友圈同步一版。', 60 * 6, { readBy: ['u1', 'u2', 'u9', 'u11'] }),
  msg('m105', 'c1', 'u1', '产品侧材料我今天下班前提交，包含 wepo 1.0 的演示。', 60 * 5, { readBy: ['u1'] }),
  {
    ...msg('m106', 'c1', 'u2', '先把主视觉发出来看看。', 60 * 4, { readBy: ['u1', 'u2'] }),
    type: 'image',
    content: '',
    meta: { url: img('swiss international style poster, warm paper background, acid green accent, geometric typography, minimal, high contrast, editorial design'), name: 'Q4 大会主视觉.png' }
  },
  msg('m107', 'c1', 'u6', '字体用的是 Archivo 900，标题压得很紧，整体会更工程感。', 60 * 3, { readBy: ['u1', 'u2', 'u6'] }),

  msg('m201', 'c2', 'u7', '设计评审挪到明天 10:30，会议室 A 已经订好。', 60 * 20, { readBy: ['u1', 'u7'] }),
  msg('m202', 'c2', 'u6', '新的会话列表做了两版：一版偏密度，一版偏留白。我倾向后者，但消息预览会少一行。', 60 * 19, { readBy: ['u1', 'u6', 'u7'] }),
  {
    ...msg('m203', 'c2', 'u6', '两版都放在云盘的「设计评审 / 11月」里。', 60 * 18, { readBy: ['u1', 'u6'] }),
    type: 'file',
    content: '',
    meta: { name: '会话列表-方案A-B.fig', size: 18432000, ext: 'fig' }
  },
  msg('m204', 'c2', 'u1', '偏留白那版，但把未读数和置顶收进右侧的窄栏，信息量能补回来。', 60 * 17, { readBy: ['u1', 'u6'] }),
  msg('m205', 'c2', 'u13', '我补充一下调研结论：用户对「未读分组」的点击率比「全部」高 27%。', 60 * 16, { readBy: ['u1', 'u13'] }),
  msg('m206', 'c2', 'u7', '收到，明天评审按这个方向收敛。', 60 * 15, { readBy: ['u1', 'u7'] }),

  msg('m301', 'c3', 'u7', '今天站会同步：消息同步链路已经打通，剩余是万人群的读扩散压测。', 60 * 32, { readBy: ['u1', 'u7'] }),
  msg('m302', 'c3', 'u5', '服务端游标补拉跑通了，弱网重连不丢消息。今晚会跑一轮 5000 在线。', 60 * 31, { readBy: ['u1', 'u5', 'u7'] }),
  msg('m303', 'c3', 'u8', '压测环境已扩容到 12 个节点，监控看板在 Grafana / wepo-gateway。', 60 * 30, { readBy: ['u1', 'u8'] }),
  msg('m304', 'c3', 'u1', '万人群先把 @全体 和已读明细降级，优先保证消息到达。', 60 * 29, { readBy: ['u1'] }),
  msg('m305', 'c3', 'u4', '前端这块我加了虚拟列表，10000 条消息滚动不卡。', 60 * 28, { readBy: ['u1', 'u4'] }),

  msg('m401', 'c4', 'u2', 'Q4 三个关键词：留存、效率、全球化。预算向产品和基础设施倾斜。', 60 * 48, { readBy: ['u1', 'u2'] }),
  msg('m402', 'c4', 'u10', '财务侧建议把差旅与采购合并进一个费控看板，能省掉重复审批。', 60 * 47, { readBy: ['u1', 'u10'] }),
  msg('m403', 'c4', 'u3', '人力这边会同步组织盘点和关键岗位补位计划。', 60 * 46, { readBy: ['u1', 'u3'] }),
  msg('m404', 'c4', 'u1', '产品路线按 M1–M4 推进，M1 只保通信主链路，不接受范围扩张。', 60 * 45, { readBy: ['u1'] }),

  msg('m501', 'c5', 'u11', '本周五 18:00 进行办公区消防演练，请各楼层负责人组织清点。', 60 * 70, { readBy: ['u1', 'u11'] }),
  msg('m502', 'c5', 'u12', '新版《合同审批管理办法》已生效，合同类审批必须附对方资质文件。', 60 * 69, { readBy: ['u1', 'u12'] }),
  msg('m503', 'c5', 'u11', '访客系统升级完成，前台扫码登记即可。', 60 * 68, { readBy: ['u1', 'u11'] }),

  msg('m601', 'c6', 'u2', 'wepo 的定位不要再摇摆，就做「通信 + 办公」的一体化，不要做成大而全的门户。', 60 * 12, { readBy: ['u1', 'u2'] }),
  msg('m602', 'c6', 'u1', '同意。首屏一定是消息，工作台是第二入口。', 60 * 11, { readBy: ['u1'] }),
  msg('m603', 'c6', 'u2', '另外端到端加密要默认开，合规托管做成企业可选，别默认开审计。', 60 * 10, { readBy: ['u1', 'u2'] }),
  msg('m604', 'c6', 'u1', '明白，保密会话和合规会话两套策略并行。', 60 * 9, { readBy: ['u1'] }),

  msg('m701', 'c7', 'u3', '林老师，陈一鸣的请假单在你那边，麻烦今天处理一下。', 60 * 14, { readBy: ['u1', 'u3'] }),
  msg('m702', 'c7', 'u1', '看到了，下午统一过一遍待办。', 60 * 13, { readBy: ['u1'] }),
  msg('m703', 'c7', 'u3', '好的。另外下周一有新同事入职，需要你做一个 20 分钟的产品介绍。', 60 * 12.5, { readBy: ['u1', 'u3'] }),

  msg('m801', 'c8', 'u4', '会话列表的虚拟滚动我压到 6000 条了，周五可以提测。', 60 * 8, { readBy: ['u1', 'u4'] }),
  msg('m802', 'c8', 'u1', '好，提测前把弱网和断线重连的用例补上。', 60 * 7, { readBy: ['u1'] }),
  {
    ...msg('m803', 'c8', 'u4', '这是录屏，重点看滚动和输入框的跟随。', 60 * 6.5, { readBy: ['u1', 'u4'] }),
    type: 'file',
    content: '',
    meta: { name: '会话性能录屏.mp4', size: 26400000, ext: 'mp4' }
  },

  msg('m901', 'c9', 'u6', '主视觉的第二版把绿色面积收了一点，你看下。', 60 * 5.5, { readBy: ['u1', 'u6'] }),
  msg('m902', 'c9', 'u1', '收得对，绿色只留给动作和状态，别做背景。', 60 * 5.2, { readBy: ['u1'] }),
  msg('m903', 'c9', 'u6', '那我今晚出一版动效标注。', 60 * 5, { readBy: ['u1', 'u6'] }),

  msg('m1001', 'c10', 'u10', '这个月的报销截止到 25 号，逾期进下月账期。', 60 * 40, { readBy: ['u1', 'u10'] }),
  msg('m1002', 'c10', 'u1', '我这边有两笔差旅，明天提交。', 60 * 39, { readBy: ['u1'] }),

  msg('m1101', 'c11', 'u1', '今天有什么需要我处理的？', 60 * 3, { readBy: ['u1'] }),
  msg('m1102', 'c11', 'bot', '你有 3 条待审批、1 场 14:30 的会议、2 条未读公告。', 60 * 2.9, { readBy: ['u1', 'bot'] }),

  msg('m1201', 'c12', 'u7', 'M1 的验收清单我整理好了，放在云盘 / 项目管理 / M1。', 60 * 4.5, { readBy: ['u1', 'u7'] }),
  msg('m1202', 'c12', 'u1', '收到，我下午过一遍。', 60 * 4, { readBy: ['u1'] })
];

const moments = [
  {
    id: 'mo1',
    authorId: 'u9',
    content: 'Q4 全员大会主视觉定稿。纸白、墨黑、一线荧光绿——克制的秩序里留一个爆点。',
    images: [img('swiss style event poster on warm paper, acid green geometric accent, bold black typography, minimal grid, studio photography')],
    visibility: '全员可见',
    createdAt: ago(60 * 4),
    likes: ['u1', 'u2', 'u6', 'u7', 'u11'],
    comments: [
      { id: 'mc1', userId: 'u6', content: '绿色这一笔很稳，像信号灯。', createdAt: ago(60 * 3.6) },
      { id: 'mc2', userId: 'u2', content: '有力量，保持这个方向。', createdAt: ago(60 * 3.2) }
    ]
  },
  {
    id: 'mo2',
    authorId: 'u4',
    content: '万人群消息列表压到 10000 条，滚动仍然跟手。虚拟列表 + 游标补拉，今晚继续压弱网。',
    images: [img('developer workstation at night, code editor on ultrawide monitor, minimal dark room, cinematic photography')],
    visibility: '产品与设计部',
    createdAt: ago(60 * 7),
    likes: ['u1', 'u5', 'u7', 'u8', 'u15'],
    comments: [
      { id: 'mc3', userId: 'u5', content: '把重连的日志也发我一份。', createdAt: ago(60 * 6.5) }
    ]
  },
  {
    id: 'mo3',
    authorId: 'u18',
    content: '全球青年网络的 12 月行动营开放报名，这次有 23 个国家的伙伴参与。',
    images: [img('diverse young volunteers collaborating in a bright airy hall, documentary photography, natural light, green plants')],
    visibility: '全员可见',
    createdAt: ago(60 * 22),
    likes: ['u2', 'u3', 'u9', 'u17'],
    comments: []
  },
  {
    id: 'mo4',
    authorId: 'u11',
    content: '茶水间换了新的手冲设备，行政这边每周三下午会有咖啡角。',
    images: [img('minimal office pantry with pour over coffee setup, warm morning light, editorial photography')],
    visibility: '全员可见',
    createdAt: ago(60 * 30),
    likes: ['u1', 'u3', 'u6', 'u10', 'u13', 'u20'],
    comments: [
      { id: 'mc4', userId: 'u13', content: '周三下午的会请尽量别排。', createdAt: ago(60 * 29) }
    ]
  },
  {
    id: 'mo5',
    authorId: 'u1',
    content: 'wepo 的第一条朋友圈。把沟通和办公收进一个入口，剩下的交给时间和迭代。',
    images: [],
    visibility: '全员可见',
    createdAt: ago(60 * 50),
    likes: ['u2', 'u3', 'u4', 'u6', 'u7', 'u9', 'u11'],
    comments: [
      { id: 'mc5', userId: 'u2', content: '开始。', createdAt: ago(60 * 49) }
    ]
  },
  {
    id: 'mo6',
    authorId: 'u6',
    content: '新的图标系统：1px 描边，零圆角，30 度斜切。做减法比做加法难。',
    images: [img('grid of minimal line icons on warm paper, black 1px strokes, swiss design, flat lay')],
    visibility: '产品与设计部',
    createdAt: ago(60 * 75),
    likes: ['u1', 'u9', 'u13', 'u20'],
    comments: []
  }
];

const approval = (id, title, type, applicantId, amount, reason, status, steps, minutes, form = {}) => ({
  id,
  title,
  type,
  applicantId,
  amount,
  reason,
  status,
  steps,
  createdAt: ago(minutes),
  form
});

const approvals = [
  approval('a1', '陈一鸣 · 年假申请（2 天）', '请假', 'u4', null, '家中有事，申请 11 月 14 日至 15 日年假两天，工作已交接给周叙。', 'pending', [
    { name: '直属主管', approverId: 'u1', status: 'pending', comment: '', time: null },
    { name: '人力资源', approverId: 'u3', status: 'waiting', comment: '', time: null }
  ], 60 * 26, { 假期类型: '年假', 开始时间: '11-14 09:00', 结束时间: '11-15 18:00', 时长: '2 天' }),
  approval('a2', '沈蓝 · 设计工具订阅报销', '报销', 'u6', 3860, 'Figma 团队版年费与字体授权，发票已上传。', 'pending', [
    { name: '直属主管', approverId: 'u1', status: 'pending', comment: '', time: null },
    { name: '财务复核', approverId: 'u10', status: 'waiting', comment: '', time: null }
  ], 60 * 28, { 费用类型: '软件订阅', 金额: '¥3,860.00', 发票: '3 张' }),
  approval('a3', '陆屿 · 研发设备采购', '采购', 'u7', 24999, 'Alpha 项目需要一台 Mac Studio 做构建与压测，现有设备性能不足。', 'pending', [
    { name: '部门负责人', approverId: 'u1', status: 'pending', comment: '', time: null },
    { name: '财务审批', approverId: 'u10', status: 'waiting', comment: '', time: null },
    { name: '行政采购', approverId: 'u11', status: 'waiting', comment: '', time: null }
  ], 60 * 30, { 采购物品: 'Mac Studio M3 Ultra', 数量: '1', 预算科目: '研发设备' }),
  approval('a4', '苏晚晴 · 新员工入职设备申请', '采购', 'u3', 12800, '下周一两名新同事入职，需配置笔记本电脑与显示器。', 'approved', [
    { name: '部门负责人', approverId: 'u1', status: 'approved', comment: '同意，按标准配置。', time: ago(60 * 40) },
    { name: '行政采购', approverId: 'u11', status: 'approved', comment: '已下单。', time: ago(60 * 38) }
  ], 60 * 44),
  approval('a5', '周叙 · 周末加班申请', '加班', 'u5', null, '周六进行万人群压测，预计 8 小时。', 'rejected', [
    { name: '直属主管', approverId: 'u1', status: 'rejected', comment: '压测改到周三晚，避免连续加班。', time: ago(60 * 52) }
  ], 60 * 54),
  approval('a6', '林知远 · 上海客户拜访出差', '出差', 'u1', 6200, '拜访两家潜在客户，同步 wepo 私有化部署方案。', 'approved', [
    { name: '直属上级', approverId: 'u2', status: 'approved', comment: '注意控制行程。', time: ago(60 * 60) },
    { name: '财务备案', approverId: 'u10', status: 'approved', comment: '预算已锁定。', time: ago(60 * 58) }
  ], 60 * 64, { 目的地: '上海', 开始时间: '11-20', 结束时间: '11-22', 预算: '¥6,200' }),
  approval('a7', '许知意 · 品牌拍摄合同用印', '用印', 'u9', null, 'Q4 品牌拍摄合同，金额 8.6 万元，对方资质已核验。', 'pending', [
    { name: '法务审核', approverId: 'u12', status: 'approved', comment: '条款无异议。', time: ago(60 * 20) },
    { name: '分管领导', approverId: 'u1', status: 'pending', comment: '', time: null }
  ], 60 * 24),
  approval('a8', '江照 · 季度预算调整', '付款', 'u10', 150000, 'Q4 基础设施扩容与安全测评费用追加。', 'approved', [
    { name: '财务负责人', approverId: 'u2', status: 'approved', comment: '同意，按季度节奏执行。', time: ago(60 * 80) }
  ], 60 * 84),
  approval('a9', '林知远 · 产品团队团建费用', '报销', 'u1', 4800, '产品与设计部季度团建，共 12 人。', 'pending', [
    { name: '财务复核', approverId: 'u10', status: 'pending', comment: '', time: null }
  ], 60 * 8),
  approval('a10', '温言 · 用户研究外部访谈费用', '付款', 'u13', 9000, '12 位目标用户深度访谈，含礼品与场地。', 'withdrawn', [
    { name: '直属主管', approverId: 'u1', status: 'waiting', comment: '', time: null }
  ], 60 * 100)
];

const documents = [
  {
    id: 'doc1',
    title: '关于发布《wepo 平台管理办法（试行）》的通知',
    docNo: 'WEPO〔2026〕18号',
    type: '发文',
    secrecy: '内部',
    status: '已签发',
    authorId: 'u12',
    createdAt: ago(60 * 36),
    content:
      '为规范 wepo 平台的使用与管理，明确账号、消息、文件与审批的权责边界，现发布《wepo 平台管理办法（试行）》，自发布之日起施行。请各部门组织学习并遵照执行。',
    steps: [
      { name: '拟稿', userId: 'u12', status: 'done', time: ago(60 * 40) },
      { name: '核稿', userId: 'u11', status: 'done', time: ago(60 * 38) },
      { name: '会签', userId: 'u1', status: 'done', time: ago(60 * 37) },
      { name: '签发', userId: 'u2', status: 'done', time: ago(60 * 36) }
    ],
    attachments: ['wepo平台管理办法（试行）.pdf']
  },
  {
    id: 'doc2',
    title: '关于开展 2026 年第四季度安全生产检查的通知',
    docNo: 'WEPO〔2026〕19号',
    type: '发文',
    secrecy: '公开',
    status: '会签中',
    authorId: 'u11',
    createdAt: ago(60 * 10),
    content: '定于本月 20 日至 25 日开展办公区与机房安全生产检查，请各部门配合。',
    steps: [
      { name: '拟稿', userId: 'u11', status: 'done', time: ago(60 * 12) },
      { name: '核稿', userId: 'u12', status: 'done', time: ago(60 * 11) },
      { name: '会签', userId: 'u1', status: 'current', time: null },
      { name: '签发', userId: 'u2', status: 'waiting', time: null }
    ],
    attachments: ['安全生产检查清单.xlsx']
  },
  {
    id: 'doc3',
    title: '关于申请增加 wepo 基础设施预算的请示',
    docNo: 'WEPO〔2026〕签 07号',
    type: '签报',
    secrecy: '秘密',
    status: '待签发',
    authorId: 'u1',
    createdAt: ago(60 * 20),
    content: '为满足万人群与端到端加密的压测与合规要求，申请追加基础设施预算 15 万元。',
    steps: [
      { name: '拟稿', userId: 'u1', status: 'done', time: ago(60 * 22) },
      { name: '核稿', userId: 'u10', status: 'done', time: ago(60 * 21) },
      { name: '签发', userId: 'u2', status: 'current', time: null }
    ],
    attachments: ['基础设施预算明细.xlsx']
  },
  {
    id: 'doc4',
    title: '关于商请提供园区访客数据的函',
    docNo: 'WEPO〔2026〕收 42号',
    type: '收文',
    secrecy: '内部',
    status: '办理中',
    authorId: 'u11',
    createdAt: ago(60 * 48),
    content: '园区管理处来函，商请提供本月访客统计数据，用于安全管理评估。',
    steps: [
      { name: '收文登记', userId: 'u11', status: 'done', time: ago(60 * 48) },
      { name: '承办', userId: 'u1', status: 'current', time: null },
      { name: '归档', userId: 'u11', status: 'waiting', time: null }
    ],
    attachments: ['园区来函.pdf']
  },
  {
    id: 'doc5',
    title: 'wepo 1.0 上线发布公告（内部）',
    docNo: 'WEPO〔2026〕20号',
    type: '发文',
    secrecy: '内部',
    status: '拟稿',
    authorId: 'u1',
    createdAt: ago(60 * 4),
    content: 'wepo 1.0 计划于本月底开放全员使用，首期覆盖消息、通讯录、考勤、审批、公告与云盘。',
    steps: [
      { name: '拟稿', userId: 'u1', status: 'current', time: null },
      { name: '核稿', userId: 'u9', status: 'waiting', time: null },
      { name: '签发', userId: 'u2', status: 'waiting', time: null }
    ],
    attachments: []
  },
  {
    id: 'doc6',
    title: '关于规范合同用印流程的通知',
    docNo: 'WEPO〔2026〕15号',
    type: '发文',
    secrecy: '内部',
    status: '已归档',
    authorId: 'u12',
    createdAt: ago(60 * 60 * 24 * 12),
    content: '自即日起，合同用印统一通过 wepo 审批提交，附对方资质与法务意见。',
    steps: [
      { name: '拟稿', userId: 'u12', status: 'done', time: ago(60 * 60 * 24 * 13) },
      { name: '会签', userId: 'u1', status: 'done', time: ago(60 * 60 * 24 * 12.5) },
      { name: '签发', userId: 'u2', status: 'done', time: ago(60 * 60 * 24 * 12) },
      { name: '归档', userId: 'u11', status: 'done', time: ago(60 * 60 * 24 * 11.8) }
    ],
    attachments: ['合同用印流程.pdf']
  }
];

const announcements = [
  {
    id: 'an1',
    title: '关于召开 2026 年第四季度全员大会的通知',
    content:
      '定于本月 18 日 14:00 召开 Q4 全员大会，采用线上直播与重庆主会场同步进行。请各部门负责人于本周五 18:00 前提交 3 分钟回顾材料，全体员工准时参加。',
    authorId: 'u11',
    scope: '全员',
    category: '公司通知',
    pinned: true,
    createdAt: ago(60 * 26),
    readBy: ['u1', 'u2', 'u3', 'u4']
  },
  {
    id: 'an2',
    title: 'wepo 平台内测开放：首批 200 个账号',
    content:
      'wepo 1.0 今日开放首批内测账号，覆盖产品、研发、设计与职能部门。内测期间如遇问题，请通过工作台「问题反馈」提交。',
    authorId: 'u1',
    scope: '全员',
    category: '产品动态',
    pinned: true,
    createdAt: ago(60 * 50),
    readBy: ['u1', 'u2', 'u4', 'u5', 'u6']
  },
  {
    id: 'an3',
    title: '办公区消防演练安排',
    content: '本周五 18:00 进行消防演练，请各楼层负责人组织清点，演练期间电梯暂停使用。',
    authorId: 'u11',
    scope: '全员',
    category: '行政通知',
    pinned: false,
    createdAt: ago(60 * 70),
    readBy: ['u1', 'u11']
  },
  {
    id: 'an4',
    title: '《合同审批管理办法》修订生效',
    content: '新版办法自即日起生效，合同类审批须附对方资质文件与法务意见，旧流程同步停用。',
    authorId: 'u12',
    scope: '全员',
    category: '制度发布',
    pinned: false,
    createdAt: ago(60 * 90),
    readBy: ['u1', 'u10', 'u12']
  },
  {
    id: 'an5',
    title: '产品与设计部：设计评审时间调整',
    content: '本周设计评审调整至周三 10:30，地点为 A 会议室，材料请提前上传云盘。',
    authorId: 'u1',
    scope: '产品与设计部',
    category: '部门通知',
    pinned: false,
    createdAt: ago(60 * 18),
    readBy: ['u1', 'u6', 'u7']
  },
  {
    id: 'an6',
    title: '12 月全球青年行动营报名开启',
    content: '23 个国家的伙伴将参与本次行动营，报名截止 11 月 30 日，欢迎推荐候选人。',
    authorId: 'u18',
    scope: '全员',
    category: '全球网络',
    pinned: false,
    createdAt: ago(60 * 60 * 30),
    readBy: ['u1', 'u2', 'u3']
  }
];

const drive = [
  { id: 'f1', name: '产品资料', type: 'folder', parentId: null, ownerId: 'u1', createdAt: ago(60 * 60 * 24 * 40), size: 0 },
  { id: 'f2', name: '设计评审', type: 'folder', parentId: 'f1', ownerId: 'u6', createdAt: ago(60 * 60 * 24 * 20), size: 0 },
  { id: 'f3', name: '项目管理', type: 'folder', parentId: null, ownerId: 'u7', createdAt: ago(60 * 60 * 24 * 30), size: 0 },
  { id: 'f4', name: '制度文件', type: 'folder', parentId: null, ownerId: 'u12', createdAt: ago(60 * 60 * 24 * 60), size: 0 },
  { id: 'f5', name: '会议纪要', type: 'folder', parentId: null, ownerId: 'u11', createdAt: ago(60 * 60 * 24 * 25), size: 0 },
  { id: 'f6', name: 'wepo 1.0 产品规划.pdf', type: 'file', parentId: 'f1', ownerId: 'u1', createdAt: ago(60 * 30), size: 4820000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f7', name: '会话列表-方案A-B.pdf', type: 'file', parentId: 'f2', ownerId: 'u6', createdAt: ago(60 * 60 * 26), size: 18432000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f8', name: '图标系统.pdf', type: 'file', parentId: 'f2', ownerId: 'u6', createdAt: ago(60 * 60 * 50), size: 12400000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f9', name: 'M1 验收清单.csv', type: 'file', parentId: 'f3', ownerId: 'u7', createdAt: ago(60 * 5), size: 86000, mime: 'text/csv', ext: 'csv' },
  { id: 'f10', name: 'Q4 战略研讨材料.pdf', type: 'file', parentId: 'f3', ownerId: 'u2', createdAt: ago(60 * 60 * 18), size: 9600000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f11', name: 'wepo平台管理办法（试行）.pdf', type: 'file', parentId: 'f4', ownerId: 'u12', createdAt: ago(60 * 36), size: 1240000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f12', name: '合同用印流程.pdf', type: 'file', parentId: 'f4', ownerId: 'u12', createdAt: ago(60 * 60 * 24 * 12), size: 780000, mime: 'application/pdf', ext: 'pdf' },
  { id: 'f13', name: 'Q4 全员大会纪要.md', type: 'file', parentId: 'f5', ownerId: 'u11', createdAt: ago(60 * 60 * 8), size: 64000, mime: 'text/plain', ext: 'md' },
  { id: 'f14', name: '周会纪要-11月第2周.md', type: 'file', parentId: 'f5', ownerId: 'u11', createdAt: ago(60 * 60 * 60), size: 52000, mime: 'text/plain', ext: 'md' }
];

const events = [
  { id: 'e1', title: '产品与设计评审', start: dayISO(1, 10, 30), end: dayISO(1, 12, 0), location: 'A 会议室', ownerId: 'u1', attendees: ['u1', 'u6', 'u7', 'u13', 'u20'], type: '评审' },
  { id: 'e2', title: 'Alpha 项目站会', start: dayISO(0, 9, 30), end: dayISO(0, 10, 0), location: '线上', ownerId: 'u7', attendees: ['u1', 'u4', 'u5', 'u6', 'u7', 'u8', 'u15'], type: '站会' },
  { id: 'e3', title: 'Q4 全员大会', start: dayISO(15, 14, 0), end: dayISO(15, 16, 0), location: '主会场 + 线上直播', ownerId: 'u11', attendees: ['u1', 'u2', 'u3'], type: '大会' },
  { id: 'e4', title: '1:1 · 顾清和', start: dayISO(0, 14, 30), end: dayISO(0, 15, 0), location: 'CEO 办公室', ownerId: 'u1', attendees: ['u1', 'u2'], type: '沟通' },
  { id: 'e5', title: 'wepo 技术方案评审', start: dayISO(3, 15, 0), end: dayISO(3, 17, 0), location: 'B 会议室', ownerId: 'u5', attendees: ['u1', 'u4', 'u5', 'u8'], type: '评审' },
  { id: 'e6', title: '候选人面试 · 前端', start: dayISO(2, 11, 0), end: dayISO(2, 12, 0), location: '线上', ownerId: 'u3', attendees: ['u3', 'u4', 'u1'], type: '面试' },
  { id: 'e7', title: '全球青年网络月度同步', start: dayISO(6, 20, 0), end: dayISO(6, 21, 30), location: '线上', ownerId: 'u18', attendees: ['u18', 'u2', 'u9'], type: '例会' },
  { id: 'e8', title: '设计评审 · 动效标注', start: dayISO(4, 16, 0), end: dayISO(4, 17, 0), location: '设计区', ownerId: 'u6', attendees: ['u1', 'u6', 'u4'], type: '评审' }
];

const todos = [
  { id: 't1', title: '审批陈一鸣年假申请', done: false, due: dayISO(0, 18, 0), ownerId: 'u1', priority: 'high', related: '审批' },
  { id: 't2', title: '提交 Q4 大会产品侧材料', done: false, due: dayISO(1, 18, 0), ownerId: 'u1', priority: 'high', related: '大会' },
  { id: 't3', title: '过一遍 M1 验收清单', done: false, due: dayISO(0, 20, 0), ownerId: 'u1', priority: 'medium', related: '项目' },
  { id: 't4', title: '回复沈蓝的主视觉反馈', done: true, due: dayISO(-1, 18, 0), ownerId: 'u1', priority: 'medium', related: '设计' },
  { id: 't5', title: '整理上海客户拜访提纲', done: false, due: dayISO(2, 12, 0), ownerId: 'u1', priority: 'medium', related: '出差' },
  { id: 't6', title: '确认新同事产品介绍大纲', done: false, due: dayISO(5, 12, 0), ownerId: 'u1', priority: 'low', related: '招聘' },
  { id: 't7', title: '提交两笔差旅报销', done: false, due: dayISO(3, 18, 0), ownerId: 'u1', priority: 'high', related: '财务' },
  { id: 't8', title: '阅读《平台管理办法》并回复确认', done: true, due: dayISO(-2, 18, 0), ownerId: 'u1', priority: 'low', related: '制度' }
];

const meetings = [
  { id: 'mt1', title: '1:1 · 顾清和', start: dayISO(0, 14, 30), duration: 30, hostId: 'u1', participants: ['u1', 'u2'], status: 'upcoming', roomCode: 'WEPO-4302' },
  { id: 'mt2', title: 'Alpha 项目站会', start: dayISO(0, 9, 30), duration: 30, hostId: 'u7', participants: ['u1', 'u4', 'u5', 'u6', 'u7', 'u8', 'u15'], status: 'ended', roomCode: 'WEPO-1120' },
  { id: 'mt3', title: 'wepo 技术方案评审', start: dayISO(3, 15, 0), duration: 120, hostId: 'u5', participants: ['u1', 'u4', 'u5', 'u8'], status: 'upcoming', roomCode: 'WEPO-7781' },
  { id: 'mt4', title: 'Q4 战略研讨', start: dayISO(5, 10, 0), duration: 180, hostId: 'u2', participants: ['u1', 'u2', 'u3', 'u7', 'u9', 'u10', 'u17'], status: 'upcoming', roomCode: 'WEPO-2210' },
  { id: 'mt5', title: '设计评审 · 动效标注', start: dayISO(4, 16, 0), duration: 60, hostId: 'u6', participants: ['u1', 'u4', 'u6'], status: 'upcoming', roomCode: 'WEPO-9083' }
];

const attendance = [];
{
  const today = new Date();
  const year = today.getFullYear();
  const month = today.getMonth();
  const todayDate = today.getDate();
  for (let d = 1; d <= todayDate; d += 1) {
    const date = new Date(year, month, d);
    const week = date.getDay();
    const dateStr = `${year}-${String(month + 1).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    if (week === 0 || week === 6) {
      attendance.push({ id: `att-${dateStr}`, userId: 'u1', date: dateStr, clockIn: null, clockOut: null, status: '休息', location: '', method: '' });
      continue;
    }
    const late = [4, 11, 19].includes(d);
    attendance.push({
      id: `att-${dateStr}`,
      userId: 'u1',
      date: dateStr,
      clockIn: late ? '09:38' : '08:5' + (d % 9),
      clockOut: d === todayDate ? null : '18:3' + (d % 9),
      status: d === todayDate ? '打卡中' : late ? '迟到' : '正常',
      location: '重庆总部 · 18F',
      method: d % 3 === 0 ? '人脸识别' : d % 3 === 1 ? 'Wi-Fi' : 'GPS'
    });
  }
}

const auditLogs = Array.from({ length: 36 }, (_, i) => {
  const actions = [
    '登录平台', '查看通讯录', '导出考勤报表', '审批通过', '审批驳回', '上传文件',
    '创建群聊', '修改权限', '查看审计日志', '导出工资条', '删除文件', '发布公告'
  ];
  const user = users[(i * 5) % users.length];
  return {
    id: `log${i + 1}`,
    userId: user.id,
    action: actions[i % actions.length],
    target: ['组织架构', '考勤报表', '审批单 A-1024', '云盘 / 制度文件', '全员群', '工资条', '公告 AN-03'][i % 7],
    ip: `10.20.${(i % 12) + 1}.${(i * 7) % 200 + 10}`,
    createdAt: ago(i * 37 + 5)
  };
});

const notifications = [
  { id: 'n1', userId: 'u1', type: 'approval', title: '陈一鸣提交了年假申请', body: '等待你的审批 · 2 天', read: false, createdAt: ago(60 * 26), link: '/approvals/a1' },
  { id: 'n2', userId: 'u1', type: 'mention', title: '苏晚晴在「产品与设计部」提到了你', body: '设计评审材料已经上传', read: false, createdAt: ago(60 * 14), link: '/chat/c2' },
  { id: 'n3', userId: 'u1', type: 'document', title: '公文待会签', body: '《关于开展 2026 年第四季度安全生产检查的通知》', read: false, createdAt: ago(60 * 10), link: '/documents/doc2' },
  { id: 'n4', userId: 'u1', type: 'announcement', title: '新公告：Q4 全员大会', body: '本月 18 日 14:00，线上 + 主会场', read: true, createdAt: ago(60 * 26), link: '/announcements/an1' },
  { id: 'n5', userId: 'u1', type: 'meeting', title: '会议提醒', body: '1:1 · 顾清和，14:30 开始', read: true, createdAt: ago(60 * 1), link: '/meetings' },
  { id: 'n6', userId: 'u1', type: 'system', title: '新设备登录确认', body: 'Windows · 重庆 · 10.20.3.18', read: true, createdAt: ago(60 * 60 * 20), link: '/settings' }
];

export function createSeed() {
  return {
    tenant: {
      name: 'WEPO 维科生态',
      short: 'WEPO',
      sub: 'GLOBAL YOUTH NETWORK',
      slogan: '数字，重构协作引力',
      domain: 'wepo.org',
      founded: '2022'
    },
    departments,
    users,
    conversations,
    messages,
    moments,
    approvals,
    documents,
    announcements,
    drive,
    events,
    todos,
    meetings,
    attendance,
    auditLogs,
    notifications,
    keys: {},
    deviceKeys: {},
    keyHistory: {},
    sessions: {},
    registerLinks: [],
    meta: { seededAt: new Date().toISOString(), version: 1 }
  };
}

/**
 * 生产环境初始数据：仅保留组织架构、一个管理员与内置助手，不含任何演示用户和业务数据。
 * 管理员首次启动时由环境变量 ADMIN_USERNAME / ADMIN_PASSWORD 指定，密码在服务启动时自动哈希入库。
 */
export function createCleanSeed({ adminUsername = 'admin', adminPassword = '', adminName = '管理员' } = {}) {
  const cleanDepartments = [
    { id: 'd1', name: '常任理事会', parentId: null, leaderId: 'u1', memberCount: 1 },
    { id: 'd5', name: '科学顾问委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd6', name: '项目管理部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd7', name: '国际合作部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd8', name: '科学传播部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd9', name: '志愿者人力资源部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd10', name: '财务与合规部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd11', name: '校园发展部', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd12', name: '青年动员委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd13', name: '生态保护项目委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd14', name: '环境政策与法律委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd15', name: '技术与数据委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd16', name: '国际事务委员会', parentId: null, leaderId: '', memberCount: 0 },
    { id: 'd17', name: '教育科普委员会', parentId: null, leaderId: '', memberCount: 0 }
  ];
  const today = new Date().toISOString().slice(0, 10);
  const admin = {
    id: 'u1',
    name: adminName,
    username: adminUsername,
    password: adminPassword,
    title: '平台管理员',
    deptId: 'd1',
    role: 'admin',
    employeeNo: 'WEPO-0001',
    joinDate: today,
    email: `${adminUsername}@wepo.org`,
    phone: '',
    avatarTone: 0,
    status: 'active',
    online: false,
    settings: { phoneVisible: false }
  };
  const bot = {
    id: 'bot',
    name: 'WEPO 助手',
    username: 'assistant',
    password: '',
    title: '平台内置助手',
    deptId: 'd2',
    role: 'bot',
    employeeNo: 'BOT-0001',
    joinDate: '2026-01-01',
    email: 'assistant@wepo.org',
    phone: '',
    avatarTone: 3,
    status: 'active',
    online: true
  };
  return {
    tenant: {
      name: 'WEPO 维科生态',
      short: 'WEPO',
      sub: 'GLOBAL YOUTH NETWORK',
      slogan: '数字，重构协作引力',
      domain: 'wepo.org',
      founded: '2022'
    },
    departments: cleanDepartments,
    users: [admin, bot],
    conversations: [],
    messages: [],
    moments: [],
    approvals: [],
    documents: [],
    announcements: [],
    drive: [],
    events: [],
    todos: [],
    meetings: [],
    attendance: [],
    auditLogs: [],
    notifications: [],
    keys: {},
    deviceKeys: {},
    keyHistory: {},
    sessions: {},
    registerLinks: [],
    meta: { seededAt: new Date().toISOString(), version: 1 }
  };
}
