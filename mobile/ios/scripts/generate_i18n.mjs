import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const dataDir = path.join(root, 'scripts/i18n-data');
const sourcePath = process.argv[2] || path.join(dataDir, 'strings-input.json');
const progressPath = process.argv[3] || path.join(dataDir, 'translations-progress.json');
const outputPath = process.argv[4] || path.join(root, 'WEPO/Core/I18n/I18nDictionary.swift');
const input = JSON.parse(fs.readFileSync(sourcePath, 'utf8'));
const progress = JSON.parse(fs.readFileSync(progressPath, 'utf8'));

function protect(source) {
  const tokens = [];
  let out = '';
  for (let i = 0; i < source.length;) {
    if (source[i] === '$' && source[i + 1] === '{') {
      let depth = 1, j = i + 2, quote = null;
      while (j < source.length && depth > 0) {
        const ch = source[j];
        if (quote) {
          if (ch === '\\') { j += 2; continue; }
          if (ch === quote) quote = null;
          j++; continue;
        }
        if (ch === '"' || ch === "'") { quote = ch; j++; continue; }
        if (ch === '{') depth++;
        else if (ch === '}') depth--;
        j++;
      }
      const index = tokens.length;
      tokens.push(source.slice(i, j));
      out += `{{${index}}}`;
      i = j;
    } else if (source[i] === '$' && /[A-Za-z_]/.test(source[i + 1] || '')) {
      const match = /^\$[A-Za-z_][A-Za-z0-9_]*/.exec(source.slice(i));
      tokens.push(match[0]);
      out += `{{${tokens.length - 1}}}`;
      i += match[0].length;
    } else { out += source[i]; i++; }
  }
  return out;
}

function normalize(source) {
  const lines = source.split('\n');
  if (lines[0]?.trim() === '') lines.shift();
  if (lines.at(-1)?.trim() === '') lines.pop();
  const indents = lines.filter((line) => line.trim()).map((line) => /^[ \t]*/.exec(line)[0].length);
  const min = indents.length ? Math.min(...indents) : 0;
  return lines.map((line) => line.slice(Math.min(min, line.length))).join('\n');
}

function swiftLiteral(value) {
  return '"' + value.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\n').replace(/\r/g, '') + '"';
}

