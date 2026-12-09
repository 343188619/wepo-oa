import path from 'node:path';
import puppeteer from 'puppeteer-core';

const root = path.resolve(import.meta.dirname, '..');
const base = process.env.WEPO_BASE || 'http://127.0.0.1:8787';
const executablePath =
  process.env.BROWSER_PATH || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const shotDir = path.join(root, 'tests', 'screenshots');

const results = [];
let failed = 0;

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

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

async function login(username) {
  const response = await fetch(base + '/api/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password: 'wepo2026' })
  });
  const data = await response.json();
  assert(response.ok, `登录 ${username} 失败`);
  return data;
}

const admin = await login('linzhiyuan');
const peer = await login('guqinghe');

const browser = await puppeteer.launch({
  executablePath,
  headless: true,
  args: [
    '--no-sandbox',
    '--disable-dev-shm-usage',
    '--disable-gpu',
    '--use-fake-ui-for-media-stream',
    '--use-fake-device-for-media-stream',
    '--autoplay-policy=no-user-gesture-required'
  ]
});

async function createPage(token, route) {
  const context = await browser.createBrowserContext();
  await context.overridePermissions(base, ['camera', 'microphone']);
  const page = await context.newPage();
  await page.setViewport({ width: 1280, height: 800 });
  page.setDefaultTimeout(25000);
  await page.goto(base + '/login', { waitUntil: 'domcontentloaded' });
  await page.evaluate((value) => localStorage.setItem('wepo.token', value), token);
  await page.goto(base + route, { waitUntil: 'domcontentloaded' });
  return { context, page };
}

async function waitForApp(page, selector) {
  await page.waitForFunction(
    (sel) => Boolean(document.querySelector(sel)) && !document.querySelector('.boot'),
    { timeout: 25000 },
    selector
  );
}

