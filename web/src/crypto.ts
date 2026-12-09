/**
 * 真实端到端加密：
 * - 每个账号在本机生成 ECDH P-256 身份密钥，公钥注册到服务端，私钥仅保存在本机。
 * - 单聊：双方 ECDH 协商出 AES-256-GCM 会话密钥，服务端只保存密文。
 * - 群聊：随机会话密钥，使用每位成员的公钥做 ECDH 包装后分发（密钥信封）。
 */

const encoder = new TextEncoder();
const decoder = new TextDecoder();

const privateKeyName = (userId: string) => `wepo.e2e.priv.${userId}`;
const publicKeyName = (userId: string) => `wepo.e2e.pub.${userId}`;

const directKeyCache = new Map<string, CryptoKey>();
const groupKeyCache = new Map<string, CryptoKey>();

export interface KeyEnvelope {
  iv: string;
  data: string;
}

export interface ConversationE2E {
  createdBy: string;
  envelopes: Record<string, KeyEnvelope>;
  createdAt?: string;
}

const E2E_DEFAULT_OFF_MARK = 'wepo.e2e.defaultOff.v276';
try {
  // 从 2.7.6 起默认关闭端到端加密：每个浏览器只强制关闭一次，之后可在“加密设置”中手动开启。
  if (!localStorage.getItem(E2E_DEFAULT_OFF_MARK)) {
    localStorage.setItem('wepo.e2e', 'off');
    localStorage.setItem(E2E_DEFAULT_OFF_MARK, '1');
  }
} catch {
  /* 隐私模式下忽略存储异常 */
}

export const encryptionEnabled = () => localStorage.getItem('wepo.e2e') === 'on';
export const setEncryptionEnabled = (enabled: boolean) =>
  localStorage.setItem('wepo.e2e', enabled ? 'on' : 'off');

function toBase64(bytes: Uint8Array) {
  let binary = '';
  bytes.forEach((byte) => (binary += String.fromCharCode(byte)));
  return btoa(binary);
}

function fromBase64(value: string) {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

export async function ensureIdentity(userId: string): Promise<JsonWebKey> {
  const storedPrivate = localStorage.getItem(privateKeyName(userId));
  const storedPublic = localStorage.getItem(publicKeyName(userId));
  if (storedPrivate && storedPublic) return JSON.parse(storedPublic);
  const pair = await crypto.subtle.generateKey(
    { name: 'ECDH', namedCurve: 'P-256' },
    true,
    ['deriveKey', 'deriveBits']
  );
  const privateJwk = await crypto.subtle.exportKey('jwk', pair.privateKey);
  const publicJwk = await crypto.subtle.exportKey('jwk', pair.publicKey);
  localStorage.setItem(privateKeyName(userId), JSON.stringify(privateJwk));
  localStorage.setItem(publicKeyName(userId), JSON.stringify(publicJwk));
  return publicJwk;
}

export function hasIdentity(userId: string) {
  return Boolean(localStorage.getItem(privateKeyName(userId)));
}

async function importPrivate(userId: string) {
  const raw = localStorage.getItem(privateKeyName(userId));
  if (!raw) throw new Error('本机缺少身份私钥');
  return crypto.subtle.importKey(
    'jwk',
    JSON.parse(raw),
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    ['deriveKey', 'deriveBits']
  );
}

async function importPublic(jwk: JsonWebKey) {
  return crypto.subtle.importKey(
    'jwk',
    jwk,
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    []
  );
}

async function deriveSharedAes(privateKey: CryptoKey, publicKey: CryptoKey) {
  const bits = await crypto.subtle.deriveBits({ name: 'ECDH', public: publicKey }, privateKey, 256);
  return crypto.subtle.importKey('raw', bits, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
}

async function directKey(meId: string, conversationId: string, peerPublicJwk: JsonWebKey) {
  const cacheKey = `${meId}:${conversationId}`;
  const cached = directKeyCache.get(cacheKey);
  if (cached) return cached;
  const privateKey = await importPrivate(meId);
  const publicKey = await importPublic(peerPublicJwk);
  const key = await deriveSharedAes(privateKey, publicKey);
  directKeyCache.set(cacheKey, key);
  return key;
}

async function encryptWithKey(key: CryptoKey, text: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, encoder.encode(text));
  return { content: toBase64(new Uint8Array(cipher)), iv: toBase64(iv) };
}

async function decryptWithKey(key: CryptoKey, content: string, iv: string) {
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: fromBase64(iv) },
    key,
    fromBase64(content)
  );
  return decoder.decode(plain);
}