const entries = new Map();
for (const item of input) {
  const english = progress[item.id];
  if (!english) continue;
  for (const source of [item.source, normalize(item.source)]) {
    const zh = protect(source);
    if (/[\u3400-\u9fff]/.test(zh) && !entries.has(zh)) entries.set(zh, english.trim());
  }
}
const manual = {
  '选择语言': 'Select language', '继续': 'Continue', '语言': 'Language',
  '翻译消息': 'Translate message', '重新翻译': 'Translate again', '收起译文': 'Hide translation',
  'AI 翻译中…': 'AI translating…', 'AI 译文': 'AI translation',
  '消息': 'Messages', '通讯录': 'Contacts', '工作台': 'Workbench', '视频': 'Video', '云盘': 'Drive', '我的': 'Me',
  '登录': 'Sign in', '退出登录': 'Sign out', '设置': 'Settings', '搜索': 'Search', '发送': 'Send', '取消': 'Cancel',
  '确认': 'Confirm', '删除': 'Delete', '保存': 'Save', '编辑': 'Edit', '完成': 'Done', '返回': 'Back',
  '暂无数据': 'No data', '加载中': 'Loading…', '重试': 'Retry', '复制': 'Copy', '回复': 'Reply', '收藏': 'Favorite',
  '注册账号': 'Create account', '返回登录': 'Back to sign in',
  '有注册链接？使用邀请码注册': 'Have an invite link? Register',
  '粘贴注册链接或邀请码': 'Paste invitation link or code',
  '注册链接由管理员生成，包含有效期和使用次数限制。': 'Invitation links are created by admins and have expiry and usage limits.',

  '新的朋友': 'New friends', '添加朋友': 'Add friends', '好友': 'Friends', '暂无好友申请': 'No friend requests',
  '还没有好友，去「添加朋友」搜索同事吧': 'No friends yet. Search colleagues in Add friends.',
  '手机号、用户名或姓名（至少 2 位）': 'Phone, username or name (at least 2 characters)',
  '请输入至少 2 位': 'Enter at least 2 characters', '没有找到匹配的成员': 'No matching members',
  '搜索结果': 'Search results', '已是好友': 'Already friends', '已申请': 'Requested',
  '待处理': 'Pending', '已通过': 'Accepted', '已拒绝': 'Rejected', '已撤回': 'Withdrawn',
  '组织架构': 'Organization', '搜索成员': 'Search members', '搜索部门成员': 'Search department members',
  '未分配部门': 'Unassigned', '群主': 'Owner', '管理员': 'Admin', '成员': 'Members',
  '群资料': 'Group info', '群名称': 'Group name', '修改群名称': 'Rename group', '群公告': 'Group announcement',
  '编辑群公告': 'Edit announcement', '添加成员': 'Add members', '移出': 'Remove',
  '清空聊天记录': 'Clear chat history', '解散群聊': 'Dissolve group', '退出群聊': 'Leave group',
  '删除会话': 'Delete conversation', '会话信息': 'Conversation info', '会话设置': 'Conversation settings',
  '置顶会话': 'Pin conversation', '消息免打扰': 'Mute notifications', '发送 DING 强提醒': 'Send DING alert',
  '发送 DING': 'Send DING', '提醒内容（最多 200 字）': 'Alert message (up to 200 characters)',
  'DING 会向会话成员发送强提醒': 'DING sends a strong alert to all members',
  '提醒': 'Alerts', '管理': 'Manage', '删除好友': 'Remove friend', '加为好友': 'Add friend',
  '编辑资料': 'Edit profile', '发消息': 'Message', '音视频': 'Call', '语音通话': 'Voice call',
  '视频通话': 'Video call', '发起通话': 'Start call', '查看朋友圈': 'View Moments',
  '成员资料': 'Profile', '手机号': 'Phone', '邮箱': 'Email', '部门': 'Department', '未公开': 'Not shared',
  '加载更早消息': 'Load earlier messages', '已读': 'Read', '未读': 'Unread', '转发': 'Forward',
  '转发到': 'Forward to', '取消收藏': 'Unfavorite', '打开附件': 'Open attachment', '复制内容': 'Copy',
  '撤回': 'Recall', '消息已撤回': 'Message recalled', '输入消息': 'Type a message', '录音': 'Recording',
  '上传中': 'Uploading', '端到端加密': 'End-to-end encryption',
  '端到端加密 · 仅收发双方可读': 'End-to-end encrypted · only participants can read',
  '端到端加密未就绪': 'End-to-end encryption not ready',
  '群密钥端到端加密': 'Group key end-to-end encryption',
  '首条消息将创建群密钥': 'The first message will create a group key',
  '🔒 加密消息': '🔒 Encrypted message', '提醒谁看': 'Mention', '所有人': 'Everyone',
  '选择成员': 'Select members', '我的收藏': 'My favorites', '暂无收藏': 'No favorites yet',
  '长按消息即可收藏，方便稍后查看': 'Long-press a message to favorite it',
  '通知中心': 'Notifications', '暂无通知': 'No notifications',
  '消息、审批、DING 与公告提醒会出现在这里': 'Messages, approvals, DING and announcements will appear here',
  '全部已读': 'Mark all read', '语音': 'Voice', '搜索云盘文件': 'Search drive',
  '这里还没有文件': 'No files here', '点击右上角新建文件夹或上传文件': 'Tap + to create a folder or upload files',
  '没有找到文件': 'No files found', '换个关键词试试': 'Try another keyword', '新建文件夹': 'New folder',
  '上传图片/视频': 'Upload photos/videos', '上传文件': 'Upload file', '文件夹名称': 'Folder name',
  '可见范围': 'Visibility', '企业可见': 'Company', '仅自己': 'Only me', '仅自己可见': 'Only me',
  '创建': 'Create', '名称': 'Name', '重命名': 'Rename', '预览/下载': 'Preview/Download',
  '分享': 'Share', '上传完成': 'Upload complete', '文件夹已创建': 'Folder created',
  '无法读取所选文件': 'Cannot read the selected file',
  '账号与安全': 'Account & security', '修改登录密码': 'Change password', '管理登录设备': 'Manage devices',
  '更换手机号': 'Change phone number', '当前密码': 'Current password',
  '请输入当前密码': 'Enter current password', '新密码': 'New password', '至少 8 位': 'At least 8 characters',
  '再次输入新密码': 'Confirm new password', '确认修改': 'Update password', '提交中…': 'Submitting…',
  '密码已修改，其他设备已下线': 'Password updated. Other devices signed out.',
  '修改密码': 'Change password', '登录设备': 'Login devices', '当前设备': 'Current device',
  '登录时间': 'Signed in', '设备已下线': 'Device signed out', '新手机号': 'New phone number',
  '11 位手机号': '11-digit phone number', '短信验证码': 'SMS code', '发送验证码': 'Send code',
  '确认更换': 'Change number', '保存中…': 'Saving…', '手机号已更新': 'Phone number updated',
  '基本信息': 'Basic info', '姓名': 'Name', '职位': 'Title', '资料已更新': 'Profile updated',
  '姓名、职位与邮箱会展示在通讯录和成员资料中。': 'Your name, title and email are shown in contacts and profiles.',
  '更换后请使用新手机号登录。': 'Use the new number to sign in afterwards.',
  '确认操作': 'Confirm action', '发起会话': 'New chat',
  '单聊': 'Direct', '群聊': 'Group', '搜索会话': 'Search chats', '创建中…': 'Creating…',
  '退出后将不再接收该群消息。': 'You will stop receiving messages after leaving.',
  '将清空你本地的聊天记录，其他成员不受影响。': 'This clears your local chat history only.',
  '解散后所有成员都将无法继续访问该群，且不可恢复。': 'All members lose access and this cannot be undone.',
  '刚刚': 'Just now', '昨天': 'Yesterday', '今天': 'Today',
  '全部成员': 'All members', '全部': 'All', '未读': 'Unread', '群聊': 'Groups',
  '正常': 'Normal', '迟到': 'Late', '早退': 'Early leave', '缺勤': 'Absent', '外勤': 'Field',
  '未打卡': 'Not clocked in', '待审批': 'Pending approval', '已驳回': 'Rejected', '草稿': 'Draft',
  '等待中': 'Waiting', '办理中': 'In progress', '已完成': 'Completed', '拟稿': 'Drafting',
  '流转中': 'In circulation', '已归档': 'Archived', '已退回': 'Returned', '已跳过': 'Skipped',
  '暂无消息': 'No messages', '删除后该会话将从你的列表中移除。': 'The conversation will be removed from your list.',
  '搜索姓名、会话、公告、审批或文件': 'Search people, chats, announcements, approvals or files',
  '搜索成员、会话、公告、审批、公文、云盘与聊天记录': 'Search people, chats, announcements, approvals, documents, drive and messages',
  '没有找到结果': 'No results',
  '{{0}} 分钟前': '{{0}} min ago', '{{0}} 小时前': '{{0}} h ago', '{{0}} 天前': '{{0}} days ago',
  '昨天 {{0}}': 'Yesterday {{0}}', '今天 {{0}}': 'Today {{0}}',
  '成员 · {{0}}': 'Members · {{0}}', '好友 · {{0}}': 'Friends · {{0}}',
  '组织架构 · {{0}} 个部门': 'Organization · {{0}} departments',
  '搜索结果 · {{0}}': 'Results · {{0}}', '公告 · {{0}}': 'Announcements · {{0}}',
  '审批 · {{0}}': 'Approvals · {{0}}', '公文 · {{0}}': 'Documents · {{0}}',
  '聊天记录 · {{0}}': 'Chat history · {{0}}', '云盘 · {{0}}': 'Drive · {{0}}',
  '添加（{{0}}）': 'Add ({{0}})', '上传中 {{0}}%': 'Uploading {{0}}%',
  '录音 {{0}}s': 'Recording {{0}}s', '已读 {{0}} 人': 'Read by {{0}}',
  '向 {{0}} 发送好友申请': 'Send a friend request to {{0}}',
  '回复 {{0}}：{{1}}': 'Reply to {{0}}: {{1}}',
  '剩余可用次数 {{0}}': 'Remaining uses: {{0}}',
  '存储 {{0}} / {{1}} GiB': 'Storage {{0}} / {{1}} GiB',
  '新上限不能低于现有用量 {{0}} GiB。': 'The new quota cannot be below current usage ({{0}} GiB).',
  '{{0}}/{{1}} 人': '{{0}}/{{1}} people',
  '{{0}} 人': '{{0}} people',
  '{{0}} 名成员': '{{0}} members',
  '有效至 {{0}}': 'Valid until {{0}}',
  '负责人 {{0}} · {{1}} 名成员': 'Owner {{0}} · {{1}} members',
  '固定期限 · 3 年 · 入职 {{0}}': 'Fixed term · 3 years · Joined {{0}}',
  '全部收藏 · {{0}}': 'All favorites · {{0}}',
  '{{0}} 分钟': '{{0}} min',
  '「{{0}}」需要密码；密码由主持人提供。': '“{{0}}” requires a password provided by the host.',
  '已选择 {{0}} 张': '{{0}} selected',
  '登录时间 {{0}}': 'Signed in {{0}}',
  '冻结时间：{{0}}': 'Frozen at: {{0}}',
  '{{0}} 次播放': '{{0}} views',
  '当前 iOS 版本 {{0}}。此接口只发布 Android APK 清单，不代表 iOS 版本已发布，也不会提交 App Store。': 'Current iOS version {{0}}. This endpoint publishes only the Android APK manifest; it does not publish or submit an iOS build to the App Store.',
  '上传中 {{0}}%': 'Uploading {{0}}%',
  '截止 {{0}} · {{1}}': 'Due {{0}} · {{1}}',
  '上班 {{0}} · 下班 {{1}}': 'Clock in {{0}} · Clock out {{1}}',
  'IP {{0}}': 'IP {{0}}'
};
for (const [zh, en] of Object.entries(manual)) if (!entries.has(zh)) entries.set(zh, en);