async function waitForKeys() {
  for (let index = 0; index < 60; index += 1) {
    const [a, b] = await Promise.all([
      fetch(base + '/api/keys/u1', { headers: { Authorization: `Bearer ${admin.token}` } }).then((r) => r.json()),
      fetch(base + '/api/keys/u2', { headers: { Authorization: `Bearer ${admin.token}` } }).then((r) => r.json())
    ]);
    if (a.publicKey && b.publicKey) return;
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
  throw new Error('设备公钥未在预期时间内注册');
}

try {
  const callResponse = await fetch(base + '/api/calls', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${admin.token}` },
    body: JSON.stringify({ peerId: 'u2', mode: 'video' })
  });
  const call = await callResponse.json();
  assert(callResponse.ok, '创建通话失败');
  const meetingId = call.meeting.id;

  const { page: pageA } = await createPage(admin.token, `/meetings/${meetingId}`);
  const { page: pageB } = await createPage(peer.token, `/meetings/${meetingId}`);
  await Promise.all([waitForApp(pageA, '.room'), waitForApp(pageB, '.room')]);

  await check('两个账号通过 WebRTC 建立真实视频连接', async () => {
    await Promise.all([
      pageA.waitForFunction(
        () => document.querySelectorAll('.video-tile:not(.self):not(.waiting-tile)').length >= 1,
        { timeout: 30000 }
      ),
      pageB.waitForFunction(
        () => document.querySelectorAll('.video-tile:not(.self):not(.waiting-tile)').length >= 1,
        { timeout: 30000 }
      )
    ]);
    const remoteA = await pageA.evaluate(() => {
      const tile = document.querySelector('.video-tile:not(.self):not(.waiting-tile)');
      const video = tile?.querySelector('video');
      const stream = video?.srcObject;
      return {
        hasVideo: Boolean(video),
        tracks: stream ? stream.getTracks().map((track) => track.kind) : []
      };
    });
    assert(remoteA.hasVideo, '未渲染远端视频元素');
    assert(remoteA.tracks.includes('video'), `远端流缺少视频轨：${remoteA.tracks.join(',')}`);
    await pageA.waitForFunction(() => document.body.innerText.includes('已连接'), { timeout: 15000 });
    await pageA.screenshot({ path: path.join(shotDir, 'realtime-meeting-a.jpg'), type: 'jpeg', quality: 82 });
    await pageB.screenshot({ path: path.join(shotDir, 'realtime-meeting-b.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('主持人结束通话后状态落库', async () => {
    const response = await fetch(base + `/api/meetings/${meetingId}/end`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${admin.token}` }
    });
    assert(response.ok, `结束通话 status=${response.status}`);
    const data = await response.json();
    assert(data.meeting.status === 'ended', '会议状态未结束');
  });

  await waitForKeys();

  const route = '/chat/c6';
  const { page: chatA } = await createPage(admin.token, route);
  const { page: chatB } = await createPage(peer.token, route);
  await Promise.all([waitForApp(chatA, '.chat-layout'), waitForApp(chatB, '.chat-layout')]);
  // 重新加载以拉取双方最新公钥
  await Promise.all([
    chatA.reload({ waitUntil: 'domcontentloaded' }),
    chatB.reload({ waitUntil: 'domcontentloaded' })
  ]);
  await Promise.all([waitForApp(chatA, '.chat-layout'), waitForApp(chatB, '.chat-layout')]);
  // 自 2.7.6 起端到端加密默认关闭；测试需显式开启，验证开启后的真实加密链路。
  await Promise.all([chatA.evaluate(() => localStorage.setItem('wepo.e2e', 'on')), chatB.evaluate(() => localStorage.setItem('wepo.e2e', 'on'))]);
  await Promise.all([chatA.reload({ waitUntil: 'domcontentloaded' }), chatB.reload({ waitUntil: 'domcontentloaded' })]);
  await Promise.all([waitForApp(chatA, '.chat-layout'), waitForApp(chatB, '.chat-layout')]);

  const secret = `端到端验收-${Date.now()}`;
  await check('单聊消息在服务端只保存密文且对端可解密', async () => {
    await chatA.click('.composer-box textarea');
    await chatA.type('.composer-box textarea', secret);
    await chatA.click('.send-btn');
    await chatB.waitForFunction(
      (text) => document.body.innerText.includes(text),
      { timeout: 20000 },
      secret
    );
    const list = await fetch(base + '/api/conversations/c6/messages?limit=5', {
      headers: { Authorization: `Bearer ${admin.token}` }
    }).then((response) => response.json());
    const stored = list.messages.find((message) => message.senderId === 'u1' && message.encrypted);
    assert(stored, '服务端未找到加密消息');
    assert(stored.e2e === 'direct', `加密类型错误：${stored.e2e}`);
    assert(stored.content !== secret, '服务端保存了明文');
    assert(!stored.content.includes('端到端验收'), '密文中包含明文片段');
    await chatA.screenshot({ path: path.join(shotDir, 'realtime-e2e-sender.jpg'), type: 'jpeg', quality: 82 });
    await chatB.screenshot({ path: path.join(shotDir, 'realtime-e2e-receiver.jpg'), type: 'jpeg', quality: 82 });
  });
  await check('私聊视频通话建立 P2P 加密连接', async () => {
    await chatA.click('[aria-label="视频通话"]');
    await chatB.waitForSelector('.call-incoming-card', { visible: true, timeout: 15000 });
    await chatB.click('.call-action.accept');
    await Promise.all([
      chatA.waitForSelector('.call-stage', { visible: true, timeout: 20000 }),
      chatB.waitForSelector('.call-stage', { visible: true, timeout: 20000 })
    ]);
    await Promise.all([
      chatA.waitForFunction(
        () => {
          const video = document.querySelector('.call-remote');
          return Boolean(video && video.srcObject && video.srcObject.getVideoTracks().length > 0);
        },
        { timeout: 30000 }
      ),
      chatB.waitForFunction(
        () => {
          const video = document.querySelector('.call-remote');
          return Boolean(video && video.srcObject && video.srcObject.getVideoTracks().length > 0);
        },
        { timeout: 30000 }
      )
    ]);
    const secure = await chatA.evaluate(() => document.body.innerText.includes('P2P 加密通话'));
    assert(secure, '未显示加密通话标识');
    await chatA.screenshot({ path: path.join(shotDir, 'realtime-direct-call-a.jpg'), type: 'jpeg', quality: 82 });
    await chatB.screenshot({ path: path.join(shotDir, 'realtime-direct-call-b.jpg'), type: 'jpeg', quality: 82 });
    await chatA.click('[aria-label="挂断"]');
    await Promise.all([
      chatA.waitForFunction(() => !document.querySelector('.call-layer'), { timeout: 10000 }),
      chatB.waitForFunction(() => !document.querySelector('.call-layer'), { timeout: 10000 })
    ]);
  });
} finally {
  await browser.close();
}

console.log(`\n${results.length - failed}/${results.length} 项通过`);
process.exit(failed === 0 ? 0 : 1);
