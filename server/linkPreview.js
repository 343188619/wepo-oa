import net from 'node:net';
import { lookup } from 'node:dns/promises';
import { URL } from 'node:url';

/**
 * 链接卡片解析（OA 消息链接 → 服务端抓取标题/摘要/预览图/图标 + 官方认证判定）。
 * 仅允许 http/https，并拦截内网/回环/链路本地地址，避免 SSRF。
 */

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36 WepoPreview/1.0';

// 官方认证域名表（主域名与任意子域名、任意协议、任意路径/参数均命中）
const OFFICIAL_DOMAINS = [
  { domain: 'wepo2021.org', authority: true, organization: '维科生态协会官方网站', siteName: '维科生态协会' },
  { domain: 'wep2021.org', authority: true, organization: '维科生态协会官方网站', siteName: '维科生态协会' },
  { domain: 'danlanben.org', authority: false, organization: '', siteName: '' },
  { domain: 'kangchaokai.top', authority: false, organization: '', siteName: '' },
  { domain: 'qinglanshixing.com', authority: false, organization: '', siteName: '' }
];

// 政府 / 教育 / 国际权威组织 / 中央权威媒体等域名后缀与白名单
const AUTHORITY_SUFFIXES = [
  '.gov', '.gov.cn', '.gov.hk', '.gov.mo', '.gov.tw', '.gov.uk', '.gov.au', '.gov.sg', '.gov.jp',
  '.go.jp', '.go.kr', '.gov.in', '.gov.ca', '.gc.ca', '.gov.nz', '.gov.za', '.gov.br', '.gov.ru',
  '.europa.eu', '.mil', '.int', '.edu', '.edu.cn', '.edu.hk', '.edu.tw', '.edu.mo', '.edu.sg',
  '.edu.au', '.edu.uk', '.ac.cn', '.ac.uk', '.ac.jp', '.ac.kr', '.ac.nz', '.ac.in'
];
const AUTHORITY_EXACT = [
  'un.org', 'who.int', 'wto.org', 'imf.org', 'worldbank.org', 'unesco.org', 'unicef.org', 'unhcr.org',
  'ilo.org', 'undp.org', 'iso.org', 'iec.ch', 'itu.int', 'ietf.org', 'w3.org', 'icann.org', 'iana.org',
  'ieee.org', 'apnic.net', 'ripe.net', 'arin.net', 'lacnic.net', 'afrinic.net', 'oecd.org', 'apec.org',
  'xinhuanet.com', 'news.cn', 'people.com.cn', 'cctv.com', 'cctv.cn', 'chinadaily.com.cn',
  'chinanews.com.cn', 'gmw.cn', 'ce.cn', 'cnr.cn', 'cri.cn', 'china.org.cn', 'csrc.gov.cn', 'pbc.gov.cn',
  'mof.gov.cn', 'mfa.gov.cn', 'most.gov.cn', 'miit.gov.cn', 'moe.gov.cn', 'mohrss.gov.cn', 'nhc.gov.cn'
];

const FILE_EXT_BLOCK = new Set([
  'pdf', 'png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg', 'ico', 'mp3', 'mp4', 'mov', 'avi', 'mkv',
  'zip', 'rar', '7z', 'tar', 'gz', 'apk', 'ipa', 'exe', 'dmg', 'doc', 'docx', 'xls', 'xlsx', 'ppt',
  'pptx', 'txt', 'csv', 'json', 'xml', 'html', 'htm', 'js', 'css', 'md'
]);

const COMMON_TLDS = new Set([
  'com', 'cn', 'org', 'net', 'io', 'top', 'cc', 'me', 'co', 'info', 'biz', 'gov', 'edu', 'xyz', 'app',
  'dev', 'ai', 'tv', 'tech', 'site', 'online', 'store', 'vip', 'pro', 'club', 'life', 'news', 'world',
  'global', 'int', 'mil', 'hk', 'tw', 'mo', 'jp', 'kr', 'sg', 'uk', 'us', 'de', 'fr', 'ru', 'in', 'au',
  'ca', 'ch', 'eu', 'nl', 'se', 'no', 'fi', 'dk', 'es', 'it', 'br', 'mx', 'nz', 'za', 'ae', 'sa', 'th',
  'vn', 'my', 'ph', 'id', 'link', 'live', 'work', 'team', 'group', 'cloud', 'page', 'wiki'
]);

