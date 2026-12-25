import baseDict from './i18n-dict.json';

export type Lang = 'zh' | 'en';

/** Web 端补充词条（优先于移动端字典）。 */
const supplement: Record<string, string> = {
  '消息': 'Messages',
  '通讯录': 'Contacts',
  '工作台': 'Workbench',
  '朋友圈': 'Moments',
  '云盘': 'Drive',
  '日程': 'Calendar',
  '办公': 'Office',
  '更多': 'More',
  '考勤': 'Attendance',
  '审批': 'Approvals',
  '公文': 'Documents',
  '公告': 'Announcements',
  '会议': 'Meetings',
  '人事': 'HR',
  '工具': 'Tools',
  '管理': 'Admin',
  '设置': 'Settings',
  '通知中心': 'Notifications',
  '黑名单': 'Blacklist',
  '关于': 'About',
  '关于与协议': 'About & Legal',
  '全局搜索': 'Global Search',
  '搜索消息、文件、公文': 'Search messages, files, documents',
  '消息中心': 'Messages',
  '组织与通讯录': 'Organization',
  '云端存储': 'Cloud Drive',
  '日程与待办': 'Calendar & Todos',
  '考勤管理': 'Attendance',
  '审批中心': 'Approvals',
  '公文流转': 'Documents',
  '公告系统': 'Announcements',
  '会议协同': 'Meetings',
  '人事管理': 'HR',
  '工具箱': 'Tools',
  '管理后台': 'Admin Console',
  '个人设置': 'Settings',
  '我的资料卡': 'My Profile',
  '退出登录': 'Sign out',
  '退出当前账号？': 'Sign out of this account?',
  '查看全部通知中心 →': 'Open Notification Center →',
  '全部已读': 'Mark all read',
  '通知与提醒': 'Notifications & Alerts',
  '隐私与黑名单': 'Privacy & Blacklist',
  '外观与语言': 'Appearance & Language',
  '账号安全': 'Account Security',
  '加密设置': 'Encryption',
  '个人资料': 'Profile',
  '跟随系统': 'Follow system',
  '纸白 · LIGHT': 'Paper Light',
  '墨夜 · DARK': 'Ink Dark',
  '减少动效': 'Reduce motion',
  '固定装饰纹样': 'Fixed decorative pattern',
  '语言 / Language': 'Language',
  '简体中文': 'Simplified Chinese',
  '浏览器桌面通知': 'Browser desktop notifications',
  '开启桌面通知': 'Enable desktop notifications',
  '新消息通知': 'New message notifications',
  '审批与公文': 'Approvals & documents',
  '公告与 DING': 'Announcements & DING',
  '新消息提示音': 'Message sound',
  'DING 强提醒声音': 'DING alert sound',
  'DING 语音播报': 'DING voice broadcast',
  '免打扰时段': 'Do not disturb',
  '自动下载媒体': 'Auto-download media',
  '试听提示音': 'Test sound',
  '测试 DING 语音': 'Test DING voice',
  '保存资料': 'Save profile',
  '更换头像': 'Change avatar',
  '更换封面': 'Change cover',
  '上传封面': 'Upload cover',
  '移除头像': 'Remove avatar',
  '移除封面': 'Remove cover',
  '黑名单管理': 'Blacklist',
  '打开黑名单': 'Open blacklist',
  '修改密码': 'Change password',
  '解除拉黑': 'Unblock',
  '拉黑': 'Block',
  '已拉黑': 'Blocked',
  '黑名单为空': 'Blacklist is empty',
  '在线预览': 'Preview',
  '分享到聊天': 'Share to chat',
  '下载': 'Download',
  '分享下载直链': 'Copy download link',
  '重命名': 'Rename',
  '删除': 'Delete',
  '新建文件夹': 'New folder',
  '上传文件': 'Upload files',
  '存储空间': 'Storage',
  '全部文件': 'All files',
  '选择要发送到的会话': 'Choose a conversation',
  '合并转发': 'Forward as chat record',
  '聊天记录': 'Chat history',
  '已选': 'Selected',
  '取消多选': 'Cancel selection',
  '清空': 'Clear',
  '全屏输入': 'Fullscreen input',
  '发送': 'Send',
  '取消': 'Cancel',
  '保存': 'Save',
  '保存修改': 'Save changes',
  '确认': 'Confirm',
  '关闭': 'Close',
  '返回': 'Back',
  '加载更早的消息': 'Load earlier messages',
  '搜索会话': 'Search conversations',
  '搜索当前会话内容…': 'Search in this conversation…',
  '输入消息，Enter 发送，Shift+Enter 换行': 'Type a message. Enter to send, Shift+Enter for a new line',
  '输入消息，@ 可提醒成员，Enter 发送': 'Type a message. Use @ to mention, Enter to send',
  '按住说话': 'Hold to talk',
  '松开结束并发送': 'Release to send',
  '发送消息': 'Send message',
  '表情': 'Emoji',
  '图片/视频': 'Image / Video',
  '文件': 'File',
  '提醒成员': 'Mention',
  '回复': 'Reply',
  '复制': 'Copy',
  '复制文本': 'Copy text',
  '转发': 'Forward',
  '多选': 'Select',
  '多选消息': 'Select messages',
  '翻译': 'Translate',
  '翻译消息': 'Translate message',
  '重新翻译': 'Translate again',
  '转文字': 'Transcribe',
  '语音转文字': 'Voice to text',
  '重新转文字': 'Transcribe again',
  '收藏': 'Favorite',
  '取消收藏': 'Unfavorite',
  '存入云盘': 'Save to Drive',
  '撤回': 'Recall',
  '撤回消息': 'Recall message',
  '引用回复': 'Reply with quote',
  '引用': 'Quote',
  '群管理': 'Group settings',
  '群名称': 'Group name',
  '群公告': 'Group announcement',
  '群头像': 'Group avatar',
  '群主': 'Owner',
  '管理员': 'Admin',
  '设为管理员': 'Make admin',
  '取消管理员': 'Remove admin',
  '移出': 'Remove',
  '添加成员': 'Add members',
  '解散群聊': 'Dissolve group',
  '确认解散': 'Dissolve',
  '保存群资料': 'Save group info',
  '会话信息': 'Conversation info',
  '置顶会话': 'Pin conversation',
  '取消置顶': 'Unpin',
  '消息免打扰': 'Mute',
  '关闭免打扰': 'Unmute',
  '删除我的聊天记录': 'Delete my chat history',
  '删除并退出会话': 'Delete and leave',
  '退出会话': 'Leave conversation',
  '发起会话': 'New conversation',
  '创建会话': 'Create conversation',
  'DING 提醒': 'DING alert',
  '发送 DING': 'Send DING',
  '未接来电': 'Missed call',
  '语音回电': 'Voice call back',
  '视频回电': 'Video call back',
  '发消息': 'Message',
  '我知道了': 'Got it',
  '查看并回复': 'View & reply',
  '重播语音': 'Replay voice',
  '紧急提醒': 'Urgent alert',
  '请尽快确认并回复': 'Please confirm and reply as soon as possible',
  '新建日程': 'New event',
  '编辑日程': 'Edit event',
  '新建待办': 'New todo',
  '参会人': 'Attendees',
  '待办清单': 'Todos',
  '高优先级': 'High priority',
  '中优先级': 'Medium priority',
  '低优先级': 'Low priority',
  '紧急': 'Urgent',
  '今天': 'Today',
  '日历': 'Calendar',
  '开始时间': 'Start time',
  '时长（分钟）': 'Duration (minutes)',
  '地点': 'Location',
  '日程标题': 'Event title',
  '编辑并重新提交': 'Edit & resubmit',
  '重新提交': 'Resubmit',
  '退回': 'Return',
  '归档': 'Archive',
  '打印': 'Print',
  '新建公文': 'New document',
  '添加附件': 'Add attachment',
  '附件': 'Attachments',
  '新增成员': 'Add member',
  '重置密码': 'Reset password',
  '强制下线': 'Force sign-out',
  '创建成员并生成密码': 'Create member & generate password',
  '账号凭据（仅显示一次）': 'Credentials (shown once)',
  '复制账号密码': 'Copy credentials',
  '我已保存': 'Saved',
  '职务': 'Position',
  '职位': 'Position',
  '部门': 'Department',
  '角色': 'Role',
  '姓名': 'Name',
  '工号': 'Employee ID',
  '状态': 'Status',
  '操作': 'Actions',
  '成员': 'Member',
  '概览': 'Overview',
  '组织': 'Organization',
  '注册链接': 'Register links',
  '浏览记录': 'View logs',
  '审计日志': 'Audit logs',
  '全部': 'All',
  '未读': 'Unread',
  '群组': 'Groups',
  '仅看未读': 'Unread only',
  '暂无通知': 'No notifications',
  '暂无会话': 'No conversations',
  '选择一个会话': 'Select a conversation',
  '还没有消息': 'No messages yet',
  '发送第一条消息，开始协作': 'Send the first message to start collaborating',
  '联系人': 'Contacts',
  '暂无审批': 'No approvals',
  '同意': 'Approve',
  '驳回': 'Reject',
  '转交': 'Transfer',
  '加签': 'Add signer',
  '撤回审批': 'Withdraw',
  '管理员终审': 'Admin final review',
  '处理中': 'In progress',
  '已通过': 'Approved',
  '已驳回': 'Rejected',
  '已撤回': 'Withdrawn',
  '审批中': 'Pending',
  '我发起': 'My requests',
  '待我审批': 'To approve',
  '已处理': 'Processed',
  '我的好友': 'My friends',
  '好友申请': 'Friend requests',
  '组织通讯录': 'Directory',
  '搜索姓名、职位或工号': 'Search name, position or ID',
  '语音': 'Voice',
  '邮件': 'Email',
  '加好友': 'Add friend',
  '申请好友': 'Add friend',
  '删除好友': 'Remove friend',
  '处理好友申请': 'Handle request',
  '开始': 'Start',
  '结束': 'End',
  '已完成': 'Completed',
  '待处理': 'Pending',
  '今日概览': 'Today overview',
  '通知': 'Notifications',
  '资料': 'Profile',
  '测试': 'Test',
  '预览': 'Preview',
  '确认删除': 'Delete',
  '确认退出': 'Leave',
  '确认退出登录': 'Sign out',
  '登录': 'Sign in',
  '登录平台': 'Sign in',
  '密码登录': 'Password',
  '验证码登录': 'SMS code',
  '用户名': 'Username',
  '密码': 'Password',
  '手机号': 'Phone number',
  '验证码': 'Verification code',
  '获取验证码': 'Get code',
  '记住我': 'Remember me',
  '搜索消息、联系人、公文、公告、文件…': 'Search messages, contacts, documents, announcements, files…'
};

