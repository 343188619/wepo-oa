import https from 'node:https';
import { createHmac, createHash } from 'node:crypto';
import { createGunzip } from 'node:zlib';

const hostOf = (bucket, region) => `${bucket}.cos.${region}.myqcloud.com`;
const sha1Hex = (value) => createHash('sha1').update(value).digest('hex');
const hmac = (key, value) => createHmac('sha1', key).update(value).digest();
const encodePath = (key) => key.split('/').map((part) => encodeURIComponent(part)).join('/');
const cosEncode = (value) => encodeURIComponent(String(value))
  .replace(/[!'()*]/g, (char) => `%${char.charCodeAt(0).toString(16).toUpperCase()}`);

export class CosStorage {
  constructor({ secretId, secretKey, bucket, region, prefix = 'wepo' }) {
    this.secretId = secretId;
    this.secretKey = secretKey;
    this.bucket = bucket;
    this.region = region;
    this.host = hostOf(bucket, region);
    this.prefix = String(prefix || 'wepo').replace(/^\/+|\/+$/g, '');
  }

  enabled() {
    return Boolean(this.secretId && this.secretKey && this.bucket && this.region);
  }

  keyFor(storedName, ownerId = 'shared') {
    let safeName = String(storedName || '').replace(/[^a-zA-Z0-9._-]/g, '_');
    // 腾讯云 COS 默认域名禁止分发 .apk / .ipa，改用 .bin 存储扩展名（下载时仍以原文件名返回）。
    if (/\.(apk|ipa)$/i.test(safeName)) safeName = safeName.replace(/\.(apk|ipa)$/i, '.bin');
    const safeOwner = String(ownerId || 'shared').replace(/[^a-zA-Z0-9_-]/g, '_');
    return `${this.prefix}/users/${safeOwner}/${safeName}`;
  }

  sign(method, pathname, headers, query = '', expires = 600) {
    const now = Math.floor(Date.now() / 1000);
    const keyTime = `${now};${now + expires}`;
    const signKey = hmac(this.secretKey, keyTime).toString('hex');
    const headerKeys = Object.keys(headers).map((key) => key.toLowerCase()).sort();
    const headerString = headerKeys.map((key) => `${key}=${cosEncode(headers[key])}`).join('&');
    const signedHeaders = headerKeys.join(';');
    const params = [...new URLSearchParams(query.replace(/^\?/, '')).entries()]
      .map(([key, value]) => [key.toLowerCase(), value])
      .sort(([a], [b]) => a.localeCompare(b));
    const paramKeys = params.map(([key]) => key);
    const paramString = params.map(([key, value]) => `${key}=${cosEncode(value)}`).join('&');
    const httpString = `${method.toLowerCase()}\n${pathname}\n${paramString}\n${headerString}\n`;
    const stringToSign = `sha1\n${keyTime}\n${sha1Hex(httpString)}\n`;
    const signature = createHmac('sha1', signKey).update(stringToSign).digest('hex');
    return `q-sign-algorithm=sha1&q-ak=${this.secretId}&q-sign-time=${keyTime}&q-key-time=${keyTime}&q-header-list=${signedHeaders}&q-url-param-list=${paramKeys.join(';')}&q-signature=${signature}`;
  }

  request(method, key, { body, headers = {}, query = '', timeout = 120000 } = {}) {
    const pathname = `/${encodePath(key)}`;
    const signedHeaders = { host: this.host, ...headers };
    const authorization = this.sign(method, pathname, signedHeaders, query);
    return new Promise((resolve, reject) => {
      const req = https.request({
        hostname: this.host,
        method,
        path: `${pathname}${query}`,
        headers: { ...signedHeaders, Authorization: authorization },
        timeout
      }, (res) => {
        const chunks = [];
        res.on('data', (chunk) => chunks.push(chunk));
        res.on('end', () => {
          const buffer = Buffer.concat(chunks);
          if (res.statusCode >= 200 && res.statusCode < 300) {
            resolve({ status: res.statusCode, headers: res.headers, body: buffer });
          } else {
            const error = new Error(`COS ${res.statusCode}: ${buffer.toString('utf8').slice(0, 1800)}`);
            error.status = res.statusCode;
            error.code = res.headers['x-cos-request-id'] || 'COS_ERROR';
            reject(error);
          }
        });
      });
      req.on('timeout', () => req.destroy(new Error('COS request timeout')));
      req.on('error', reject);
      if (body?.pipe) body.pipe(req);
      else if (body) req.end(body);
      else req.end();
    });
  }

  async putBuffer(key, buffer, contentType = 'application/octet-stream') {
    await this.request('PUT', key, {
      body: buffer,
      headers: {
        'content-type': contentType,
        'content-length': String(buffer.length),
        'x-cos-acl': 'private'
      },
      timeout: 300000
    });
    return key;
  }

  /** 服务端内部复制对象并替换元数据（用于把被 COS 默认域名限制的 APK/IPA 迁移到安全扩展名与安全 Content-Type）。 */
  async copyObject(fromKey, toKey, contentType = 'application/octet-stream') {
    const encodedSource = '/' + String(fromKey).split('/').map((part) => encodeURIComponent(part)).join('/');
    await this.request('PUT', toKey, {
      headers: {
        'x-cos-copy-source': `${this.host}${encodedSource}`,
        'x-cos-metadata-directive': 'Replaced',
        'content-type': contentType
      },
      timeout: 300000
    });
    return toKey;
  }

  async delete(key) {
    try {
      await this.request('DELETE', key);
    } catch (error) {
      if (error.status !== 404) throw error;
    }
  }

  async head(key) {
    try {
      const result = await this.request('HEAD', key);
      return { size: Number(result.headers['content-length'] || 0), etag: result.headers.etag || '' };
    } catch (error) {
      if (error.status === 404) return null;
      throw error;
    }
  }

  async getBuffer(key) {
    const result = await this.request('GET', key, { timeout: 300000 });
    return result.body;
  }

  async multipartInit(key, contentType) {
    const result = await this.request('POST', key, {
      query: '?uploads',
      headers: { 'content-type': contentType, 'x-cos-acl': 'private' }
    });
    const text = result.body.toString('utf8');
    const uploadId = /<UploadId>([^<]+)<\/UploadId>/.exec(text)?.[1];
    if (!uploadId) throw new Error('COS 未返回 UploadId');
    return uploadId;
  }

  async multipartPut(key, uploadId, partNumber, body) {
    const result = await this.request('PUT', key, {
      query: `?partNumber=${partNumber}&uploadId=${encodeURIComponent(uploadId)}`,
      body,
      headers: { 'content-length': String(body.length) },
      timeout: 300000
    });
    const etag = result.headers.etag || '';
    if (!etag) throw new Error('COS 分片缺少 ETag');
    return etag;
  }

  async multipartComplete(key, uploadId, parts) {
    const xml = `<CompleteMultipartUpload>${parts.map((part) =>
      `<Part><PartNumber>${part.number}</PartNumber><ETag>${part.etag}</ETag></Part>`).join('')}</CompleteMultipartUpload>`;
    await this.request('POST', key, {
      query: `?uploadId=${encodeURIComponent(uploadId)}`,
      body: Buffer.from(xml),
      headers: { 'content-type': 'application/xml', 'content-length': String(Buffer.byteLength(xml)) },
      timeout: 300000
    });
  }

  async multipartAbort(key, uploadId) {
    await this.request('DELETE', key, { query: `?uploadId=${encodeURIComponent(uploadId)}` });
  }

  /** 读取 gzip 对象并解压后直接响应；用于 COS 默认域名禁止分发的 APK。 */
  streamGunzipToResponse(key, res, originalSize) {
    const pathname = `/${encodePath(key)}`;
    const signedHeaders = { host: this.host };
    const authorization = this.sign('GET', pathname, signedHeaders, '');
    return new Promise((resolve, reject) => {
      const upstream = https.get({
        hostname: this.host,
        path: pathname,
        headers: { ...signedHeaders, Authorization: authorization },
        timeout: 600000
      }, (cosRes) => {
        if (cosRes.statusCode >= 400) {
          cosRes.resume();
          const error = new Error(`COS download ${cosRes.statusCode}`);
          error.status = cosRes.statusCode === 404 ? 404 : 502;
          reject(error);
          return;
        }
        res.setHeader('Content-Type', 'application/vnd.android.package-archive');
        res.setHeader('Content-Disposition', 'attachment; filename="wepo-android.apk"');
        res.setHeader('Content-Length', String(originalSize));
        res.setHeader('Cache-Control', 'no-cache');
        const gunzip = createGunzip();
        cosRes.pipe(gunzip).pipe(res);
        gunzip.on('error', reject);
        res.on('close', () => cosRes.destroy());
        res.on('finish', resolve);
      });
      upstream.on('timeout', () => upstream.destroy(new Error('COS download timeout')));
      upstream.on('error', reject);
    });
  }

  /** 代理下载：支持 Range，避免 15GB 文件经过 Node 整块内存。 */
  async streamToResponse(key, req, res, headers = {}) {
    const range = req.headers.range;
    const cosHeaders = { ...headers };
    if (range) cosHeaders.range = range;
    const pathname = `/${encodePath(key)}`;
    const signedHeaders = { host: this.host, ...cosHeaders };
    const authorization = this.sign('GET', pathname, signedHeaders, '');
    return new Promise((resolve, reject) => {
      const upstream = https.get({
        hostname: this.host,
        path: `${pathname}`,
        headers: { ...signedHeaders, Authorization: authorization },
        timeout: 600000
      }, (cosRes) => {
        if (cosRes.statusCode >= 400) {
          cosRes.resume();
          const error = new Error(`COS download ${cosRes.statusCode}`);
          error.status = cosRes.statusCode === 404 ? 404 : 502;
          reject(error);
          return;
        }
        res.status(cosRes.statusCode || 200);
        for (const name of ['content-length', 'content-range', 'content-type', 'etag', 'last-modified']) {
          if (cosRes.headers[name]) res.setHeader(name, cosRes.headers[name]);
        }
        res.setHeader('Accept-Ranges', 'bytes');
        cosRes.on('error', reject);
        res.on('close', () => cosRes.destroy());
        cosRes.pipe(res);
        cosRes.on('end', resolve);
      });
      upstream.on('timeout', () => upstream.destroy(new Error('COS download timeout')));
      upstream.on('error', reject);
    });
  }
}

let instance = null;
export function cosStorage() {
  if (instance) return instance;
  instance = new CosStorage({
    secretId: process.env.COS_SECRET_ID || '',
    secretKey: process.env.COS_SECRET_KEY || '',
    bucket: process.env.COS_BUCKET || '',
    region: process.env.COS_REGION || '',
    prefix: process.env.COS_PREFIX || 'wepo'
  });
  return instance;
}
