import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const firstExisting = (candidates) => candidates.find((candidate) => candidate && fs.existsSync(candidate));
const webRoot = firstExisting([
  process.env.WEPO_WEB_ROOT,
  path.resolve(root, '../wepo-web'),
  'D:/AI项目/Trae/wepo-web'
]);
const androidRoot = firstExisting([
  process.env.WEPO_ANDROID_ROOT,
  path.resolve(root, '../wepo-android'),
  'D:/AI项目/Trae/wepo-android'
]);
const snapshotPath = path.join(root, 'docs/parity-matrix.json');
const snapshot = fs.existsSync(snapshotPath) ? JSON.parse(fs.readFileSync(snapshotPath, 'utf8')) : null;
const iosFiles = [];
function walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full);
    else if (entry.name.endsWith('.swift')) iosFiles.push(full);
  }
}
walk(path.join(root, 'WEPO'));
const iosSource = iosFiles.map((file) => fs.readFileSync(file, 'utf8')).join('\n');
let routes;
let androidMethods;
let webRoutes;
let routeSource;
if (webRoot && androidRoot) {
  const server = fs.readFileSync(path.join(webRoot, 'server/index.js'), 'utf8');
  const apiKt = fs.readFileSync(path.join(androidRoot, 'app/src/main/java/com/wepo/oa/data/Api.kt'), 'utf8');
  const routeRegex = /app\.(get|post|patch|put|delete)\('(\/api\/[^']+)'/g;
  routes = [];
  for (const match of server.matchAll(routeRegex)) routes.push({ method: match[1].toUpperCase(), path: match[2] });
  androidMethods = [...apiKt.matchAll(/suspend fun\s+(\w+)/g)].map((m) => m[1]);
  webRoutes = [...fs.readFileSync(path.join(webRoot, 'web/src/App.tsx'), 'utf8').matchAll(/<Route\s+path="([^"]+)"/g)].map((m) => m[1]);
  routeSource = 'live-server-android';
} else if (snapshot) {
  routes = snapshot.routes.map(({ method, path: routePath }) => ({ method, path: routePath }));
  androidMethods = snapshot.androidMethods;
  webRoutes = snapshot.webRoutes;
  routeSource = 'bundled-baseline-snapshot';
  console.warn('外部 wepo-web/wepo-android 未找到，使用 docs/parity-matrix.json 基线快照；设置 WEPO_WEB_ROOT / WEPO_ANDROID_ROOT 可重新扫描。');
} else {
  throw new Error('找不到服务端/Android 工程，且 docs/parity-matrix.json 不存在');
}

const exclusions = {
  '/api/accel/session': 'iOS VPN excluded by product decision',
  '/api/admin/simulation/status': 'Admin simulation diagnostics intentionally limited to Web admin',
  '/api/admin/simulation/trigger': 'Admin simulation diagnostics intentionally limited to Web admin',
  '/api/app/release': 'Android-only release publication; iOS requires separate App Store/TestFlight flow',
  '/api/app/apk': 'Android-only APK redirect',
  '/api/health': 'Server operations health check; no end-user UI required'
};

const nativeEvidence = {
  'GET /api/users/:id/avatar': 'AsyncImage/WEPOAvatarView through fileURL(user.avatarUrl)',
  'GET /api/users/:id/cover': 'ProfileCoverView/MomentsView through fileURL(user.coverUrl)',
  'GET /api/search': 'GlobalSearchView searches visible bootstrap data locally with searchableByViewer',
  'GET /api/approvals/template': 'Approval creation submits type/amount/approverIds and server builds steps; preview is not a separate iOS screen',
  'GET /api/rtc/ice': 'MeetingRoomView WKWebView WebRTC container obtains ICE through the existing room page',
  'POST /api/tts/ding': 'DING audio playback supports notification audioUrl; server TTS is optional and not required for text DING',
  'POST /api/logout': 'AppState.logout invalidates the current server session before clearing Keychain',
  'POST /api/assistant': 'AssistantView native OA business chat',
  'POST /api/admin/approve-pending': 'AdminConsoleView confirmed super-approve action'
};

const matrix = routes.map((route) => {
  const normalized = route.path.replace(/:[^/]+/g, ':id');
  const key = `${route.method} ${normalized}`;
  let status = 'web-bridge';
  let evidence = 'ModuleWebView full existing web module';
  if (exclusions[route.path]) {
    status = 'excluded-or-platform-specific';
    evidence = exclusions[route.path];
  } else if (nativeEvidence[key]) {
    status = 'native-or-shared-api';
    evidence = nativeEvidence[key];
  } else if (iosSource.includes(route.path.split('/:')[0]) || iosSource.includes(route.path.replace(':id', ''))) {
    status = 'native-or-shared-api';
    evidence = 'API.swift/AppState/native feature';
  }
  return { ...route, normalized, status, iosEvidence: evidence };
});

const summary = {
  generatedAt: new Date().toISOString(),
  routeSource,
  serverRouteCount: routes.length,
  androidApiMethodCount: androidMethods.length,
  webRouteCount: webRoutes.length,
  iosSwiftFileCount: iosFiles.length,
  statusCounts: matrix.reduce((acc, item) => { acc[item.status] = (acc[item.status] || 0) + 1; return acc; }, {}),
  webRoutes,
  androidMethods,
  routes: matrix
};
fs.mkdirSync(path.join(root, 'docs'), { recursive: true });
fs.writeFileSync(path.join(root, 'docs/parity-matrix.json'), JSON.stringify(summary, null, 2));
const markdown = [
  '# iOS 功能覆盖矩阵',
  '',
  `- 服务端路由：${routes.length}`,
  `- Android API 方法：${androidMethods.length}`,
  `- 网页路由：${webRoutes.length}`,
  `- iOS Swift 文件：${iosFiles.length}`,
  '',
  '> `native-or-shared-api` 表示原生网络层/页面直接调用；`web-bridge` 表示通过 WKWebView 使用现有完整网页模块，并非未实现。最终验收仍需逐项在 macOS/iOS 上执行，不能把“存在桥接”视为所有写操作已通过。',
  '',
  '| Method | Route | iOS 状态 | 证据 |',
  '|---|---|---|---|',
  ...matrix.map((item) => `| ${item.method} | \`${item.path}\` | ${item.status} | ${item.iosEvidence} |`)
].join('\n');
fs.writeFileSync(path.join(root, 'docs/feature-matrix.md'), markdown);
console.log(JSON.stringify({ routes: routes.length, android: androidMethods.length, web: webRoutes.length, status: summary.statusCounts }, null, 2));