const dict: Record<string, string> = { ...(baseDict as Record<string, string>), ...supplement };
const reverse: Record<string, string> = {};
for (const [zh, en] of Object.entries(dict)) {
  if (en && !(en in reverse)) reverse[en] = zh;
}

function translateValue(value: string, lang: Lang): string {
  const match = /^(\s*)([\s\S]*?)(\s*)$/.exec(value || '');
  if (!match) return value;
  const [, prefix, core, suffix] = match;
  if (!core) return value;
  if (lang === 'en') {
    const hit = dict[core] ?? dict[core.replace(/[：:]$/, '')];
    if (!hit) return value;
    return `${prefix}${hit}${suffix}`;
  }
  const hit = reverse[core] ?? reverse[core.replace(/[：:]$/, '')];
  if (!hit) return value;
  return `${prefix}${hit}${suffix}`;
}

const ATTRS = ['placeholder', 'title', 'aria-label', 'alt'];
const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'CODE', 'PRE', 'TEXTAREA', 'NOSCRIPT']);

function shouldSkip(element: Element | null): boolean {
  if (!element) return false;
  if (SKIP_TAGS.has(element.tagName)) return true;
  return Boolean(element.closest('.no-i18n, pre, code'));
}

function translateAttributes(element: Element, lang: Lang) {
  for (const attr of ATTRS) {
    const value = element.getAttribute(attr);
    if (!value) continue;
    const next = translateValue(value, lang);
    if (next !== value) element.setAttribute(attr, next);
  }
}

