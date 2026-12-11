import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { WebSocket } from 'ws';
import zlib from 'node:zlib';
import { createHash } from 'node:crypto';
import { deepStrictEqual } from 'node:assert';

const root = path.resolve(import.meta.dirname, '..');
const dataDir = path.join(root, '.test-data');
const base = 'http://127.0.0.1:8790';

fs.rmSync(dataDir, { recursive: true, force: true });
fs.mkdirSync(dataDir, { recursive: true });

const child = spawn(process.execPath, ['server/index.js'], {
  cwd: root,
  env: {
    ...process.env,
    PORT: '8790',
    HTTPS_PORT: '8791',
    WEPO_DATA_DIR: dataDir,
    WEPO_UPLOAD_DIR: path.join(dataDir, 'uploads'),
    WEPO_SEED: 'demo',
    WEPO_TEST_DISK_BYTES: String(3 * 1024 ** 3),
    NODE_ENV: 'test'
  },
  stdio: ['ignore', 'pipe', 'pipe']
});
child.stdout.on('data', () => {});
child.stderr.on('data', (chunk) => process.stderr.write(chunk));

const results = [];
let failed = 0;

async function check(name, fn) {
  try {
    await fn();
    results.push({ name, ok: true });
    console.log(`PASS  ${name}`);
  } catch (error) {
    failed += 1;
    results.push({ name, ok: false, error: error.message });
    console.log(`FAIL  ${name}  ->  ${error.message}`);
  }
}

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

async function req(endpoint, { method = 'GET', token, body, rawBody, headers: extraHeaders = {} } = {}) {
  const headers = { ...extraHeaders };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(base + endpoint, {
    method,
    headers,
    body: rawBody !== undefined ? rawBody : body === undefined ? undefined : JSON.stringify(body)
  });
  const text = await response.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  return { status: response.status, data, headers: response.headers };
}

async function login(username, password = 'wepo2026') {
  const response = await req('/api/login', { method: 'POST', body: { username, password } });
  return response;
}

function signaturePng({ ink = true } = {}) {
  const width = 64;
  const height = 32;
  const row = Buffer.alloc(1 + width * 4);
  row[0] = 0;
  for (let x = 0; x < width; x += 1) {
    const offset = 1 + x * 4;
    row[offset] = ink && x > 10 && x < 50 ? 10 : 255;
    row[offset + 1] = ink && x > 10 && x < 50 ? 10 : 255;
    row[offset + 2] = ink && x > 10 && x < 50 ? 10 : 255;
    row[offset + 3] = 255;
  }
  const raw = Buffer.concat(Array.from({ length: height }, () => row));
  const chunk = (type, data) => {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(data.length);
    const body = Buffer.concat([Buffer.from(type), data]);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(zlib.crc32(body) >>> 0);
    return Buffer.concat([length, body, crc]);
  };
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  return 'data:image/png;base64,' + Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0))
  ]).toString('base64');
}

async function waitForServer() {
  for (let i = 0; i < 80; i += 1) {
    try {
      const response = await fetch(base + '/api/health');
      if (response.ok) return;
    } catch {
      /* retry */
    }
    await new Promise((resolve) => setTimeout(resolve, 120));
  }
  throw new Error('服务未在预期时间内启动');
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function openTestWs(token) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(`ws://127.0.0.1:8790/ws?token=${encodeURIComponent(token)}`);
    const timer = setTimeout(() => {
      ws.terminate();
      reject(new Error('WebSocket 连接超时'));
    }, 3000);
    ws.once('open', () => {
      clearTimeout(timer);
      ws.off('error', onError);
      resolve(ws);
    });
    function onError(error) {
      clearTimeout(timer);
      reject(error);
    }
    ws.once('error', onError);
  });
}

function nextWsEvent(ws, predicate, timeoutMs = 2500) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      ws.off('message', onMessage);
      reject(new Error('等待 WebSocket 事件超时'));
    }, timeoutMs);
    function onMessage(raw) {
      let event;
      try {
        event = JSON.parse(raw.toString());
      } catch {
        return;
      }
      if (!predicate(event)) return;
      clearTimeout(timer);
      ws.off('message', onMessage);
      resolve(event);
    }
    ws.on('message', onMessage);
  });
}

