/**
 * 端到端加密（多设备加固版）：
 * - 每个账号在本机生成 ECDH P-256 身份密钥，私钥仅保存在本机，公钥按设备注册到服务端（deviceId）。
 * - 单聊：每条消息生成随机 AES-256-GCM 内容密钥（CEK），用接收方全部设备与本人全部设备的公钥做 ECDH 包装，
 *   逐设备分发密钥信封（keyEnvelopes）；任一设备可用自己的私钥解出 CEK。
 *   若对方仍是旧版（没有设备密钥目录），回退到旧版单公钥 ECDH 直连方案。
 * - 群聊：随机群密钥，按成员全部设备分发 deviceEnvelopes（信封记录包装者 by，便于解包）；
 *   同时保留旧版单信封 envelopes 兼容旧客户端。任一已获得群密钥的成员都可为缺失设备补齐信封。
 * - 解密旧消息：用 keyHistory + deviceKeys + keys 逐个尝试候选公钥（AES-GCM 认证标签保证误判可忽略）。
 */

const encoder = new TextEncoder();
const decoder = new TextDecoder();

const privateKeyName = (userId: string) => `wepo.e2e.priv.${userId}`;
const publicKeyName = (userId: string) => `wepo.e2e.pub.${userId}`;
const DEVICE_ID_KEY = 'wepo.e2e.device';
const DEVICE_ID_RE = /^[A-Za-z0-9_.:-]{4,80}$/;

const wrapKeyCache = new Map<string, CryptoKey>();
const groupRawCache = new Map<string, Uint8Array>();

export interface KeyEnvelope {
  iv: string;
  data: string;
}

export interface DeviceEnvelope extends KeyEnvelope {
  by?: string;
}

export interface ConversationE2E {
  createdBy: string;
  envelopes: Record<string, KeyEnvelope>;
  deviceEnvelopes?: Record<string, Record<string, DeviceEnvelope>>;
  createdAt?: string;
  v?: number;
}

export interface KeyDirectory {
  publicKeys?: Record<string, JsonWebKey>;
  deviceKeys?: Record<string, Record<string, JsonWebKey>>;
  keyHistory?: Record<string, JsonWebKey[]>;
}

export interface DirectCipher {
  content: string;
  iv: string;
  keyEnvelopes?: Record<string, Record<string, KeyEnvelope>>;
}

const E2E_DEFAULT_ON_MARK = 'wepo.e2e.defaultOn.v340';
const LEGACY_DEFAULT_OFF_MARK = 'wepo.e2e.defaultOff.v276';
try {
  // 与移动端保持一致：新消息默认开启端到端加密。
  if (!localStorage.getItem(E2E_DEFAULT_ON_MARK)) {
    const legacyForcedOff = localStorage.getItem(LEGACY_DEFAULT_OFF_MARK) === '1';
    if (!localStorage.getItem('wepo.e2e') || legacyForcedOff) {
      localStorage.setItem('wepo.e2e', 'on');
    }
    localStorage.setItem(E2E_DEFAULT_ON_MARK, '1');
  }
} catch {
  /* 隐私模式下忽略存储异常 */
}

export const encryptionEnabled = () => {
  try {
    const stored = localStorage.getItem('wepo.e2e');
    return stored === null ? true : stored === 'on';
  } catch {
    return true;
  }
};
export const setEncryptionEnabled = (enabled: boolean) => {
  try {
    localStorage.setItem('wepo.e2e', enabled ? 'on' : 'off');
    localStorage.setItem(E2E_DEFAULT_ON_MARK, '1');
  } catch {
    /* ignore */
  }
};