function translateNode(node: Node, lang: Lang) {
  if (node.nodeType === Node.TEXT_NODE) {
    const parent = node.parentElement;
    if (shouldSkip(parent)) return;
    const value = node.nodeValue || '';
    if (!value.trim()) return;
    const next = translateValue(value, lang);
    if (next !== value) node.nodeValue = next;
    return;
  }
  if (node.nodeType !== Node.ELEMENT_NODE) return;
  const element = node as Element;
  if (shouldSkip(element)) return;
  translateAttributes(element, lang);
  element.childNodes.forEach((child) => translateNode(child, lang));
}

let observer: MutationObserver | null = null;
let activeLang: Lang = 'zh';
let applying = false;

function runTranslate(lang: Lang, root: Node = document.body) {
  if (!root || applying) return;
  applying = true;
  try {
    translateNode(root, lang);
  } finally {
    applying = false;
  }
}

function startObserver() {
  if (observer) return;
  observer = new MutationObserver((mutations) => {
    if (applying) return;
    applying = true;
    try {
      for (const mutation of mutations) {
        if (mutation.type === 'characterData') {
          translateNode(mutation.target, activeLang);
        } else if (mutation.type === 'attributes') {
          translateAttributes(mutation.target as Element, activeLang);
        } else {
          mutation.addedNodes.forEach((node) => translateNode(node, activeLang));
        }
      }
    } finally {
      applying = false;
    }
  });
  observer.observe(document.body, {
    childList: true,
    subtree: true,
    characterData: true,
    attributes: true,
    attributeFilter: ATTRS
  });
}

function stopObserver() {
  observer?.disconnect();
  observer = null;
}

/** 应用界面语言：英文时启动 DOM 翻译观察器，中文时反向还原。 */
export function applyLanguage(lang: Lang) {
  activeLang = lang;
  document.documentElement.lang = lang === 'en' ? 'en' : 'zh-CN';
  if (lang === 'en') {
    runTranslate('en');
    startObserver();
  } else {
    stopObserver();
    runTranslate('zh');
  }
}

export function t(zh: string, lang: Lang = activeLang): string {
  return translateValue(zh, lang);
}