const previewCache = new Map();
const PREVIEW_TTL_MS = 10 * 60 * 1000;
const PREVIEW_CACHE_MAX = 200;

const imageCache = new Map();
let imageCacheBytes = 0;
const IMAGE_TTL_MS = 30 * 60 * 1000;
const IMAGE_CACHE_MAX_BYTES = 20 * 1024 * 1024;
const IMAGE_MAX_BYTES = 3 * 1024 * 1024;

export function normalizeHost(hostname) {
  return String(hostname || '')
    .trim()
    .toLowerCase()
    .replace(/\.+$/, '')
    .replace(/^\[|\]$/g, '');
}

/** 把任意输入（无协议短链、主域名/子域名、带路径/参数/端口）规范为可请求的 http(s) URL。 */
export function normalizeLink(input) {
  let raw = String(input || '').trim();
  if (!raw) return null;
  raw = raw.replace(/^[<（(\[【「]+/, '').replace(/[>）)\]】」】，。；、！？,.;:!?]+$/g, '').trim();
  if (!raw) return null;
  if (raw.startsWith('//')) {
    raw = 'https:' + raw;
  } else if (!/^https?:\/\//i.test(raw)) {
    if (/^[a-z][a-z0-9+.-]*:/i.test(raw)) return null;
    raw = 'https://' + raw;
  }
  let u;
  try {
    u = new URL(raw);
  } catch {
    return null;
  }
  if (!/^https?:$/.test(u.protocol)) return null;
  const host = normalizeHost(u.hostname);
  if (!host || (!host.includes('.') && !net.isIP(host))) return null;
  u.hash = '';
  return { url: u.toString(), host, pathname: u.pathname || '/' };
}

function validTld(host) {
  if (net.isIP(host)) return false;
  const labels = host.split('.').filter(Boolean);
  if (labels.length < 2) return false;
  const tld = labels[labels.length - 1];
  if (tld.startsWith('xn--')) return true;
  if (!/^[a-z]{2,24}$/.test(tld)) return false;
  if (tld.length === 2) return true;
  return COMMON_TLDS.has(tld);
}