function randomDeviceId() {
  try {
    if (typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  } catch {
    /* fallthrough */
  }
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
}

let fallbackDeviceId = '';
export function getDeviceId(): string {
  try {
    let id = localStorage.getItem(DEVICE_ID_KEY);
    if (!id || !DEVICE_ID_RE.test(id)) {
      id = randomDeviceId();
      localStorage.setItem(DEVICE_ID_KEY, id);
    }
    return id;
  } catch {
    if (!fallbackDeviceId) fallbackDeviceId = randomDeviceId();
    return fallbackDeviceId;
  }
}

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

export function ownPublicKey(userId: string): JsonWebKey | null {
  try {
    const raw = localStorage.getItem(publicKeyName(userId));
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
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
  try {
    return Boolean(localStorage.getItem(privateKeyName(userId)));
  } catch {
    return false;
  }
}

/* ------------------------------ 多密钥归档（兼容旧设备密钥） ------------------------------ */

export interface OwnKeyPair {
  privateKey: JsonWebKey;
  publicKey: JsonWebKey;
}

const privateHistoryName = (userId: string) => `wepo.e2e.privhs.${userId}`;

function pairFromRaw(privRaw: string | null, pubRaw: string | null): OwnKeyPair | null {
  try {
    if (!privRaw) return null;
    const privateKey = JSON.parse(privRaw) as JsonWebKey;
    let publicKey: JsonWebKey | null = pubRaw ? (JSON.parse(pubRaw) as JsonWebKey) : null;
    if (!publicKey && privateKey.x && privateKey.y) {
      publicKey = { kty: privateKey.kty || 'EC', crv: privateKey.crv, x: privateKey.x, y: privateKey.y };
    }
    if (!privateKey || !privateKey.d || !publicKey) return null;
    return { privateKey, publicKey };
  } catch {
    return null;
  }
}

/** 本账号可用的全部身份密钥对：当前主身份优先，其次换机/旧版本归档的旧私钥（用于解密旧消息）。 */
export function ownKeyPairs(userId: string): OwnKeyPair[] {
  const out: OwnKeyPair[] = [];
  const seen = new Set<string>();
  const add = (pair: OwnKeyPair | null) => {
    if (!pair) return;
    const sig = keySig(pair.publicKey);
    if (seen.has(sig)) return;
    seen.add(sig);
    out.push(pair);
  };
  try {
    add(pairFromRaw(localStorage.getItem(privateKeyName(userId)), localStorage.getItem(publicKeyName(userId))));
  } catch {
    /* ignore */
  }
  try {
    const raw = localStorage.getItem(privateHistoryName(userId));
    if (raw) {
      const list = JSON.parse(raw) as OwnKeyPair[];
      if (Array.isArray(list)) {
        list.forEach((item) => add(item && item.privateKey && item.publicKey ? item : null));
      }
    }
  } catch {
    /* ignore */
  }
  return out;
}

/** 把旧身份私钥放入归档（不影响当前主身份注册密钥），旧设备/旧版本加密的消息可逐个候选解密。 */
export function archiveKeyPair(userId: string, pair: OwnKeyPair) {
  try {
    if (!pair?.privateKey?.d || !pair.publicKey) return;
    const current = ownPublicKey(userId);
    if (current && keySig(current) === keySig(pair.publicKey)) return;
    const raw = localStorage.getItem(privateHistoryName(userId));
    const list: OwnKeyPair[] = raw ? (JSON.parse(raw) as OwnKeyPair[]) : [];
    const safe = Array.isArray(list) ? list.filter((item) => item && item.publicKey) : [];
    if (safe.some((item) => keySig(item.publicKey) === keySig(pair.publicKey))) return;
    safe.push({ privateKey: pair.privateKey, publicKey: pair.publicKey });
    localStorage.setItem(privateHistoryName(userId), JSON.stringify(safe.slice(-16)));
  } catch {
    /* ignore */
  }
}

function applyRestoredIdentity(userId: string, data: DecodedIdentityBackup, makePrimary: boolean): boolean {
  try {
    if (makePrimary) {
      const current = pairFromRaw(localStorage.getItem(privateKeyName(userId)), localStorage.getItem(publicKeyName(userId)));
      if (current && keySig(current.publicKey) !== keySig(data.publicKey)) archiveKeyPair(userId, current);
      localStorage.setItem(publicKeyName(userId), JSON.stringify(data.publicKey));
      localStorage.setItem(privateKeyName(userId), JSON.stringify(data.privateKey));
      if (data.deviceId && DEVICE_ID_RE.test(data.deviceId)) localStorage.setItem(DEVICE_ID_KEY, data.deviceId);
      resetEncryptionCache();
      return true;
    }
    archiveKeyPair(userId, { privateKey: data.privateKey, publicKey: data.publicKey });
    return true;
  } catch {
    return false;
  }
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
    { kty: jwk.kty || 'EC', crv: jwk.crv, x: jwk.x, y: jwk.y, ext: true },
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    []
  );
}

const keySig = (jwk: JsonWebKey | null | undefined) => `${jwk?.crv || ''}:${jwk?.x || ''}:${jwk?.y || ''}`;

function pushKey(list: JsonWebKey[], seen: Set<string>, jwk: JsonWebKey | null | undefined) {
  if (!jwk || jwk.kty !== 'EC' || !jwk.crv || !jwk.x || !jwk.y) return;
  const sig = keySig(jwk);
  if (seen.has(sig)) return;
  seen.add(sig);
  list.push({ kty: 'EC', crv: jwk.crv, x: jwk.x, y: jwk.y });
}

export function candidateKeys(directory: KeyDirectory | null | undefined, userId: string): JsonWebKey[] {
  const list: JsonWebKey[] = [];
  const seen = new Set<string>();
  const devices = directory?.deviceKeys?.[userId] || {};
  Object.values(devices).forEach((jwk) => pushKey(list, seen, jwk as JsonWebKey));
  (directory?.keyHistory?.[userId] || []).forEach((jwk) => pushKey(list, seen, jwk));
  pushKey(list, seen, directory?.publicKeys?.[userId]);
  return list;
}

/** 目录内全部已知公钥：包装者/发送方信息缺失时兜底尝试（AES-GCM 认证保证错误密钥不会误成功）。 */
function allCandidateKeys(directory: KeyDirectory | null | undefined): JsonWebKey[] {
  const list: JsonWebKey[] = [];
  const seen = new Set<string>();
  Object.values(directory?.deviceKeys || {}).forEach((devices) =>
    Object.values(devices || {}).forEach((jwk) => pushKey(list, seen, jwk as JsonWebKey))
  );
  Object.values(directory?.keyHistory || {}).forEach((items) =>
    (items || []).forEach((jwk) => pushKey(list, seen, jwk))
  );
  Object.values(directory?.publicKeys || {}).forEach((jwk) => pushKey(list, seen, jwk));
  return list;
}

function withAllCandidates(directory: KeyDirectory | null | undefined, base: JsonWebKey[]) {
  const list: JsonWebKey[] = [];
  const seen = new Set<string>();
  base.forEach((jwk) => pushKey(list, seen, jwk));
  allCandidateKeys(directory).forEach((jwk) => pushKey(list, seen, jwk));
  return list;
}

export function hasUsableKey(directory: KeyDirectory | null | undefined, userId: string): boolean {
  return candidateKeys(directory, userId).length > 0;
}

async function wrappingKeyFor(meId: string, pair: OwnKeyPair, target: JsonWebKey) {
  const cacheKey = `${meId}:${keySig(pair.publicKey)}:${keySig(target)}`;
  const cached = wrapKeyCache.get(cacheKey);
  if (cached) return cached;
  const privateKey = await crypto.subtle.importKey(
    'jwk',
    pair.privateKey,
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    ['deriveKey', 'deriveBits']
  );
  const publicKey = await importPublic(target);
  const bits = await crypto.subtle.deriveBits({ name: 'ECDH', public: publicKey }, privateKey, 256);
  const key = await crypto.subtle.importKey('raw', bits, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
  wrapKeyCache.set(cacheKey, key);
  return key;
}

/** 用当前主身份派生密钥（发送/包装新消息用）。 */
async function wrappingKey(meId: string, target: JsonWebKey) {
  const pairs = ownKeyPairs(meId);
  if (pairs.length > 0) return wrappingKeyFor(meId, pairs[0], target);
  const own = ownPublicKey(meId);
  const cacheKey = `${meId}:${own ? keySig(own) : ''}:${keySig(target)}`;
  const cached = wrapKeyCache.get(cacheKey);
  if (cached) return cached;
  const privateKey = await importPrivate(meId);
  const publicKey = await importPublic(target);
  const bits = await crypto.subtle.deriveBits({ name: 'ECDH', public: publicKey }, privateKey, 256);
  const key = await crypto.subtle.importKey('raw', bits, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
  wrapKeyCache.set(cacheKey, key);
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

async function wrapRaw(meId: string, target: JsonWebKey, raw: Uint8Array): Promise<KeyEnvelope | null> {
  try {
    const key = await wrappingKey(meId, target);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const wrapped = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, raw);
    return { iv: toBase64(iv), data: toBase64(new Uint8Array(wrapped)) };
  } catch {
    return null;
  }
}

async function unwrapRaw(meId: string, candidates: JsonWebKey[], envelope: KeyEnvelope): Promise<Uint8Array | null> {
  const pairs = ownKeyPairs(meId);
  const usable = pairs.length > 0 ? pairs : null;
  for (const cand of candidates) {
    if (usable) {
      for (const pair of usable) {
        try {
          const key = await wrappingKeyFor(meId, pair, cand);
          const raw = await crypto.subtle.decrypt(
            { name: 'AES-GCM', iv: fromBase64(envelope.iv) },
            key,
            fromBase64(envelope.data)
          );
          const bytes = new Uint8Array(raw);
          if (bytes.length === 32) return bytes;
        } catch {
          /* 尝试下一个候选公钥 / 旧私钥 */
        }
      }
    } else {
      try {
        const key = await wrappingKey(meId, cand);
        const raw = await crypto.subtle.decrypt(
          { name: 'AES-GCM', iv: fromBase64(envelope.iv) },
          key,
          fromBase64(envelope.data)
        );
        const bytes = new Uint8Array(raw);
        if (bytes.length === 32) return bytes;
      } catch {
        /* 尝试下一个候选公钥 */
      }
    }
  }
  return null;
}

async function importAesRaw(raw: Uint8Array) {
  return crypto.subtle.importKey('raw', raw, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
}

/* ------------------------------ 单聊 ------------------------------ */

export async function encryptDirect(
  meId: string,
  peerId: string,
  directory: KeyDirectory | null | undefined,
  text: string
): Promise<DirectCipher> {
  const deviceId = getDeviceId();
  const peerDevices = directory?.deviceKeys?.[peerId] || {};
  if (Object.keys(peerDevices).length > 0) {
    const raw = crypto.getRandomValues(new Uint8Array(32));
    const cek = await importAesRaw(raw);
    const enc = await encryptWithKey(cek, text);
    const keyEnvelopes: Record<string, Record<string, KeyEnvelope>> = {};
    const wrapUser = async (uid: string, devices: Record<string, JsonWebKey>) => {
      const inner: Record<string, KeyEnvelope> = {};
      for (const [devId, jwk] of Object.entries(devices)) {
        const wrapped = await wrapRaw(meId, jwk as JsonWebKey, raw);
        if (wrapped) inner[devId] = wrapped;
      }
      if (Object.keys(inner).length > 0) keyEnvelopes[uid] = inner;
    };
    await wrapUser(peerId, peerDevices);
    if (!keyEnvelopes[peerId] || Object.keys(keyEnvelopes[peerId]).length === 0) {
      throw new Error('无法为对方设备生成密钥信封');
    }
    const myDevices: Record<string, JsonWebKey> = { ...(directory?.deviceKeys?.[meId] || {}) };
    const myPub = ownPublicKey(meId);
    if (myPub) myDevices[deviceId] = myPub;
    await wrapUser(meId, myDevices);
    return { ...enc, keyEnvelopes };
  }
  // 旧版对端（只有单主公钥）：沿用单密钥 ECDH 直连，优先使用对端当前主公钥（而非历史公钥）。
  const legacyPrimary = directory?.publicKeys?.[peerId];
  const peerKeys = legacyPrimary ? [legacyPrimary] : candidateKeys(directory, peerId);
  if (peerKeys.length === 0) throw new Error('对方尚未注册加密密钥');
  const shared = await wrappingKey(meId, peerKeys[0]);
  return encryptWithKey(shared, text);
}

export async function decryptDirect(
  meId: string,
  message: { senderId: string; content: string; iv?: string | null; keyEnvelopes?: Record<string, Record<string, KeyEnvelope>> | null },
  peerId: string | null,
  directory: KeyDirectory | null | undefined
): Promise<string | null> {
  if (!message.iv) return null;
  const deviceId = getDeviceId();
  try {
    if (message.keyEnvelopes && typeof message.keyEnvelopes === 'object') {
      const mineMap = message.keyEnvelopes[meId] || {};
      // 当前设备信封优先，其次本账号旧设备信封（换机恢复 / 旧版本设备 ID 不同也能解开）
      const mineEnvelopes: KeyEnvelope[] = [];
      if (mineMap[deviceId] && typeof mineMap[deviceId].iv === 'string' && typeof mineMap[deviceId].data === 'string') {
        mineEnvelopes.push(mineMap[deviceId]);
      }
      for (const [devId, env] of Object.entries(mineMap)) {
        if (devId !== deviceId && env && typeof env.iv === 'string' && typeof env.data === 'string') {
          mineEnvelopes.push(env);
        }
      }
      if (mineEnvelopes.length === 0) return null;
      const senderKeys = candidateKeys(directory, message.senderId);
      if (message.senderId === meId) {
        const seen = new Set(senderKeys.map(keySig));
        ownKeyPairs(meId).forEach((pair) => pushKey(senderKeys, seen, pair.publicKey));
        const myPub = ownPublicKey(meId);
        if (myPub) pushKey(senderKeys, seen, myPub);
      }
      const candidates = withAllCandidates(directory, senderKeys);
      const pairs = ownKeyPairs(meId);
      for (const mine of mineEnvelopes) {
        for (const pair of pairs) {
          for (const cand of candidates) {
            try {
              const wrap = await wrappingKeyFor(meId, pair, cand);
              const rawBytes = await crypto.subtle.decrypt(
                { name: 'AES-GCM', iv: fromBase64(mine.iv) },
                wrap,
                fromBase64(mine.data)
              );
              if (new Uint8Array(rawBytes).length !== 32) continue;
              const cek = await crypto.subtle.importKey('raw', rawBytes, { name: 'AES-GCM' }, false, ['decrypt']);
              const plain = await crypto.subtle.decrypt(
                { name: 'AES-GCM', iv: fromBase64(message.iv) },
                cek,
                fromBase64(message.content)
              );
              return decoder.decode(plain);
            } catch {
              /* 尝试下一个旧私钥 / 发送方候选公钥 */
            }
          }
        }
      }
      return null;
    }
    // 旧版单密钥消息：逐个旧私钥 × 候选公钥尝试（覆盖历史公钥，修复旧消息“密钥不匹配”）。
    const candidates = withAllCandidates(directory, peerId ? candidateKeys(directory, peerId) : []);
    const pairs = ownKeyPairs(meId);
    if (pairs.length === 0) {
      for (const cand of candidates) {
        try {
          const key = await wrappingKey(meId, cand);
          return await decryptWithKey(key, message.content, message.iv);
        } catch {
          /* 尝试下一个候选公钥 */
        }
      }
      return null;
    }
    for (const pair of pairs) {
      for (const cand of candidates) {
        try {
          const key = await wrappingKeyFor(meId, pair, cand);
          return await decryptWithKey(key, message.content, message.iv);
        } catch {
          /* 尝试下一个候选公钥 */
        }
      }
    }
    return null;
  } catch {
    return null;
  }
}

/** 解出单聊消息中本设备可用的 CEK（用于为缺失设备补发信封，不解正文）。 */
export async function loadDirectRaw(
  meId: string,
  message: { senderId: string; keyEnvelopes?: Record<string, Record<string, KeyEnvelope>> | null },
  directory: KeyDirectory | null | undefined
): Promise<Uint8Array | null> {
  if (!message.keyEnvelopes || typeof message.keyEnvelopes !== 'object') return null;
  const mineMap = message.keyEnvelopes[meId] || {};
  const deviceId = getDeviceId();
  const ordered: KeyEnvelope[] = [];
  if (mineMap[deviceId]) ordered.push(mineMap[deviceId]);
  for (const [devId, env] of Object.entries(mineMap)) {
    if (devId !== deviceId && env) ordered.push(env);
  }
  if (ordered.length === 0) return null;
  const senderKeys = candidateKeys(directory, message.senderId);
  if (message.senderId === meId) {
    const seen = new Set(senderKeys.map(keySig));
    ownKeyPairs(meId).forEach((pair) => pushKey(senderKeys, seen, pair.publicKey));
    const myPub = ownPublicKey(meId);
    if (myPub) pushKey(senderKeys, seen, myPub);
  }
  const candidates = withAllCandidates(directory, senderKeys);
  for (const env of ordered) {
    const raw = await unwrapRaw(meId, candidates, env);
    if (raw) return raw;
  }
  return null;
}

/** 为单聊双方全部已注册设备补齐缺失信封；返回 null 表示本设备也未能解出 CEK 或没有缺失。 */
export async function buildMissingDirectEnvelopes(
  meId: string,
  message: { senderId: string; keyEnvelopes?: Record<string, Record<string, KeyEnvelope>> | null },
  peerId: string | null,
  directory: KeyDirectory | null | undefined
): Promise<Record<string, Record<string, KeyEnvelope>> | null> {
  const raw = await loadDirectRaw(meId, message, directory);
  if (!raw) return null;
  const existing = message.keyEnvelopes || {};
  const participants = Array.from(new Set([message.senderId, peerId, meId].filter((uid): uid is string => Boolean(uid && uid !== 'bot'))));
  const patch: Record<string, Record<string, KeyEnvelope>> = {};
  for (const uid of participants) {
    const devices: Record<string, JsonWebKey> = { ...(directory?.deviceKeys?.[uid] || {}) };
    if (uid === meId) {
      const myPub = ownPublicKey(meId);
      if (myPub) devices[getDeviceId()] = myPub;
    }
    const inner: Record<string, KeyEnvelope> = {};
    for (const [devId, jwk] of Object.entries(devices)) {
      if (existing[uid]?.[devId]) continue;
      const wrapped = await wrapRaw(meId, jwk as JsonWebKey, raw);
      if (wrapped) inner[devId] = wrapped;
    }
    if (Object.keys(inner).length > 0) patch[uid] = inner;
  }
  return Object.keys(patch).length > 0 ? patch : null;
}

/* ------------------------------ 群聊 ------------------------------ */

export async function createGroupKey(
  meId: string,
  conversationId: string,
  memberIds: string[],
  directory: KeyDirectory | null | undefined
) {
  const raw = crypto.getRandomValues(new Uint8Array(32));
  const deviceId = getDeviceId();
  const envelopes: Record<string, KeyEnvelope> = {};
  const deviceEnvelopes: Record<string, Record<string, DeviceEnvelope>> = {};
  for (const uid of memberIds) {
    if (!uid || uid === 'bot') continue;
    const legacyKey = directory?.publicKeys?.[uid];
    if (legacyKey) {
      const wrapped = await wrapRaw(meId, legacyKey, raw);
      if (wrapped) envelopes[uid] = wrapped;
    }
    const devices: Record<string, JsonWebKey> = { ...(directory?.deviceKeys?.[uid] || {}) };
    if (uid === meId) {
      const myPub = ownPublicKey(meId);
      if (myPub) devices[deviceId] = myPub;
    }
    const inner: Record<string, DeviceEnvelope> = {};
    for (const [devId, jwk] of Object.entries(devices)) {
      const wrapped = await wrapRaw(meId, jwk as JsonWebKey, raw);
      if (wrapped) inner[devId] = { ...wrapped, by: meId };
    }
    if (Object.keys(inner).length > 0) deviceEnvelopes[uid] = inner;
  }
  return { envelopes, deviceEnvelopes, raw };
}

export function cacheGroupKey(meId: string, conversationId: string, raw: Uint8Array) {
  groupRawCache.set(`${meId}:${conversationId}`, raw);
}

export async function loadGroupKey(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E | null | undefined,
  directory: KeyDirectory | null | undefined
): Promise<Uint8Array | null> {
  if (!e2e) return null;
  const cacheId = `${meId}:${conversationId}`;
  const cached = groupRawCache.get(cacheId);
  if (cached) return cached;
  const deviceId = getDeviceId();
  try {
    const myDevices = e2e.deviceEnvelopes?.[meId] || {};
    // 当前设备信封优先，其后依次尝试本账号历史设备/旧身份信封，旧群消息也能解开
    const orderedEnvs: DeviceEnvelope[] = [];
    if (myDevices[deviceId]) orderedEnvs.push(myDevices[deviceId]);
    for (const [devId, env] of Object.entries(myDevices)) {
      if (devId !== deviceId && env && typeof env.iv === 'string' && typeof env.data === 'string') {
        orderedEnvs.push(env);
      }
    }
    for (const deviceEnv of orderedEnvs) {
      const by = deviceEnv.by || e2e.createdBy;
      const cands = candidateKeys(directory, by);
      if (by === meId) {
        const seen = new Set(cands.map(keySig));
        ownKeyPairs(meId).forEach((pair) => pushKey(cands, seen, pair.publicKey));
        const myPub = ownPublicKey(meId);
        if (myPub) pushKey(cands, seen, myPub);
      }
      const raw = await unwrapRaw(meId, withAllCandidates(directory, cands), deviceEnv);
      if (raw) {
        groupRawCache.set(cacheId, raw);
        return raw;
      }
    }
    const legacyEnv = e2e.envelopes?.[meId];
    if (legacyEnv && typeof legacyEnv.iv === 'string' && typeof legacyEnv.data === 'string') {
      const cands = candidateKeys(directory, e2e.createdBy);
      if (e2e.createdBy === meId) {
        const seen = new Set(cands.map(keySig));
        ownKeyPairs(meId).forEach((pair) => pushKey(cands, seen, pair.publicKey));
        const myPub = ownPublicKey(meId);
        if (myPub) pushKey(cands, seen, myPub);
      }
      const raw = await unwrapRaw(meId, withAllCandidates(directory, cands), legacyEnv);
      if (raw) {
        groupRawCache.set(cacheId, raw);
        return raw;
      }
    }
    return null;
  } catch {
    return null;
  }
}

/** 为当前群成员的全部已注册设备补齐缺失的设备信封；返回 null 表示尚未取得群密钥。 */
export async function buildMissingGroupEnvelopes(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E,
  memberIds: string[],
  directory: KeyDirectory | null | undefined
): Promise<Record<string, Record<string, DeviceEnvelope>> | null> {
  const raw = await loadGroupKey(meId, conversationId, e2e, directory);
  if (!raw) return null;
  const deviceId = getDeviceId();
  const patch: Record<string, Record<string, DeviceEnvelope>> = {};
  for (const uid of memberIds) {
    if (!uid || uid === 'bot') continue;
    const devices: Record<string, JsonWebKey> = { ...(directory?.deviceKeys?.[uid] || {}) };
    if (uid === meId) {
      const myPub = ownPublicKey(meId);
      if (myPub) devices[deviceId] = myPub;
    }
    const existing = e2e.deviceEnvelopes?.[uid] || {};
    const inner: Record<string, DeviceEnvelope> = {};
    for (const [devId, jwk] of Object.entries(devices)) {
      if (existing[devId]) continue;
      const wrapped = await wrapRaw(meId, jwk as JsonWebKey, raw);
      if (wrapped) inner[devId] = { ...wrapped, by: meId };
    }
    if (Object.keys(inner).length > 0) patch[uid] = inner;
  }
  return patch;
}

export async function encryptGroup(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E | null | undefined,
  directory: KeyDirectory | null | undefined,
  text: string
): Promise<{ content: string; iv: string } | null> {
  const raw = await loadGroupKey(meId, conversationId, e2e, directory);
  if (!raw) return null;
  try {
    const key = await importAesRaw(raw);
    return await encryptWithKey(key, text);
  } catch {
    return null;
  }
}

export async function decryptGroup(
  meId: string,
  conversationId: string,
  e2e: ConversationE2E | null | undefined,
  directory: KeyDirectory | null | undefined,
  content: string,
  iv: string
): Promise<string | null> {
  const raw = await loadGroupKey(meId, conversationId, e2e, directory);
  if (!raw) return null;
  try {
    const key = await importAesRaw(raw);
    return await decryptWithKey(key, content, iv);
  } catch {
    return null;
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
  wrapKeyCache.clear();
  groupRawCache.clear();
}

/* ------------------------------ 身份加密备份（密码保护） ------------------------------ */

export interface IdentityBackupBlob {
  v: number;
  salt: string;
  iv: string;
  data: string;
}

const BACKUP_ITERATIONS = 120000;

async function deriveBackupKey(password: string, salt: Uint8Array) {
  const base = await crypto.subtle.importKey('raw', encoder.encode(password), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations: BACKUP_ITERATIONS, hash: 'SHA-256' },
    base,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

export interface DecodedIdentityBackup {
  userId: string;
  deviceId?: string;
  publicKey: JsonWebKey;
  privateKey: JsonWebKey;
  platform?: string;
}

/** 与 Android 端一致的自动备份口令：无需用户输入密码，安卓/网页共用同一个共享备份槽。 */
export function autoBackupPassphrase(userId: string) {
  return `wepo-auto-backup-v2:${userId}`;
}

async function createBackupWithPassword(password: string, userId: string): Promise<IdentityBackupBlob | null> {
  try {
    const privateRaw = localStorage.getItem(privateKeyName(userId));
    const publicKey = ownPublicKey(userId);
    if (!privateRaw || !publicKey) return null;
    const payload = JSON.stringify({
      v: 1,
      platform: 'web',
      userId,
      deviceId: getDeviceId(),
      publicKey,
      privateKey: JSON.parse(privateRaw)
    });
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const key = await deriveBackupKey(password, salt);
    const cipher = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, encoder.encode(payload));
    return {
      v: 1,
      salt: toBase64(salt),
      iv: toBase64(iv),
      data: toBase64(new Uint8Array(cipher))
    };
  } catch {
    return null;
  }
}

export async function createIdentityBackup(password: string, userId: string): Promise<IdentityBackupBlob | null> {
  return createBackupWithPassword(password, userId);
}

/** 自动备份（不依赖用户密码）：写入 shared 槽，换机/重装/跨端登录都能恢复同一身份。 */
export async function createAutoBackup(userId: string): Promise<IdentityBackupBlob | null> {
  return createBackupWithPassword(autoBackupPassphrase(userId), userId);
}

async function decryptIdentityBackup(password: string, blob: IdentityBackupBlob) {
  if (!blob || typeof blob.salt !== 'string' || typeof blob.iv !== 'string' || typeof blob.data !== 'string') return null;
  const key = await deriveBackupKey(password, fromBase64(blob.salt));
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: fromBase64(blob.iv) },
    key,
    fromBase64(blob.data)
  );
  const obj = JSON.parse(decoder.decode(plain));
  if (!obj || typeof obj !== 'object') return null;
  // 不再按 platform 限制：android / web / shared 的备份负载通用（ECDH P-256 JWK + PBKDF2/AES-GCM）
  return obj;
}

/** 解密任意端（Android/Web）的身份备份并标准化，供跨端恢复与旧密钥归档共用。 */
export async function decodeIdentityBackup(password: string, blob: IdentityBackupBlob): Promise<DecodedIdentityBackup | null> {
  try {
    const obj = await decryptIdentityBackup(password, blob);
    if (!obj || !obj.publicKey || !obj.privateKey) return null;
    const privateKey = obj.privateKey as JsonWebKey;
    let publicKey = obj.publicKey as JsonWebKey;
    if (!publicKey.x || !publicKey.y) {
      publicKey = { kty: 'EC', crv: privateKey.crv || 'P-256', x: privateKey.x, y: privateKey.y };
    }
    if (!privateKey.d || !publicKey.x || !publicKey.y) return null;
    const normalizedPublic: JsonWebKey = {
      kty: publicKey.kty || 'EC',
      crv: publicKey.crv || 'P-256',
      x: publicKey.x,
      y: publicKey.y
    };
    const normalizedPrivate: JsonWebKey = {
      ...normalizedPublic,
      d: privateKey.d
    };
    return {
      userId: String(obj.userId || ''),
      deviceId: typeof obj.deviceId === 'string' && DEVICE_ID_RE.test(obj.deviceId) ? obj.deviceId : undefined,
      publicKey: normalizedPublic,
      privateKey: normalizedPrivate,
      platform: obj.platform
    };
  } catch {
    return null;
  }
}

export function applyDecodedIdentity(userId: string, data: DecodedIdentityBackup, makePrimary: boolean): boolean {
  return applyRestoredIdentity(userId, data, makePrimary);
}

export async function isIdentityBackupValid(password: string, blob: IdentityBackupBlob): Promise<boolean> {
  try {
    return Boolean(await decryptIdentityBackup(password, blob));
  } catch {
    return false;
  }
}

export async function restoreIdentityFromBackup(
  password: string,
  userId: string,
  blob: IdentityBackupBlob
): Promise<boolean> {
  if (hasIdentity(userId)) return false;
  const data = await decodeIdentityBackup(password, blob);
  if (!data || (data.userId && data.userId !== userId)) return false;
  return applyRestoredIdentity(userId, data, true);
}