try {
  await waitForServer();

  let adminToken = '';
  let adminId = '';
  let employeeToken = '';
  let c2Id = 'c2';
  let uploadedFileId = '';
  const clientId = 'itest-' + Date.now();

  await check('健康检查返回 ok', async () => {
    const response = await req('/api/health');
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.ok === true, 'ok!=true');
  });

  await check('安全响应头存在 CSP 与 nosniff', async () => {
    const response = await req('/');
    assert(String(response.headers.get('content-security-policy')).includes("default-src 'self'"), '缺少 CSP');
    assert(response.headers.get('x-content-type-options') === 'nosniff', '缺少 nosniff');
  });

  await check('未登录访问 bootstrap 返回 401', async () => {
    const response = await req('/api/bootstrap');
    assert(response.status === 401, `status=${response.status}`);
  });

  await check('错误密码返回 401', async () => {
    const response = await login('linzhiyuan', 'wrong-password');
    assert(response.status === 401, `status=${response.status}`);
  });

  await check('管理员登录成功且不返回密码哈希', async () => {
    const response = await login('linzhiyuan');
    assert(response.status === 200, `status=${response.status} ${JSON.stringify(response.data)}`);
    assert(response.data.token, '缺少 token');
    assert(!('passwordHash' in response.data.user), '泄露 passwordHash');
    assert(response.data.user.name === '林知远', '用户名不匹配');
    adminToken = response.data.token;
    adminId = response.data.user.id;
  });

  await check('bootstrap 返回分页消息、未读计数与脱敏手机号', async () => {
    const response = await req('/api/bootstrap', { token: adminToken });
    assert(response.status === 200, `status=${response.status}`);
    assert(Array.isArray(response.data.conversations), '缺少会话');
    assert(typeof response.data.unreadCounts === 'object', '缺少 unreadCounts');
    assert(response.data.messages.length <= 60 * Math.max(1, response.data.conversations.length), '消息未分页');
    const employee = await login('chenyiming');
    const employeeView = await req('/api/bootstrap', { token: employee.data.token });
    const other = employeeView.data.users.find((u) => u.id === 'u1');
    assert(other.phone.includes('*'), '他人手机号未脱敏');
    assert(/^\d{11}$/.test(employeeView.data.me.phone), '本人手机号不应脱敏');
  });

  await check('发送消息与 clientId 幂等去重', async () => {
    const first = await req(`/api/conversations/${c2Id}/messages`, {
      method: 'POST',
      token: adminToken,
      body: { type: 'text', content: '集成测试消息', clientId }
    });
    assert(first.status === 200, `status=${first.status} ${JSON.stringify(first.data)}`);
    const second = await req(`/api/conversations/${c2Id}/messages`, {
      method: 'POST',
      token: adminToken,
      body: { type: 'text', content: '集成测试消息', clientId }
    });
    assert(second.data.message.id === first.data.message.id, '幂等去重失败');
  });

  await check('消息分页 limit 与 hasMore 生效', async () => {
    const response = await req(`/api/conversations/${c2Id}/messages?limit=2`, { token: adminToken });
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.messages.length === 2, `length=${response.data.messages.length}`);
    assert(response.data.hasMore === true, 'hasMore 应为 true');
  });

  await check('撤回自己的消息', async () => {
    const list = await req(`/api/conversations/${c2Id}/messages?limit=5`, { token: adminToken });
    const mine = list.data.messages.filter((m) => m.senderId === adminId).pop();
    assert(mine, '找不到自己的消息');
    const response = await req(`/api/messages/${mine.id}/recall`, { method: 'POST', token: adminToken });
    assert(response.status === 200, `status=${response.status}`);
    const after = await req(`/api/conversations/${c2Id}/messages?limit=5`, { token: adminToken });
    const recalled = after.data.messages.find((m) => m.id === mine.id);
    assert(recalled.recalled === true, '撤回状态未生效');
  });

  await check('置顶与免打扰切换', async () => {
    const pin = await req(`/api/conversations/${c2Id}/pin`, { method: 'POST', token: adminToken });
    assert(pin.status === 200 && typeof pin.data.pinned === 'boolean', '置顶失败');
    const mute = await req(`/api/conversations/${c2Id}/mute`, { method: 'POST', token: adminToken });
    assert(mute.status === 200 && typeof mute.data.muted === 'boolean', '免打扰失败');
  });

  await check('全员群允许普通成员发言，组织群不可手工管理', async () => {
    const loginResponse = await login('chenyiming');
    assert(loginResponse.status === 200, '员工登录失败');
    employeeToken = loginResponse.data.token;
    const response = await req('/api/conversations/c1/messages', {
      method: 'POST',
      token: employeeToken,
      body: { type: 'text', content: `普通成员发言测试-${Date.now()}` }
    });
    assert(response.status === 200, `status=${response.status} ${JSON.stringify(response.data)}`);

    const boot = await req('/api/bootstrap', { token: employeeToken });
    const deptConv = boot.data.conversations.find((conv) => conv.departmentId === 'd4');
    assert(deptConv, '员工看不到本部门群');
    assert(deptConv.memberIds.includes('u4'), '部门群缺少当前成员');

    const leave = await req(`/api/conversations/${deptConv.id}/leave`, { method: 'POST', token: employeeToken });
    assert(leave.status === 400, `退出部门群 status=${leave.status}`);
    const add = await req(`/api/conversations/${deptConv.id}/members`, {
      method: 'POST', token: adminToken, body: { memberIds: ['u6'] }
    });
    assert(add.status === 400, `手工添加部门成员 status=${add.status}`);
    const patch = await req(`/api/conversations/${deptConv.id}`, {
      method: 'PATCH', token: adminToken, body: { name: '不应允许修改' }
    });
    assert(patch.status === 400, `修改部门群资料 status=${patch.status}`);
    const remove = await req(`/api/conversations/${deptConv.id}/members/u5`, {
      method: 'DELETE', token: adminToken
    });
    assert(remove.status === 400, `移出部门成员 status=${remove.status}`);
    const dissolve = await req(`/api/conversations/${deptConv.id}`, {
      method: 'DELETE', token: adminToken
    });
    assert(dissolve.status === 400, `解散部门群 status=${dissolve.status}`);
  });

  await check('部门群随调岗即时同步并回收旧部门权限', async () => {
    const original = await req('/api/bootstrap', { token: adminToken });
    const user = original.data.users.find((item) => item.id === 'u4');
    assert(user?.deptId === 'd4', '调岗测试初始部门应为 d4');
    try {
      const moved = await req('/api/admin/users/u4', {
        method: 'PATCH', token: adminToken, body: { deptId: 'd3' }
      });
      assert(moved.status === 200, `调岗失败 status=${moved.status}`);
      const oldForbidden = await req('/api/conversations/c-dept-d4/messages?limit=5', { token: employeeToken });
      assert(oldForbidden.status === 403, `调岗后仍可访问原部门群 status=${oldForbidden.status}`);
      const nextBoot = await req('/api/bootstrap', { token: employeeToken });
      assert(!nextBoot.data.conversations.some((conv) => conv.departmentId === 'd4'), '调岗后仍显示原部门群');
      const nextDept = nextBoot.data.conversations.find((conv) => conv.departmentId === 'd3');
      assert(nextDept?.memberIds.includes('u4'), '新部门群未包含调岗成员');
      const speak = await req(`/api/conversations/${nextDept.id}/messages`, {
        method: 'POST', token: employeeToken, body: { type: 'text', content: '调岗后在新部门群发言' }
      });
      assert(speak.status === 200, `新部门群发言失败 status=${speak.status}`);
    } finally {
      await req('/api/admin/users/u4', {
        method: 'PATCH', token: adminToken, body: { deptId: original.data.users.find((item) => item.id === 'u4').deptId }
      });
    }
    const restored = await req('/api/bootstrap', { token: employeeToken });
    assert(restored.data.conversations.some((conv) => conv.departmentId === 'd4'), '恢复部门后群未恢复');
  });

  await check('AI 消息翻译校验目标语言、原文与访问权限', async () => {
    const invalid = await req('/api/translate', {
      method: 'POST', token: employeeToken, body: { text: '你好', target: 'fr' }
    });
    assert(invalid.status === 400, `非法目标语言 status=${invalid.status}`);
    const empty = await req('/api/translate', {
      method: 'POST', token: employeeToken, body: { text: '   ', target: 'en' }
    });
    assert(empty.status === 400, `空文本 status=${empty.status}`);
    const forbidden = await req('/api/translate', {
      method: 'POST', token: employeeToken,
      body: { messageId: 'not-exist-message', target: 'en' }
    });
    assert(forbidden.status === 404, `不存在消息 status=${forbidden.status}`);
  });

  await check('普通员工不能查看机密公文', async () => {
    const response = await req('/api/bootstrap', { token: employeeToken });
    const hasSecret = response.data.documents.some((d) => d.id === 'doc3');
    assert(!hasSecret, '员工看到了秘密公文');
  });

  await check('创建单聊会话', async () => {
    await req('/api/friends/requests', { method: 'POST', token: adminToken, body: { to: 'u5', message: '集成测试好友' } });
    const incoming = await req('/api/friends/requests', { token: employeeToken });
    void incoming;
    const u5Login = await login('zhouxu');
    const requests = await req('/api/friends/requests', { token: u5Login.data.token });
    const request = requests.data.requests.find((r) => r.from === 'u1' && r.status === 'pending');
    assert(request, '缺少待处理好友申请');
    const accepted = await req(`/api/friends/requests/${request.id}/accept`, { method: 'POST', token: u5Login.data.token });
    assert(accepted.status === 200, '接受好友失败');
    const response = await req('/api/conversations', {
      method: 'POST',
      token: adminToken,
      body: { type: 'direct', memberIds: ['u5'] }
    });
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.conversation.type === 'direct', '会话类型错误');
  });

  await check('群成员管理仅群主或管理员可用', async () => {
    const created = await req('/api/conversations', {
      method: 'POST',
      token: adminToken,
      body: { type: 'group', name: '集成测试群', memberIds: ['u5'] }
    });
    assert(created.status === 200, `创建群 status=${created.status}`);
    const conv = created.data.conversation;
    assert(conv.memberCount === 2, `初始成员数=${conv.memberCount}`);
    const added = await req(`/api/conversations/${conv.id}/members`, {
      method: 'POST',
      token: adminToken,
      body: { memberIds: ['u6'] }
    });
    assert(added.status === 200 && added.data.conversation.memberCount === 3, '添加成员失败');
    const forbidden = await req(`/api/conversations/${conv.id}/members`, {
      method: 'POST',
      token: employeeToken,
      body: { memberIds: ['u7'] }
    });
    assert([403, 404].includes(forbidden.status), `非群主越权 status=${forbidden.status}`);
  });

  await check('好友申请、接受通知与新单聊权限边界', async () => {
    const outsider = await login('luyu');
    const before = await req('/api/conversations', {
      method: 'POST', token: outsider.data.token, body: { type: 'direct', memberIds: ['u9'] }
    });
    assert(before.status === 403 && before.data.code === 'FRIEND_REQUIRED', `非好友新单聊应拒绝: ${before.status}`);
    const search = await req('/api/friends/search?q=' + encodeURIComponent('许知意'), { token: outsider.data.token });
    assert(search.status === 200 && search.data.users.some((u) => u.id === 'u9'), '姓名搜索失败');
    const phone = search.data.users.find((u) => u.id === 'u9')?.phone;
    assert(phone && phone.includes('****'), '隐私手机号应脱敏');
    const fullPhone = `138${String(10000000 + 9 * 137).slice(-8)}`;
    const target = await login('xuzhiyi');
    const hiddenPhoneSearch = await req('/api/friends/search?q=' + encodeURIComponent(fullPhone), { token: outsider.data.token });
    assert(hiddenPhoneSearch.status === 200 && !hiddenPhoneSearch.data.users.some((u) => u.id === 'u9'), '手机号不可见时不应允许完整号码搜索');
    const maskedSearch = await req('/api/friends/search?q=' + encodeURIComponent('****'), { token: outsider.data.token });
    assert(!maskedSearch.data.users.some((u) => u.id === 'u9'), '脱敏手机号不应进入搜索索引');
    const tailSearch = await req('/api/friends/search?q=' + encodeURIComponent(fullPhone.slice(-4)), { token: outsider.data.token });
    assert(!tailSearch.data.users.some((u) => u.id === 'u9'), '手机号不可见时尾号不应可搜索');
    const allowPhone = await req('/api/me', {
      method: 'PATCH', token: target.data.token, body: { settings: { phoneVisible: true } }
    });
    assert(allowPhone.status === 200, '开启手机号可见性失败');
    const visiblePhoneSearch = await req('/api/friends/search?q=' + encodeURIComponent(fullPhone), { token: outsider.data.token });
    assert(visiblePhoneSearch.data.users.some((u) => u.id === 'u9'), '手机号可见时搜索失败');
    await req('/api/me', { method: 'PATCH', token: target.data.token, body: { settings: { phoneVisible: false } } });
    const longMessage = await req('/api/friends/requests', {
      method: 'POST', token: outsider.data.token, body: { to: 'u9', message: '好'.repeat(201) }
    });
    assert(longMessage.status === 400, '超过 200 字的申请留言应拒绝');
    const requested = await req('/api/friends/requests', {
      method: 'POST', token: outsider.data.token, body: { to: 'u9', message: '测试申请留言' }
    });
    assert(requested.status === 200, `申请失败 ${requested.status}`);
    const requestId = requested.data.request.id;
    const withdraw = await req(`/api/friends/requests/${requestId}/withdraw`, { method: 'POST', token: outsider.data.token });
    assert(withdraw.status === 200, '撤回待处理申请失败');
    const reapplied = await req('/api/friends/requests', {
      method: 'POST', token: outsider.data.token, body: { to: 'u9', message: '重新申请留言' }
    });
    assert(reapplied.status === 200, `撤回后重新申请失败 ${reapplied.status}`);
    const activeRequestId = reapplied.data.request.id;
    const duplicate = await req('/api/friends/requests', {
      method: 'POST', token: outsider.data.token, body: { to: 'u9' }
    });
    assert(duplicate.status === 409, '重复申请应返回 409');
    const wrongAccept = await req(`/api/friends/requests/${activeRequestId}/accept`, { method: 'POST', token: outsider.data.token });
    assert(wrongAccept.status === 404, '申请人不能替对方接受');
    const accepted = await req(`/api/friends/requests/${activeRequestId}/accept`, { method: 'POST', token: target.data.token });
    assert(accepted.status === 200, '接受失败');
    const targetBoot = await req('/api/bootstrap', { token: target.data.token });
    assert(targetBoot.data.notifications.some((n) => n.type === 'friend' && n.title.includes('已通过')), '接受方缺少通过通知');
    const outsiderBoot = await req('/api/bootstrap', { token: outsider.data.token });
    assert(outsiderBoot.data.notifications.some((n) => n.type === 'friend' && n.title.includes('已通过')), '申请人缺少通过通知');
    const created = await req('/api/conversations', {
      method: 'POST', token: outsider.data.token, body: { type: 'direct', memberIds: ['u9'] }
    });
    assert(created.status === 200, '好友接受后仍不能创建单聊');
    const convId = created.data.conversation.id;
    const sent = await req(`/api/conversations/${convId}/messages`, {
      method: 'POST', token: outsider.data.token, body: { type: 'text', content: '好友单聊测试' }
    });
    assert(sent.status === 200, '好友单聊消息发送失败');
    await req(`/api/friends/${'u9'}`, { method: 'DELETE', token: outsider.data.token });
    const deleteAgain = await req('/api/friends/u9', { method: 'DELETE', token: outsider.data.token });
    assert(deleteAgain.status === 200, '重复删除好友应幂等成功');
    const oldSent = await req(`/api/conversations/${convId}/messages`, {
      method: 'POST', token: outsider.data.token, body: { type: 'text', content: '既有会话不受好友删除影响' }
    });
    assert(oldSent.status === 200, '删除好友后既有单聊不应被封锁');
    const newBlocked = await req('/api/conversations', {
      method: 'POST', token: outsider.data.token, body: { type: 'direct', memberIds: ['u10'] }
    });
    assert(newBlocked.status === 403, '其他非好友新单聊未被拦截');

    const rejectTarget = await login('jiangzhao');
    const rejectedRequest = await req('/api/friends/requests', {
      method: 'POST', token: outsider.data.token, body: { to: 'u10', message: '拒绝流程测试' }
    });
    assert(rejectedRequest.status === 200, '拒绝流程申请失败');
    const rejectId = rejectedRequest.data.request.id;
    const wrongReject = await req(`/api/friends/requests/${rejectId}/reject`, { method: 'POST', token: outsider.data.token });
    assert(wrongReject.status === 404, '申请人不能替对方拒绝');
    const rejected = await req(`/api/friends/requests/${rejectId}/reject`, { method: 'POST', token: rejectTarget.data.token });
    assert(rejected.status === 200 && rejected.data.request?.status === 'rejected', `拒绝失败 ${rejected.status}`);
    const rejectedFriendList = await req('/api/friends', { token: outsider.data.token });
    assert(!rejectedFriendList.data.friends.some((u) => u.id === 'u10'), '被拒绝后仍成为好友');
    const afterRejectChat = await req('/api/conversations', {
      method: 'POST', token: outsider.data.token, body: { type: 'direct', memberIds: ['u10'] }
    });
    assert(afterRejectChat.status === 403 && afterRejectChat.data.code === 'FRIEND_REQUIRED', '拒绝后新单聊未受限');
  });

  await check('朋友圈可见范围由服务端强制执行', async () => {
    const created = await req('/api/moments', {
      method: 'POST',
      token: adminToken,
      body: { content: '仅自己可见的集成测试动态', images: [], visibility: '仅自己' }
    });
    assert(created.status === 200, `status=${created.status}`);
    const other = await login('guqinghe');
    const otherFeed = await req('/api/bootstrap', { token: other.data.token });
    assert(!otherFeed.data.moments.some((m) => m.id === created.data.moment.id), '他人看到了仅自己动态');
    const mine = await req('/api/bootstrap', { token: adminToken });
    assert(mine.data.moments.some((m) => m.id === created.data.moment.id), '作者看不到自己的动态');
  });

  await check('审批节点流转与权限校验', async () => {
    const response = await req('/api/approvals/a1/action', {
      method: 'POST',
      token: adminToken,
      body: { action: 'approve', comment: '集成测试同意', stepIndex: 0, revision: 0 }
    });
    assert(response.status === 200, `status=${response.status} ${JSON.stringify(response.data)}`);
    assert(response.data.approval.steps[0].status === 'approved', '首节点未通过');
    const forbidden = await req('/api/approvals/a2/action', {
      method: 'POST',
      token: employeeToken,
      body: { action: 'approve', stepIndex: 0, revision: 0 }
    });
    assert(forbidden.status === 403, `员工越权审批 status=${forbidden.status}`);
  });

  await check('公文流转与审计', async () => {
    const response = await req('/api/documents/doc2/action', {
      method: 'POST',
      token: adminToken,
      body: { action: 'approve', comment: '同意会签' }
    });
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.document.steps.some((s) => s.name === '会签' && s.status === 'done'), '会签节点未完成');
  });

  await check('公告发布、已读与催读', async () => {
    const created = await req('/api/announcements', {
      method: 'POST',
      token: adminToken,
      body: { title: '集成测试公告', content: '自动化测试内容', scope: '全员', category: '公司通知' }
    });
    assert(created.status === 200, `status=${created.status}`);
    const id = created.data.announcement.id;
    const ding = await req(`/api/announcements/${id}/ding`, { method: 'POST', token: adminToken });
    assert(ding.status === 200, `催读 status=${ding.status}`);
    const recipientBoot = await req('/api/bootstrap', { token: employeeToken });
    const reminder = recipientBoot.data.notifications.find((item) => item.title.includes('集成测试公告') && item.title.startsWith('催读'));
    assert(reminder?.type === 'ding', `公告催读应为 DING 强提醒: ${JSON.stringify(reminder)}`);
    const read = await req(`/api/announcements/${id}/read`, { method: 'POST', token: employeeToken });
    assert(read.status === 200, `已读 status=${read.status}`);
  });

  await check('文件上传、鉴权下载与越权拦截', async () => {
    const png =
      'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Z2ZsAAAAASUVORK5CYII=';
    const upload = await req('/api/drive/upload', {
      method: 'POST',
      token: adminToken,
      body: { name: '集成测试.png', dataUrl: png, visibility: 'conversation' }
    });
    assert(upload.status === 200, `上传 status=${upload.status} ${JSON.stringify(upload.data)}`);
    uploadedFileId = upload.data.item.id;
    assert(!('storedName' in upload.data.item), '响应泄露 storedName');

    const anonymous = await req(`/api/files/${uploadedFileId}`);
    assert(anonymous.status === 401, `匿名访问 status=${anonymous.status}`);

    const outsider = await req(`/api/files/${uploadedFileId}`, { token: employeeToken });
    assert(outsider.status === 403, `非会话成员 status=${outsider.status}`);

    await req(`/api/conversations/${c2Id}/messages`, {
      method: 'POST',
      token: adminToken,
      body: {
        type: 'image',
        content: '',
        meta: { url: `/api/files/${uploadedFileId}`, fileId: uploadedFileId, name: '集成测试.png' }
      }
    });
    const hrLogin = await login('suwanqing');
    const member = await fetch(base + `/api/files/${uploadedFileId}`, {
      headers: { Authorization: `Bearer ${hrLogin.data.token}` }
    });
    assert(member.status === 200, `会话成员访问 status=${member.status}`);
    assert(String(member.headers.get('content-type')).startsWith('image/png'), '文件类型不正确');

    const tokenDownload = await fetch(
      base + `/api/drive/${uploadedFileId}/download?token=${encodeURIComponent(adminToken)}`
    );
    assert(tokenDownload.status === 200, `URL token 下载 status=${tokenDownload.status}`);
    const attachment = await fetch(
      base + `/api/files/${uploadedFileId}?download=1&token=${encodeURIComponent(adminToken)}`
    );
    assert(attachment.status === 200, `附件下载 status=${attachment.status}`);
    assert(
      String(attachment.headers.get('content-disposition')).startsWith('attachment'),
      'download=1 未返回附件下载'
    );
  });

  await check('语音消息支持 webm 与 mp4 音频上传', async () => {
    const webm = await req('/api/drive/upload', {
      method: 'POST',
      token: adminToken,
      body: {
        name: '语音测试.webm',
        dataUrl: 'data:audio/webm;codecs=opus;base64,GkXfow==',
        visibility: 'conversation'
      }
    });
    assert(webm.status === 200, `webm status=${webm.status} ${JSON.stringify(webm.data)}`);
    const m4a = await req('/api/drive/upload', {
      method: 'POST',
      token: adminToken,
      body: {
        name: '语音测试.m4a',
        dataUrl: 'data:audio/mp4;base64,AAAA',
        visibility: 'conversation'
      }
    });
    assert(m4a.status === 200, `m4a status=${m4a.status} ${JSON.stringify(m4a.data)}`);
  });

  await check('消息附件不进入云盘且可另存，分片续传与 Range 可用', async () => {
    const content = Buffer.from('message-attachment-' + Date.now());
    const dataUrl = 'data:text/plain;base64,' + content.toString('base64');
    const uploaded = await req('/api/drive/upload', {
      method: 'POST', token: adminToken,
      body: { name: 'qa-message.txt', dataUrl, source: 'message', visibility: 'conversation' }
    });
    assert(uploaded.status === 200, `消息附件上传失败 ${uploaded.status}`);
    const messageFile = uploaded.data.item;
    const boot = await req('/api/bootstrap', { token: adminToken });
    assert(!boot.data.drive.some((item) => item.id === messageFile.id), '消息附件混入云盘');
    const downloaded = await req(`/api/files/${messageFile.id}`, { token: employeeToken });
    assert(downloaded.status === 403, '非会话成员不应因消息附件获得权限');
    const saved = await req(`/api/drive/${messageFile.id}/save`, { method: 'POST', token: adminToken, body: {} });
    assert(saved.status === 200 && saved.data.item.savedToDrive === true && saved.data.item.id !== messageFile.id, '消息附件应另存为独立云盘副本');
    const savedFileId = saved.data.item.id;
    const savedAgain = await req(`/api/drive/${messageFile.id}/save`, { method: 'POST', token: adminToken, body: {} });
    assert(savedAgain.data.item.id === savedFileId, '重复另存产生重复云盘副本');
    const bootAfterSave = await req('/api/bootstrap', { token: adminToken });
    assert(bootAfterSave.data.drive.some((item) => item.id === savedFileId), '另存副本在云盘不可见');
    assert(!bootAfterSave.data.drive.some((item) => item.id === messageFile.id), '原消息附件被错误移入云盘');
    const sourceAccess = await req(`/api/files/${messageFile.id}`, { token: adminToken });
    assert(sourceAccess.status === 200, '另存后原附件不可访问');
    const deletedSaved = await req(`/api/drive/${savedFileId}`, { method: 'DELETE', token: adminToken });
    assert(deletedSaved.status === 200, `删除云盘副本失败 ${deletedSaved.status} ${JSON.stringify(deletedSaved.data)}`);
    const sourceAfterDelete = await req(`/api/files/${messageFile.id}`, { token: adminToken });
    assert(sourceAfterDelete.status === 200, '删除云盘副本误删消息文件实体');

    const recipientLogin = await login('zhouxu');
    const recipientToken = recipientLogin.data.token;
    const direct = await req('/api/conversations', {
      method: 'POST', token: adminToken, body: { type: 'direct', memberIds: ['u5'] }
    });
    const sentAttachment = await req(`/api/conversations/${direct.data.conversation.id}/messages`, {
      method: 'POST', token: adminToken,
      body: { type: 'file', content: '', meta: { fileId: messageFile.id, url: `/api/files/${messageFile.id}`, name: 'qa-message.txt' } }
    });
    assert(sentAttachment.status === 200, '发送消息附件失败');
    const recipientBefore = await req(`/api/files/${messageFile.id}`, { token: recipientToken });
    assert(recipientBefore.status === 200, '会话参与人保存前无法下载原附件');
    const ownerSavedOriginal = await req(`/api/drive/${messageFile.id}/save`, { method: 'POST', token: adminToken, body: {} });
    assert(ownerSavedOriginal.status === 200, '所有者再次另存失败');
    const recipientAfter = await req(`/api/files/${messageFile.id}`, { token: recipientToken });
    assert(recipientAfter.status === 200, '另存云盘后聊天对方失去原附件访问权');

    const outsider = await login('luyu');
    const attackGroup = await req('/api/conversations', {
      method: 'POST', token: outsider.data.token,
      body: { type: 'group', name: '伪造附件授权测试群', memberIds: ['u9'] }
    });
    const forged = await req(`/api/conversations/${attackGroup.data.conversation.id}/messages`, {
      method: 'POST', token: outsider.data.token,
      body: { type: 'file', content: '', meta: { fileId: messageFile.id, url: `/api/files/${messageFile.id}` } }
    });
    assert(forged.status === 403, `无权限用户伪造他人附件应拒绝: ${forged.status}`);
    const stillDenied = await req(`/api/files/${messageFile.id}`, { token: outsider.data.token });
    assert(stillDenied.status === 403, '伪造消息后原文件权限被扩大');

    const forwardGroup = await req('/api/conversations', {
      method: 'POST', token: recipientToken,
      body: { type: 'group', name: '合法转发测试群', memberIds: ['u9'] }
    });
    const forwarded = await req(`/api/conversations/${forwardGroup.data.conversation.id}/messages`, {
      method: 'POST', token: recipientToken,
      body: { type: 'file', content: '', meta: { fileId: messageFile.id, url: `/api/files/${messageFile.id}` } }
    });
    assert(forwarded.status === 200 && forwarded.data.message.meta.fileId !== messageFile.id, `合法转发应使用自己的附件副本: ${forwarded.status} ${JSON.stringify(forwarded.data)}`);
    const forwardedId = forwarded.data.message.meta.fileId;
    const groupAccess = await req(`/api/files/${forwardedId}`, { token: recipientToken });
    assert(groupAccess.status === 200, '转发者无法访问自己的消息副本');
    const targetGroupAccess = await req(`/api/files/${forwardedId}`, { token: (await login('xuzhiyi')).data.token });
    assert(targetGroupAccess.status === 200, '新会话参与人无法访问转发附件');

    const legacy = await req('/api/drive/upload', {
      method: 'POST', token: adminToken,
      body: { name: 'qa-url-only.txt', dataUrl, source: 'drive', visibility: 'private' }
    });
    const legacyId = legacy.data.item.id;
    const legacyMessage = await req(`/api/conversations/${direct.data.conversation.id}/messages`, {
      method: 'POST', token: adminToken,
      body: { type: 'file', content: '', meta: { url: `/api/files/${legacyId}`, name: 'qa-url-only.txt' } }
    });
    assert(legacyMessage.status === 200, 'url-only 合法附件消息发送失败');
    const deleteLegacy = await req(`/api/drive/${legacyId}`, { method: 'DELETE', token: adminToken });
    assert(deleteLegacy.status === 200, '删除 URL-only 云盘入口失败');
    const legacyAccess = await req(`/api/files/${legacyId}`, { token: recipientToken });
    assert(legacyAccess.status === 200, 'URL-only 历史消息附件在删除云盘后丢失');

    const big = Buffer.alloc(3 * 1024 * 1024 + 17, 7);
    const hash = createHash('sha256').update(big).digest('hex');
    const init = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'qa-chunk.bin.txt', mime: 'text/plain', size: big.length, chunkSize: 1024 * 1024, source: 'drive' }
    });
    assert(init.status === 200, `初始化分片失败 ${JSON.stringify(init.data)}`);
    const uploadId = init.data.upload.id;
    const otherOwnerStatus = await req(`/api/drive/uploads/${uploadId}`, { token: employeeToken });
    assert(otherOwnerStatus.status === 404, '他人上传任务状态读取应返回 404');
    const otherOwnerChunk = await req(`/api/drive/uploads/${uploadId}?offset=0`, {
      method: 'PUT', token: employeeToken, rawBody: big.subarray(0, 1024),
      headers: { 'Content-Type': 'application/octet-stream' }
    });
    assert(otherOwnerChunk.status === 404, '他人上传任务不应允许写入');
    const traversal = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: '../../escape.txt', mime: 'text/plain', size: 16 }
    });
    assert(traversal.status === 200 && traversal.data.upload.name === 'escape.txt', '上传文件名路径穿越未清理');
    await req(`/api/drive/uploads/${traversal.data.upload.id}`, { method: 'DELETE', token: adminToken });
    const first = await req(`/api/drive/uploads/${uploadId}?offset=0`, {
      method: 'PUT', token: adminToken, rawBody: big.subarray(0, 1024 * 1024), headers: { 'Content-Type': 'application/octet-stream' }
    });
    assert(first.status === 200 && first.data.upload.received === 1024 * 1024, '首片上传失败');
    const stale = await req(`/api/drive/uploads/${uploadId}?offset=0`, {
      method: 'PUT', token: adminToken, rawBody: big.subarray(0, 1024 * 1024), headers: { 'Content-Type': 'application/octet-stream' }
    });
    assert(stale.status === 409, '重复/陈旧偏移应返回 409');
    for (let offset = 1024 * 1024; offset < big.length; offset += 1024 * 1024) {
      const end = Math.min(big.length, offset + 1024 * 1024);
      const part = await req(`/api/drive/uploads/${uploadId}?offset=${offset}`, {
        method: 'PUT', token: adminToken, rawBody: big.subarray(offset, end), headers: { 'Content-Type': 'application/octet-stream' }
      });
      assert(part.status === 200 && part.data.upload.received === end, `分片 ${offset} 失败 ${part.status}`);
    }
    const completed = await req(`/api/drive/uploads/${uploadId}/complete`, {
      method: 'POST', token: adminToken, body: { sha256: hash }
    });
    assert(completed.status === 200 && completed.data.item.size === big.length, `完成上传失败 ${JSON.stringify(completed.data)}`);
    const range = await req(`/api/drive/${completed.data.item.id}/download`, {
      token: adminToken, headers: { Range: 'bytes=0-99' }
    });
    assert(range.status === 206, `Range 下载应返回 206，实际 ${range.status}`);
    assert(range.headers.get('content-range') === `bytes 0-99/${big.length}`, `Content-Range 异常: ${range.headers.get('content-range')}`);
    assert(Buffer.byteLength(range.data) === 100, `Range 内容长度异常 ${Buffer.byteLength(range.data)}`);
    assert(String(range.headers.get('content-disposition')).includes("filename*=UTF-8''"), '下载缺少 UTF-8 文件名');
    const tooLarge = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'too-large.txt', mime: 'text/plain', size: 15 * 1024 ** 3 + 1 }
    });
    assert(tooLarge.status === 413, '超过 15GiB 未拒绝');
    const cancelledInit = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'cancel.txt', mime: 'text/plain', size: 1024 }
    });
    const cancelled = await req(`/api/drive/uploads/${cancelledInit.data.upload.id}`, { method: 'DELETE', token: adminToken });
    assert(cancelled.status === 200, '取消上传失败');

    const privateFolder = await req('/api/drive/folder', {
      method: 'POST', token: employeeToken, body: { name: '员工私有目录', visibility: 'private' }
    });
    assert(privateFolder.status === 200, '创建私有目录失败');
    const otherEmployee = await login('luyu');
    const foreignParent = await req('/api/drive/uploads/init', {
      method: 'POST', token: otherEmployee.data.token,
      body: { name: 'foreign.txt', mime: 'text/plain', size: 16, parentId: privateFolder.data.item.id }
    });
    assert(foreignParent.status === 403, `向他人私有目录写入未拒绝 ${foreignParent.status}`);

    const sharedFolder = await req('/api/drive/folder', {
      method: 'POST', token: employeeToken, body: { name: '共享删除保护目录', visibility: 'enterprise' }
    });
    const otherUpload = await req('/api/drive/upload', {
      method: 'POST', token: otherEmployee.data.token,
      body: { name: 'other-owner.txt', dataUrl: 'data:text/plain;base64,' + Buffer.from('owner-check').toString('base64'), parentId: sharedFolder.data.item.id }
    });
    assert(otherUpload.status === 200, `成员向企业共享目录上传失败 ${otherUpload.status}`);
    const deleteShared = await req(`/api/drive/${sharedFolder.data.item.id}`, { method: 'DELETE', token: employeeToken });
    assert(deleteShared.status === 403, '普通目录所有者可级联删除他人文件');
    const adminDeleteShared = await req(`/api/drive/${sharedFolder.data.item.id}`, { method: 'DELETE', token: adminToken });
    assert(adminDeleteShared.status === 200, '管理员清理共享目录失败');

    const noSpace = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'no-space.txt', mime: 'text/plain', size: 2 * 1024 ** 3 }
    });
    assert(noSpace.status === 507 && noSpace.data.code === 'INSUFFICIENT_STORAGE', `磁盘不足应返回 507: ${noSpace.status}`);
    const noSpaceBoot = await req('/api/bootstrap', { token: adminToken });
    assert(!noSpaceBoot.data.drive.some((item) => item.name === 'no-space.txt'), '空间不足仍写入文件');
  });

  await check('媒体外链令牌隔离与动态图片引用保护', async () => {
    const direct = await req('/api/conversations', {
      method: 'POST', token: adminToken, body: { type: 'direct', memberIds: ['u5'] }
    });
    const conversationId = direct.data.conversation.id;
    const external = await req(`/api/conversations/${conversationId}/messages`, {
      method: 'POST', token: adminToken,
      body: { type: 'image', content: '', meta: { url: 'https://attacker.example/api/collect' } }
    });
    assert(external.status === 400, `第三方图片 URL 未拒绝: ${external.status}`);
    const javascript = await req(`/api/conversations/${conversationId}/messages`, {
      method: 'POST', token: adminToken,
      body: { type: 'image', content: '', meta: { url: 'javascript:alert(1)' } }
    });
    assert(javascript.status === 400, `危险图片协议未拒绝: ${javascript.status}`);

    const png = signaturePng();
    const uploaded = await req('/api/drive/upload', {
      method: 'POST', token: adminToken,
      body: { name: 'moment-protected.png', dataUrl: png, source: 'message', visibility: 'conversation' }
    });
    assert(uploaded.status === 200, `动态图片上传失败 ${uploaded.status}`);
    const imageId = uploaded.data.item.id;
    const moment = await req('/api/moments', {
      method: 'POST', token: adminToken,
      body: { content: '附件删除保护回归', images: [`/api/files/${imageId}`], visibility: '全员可见' }
    });
    assert(moment.status === 200 && moment.data.moment.attachmentBound === true, `动态发布失败 ${moment.status} ${JSON.stringify(moment.data)}`);
    const viewer = await login('zhouxu');
    const accessBefore = await req(`/api/files/${imageId}`, { token: viewer.data.token });
    assert(accessBefore.status === 200, `动态可见成员无法读图 ${accessBefore.status}`);
    const deleted = await req(`/api/drive/${imageId}`, { method: 'DELETE', token: adminToken });
    assert(deleted.status === 200, `删除动态云盘入口失败 ${deleted.status}`);
    const accessAfter = await req(`/api/files/${imageId}`, { token: viewer.data.token });
    assert(accessAfter.status === 200, '删除云盘入口后动态图片实体丢失或权限消失');
    const boot = await req('/api/bootstrap', { token: adminToken });
    assert(!boot.data.drive.some((item) => item.id === imageId), '动态图片仍混入云盘');
    const privateUpload = await req('/api/drive/upload', {
      method: 'POST', token: adminToken,
      body: { name: 'moment-private.png', dataUrl: png, source: 'message', visibility: 'conversation' }
    });
    const forbiddenMoment = await req('/api/moments', {
      method: 'POST', token: viewer.data.token,
      body: { content: '伪造动态图片', images: [`/api/files/${privateUpload.data.item.id}`], visibility: '仅自己' }
    });
    assert(forbiddenMoment.status === 403, `使用他人私密动态图片未拒绝: ${forbiddenMoment.status}`);
  });

  await check('共享目录删除 403 不产生部分变异', async () => {
    const other = await login('luyu');
    const folder = await req('/api/drive/folder', {
      method: 'POST', token: employeeToken, body: { name: '原子删除回归目录', visibility: 'enterprise' }
    });
    const folderId = folder.data.item.id;
    const upload = await req('/api/drive/upload', {
      method: 'POST', token: other.data.token,
      body: { name: 'other-owner-attachment.txt', dataUrl: 'data:text/plain;base64,' + Buffer.from('atomic-delete').toString('base64'), parentId: folderId, visibility: 'enterprise' }
    });
    assert(upload.status === 200, '他人文件上传失败');
    const fileId = upload.data.item.id;
    const direct = await req('/api/conversations', {
      method: 'POST', token: other.data.token, body: { type: 'direct', memberIds: ['u1'] }
    });
    const sent = await req(`/api/conversations/${direct.data.conversation.id}/messages`, {
      method: 'POST', token: other.data.token,
      body: { type: 'file', content: '', meta: { fileId, url: `/api/files/${fileId}` } }
    });
    assert(sent.status === 200, `消息引用构造失败 ${sent.status}`);
    const before = await req('/api/bootstrap', { token: other.data.token });
    const beforeFile = before.data.drive.find((item) => item.id === fileId);
    const denied = await req(`/api/drive/${folderId}`, { method: 'DELETE', token: employeeToken });
    assert(denied.status === 403, `应拒绝删除他人文件目录: ${denied.status}`);
    const after = await req('/api/bootstrap', { token: other.data.token });
    const afterFile = after.data.drive.find((item) => item.id === fileId);
    assert(afterFile && afterFile.parentId === beforeFile.parentId, '403 删除清空了 parentId');
    assert(afterFile.source === beforeFile.source && afterFile.savedToDrive === beforeFile.savedToDrive &&
      afterFile.visibility === beforeFile.visibility, '403 删除修改了文件来源或可见性');
  });

  await check('并发 complete 幂等且缺临时文件不崩溃', async () => {
    const bytes = Buffer.from('concurrent-complete-' + Date.now());
    const hash = createHash('sha256').update(bytes).digest('hex');
    const init = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'concurrent.txt', mime: 'text/plain', size: bytes.length, chunkSize: 256 * 1024 }
    });
    const uploadId = init.data.upload.id;
    const put = await req(`/api/drive/uploads/${uploadId}?offset=0`, {
      method: 'PUT', token: adminToken, rawBody: bytes,
      headers: { 'Content-Type': 'application/octet-stream' }
    });
    assert(put.status === 200, `分片写入失败 ${put.status}`);
    const [first, second] = await Promise.all([
      req(`/api/drive/uploads/${uploadId}/complete`, { method: 'POST', token: adminToken, body: { sha256: hash } }),
      req(`/api/drive/uploads/${uploadId}/complete`, { method: 'POST', token: adminToken, body: { sha256: hash } })
    ]);
    const statuses = [first.status, second.status];
    assert(statuses.every((status) => status === 200), `并发 complete 应幂等成功: ${statuses.join(',')} ${JSON.stringify(first.data)} ${JSON.stringify(second.data)}`);
    const fileIds = [first.data?.item?.id, second.data?.item?.id].filter(Boolean);
    assert(fileIds.length === 2 && new Set(fileIds).size === 1, `并发完成未返回同一文件: ${fileIds.join(',')}`);
    const health = await req('/api/health');
    assert(health.status === 200 && health.data.ok === true, '并发 complete 后进程不健康');
    const repeated = await req(`/api/drive/uploads/${uploadId}/complete`, { method: 'POST', token: adminToken, body: { sha256: hash } });
    assert(repeated.status === 200 && repeated.data.upload.status === 'completed', '完成后重复请求未幂等返回');

    const missingInit = await req('/api/drive/uploads/init', {
      method: 'POST', token: adminToken,
      body: { name: 'missing-temp.txt', mime: 'text/plain', size: 4, chunkSize: 256 * 1024 }
    });
    const missingId = missingInit.data.upload.id;
    const missingPath = path.join(dataDir, 'uploads', '.uploads');
    const dbFile = path.join(dataDir, 'db.json');
    await new Promise((resolve) => setTimeout(resolve, 250));
    const db = JSON.parse(fs.readFileSync(dbFile, 'utf8'));
    const session = db.uploadSessions.find((item) => item.id === missingId);
    assert(session?.tempName, `测试库未及时保存上传会话: ${missingId}`);
    fs.writeFileSync(path.join(missingPath, session.tempName), Buffer.from('test'));
    const missingPut = await req(`/api/drive/uploads/${missingId}?offset=0`, {
      method: 'PUT', token: adminToken, rawBody: Buffer.from('test'), headers: { 'Content-Type': 'application/octet-stream' }
    });
    assert(missingPut.status === 200, '缺临时文件用例写入失败');
    fs.unlinkSync(path.join(missingPath, session.tempName));
    const missingComplete = await req(`/api/drive/uploads/${missingId}/complete`, { method: 'POST', token: adminToken, body: {} });
    assert(missingComplete.status === 410 && missingComplete.data.code === 'UPLOAD_TEMP_MISSING', `缺失临时文件应明确 410: ${missingComplete.status}`);
    const healthAfterMissing = await req('/api/health');
    assert(healthAfterMissing.status === 200, '缺临时文件导致进程退出');
  });

  await check('任意扩展名可上传但不可内联执行', async () => {
    for (const [name, dataUrl] of [
      ['unknown-file.xyz', 'data:application/octet-stream;base64,TUR6RQ=='],
      ['no-extension', 'data:application/octet-stream;base64,TUR6RQ=='],
      ['tool.exe', 'data:application/octet-stream;base64,TUR6RQ==']
    ]) {
      const response = await req('/api/drive/upload', {
        method: 'POST',
        token: adminToken,
        body: { name, dataUrl, visibility: 'private' }
      });
      assert(response.status === 200, `${name} 应允许上传: ${response.status} ${JSON.stringify(response.data)}`);
      const id = response.data.item.id;
      const download = await req(`/api/files/${id}`, { token: adminToken });
      assert(download.status === 200, `${name} 下载失败`);
      assert(String(download.headers.get('content-disposition')).startsWith('attachment'), `${name} 必须作为附件下载`);
      assert(download.headers.get('x-content-type-options') === 'nosniff', `${name} 缺少 nosniff`);
      assert(String(download.headers.get('content-security-policy')).includes("default-src 'none'"), `${name} 缺少沙箱 CSP`);
    }
  });

  await check('管理后台统计与审计权限', async () => {
    const stats = await req('/api/admin/stats', { token: adminToken });
    assert(stats.status === 200 && stats.data.users > 0, '统计失败');
    const audit = await req('/api/admin/audit', { token: adminToken });
    assert(audit.status === 200 && Array.isArray(audit.data.logs), '审计读取失败');
    const forbidden = await req('/api/admin/audit', { token: employeeToken });
    assert(forbidden.status === 403, `员工越权 status=${forbidden.status}`);
  });

  await check('冻结账号可登录并返回封禁原因，管理员 DING 不受频率限制', async () => {
    const created = await req('/api/admin/users', {
      method: 'POST',
      token: adminToken,
      body: { name: '集成测试员工', title: '测试工程师', deptId: 'd4', role: 'employee' }
    });
    assert(created.status === 200, `新增 status=${created.status}`);
    const user = created.data.user;
    assert(created.data.initialPassword && created.data.initialPassword.length >= 8, '未返回随机初始密码');
    const reason = '集成测试封禁原因';
    const freeze = await req(`/api/admin/users/${user.id}`, {
      method: 'PATCH',
      token: adminToken,
      body: { status: 'frozen', freezeReason: reason }
    });
    assert(freeze.status === 200, `冻结 status=${freeze.status}`);
    const allowed = await login(user.username, created.data.initialPassword);
    assert(allowed.status === 200, `冻结账号应允许登录 status=${allowed.status} ${JSON.stringify(allowed.data)}`);
    assert(allowed.data.user.status === 'frozen', '登录响应未返回冻结状态');
    assert(allowed.data.user.freezeReason === reason, '登录响应未返回冻结原因');
    const frozenBoot = await req('/api/bootstrap', { token: allowed.data.token });
    assert(frozenBoot.status === 200, `冻结账号 bootstrap status=${frozenBoot.status}`);
    assert(frozenBoot.data.me.status === 'frozen', 'bootstrap 未返回冻结状态');
    assert(frozenBoot.data.me.freezeReason === reason, 'bootstrap 未返回冻结原因');

    // 解封时间到期后，下一次请求应自动恢复为正常账号。
    const expiring = await req(`/api/admin/users/${user.id}`, {
      method: 'PATCH',
      token: adminToken,
      body: { status: 'frozen', freezeReason: '到期自动解封测试', freezeUntil: '2000-01-01' }
    });
    assert(expiring.status === 200, `设置解封时间 status=${expiring.status}`);
    assert(Boolean(expiring.data.user.frozenUntil), '未保存解封时间');
    const revived = await req('/api/bootstrap', { token: allowed.data.token });
    assert(revived.data.me.status === 'active', '解封时间到期后未自动解封');
    assert(!revived.data.me.freezeReason, '自动解封后仍返回冻结原因');
    assert(!revived.data.me.frozenUntil, '自动解封后仍返回解封时间');

    // 管理员连续发送超过普通成员上限（10 次）的 DING，应全部成功。
    for (let i = 0; i < 12; i += 1) {
      const ding = await req(`/api/conversations/${c2Id}/ding`, {
        method: 'POST', token: adminToken, body: { text: `管理员压力测试 ${i + 1}` }
      });
      assert(ding.status === 200, `管理员第 ${i + 1} 次 DING 被限制 status=${ding.status}`);
    }
    await req(`/api/admin/users/${user.id}`, {
      method: 'PATCH', token: adminToken, body: { status: 'active' }
    });
  });

  await check('管理员新增、修改、删除部门', async () => {
    const created = await req('/api/admin/departments', {
      method: 'POST',
      token: adminToken,
      body: { name: '集成测试部门', parentId: '' }
    });
    assert(created.status === 200 && created.data.department.id, `新增部门失败 status=${created.status}`);
    const deptId = created.data.department.id;
    const renamed = await req(`/api/admin/departments/${deptId}`, {
      method: 'PATCH',
      token: adminToken,
      body: { name: '集成测试部门（改）' }
    });
    assert(renamed.status === 200 && renamed.data.department.name.includes('改'), '部门改名失败');
    const parallel = await req('/api/admin/departments', {
      method: 'POST',
      token: adminToken,
      body: { name: '集成测试平行部门', parentId: deptId }
    });
    assert(parallel.status === 200 && parallel.data.department.parentId === null, '部门应为独立平行组织');
    const parallelId = parallel.data.department.id;
    assert((await req(`/api/admin/departments/${parallelId}`, { method: 'DELETE', token: adminToken })).status === 200, '删除平行部门失败');
    assert((await req(`/api/admin/departments/${deptId}`, { method: 'DELETE', token: adminToken })).status === 200, '删除部门失败');
    const forbidden = await req('/api/admin/departments', {
      method: 'POST',
      token: employeeToken,
      body: { name: '越权部门' }
    });
    assert(forbidden.status === 403, '普通员工不应能新增部门');
  });

  await check('部门树认证随调岗变化并兼容常任理事会名称', async () => {
    const initial = await req('/api/bootstrap', { token: adminToken });
    const originalD1 = initial.data.departments.find((dept) => dept.id === 'd1');
    const originals = ['u1', 'u2', 'u24'].map((id) => ({
      id,
      deptId: initial.data.users.find((user) => user.id === id)?.deptId
    }));
    assert(originalD1 && originals.every((item) => item.deptId), '缺少认证测试所需部门或用户');

    const created = await req('/api/admin/departments', {
      method: 'POST',
      token: adminToken,
      body: { name: `认证测试无关部门-${Date.now()}` }
    });
    assert(created.status === 200 && created.data.department.id, '创建无关部门失败');
    const unrelatedId = created.data.department.id;
    try {
      for (const rootName of ['理事会（常务理事会）', '常任理事会']) {
        const renamed = await req('/api/admin/departments/d1', {
          method: 'PATCH', token: adminToken, body: { name: rootName }
        });
        assert(renamed.status === 200, `重命名认证根部门失败 ${renamed.status}`);
        for (const [userId, deptId] of [['u1', 'd1'], ['u2', 'd2'], ['u24', unrelatedId]]) {
          const moved = await req(`/api/admin/users/${userId}`, {
            method: 'PATCH', token: adminToken, body: { deptId }
          });
          assert(moved.status === 200, `调整 ${userId} 部门失败 ${moved.status}`);
        }
        const view = await req('/api/bootstrap', { token: adminToken });
        const users = view.data.users;
        assert(users.find((user) => user.id === 'u1')?.verified === true, `${rootName} 根部门成员未认证`);
        assert(users.find((user) => user.id === 'u2')?.verified === true, `${rootName} 后代部门成员未认证`);
        assert(users.find((user) => user.id === 'u24')?.verified === false, '无关部门成员被误认证');
        assert(users.find((user) => user.id === 'bot')?.verified === false, '机器人不应被认证');
      }

      const movedOut = await req('/api/admin/users/u2', {
        method: 'PATCH', token: adminToken, body: { deptId: unrelatedId }
      });
      assert(movedOut.status === 200 && movedOut.data.user.verified === false, '移出认证部门后标识未取消');
      const movedBack = await req('/api/admin/users/u2', {
        method: 'PATCH', token: adminToken, body: { deptId: 'd1' }
      });
      assert(movedBack.status === 200 && movedBack.data.user.verified === true, '移回 d1 后标识未恢复');
    } finally {
      for (const item of originals) {
        await req(`/api/admin/users/${item.id}`, {
          method: 'PATCH', token: adminToken, body: { deptId: item.deptId }
        });
      }
      await req('/api/admin/departments/d1', {
        method: 'PATCH', token: adminToken, body: { name: originalD1.name }
      });
      await req(`/api/admin/departments/${unrelatedId}`, { method: 'DELETE', token: adminToken });
    }

    const restored = await req('/api/bootstrap', { token: adminToken });
    assert(restored.data.departments.find((dept) => dept.id === 'd1')?.name === originalD1.name, '认证测试未恢复 d1 名称');
    assert(!restored.data.departments.some((dept) => dept.id === unrelatedId), '认证测试部门未清理');
    for (const item of originals) {
      assert(restored.data.users.find((user) => user.id === item.id)?.deptId === item.deptId, `${item.id} 部门未恢复`);
    }
  });

  await check('搜索按权限过滤', async () => {    const response = await req('/api/search?q=' + encodeURIComponent('基础设施预算'), { token: employeeToken });
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.documents.every((d) => d.id !== 'doc3'), '搜索结果泄露秘密公文');
  });

  await check('待办、日程、会议与考勤写入', async () => {
    const todo = await req('/api/todos', {
      method: 'POST',
      token: employeeToken,
      body: { title: '集成测试待办', priority: 'high' }
    });
    assert(todo.status === 200, `待办 status=${todo.status}`);
    const done = await req(`/api/todos/${todo.data.todo.id}`, {
      method: 'PATCH',
      token: employeeToken,
      body: { done: true }
    });
    assert(done.data.todo.done === true, '待办完成失败');

    const event = await req('/api/events', {
      method: 'POST',
      token: employeeToken,
      body: { title: '集成测试日程', start: new Date(Date.now() + 3600000).toISOString(), duration: 30 }
    });
    assert(event.status === 200, `日程 status=${event.status}`);

    const meeting = await req('/api/meetings', {
      method: 'POST',
      token: employeeToken,
      body: { title: '集成测试会议', start: new Date(Date.now() + 7200000).toISOString(), duration: 30 }
    });
    assert(meeting.status === 200 && meeting.data.meeting.roomCode.startsWith('WEPO-'), '会议创建失败');

    const clock = await req('/api/attendance/clock', {
      method: 'POST',
      token: employeeToken,
      body: { type: 'in', latitude: 29.563, longitude: 106.5516, accuracy: 20 }
    });
    assert(clock.status === 200, `考勤 status=${clock.status} ${JSON.stringify(clock.data)}`);
  });

  await check('通知轻量拉取仅返回本人数据并限制条数', async () => {
    const own = await req('/api/notifications?limit=5', { token: adminToken });
    assert(own.status === 200 && Array.isArray(own.data.notifications), '通知列表格式错误');
    assert(own.data.notifications.length <= 5, 'limit 未生效');
    assert(own.data.notifications.every((item) => item.userId === 'u1'), '返回了他人通知');
    const other = await req('/api/notifications?limit=100', { token: employeeToken });
    assert(other.status === 200 && other.data.notifications.every((item) => item.userId === 'u4'), '普通成员通知越权');
    const anonymous = await req('/api/notifications');
    assert(anonymous.status === 401, '匿名拉取通知应返回 401');
  });

  await check('通知全部已读', async () => {
    const response = await req('/api/notifications/read-all', { method: 'POST', token: adminToken });
    assert(response.status === 200, `status=${response.status}`);
  });

  await check('群密钥信封创建与读取', async () => {
    const pair = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, [
      'deriveKey',
      'deriveBits'
    ]);
    const publicKey = await crypto.subtle.exportKey('jwk', pair.publicKey);
    const registered = await req('/api/keys', { method: 'POST', token: adminToken, body: { publicKey } });
    assert(registered.status === 200, `注册公钥 status=${registered.status}`);

    const hr = await login('suwanqing');
    const hrPair = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, [
      'deriveKey',
      'deriveBits'
    ]);
    const hrPublic = await crypto.subtle.exportKey('jwk', hrPair.publicKey);
    await req('/api/keys', { method: 'POST', token: hr.data.token, body: { publicKey: hrPublic } });

    const created = await req('/api/conversations', {
      method: 'POST',
      token: adminToken,
      body: { type: 'group', name: '端到端测试群', memberIds: ['u3'] }
    });
    assert(created.status === 200, `建群 status=${created.status}`);
    const convId = created.data.conversation.id;
    const envelope = { iv: 'AAAAAAAAAAAAAAAA', data: 'AAAAAAAA' };
    const stored = await req(`/api/conversations/${convId}/e2e`, {
      method: 'POST',
      token: adminToken,
      body: { createdBy: 'u1', envelopes: { u1: envelope, u3: envelope } }
    });
    assert(stored.status === 200, `写入密钥 status=${stored.status}`);
    const fetched = await req(`/api/conversations/${convId}/e2e`, { token: hr.data.token });
    assert(fetched.status === 200 && fetched.data.e2e.createdBy === 'u1', '读取群密钥失败');
    const duplicate = await req(`/api/conversations/${convId}/e2e`, {
      method: 'POST',
      token: adminToken,
      body: { createdBy: 'u1', envelopes: { u1: envelope } }
    });
    assert(duplicate.status === 409, `重复创建群密钥 status=${duplicate.status}`);
  });

  await check('审批转交与加签真实改变流程节点', async () => {
    const transferred = await req('/api/approvals/a2/transfer', {
      method: 'POST',
      token: adminToken,
      body: { to: 'u5', comment: '出差期间转交', stepIndex: 0, revision: 0 }
    });
    assert(transferred.status === 200, `转交 status=${transferred.status}`);
    const current = transferred.data.approval.steps.find((s) => s.status === 'current' || s.status === 'pending');
    assert(current.approverId === 'u5', '转交后审批人未改变');

    const signed = await req('/api/approvals/a3/add-signer', {
      method: 'POST',
      token: adminToken,
      body: { userId: 'u6', comment: '补充设计意见', stepIndex: 0, revision: 0 }
    });
    assert(signed.status === 200, `加签 status=${signed.status}`);
    assert(signed.data.approval.steps.some((s) => s.name === '加签' && s.approverId === 'u6'), '加签节点未插入');
  });

  await check('发起通话、加入与结束会议', async () => {
    const call = await req('/api/calls', {
      method: 'POST',
      token: adminToken,
      body: { peerId: 'u2', mode: 'video' }
    });
    assert(call.status === 200 && call.data.meeting.kind === 'call', '通话创建失败');
    const meetingId = call.data.meeting.id;
    const peerLogin = await login('guqinghe');
    const joined = await req(`/api/meetings/${meetingId}/join`, { method: 'POST', token: peerLogin.data.token });
    assert(joined.status === 200 && joined.data.meeting.participants.includes('u2'), '加入通话失败');
    const ended = await req(`/api/meetings/${meetingId}/end`, { method: 'POST', token: adminToken });
    assert(ended.status === 200 && ended.data.meeting.status === 'ended', '结束通话失败');
  });

  await check('会议可见性与仅主持人可结束', async () => {
    const created = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: {
        title: '私密会议集成测试',
        start: new Date(Date.now() + 3600_000).toISOString(),
        visibility: 'private'
      }
    });
    assert(created.status === 200 && created.data.meeting.visibility === 'private', '非公开会议可见性未保存');
    const outsider = await login('chenyiming');
    const hiddenBoot = await req('/api/bootstrap', { token: outsider.data.token });
    assert(!hiddenBoot.data.meetings.some((m) => m.id === created.data.meeting.id), '私有会议泄露给未受邀成员');
    const hiddenCode = await req(`/api/meetings/by-code/${created.data.meeting.roomCode}`, { token: outsider.data.token });
    assert(hiddenCode.status === 403, `未受邀者可按房间号探测私有会议 status=${hiddenCode.status}`);
    const hiddenJoin = await req(`/api/meetings/${created.data.meeting.id}/join`, {
      method: 'POST', token: outsider.data.token, body: {}
    });
    assert(hiddenJoin.status === 403, `未受邀者可加入无私有密码会议 status=${hiddenJoin.status}`);
    const peer = await login('guqinghe');
    const denied = await req(`/api/meetings/${created.data.meeting.id}/end`, {
      method: 'POST',
      token: peer.data.token
    });
    assert(denied.status === 403, `非主持人结束会议未被拒绝 status=${denied.status}`);
    const ended = await req(`/api/meetings/${created.data.meeting.id}/end`, {
      method: 'POST',
      token: adminToken
    });
    assert(ended.status === 200 && ended.data.meeting.status === 'ended', '主持人结束会议失败');
    const pub = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: {
        title: '公开会议集成测试',
        start: new Date(Date.now() + 3600_000).toISOString()
      }
    });
    assert(pub.status === 200 && pub.data.meeting.visibility === 'public', '默认会议可见性应为公开');
  });

  await check('注册链接生成、校验、注册与一次性失效', async () => {
    const created = await req('/api/admin/register-links', {
      method: 'POST',
      token: adminToken,
      body: { deptId: 'd3', title: '注册测试职位', name: '预设姓名', expiresInHours: 24, maxUses: 1 }
    });
    assert(created.status === 200 && created.data.link.url.includes('/register/'), '注册链接生成失败');
    const linkToken = created.data.link.token;
    const info = await req(`/api/register/${linkToken}`);
    assert(info.status === 200 && info.data.valid === true && info.data.deptId === 'd3', '注册链接信息异常');
    assert(info.data.title === '注册测试职位' && info.data.name === '预设姓名', '注册链接未写入预设资料');
    const suffix = String(Date.now()).slice(-7);
    const phone = `139${suffix.padStart(8, '0').slice(-8)}`;
    const noPhone = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: { name: '缺少手机号', username: `nop${suffix}`, password: 'Passw0rd!' }
    });
    assert(noPhone.status === 400, '未填写手机号应被拒绝');
    const missingProfile = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: { name: '伪造姓名', phone, username: `reg${suffix}`, password: 'Passw0rd!', title: '伪造职位', deptId: 'd1' }
    });
    assert(missingProfile.status === 400, '缺少头像/封面/性别/生日应被拒绝');
    const noTitleLink = await req('/api/admin/register-links', {
      method: 'POST', token: adminToken, body: { deptId: 'd3', name: '无职位预设', expiresInHours: 24, maxUses: 1 }
    });
    const noTitle = await req(`/api/register/${noTitleLink.data.link.token}`, {
      method: 'POST',
      body: {
        name: '必须填职位', phone: `137${suffix.padStart(8, '0').slice(-8)}`, username: `title${suffix}`, password: 'Passw0rd!',
        avatarUrl: signaturePng(), coverUrl: signaturePng(), gender: '男', birthDate: '1998-06-18'
      }
    });
    assert(noTitle.status === 400 && noTitle.data.error.includes('职位'), `未预设职位不应默认新成员: ${noTitle.status}`);
    const afterFailures = await req(`/api/register/${linkToken}`);
    assert(afterFailures.data.usedCount === 0, '注册失败错误消耗了链接次数');
    const profile = signaturePng();
    const forgedProfile = 'data:image/png;base64,' + Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, ...Buffer.alloc(40, 7)]).toString('base64');
    const fakeProfile = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: {
        name: '伪造图片', phone, username: `fake${suffix}`, password: 'Passw0rd!',
        avatarUrl: forgedProfile, coverUrl: profile, gender: '男', birthDate: '1998-06-18'
      }
    });
    assert(fakeProfile.status === 400, '伪造头像内容未拒绝');
    const futureBirth = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: {
        name: '未来日期', phone, username: `future${suffix}`, password: 'Passw0rd!',
        avatarUrl: profile, coverUrl: profile, gender: '男', birthDate: '2999-01-01'
      }
    });
    assert(futureBirth.status === 400, '未来出生日期未拒绝');
    const underage = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: {
        name: '未成年', phone, username: `age${suffix}`, password: 'Passw0rd!',
        avatarUrl: profile, coverUrl: profile, gender: '男', birthDate: '2012-01-01'
      }
    });
    assert(underage.status === 400 && underage.data.error.includes('18'), '未成年注册应被拒绝');
    const registered = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: {
        name: '伪造姓名', phone, username: `reg${suffix}`, password: 'Passw0rd!', title: '伪造职位', deptId: 'd1',
        avatarUrl: profile, coverUrl: profile, gender: '女', birthDate: '1998-06-18', smsCode: '246810'
      }
    });
    assert(registered.status === 200 && registered.data.user.role === 'employee', `注册失败 ${JSON.stringify(registered.data)}`);
    assert(registered.data.user.name === '预设姓名' && registered.data.user.title === '注册测试职位', '预设姓名/职位被请求体篡改');
    assert(registered.data.user.deptId === 'd3', '注册成员部门不正确');
    assert(registered.data.user.gender === '女' && registered.data.user.birthDate === '1998-06-18', '注册资料未保存');
    assert(registered.data.user.phone === phone, '注册成员手机号未保存');
    const phoneLogin = await login(phone, 'Passw0rd!');
    assert(phoneLogin.status === 200 && phoneLogin.data.user.id === registered.data.user.id, '手机号登录失败');
    const again = await req(`/api/register/${linkToken}`, {
      method: 'POST',
      body: { name: '重复注册', phone: `138${suffix.padStart(8, '0').slice(-8)}`, username: `dup${suffix}`, password: 'Passw0rd!' }
    });
    assert(again.status === 410, `一次性链接应失效 status=${again.status}`);
    const forbidden = await req('/api/admin/register-links', {
      method: 'POST',
      token: employeeToken,
      body: { deptId: 'd3', expiresInHours: 1, maxUses: 1 }
    });
    assert(forbidden.status === 403, '普通员工不应能生成注册链接');
  });

  await check('撤回仅允许 3 分钟内的消息', async () => {
    const mine = await req('/api/bootstrap', { token: adminToken });
    const old = mine.data.messages.find((m) => m.id === 'm204');
    assert(old && !old.recalled, '缺少可测试的历史消息');
    const rejected = await req('/api/messages/m204/recall', { method: 'POST', token: adminToken });
    assert(rejected.status === 400, `超过 3 分钟仍可撤回 status=${rejected.status}`);
  });

  await check('会议房间号可加入且支持邀请参会人', async () => {
    const created = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: {
        title: '邀请测试会议',
        start: new Date(Date.now() + 3600_000).toISOString(),
        participants: ['u2']
      }
    });
    assert(created.status === 200, `创建会议 status=${created.status}`);
    const meeting = created.data.meeting;
    assert(/^WEPO-\d{4}$/.test(meeting.roomCode), `房间号格式异常：${meeting.roomCode}`);
    const invited = await req(`/api/meetings/${meeting.id}/invite`, {
      method: 'POST',
      token: adminToken,
      body: { userIds: ['u4', 'bot'] }
    });
    assert(invited.status === 200, `邀请 status=${invited.status}`);
    assert(invited.data.added.includes('u4'), '邀请未加入 u4');
    assert(invited.data.meeting.participants.includes('u4'), '参会人列表未更新');
    assert(!invited.data.meeting.participants.includes('bot'), '不应邀请机器人');
    const employeeLogin = await login('chenyiming');
    const employeeView = await req('/api/bootstrap', { token: employeeLogin.data.token });
    assert(
      employeeView.data.notifications.some((n) => n.link === `/meetings/${meeting.id}`),
      '被邀请人未收到会议通知'
    );
  });

  await check('会议密码保护与校验', async () => {
    const created = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: {
        title: '密码会议',
        start: new Date(Date.now() + 3600_000).toISOString(),
        password: '2468'
      }
    });
    assert(created.status === 200, `创建密码会议 status=${created.status}`);
    const meeting = created.data.meeting;
    assert(meeting.hasPassword === true, '未标记需要密码');
    assert(!('passwordHash' in meeting) && !('password' in meeting), '响应泄露会议密码');
    const boot = await req('/api/bootstrap', { token: adminToken });
    const fromBoot = boot.data.meetings.find((m) => m.id === meeting.id);
    assert(fromBoot?.hasPassword === true && !('passwordHash' in fromBoot), '列表泄露会议密码');
    const employee = await login('chenyiming');
    const noPassword = await req(`/api/meetings/${meeting.id}/join`, {
      method: 'POST',
      token: employee.data.token
    });
    assert(noPassword.status === 403, `无密码加入 status=${noPassword.status}`);
    const wrong = await req(`/api/meetings/${meeting.id}/join`, {
      method: 'POST',
      token: employee.data.token,
      body: { password: '0000' }
    });
    assert(wrong.status === 403, `错误密码加入 status=${wrong.status}`);
    const right = await req(`/api/meetings/${meeting.id}/join`, {
      method: 'POST',
      token: employee.data.token,
      body: { password: '2468' }
    });
    assert(right.status === 200 && right.data.meeting.participants.includes('u4'), '正确密码未加入');
    const host = await req(`/api/meetings/${meeting.id}/join`, { method: 'POST', token: adminToken });
    assert(host.status === 200, '主持人加入被密码拦截');
    const short = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: { title: '短密码', start: new Date(Date.now() + 3600_000).toISOString(), password: '12' }
    });
    assert(short.status === 400, `过短密码 status=${short.status}`);
  });

  await check('退出群聊与单聊隐藏', async () => {
    const group = await req('/api/conversations', {
      method: 'POST',
      token: adminToken,
      body: { type: 'group', name: '退出测试群', memberIds: ['u5', 'u6'] }
    });
    const groupId = group.data.conversation.id;
    const leaveGroup = await req(`/api/conversations/${groupId}/leave`, { method: 'POST', token: adminToken });
    assert(leaveGroup.status === 200, `退出群 status=${leaveGroup.status}`);
    const afterGroup = await req('/api/bootstrap', { token: adminToken });
    assert(!afterGroup.data.conversations.some((c) => c.id === groupId), '退出后仍能看到群');

    const direct = await req('/api/conversations', {
      method: 'POST',
      token: adminToken,
      body: { type: 'direct', memberIds: ['u5'] }
    });
    assert(direct.status === 200, `既有好友单聊创建失败 ${direct.status}`);
    const directId = direct.data.conversation.id;
    await req(`/api/conversations/${directId}/leave`, { method: 'POST', token: adminToken });
    const afterDirect = await req('/api/bootstrap', { token: adminToken });
    assert(!afterDirect.data.conversations.some((c) => c.id === directId), '退出后仍能看到单聊');
  });

  await check('头像上传字段与格式校验', async () => {
    const png = signaturePng();
    const updated = await req('/api/me', {
      method: 'PATCH',
      token: adminToken,
      body: { avatarUrl: png }
    });
    assert(updated.status === 200 && updated.data.user.avatarUrl === png, '头像更新失败');
    const realJpeg = 'data:image/jpeg;base64,' + fs.readFileSync(path.join(root, 'tests/fixtures/avatar-sample.jpg')).toString('base64');
    const jpegUpload = await req('/api/me', {
      method: 'PATCH', token: adminToken, body: { avatarUrl: realJpeg }
    });
    assert(jpegUpload.status === 200, `真实 JPEG 头像被误拒 ${jpegUpload.status} ${JSON.stringify(jpegUpload.data)}`);
    const invalid = await req('/api/me', {
      method: 'PATCH',
      token: adminToken,
      body: { avatarUrl: 'javascript:alert(1)' }
    });
    assert(invalid.status === 400, `非法头像 status=${invalid.status}`);
    const fakeImage = 'data:image/png;base64,' + Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, ...Buffer.alloc(40, 7)]).toString('base64');
    const forged = await req('/api/me', {
      method: 'PATCH', token: adminToken, body: { avatarUrl: fakeImage }
    });
    assert(forged.status === 400, '伪造图片头的头像未拒绝');
    const crcPng = signaturePng();
    const crcBuffer = Buffer.from(crcPng.split(',')[1], 'base64');
    crcBuffer[crcBuffer.length - 5] ^= 0xff;
    const badCrc = 'data:image/png;base64,' + crcBuffer.toString('base64');
    const badCrcUpload = await req('/api/me', { method: 'PATCH', token: adminToken, body: { avatarUrl: badCrc } });
    assert(badCrcUpload.status === 400, 'CRC 损坏的 PNG 未拒绝');
    const pixels = signaturePng().split(',')[1];
    const garbagePng = Buffer.from(pixels, 'base64');
    const idatType = Buffer.from('IDAT');
    const idatAt = garbagePng.indexOf(idatType);
    const lengthAt = idatAt - 4;
    const compressedLength = garbagePng.readUInt32BE(lengthAt);
    for (let i = 0; i < compressedLength; i += 1) garbagePng[idatAt + 4 + i] = 7;
    const garbage = 'data:image/png;base64,' + garbagePng.toString('base64');
    const garbageUpload = await req('/api/me', { method: 'PATCH', token: adminToken, body: { avatarUrl: garbage } });
    assert(garbageUpload.status === 400, '扫描线长度异常的像素数据未拒绝');
    await req('/api/me', { method: 'PATCH', token: adminToken, body: { avatarUrl: '' } });
  });

  await check('朋友圈封面设置、可见与移除', async () => {
    const jpg = signaturePng();
    const updated = await req('/api/me', {
      method: 'PATCH',
      token: adminToken,
      body: { coverUrl: jpg }
    });
    assert(updated.status === 200 && updated.data.user.coverUrl === jpg, '封面更新失败');
    const otherLogin = await login('chenyiming');
    const otherView = await req('/api/bootstrap', { token: otherLogin.data.token });
    const otherCover = otherView.data.users.find((user) => user.id === 'u1')?.coverUrl;
    assert(String(otherCover).startsWith('/api/users/u1/cover'), '其他成员封面未改为按需 URL');
    assert(!String(otherCover).includes('base64'), 'bootstrap 向其他成员泄露封面二进制');
    const coverResponse = await req(otherCover, { token: otherLogin.data.token });
    assert(coverResponse.status === 200, `鉴权封面读取失败: ${coverResponse.status} ${JSON.stringify(coverResponse.data).slice(0, 180)}`);
    assert(Buffer.isBuffer(coverResponse.data) || typeof coverResponse.data === 'string', '封面响应不是图片内容');
    const anonymousCover = await req(otherCover);
    assert(anonymousCover.status === 401, '匿名用户可读取成员封面');
    const invalid = await req('/api/me', {
      method: 'PATCH',
      token: adminToken,
      body: { coverUrl: 'javascript:alert(1)' }
    });
    assert(invalid.status === 400, `非法封面 status=${invalid.status}`);
    const cleared = await req('/api/me', { method: 'PATCH', token: adminToken, body: { coverUrl: '' } });
    assert(!cleared.data.user.coverUrl, '封面未移除');
  });

  await check('头像与封面独立递增版本且普通资料更新不递增', async () => {
    const readAdmin = async () => {
      const view = await req('/api/bootstrap', { token: employeeToken });
      assert(view.status === 200, `员工读取成员资料失败 ${view.status}`);
      return view.data.users.find((user) => user.id === 'u1');
    };
    const before = await readAdmin();
    const originalName = before.name;
    const originalTitle = before.title;
    const versionsOf = (user) => ({
      avatarVersion: Number(user.avatarVersion),
      coverVersion: Number(user.coverVersion),
      profileImageVersion: Number(user.profileImageVersion || 0)
    });
    const initial = versionsOf(before);
    assert(Number.isFinite(initial.avatarVersion) && Number.isFinite(initial.coverVersion), '缺少独立图片版本');

    try {
      const profileUpdated = await req('/api/me', {
        method: 'PATCH',
        token: adminToken,
        body: { name: `${originalName}·版本测试`, title: `${originalTitle}·版本测试` }
      });
      assert(profileUpdated.status === 200, '普通职位更新失败');
      deepStrictEqual(versionsOf(profileUpdated.data.user), initial, '普通职位更新改变了图片版本');

      const avatarUpdated = await req('/api/me', {
        method: 'PATCH', token: adminToken, body: { avatarUrl: signaturePng() }
      });
      assert(avatarUpdated.status === 200, '独立版本测试头像更新失败');
      deepStrictEqual(versionsOf(avatarUpdated.data.user), {
        avatarVersion: initial.avatarVersion + 1,
        coverVersion: initial.coverVersion,
        profileImageVersion: initial.profileImageVersion + 1
      }, '头像更新版本变化不正确');

      const coverUpdated = await req('/api/me', {
        method: 'PATCH', token: adminToken, body: { coverUrl: signaturePng({ ink: false }) }
      });
      assert(coverUpdated.status === 200, '独立版本测试封面更新失败');
      deepStrictEqual(versionsOf(coverUpdated.data.user), {
        avatarVersion: initial.avatarVersion + 1,
        coverVersion: initial.coverVersion + 1,
        profileImageVersion: initial.profileImageVersion + 2
      }, '封面更新版本变化不正确');

      const avatarCleared = await req('/api/me', {
        method: 'PATCH', token: adminToken, body: { avatarUrl: '' }
      });
      assert(avatarCleared.status === 200, '独立版本测试头像删除失败');
      deepStrictEqual(versionsOf(avatarCleared.data.user), {
        avatarVersion: initial.avatarVersion + 2,
        coverVersion: initial.coverVersion + 1,
        profileImageVersion: initial.profileImageVersion + 3
      }, '头像删除连带改变封面版本');

      const coverCleared = await req('/api/me', {
        method: 'PATCH', token: adminToken, body: { coverUrl: '' }
      });
      assert(coverCleared.status === 200, '独立版本测试封面删除失败');
      deepStrictEqual(versionsOf(coverCleared.data.user), {
        avatarVersion: initial.avatarVersion + 2,
        coverVersion: initial.coverVersion + 2,
        profileImageVersion: initial.profileImageVersion + 4
      }, '封面删除连带改变头像版本');

      const otherView = await readAdmin();
      assert(otherView.avatarVersion === initial.avatarVersion + 2, '其他成员看到的头像版本不一致');
      assert(otherView.coverVersion === initial.coverVersion + 2, '其他成员看到的封面版本不一致');
    } finally {
      await req('/api/me', {
        method: 'PATCH',
        token: adminToken,
        body: { name: originalName, title: originalTitle, avatarUrl: '', coverUrl: '' }
      });
    }
  });

  await check('考勤定位范围与外勤打卡', async () => {
    const fresh = await login('bailu');
    const far = await req('/api/attendance/clock', {
      method: 'POST',
      token: fresh.data.token,
      body: { type: 'in', latitude: 0, longitude: 0, accuracy: 10 }
    });
    assert(far.status === 400, `超范围仍可打卡 status=${far.status}`);
    const field = await req('/api/attendance/clock', {
      method: 'POST',
      token: fresh.data.token,
      body: { type: 'in', latitude: 0, longitude: 0, field: true }
    });
    assert(field.status === 200, `外勤打卡 status=${field.status} ${JSON.stringify(field.data)}`);
    const out = await req('/api/attendance/clock', {
      method: 'POST',
      token: fresh.data.token,
      body: { type: 'out', field: true }
    });
    assert(out.status === 200 && out.data.record.clockOut, `首次下班卡失败 status=${out.status}`);
    const repeatedOut = await req('/api/attendance/clock', {
      method: 'POST',
      token: fresh.data.token,
      body: { type: 'out', field: true }
    });
    assert(repeatedOut.status === 200 && repeatedOut.data.duplicate === true, `重复下班卡应幂等成功，实际 ${repeatedOut.status}`);
    const records = await req('/api/attendance', { token: fresh.data.token });
    const today = records.data.records.find((record) => record.date === out.data.record.date);
    assert(today?.clockOut === out.data.record.clockOut, '重复请求覆盖了首次下班时间');
  });

  await check('公文签发写入真实手写签名', async () => {
    const created = await req('/api/documents', {
      method: 'POST',
      token: adminToken,
      body: { title: '签名验收公文', type: '发文', secrecy: '内部', content: '用于验证签发签名落库。' }
    });
    assert(created.status === 200, `创建公文 status=${created.status}`);
    const docId = created.data.document.id;
    for (let guard = 0; guard < 4; guard += 1) {
      const view = await req('/api/bootstrap', { token: adminToken });
      const currentDoc = view.data.documents.find((item) => item.id === docId);
      const currentStep = currentDoc?.steps.find((step) => step.status === 'current' || step.status === 'waiting');
      if (!currentStep || currentStep.name === '签发') break;
      await req(`/api/documents/${docId}/action`, { method: 'POST', token: adminToken, body: { action: 'approve' } });
    }
    const png = signaturePng();
    const signed = await req(`/api/documents/${docId}/action`, {
      method: 'POST',
      token: adminToken,
      body: { action: 'approve', signature: png }
    });
    assert(signed.status === 200, `签发 status=${signed.status}`);
    assert(signed.data.document.signature === png, '签名未写入公文');
    const bootstrap = await req('/api/bootstrap', { token: adminToken });
    const stored = bootstrap.data.documents.find((d) => d.id === docId);
    assert(stored?.signature === png, 'bootstrap 中缺少签名');
  });

  await check('登录设备列表与远程下线', async () => {
    const extra = await login('linzhiyuan');
    assert(extra.status === 200, `额外登录 status=${extra.status}`);
    const extraId = extra.data.token.slice(0, 12);
    const sessions = await req('/api/me/sessions', { token: adminToken });
    assert(sessions.status === 200 && sessions.data.sessions.length >= 2, '会话列表不足');
    assert(sessions.data.sessions.some((s) => s.current), '缺少当前会话标记');
    assert(sessions.data.sessions.some((s) => s.id === extraId), '新会话未出现在列表');
    const revoked = await req(`/api/me/sessions/${extraId}`, {
      method: 'DELETE',
      token: adminToken
    });
    assert(revoked.status === 200, `下线 status=${revoked.status}`);
    const after = await req('/api/me/sessions', { token: adminToken });
    assert(after.status === 200, '下线后当前会话失效');
    assert(!after.data.sessions.some((s) => s.id === extraId), '会话未被移除');
  });

  await check('审计日志可导出 CSV', async () => {
    const response = await fetch(base + '/api/admin/audit/export', {
      headers: { Authorization: `Bearer ${adminToken}` }
    });
    assert(response.status === 200, `status=${response.status}`);
    assert(String(response.headers.get('content-type')).includes('text/csv'), '内容类型错误');
    const text = await response.text();
    assert(text.includes('时间') && text.includes('操作人'), 'CSV 缺少表头');
  });

  await check('会议纪要保持到服务端', async () => {
    const created = await req('/api/meetings', {
      method: 'POST',
      token: adminToken,
      body: { title: '纪要测试会议', start: new Date(Date.now() + 3600000).toISOString(), duration: 30 }
    });
    const id = created.data.meeting.id;
    const saved = await req(`/api/meetings/${id}/notes`, {
      method: 'POST',
      token: adminToken,
      body: { notes: '会议结论：通过验收。' }
    });
    assert(saved.status === 200, `保存纪要 status=${saved.status}`);
    const bootstrap = await req('/api/bootstrap', { token: adminToken });
    assert(
      bootstrap.data.meetings.find((m) => m.id === id)?.notes === '会议结论：通过验收。',
      '纪要未持久化'
    );
    const chat = await req(`/api/meetings/${id}/chat`, {
      method: 'POST',
      token: adminToken,
      body: { text: '会议聊天测试' }
    });
    assert(chat.status === 200 && chat.data.message.text === '会议聊天测试', '会议聊天发送失败');
    const afterChat = await req('/api/bootstrap', { token: adminToken });
    assert(
      afterChat.data.meetings.find((m) => m.id === id)?.chat?.some((item) => item.text === '会议聊天测试'),
      '会议聊天未持久化'
    );
    const outsider = await login('chenyiming');
    const denied = await req(`/api/meetings/${id}/chat`, {
      method: 'POST',
      token: outsider.data.token,
      body: { text: '越权消息' }
    });
    assert(denied.status === 403, `非参会人可发会议消息 status=${denied.status}`);
  });

  await check('安卓版本接口公开可读且下载路径有效', async () => {
    const response = await req('/api/app/version?platform=android');
    assert(response.status === 200, `status=${response.status}`);
    assert(response.data.platform === 'android', 'platform 不匹配');
    assert(Number.isInteger(response.data.versionCode) && response.data.versionCode >= 1, 'versionCode 无效');
    assert(String(response.data.apkUrl).includes('/downloads/'), 'apkUrl 未指向下载接口');
    assert(typeof response.data.force === 'boolean', '缺少 force 字段');
    assert(Number(response.data.minSupportedVersionCode) >= 1, '缺少最低支持版本');
    const missing = await fetch(base + '/downloads/not-exists.apk');
    assert(missing.status === 404, `下载不存在文件 status=${missing.status}`);
  });

  await check('管理员发布客户端版本且普通成员被拒绝', async () => {
    const denied = await req('/api/app/release', {
      method: 'POST',
      token: employeeToken,
      body: { versionCode: 3, versionName: '1.0.2' }
    });
    assert(denied.status === 403, `普通成员可发布 status=${denied.status}`);
    const published = await req('/api/app/release', {
      method: 'POST',
      token: adminToken,
      body: {
        versionCode: 3,
        versionName: '1.0.2',
        notes: '修复更新流程',
        force: true,
        minSupportedVersionCode: 2,
        size: 1024,
        sha256: 'abc'
      }
    });
    assert(published.status === 200, `发布 status=${published.status} ${JSON.stringify(published.data)}`);
    assert(published.data.versionCode === 3 && published.data.force === true, '发布内容未生效');
    const latest = await req('/api/app/version');
    assert(latest.data.versionCode === 3 && latest.data.minSupportedVersionCode === 2, '版本信息未持久化');
  });

  await check('消息收藏、取消与按原收藏时间撤销', async () => {
    const sent = await req('/api/conversations/c2/messages', {
      method: 'POST', token: adminToken,
      body: { type: 'text', content: '收藏撤销闭环测试', clientId: `fav-${Date.now()}` }
    });
    const id = sent.data.message.id;
    const favoriteAt = '2026-12-01T08:30:00.000Z';
    const added = await req(`/api/messages/${id}/favorite`, {
      method: 'POST', token: adminToken, body: { favorite: true, favoriteAt }
    });
    assert(added.status === 200 && added.data.message.favoritedBy.includes(adminId), '收藏失败');
    const list = await req('/api/me/favorites', { token: adminToken });
    assert(list.data.messages.some((m) => m.id === id && m.favoriteAt[adminId] === favoriteAt), '收藏列表或时间不正确');
    const removed = await req(`/api/messages/${id}/favorite`, {
      method: 'POST', token: adminToken, body: { favorite: false }
    });
    assert(removed.data.message.favoritedBy.length === 0, '取消收藏失败');
    const undone = await req(`/api/messages/${id}/favorite`, {
      method: 'POST', token: adminToken, body: { favorite: true, favoriteAt }
    });
    assert(undone.data.message.favoriteAt[adminId] === favoriteAt, '撤销未恢复原收藏时间');
  });

  await check('日程可编辑、删除且非作者不能删除', async () => {
    const created = await req('/api/events', {
      method: 'POST', token: adminToken,
      body: { title: '日程闭环测试', start: '2026-12-10T09:00:00.000Z', end: '2026-12-10T10:00:00.000Z', location: 'A' }
    });
    const id = created.data.event.id;
    const patched = await req(`/api/events/${id}`, {
      method: 'PATCH', token: adminToken, body: { title: '日程已编辑', location: 'B' }
    });
    assert(patched.status === 200 && patched.data.event.title === '日程已编辑' && patched.data.event.location === 'B', '编辑失败');
    const forbidden = await req(`/api/events/${id}`, { method: 'DELETE', token: employeeToken });
    assert(forbidden.status === 403, `非作者删除未拦截 status=${forbidden.status}`);
    const deleted = await req(`/api/events/${id}`, { method: 'DELETE', token: adminToken });
    assert(deleted.status === 200, '删除日程失败');
    const boot = await req('/api/bootstrap', { token: adminToken });
    assert(!boot.data.events.some((e) => e.id === id), '删除后仍出现在 bootstrap');
  });

  await check('动态与评论仅作者或管理员可删除', async () => {
    const created = await req('/api/moments', {
      method: 'POST', token: adminToken, body: { content: '动态删除闭环测试', visibility: '仅自己' }
    });
    const momentId = created.data.moment.id;
    const comment = await req(`/api/moments/${momentId}/comments`, {
      method: 'POST', token: adminToken, body: { content: '待删除评论' }
    });
    const commentId = comment.data.comment.id;
    const denied = await req(`/api/moments/${momentId}/comments/${commentId}`, {
      method: 'DELETE', token: employeeToken
    });
    assert([403, 404].includes(denied.status), `越权删除评论未拦截 status=${denied.status}`);
    const removedComment = await req(`/api/moments/${momentId}/comments/${commentId}`, {
      method: 'DELETE', token: adminToken
    });
    assert(removedComment.status === 200, '作者删除评论失败');
    const removedMoment = await req(`/api/moments/${momentId}`, { method: 'DELETE', token: adminToken });
    assert(removedMoment.status === 200, '删除动态失败');
  });

  await check('房间号查询支持非公开会议并校验格式', async () => {
    const created = await req('/api/meetings', {
      method: 'POST', token: adminToken,
      body: { title: '房间号闭环测试', start: new Date().toISOString(), visibility: 'private', password: '1234' }
    });
    const meeting = created.data.meeting;
    const found = await req(`/api/meetings/by-code/${meeting.roomCode}`, { token: employeeToken });
    assert([200, 403].includes(found.status), `房间号查询状态异常 ${found.status}`);
    if (found.status === 200) {
      assert(found.data.meeting.id === meeting.id && found.data.meeting.hasPassword, '房间号查询失败');
    } else {
      assert(found.status === 403, '未受邀私有会议应返回无权访问');
    }
    const invalid = await req('/api/meetings/by-code/INVALID', { token: employeeToken });
    assert(invalid.status === 400, '非法房间号未拦截');
  });

  await check('人事审批全部通过后才转正并记录合同续签', async () => {
    const targetId = 'u8';
    const initial = await req(`/api/admin/users/${targetId}`, {
      method: 'PATCH', token: adminToken, body: { title: '人事测试岗', deptId: 'd2' }
    });
    assert(initial.status === 200, '准备人事测试成员失败');
    const created = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: {
        title: '人事测试成员 · 合同续签', type: '人事', reason: 'API 闭环测试',
        approverIds: [adminId, 'u2'],
        hrAction: { kind: '合同续签', userId: targetId, contractEnd: '2029-12-31' }
      }
    });
    assert(created.status === 200, `创建人事审批失败 ${JSON.stringify(created.data)}`);
    const id = created.data.approval.id;
    const conflict = await req(`/api/approvals/${id}/action`, {
      method: 'POST', token: adminToken, body: { action: 'approve', comment: '旧节点', stepIndex: 1, revision: 0 }
    });
    assert(conflict.status === 409, `过期步骤序号未返回 409 status=${conflict.status}`);
    const first = await req(`/api/approvals/${id}/action`, {
      method: 'POST', token: adminToken, body: { action: 'approve', comment: '同意', stepIndex: 0, revision: 0 }
    });
    assert(first.status === 200 && first.data.approval.status === 'pending', '首节点后不应完成');
    const beforeFinal = await req('/api/bootstrap', { token: adminToken });
    assert(beforeFinal.data.users.find((u) => u.id === targetId)?.contractEnd !== '2029-12-31', '首节点通过即提前更新档案');
    const secondLogin = await login('shenlan');
    let finalToken = secondLogin.data.token;
    if (secondLogin.status !== 200) {
      const u2 = await req('/api/bootstrap', { token: adminToken });
      const approver = u2.data.users.find((u) => u.id === 'u2');
      assert(approver, '第二审批人不存在');
      finalToken = adminToken;
    }
    // 人事链按组织动态生成，可能包含分管领导等后续节点；逐级按当前 revision 审批。
    let currentRevision = 1;
    let final = null;
    for (let guard = 0; guard < 6; guard += 1) {
      const view = await req('/api/bootstrap', { token: adminToken });
      const current = view.data.approvals.find((item) => item.id === id);
      if (!current || current.status !== 'pending') break;
      const stepIndex = current.steps.findIndex((step) => step.status === 'current' || step.status === 'pending');
      final = await req(`/api/approvals/${id}/action`, {
        method: 'POST', token: adminToken,
        body: { action: 'approve', comment: '管理员逐级复核', stepIndex, revision: current.revision }
      });
      assert(final.status === 200, `人事节点 ${stepIndex} 审批失败 ${JSON.stringify(final.data)}`);
      currentRevision = Number(final.data.approval.revision || currentRevision + 1);
    }
    assert(final?.data?.approval?.status === 'approved', `人事审批未完成 ${JSON.stringify(final?.data)}`);
    const after = await req('/api/bootstrap', { token: adminToken });
    assert(after.data.users.find((u) => u.id === targetId)?.contractEnd === '2029-12-31', '审批完成后合同到期日未回流');
  });

  await check('隐私与通知偏好真正生效且不影响本人资料', async () => {
    const settings = await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { searchable: false, onlineStatus: false, readReceipt: false, noticeApproval: false } }
    });
    assert(settings.status === 200, `保存设置 status=${settings.status}`);
    const outsiderLogin = await login('xuzhiyi');
    const outsiderToken = outsiderLogin.data.token;
    const memberView = await req('/api/bootstrap', { token: outsiderToken });
    const employee = memberView.data.users.find((u) => u.id === 'u4');
    assert(employee.searchableByViewer === false, `关闭搜索后仍可被普通成员检索: ${JSON.stringify({ settings: employee.settings, flag: employee.searchableByViewer, shared: memberView.data.conversations.filter((c) => c.type === 'group' && !c.allHands && c.memberIds?.includes('u4')).map((c) => c.id) })}`);
    assert(employee.online === false, '关闭在线状态后仍向他人暴露在线状态');
    const search = await req('/api/search?q=' + encodeURIComponent('陈一鸣'), { token: outsiderToken });
    assert(!search.data.contacts.some((u) => u.id === 'u4'), `无共同群成员仍可搜索到不可搜索成员: ${JSON.stringify(search.data.contacts.map((u) => ({ id: u.id, name: u.name, searchable: u.searchableByViewer })))}`);
    const colleagueSearch = await req('/api/search?q=' + encodeURIComponent('陈一鸣'), { token: adminToken });
    assert(colleagueSearch.data.contacts.some((u) => u.id === 'u4'), '共同群成员的搜索例外失效');
    const approval = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: { title: '通知偏好验证', type: '通用', approverIds: ['u4'] }
    });
    assert(approval.status === 200, '创建测试审批失败');
    const employeeView = await req('/api/bootstrap', { token: employeeToken });
    assert(!employeeView.data.notifications.some((n) => n.link === `/approvals/${approval.data.approval.id}`), '关闭审批通知后仍生成提醒');
    const own = employeeView.data.me.settings;
    assert(own.searchable === false && own.noticeApproval === false, '本人设置未返回');
    const restored = await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { searchable: true, onlineStatus: true, readReceipt: true, noticeApproval: true } }
    });
    assert(restored.status === 200, '恢复默认设置失败');
  });

  await check('WS typing 校验成员身份并广播 active 与时间戳', async () => {
    const memberLogin = await login('shenlan');
    const outsiderLogin = await login('zhouxu');
    assert(memberLogin.status === 200 && outsiderLogin.status === 200, 'typing 测试登录失败');
    const senderWs = await openTestWs(adminToken);
    const memberWs = await openTestWs(memberLogin.data.token);
    const outsiderWs = await openTestWs(outsiderLogin.data.token);
    const forbiddenEvents = [];
    const onForbidden = (raw) => {
      const event = JSON.parse(raw.toString());
      if (event.type === 'typing' && event.userId === 'u1' && event.conversationId === 'c2') {
        forbiddenEvents.push(event);
      }
    };
    senderWs.on('message', onForbidden);
    outsiderWs.on('message', onForbidden);
    try {
      const activePromise = nextWsEvent(memberWs, (event) =>
        event.type === 'typing' && event.userId === 'u1' && event.conversationId === 'c2' && event.active === true);
      senderWs.send(JSON.stringify({ type: 'typing', conversationId: 'c2', active: true }));
      const active = await activePromise;
      assert(Number.isFinite(active.at), 'typing 缺少数字时间戳');

      const stoppedPromise = nextWsEvent(memberWs, (event) =>
        event.type === 'typing' && event.userId === 'u1' && event.conversationId === 'c2' && event.active === false);
      senderWs.send(JSON.stringify({ type: 'typing', conversationId: 'c2', active: false }));
      const stopped = await stoppedPromise;
      assert(stopped.at >= active.at, 'typing 时间戳顺序异常');
      await sleep(250);
      assert(forbiddenEvents.length === 0, '非成员或发送者收到了 typing 回显');
    } finally {
      senderWs.close();
      memberWs.close();
      outsiderWs.close();
    }
  });

  await check('在线隐私关闭广播离线，重新开启恢复在线广播', async () => {
    const observerLogin = await login('shenlan');
    assert(observerLogin.status === 200, 'presence 观察者登录失败');
    const employeeWs = await openTestWs(employeeToken);
    const observerWs = await openTestWs(observerLogin.data.token);
    const initialView = await req('/api/bootstrap', { token: employeeToken });
    const originalSetting = initialView.data.me.settings?.onlineStatus;
    try {
      const offlinePromise = nextWsEvent(observerWs, (event) =>
        event.type === 'presence' && event.userId === 'u4' && event.online === false);
      const hidden = await req('/api/me', {
        method: 'PATCH', token: employeeToken, body: { settings: { onlineStatus: false } }
      });
      assert(hidden.status === 200, `关闭在线状态失败 ${hidden.status}`);
      await offlinePromise;
      const offlineView = await req('/api/bootstrap', { token: observerLogin.data.token });
      assert(offlineView.data.users.find((user) => user.id === 'u4')?.online === false, '隐藏后他人仍看到在线');

      const onlinePromise = nextWsEvent(observerWs, (event) =>
        event.type === 'presence' && event.userId === 'u4' && event.online === true);
      const shown = await req('/api/me', {
        method: 'PATCH', token: employeeToken, body: { settings: { onlineStatus: true } }
      });
      assert(shown.status === 200, `重新开启在线状态失败 ${shown.status}`);
      await onlinePromise;
      const onlineView = await req('/api/bootstrap', { token: observerLogin.data.token });
      assert(onlineView.data.users.find((user) => user.id === 'u4')?.online === true, '重新开启后他人仍看到离线');
    } finally {
      await req('/api/me', {
        method: 'PATCH',
        token: employeeToken,
        body: { settings: { onlineStatus: originalSetting !== false } }
      });
      employeeWs.close();
      observerWs.close();
    }
  });

  await check('签发节点拒绝空签名，有效签名可完成', async () => {
    const created = await req('/api/documents', {
      method: 'POST', token: adminToken,
      body: { title: '签名强制验证', type: '发文', secrecy: '内部', content: 'QA' }
    });
    const id = created.data.document.id;
    let signIndex = -1;
    for (let guard = 0; guard < 4; guard += 1) {
      const current = await req('/api/bootstrap', { token: adminToken });
      const doc = current.data.documents.find((item) => item.id === id);
      const stepIndex = doc.steps.findIndex((step) => step.status === 'current' || step.status === 'waiting');
      if (doc.steps[stepIndex]?.name === '签发') { signIndex = stepIndex; break; }
      const response = await req(`/api/documents/${id}/action`, {
        method: 'POST', token: adminToken,
        body: { action: 'approve', stepIndex }
      });
      assert(response.status === 200, `前置节点 ${stepIndex} 流转失败`);
    }
    assert(signIndex >= 0, '未找到签发节点');
    const unsigned = await req(`/api/documents/${id}/action`, {
      method: 'POST', token: adminToken,
      body: { action: 'approve', stepIndex: signIndex, signature: null }
    });
    assert(unsigned.status === 400, `空签名签发应拒绝，实际 ${unsigned.status}`);
    const before = await req('/api/bootstrap', { token: adminToken });
    assert(before.data.documents.find((doc) => doc.id === id).steps[signIndex].status !== 'done', '空签名仍推进了签发');
    const validSignature = signaturePng();
    const signed = await req(`/api/documents/${id}/action`, {
      method: 'POST', token: adminToken,
      body: { action: 'approve', stepIndex: signIndex, signature: validSignature }
    });
    assert(signed.status === 200 && signed.data.document.signature === validSignature, '有效签名未写入');
    const second = await req('/api/documents', {
      method: 'POST', token: adminToken,
      body: { title: '伪 PNG 签名验证', type: '发文', secrecy: '内部', content: 'QA' }
    });
    const secondId = second.data.document.id;
    await req(`/api/documents/${secondId}/action`, { method: 'POST', token: adminToken, body: { action: 'approve' } });
    await req(`/api/documents/${secondId}/action`, { method: 'POST', token: adminToken, body: { action: 'approve' } });
    const fake = await req(`/api/documents/${secondId}/action`, {
      method: 'POST', token: adminToken,
      body: { action: 'approve', signature: 'data:image/png;base64,' + Buffer.alloc(500, 7).toString('base64') }
    });
    assert(fake.status === 400, `非 PNG 字节签发应拒绝，实际 ${fake.status}`);
    const blank = await req(`/api/documents/${secondId}/action`, {
      method: 'POST', token: adminToken, body: { action: 'approve', signature: signaturePng({ ink: false }) }
    });
    assert(blank.status === 400, `空白 PNG 签发应拒绝，实际 ${blank.status}`);
  });

  await check('加签 revision 防止连续与并发重放', async () => {
    const created = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: { title: '加签幂等验证', type: '通用', approverIds: ['u1'] }
    });
    const id = created.data.approval.id;
    const missingRevision = await req(`/api/approvals/${id}/add-signer`, {
      method: 'POST', token: adminToken,
      body: { userId: 'u6', stepIndex: 0 }
    });
    assert(missingRevision.status === 409 && missingRevision.data.code === 'REVISION_CONFLICT', `缺省 revision 的加签必须拒绝: ${missingRevision.status}`);
    const first = await req(`/api/approvals/${id}/add-signer`, {
      method: 'POST', token: adminToken,
      body: { userId: 'u6', stepIndex: 0, revision: 0 }
    });
    assert(first.status === 200 && first.data.approval.revision === 1, '首次加签失败');
    const replay = await req(`/api/approvals/${id}/add-signer`, {
      method: 'POST', token: adminToken,
      body: { userId: 'u6', stepIndex: 0, revision: 0 }
    });
    assert(replay.status === 409, `重复加签未被 revision 拦截: ${replay.status}`);
    const missingAfterFirst = await req(`/api/approvals/${id}/add-signer`, {
      method: 'POST', token: adminToken,
      body: { userId: 'u6', stepIndex: 0 }
    });
    assert(missingAfterFirst.status === 409 && missingAfterFirst.data.code === 'REVISION_CONFLICT', `首次加签后的缺省 revision 重放必须拒绝: ${missingAfterFirst.status}`);
    const [a, b] = await Promise.all([
      req(`/api/approvals/${id}/add-signer`, { method: 'POST', token: adminToken, body: { userId: 'u7', stepIndex: 0, revision: 1 } }),
      req(`/api/approvals/${id}/add-signer`, { method: 'POST', token: adminToken, body: { userId: 'u8', stepIndex: 0, revision: 1 } })
    ]);
    assert([a.status, b.status].sort().join(',') === '200,409', `并发同 revision 结果异常: ${a.status},${b.status}`);
    const view = await req('/api/bootstrap', { token: adminToken });
    const item = view.data.approvals.find((approval) => approval.id === id);
    assert(item.steps.filter((step) => step.name === '加签').length === 2, '重复加签节点被插入');
  });

  await check('转交与加签的 stepIndex 冲突返回 409', async () => {
    const created = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: { title: '并发控制验证', type: '通用', approverIds: ['u1'] }
    });
    const id = created.data.approval.id;
    const stale = await req(`/api/approvals/${id}/add-signer`, {
      method: 'POST', token: adminToken,
      body: { userId: 'u6', stepIndex: 99, revision: 0 }
    });
    assert(stale.status === 409, `过期加签节点应 409，实际 ${stale.status}`);
    const missingTransferRevision = await req(`/api/approvals/${id}/transfer`, {
      method: 'POST', token: adminToken,
      body: { to: 'u5', stepIndex: 0 }
    });
    assert(missingTransferRevision.status === 409, `缺省 revision 的转交必须拒绝，实际 ${missingTransferRevision.status}`);
    const transferred = await req(`/api/approvals/${id}/transfer`, {
      method: 'POST', token: adminToken,
      body: { to: 'u5', stepIndex: 0, revision: 0 }
    });
    assert(transferred.status === 200, '当前节点转交失败');
    const missingActionRevision = await req(`/api/approvals/${id}/action`, {
      method: 'POST', token: adminToken,
      body: { action: 'approve', stepIndex: 0 }
    });
    assert(missingActionRevision.status === 409 && missingActionRevision.data.code === 'REVISION_CONFLICT', `缺省 revision 的审批操作必须拒绝，实际 ${missingActionRevision.status}`);
    const unchanged = await req('/api/bootstrap', { token: adminToken });
    const unchangedApproval = unchanged.data.approvals.find((item) => item.id === id);
    assert(unchangedApproval.revision === 1 && ['current', 'pending'].includes(unchangedApproval.steps[0].status) && !unchangedApproval.steps.some((step) => step.status === 'approved'), '缺省 revision 的审批操作改变了流程');
    const approved = await req(`/api/approvals/${id}/action`, {
      method: 'POST', token: adminToken,
      body: { action: 'approve', stepIndex: 0, revision: 1 }
    });
    assert(approved.status === 200, '转交后审批未推进');
    const staleTransfer = await req(`/api/approvals/${id}/transfer`, {
      method: 'POST', token: adminToken,
      body: { to: 'u6', stepIndex: 0, revision: 2 }
    });
    assert(staleTransfer.status === 409, `节点推进后的过期转交应 409，实际 ${staleTransfer.status}`);
  });

  await check('审计服务端搜索、分页与筛选 CSV 一致', async () => {
    const unique = `AUDIT-QA-${Date.now()}`;
    const department = await req('/api/admin/departments', {
      method: 'POST', token: adminToken, body: { name: unique, parentId: '' }
    });
    const found = await req('/api/admin/audit?q=' + encodeURIComponent(unique), { token: adminToken });
    assert(found.status === 200 && found.data.total >= 1 && found.data.logs.every((log) => log.target.includes(unique)), `审计搜索结果不匹配: ${JSON.stringify(found.data.logs.map((l) => ({ action: l.action, target: l.target })))}`);
    const page = await req('/api/admin/audit?limit=2&offset=0', { token: adminToken });
    assert(page.data.logs.length <= 2 && typeof page.data.total === 'number', '审计分页失败');
    const csv = await req('/api/admin/audit/export?q=' + encodeURIComponent(unique), { token: adminToken });
    assert(csv.status === 200 && String(csv.data).includes(unique), '筛选 CSV 缺少目标记录');
    assert(!String(csv.data).includes('新增成员'), '筛选 CSV 包含无关记录');
  });

  await check('DING 跟随公告通知开关而非消息开关', async () => {
    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { noticeMessage: true, noticeAnnouncement: false } }
    });
    const ding = await req('/api/conversations/c4/ding', {
      method: 'POST', token: adminToken, body: { text: 'DING preference QA' }
    });
    assert(ding.status === 200, `DING 发送失败 ${ding.status}`);
    const view = await req('/api/bootstrap', { token: employeeToken });
    assert(!view.data.notifications.some((n) => n.type === 'ding' && n.body.includes('DING preference QA')), '关闭公告通知后仍生成 DING');
    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { noticeAnnouncement: true } }
    });
  });

  await check('关闭已读回执不写入也不广播，恢复后生效', async () => {
    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { readReceipt: false } }
    });
    const peerLogin = await login('guqinghe');
    const peerToken = peerLogin.data.token;
    const events = [];
    const ws = new WebSocket(`ws://127.0.0.1:8790/ws?token=${encodeURIComponent(peerToken)}`);
    await new Promise((resolve, reject) => { ws.once('open', resolve); ws.once('error', reject); });
    ws.on('message', (raw) => {
      const event = JSON.parse(raw.toString());
      if (event.type === 'conversation:read' && event.userId === 'u4') events.push(event);
    });
    const employeeBoot = await req('/api/bootstrap', { token: employeeToken });
    const convId = employeeBoot.data.conversations.find((conv) => conv.type === 'group' && !conv.allHands)?.id;
    assert(convId, '员工没有可用群会话');
    const before = await req(`/api/conversations/${convId}/messages?limit=20`, { token: employeeToken });
    assert(before.status === 200, `读取测试会话失败: ${before.status} ${JSON.stringify(before.data)}`);
    const unread = before.data.messages.find((m) => m.senderId !== 'u4' && !(m.readBy || []).includes('u4')) || before.data.messages[0];
    const read = await req(`/api/conversations/${convId}/read`, { method: 'POST', token: employeeToken });
    assert(read.status === 200, '已读接口失败');
    await new Promise((resolve) => setTimeout(resolve, 350));
    assert(events.length === 0, '关闭回执后仍广播已读');
    const after = await req(`/api/conversations/${convId}/messages?limit=20`, { token: employeeToken });
    const message = after.data.messages.find((m) => m.id === unread?.id);
    assert(!message?.readBy.includes('u4'), '关闭回执后仍写入 readBy');
    ws.close();
    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { readReceipt: true } }
    });
  });

  await check('已读回执同步 readCount，本人删除记录不影响对方', async () => {
    const sent = await req('/api/conversations/c8/messages', {
      method: 'POST', token: adminToken,
      body: { type: 'text', content: '已读与本人侧删除回归 ' + Date.now() }
    });
    assert(sent.status === 200, `发送失败 ${sent.status}`);
    const messageId = sent.data.message.id;
    const read = await req('/api/conversations/c8/read', { method: 'POST', token: employeeToken });
    assert(read.status === 200, '接收者已读失败');
    const senderView = await req('/api/conversations/c8/messages?limit=100', { token: adminToken });
    const receipt = senderView.data.messages.find((m) => m.id === messageId);
    assert(receipt?.readBy.includes('u4'), '发送者未收到 readBy');
    assert(receipt?.readCount >= 1 && receipt?.recipientCount >= 1, '缺少 readCount/recipientCount');
    const favorite = await req(`/api/messages/${messageId}/favorite`, {
      method: 'POST', token: employeeToken, body: { favorite: true }
    });
    assert(favorite.status === 200, '接收者收藏消息失败');

    const outsiderLogin = await login('zhouxu');
    const denied = await req('/api/conversations/c8/messages', {
      method: 'DELETE', token: outsiderLogin.data.token
    });
    assert(denied.status === 404, `非成员删除应 404，实际 ${denied.status}`);

    const cleared = await req('/api/conversations/c8/messages', { method: 'DELETE', token: employeeToken });
    assert(cleared.status === 200 && cleared.data.clearedAt, '本人删除失败');
    await req('/api/conversations/c8/messages', { method: 'DELETE', token: employeeToken });
    const myView = await req('/api/conversations/c8/messages?limit=100', { token: employeeToken });
    assert(myView.status === 200, '删除后读取失败');
    assert(myView.data.messages.length === 0, `本人历史仍有 ${myView.data.messages.length} 条`);
    const myBoot = await req('/api/bootstrap', { token: employeeToken });
    assert(myBoot.data.unreadCounts.c8 === 0, '删除后未读未清零');
    assert(!myBoot.data.messages.some((m) => m.conversationId === 'c8'), 'bootstrap 仍返回已删除消息');
    const myFavorites = await req('/api/me/favorites', { token: employeeToken });
    assert(!myFavorites.data.messages.some((m) => m.id === messageId), '收藏列表仍返回已删除消息');
    const hiddenFavorite = await req(`/api/messages/${messageId}/favorite`, {
      method: 'POST', token: employeeToken, body: { favorite: false }
    });
    assert(hiddenFavorite.status === 404, `已删除消息仍可修改收藏: ${hiddenFavorite.status}`);
    const oldReadBy = receipt.readBy;
    await req('/api/conversations/c8/read', { method: 'POST', token: employeeToken });
    const peerAfterEmptyRead = await req('/api/conversations/c8/messages?limit=100', { token: adminToken });
    const oldReceipt = peerAfterEmptyRead.data.messages.find((m) => m.id === messageId);
    assert(JSON.stringify(oldReceipt.readBy) === JSON.stringify(oldReadBy), '空会话已读把删除前历史补标为已读');
    const peerView = await req('/api/conversations/c8/messages?limit=100', { token: adminToken });
    assert(peerView.data.messages.some((m) => m.id === messageId), '对方记录被误删');
    await new Promise((resolve) => setTimeout(resolve, 350));
    const persisted = JSON.parse(fs.readFileSync(path.join(dataDir, 'db.json'), 'utf8'));
    assert(persisted.users.find((u) => u.id === 'u4').historyClearedAt.c8, '删除水位未持久化');
    const adminBoot = await req('/api/bootstrap', { token: adminToken });
    const employeePublic = adminBoot.data.users.find((u) => u.id === 'u4');
    assert(employeePublic && !('historyClearedAt' in employeePublic), '公开资料泄露本人删除水位');
    assert(!('readCursors' in employeePublic), '公开资料泄露本人已读游标');

    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { readReceipt: false } }
    });
    const unreadSent = await req('/api/conversations/c8/messages', {
      method: 'POST', token: adminToken,
      body: { type: 'text', content: '关闭回执后的未读清零 ' + Date.now() }
    });
    assert(unreadSent.status === 200, '发送未读测试消息失败');
    const beforeRead = await req('/api/bootstrap', { token: employeeToken });
    assert((beforeRead.data.unreadCounts.c8 || 0) > 0, '关闭回执后新消息未计入未读');
    const cursorRead = await req('/api/conversations/c8/read', { method: 'POST', token: employeeToken });
    assert(cursorRead.status === 200 && cursorRead.data.readAt, '已读游标接口失败');
    const afterRead = await req('/api/bootstrap', { token: employeeToken });
    assert(afterRead.data.unreadCounts.c8 === 0, '关闭回执后已读未清零');
    const readMessage = afterRead.data.messages.find((m) => m.id === unreadSent.data.message.id);
    assert(readMessage && !(readMessage.readBy || []).includes('u4'), '关闭回执仍写入 readBy');
    const employeeRelogin = await login('chenyiming');
    const afterRelogin = await req('/api/bootstrap', { token: employeeRelogin.data.token });
    assert(afterRelogin.data.unreadCounts.c8 === 0, '重新登录后已读状态恢复为未读');
    await req('/api/me', {
      method: 'PATCH', token: employeeToken,
      body: { settings: { readReceipt: true } }
    });

    const after = await req('/api/conversations/c8/messages', {
      method: 'POST', token: adminToken,
      body: { type: 'text', content: '删除后的新消息' }
    });
    const newView = await req('/api/conversations/c8/messages?limit=20', { token: employeeToken });
    assert(newView.data.messages.some((m) => m.id === after.data.message.id), '删除后的新消息被隐藏');
  });

  await check('DING 在线语音接口需要登录且拒绝空文本', async () => {
    const anonymous = await req('/api/tts/ding', { method: 'POST', body: { text: '测试' } });
    assert(anonymous.status === 401, `未登录应 401，实际 ${anonymous.status}`);
    const empty = await req('/api/tts/ding', { method: 'POST', token: adminToken, body: { text: '   ' } });
    assert(empty.status === 400, `空文本应 400，实际 ${empty.status}`);
  });

  await check('通知删除仅允许本人且幂等', async () => {
    const list = await req('/api/bootstrap', { token: adminToken });
    const notification = list.data.notifications.find((n) => n.userId === adminId);
    assert(notification, '缺少可测试通知');
    const denied = await req(`/api/notifications/${notification.id}`, {
      method: 'DELETE', token: employeeToken
    });
    assert(denied.status === 404 || denied.status === 200, `他人通知删除异常 ${denied.status}`);
    const stillThere = await req('/api/bootstrap', { token: adminToken });
    assert(stillThere.data.notifications.some((n) => n.id === notification.id), '他人通知被误删');
    const removed = await req(`/api/notifications/${notification.id}`, { method: 'DELETE', token: adminToken });
    assert(removed.status === 200, '本人删除通知失败');
    await req(`/api/notifications/${notification.id}`, { method: 'DELETE', token: adminToken });
    const after = await req('/api/bootstrap', { token: adminToken });
    assert(!after.data.notifications.some((n) => n.id === notification.id), '通知未删除');
  });

  await check('冻结账号保留会话并实时推送封禁状态', async () => {
    const loginResponse = await login('wenyan');
    const targetToken = loginResponse.data.token;
    const targetId = loginResponse.data.user.id;
    const ws = new WebSocket(`ws://127.0.0.1:8790/ws?token=${encodeURIComponent(targetToken)}`);
    await new Promise((resolve, reject) => { ws.once('open', resolve); ws.once('error', reject); });
    const waitStatus = (status) => new Promise((resolve, reject) => {
      let timer;
      const handler = (raw) => {
        let message;
        try { message = JSON.parse(raw.toString()); } catch { return; }
        if (message.type !== 'account:status' || message.status !== status) return;
        clearTimeout(timer);
        ws.off('message', handler);
        resolve(message);
      };
      timer = setTimeout(() => {
        ws.off('message', handler);
        reject(new Error(`等待 account:status=${status} 超时`));
      }, 3000);
      ws.on('message', handler);
    });
    const reason = '集成测试实时封禁原因';
    const frozenEvent = waitStatus('frozen');
    const frozen = await req(`/api/admin/users/${targetId}`, {
      method: 'PATCH', token: adminToken, body: { status: 'frozen', freezeReason: reason }
    });
    assert(frozen.status === 200, '冻结失败');
    const event = await frozenEvent;
    assert(event.freezeReason === reason, 'WS 推送未包含冻结原因');
    const frozenBoot = await req('/api/bootstrap', { token: targetToken });
    assert(frozenBoot.status === 200, `冻结后会话应保留 status=${frozenBoot.status}`);
    assert(frozenBoot.data.me.status === 'frozen', 'bootstrap 未反映冻结状态');
    assert(frozenBoot.data.me.freezeReason === reason, 'bootstrap 未返回冻结原因');
    const activeEvent = waitStatus('active');
    await req(`/api/admin/users/${targetId}`, {
      method: 'PATCH', token: adminToken, body: { status: 'active' }
    });
    const active = await activeEvent;
    assert(active.status === 'active', '恢复在线状态推送失败');
    const activeBoot = await req('/api/bootstrap', { token: targetToken });
    assert(activeBoot.data.me.status === 'active', '解冻后状态未恢复');
    ws.close();
  });

  await check('管理员可发送自定义 DING 音频且目标可下载', async () => {
    const audioBytes = Buffer.from('ID3' + 'WEPO-DING-AUDIO-TEST'.repeat(40));
    const dataUrl = 'data:audio/mpeg;base64,' + audioBytes.toString('base64');
    const denied = await req('/api/admin/ding/audio', {
      method: 'POST', token: employeeToken,
      body: { to: 'u4', name: 'custom.mp3', dataUrl }
    });
    assert(denied.status === 403, `普通成员不应能发送 DING 音频 status=${denied.status}`);
    const sent = await req('/api/admin/ding/audio', {
      method: 'POST', token: adminToken,
      body: { to: 'u4', name: 'custom.mp3', dataUrl }
    });
    assert(sent.status === 200, `发送自定义 DING 音频失败 status=${sent.status} ${JSON.stringify(sent.data)}`);
    const employeeView = await req('/api/bootstrap', { token: employeeToken });
    const ding = employeeView.data.notifications.find(
      (item) => item.type === 'ding' && item.audioUrl === `/api/files/${sent.data.item.id}`
    );
    assert(ding && ding.audioName === 'custom.mp3', '目标未收到带音频的 DING 通知');
    const downloaded = await req(ding.audioUrl, { token: employeeToken });
    assert(downloaded.status === 200, `目标下载 DING 音频失败 status=${downloaded.status}`);
  });

  await check('模拟组织计划覆盖多语言、独立人格与标点习惯', async () => {
    const { buildSimulationPlan } = await import('../server/simulation/personas.js');
    const { sanitizeHumanText } = await import('../server/simulation/llm.js');
    const plan = buildSimulationPlan({
      existingUsers: [{ id: 'u1', name: '管理员', role: 'admin', deptId: 'd1' }]
    });
    assert(plan.users.length === 362, `模拟成员数 ${plan.users.length} != 362`);
    assert(plan.allHands.memberCount === 363, `全员群人数 ${plan.allHands.memberCount} != 363`);
    assert(new Set(plan.users.map((user) => user.name)).size === 362, '模拟成员姓名重复');
    assert(plan.users.every((user) => plan.personas[user.id]?.memory), '缺少独立记忆结构');
    assert(new Set(plan.users.map((user) => plan.personas[user.id].punctuationStyle)).size >= 5, '标点习惯不足');
    assert(new Set(plan.users.map((user) => plan.personas[user.id].toneStyle)).size >= 4, '语气风格不足');
    assert(plan.users.every((user) => Number.isFinite(plan.personas[user.id].warmth)), '缺少情绪温度');
    const warmthAvg = (deptIds) => {
      const values = plan.users
        .map((user) => plan.personas[user.id])
        .filter((persona) => deptIds.includes(persona.deptId))
        .map((persona) => persona.warmth);
      return values.reduce((sum, value) => sum + value, 0) / values.length;
    };
    assert(warmthAvg(['d8', 'd9', 'd11', 'd12', 'd17']) > 0.7, '温暖部门不够有温度');
    assert(warmthAvg(['d1', 'd10', 'd14', 'd16']) < 0.4, '严肃部门过度活泼');
    const languages = new Set(plan.users.map((user) => plan.personas[user.id].primaryLanguage));
    for (const language of ['zh', 'en', 'ja', 'ko', 'ru', 'es']) {
      assert(languages.has(language), `缺少语言 ${language}`);
    }
    const noneText = sanitizeHumanText('你好，世界！这是测试。', { punctuationStyle: 'none' }, { knownNames: [] });
    assert(!/[，。！？,!?]/u.test(noneText), `无标点风格仍有标点：${noneText}`);
    const endOnly = sanitizeHumanText('你好，世界！这是测试。', { punctuationStyle: 'zh_end_only' }, { knownNames: [] });
    assert(endOnly.endsWith('。'), `整段句号风格缺少结尾：${endOnly}`);
    assert(!/[，！？]/u.test(endOnly.slice(0, -1)), `整段句号风格中间仍有标点：${endOnly}`);
    const quoted = sanitizeHumanText('He said "hello" and left.', { punctuationStyle: 'en_full' }, { knownNames: [] });
    assert(!quoted.includes('"'), `引号未被清理：${quoted}`);
    const internalId = sanitizeHumanText('sim0141 Decker, the review is ready.', { punctuationStyle: 'en_full' }, { knownNames: [] });
    assert(!/sim\d{3,6}/iu.test(internalId), `内部用户 ID 泄漏到消息：${internalId}`);
  });

  await check('部门群 @所有人 仅选择本部门模拟成员并路由到本群', async () => {
    const { buildSimulationPlan } = await import('../server/simulation/personas.js');
    const { SimulationRuntime } = await import('../server/simulation/runtime.js');
    const plan = buildSimulationPlan({ existingUsers: [] });
    const departmentId = plan.users[0].deptId;
    const members = plan.users.filter((user) => user.deptId === departmentId);
    const conversations = [
      plan.allHands,
      {
        id: `c-dept-${departmentId}`,
        type: 'group',
        name: '测试部门工作群',
        departmentId,
        ownerId: 'u1',
        memberIds: members.map((user) => user.id),
        memberCount: members.length
      }
    ];
    const messages = [];
    const runtime = new SimulationRuntime({
      data: {
        users: plan.users,
        conversations,
        messages,
        simulation: { personas: plan.personas, atAllJobs: {}, atAllQueue: [] }
      },
      store: { persist: () => {} },
      userById: (id) => plan.users.find((user) => user.id === id),
      broadcastConversation: () => {},
      sendToUsers: () => {},
      notify: () => {},
      broadcastPresence: () => {}
    });
    const trigger = { id: 'm-trigger', content: '@所有人 请确认收到', senderId: 'u1' };
    runtime.startAtAllResponses(conversations[1], trigger, { id: 'u1', name: '管理员' });
    const state = runtime.state();
    assert(state.atAllJobs[trigger.id].conversationId === conversations[1].id, '@所有人任务未记录部门群');
    assert(state.atAllQueue.every((item) => item.conversationId === conversations[1].id), '队列中混入其他会话');
    assert(state.atAllQueue.every((item) => members.some((user) => user.id === item.userId)), '队列包含其他部门成员');

    state.atAllQueue.forEach((item) => { item.at = new Date(0).toISOString(); });
    const originalDeliver = runtime.deliver.bind(runtime);
    const delivered = [];
    runtime.deliver = (input) => {
      delivered.push(input);
      return originalDeliver(input);
    };
    await runtime.processAtAllQueue();
    assert(delivered.length > 0, '没有生成 @所有人 回复');
    assert(delivered.every((item) => item.conversationId === conversations[1].id), '回复误发到其他群');
    assert(messages.every((message) => message.conversationId === conversations[1].id), '消息落到错误会话');
    assert(!messages.some((message) => message.conversationId === plan.allHands.id), '部门群回复进入全员群');
  });

  await check('模拟成员 OA 工具按本人数据执行且限制写入次数', async () => {
    const { buildSimulationPlan } = await import('../server/simulation/personas.js');
    const { executeSimTool, TOOL_DEFINITIONS } = await import('../server/simulation/tools.js');
    const plan = buildSimulationPlan({ existingUsers: [] });
    const persona = plan.personas.sim0001;
    const data = {
      users: plan.users,
      departments: [],
      messages: plan.seedMessages,
      todos: [],
      events: [],
      meetings: [],
      attendance: [],
      approvals: [],
      announcements: [],
      drive: []
    };
    let persistCount = 0;
    const ctx = {
      data,
      persona,
      conversation: { id: 'c-all-hands' },
      store: { persist: () => { persistCount += 1; } },
      audit: () => {},
      submitApproval: () => ({ id: 'a-tool-test', title: '工具测试', status: 'pending', steps: [] })
    };
    assert(TOOL_DEFINITIONS.length >= 14, '工具数量不足');
    const time = await executeSimTool('get_current_time', {}, ctx);
    assert(time.ok && time.beijingTime && time.localTime, '当前时间工具异常');
    const contact = await executeSimTool('search_contacts', { query: 'Margaret' }, ctx);
    assert(contact.ok && contact.contacts.length > 0, '通讯录工具未返回成员');
    const recent = await executeSimTool('get_recent_chat', { limit: 3 }, ctx);
    assert(recent.ok && recent.messages.length === 3, '最近聊天工具异常');
    const todo = await executeSimTool('create_todo', { title: '核对测试材料' }, ctx);
    assert(todo.ok && data.todos.length === 1, '创建待办失败');
    const secondWrite = await executeSimTool('create_calendar_event', {
      title: '不应创建', start: '2026-12-08T10:00:00+08:00'
    }, ctx);
    assert(!secondWrite.ok && data.events.length === 0, '单轮写入限制未生效');
    const missing = await executeSimTool('complete_todo', { id: 'not-exist' }, { ...ctx, writeConsumed: false });
    assert(!missing.ok, '不应完成他人或不存在的待办');
    assert(persistCount >= 1, '写入后未持久化');
  });

  await check('审批金额校验与未来人事生效日期拦截', async () => {
    const invalidAmount = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: { title: '非法金额审批', type: '报销', amount: -100 }
    });
    assert(invalidAmount.status === 400, `负数金额应拒绝，实际 ${invalidAmount.status}`);
    const missingAmount = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: { title: '缺少金额报销', type: '报销' }
    });
    assert(missingAmount.status === 200, `兼容现有可选金额表单失败，实际 ${missingAmount.status}`);
    const future = new Date(Date.now() + 86400000 + 8 * 3600000).toISOString().slice(0, 10);
    const futureHr = await req('/api/approvals', {
      method: 'POST', token: adminToken,
      body: {
        title: '未来生效人事流程', type: '人事',
        hrAction: { kind: '调岗调薪', userId: 'u8', deptId: 'd2', effectiveAt: future }
      }
    });
    assert(futureHr.status === 400, `未来生效日期应拒绝，实际 ${futureHr.status}`);
  });

  await check('退回公文不能越过拟稿人继续流转', async () => {
    const created = await req('/api/documents', {
      method: 'POST', token: adminToken,
      body: { title: '退回状态验收公文', type: '发文', secrecy: '内部', content: '用于验证退回后锁定流程。' }
    });
    assert(created.status === 200, `创建公文失败 ${created.status}`);
    const id = created.data.document.id;
    const rejected = await req(`/api/documents/${id}/action`, {
      method: 'POST', token: adminToken, body: { action: 'reject', comment: '退回修改' }
    });
    assert(rejected.status === 200 && rejected.data.document.status === '已退回', '公文未进入已退回状态');
    const replay = await req(`/api/documents/${id}/action`, {
      method: 'POST', token: adminToken, body: { action: 'approve' }
    });
    assert(replay.status === 409, `已退回公文仍可继续办理，实际 ${replay.status}`);
    const resubmitted = await req(`/api/documents/${id}/resubmit`, { method: 'POST', token: adminToken });
    assert(resubmitted.status === 200, `拟稿人重新提交失败 ${resubmitted.status}`);
  });

  await check('beforeId 联合游标连续翻页不重不漏', async () => {
    const sentIds = new Set();
    for (let index = 0; index < 4; index += 1) {
      const sent = await req(`/api/conversations/${c2Id}/messages`, {
        method: 'POST', token: adminToken,
        body: { type: 'text', content: `游标分页-${Date.now()}-${index}` }
      });
      assert(sent.status === 200, '发送游标测试消息失败');
      sentIds.add(sent.data.message.id);
    }
    const seen = new Set();
    let cursor = '';
    let cursorId = '';
    let pages = 0;
    while (pages < 30) {
      const query = new URLSearchParams({ limit: '2' });
      if (cursor) { query.set('before', cursor); query.set('beforeId', cursorId); }
      const page = await req(`/api/conversations/${c2Id}/messages?${query}`, { token: adminToken });
      assert(page.status === 200, `分页失败 ${page.status}`);
      assert(page.data.messages.length > 0, 'hasMore 仍为 true 但返回空页');
      for (const message of page.data.messages) {
        assert(!seen.has(message.id), `翻页重复消息 ${message.id}`);
        seen.add(message.id);
      }
      pages += 1;
      if (!page.data.hasMore) break;
      const oldest = page.data.messages[0];
      cursor = oldest.createdAt;
      cursorId = oldest.id;
    }
    assert(pages < 30, '分页未能终止');
    assert([...sentIds].every((id) => seen.has(id)), '新增测试消息在翻页中遗漏');
  });

  await check('修改密码后旧密码失效、新密码可登录', async () => {
    const changed = await req('/api/me/password', {
      method: 'POST',
      token: employeeToken,
      body: { currentPassword: 'wepo2026', newPassword: 'newpass2026' }
    });
    assert(changed.status === 200, `修改 status=${changed.status} ${JSON.stringify(changed.data)}`);
    const oldPassword = await login('chenyiming', 'wepo2026');
    assert(oldPassword.status === 401, `旧密码仍可登录 status=${oldPassword.status}`);
    const newPassword = await login('chenyiming', 'newpass2026');
    assert(newPassword.status === 200, `新密码登录 status=${newPassword.status}`);
  });
} finally {
  child.kill('SIGTERM');
  await new Promise((resolve) => setTimeout(resolve, 400));
  fs.rmSync(dataDir, { recursive: true, force: true });
}

const total = results.length;
console.log(`\n${total - failed}/${total} 项通过`);
process.exit(failed === 0 ? 0 : 1);