export async function encryptDirect(
  meId: string,
  conversationId: string,
  peerPublicJwk: JsonWebKey,
  text: string
) {
  const key = await directKey(meId, conversationId, peerPublicJwk);
  return encryptWithKey(key, text);
}

export async function decryptDirect(
  meId: string,
  conversationId: string,
  peerPublicJwk: JsonWebKey,
  content: string,
  iv: string
) {
  try {
    const key = await directKey(meId, conversationId, peerPublicJwk);
    return await decryptWithKey(key, content, iv);
  } catch {
    return '［无法解密：密钥不匹配］';
  }
}

export async function createGroupKey(
  meId: string,
  conversationId: string,
  members: { userId: string; publicKey: JsonWebKey }[]
) {
  const raw = crypto.getRandomValues(new Uint8Array(32));
  const privateKey = await importPrivate(meId);
  const envelopes: Record<string, KeyEnvelope> = {};
  for (const member of members) {
    const publicKey = await importPublic(member.publicKey);
    const wrappingKey = await deriveSharedAes(privateKey, publicKey);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const wrapped = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, wrappingKey, raw);
    envelopes[member.userId] = { iv: toBase64(iv), data: toBase64(new Uint8Array(wrapped)) };
  }
  const groupKey = await crypto.subtle.importKey('raw', raw, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
  groupKeyCache.set(`${meId}:${conversationId}`, groupKey);
  return { envelopes };
}

export async function addGroupEnvelopes(
  meId: string,
  conversationId: string,
  groupRaw: Uint8Array,
  members: { userId: string; publicKey: JsonWebKey }[]
) {
  const privateKey = await importPrivate(meId);
  const envelopes: Record<string, KeyEnvelope> = {};
  for (const member of members) {
    const publicKey = await importPublic(member.publicKey);
    const wrappingKey = await deriveSharedAes(privateKey, publicKey);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const wrapped = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, wrappingKey, groupRaw);
    envelopes[member.userId] = { iv: toBase64(iv), data: toBase64(new Uint8Array(wrapped)) };
  }
  return envelopes;
}

export async function groupKey(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E,
  creatorPublicJwk: JsonWebKey
) {
  const cacheId = `${meId}:${conversationId}`;
  const cached = groupKeyCache.get(cacheId);
  if (cached) return cached;
  const envelope = e2e.envelopes[meId];
  if (!envelope) throw new Error('缺少本机会话密钥信封');
  const privateKey = await importPrivate(meId);
  const creatorPublic = await importPublic(creatorPublicJwk);
  const wrappingKey = await deriveSharedAes(privateKey, creatorPublic);
  const raw = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: fromBase64(envelope.iv) },
    wrappingKey,
    fromBase64(envelope.data)
  );
  const key = await crypto.subtle.importKey('raw', raw, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
  groupKeyCache.set(cacheId, key);
  return key;
}

export async function encryptGroup(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E,
  creatorPublicJwk: JsonWebKey,
  text: string
) {
  const key = await groupKey(meId, conversationId, e2e, creatorPublicJwk);
  return encryptWithKey(key, text);
}

export async function decryptGroup(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E,
  creatorPublicJwk: JsonWebKey,
  content: string,
  iv: string
) {
  try {
    const key = await groupKey(meId, conversationId, e2e, creatorPublicJwk);
    return await decryptWithKey(key, content, iv);
  } catch {
    return '［无法解密：群密钥不匹配］';
  }
}

export async function fingerprint(publicKeys: JsonWebKey[]) {
  const data = publicKeys
    .map((key) => JSON.stringify(key))
    .sort()
    .join('|');
  const digest = await crypto.subtle.digest('SHA-256', encoder.encode(data));
  return [...new Uint8Array(digest)]
    .slice(0, 8)
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('')
    .toUpperCase();
}

export function resetEncryptionCache() {
  directKeyCache.clear();
  groupKeyCache.clear();
}
