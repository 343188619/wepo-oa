import { createHash } from 'node:crypto';
import {
  SIMULATION_SEED,
  SIM_ALL_HANDS_ID,
  CHINESE_SURNAMES,
  CHINESE_MALE_GIVEN,
  CHINESE_FEMALE_GIVEN,
  NAME_POOLS,
  COUNTRY_PLAN,
  DEPARTMENT_PLAN,
  PERSONALITIES,
  INTERESTS,
  SEED_LINES,
  APPROVAL_TEMPLATES,
  PUNCTUATION_STYLES,
  TONE_STYLES,
  PROJECTS_BY_DEPT,
  LIFE_DETAILS,
  COMMUNICATION_HABITS,
  MENTION_HABITS,
  personaWarmth,
  personaInitiative
} from './data.js';

const TOTAL_FAKE_USERS = 362;
const CHINESE_USERS = 200;

function mulberry32(seed) {
  let value = seed >>> 0;
  return function random() {
    value += 0x6D2B79F5;
    let t = value;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const pick = (rng, list) => list[Math.floor(rng() * list.length) % list.length];
const chance = (rng, value) => rng() < value;
const hashNumber = (value) => parseInt(createHash('sha1').update(String(value)).digest('hex').slice(0, 8), 16);

function shuffle(rng, list) {
  const copy = [...list];
  for (let i = copy.length - 1; i > 0; i -= 1) {
    const j = Math.floor(rng() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

function weightedPick(rng, entries) {
  const total = entries.reduce((sum, entry) => sum + Math.max(0, entry.weight), 0);
  if (!total) return entries[0]?.value ?? null;
  let roll = rng() * total;
  for (const entry of entries) {
    roll -= Math.max(0, entry.weight);
    if (roll <= 0) return entry.value;
  }
  return entries[entries.length - 1]?.value ?? null;
}

function dateOffsetDays(days, hour = 9, minute = 0) {
  const date = new Date();
  date.setDate(date.getDate() + days);
  date.setHours(hour, minute, 0, 0);
  return date;
}

function isoDaysAgo(rng, maxDays, minDays = 0) {
  const span = Math.max(0, maxDays - minDays);
  const days = minDays + rng() * span;
  return new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();
}

function birthDate(rng, mature = false) {
  const minYear = mature ? 1962 : 1968;
  const maxYear = mature ? 1982 : 1994;
  const year = minYear + Math.floor(rng() * (maxYear - minYear + 1));
  const month = 1 + Math.floor(rng() * 12);
  const day = 1 + Math.floor(rng() * 28);
  return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function joinDate(rng, mature = false) {
  const year = (mature ? 2013 : 2016) + Math.floor(rng() * 10);
  const month = 1 + Math.floor(rng() * 12);
  const day = 1 + Math.floor(rng() * 28);
  return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function makeChineseName(rng, used, gender) {
  const givenPool = gender === 'male' ? CHINESE_MALE_GIVEN : CHINESE_FEMALE_GIVEN;
  for (let attempt = 0; attempt < 400; attempt += 1) {
    const name = `${pick(rng, CHINESE_SURNAMES)}${pick(rng, givenPool)}`;
    if (!used.has(name)) {
      used.add(name);
      return name;
    }
  }
  const fallback = `成员${used.size + 1}`;
  used.add(fallback);
  return fallback;
}

function makeInternationalName(rng, country, used) {
  const pool = NAME_POOLS[country.pool];
  for (let attempt = 0; attempt < 400; attempt += 1) {
    const gender = chance(rng, 0.5) ? 'male' : 'female';
    const first = pick(rng, pool[gender]);
    const last = pick(rng, pool.last);
    const name = `${first} ${last}`;
    if (!used.has(name)) {
      used.add(name);
      return { name, gender };
    }
  }
  const gender = chance(rng, 0.5) ? 'male' : 'female';
  const name = `${pick(rng, pool[gender])} ${pick(rng, pool.last)} ${used.size}`;
  used.add(name);
  return { name, gender };
}

const CN_CITIES = ['北京', '上海', '广州', '深圳', '重庆', '成都', '杭州', '南京', '武汉', '西安', '天津', '苏州', '长沙', '青岛', '厦门', '昆明'];
const CN_TIMEZONES = ['Asia/Shanghai'];

const CATCHPHRASES = {
  zh: ['我这边', '收到', '回头我看下', '稍等', '行', '没问题', '我确认一下', '辛苦了'],
  en: ['sounds good', 'will do', 'let me check', 'noted', 'on it', 'thanks'],
  ja: ['了解です', '確認します', 'ありがとうございます', '承知しました'],
  ko: ['확인해볼게요', '네 알겠습니다', '좋습니다'],
  ru: ['понял', 'проверю', 'хорошо'],
  es: ['de acuerdo', 'lo reviso', 'gracias'],
  fr: ['bien reçu', 'je vérifie', 'merci'],
  de: ['passt', 'ich prüfe das', 'danke'],
  ar: ['تمام', 'سأراجع', 'شكراً'],
  pt: ['combinado', 'vou verificar', 'obrigado']
};

const BIO_FOCUS = {
  d1: '组织治理、全球战略与理事会协调',
  d5: '科学顾问、研究方向与学术合作',
  d6: '项目交付、进度管理与跨部门协同',
  d7: '国际伙伴关系、区域合作与出访接待',
  d8: '科学传播、品牌内容与新媒体运营',
  d9: '志愿者招募、培训与人才发展',
  d10: '财务核算、预算管理与合规风控',
  d11: '高校合作、校园网络与青年发展',
  d12: '青年动员、社区行动与区域协调',
  d13: '生态保护、野外监测与社区共管',
  d14: '环境政策、法律研究与倡导',
  d15: '平台技术、数据治理与产品研发',
  d16: '多边事务、国际交流与礼宾协调',
  d17: '教育科普、课程设计与讲师管理',
  d18: '行政支持、后勤保障与办公服务'
};

function pickPunctuation(rng, primaryLanguage) {
  if (primaryLanguage === 'zh') {
    return weightedPick(rng, [
      { value: 'zh_full', weight: 46 },
      { value: 'zh_end_only', weight: 15 },
      { value: 'en_full', weight: 5 },
      { value: 'en_end_only', weight: 3 },
      { value: 'none', weight: 24 },
      { value: 'mixed', weight: 7 }
    ]);
  }
  if (primaryLanguage === 'ja') {
    return weightedPick(rng, [
      { value: 'zh_full', weight: 62 },
      { value: 'none', weight: 18 },
      { value: 'mixed', weight: 12 },
      { value: 'en_full', weight: 8 }
    ]);
  }
  if (primaryLanguage === 'ko') {
    return weightedPick(rng, [
      { value: 'en_full', weight: 60 },
      { value: 'none', weight: 20 },
      { value: 'mixed', weight: 12 },
      { value: 'en_end_only', weight: 8 }
    ]);
  }
  return weightedPick(rng, [
    { value: 'en_full', weight: 52 },
    { value: 'en_end_only', weight: 10 },
    { value: 'none', weight: 22 },
    { value: 'mixed', weight: 14 },
    { value: 'zh_full', weight: 2 }
  ]);
}

function pickTone(rng, deptId, role) {
  const formalWeight = ['d1', 'd10', 'd14', 'd16'].includes(deptId) ? 30 : 12;
  const warmWeight = ['d8', 'd9', 'd11', 'd12', 'd17'].includes(deptId) ? 28 : 18;
  const dryWeight = ['d15', 'd13', 'd5'].includes(deptId) ? 24 : 12;
  const humorousWeight = ['d8', 'd12', 'd17', 'd18'].includes(deptId) ? 14 : 8;
  const style = weightedPick(rng, [
    { value: 'formal', weight: formalWeight + (role === 'manager' ? 10 : 0) },
    { value: 'casual', weight: 38 },
    { value: 'warm', weight: warmWeight },
    { value: 'dry', weight: dryWeight },
    { value: 'humorous', weight: humorousWeight }
  ]);
  return style;
}

function pickLanguages(rng, country) {
  const languages = [...country.languages];
  if (languages.length === 1 && chance(rng, 0.18)) {
    const extras = ['en', 'zh', 'fr', 'es'];
    const extra = pick(rng, extras);
    if (!languages.includes(extra)) languages.push(extra);
  }
  return languages;
}

function makeBio(rng, name, countryCode, countryLabel, city, deptId, personality, interests, primaryLanguage, role) {
  const focus = BIO_FOCUS[deptId] || '跨部门协作';
  const interestText = primaryLanguage === 'zh' || primaryLanguage === 'ja' ? interests.join('、') : interests.join(', ');
  if (primaryLanguage === 'zh') {
    const cityText = countryCode === 'CN' ? city : `${countryLabel}${city}`;
    return `${cityText}办公，长期从事${focus}相关工作。性格${personality.split('，')[0]}，平时喜欢${interestText}。`;
  }
  if (primaryLanguage === 'ja') {
    return `${city}を拠点に、${focus}を担当しています。${interestText}が好きで、静かな場所で本を読むこともあります。`;
  }
  if (primaryLanguage === 'ko') {
    return `${city}에서 ${focus} 업무를 맡고 있습니다. ${interestText}을 좋아하고, 주말에는 산책을 자주 합니다.`;
  }
  if (primaryLanguage === 'ru') {
    return `Живу в ${city}, занимаюсь ${focus}. Интересуюсь ${interestText}.`;
  }
  if (primaryLanguage === 'es') {
    return `Trabajo en ${city} en ${focus}. Me interesan ${interestText}.`;
  }
  if (primaryLanguage === 'fr') {
    return `Basé à ${city}, je travaille sur ${focus}. J'aime ${interestText}.`;
  }
  if (primaryLanguage === 'de') {
    return `Ich arbeite in ${city} im Bereich ${focus}. Interessiere mich für ${interestText}.`;
  }
  if (primaryLanguage === 'ar') {
    return `أعمل في ${city} في مجال ${focus}. أهتم بـ ${interestText}.`;
  }
  if (primaryLanguage === 'pt') {
    return `Trabalho em ${city} com ${focus}. Tenho interesse em ${interestText}.`;
  }
  return `Based in ${city}, working on ${focus}. Interested in ${interestText}.`;
}

function avatarSourceFor(rng, user, persona, portraitPools) {
  const international = persona.countryCode !== 'CN';
  const roll = rng();
  let type = 'photo';
  if (international) {
    if (roll < 0.7) type = 'portrait';
    else if (roll < 0.9) type = 'photo';
    else type = 'illustration';
  } else if (roll < 0.5) {
    type = 'photo';
  } else if (roll < 0.85) {
    type = 'illustration';
  } else {
    type = 'initials';
  }

  if (type === 'portrait') {
    const pool = persona.gender === 'female' ? portraitPools.female : portraitPools.male;
    const source = pool.shift();
    if (source) {
      return { type, source, ext: 'jpg' };
    }
    type = 'photo';
  }
  if (type === 'photo') {
    return {
      type,
      source: `https://picsum.photos/seed/wepo-avatar-${user.id}/400/400`,
      ext: 'jpg'
    };
  }
  if (type === 'illustration') {
    const styles = ['adventurer', 'notionists', 'lorelei', 'avataaars'];
    const style = styles[hashNumber(user.id) % styles.length];
    return {
      type,
      source: `https://api.dicebear.com/9.x/${style}/png?seed=${encodeURIComponent(user.id)}&size=400`,
      ext: 'png'
    };
  }
  const backgrounds = ['1D4ED8', '0F766E', 'B45309', '7C3AED', 'BE123C', '334155'];
  return {
    type: 'initials',
    source: `https://ui-avatars.com/api/?name=${encodeURIComponent(user.name)}&size=400&background=${backgrounds[hashNumber(user.id) % backgrounds.length]}&color=fff&format=png`,
    ext: 'png'
  };
}

function coverSourceFor(user) {
  const index = hashNumber(user.id) % 80;
  return `https://picsum.photos/seed/wepo-cover-${index}/1200/400`;
}

const CALLING_CODES = {
  US: '1', CA: '1', GB: '44', AU: '61', NZ: '64', IE: '353', SG: '65',
  IN: '91', PH: '63', NG: '234', KE: '254', ZA: '27', GH: '233',
  DE: '49', FR: '33', ES: '34', MX: '52', BR: '55', PT: '351',
  AR: '54', CL: '56', RU: '7', UA: '380', PL: '48', IT: '39',
  NL: '31', TR: '90', EG: '20', MA: '212', SA: '966', AE: '971',
  IR: '98', PK: '92', ID: '62', MY: '60', TH: '66', VN: '84',
  JP: '81', KR: '82', MN: '976', KZ: '7'
};

const CN_MOBILE_PREFIXES = [
  '130', '131', '132', '133', '135', '136', '137', '138', '139',
  '150', '151', '152', '153', '155', '156', '157', '158', '159',
  '166', '170', '171', '172', '173', '175', '176', '177', '178',
  '180', '181', '182', '183', '184', '185', '186', '187', '188', '189',
  '199'
];

function randomDigits(rng, count) {
  let value = '';
  for (let i = 0; i < count; i += 1) value += Math.floor(rng() * 10);
  return value;
}

/** 生成看起来像真实在用的手机号，避免 0000、555 这类明显的占位号码。 */
function makeChinesePhone(rng, usedPhones) {
  for (let attempt = 0; attempt < 200; attempt += 1) {
    const prefix = pick(rng, CN_MOBILE_PREFIXES);
    const tail = randomDigits(rng, 8);
    if (/^(\d)\1{5,}$/.test(tail) || tail === '12345678' || tail === '87654321') continue;
    const phone = `+86 ${prefix} ${tail.slice(0, 4)} ${tail.slice(4)}`;
    if (usedPhones.has(phone)) continue;
    usedPhones.add(phone);
    return phone;
  }
  const fallback = `+86 139 ${randomDigits(rng, 4)} ${randomDigits(rng, 4)}`;
  usedPhones.add(fallback);
  return fallback;
}

function makeInternationalPhone(rng, countryCode, usedPhones) {
  const d = (count) => randomDigits(rng, count);
  const nz = (first, count) => String(first) + randomDigits(rng, count - 1);
  const builders = {
    US: () => `+1 ${nz(2 + Math.floor(rng() * 8), 3)} ${nz(2 + Math.floor(rng() * 8), 3)} ${d(4)}`,
    CA: () => `+1 ${nz(2 + Math.floor(rng() * 8), 3)} ${nz(2 + Math.floor(rng() * 8), 3)} ${d(4)}`,
    GB: () => `+44 7${d(3)} ${d(6)}`,
    AU: () => `+61 4${d(2)} ${d(3)} ${d(3)}`,
    NZ: () => `+64 2${d(1)} ${d(3)} ${d(4)}`,
    IE: () => `+353 8${d(1)} ${d(3)} ${d(4)}`,
    SG: () => `+65 ${nz(8 + Math.floor(rng() * 2), 4)} ${d(4)}`,
    IN: () => `+91 ${nz(6 + Math.floor(rng() * 4), 5)} ${d(5)}`,
    PH: () => `+63 9${d(2)} ${d(3)} ${d(4)}`,
    NG: () => `+234 8${d(1)} ${d(3)} ${d(4)}`,
    KE: () => `+254 7${d(2)} ${d(3)} ${d(3)}`,
    ZA: () => `+27 8${d(2)} ${d(3)} ${d(4)}`,
    GH: () => `+233 2${d(1)} ${d(3)} ${d(4)}`,
    DE: () => `+49 1${7 + Math.floor(rng() * 3)}${d(1)} ${d(7)}`,
    FR: () => `+33 6 ${d(2)} ${d(2)} ${d(2)} ${d(2)}`,
    ES: () => `+34 6${d(2)} ${d(3)} ${d(3)}`,
    MX: () => `+52 55 ${d(4)} ${d(4)}`,
    BR: () => `+55 ${nz(1 + Math.floor(rng() * 9), 2)} 9${d(4)} ${d(4)}`,
    PT: () => `+351 9${d(2)} ${d(3)} ${d(3)}`,
    AR: () => `+54 9 11 ${d(4)} ${d(4)}`,
    CL: () => `+56 9 ${d(4)} ${d(4)}`,
    RU: () => `+7 9${d(2)} ${d(3)} ${d(2)} ${d(2)}`,
    UA: () => `+380 9${d(1)} ${d(3)} ${d(2)} ${d(2)}`,
    PL: () => `+48 5${d(2)} ${d(3)} ${d(3)}`,
    IT: () => `+39 3${d(2)} ${d(3)} ${d(4)}`,
    NL: () => `+31 6 ${d(4)} ${d(4)}`,
    TR: () => `+90 5${d(2)} ${d(3)} ${d(4)}`,
    EG: () => `+20 1${d(1)} ${d(4)} ${d(4)}`,
    MA: () => `+212 6${d(2)} ${d(3)} ${d(3)}`,
    SA: () => `+966 5${d(1)} ${d(3)} ${d(4)}`,
    AE: () => `+971 5${d(1)} ${d(3)} ${d(4)}`,
    IR: () => `+98 9${d(2)} ${d(3)} ${d(4)}`,
    PK: () => `+92 3${d(2)} ${d(7)}`,
    ID: () => `+62 8${d(2)} ${d(4)} ${d(4)}`,
    MY: () => `+60 1${d(1)} ${d(3)} ${d(4)}`,
    TH: () => `+66 8${d(1)} ${d(3)} ${d(4)}`,
    VN: () => `+84 9${d(2)} ${d(3)} ${d(3)}`,
    JP: () => `+81 90 ${d(4)} ${d(4)}`,
    KR: () => `+82 10 ${d(4)} ${d(4)}`,
    MN: () => `+976 ${d(2)} ${d(6)}`,
    KZ: () => `+7 7${d(2)} ${d(3)} ${d(2)} ${d(2)}`
  };
  for (let attempt = 0; attempt < 100; attempt += 1) {
    const phone = (builders[countryCode] || (() => `+${CALLING_CODES[countryCode] || '1'} ${d(3)} ${d(4)} ${d(4)}`))();
    if (usedPhones.has(phone)) continue;
    usedPhones.add(phone);
    return phone;
  }
  const fallback = `+${CALLING_CODES[countryCode] || '1'} ${d(3)} ${d(4)} ${d(4)}`;
  usedPhones.add(fallback);
  return fallback;
}

function adjustSeedGreeting(text, hour, language) {
  if (hour < 12) return text;
  const greetings = {
    zh: hour < 18 ? '下午好' : '晚上好',
    en: hour < 18 ? 'Good afternoon' : 'Good evening',
    ja: hour < 18 ? 'こんにちは' : 'こんばんは',
    ko: '안녕하세요',
    fr: hour < 18 ? 'Bonjour' : 'Bonsoir',
    pt: hour < 18 ? 'Boa tarde' : 'Boa noite',
    de: hour < 18 ? 'Guten Tag' : 'Guten Abend',
    es: hour < 18 ? 'Buenas tardes' : 'Buenas noches',
    ru: hour < 18 ? 'Добрый день' : 'Добрый вечер',
    ar: 'مساء الخير'
  };
  const greeting = greetings[language] || (hour < 18 ? 'Good afternoon' : 'Good evening');
  const separator = language === 'ja' ? '、' : language === 'zh' ? '，' : ', ';
  return text.replace(
    /^(早上好|早安|Good morning|Bom dia|おはようございます|おはよう|Guten Morgen|Bonjour à tous|Bonjour|Buenos días|Доброе утро|صباح الخير)[，,、。.!！？?\s]*/iu,
    `${greeting}${separator}`
  );
}

/**
 * 生成完整的模拟组织方案。纯函数，不读写磁盘，方便测试与重复执行。
 */
export function buildSimulationPlan({ existingUsers = [], now = Date.now() } = {}) {
  const rng = mulberry32(SIMULATION_SEED);
  const usedNames = new Set();
  const usedUsernames = new Set();
  const usedPhones = new Set((existingUsers || []).map((user) => user?.phone).filter(Boolean));
  const personas = [];
  const users = [];

  const portraitPools = {
    male: shuffle(rng, [
      ...Array.from({ length: 100 }, (_, i) => `https://randomuser.me/api/portraits/men/${i}.jpg`),
      ...Array.from({ length: 78 }, (_, i) => `https://xsgames.co/randomusers/assets/avatars/male/${i + 1}.jpg`)
    ]),
    female: shuffle(rng, [
      ...Array.from({ length: 100 }, (_, i) => `https://randomuser.me/api/portraits/women/${i}.jpg`),
      ...Array.from({ length: 78 }, (_, i) => `https://xsgames.co/randomusers/assets/avatars/female/${i + 1}.jpg`)
    ])
  };

  // 1. 先创建 200 位中国成员。
  for (let i = 0; i < CHINESE_USERS; i += 1) {
    const gender = chance(rng, 0.52) ? 'male' : 'female';
    const name = makeChineseName(rng, usedNames, gender);
    const country = { code: 'CN', country: '中国', cities: CN_CITIES, timezone: 'Asia/Shanghai', languages: ['zh'], pool: 'cn' };
    personas.push({
      local: true,
      name,
      gender,
      countryCode: 'CN',
      country: '中国',
      city: pick(rng, CN_CITIES),
      timezone: pick(rng, CN_TIMEZONES),
      languages: pickLanguages(rng, country),
      primaryLanguage: 'zh',
      maturity: true
    });
  }

  // 2. 再按国家计划创建 162 位国际成员。
  for (const country of COUNTRY_PLAN) {
    for (let i = 0; i < country.count; i += 1) {
      const { name, gender } = makeInternationalName(rng, country, usedNames);
      personas.push({
        local: false,
        name,
        gender,
        countryCode: country.code,
        country: country.country,
        city: pick(rng, country.cities),
        timezone: country.timezone,
        languages: pickLanguages(rng, country),
        primaryLanguage: country.languages[0],
        maturity: true
      });
    }
  }

  // 3. 部门分配：国际成员优先进入国际合作、国际事务、科学顾问等条线。
  const slots = new Map(DEPARTMENT_PLAN.map((dept) => [dept.id, dept.count]));
  const deptMembers = new Map(DEPARTMENT_PLAN.map((dept) => [dept.id, []]));
  const internationalPrefs = [
    { value: 'd7', weight: 24 },
    { value: 'd16', weight: 22 },
    { value: 'd13', weight: 12 },
    { value: 'd5', weight: 10 },
    { value: 'd15', weight: 10 },
    { value: 'd14', weight: 8 },
    { value: 'd6', weight: 8 },
    { value: 'd8', weight: 6 },
    { value: 'd11', weight: 4 },
    { value: 'd12', weight: 4 },
    { value: 'd17', weight: 3 },
    { value: 'd10', weight: 2 },
    { value: 'd9', weight: 1 },
    { value: 'd1', weight: 3 },
    { value: 'd18', weight: 0 }
  ];
  const localPrefs = [
    { value: 'd6', weight: 12 },
    { value: 'd8', weight: 10 },
    { value: 'd9', weight: 8 },
    { value: 'd10', weight: 8 },
    { value: 'd11', weight: 13 },
    { value: 'd12', weight: 11 },
    { value: 'd13', weight: 8 },
    { value: 'd14', weight: 6 },
    { value: 'd15', weight: 8 },
    { value: 'd17', weight: 10 },
    { value: 'd18', weight: 5 },
    { value: 'd1', weight: 1 },
    { value: 'd5', weight: 2 },
    { value: 'd7', weight: 2 },
    { value: 'd16', weight: 2 }
  ];
  const availableEntries = (prefs) =>
    prefs
      .filter((entry) => (slots.get(entry.value) || 0) > 0)
      .map((entry) => ({ value: entry.value, weight: entry.weight }));

  function assignDept(persona) {
    const prefs = persona.local ? localPrefs : internationalPrefs;
    let deptId = weightedPick(rng, availableEntries(prefs));
    if (!deptId) {
      deptId = DEPARTMENT_PLAN.find((dept) => (slots.get(dept.id) || 0) > 0)?.id;
    }
    if (!deptId) return null;
    slots.set(deptId, slots.get(deptId) - 1);
    deptMembers.get(deptId).push(persona);
    return deptId;
  }

  for (const persona of personas) {
    persona.deptId = assignDept(persona);
  }

  // 4. 生成用户对象、职务与人格设定。
  const leaders = {};
  let index = 0;
  for (const dept of DEPARTMENT_PLAN) {
    const members = deptMembers.get(dept.id) || [];
    members.forEach((persona, memberIndex) => {
      index += 1;
      const id = `sim${String(index).padStart(4, '0')}`;
      const isLeader = memberIndex === 0;
      const role = isLeader ? 'manager' : 'employee';
      const title = isLeader ? dept.leaderTitle : pick(rng, dept.titles.slice(1));
      if (isLeader) leaders[dept.id] = id;
      const usernameBase = persona.local
        ? `wepo.staff${String(index).padStart(4, '0')}`
        : `${persona.name.toLowerCase().replace(/[^a-z0-9]+/g, '.').replace(/^\.+|\.+$/g, '')}`;
      let username = usernameBase || `staff${index}`;
      if (usedUsernames.has(username)) username = `${username}${index}`;
      usedUsernames.add(username);

      const personality = pick(rng, PERSONALITIES);
      const interests = shuffle(rng, INTERESTS).slice(0, 2);
      const punctuationStyle = pickPunctuation(rng, persona.primaryLanguage);
      const toneStyle = pickTone(rng, dept.id, role);
      const catchphrasePool = CATCHPHRASES[persona.primaryLanguage] || CATCHPHRASES.en;
      const personaRecord = {
        id,
        name: persona.name,
        gender: persona.gender,
        countryCode: persona.countryCode,
        country: persona.country,
        city: persona.city,
        timezone: persona.timezone,
        languages: persona.languages,
        primaryLanguage: persona.primaryLanguage,
        personality,
        interests,
        bio: makeBio(rng, persona.name, persona.countryCode, persona.country, persona.city, dept.id, personality, interests, persona.primaryLanguage, role),
        currentProject: pick(rng, PROJECTS_BY_DEPT[dept.id] || ['跨部门协作']),
        lifeDetail: pick(rng, LIFE_DETAILS),
        communicationHabit: pick(rng, COMMUNICATION_HABITS),
        mentionHabit: pick(rng, MENTION_HABITS),
        replyBias: 0.62 + rng() * 0.32,
        warmth: personaWarmth({ id, deptId: dept.id, toneStyle }),
        initiativeVersion: 2,
        initiative: Math.min(0.95, personaInitiative({ id, deptId: dept.id, toneStyle, initiativeVersion: 2 }) + rng() * 0.12),
        punctuationStyle,
        toneStyle,
        catchphrase: pick(rng, catchphrasePool),
        deptId: dept.id,
        deptName: dept.name,
        title,
        role,
        memory: { lines: [], topics: [], lastSpokeAt: null }
      };
      const user = {
        id,
        name: persona.name,
        username,
        password: '',
        title,
        deptId: dept.id,
        role,
        employeeNo: `WEPO-${String(2001 + index)}`,
        joinDate: joinDate(rng, persona.maturity || role === 'manager'),
        email: `${username.replace(/\./g, '')}@wepo.org`,
        phone: persona.countryCode === 'CN'
          ? makeChinesePhone(rng, usedPhones)
          : makeInternationalPhone(rng, persona.countryCode, usedPhones),
        avatarTone: index % 4,
        gender: persona.gender === 'male' ? '男' : '女',
        birthDate: birthDate(rng, role === 'manager'),
        status: 'active',
        online: false,
        settings: { phoneVisible: false, onlineStatus: true, searchable: true },
        simulated: true
      };
      const avatar = avatarSourceFor(rng, user, personaRecord, portraitPools);
      const avatarFile = `avatars/${id}.${avatar.ext}`;
      const coverFile = `covers/${id}.jpg`;
      user.avatarUrl = `/sim-assets/${avatarFile}`;
      user.coverUrl = `/sim-assets/${coverFile}`;
      personaRecord.avatarType = avatar.type;
      personaRecord.avatarSource = avatar.source;
      personaRecord.avatarFile = avatarFile;
      personaRecord.coverSource = coverSourceFor(user);
      personaRecord.coverFile = coverFile;
      users.push(user);
      user.__persona = personaRecord;
    });
  }

  // 5. 部门补丁：人数与负责人（不覆盖已有真实负责人）。
  const realUsers = existingUsers.filter((user) => user && user.role !== 'bot');
  const departmentPatches = DEPARTMENT_PLAN.map((dept) => {
    const fakeCount = (deptMembers.get(dept.id) || []).length;
    const realCount = realUsers.filter((user) => user.deptId === dept.id).length;
    return {
      id: dept.id,
      name: dept.name,
      memberCount: fakeCount + realCount,
      fakeLeaderId: leaders[dept.id] || '',
      leaderId: null
    };
  });

  // 6. 全员群：真实成员 + 模拟成员。
  const admin = realUsers.find((user) => user.role === 'admin') || realUsers[0];
  const memberIds = [...realUsers.map((user) => user.id), ...users.map((user) => user.id)];
  const allHands = {
    id: SIM_ALL_HANDS_ID,
    type: 'group',
    name: 'WEPO 全球全员群',
    ownerId: admin?.id || 'u1',
    memberIds,
    memberCount: memberIds.length,
    allHands: true,
    description: `全球成员 ${memberIds.length} 人 · 全员同步与日常交流`,
    announcement: '欢迎加入 WEPO 全球协作网络。重要通知以公告系统为准，日常交流请保持专业与友善。',
    pinned: [],
    muted: [],
    createdAt: new Date(now - 1000 * 60 * 60 * 24 * 420).toISOString(),
    simulated: true
  };

  // 7. 种子消息：用多语言语料铺出最近几天的群聊上下文。
  const personasById = new Map(users.map((user) => [user.id, user.__persona]));
  const languageUsers = new Map();
  for (const user of users) {
    const persona = personasById.get(user.id);
    const list = languageUsers.get(persona.primaryLanguage) || [];
    list.push(user);
    languageUsers.set(persona.primaryLanguage, list);
  }
  const speakCount = new Map();
  const seedMessages = [];
  let messageIndex = 0;
  const languages = ['zh', 'en', 'es', 'fr', 'ar', 'ru', 'ja', 'ko', 'de', 'pt'];
  const targetCounts = { zh: 30, en: 14, es: 4, fr: 3, ar: 2, ru: 2, ja: 2, ko: 1, de: 1, pt: 1 };
  for (const language of languages) {
    const lines = SEED_LINES[language] || [];
    const count = Math.min(targetCounts[language] || 0, lines.length);
    for (let i = 0; i < count; i += 1) {
      messageIndex += 1;
      const pool = languageUsers.get(language) || users;
      let sender = pool.find((user) => (speakCount.get(user.id) || 0) < 3) || pick(rng, pool);
      speakCount.set(sender.id, (speakCount.get(sender.id) || 0) + 1);
      const createdAtDate = new Date(now - (70 - messageIndex) * 1000 * 60 * 95 - Math.floor(rng() * 1000 * 60 * 40));
      const createdAt = createdAtDate.toISOString();
      const senderPersona = personasById.get(sender.id);
      const localHour = Number(
        new Intl.DateTimeFormat('en-US', {
          timeZone: senderPersona?.timezone || 'Asia/Shanghai',
          hour: '2-digit',
          hour12: false
        }).format(createdAtDate)
      );
      seedMessages.push({
        id: `msim${String(messageIndex).padStart(4, '0')}`,
        conversationId: SIM_ALL_HANDS_ID,
        senderId: sender.id,
        type: 'text',
        content: adjustSeedGreeting(lines[i], localHour, language),
        meta: {},
        createdAt,
        readBy: messageIndex <= 48 ? [sender.id, admin?.id || 'u1'] : [sender.id],
        recalled: false,
        simulated: true
      });
    }
  }
  seedMessages.sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt));

  // 8. 种子审批：12 条，其中 4 条进入真实管理员待办。
  const fakeUsers = users;
  const financeLeader = leaders.d10;
  const execLeader = leaders.d1;
  const approvalSeeds = [];
  const notifications = [];
  const statuses = ['pending_admin', 'pending_admin', 'pending_admin', 'pending_admin', 'pending_fake', 'pending_fake', 'approved', 'approved', 'approved', 'approved', 'rejected', 'withdrawn'];
  for (let i = 0; i < statuses.length; i += 1) {
    const status = statuses[i];
    const applicant = pick(rng, fakeUsers);
    const persona = personasById.get(applicant.id);
    const templates = APPROVAL_TEMPLATES[persona.primaryLanguage === 'zh' ? 'zh' : 'en'];
    const template = pick(rng, templates);
    const deptLeader = leaders[applicant.deptId] || execLeader;
    const amount = ['报销', '采购', '付款'].includes(template.type) ? 500 + Math.floor(rng() * 48000) : null;
    const createdAt = isoDaysAgo(rng, 5, 0.2);
    const title = `${applicant.name} · ${template.titles[0]}`;
    const fakeFirst = { name: '直属主管', approverId: deptLeader, status: 'pending', comment: '', time: null };
    const fakeFinance = { name: '财务复核', approverId: financeLeader, status: 'waiting', comment: '', time: null };
    let steps;
    let approvalStatus = 'pending';
    if (status === 'pending_admin') {
      steps = [
        { name: '分管领导', approverId: admin?.id || 'u1', status: 'pending', comment: '', time: null },
        { name: '财务复核', approverId: financeLeader, status: 'waiting', comment: '', time: null }
      ];
    } else if (status === 'pending_fake') {
      steps = [fakeFirst, fakeFinance];
    } else if (status === 'approved') {
      approvalStatus = 'approved';
      steps = [
        { ...fakeFirst, status: 'approved', comment: '同意，按计划执行。', time: new Date(new Date(createdAt).getTime() + 3600 * 1000).toISOString() },
        { ...fakeFinance, status: 'approved', comment: '票据齐全，可以入账。', time: new Date(new Date(createdAt).getTime() + 7200 * 1000).toISOString() }
      ];
    } else if (status === 'rejected') {
      approvalStatus = 'rejected';
      steps = [
        { ...fakeFirst, status: 'rejected', comment: '时间安排需要再协调，请调整后重新提交。', time: new Date(new Date(createdAt).getTime() + 3600 * 1000).toISOString() }
      ];
    } else {
      approvalStatus = 'withdrawn';
      steps = [{ ...fakeFirst, status: 'waiting' }];
    }
    const id = `asim${String(i + 1).padStart(3, '0')}`;
    approvalSeeds.push({
      id,
      title,
      type: template.type,
      applicantId: applicant.id,
      amount,
      reason: template.reason,
      status: approvalStatus,
      revision: 0,
      steps,
      createdAt,
      form: template.form,
      hrAction: null,
      simulated: true
    });
    if (status === 'pending_admin') {
      notifications.push({
        id: `nsim${String(i + 1).padStart(3, '0')}`,
        userId: admin?.id || 'u1',
        type: 'approval',
        title: `${applicant.name}提交了${template.type}审批`,
        body: title,
        read: false,
        createdAt,
        link: `/approvals/${id}`,
        simulated: true
      });
    }
  }

  // 9. 审计日志：让管理后台的审计页也有真实感的操作记录。
  const auditSeeds = [];
  const actions = ['提交审批', '审批通过', '上传文件', '发布公告', '登录平台', '导出报表', '更新资料', '发起会议'];
  for (let i = 0; i < 24; i += 1) {
    const actor = pick(rng, fakeUsers);
    auditSeeds.push({
      id: `lsim${String(i + 1).padStart(3, '0')}`,
      userId: actor.id,
      action: actions[i % actions.length],
      target: ['项目周报', '全员公告', '活动材料', '云盘 / 生态项目', '审批单', '考勤报表', '会议纪要'][i % 7],
      ip: `10.30.${(i % 12) + 1}.${(i * 7) % 200 + 10}`,
      createdAt: new Date(now - (i + 1) * 1000 * 60 * 137).toISOString(),
      simulated: true
    });
  }

  // 清理临时字段，返回给调用方。
  for (const user of users) delete user.__persona;
  const personaMap = {};
  for (const user of users) {
    const persona = personasById.get(user.id);
    if (persona) personaMap[user.id] = persona;
  }

  return {
    version: 1,
    generatedAt: new Date(now).toISOString(),
    users,
    personas: personaMap,
    departmentPatches,
    leaders,
    allHands,
    seedMessages,
    seedApprovals: approvalSeeds,
    notifications,
    auditSeeds,
    counts: {
      fakeUsers: users.length,
      chinese: users.filter((user) => personaMap[user.id]?.countryCode === 'CN').length,
      international: users.filter((user) => personaMap[user.id]?.countryCode !== 'CN').length,
      departments: DEPARTMENT_PLAN.filter((dept) => (deptMembers.get(dept.id) || []).length > 0).length
    }
  };
}

/** 生成下载清单，供素材下载脚本使用。 */
export function buildAssetManifest(plan) {
  return plan.users.map((user) => {
    const persona = plan.personas[user.id];
    return {
      userId: user.id,
      name: user.name,
      avatarType: persona.avatarType,
      avatarFile: persona.avatarFile,
      avatarSource: persona.avatarSource,
      coverFile: persona.coverFile,
      coverSource: persona.coverSource
    };
  });
}