/** 从一段文本中提取第一个可识别的链接（支持无协议、短链、主域名/子域名）。 */
export function extractFirstUrl(text) {
  const source = String(text || '');
  const re = /(?:(?:https?:\/\/)|(?:www\.))?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+(?::\d{2,5})?(?:[/?#][^\s，。；、！？）)】》"'<>]*)?/gi;
  let match;
  while ((match = re.exec(source))) {
    const start = match.index;
    if (start > 0 && source[start - 1] === '@') continue;
    const end = start + match[0].length;
    if (end < source.length && /[a-z0-9@]/i.test(source[end])) continue;
    const candidate = match[0].replace(/[.,;:!?，。；：！？）)】》]+$/g, '');
    const normalized = normalizeLink(candidate);
    if (!normalized) continue;
    const labels = normalized.host.split('.');
    const tld = labels[labels.length - 1];
    if (!validTld(normalized.host)) continue;
    if (FILE_EXT_BLOCK.has(tld)) continue;
    if (candidate === normalized.host && source.slice(start, end).includes('@')) continue;
    if (normalized.pathname === '/' && FILE_EXT_BLOCK.has(tld)) continue;
    return normalized.url;
  }
  return null;
}

function isAuthorityHost(host) {
  const h = normalizeHost(host);
  if (!h) return false;
  if (AUTHORITY_SUFFIXES.some((suffix) => h === suffix.slice(1) || h.endsWith(suffix))) return true;
  if (AUTHORITY_EXACT.some((domain) => h === domain || h.endsWith('.' + domain))) return true;
  return false;
}

/** 认证判定：WEPO 官网为权威认证；其余官方域名/政府/教育/国际权威组织/中央媒体为官方认证。 */
export function evaluateVerification(host) {
  const h = normalizeHost(host);
  for (const item of OFFICIAL_DOMAINS) {
    if (h === item.domain || h.endsWith('.' + item.domain)) {
      return {
        verified: true,
        official: true,
        authority: Boolean(item.authority),
        verifiedLabel: item.authority ? '权威认证' : '官方认证',
        organization: item.organization || '',
        siteName: item.siteName || ''
      };
    }
  }
  if (isAuthorityHost(h)) {
    return {
      verified: true,
      official: true,
      authority: false,
      verifiedLabel: '官方认证',
      organization: '',
      siteName: ''
    };
  }
  return {
    verified: false,
    official: false,
    authority: false,
    verifiedLabel: '',
    organization: '',
    siteName: ''
  };
}

function isPrivateIp(ip) {
  if (net.isIPv4(ip)) {
    const parts = ip.split('.').map(Number);
    if (parts.length !== 4 || parts.some((n) => !Number.isFinite(n))) return true;
    const [a, b] = parts;
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
    return false;
  }
  if (net.isIPv6(ip)) {
    const v = ip.toLowerCase();
    if (v === '::' || v === '::1') return true;
    if (v.startsWith('fc') || v.startsWith('fd') || v.startsWith('fe80') || v.startsWith('ff')) return true;
    if (v.startsWith('::ffff:')) {
      const tail = v.slice('::ffff:'.length);
      if (net.isIPv4(tail)) return isPrivateIp(tail);
    }
    return false;
  }
  return true;
}

async function assertPublicHost(hostname) {
  const host = normalizeHost(hostname);
  if (!host) throw new Error('INVALID_HOST');
  if (host === 'localhost' || host.endsWith('.localhost') || host.endsWith('.local') || host.endsWith('.internal')) {
    throw new Error('PRIVATE_HOST');
  }
  if (net.isIP(host)) {
    if (isPrivateIp(host)) throw new Error('PRIVATE_HOST');
    return;
  }
  const records = await lookup(host, { all: true, verbatim: true });
  if (!records || records.length === 0) throw new Error('DNS_NOT_FOUND');
  for (const record of records) {
    if (isPrivateIp(record.address)) throw new Error('PRIVATE_HOST');
  }
}

async function safeFetch(targetUrl, options = {}) {
  const {
    timeoutMs = 7000,
    maxBytes = 700 * 1024,
    accept = 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8'
  } = options;
  let current = targetUrl;
  for (let hop = 0; hop < 5; hop += 1) {
    const parsed = new URL(current);
    if (!/^https?:$/.test(parsed.protocol)) throw new Error('BAD_PROTOCOL');
    await assertPublicHost(parsed.hostname);
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const response = await fetch(current, {
        redirect: 'manual',
        signal: controller.signal,
        headers: {
          'User-Agent': UA,
          Accept: accept,
          'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.6'
        }
      });
      if ([301, 302, 303, 307, 308].includes(response.status)) {
        const location = response.headers.get('location');
        runCatching(response.body?.cancel());
        if (!location) throw new Error('REDIRECT_NO_LOCATION');
        current = new URL(location, current).toString();
        continue;
      }
      if (!response.ok) {
        runCatching(response.body?.cancel());
        throw new Error('HTTP_' + response.status);
      }
      const contentType = response.headers.get('content-type') || '';
      const reader = response.body?.getReader();
      if (!reader) throw new Error('EMPTY_BODY');
      const chunks = [];
      let total = 0;
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        if (!value) continue;
        total += value.length;
        if (total > maxBytes) {
          runCatching(reader.cancel());
          throw new Error('TOO_LARGE');
        }
        chunks.push(Buffer.from(value));
      }
      return { buffer: Buffer.concat(chunks), contentType, finalUrl: current };
    } finally {
      clearTimeout(timer);
    }
  }
  throw new Error('TOO_MANY_REDIRECTS');
}

function runCatching(promise) {
  if (promise && typeof promise.catch === 'function') promise.catch(() => {});
  return null;
}

function decodeEntities(value) {
  return String(value || '')
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;|&apos;/gi, "'")
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/gi, (_, num) => String.fromCodePoint(Number(num)));
}

function stripHtml(html) {
  return decodeEntities(
    String(html || '')
      .replace(/<script[\s\S]*?<\/script>/gi, ' ')
      .replace(/<style[\s\S]*?<\/style>/gi, ' ')
      .replace(/<[^>]+>/g, ' ')
  ).replace(/\s+/g, ' ').trim();
}