// 新增原生模块的增量翻译（由 scripts/translate_missing.mjs 生成）。
const extraPath = path.join(dataDir, 'i18n-extra.json');
if (fs.existsSync(extraPath)) {
  const extra = JSON.parse(fs.readFileSync(extraPath, 'utf8'));
  for (const [zh, en] of Object.entries(extra)) {
    if (typeof en === 'string' && en.trim() && !entries.has(zh)) entries.set(zh, en.trim());
  }
}

const staticEntries = [...entries].filter(([zh]) => !/\{\{\d+\}\}/.test(zh));
const dynamicEntries = [...entries].filter(([zh]) => /\{\{\d+\}\}/.test(zh));
let swift = `import Foundation\n\nenum I18nDictionary {\n    static let ` + 'staticTranslations: [String: String] = [\n';
for (const [zh, en] of staticEntries) swift += `        ${swiftLiteral(zh)}: ${swiftLiteral(en)},\n`;
swift += '    ]\n\n    static let dynamicTranslations: [(String, String)] = [\n';
for (const [zh, en] of dynamicEntries) swift += `        (${swiftLiteral(zh)}, ${swiftLiteral(en)}),\n`;
swift += `    ]

    static func translate(_ source: String) -> String {
        if let exact = staticTranslations[source] { return exact }
        if source.count > 500 { return source }
        for (zh, en) in dynamicTranslations {
            if let result = TemplateTranslator.translate(source, chinese: zh, english: en) { return result }
        }
        return source
    }
}

enum TemplateTranslator {
    static func translate(_ source: String, chinese: String, english: String) -> String? {
        var literals: [String] = []
        var cursor = chinese.startIndex
        while let range = chinese.range(of: #"\\{\\{\\d+\\}\\}"#, options: .regularExpression, range: cursor..<chinese.endIndex) {
            literals.append(String(chinese[cursor..<range.lowerBound]))
            cursor = range.upperBound
        }
        literals.append(String(chinese[cursor...]))
        guard literals.count > 1 else { return nil }
        var values: [String] = []
        var position = source.startIndex
        for (index, literal) in literals.enumerated() {
            if !literal.isEmpty {
                guard let range = source.range(of: literal, range: position..<source.endIndex), range.lowerBound == position else { return nil }
                position = range.upperBound
            }
            if index < literals.count - 1 {
                let next = literals[index + 1]
                if next.isEmpty { values.append(String(source[position...])); position = source.endIndex }
                else {
                    guard let boundary = source.range(of: next, range: position..<source.endIndex) else { return nil }
                    values.append(String(source[position..<boundary.lowerBound]))
                    position = boundary.lowerBound
                }
            }
        }
        if position != source.endIndex { return nil }
        var output = english
        for (index, value) in values.enumerated() {
            output = output.replacingOccurrences(of: "{{\\(index)}}", with: I18nDictionary.translate(value))
        }
        return output
    }
}
`;
fs.mkdirSync(path.dirname(outputPath), { recursive: true });
fs.writeFileSync(outputPath, swift);

