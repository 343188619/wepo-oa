import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import puppeteer from 'puppeteer-core';

const root = path.resolve(import.meta.dirname, '..');
const base = process.env.WEPO_BASE || 'http://127.0.0.1:8787';
const executablePath =
  process.env.BROWSER_PATH || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const shotDir = path.join(root, 'tests', 'screenshots');
fs.mkdirSync(shotDir, { recursive: true });

const routes = [
  ['/chat', '.chat-layout', 'desktop-chat'],
  ['/contacts', '.contacts-layout', 'desktop-contacts'],
  ['/workbench', '.hero', 'desktop-workbench'],
  ['/moments', '.moments-layout', 'desktop-moments'],
  ['/attendance', '.clock-hero', 'desktop-attendance'],
  ['/approvals', '.split-layout', 'desktop-approvals'],
  ['/documents', '.doc-sheet', 'desktop-documents'],
  ['/announcements', '.announce-card', 'desktop-announcements'],
  ['/drive', '.upload-zone', 'desktop-drive'],
  ['/calendar', '.month-card', 'desktop-calendar'],
  ['/meetings', '.meeting-grid', 'desktop-meetings'],
  ['/hr', '.admin-stats', 'desktop-hr'],
  ['/tools', '.app-grid', 'desktop-tools'],
  ['/settings', '.settings-section', 'desktop-settings'],
  ['/admin', '.admin-stats', 'desktop-admin']
];

const results = [];
let failed = 0;
const pageErrors = [];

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

const loginResponse = await fetch(base + '/api/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'linzhiyuan', password: 'wepo2026' })
});
if (!loginResponse.ok) throw new Error('登录失败，无法启动 UI 测试');
const { token } = await loginResponse.json();

const browser = await puppeteer.launch({
  executablePath,
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage', '--disable-gpu', '--font-render-hinting=none']
});

async function preparePage(viewport) {
  const page = await browser.newPage();
  await page.setViewport(viewport);
  page.setDefaultTimeout(20000);
  page.on('pageerror', (error) => pageErrors.push(String(error)));
  await page.goto(base + '/login', { waitUntil: 'domcontentloaded' });
  await page.evaluate((value) => localStorage.setItem('wepo.token', value), token);
  return page;
}

async function waitApp(page, selector) {
  await page.waitForFunction(
    (sel) => Boolean(document.querySelector(sel)) && !document.querySelector('.boot'),
    { timeout: 20000 },
    selector
  );
  await new Promise((resolve) => setTimeout(resolve, 350));
}

async function assertNoOverflow(page, label) {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  assert(overflow <= 4, `${label} 横向溢出 ${overflow}px`);
}