function decodeBody(buffer, contentType, headHint) {
  const head = headHint || buffer.subarray(0, 2048).toString('latin1');
  const headerMatch = /charset\s*=\s*["']?([\w-]+)/i.exec(contentType || '');
  const metaMatch = /<meta[^>]+charset\s*=\s*["']?([\w-]+)/i.exec(head);
  let charset = (headerMatch?.[1] || metaMatch?.[1] || 'utf-8').toLowerCase();
  if (charset === 'gb2312' || charset === 'gbk' || charset === 'gb_2312-80') charset = 'gb18030';
  try {
    return new TextDecoder(charset).decode(buffer);
  } catch {
    try {
      return new TextDecoder('utf-8').decode(buffer);
    } catch {
      return buffer.toString('utf8');
    }
  }
}

function parseAttributes(tag) {
  const attrs = {};
  const re = /([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))/g;
  let match;
  while ((match = re.exec(tag))) {
    attrs[match[1].toLowerCase()] = decodeEntities(match[2] ?? match[3] ?? match[4] ?? '');
  }
  return attrs;
}

function resolveHttpUrl(value, baseUrl) {
  const raw = String(value || '').trim();
  if (!raw || raw.startsWith('data:') || raw.startsWith('javascript:')) return '';
  try {
    const u = new URL(raw, baseUrl);
    if (!/^https?:$/.test(u.protocol)) return '';
    return u.toString();
  } catch {
    return '';
  }
}

function parseHtmlMeta(html, baseUrl) {
  const meta = {};
  const metaTags = html.match(/<meta\b[^>]*>/gi) || [];
  for (const tag of metaTags) {
    const attrs = parseAttributes(tag);
    const key = String(attrs.property || attrs.name || attrs.itemprop || '').toLowerCase();
    const value = attrs.content || attrs.value || '';
    if (key && value && !meta[key]) meta[key] = value;
  }
  const titleTag = /<title[^>]*>([\s\S]*?)<\/title>/i.exec(html);
  const title = meta['og:title'] || meta['twitter:title'] || (titleTag ? stripHtml(titleTag[1]) : '');
  const description = meta['og:description'] || meta['twitter:description'] || meta.description || meta['og:summary'] || '';
  const siteName = meta['og:site_name'] || meta['application-name'] || '';
  let image = meta['og:image:secure_url'] || meta['og:image'] || meta['og:image:url'] ||
    meta['twitter:image'] || meta['twitter:image:src'] || '';
  if (!image) {
    const imgTags = html.match(/<img\b[^>]*>/gi) || [];
    for (const tag of imgTags) {
      const attrs = parseAttributes(tag);
      const src = attrs.src || attrs['data-src'] || attrs['data-original'] || '';
      if (!src || /\.svg(?:$|\?)/i.test(src)) continue;
      const width = Number(attrs.width || 0);
      const height = Number(attrs.height || 0);
      if ((width && width < 120) || (height && height < 80)) continue;
      image = src;
      break;
    }
  }
  let favicon = '';
  const linkTags = html.match(/<link\b[^>]*>/gi) || [];
  for (const tag of linkTags) {
    const attrs = parseAttributes(tag);
    const rel = String(attrs.rel || '').toLowerCase();
    if (!/(^|\s)(icon|shortcut icon|apple-touch-icon|apple-touch-icon-precomposed)(\s|$)/.test(rel)) continue;
    if (attrs.href) {
      favicon = attrs.href;
      if (/apple-touch-icon/i.test(rel)) break;
    }
  }
  return {
    title: stripHtml(title).slice(0, 200),
    description: stripHtml(description).slice(0, 400),
    siteName: stripHtml(siteName).slice(0, 80),
    image: resolveHttpUrl(image, baseUrl),
    favicon: resolveHttpUrl(favicon, baseUrl) || resolveHttpUrl('/favicon.ico', baseUrl)
  };
}

function proxyImageUrl(sourceUrl) {
  if (!sourceUrl) return '';
  return `/api/link/image?url=${encodeURIComponent(sourceUrl)}`;
}

function previewCacheGet(key) {
  const hit = previewCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.at > PREVIEW_TTL_MS) {
    previewCache.delete(key);
    return null;
  }
  return hit.data;
}

function previewCacheSet(key, data) {
  previewCache.set(key, { at: Date.now(), data });
  if (previewCache.size > PREVIEW_CACHE_MAX) {
    const oldest = [...previewCache.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, 50);
    for (const [oldKey] of oldest) previewCache.delete(oldKey);
  }
}

/** 解析链接为卡片数据；抓取失败也会返回带域名/认证信息的兜底卡片。 */
export async function previewLink(input) {
  const normalized = normalizeLink(input);
  if (!normalized) return null;
  const cached = previewCacheGet(normalized.url);
  if (cached) return cached;
  const verification = evaluateVerification(normalized.host);
  const fallbackTitle = verification.authority
    ? (verification.organization || '维科生态协会官方网站')
    : (verification.siteName || verification.organization || normalized.host);
  let title = '';
  let description = '';
  let siteName = '';
  let image = '';
  let favicon = '';
  let finalUrl = normalized.url;
  let fetched = false;
  try {
    const response = await safeFetch(normalized.url, { timeoutMs: 6500, maxBytes: 700 * 1024 });
    finalUrl = response.finalUrl || normalized.url;
    const contentType = String(response.contentType || '').toLowerCase();
    if (contentType.includes('image/')) {
      fetched = true;
      image = finalUrl;
    } else if (!contentType || contentType.includes('html') || contentType.includes('xml') || contentType.includes('text/plain')) {
      const html = decodeBody(response.buffer, response.contentType);
      const parsed = parseHtmlMeta(html, finalUrl);
      title = parsed.title;
      description = parsed.description;
      siteName = parsed.siteName;
      image = parsed.image;
      favicon = parsed.favicon;
      fetched = true;
    }
  } catch (error) {
    // 抓取失败（超时/反爬/证书等）也返回兜底卡片，官方域名仍保留认证标识
  }
  const result = {
    url: normalized.url,
    finalUrl,
    host: normalized.host,
    title: (title || fallbackTitle || normalized.host).slice(0, 200),
    description: (description || '').slice(0, 400),
    image: proxyImageUrl(image),
    favicon: proxyImageUrl(favicon),
    siteName: (siteName || verification.siteName || verification.organization || normalized.host).slice(0, 80),
    official: Boolean(verification.official),
    authority: Boolean(verification.authority),
    verified: Boolean(verification.verified),
    verifiedLabel: verification.verifiedLabel || '',
    organization: verification.organization || '',
    fetched
  };
  previewCacheSet(normalized.url, result);
  return result;
}

function imageCacheGet(key) {
  const hit = imageCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.at > IMAGE_TTL_MS) {
    imageCache.delete(key);
    imageCacheBytes -= hit.entry.buffer.length;
    return null;
  }
  return hit.entry;
}