// 生成 en.lproj/Localizable.strings，让 SwiftUI 的 Text("中文") 也能按运行时 locale 切换。
function placeholders(value) {
  return [...value.matchAll(/\{\{(\d+)\}\}/g)].map((match) => Number(match[1]));
}
function samePlaceholders(chinese, english) {
  const left = [...new Set(placeholders(chinese))].sort((a, b) => a - b);
  const right = [...new Set(placeholders(english))].sort((a, b) => a - b);
  return left.length === right.length && left.every((value, index) => value === right[index]);
}
function combinations(specs, count) {
  let result = [[]];
  for (let index = 0; index < count; index += 1) {
    const next = [];
    for (const prefix of result) for (const spec of specs) next.push([...prefix, spec]);
    result = next;
  }
  return result;
}
function stringsLiteral(value) {
  return '"' + value.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\n').replace(/\r/g, '') + '"';
}

const stringsTable = new Map();
for (const [zh, en] of staticEntries) stringsTable.set(zh, en);
const formatSpecs = ['%lld', '%@', '%lf'];
for (const [zh, en] of dynamicEntries) {
  if (!samePlaceholders(zh, en)) continue;
  // 含字面量 % 的格式串在 String(format:) 下需要额外转义，跳过以避免运行时格式错误。
  if (zh.includes('%') || en.includes('%')) continue;
  const indexes = placeholders(zh);
  if (!indexes.length) continue;
  const maxIndex = Math.max(...indexes);
  if (maxIndex > 2) continue;
  for (const combo of combinations(formatSpecs, maxIndex + 1)) {
    let key = zh;
    let value = en;
    for (let index = 0; index <= maxIndex; index += 1) {
      key = key.split(`{{${index}}}`).join(combo[index]);
      value = value.split(`{{${index}}}`).join(combo[index]);
    }
    if (!stringsTable.has(key)) stringsTable.set(key, value);
  }
}
const resourcesPath = path.join(path.dirname(outputPath), '..', '..', 'Resources');
const stringsPath = path.join(resourcesPath, 'en.lproj', 'Localizable.strings');
fs.mkdirSync(path.dirname(stringsPath), { recursive: true });
let stringsFile = '/* Generated by scripts/generate_i18n.mjs. Do not edit manually. */\n\n';
for (const [zh, en] of stringsTable) stringsFile += `${stringsLiteral(zh)} = ${stringsLiteral(en)};\n`;
fs.writeFileSync(stringsPath, stringsFile, 'utf8');

// 中文使用恒等映射，确保系统语言为英文时中文模式也不会误加载 en.lproj。
const chinesePath = path.join(resourcesPath, 'zh-Hans.lproj', 'Localizable.strings');
fs.mkdirSync(path.dirname(chinesePath), { recursive: true });
let chineseFile = '/* Generated by scripts/generate_i18n.mjs. Do not edit manually. */\n\n';
for (const [zh] of stringsTable) chineseFile += `${stringsLiteral(zh)} = ${stringsLiteral(zh)};\n`;
fs.writeFileSync(chinesePath, chineseFile, 'utf8');

console.log(`SWIFT_I18N_STATIC=${staticEntries.length} DYNAMIC=${dynamicEntries.length} LOCALIZABLE_STRINGS=${stringsTable.size}`);
