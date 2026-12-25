export const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六'];

export function initials(name: string) {
  if (!name) return '?';
  const clean = name.replace(/[^\u4e00-\u9fa5a-zA-Z]/g, '');
  if (/[\u4e00-\u9fa5]/.test(clean)) return clean.slice(-2);
  return clean.slice(0, 2).toUpperCase();
}

/** 展示名称：折叠多余空白，并去掉中英文/中文之间的空格，避免移动端出现过宽间隙 */
export function displayName(name: string) {
  return name
    .trim()
    .replace(/\s+/g, ' ')
    .replace(/([\u4e00-\u9fa5])\s+/g, '$1')
    .replace(/\s+([\u4e00-\u9fa5])/g, '$1');
}

export function groupLabel(name: string, type?: string) {
  if (type === 'direct') return name;
  const cleaned = name.replace(/^WEPO\s*/i, '').trim();
  const chinese = cleaned.match(/[\u4e00-\u9fa5]/g);
  if (chinese && chinese.length > 0) return chinese.slice(0, 2).join('');
  return cleaned.slice(0, 2).toUpperCase();
}

export function toneOf(id: string) {
  let hash = 0;
  for (let i = 0; i < id.length; i += 1) hash = (hash * 31 + id.charCodeAt(i)) % 9973;
  return hash % 4;
}

export function formatTime(value: string | null | undefined) {
  if (!value) return '--:--';
  const d = new Date(value);
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}

export function formatDateTime(value: string | null | undefined) {
  if (!value) return '—';
  const d = new Date(value);
  return `${d.getMonth() + 1}月${d.getDate()}日 ${formatTime(value)}`;
}

export function formatDate(value: string | null | undefined) {
  if (!value) return '—';
  const d = new Date(value);
  return `${d.getFullYear()}.${String(d.getMonth() + 1).padStart(2, '0')}.${String(d.getDate()).padStart(2, '0')}`;
}

export function relativeTime(value: string) {
  const diff = Date.now() - new Date(value).getTime();
  if (diff < 60_000) return '刚刚';
  if (diff < 3600_000) return `${Math.floor(diff / 60_000)} 分钟前`;
  if (diff < 86400_000) return `${Math.floor(diff / 3600_000)} 小时前`;
  if (diff < 7 * 86400_000) return `${Math.floor(diff / 86400_000)} 天前`;
  return formatDate(value).slice(5);
}

export function conversationTime(value: string) {
  const d = new Date(value);
  const now = new Date();
  const sameDay = d.toDateString() === now.toDateString();
  if (sameDay) return formatTime(value);
  if (d.getFullYear() === now.getFullYear()) return `${d.getMonth() + 1}/${d.getDate()}`;
  return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`;
}

export function dateKey(value: Date = new Date()) {
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
}

export function formatSize(bytes: number) {
  if (!bytes) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  let value = bytes;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  return `${value >= 10 || index === 0 ? Math.round(value) : value.toFixed(1)} ${units[index]}`;
}

/** 是否位于中国大陆范围外（境外无需做 GCJ-02 偏移）。 */
export function outOfChina(lat: number, lng: number) {
  return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271;
}

function transformLatGcj(x: number, y: number) {
  let ret = -100 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
  ret += ((20 * Math.sin(6 * x * Math.PI) + 20 * Math.sin(2 * x * Math.PI)) * 2) / 3;
  ret += ((20 * Math.sin(y * Math.PI) + 40 * Math.sin((y / 3) * Math.PI)) * 2) / 3;
  ret += ((160 * Math.sin((y / 12) * Math.PI) + 320 * Math.sin((y * Math.PI) / 30)) * 2) / 3;
  return ret;
}

function transformLngGcj(x: number, y: number) {
  let ret = 300 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
  ret += ((20 * Math.sin(6 * x * Math.PI) + 20 * Math.sin(2 * x * Math.PI)) * 2) / 3;
  ret += ((20 * Math.sin(x * Math.PI) + 40 * Math.sin((x / 3) * Math.PI)) * 2) / 3;
  ret += ((150 * Math.sin((x / 12) * Math.PI) + 300 * Math.sin((x / 30) * Math.PI)) * 2) / 3;
  return ret;
}

/**
 * WGS-84 → GCJ-02（高德/腾讯地图使用的国测局加密坐标）。
 * 浏览器与 App 的 GPS 定位为 WGS-84，直接拼到高德地图链接会偏移数百米，打开前必须转换。
 */
export function wgs84ToGcj02(lat: number, lng: number): { lat: number; lng: number } {
  if (outOfChina(lat, lng)) return { lat, lng };
  let dLat = transformLatGcj(lng - 105, lat - 35);
  let dLng = transformLngGcj(lng - 105, lat - 35);
  const radLat = (lat / 180) * Math.PI;
  let magic = Math.sin(radLat);
  magic = 1 - 0.00669342162296594323 * magic * magic;
  const sqrtMagic = Math.sqrt(magic);
  dLat = (dLat * 180) / (((6378245 * (1 - 0.00669342162296594323)) / (magic * sqrtMagic)) * Math.PI);
  dLng = (dLng * 180) / ((6378245 / sqrtMagic) * Math.cos(radLat) * Math.PI);
  return { lat: lat + dLat, lng: lng + dLng };
}

export function formatMoney(value: number | null) {
  if (value === null || value === undefined) return '—';
  return '¥' + value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function greeting() {
  const hour = new Date().getHours();
  if (hour < 6) return '夜深了';
  if (hour < 11) return '早上好';
  if (hour < 14) return '中午好';
  if (hour < 18) return '下午好';
  return '晚上好';
}

export function daysInMonth(year: number, month: number) {
  return new Date(year, month + 1, 0).getDate();
}

export function startWeekday(year: number, month: number) {
  return new Date(year, month, 1).getDay();
}

export function toLocalInput(value: string | Date) {
  const d = new Date(value);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}


/** 与安卓 Verification.isCouncilSubtree 同规则：理事会子树或显式 verified 才显示官方认证徽章。 */
const COUNCIL_ROOT_NAMES = new Set(['理事会（常务理事会）', '常任理事会', '常务理事会']);

export function isCouncilVerified(
  user: { deptId?: string; role?: string; verified?: boolean } | null | undefined,
  departments: { id: string; name: string; parentId?: string | null }[]
): boolean {
  if (!user || user.role === "bot") return false;
  if (typeof user.verified === "boolean") return user.verified;
  const roots = new Set(departments.filter((d) => COUNCIL_ROOT_NAMES.has(d.name)).map((d) => d.id));
  const byId = new Map(departments.map((d) => [d.id, d]));
  let current = user.deptId ? byId.get(user.deptId) : undefined;
  const seen = new Set<string>();
  while (current && !seen.has(current.id)) {
    seen.add(current.id);
    if (roots.has(current.id)) return true;
    if (!current.parentId) return false;
    current = byId.get(current.parentId);
  }
  return false;
}