function imageCacheSet(key, entry) {
  imageCache.set(key, { at: Date.now(), entry });
  imageCacheBytes += entry.buffer.length;
  while (imageCache.size > 80 || imageCacheBytes > IMAGE_CACHE_MAX_BYTES) {
    const oldest = [...imageCache.entries()].sort((a, b) => a[1].at - b[1].at)[0];
    if (!oldest) break;
    imageCache.delete(oldest[0]);
    imageCacheBytes -= oldest[1].entry.buffer.length;
  }
}

/** 代理预览图/图标：服务端抓取后回传，规避外站防盗链、HTTP 明文与客户端 Token 外泄问题。 */
export async function fetchLinkImage(input) {
  const normalized = normalizeLink(input);
  if (!normalized) return null;
  const cached = imageCacheGet(normalized.url);
  if (cached) return cached;
  const response = await safeFetch(normalized.url, {
    timeoutMs: 8000,
    maxBytes: IMAGE_MAX_BYTES,
    accept: 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8'
  });
  const contentType = String(response.contentType || '').split(';')[0].trim().toLowerCase();
  if (!contentType.startsWith('image/')) throw new Error('NOT_IMAGE');
  if (contentType.includes('svg')) throw new Error('UNSUPPORTED_IMAGE');
  const entry = { buffer: response.buffer, contentType };
  imageCacheSet(normalized.url, entry);
  return entry;
}