try {
  const loginPage = await browser.newPage();
  await loginPage.setViewport({ width: 1440, height: 900, deviceScaleFactor: 1 });
  await loginPage.goto(base + '/login', { waitUntil: 'domcontentloaded' });
  await loginPage.waitForSelector('.login-hero h1', { visible: true });
  await loginPage.screenshot({ path: path.join(shotDir, 'desktop-login.jpg'), type: 'jpeg', quality: 82 });
  await check('登录页渲染且无横向溢出', async () => {
    const title = await loginPage.$eval('.login-hero h1', (node) => node.textContent || '');
    assert(title.includes('WEPO'), '登录页标题缺失');
    const overflow = await loginPage.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    assert(overflow <= 4, `登录页横向溢出 ${overflow}px`);
  });
  await loginPage.close();

  const desktop = await preparePage({ width: 1440, height: 900, deviceScaleFactor: 1 });

  for (const [route, selector, name] of routes) {
    await check(`桌面端 ${route} 渲染与布局`, async () => {
      await desktop.goto(base + route, { waitUntil: 'domcontentloaded' });
      await waitApp(desktop, selector);
      await assertNoOverflow(desktop, route);
      await desktop.screenshot({ path: path.join(shotDir, `${name}.jpg`), type: 'jpeg', quality: 82 });
    });
  }

  await check('公文签发支持手写签名并写入版式', async () => {
    const bootstrapResponse = await fetch(base + '/api/bootstrap', {
      headers: { Authorization: `Bearer ${token}` }
    });
    const bootstrapData = await bootstrapResponse.json();
    const target = bootstrapData.documents.find(
      (doc) =>
        doc.status !== '已归档' &&
        doc.steps.some((step) => step.name === '签发' && step.status === 'current')
    );
    assert(target, '没有待签发的公文，请使用干净的种子数据运行测试');
    await desktop.goto(`${base}/documents/${target.id}`, { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.doc-sheet');
    const opened = await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('button')].find((item) => item.textContent?.trim() === '签发');
      if (button) {
        button.click();
        return true;
      }
      return false;
    });
    assert(opened, '未找到签发按钮');
    await desktop.waitForSelector('.signature-canvas', { visible: true });
    const box = await desktop.$eval('.signature-canvas', (element) => {
      const rect = element.getBoundingClientRect();
      return { x: rect.x, y: rect.y, width: rect.width, height: rect.height };
    });
    await desktop.mouse.move(box.x + 40, box.y + 100);
    await desktop.mouse.down();
    await desktop.mouse.move(box.x + 160, box.y + 60, { steps: 12 });
    await desktop.mouse.move(box.x + 280, box.y + 120, { steps: 12 });
    await desktop.mouse.up();
    await new Promise((resolve) => setTimeout(resolve, 250));
    const enabled = await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.modal-foot button')].find((item) =>
        item.textContent?.includes('确认签发')
      );
      return Boolean(button && !button.disabled);
    });
    assert(enabled, '签名后确认按钮仍不可用');
    await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.modal-foot button')].find((item) =>
        item.textContent?.includes('确认签发')
      );
      button?.click();
    });
    await desktop.waitForSelector('.doc-signature', { timeout: 15000 });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-signature.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('通知面板条目布局正确且不重叠', async () => {
    await desktop.goto(base + '/chat', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('[aria-label="通知"]');
    await desktop.waitForSelector('.notice-pop', { visible: true });
    await new Promise((resolve) => setTimeout(resolve, 350));
    const rects = await desktop.evaluate(() =>
      [...document.querySelectorAll('.notice-item')].map((element) => {
        const rect = element.getBoundingClientRect();
        return { top: rect.top, bottom: rect.bottom, height: rect.height };
      })
    );
    assert(rects.length > 0, '通知列表为空');
    rects.forEach((rect, index) => {
      assert(rect.height >= 40, `第 ${index + 1} 条通知高度异常：${rect.height}`);
      if (index > 0) {
        assert(rect.top >= rects[index - 1].bottom - 1, `第 ${index + 1} 条通知与上一条重叠`);
      }
    });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-notifications.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.notice-pop'));
  });

  await check('命令面板 ⌘K 可打开并检索', async () => {
    await desktop.goto(base + '/chat', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.evaluate(() => {
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, bubbles: true }));
    });
    await desktop.waitForSelector('.palette', { visible: true, timeout: 5000 });
    await desktop.type('.palette-input input', '审批');
    await new Promise((resolve) => setTimeout(resolve, 600));
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-palette.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.palette'));
  });

  await check('左侧导航办公分组可展开二级菜单', async () => {
    await desktop.goto(base + '/chat', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    const opened = await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.rail button')].find(
        (item) => item.textContent?.trim() === '办公'
      );
      if (button) {
        button.click();
        return true;
      }
      return false;
    });
    assert(opened, '未找到“办公”分组按钮');
    await desktop.waitForSelector('.rail-flyout', { visible: true, timeout: 5000 });
    const labels = await desktop.$$eval('.rail-flyout-item', (nodes) =>
      nodes.map((node) => node.textContent?.trim() || '')
    );
    assert(labels.some((label) => label.includes('考勤')), `二级菜单缺少考勤：${labels.join('/')}`);
    assert(labels.some((label) => label.includes('会议')), `二级菜单缺少会议：${labels.join('/')}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-rail-flyout.jpg'), type: 'jpeg', quality: 82 });
    await desktop.evaluate(() => document.querySelector('.rail-menu-backdrop')?.dispatchEvent(new MouseEvent('click', { bubbles: true })));
    await desktop.waitForFunction(() => !document.querySelector('.rail-flyout'));
  });

  await check('工作台应用支持关键词搜索', async () => {
    await desktop.goto(base + '/workbench', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.hero');
    const before = await desktop.$$eval('.app-card', (nodes) => nodes.length);
    await desktop.type('.workbench-grid .conv-search input', '审批');
    await new Promise((resolve) => setTimeout(resolve, 300));
    const state = await desktop.evaluate(() => ({
      total: document.querySelectorAll('.app-card').length,
      labels: [...document.querySelectorAll('.app-card strong')].map((node) => node.textContent || '')
    }));
    assert(state.total > 0 && state.total < before, `搜索未过滤应用：${before} -> ${state.total}`);
    assert(state.labels.every((label) => label.includes('审批')), `搜索结果混入无关应用：${state.labels.join('/')}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-workbench-search.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('云盘支持跨目录全局搜索并显示路径', async () => {
    await desktop.goto(base + '/drive', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.upload-zone');
    await desktop.type('.drive-toolbar .conv-search input', '图标系统');
    await new Promise((resolve) => setTimeout(resolve, 300));
    const state = await desktop.evaluate(() => {
      const cards = [...document.querySelectorAll('.file-card')];
      const card = cards.find((node) => node.querySelector('strong')?.textContent?.includes('图标系统'));
      const spans = card ? [...card.querySelectorAll('span')] : [];
      return {
        total: cards.length,
        path: spans.length ? spans[spans.length - 1].textContent || '' : ''
      };
    });
    assert(state.total === 1, `跨目录搜索结果数量异常：${state.total}`);
    assert(
      state.path.includes('产品资料') && state.path.includes('设计评审'),
      `搜索结果未显示所在路径：${state.path}`
    );
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-drive-search.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('云盘文件操作收进“...”二级菜单', async () => {
    await desktop.goto(base + '/drive', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.upload-zone');
    await desktop.hover('.file-card');
    await desktop.click('.file-card .file-actions .icon-btn');
    await desktop.waitForSelector('.file-menu', { visible: true, timeout: 5000 });
    const labels = await desktop.$$eval('.file-menu button, .file-menu a', (nodes) =>
      nodes.map((node) => node.textContent?.trim() || '')
    );
    assert(labels.some((label) => label.includes('重命名')), `二级菜单缺少重命名：${labels.join('/')}`);
    assert(labels.some((label) => label.includes('删除')), `二级菜单缺少删除：${labels.join('/')}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-drive-menu.jpg'), type: 'jpeg', quality: 82 });
    await desktop.mouse.click(4, 4);
    await desktop.waitForFunction(() => !document.querySelector('.file-menu'));
  });

  await check('群聊 @ 菜单可插入所有人', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('[aria-label="提醒成员"]');
    await desktop.waitForSelector('.mention-pop', { visible: true, timeout: 5000 });
    const popupText = await desktop.$eval('.mention-pop', (node) => node.textContent || '');
    assert(popupText.includes('所有人'), `@ 菜单缺少所有人：${popupText}`);
    await desktop.click('.mention-item');
    await desktop.waitForFunction(() => {
      const textarea = document.querySelector('.composer-box textarea');
      return Boolean(textarea && textarea.value.startsWith('@所有人'));
    });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-mention.jpg'), type: 'jpeg', quality: 82 });
    await desktop.evaluate(() => {
      const textarea = document.querySelector('.composer-box textarea');
      if (textarea) {
        const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set;
        setter?.call(textarea, '');
        textarea.dispatchEvent(new Event('input', { bubbles: true }));
      }
    });
  });

  await check('群成员列表支持搜索与滚动', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('[aria-label="会话信息"]');
    await desktop.waitForSelector('.drawer .member-list-scroll', { visible: true, timeout: 5000 });
    const before = await desktop.$$eval('.member-list-scroll .member-row', (nodes) => nodes.length);
    await desktop.type('.drawer .conv-search input', '苏');
    await new Promise((resolve) => setTimeout(resolve, 250));
    const state = await desktop.evaluate(() => ({
      count: document.querySelectorAll('.member-list-scroll .member-row').length,
      names: [...document.querySelectorAll('.member-list-scroll .member-row strong')].map((node) => node.textContent || ''),
      overflow: getComputedStyle(document.querySelector('.member-list-scroll')).overflowY
    }));
    assert(state.count > 0 && state.count < before, `成员搜索未过滤：${before} -> ${state.count}`);
    assert(state.names.some((name) => name.includes('苏')), `搜索结果不正确：${state.names.join('/')}`);
    assert(state.overflow === 'auto', `成员列表未可滚动：${state.overflow}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-member-search.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.drawer'));
  });

  await check('消息收藏可加入与取消', async () => {
    await desktop.evaluate(() => localStorage.removeItem('wepo.favorites'));
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.evaluate(() => {
      const row = document.querySelector('.msg-row.mine');
      const button = row?.querySelector('.msg-actions button[aria-label="收藏"]');
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(() => document.body.textContent?.includes('已加入收藏'), { timeout: 5000 });
    await desktop.evaluate(() => {
      const row = document.querySelector('.msg-row.mine');
      const button = row?.querySelector('.msg-actions button[aria-label="取消收藏"]');
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(() => document.body.textContent?.includes('已取消收藏'), { timeout: 5000 });
    const stored = await desktop.evaluate(() => localStorage.getItem('wepo.favorites'));
    assert(JSON.parse(stored || '[]').length === 0, `取消收藏后仍存在记录：${stored}`);
  });

  await check('转发弹窗支持搜索目标会话', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.evaluate(() => {
      const row = document.querySelector('.msg-row.mine');
      const button = row?.querySelector('.msg-actions button[aria-label="转发"]');
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForSelector('.modal .conv-search input', { visible: true, timeout: 5000 });
    await desktop.type('.modal .conv-search input', '全员');
    await new Promise((resolve) => setTimeout(resolve, 250));
    const names = await desktop.$$eval('.modal .member-row strong', (nodes) =>
      nodes.map((node) => node.textContent || '')
    );
    assert(names.length > 0, '转发目标为空');
    assert(names.every((name) => name.includes('全员')), `转发搜索未过滤：${names.join('/')}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-forward-search.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.modal'));
  });

  await check('会话更多操作包含置顶、免打扰与退出', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('[aria-label="更多操作"]');
    await desktop.waitForSelector('.chat-more-menu', { visible: true, timeout: 5000 });
    const labels = await desktop.$$eval('.chat-more-menu button', (nodes) =>
      nodes.map((node) => node.textContent?.trim() || '')
    );
    assert(labels.some((label) => label.includes('置顶')), `缺少置顶：${labels.join('/')}`);
    assert(labels.some((label) => label.includes('免打扰')), `缺少免打扰：${labels.join('/')}`);
    assert(labels.some((label) => label.includes('会话信息')), `缺少会话信息：${labels.join('/')}`);
    assert(labels.some((label) => label.includes('退出会话')), `缺少退出会话：${labels.join('/')}`);
    await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.chat-more-menu button')].find((node) =>
        node.textContent?.includes('会话信息')
      );
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForSelector('.drawer', { visible: true, timeout: 5000 });
    const drawerText = await desktop.$eval('.drawer', (node) => node.textContent || '');
    assert(!drawerText.includes('置顶会话'), '资料抽屉仍显示置顶按钮');
    assert(!drawerText.includes('消息免打扰'), '资料抽屉仍显示免打扰按钮');
    assert(!drawerText.includes('退出会话'), '资料抽屉仍显示退出按钮');
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-chat-more.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.drawer'));
  });

  await check('三分钟前的消息不显示撤回按钮', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await new Promise((resolve) => setTimeout(resolve, 300));
    const state = await desktop.evaluate(() => {
      const row = [...document.querySelectorAll('.msg-row')].find((node) =>
        node.textContent?.includes('偏留白那版')
      );
      return {
        found: Boolean(row),
        recall: Boolean(row?.querySelector('.msg-actions button[aria-label*="撤回"]'))
      };
    });
    assert(state.found, '未找到历史消息');
    assert(!state.recall, '超过 3 分钟的消息仍显示撤回按钮');
  });

  await check('聊天头像可进入成员主页', async () => {
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('.msg-row .avatar-link');
    await desktop.waitForFunction(
      () => location.pathname === '/contacts' && new URLSearchParams(location.search).get('u'),
      { timeout: 8000 }
    );
    await desktop.waitForSelector('.drawer .profile-hero', { visible: true, timeout: 8000 });
    const name = await desktop.$eval('.drawer .profile-hero strong', (node) => node.textContent || '');
    assert(name.length > 0, '成员主页为空');
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-profile-from-chat.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('朋友圈封面可设置并展示', async () => {
    await desktop.goto(base + '/moments', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.moments-cover');
    const cover = await desktop.$eval('.moments-cover', (node) => ({
      height: node.getBoundingClientRect().height,
      text: node.textContent || ''
    }));
    assert(cover.height >= 120, `封面高度异常：${cover.height}`);
    assert(cover.text.includes('设置封面') || cover.text.includes('更换封面'), '缺少封面设置入口');

    const tempCover = path.join(os.tmpdir(), `wepo-cover-${Date.now()}.png`);
    fs.writeFileSync(
      tempCover,
      Buffer.from(
        'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC0lEQVR42mP8/x8AAusB9Y9Z2ZsAAAAASUVORK5CYII=',
        'base64'
      )
    );
    const input = await desktop.$('#cover-upload');
    assert(input, '未找到封面上传输入');
    await input.uploadFile(tempCover);
    await desktop.waitForFunction(
      () => Boolean(document.querySelector('.moments-cover')?.style.backgroundImage.includes('data:image')),
      { timeout: 20000 }
    );
    const applied = await desktop.evaluate(
      () => document.querySelector('.moments-cover')?.style.backgroundImage || ''
    );
    assert(applied.includes('data:image'), '封面设置后未显示');
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-moments-cover.jpg'), type: 'jpeg', quality: 82 });

    await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.moments-cover-actions button')].find((node) =>
        node.textContent?.includes('移除封面')
      );
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(
      () => !document.querySelector('.moments-cover')?.style.backgroundImage,
      { timeout: 10000 }
    );
    fs.unlinkSync(tempCover);
  });

  await check('会议房间聊天、纪要与按钮可见性', async () => {
    await desktop.goto(base + '/meetings/mt1', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.room');
    await desktop.evaluate(() => {
      const tab = [...document.querySelectorAll('.room-side-tabs button')].find((node) =>
        node.textContent?.includes('纪要')
      );
      tab?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForSelector('.room-side-body textarea', { visible: true, timeout: 8000 });
    const colors = await desktop.$eval('.room-side-body .btn-primary', (node) => {
      const style = getComputedStyle(node);
      return { color: style.color, background: style.backgroundColor };
    });
    assert(colors.color !== colors.background, `纪要按钮文字与背景同色：${colors.color} / ${colors.background}`);

    await desktop.type('.room-side-body textarea', 'UI 纪要测试');
    await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.room-side-body .btn')].find((node) =>
        node.textContent?.includes('保存纪要')
      );
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(() => document.body.textContent?.includes('纪要已保存'), { timeout: 12000 });

    await desktop.evaluate(() => {
      const tab = [...document.querySelectorAll('.room-side-tabs button')].find((node) =>
        node.textContent?.includes('聊天')
      );
      tab?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForSelector('.room-composer input', { visible: true, timeout: 8000 });
    await desktop.type('.room-composer input', 'UI 聊天测试');
    await desktop.evaluate(() =>
      document.querySelector('.room-composer button')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    );
    await desktop.waitForFunction(() => document.body.textContent?.includes('UI 聊天测试'), { timeout: 12000 });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-meeting-room.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('密码会议必须输入正确密码', async () => {
    const employeeLogin = await fetch(base + '/api/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'chenyiming', password: 'wepo2026' })
    }).then((response) => response.json());
    const created = await fetch(base + '/api/meetings', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${employeeLogin.token}` },
      body: JSON.stringify({
        title: '密码门禁会议',
        start: new Date(Date.now() + 3600_000).toISOString(),
        password: '2468'
      })
    }).then((response) => response.json());
    await desktop.goto(base + `/meetings/${created.meeting.id}`, { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.meeting-gate');
    await desktop.type('.meeting-gate input', '0000');
    await desktop.click('.meeting-gate .btn-primary');
    await desktop.waitForFunction(
      () => Boolean(document.querySelector('.meeting-gate-error')?.textContent?.includes('密码')),
      { timeout: 8000 }
    );
    await desktop.evaluate(() => {
      const input = document.querySelector('.meeting-gate input');
      if (input) {
        const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
        setter?.call(input, '2468');
        input.dispatchEvent(new Event('input', { bubbles: true }));
      }
    });
    await desktop.click('.meeting-gate .btn-primary');
    await desktop.waitForSelector('.room', { visible: true, timeout: 15000 });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-meeting-gate.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('直接对话不显示 @ 提醒按钮', async () => {
    await desktop.goto(base + '/chat/c6', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    const hasMention = await desktop.evaluate(() =>
      Boolean(document.querySelector('.composer-tools [aria-label="提醒成员"]'))
    );
    assert(!hasMention, '单聊仍显示 @ 提醒按钮');
  });

  await check('图片消息站内查看、缩放与下载', async () => {
    await desktop.goto(base + '/chat/c1', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.click('.msg-image-btn');
    await desktop.waitForSelector('.image-viewer', { visible: true, timeout: 8000 });
    const before = await desktop.$eval('.image-viewer-img', (node) => node.style.transform || '');
    await desktop.click('.image-viewer [title="放大"]');
    await new Promise((resolve) => setTimeout(resolve, 200));
    const after = await desktop.$eval('.image-viewer-img', (node) => node.style.transform || '');
    assert(before !== after && after.includes('scale(1.25'), `图片未缩放：${before} -> ${after}`);
    const href = await desktop.$eval('.image-viewer a[title="下载"]', (node) => node.getAttribute('href') || '');
    assert(href.length > 0, '图片下载链接为空');
    if (href.startsWith('/api/')) assert(href.includes('token='), `下载链接缺少鉴权令牌：${href}`);
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-image-viewer.jpg'), type: 'jpeg', quality: 82 });
    await desktop.keyboard.press('Escape');
    await desktop.waitForFunction(() => !document.querySelector('.image-viewer'));
  });

  await check('工具箱入口可进入收藏与文件传输', async () => {
    await desktop.goto(base + '/tools', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.app-grid');
    const open = async (label, target) => {
      await desktop.evaluate((text) => {
        const button = [...document.querySelectorAll('.app-card')].find((node) =>
          node.textContent?.includes(text)
        );
        button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      }, label);
      await desktop.waitForFunction((path) => location.pathname === path, { timeout: 8000 }, target);
    };
    await open('收藏与笔记', '/tools/favorites');
    await desktop.waitForSelector('#collection .card', { visible: true, timeout: 8000 });
    await desktop.goto(base + '/tools', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.app-grid');
    await open('文件传输助手', '/tools/transfer');
    await desktop.waitForSelector('#transfer .card', { visible: true, timeout: 8000 });
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-tools-transfer.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('文件传输助手下载链接携带鉴权', async () => {
    await desktop.goto(base + '/tools/transfer', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '#transfer');
    const href = await desktop.evaluate(() => {
      const link = document.querySelector('#transfer a.icon-btn');
      return link?.getAttribute('href') || '';
    });
    assert(href.includes('/api/drive/') && href.includes('token='), `下载链接鉴权缺失：${href}`);
  });

  await check('收藏条目可打开详情并回到会话', async () => {
    await desktop.evaluate(() => localStorage.removeItem('wepo.favorites'));
    await desktop.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.chat-layout');
    await desktop.evaluate(() => {
      const row = document.querySelector('.msg-row.mine');
      const button = row?.querySelector('.msg-actions button[aria-label="收藏"]');
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(
      () => Boolean(localStorage.getItem('wepo.favorites')?.includes('conversationId')),
      { timeout: 5000 }
    );
    await desktop.goto(base + '/tools/favorites', { waitUntil: 'domcontentloaded' });
    await waitApp(desktop, '.favorite-row');
    await desktop.click('.favorite-row');
    await desktop.waitForSelector('.drawer .favorite-detail', { visible: true, timeout: 5000 });
    const detail = await desktop.$eval('.drawer', (node) => node.textContent || '');
    assert(detail.includes('发送人'), '收藏详情缺少发送人');
    assert(detail.includes('打开会话'), '收藏详情缺少打开会话入口');
    await desktop.screenshot({ path: path.join(shotDir, 'desktop-favorite-detail.jpg'), type: 'jpeg', quality: 82 });
    await desktop.evaluate(() => {
      const button = [...document.querySelectorAll('.drawer button')].find((node) =>
        node.textContent?.includes('打开会话')
      );
      button?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await desktop.waitForFunction(() => location.pathname.startsWith('/chat/'), { timeout: 8000 });
  });

  const mobile = await preparePage({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
  await mobile.goto(base + '/chat?list=1', { waitUntil: 'domcontentloaded' });
  await waitApp(mobile, '.conv-item');

  await check('移动端底部导航显示且侧栏隐藏', async () => {
    const state = await mobile.evaluate(() => ({
      nav: getComputedStyle(document.querySelector('.mobile-nav')).display,
      rail: getComputedStyle(document.querySelector('.rail')).display
    }));
    assert(state.nav === 'grid', `mobile-nav display=${state.nav}`);
    assert(state.rail === 'none', `rail display=${state.rail}`);
    await assertNoOverflow(mobile, '移动端聊天页');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-chat.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端聊天单栏切换、返回按钮与全屏底栏', async () => {
    await mobile.click('.conv-item');
    await mobile.waitForFunction(() => location.pathname.startsWith('/chat/'), { timeout: 8000 });
    await waitApp(mobile, '.chat-layout.has-active');
    const active = await mobile.evaluate(() => document.querySelector('.chat-layout').classList.contains('has-active'));
    assert(active, '会话未选中');
    const pane = await mobile.evaluate(() => getComputedStyle(document.querySelector('.conv-pane')).display);
    assert(pane === 'none', `会话列表仍显示 display=${pane}`);
    const backVisible = await mobile.evaluate(() => {
      const button = document.querySelector('.chat-head .mobile-only');
      return Boolean(button) && getComputedStyle(button).display !== 'none';
    });
    assert(backVisible, '返回按钮不可见');
    const immersive = await mobile.evaluate(() => ({
      cls: document.querySelector('.shell').classList.contains('immersive'),
      nav: getComputedStyle(document.querySelector('.mobile-nav')).display
    }));
    assert(immersive.cls, '会话详情未进入全屏模式');
    assert(immersive.nav === 'none', `会话详情底部导航未隐藏 display=${immersive.nav}`);
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-chat-detail.jpg'), type: 'jpeg', quality: 82 });
    await mobile.click('.chat-head .mobile-only');
    await mobile.waitForFunction(
      () => !document.querySelector('.chat-layout').classList.contains('has-active'),
      { timeout: 8000 }
    );
    const paneAfter = await mobile.evaluate(() => getComputedStyle(document.querySelector('.conv-pane')).display);
    assert(paneAfter === 'flex', `返回后会话列表未显示 display=${paneAfter}`);
    const navAfter = await mobile.evaluate(() => getComputedStyle(document.querySelector('.mobile-nav')).display);
    assert(navAfter === 'grid', `返回后底部导航未恢复 display=${navAfter}`);
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-conversations.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端长页面可纵向滚动', async () => {
    for (const route of ['/contacts', '/workbench', '/moments', '/approvals', '/calendar', '/hr', '/admin']) {
      await mobile.goto(base + route, { waitUntil: 'domcontentloaded' });
      await new Promise((resolve) => setTimeout(resolve, 700));
      const scroll = await mobile.evaluate(() => {
        const shell = document.querySelector('.shell-content');
        const before = shell.scrollTop;
        shell.scrollTop = 999999;
        const after = shell.scrollTop;
        shell.scrollTop = before;
        return { max: after, range: shell.scrollHeight - shell.clientHeight };
      });
      assert(scroll.range > 40, `${route} 内容未超出视口 range=${scroll.range}`);
      assert(scroll.max > 0, `${route} 无法纵向滚动`);
    }
  });

  await check('移动端会议房间全屏隐藏底部导航', async () => {
    const bootstrap = await (
      await fetch(base + '/api/bootstrap', { headers: { Authorization: `Bearer ${token}` } })
    ).json();
    const meeting = bootstrap.meetings.find((item) => item.status !== 'ended' && !item.hasPassword);
    assert(meeting, '没有可加入的公开会议');
    await mobile.goto(base + `/meetings/${meeting.id}`, { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.room');
    const state = await mobile.evaluate(() => ({
      cls: document.querySelector('.shell').classList.contains('immersive'),
      nav: getComputedStyle(document.querySelector('.mobile-nav')).display
    }));
    assert(state.cls, '会议房间未进入全屏模式');
    assert(state.nav === 'none', `会议房间底部导航未隐藏 display=${state.nav}`);
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-meeting-room.jpg'), type: 'jpeg', quality: 82 });
  });


  await check('移动端消息入口保持会话列表且名称无多余空格', async () => {
    await mobile.goto(base + '/chat', { waitUntil: 'domcontentloaded' });
    await mobile.waitForFunction(
      () => Boolean(document.querySelector('.conv-item')) && !document.querySelector('.boot'),
      { timeout: 20000 }
    );
    await new Promise((resolve) => setTimeout(resolve, 900));
    const state = await mobile.evaluate(() => ({
      path: location.pathname,
      pane: getComputedStyle(document.querySelector('.conv-pane')).display,
      names: [...document.querySelectorAll('.conv-name .nowrap')].map((el) => el.textContent || '')
    }));
    assert(state.path === '/chat', `移动端消息入口跳转到了 ${state.path}`);
    assert(state.pane === 'flex', `会话列表未显示 display=${state.pane}`);
    assert(state.names.length > 0, '会话名称为空');
    assert(state.names.every((name) => !name.includes(' ')), `名称仍含空格: ${state.names.join(',')}`);
  });

  await check('移动端底部导航消息入口回到会话列表', async () => {
    await mobile.goto(base + '/workbench', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.hero');
    await mobile.evaluate(() => {
      const link = [...document.querySelectorAll('.mobile-nav a')].find((el) => el.textContent?.includes('消息'));
      link?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
    await mobile.waitForFunction(
      () => location.pathname === '/chat' && Boolean(document.querySelector('.conv-item')),
      { timeout: 8000 }
    );
    const pane = await mobile.evaluate(() => getComputedStyle(document.querySelector('.conv-pane')).display);
    assert(pane === 'flex', `点击消息后未回到会话列表 display=${pane}`);
  });

  await check('移动端云盘布局完整且卡片可读', async () => {
    await mobile.goto(base + '/drive', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.upload-zone');
    const state = await mobile.evaluate(() => {
      const layout = getComputedStyle(document.querySelector('.drive-layout')).gridTemplateColumns;
      const card = document.querySelector('.file-card')?.getBoundingClientRect();
      return {
        layout,
        cardWidth: card?.width || 0,
        overflow: document.documentElement.scrollWidth - window.innerWidth
      };
    });
    assert(!state.layout.includes(' '), `云盘仍为多列布局: ${state.layout}`);
    assert(state.cardWidth > 280, `文件卡片过窄: ${state.cardWidth}px`);
    assert(state.overflow <= 4, `云盘横向溢出 ${state.overflow}px`);
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-drive.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端语音消息使用定制播放控件', async () => {
    const sampleRate = 8000;
    const pcm = Buffer.alloc(sampleRate * 2);
    const header = Buffer.alloc(44);
    header.write('RIFF', 0);
    header.writeUInt32LE(36 + pcm.length, 4);
    header.write('WAVE', 8);
    header.write('fmt ', 12);
    header.writeUInt32LE(16, 16);
    header.writeUInt16LE(1, 20);
    header.writeUInt16LE(1, 22);
    header.writeUInt32LE(sampleRate, 24);
    header.writeUInt32LE(sampleRate * 2, 28);
    header.writeUInt16LE(2, 32);
    header.writeUInt16LE(16, 34);
    header.write('data', 36);
    header.writeUInt32LE(pcm.length, 40);
    const dataUrl = `data:audio/wav;base64,${Buffer.concat([header, pcm]).toString('base64')}`;
    const upload = await fetch(base + '/api/drive/upload', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
      body: JSON.stringify({
        name: `语音-${Date.now()}.wav`,
        dataUrl,
        parentId: null,
        size: pcm.length,
        visibility: 'conversation'
      })
    });
    const uploaded = await upload.json();
    assert(uploaded.item?.id, '语音上传失败');
    const sent = await fetch(base + '/api/conversations/c12/messages', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
      body: JSON.stringify({
        type: 'voice',
        content: '',
        meta: {
          url: `/api/files/${uploaded.item.id}`,
          fileId: uploaded.item.id,
          duration: 1,
          name: uploaded.item.name
        }
      })
    });
    assert(sent.ok, '语音消息发送失败');
    await mobile.goto(base + '/chat/c12', { waitUntil: 'domcontentloaded' });
    await mobile.waitForFunction(() => Boolean(document.querySelector('.voice-player')), { timeout: 20000 });
    const state = await mobile.evaluate(() => {
      const button = document.querySelector('.voice-play');
      return {
        player: Boolean(document.querySelector('.voice-player')),
        native: document.querySelectorAll('audio[controls]').length,
        playSize: button ? button.getBoundingClientRect().height : 0,
        track: Boolean(document.querySelector('.voice-track'))
      };
    });
    assert(state.player, '未渲染定制语音播放器');
    assert(state.native === 0, `仍存在原生播放控件 ${state.native} 个`);
    assert(state.playSize >= 26, `播放按钮过小 ${state.playSize}px`);
    assert(state.track, '缺少语音进度轨道');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-voice-player.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('消息发送者名称无多余空格', async () => {
    await mobile.goto(base + '/chat/c11', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.msg-meta');
    const names = await mobile.evaluate(() =>
      [...document.querySelectorAll('.msg-meta strong')].map((el) => el.textContent || '')
    );
    assert(names.length > 0, '未渲染发送者名称');
    assert(names.every((name) => !name.includes(' ')), `发送者名称含空格: ${names.join(',')}`);
  });

  await check('语音发送为按住说话', async () => {
    const state = await mobile.evaluate(() => {
      const button = document.querySelector('.voice-hold');
      return {
        exists: Boolean(button),
        label: button?.getAttribute('aria-label') || '',
        cls: button?.className || ''
      };
    });
    assert(state.exists, '未找到语音按钮');
    assert(state.label === '按住说话', `语音按钮提示不正确: ${state.label}`);
    assert(state.cls.includes('voice-hold'), '语音按钮缺少长按样式');
  });

  await check('全局拦截浏览器菜单、复制与缩放', async () => {
    await mobile.goto(base + '/workbench', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.hero');
    const state = await mobile.evaluate(() => {
      const contextEvent = new MouseEvent('contextmenu', { bubbles: true, cancelable: true });
      document.body.dispatchEvent(contextEvent);
      const selectEvent = new Event('selectstart', { bubbles: true, cancelable: true });
      document.body.dispatchEvent(selectEvent);
      return {
        contextPrevented: contextEvent.defaultPrevented,
        selectPrevented: selectEvent.defaultPrevented,
        userSelect: getComputedStyle(document.body).userSelect,
        viewport: document.querySelector('meta[name="viewport"]')?.getAttribute('content') || ''
      };
    });
    assert(state.contextPrevented, '原生右键/长按菜单未拦截');
    assert(state.selectPrevented, '文本选择未拦截');
    assert(state.userSelect === 'none', `页面仍允许选择文本 user-select=${state.userSelect}`);
    assert(state.viewport.includes('user-scalable=no'), '移动端缩放未禁用');
    assert(state.viewport.includes('maximum-scale=1.0'), '最大缩放未限制');
  });

  await check('移动端群消息更多菜单可打开且不被裁剪', async () => {
    await mobile.goto(base + '/chat/c2', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.chat-more-wrap');
    await mobile.evaluate(() =>
      document.querySelector('.chat-more-wrap .icon-btn')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    );
    await mobile.waitForSelector('.chat-more-menu', { visible: true, timeout: 8000 });
    const state = await mobile.evaluate(() => {
      const menu = document.querySelector('.chat-more-menu');
      const rect = menu.getBoundingClientRect();
      const center = document.elementFromPoint(Math.round(rect.left + rect.width / 2), Math.round(rect.top + 10));
      return {
        buttons: menu.querySelectorAll('button').length,
        inside: rect.right <= window.innerWidth + 1 && rect.bottom <= window.innerHeight + 1,
        onTop: Boolean(center?.closest('.chat-more-menu'))
      };
    });
    assert(state.buttons === 4, `更多菜单项数量异常: ${state.buttons}`);
    assert(state.inside, '更多菜单超出视口');
    assert(state.onTop, '更多菜单被其他元素遮挡');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-chat-more.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端页面底部内容不被底栏遮挡', async () => {
    for (const route of ['/workbench', '/contacts', '/approvals', '/documents', '/calendar', '/hr', '/admin', '/settings']) {
      await mobile.goto(base + route, { waitUntil: 'domcontentloaded' });
      await waitApp(mobile, '.page');
      const state = await mobile.evaluate(() => {
        const shell = document.querySelector('.shell-content');
        shell.scrollTop = 999999;
        const navTop = document.querySelector('.mobile-nav').getBoundingClientRect().top;
        const pageEl = document.querySelector('.page');
        const kids = [...pageEl.children].filter((el) => getComputedStyle(el).display !== 'none');
        const last = kids[kids.length - 1];
        return { navTop, lastBottom: last ? last.getBoundingClientRect().bottom : 0 };
      });
      assert(state.lastBottom <= state.navTop - 8, `${route} 底部内容被遮挡 ${Math.round(state.lastBottom - state.navTop)}px`);
    }
  });

  await check('移动端通讯录组织架构抽屉可用', async () => {
    await mobile.goto(base + '/contacts', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.contacts-mobile-org');
    await mobile.evaluate(() => document.querySelector('.org-trigger')?.dispatchEvent(new MouseEvent('click', { bubbles: true })));
    await mobile.waitForSelector('.org-list button', { visible: true, timeout: 8000 });
    const state = await mobile.evaluate(() => ({
      drawer: Boolean(document.querySelector('.drawer')),
      items: document.querySelectorAll('.org-list button').length,
      active: document.querySelector('.org-list button.active')?.textContent?.trim() || ''
    }));
    assert(state.drawer, '组织架构抽屉未打开');
    assert(state.items >= 5, `组织架构部门数量不足: ${state.items}`);
    assert(state.active.includes('全部成员'), '组织架构当前部门未高亮');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-contacts-org.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端长页面提供二级菜单收敛内容', async () => {
    const pages = [
      ['/workbench', '日程待办', '.wb-side', '.wb-apps'],
      ['/drive', '存储与说明', '.drive-side', '.drive-main'],
      ['/calendar', '日程与待办', '.calendar-layout > aside', '.month-card'],
      ['/attendance', '打卡记录', '.att-records', '.att-clock'],
      ['/moments', '我的与发布', '.moments-side', '.moments-feed']
    ];
    for (const [route, tabText, visibleSelector, hiddenSelector] of pages) {
      await mobile.goto(base + route, { waitUntil: 'domcontentloaded' });
      await waitApp(mobile, '.page-tabs');
      const tabsVisible = await mobile.evaluate(() => getComputedStyle(document.querySelector('.page-tabs')).display !== 'none');
      assert(tabsVisible, `${route} 二级菜单未显示`);
      await mobile.evaluate((text) => {
        const tab = [...document.querySelectorAll('.page-tabs .tab')].find((el) => el.textContent?.includes(text));
        tab?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      }, tabText);
      await new Promise((resolve) => setTimeout(resolve, 350));
      const state = await mobile.evaluate(
        ({ visibleSelector, hiddenSelector }) => ({
          visible: getComputedStyle(document.querySelector(visibleSelector)).display,
          hidden: getComputedStyle(document.querySelector(hiddenSelector)).display
        }),
        { visibleSelector, hiddenSelector }
      );
      assert(state.visible !== 'none', `${route} 切换到「${tabText}」后内容未显示`);
      assert(state.hidden === 'none', `${route} 切换到「${tabText}」后原内容未隐藏`);
    }
  });

  await check('移动端公告详情布局正常', async () => {
    const bootstrap = await (
      await fetch(base + '/api/bootstrap', { headers: { Authorization: `Bearer ${token}` } })
    ).json();
    const announcement = bootstrap.announcements[0];
    await mobile.goto(base + `/announcements/${announcement.id}`, { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.announce-layout');
    const state = await mobile.evaluate(() => {
      const h1 = document.querySelector('.announce-detail h1');
      const rect = h1.getBoundingClientRect();
      const columns = getComputedStyle(document.querySelector('.announce-layout')).gridTemplateColumns;
      return { width: rect.width, height: rect.height, columns };
    });
    assert(state.width > 240, `公告标题区域过窄: ${Math.round(state.width)}px`);
    assert(state.height < 140, `公告标题异常换行: ${Math.round(state.height)}px`);
    assert(!state.columns.includes(' '), `公告详情仍为多列: ${state.columns}`);
    await assertNoOverflow(mobile, '移动端公告详情');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-announcement-detail.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端工作台与朋友圈布局', async () => {
    await mobile.goto(base + '/workbench', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.hero');
    await assertNoOverflow(mobile, '移动端工作台');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-workbench.jpg'), type: 'jpeg', quality: 82 });
    await mobile.goto(base + '/moments', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.moments-layout');
    await assertNoOverflow(mobile, '移动端朋友圈');
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-moments.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端审批主从布局可纵向滚动', async () => {
    await mobile.goto(base + '/approvals', { waitUntil: 'domcontentloaded' });
    await waitApp(mobile, '.split-layout');
    await assertNoOverflow(mobile, '移动端审批');
    const columns = await mobile.evaluate(
      () => getComputedStyle(document.querySelector('.split-layout')).gridTemplateColumns
    );
    const columnCount = (columns.match(/\d+(\.\d+)?px/g) || []).length;
    assert(columnCount === 1, `审批仍未单列: ${columns}`);
    await mobile.screenshot({ path: path.join(shotDir, 'mobile-approvals.jpg'), type: 'jpeg', quality: 82 });
  });

  await check('移动端全部业务页面无横向溢出', async () => {
    for (const [route, selector] of routes) {
      await mobile.goto(base + route, { waitUntil: 'domcontentloaded' });
      await waitApp(mobile, selector);
      await assertNoOverflow(mobile, `移动端 ${route}`);
    }
  });

  await check('页面无 JavaScript 运行时异常', async () => {
    assert(pageErrors.length === 0, pageErrors.join(' | '));
  });
} finally {
  await browser.close();
}

const total = results.length;
console.log(`\n${total - failed}/${total} 项通过`);
console.log(`截图目录：${shotDir}`);
process.exit(failed === 0 ? 0 : 1);
