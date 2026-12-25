const CACHE = new Map();
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36';

function cacheGet(key) {
  const hit = CACHE.get(key);
  if (!hit) return null;
  if (Date.now() - hit.at > 10 * 60 * 1000) {
    CACHE.delete(key);
    return null;
  }
  return hit.data;
}

function cacheSet(key, data) {
  CACHE.set(key, { at: Date.now(), data });
  if (CACHE.size > 200) {
    const oldest = [...CACHE.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, 50);
    for (const [oldKey] of oldest) CACHE.delete(oldKey);
  }
}

function stripTags(value) {
  return String(value || '')
    .replace(/<script[\s\S]*?<\/script>/gi, '')
    .replace(/<style[\s\S]*?<\/style>/gi, '')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;|&apos;/gi, "'")
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, num) => String.fromCodePoint(Number(num)))
    .replace(/\s+/g, ' ')
    .trim();
}

async function fetchText(url, timeoutMs = 10000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      headers: {
        'User-Agent': UA,
        'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.6',
        Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8'
      },
      redirect: 'follow',
      signal: controller.signal
    });
    if (!response.ok) throw new Error(`HTTP_${response.status}`);
    return await response.text();
  } finally {
    clearTimeout(timer);
  }
}

function parseBing(html, limit) {
  const results = [];
  const blocks = String(html || '').split(/<li class="b_algo"/i).slice(1);
  for (const block of blocks) {
    const link = block.match(/<h2[^>]*>\s*<a[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/i);
    if (!link) continue;
    const url = link[1].replace(/&amp;/g, '&');
    const title = stripTags(link[2]);
    const snippet = stripTags((block.match(/<p[^>]*>([\s\S]*?)<\/p>/i) || [])[1] || '');
    if (!title || !/^https?:\/\//i.test(url)) continue;
    results.push({ title, url, snippet: snippet.slice(0, 220) });
    if (results.length >= limit) break;
  }
  return results;
}

function parseDuckDuckGo(html, limit) {
  const results = [];
  const re = /<a[^>]+class="[^"]*result__a[^"]*"[^>]+href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/gi;
  let match;
  while ((match = re.exec(html)) && results.length < limit) {
    let url = match[1].replace(/&amp;/g, '&');
    const encoded = /[?&]uddg=([^&]+)/.exec(url);
    if (encoded) url = decodeURIComponent(encoded[1]);
    const title = stripTags(match[2]);
    if (!title || !/^https?:\/\//i.test(url)) continue;
    const tail = html.slice(match.index, match.index + 1200);
    const snippet = stripTags((tail.match(/class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)<\/(?:a|div)>/i) || [])[1] || '');
    results.push({ title, url, snippet: snippet.slice(0, 220) });
  }
  return results;
}

export async function searchWeb(query, { limit = 5 } = {}) {
  const q = String(query || '').trim();
  if (!q) return { query: q, results: [] };
  const key = `web:${q}:${limit}`;
  const cached = cacheGet(key);
  if (cached) return cached;
  let results = [];
  try {
    results = parseRss(
      await fetchText(`https://news.google.com/rss/search?q=${encodeURIComponent(q)}&hl=zh-CN&gl=CN&ceid=CN:zh-Hans`),
      'Google 新闻',
      limit
    );
  } catch (error) {
    console.error('[wepo] Google 新闻搜索失败', error.message);
  }
  if (!results.length) {
    try {
      results = parseRss(
        await fetchText(`https://www.bing.com/search?q=${encodeURIComponent(q)}&format=rss&setlang=zh-Hans&count=10`),
        'Bing',
        limit
      );
    } catch (error) {
      console.error('[wepo] Bing RSS 搜索失败', error.message);
    }
  }
  if (!results.length) {
    try {
      results = parseBing(await fetchText(`https://www.bing.com/search?q=${encodeURIComponent(q)}&setlang=zh-Hans&count=10`), limit);
    } catch (error) {
      console.error('[wepo] Bing 搜索失败', error.message);
    }
  }
  if (!results.length) {
    try {
      results = parseDuckDuckGo(await fetchText(`https://html.duckduckgo.com/html/?q=${encodeURIComponent(q)}`), limit);
    } catch (error) {
      console.error('[wepo] DuckDuckGo 搜索失败', error.message);
    }
  }
  const data = { query: q, results };
  if (results.length) cacheSet(key, data);
  return data;
}

function parseRss(xml, source, limit) {
  const items = [];
  const blocks = String(xml || '').split(/<item[\s>]/i).slice(1);
  for (const block of blocks) {
    const title = stripTags((block.match(/<title[^>]*>([\s\S]*?)<\/title>/i) || [])[1] || '');
    let link = stripTags((block.match(/<link[^>]*>([\s\S]*?)<\/link>/i) || [])[1] || '');
    if (!link) {
      const attr = block.match(/<link[^>]*href="([^"]+)"/i);
      link = attr ? attr[1] : '';
    }
    const time = stripTags((block.match(/<pubDate[^>]*>([\s\S]*?)<\/pubDate>/i) || [])[1] || '');
    if (!title || !link) continue;
    if (/bing\.com\/news\/apiclick/i.test(link)) {
      const target = /[?&]url=([^&]+)/i.exec(link);
      if (target) {
        try {
          link = decodeURIComponent(target[1]);
        } catch {
          /* 保留原链接 */
        }
      }
    }
    items.push({ title, url: link, source, time, snippet: '' });
    if (items.length >= limit) break;
  }
  return items;
}

export async function newsDigest(topic = '', { limit = 6 } = {}) {
  const q = String(topic || '中国 科技 财经').trim();
  const key = `news:${q}:${limit}`;
  const cached = cacheGet(key);
  if (cached) return cached;
  const feeds = [
    ['Google 新闻', `https://news.google.com/rss/search?q=${encodeURIComponent(q)}&hl=zh-CN&gl=CN&ceid=CN:zh-Hans`],
    ['Bing 资讯', `https://www.bing.com/news/search?q=${encodeURIComponent(q)}&format=rss&setlang=zh-Hans`],
    ['BBC 中文', 'https://feeds.bbci.co.uk/zhongwen/simp/rss.xml']
  ];
  const items = [];
  const settled = await Promise.allSettled(feeds.map(([, url]) => fetchText(url, 9000)));
  settled.forEach((result, index) => {
    if (result.status !== 'fulfilled') return;
    items.push(...parseRss(result.value, feeds[index][0], limit));
  });
  const deduped = [];
  const seen = new Set();
  for (const item of items) {
    const marker = item.title.slice(0, 40);
    if (seen.has(marker)) continue;
    seen.add(marker);
    deduped.push(item);
    if (deduped.length >= limit) break;
  }
  const data = { topic: q, results: deduped };
  if (deduped.length) cacheSet(key, data);
  return data;
}
