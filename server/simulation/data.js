/** 模拟成员的基础素材：姓名池、国家分布、部门职务与语料模板。 */

export const SIMULATION_SEED = 20261207;
export const SIM_ALL_HANDS_ID = 'c-all-hands';
export const SIM_USER_PREFIX = 'sim';

export const CHINESE_SURNAMES = (
  '王李张刘陈杨黄赵周吴徐孙马朱胡郭何高林罗郑梁谢宋唐许韩冯邓曹彭曾肖田董袁潘于蒋蔡余杜叶程苏魏吕丁任沈姚卢姜崔钟谭陆汪范金石廖贾夏韦付方白邹孟熊秦邱江尹薛闫段雷侯龙史陶黎贺顾毛郝龚邵万钱严覃武戴莫孔向汤'
).split('');

/** 偏成熟的姓名，避免过于年轻化、网名化的用字。 */
export const CHINESE_MALE_GIVEN = [
  '志远', '建国', '立新', '国强', '建华', '振华', '明德', '学军', '文斌', '海涛',
  '永刚', '长福', '德明', '守义', '怀远', '承志', '敬东', '少华', '广林', '玉明',
  '金水', '春生', '秋实', '云山', '秉坤', '元庆', '绍华', '景明', '伯平', '仲文',
  '正清', '世昌', '瑞祥', '宏图', '建平', '志刚', '新民', '树林', '耀祖', '振宇',
  '国庆', '志强', '成林', '德海', '广志', '家骏', '锦堂', '启明', '如山', '维汉'
];

export const CHINESE_FEMALE_GIVEN = [
  '秀兰', '桂英', '玉梅', '淑芬', '丽华', '秀英', '玉兰', '春花', '小燕', '慧敏',
  '文静', '雅琴', '美玲', '雪梅', '红梅', '丽萍', '玉珍', '凤霞', '秀珍', '素琴',
  '静芳', '月华', '秋菊', '冬梅', '晓红', '春梅', '雅芳', '慧芳', '玉华', '爱华',
  '淑珍', '凤兰', '金凤', '秀云', '文娟', '丽娟', '春霞', '彩云', '玉霞', '桂兰',
  '雪芬', '雅萍', '美华', '瑞芳', '志红', '建平', '晓燕', '海燕', '丽君', '慧珍'
];

export const NAME_POOLS = {
  anglo: {
    male: ['Michael', 'Robert', 'David', 'James', 'William', 'Richard', 'Thomas', 'Charles', 'Andrew', 'Peter'],
    female: ['Catherine', 'Elizabeth', 'Margaret', 'Susan', 'Helen', 'Sarah', 'Anne', 'Claire', 'Laura', 'Rebecca'],
    last: ['Smith', 'Johnson', 'Williams', 'Brown', 'Taylor', 'Davies', 'Wilson', 'Evans', 'Thomas', 'Roberts']
  },
  indian: {
    male: ['Rajesh', 'Suresh', 'Arun', 'Vijay', 'Prakash', 'Anil', 'Ramesh', 'Deepak'],
    female: ['Priya', 'Meera', 'Anjali', 'Sunita', 'Kavita', 'Radha', 'Shalini', 'Nandini'],
    last: ['Sharma', 'Patel', 'Reddy', 'Nair', 'Iyer', 'Gupta', 'Singh', 'Das']
  },
  african: {
    male: ['Kwame', 'Chinedu', 'Tunde', 'Sipho', 'Kofi', 'Jabari', 'Thabo', 'Emeka'],
    female: ['Grace', 'Ngozi', 'Zainab', 'Thandi', 'Adaeze', 'Esther', 'Makena', 'Fola'],
    last: ['Mensah', 'Okafor', 'Adeyemi', 'Nkosi', 'Mwangi', 'Boateng', 'Diallo', 'Moyo']
  },
  german: {
    male: ['Michael', 'Thomas', 'Andreas', 'Stefan', 'Klaus', 'Wolfgang', 'Matthias', 'Jürgen'],
    female: ['Sabine', 'Petra', 'Monika', 'Andrea', 'Claudia', 'Susanne', 'Birgit', 'Heike'],
    last: ['Müller', 'Schmidt', 'Schneider', 'Fischer', 'Weber', 'Meyer', 'Wagner', 'Becker']
  },
  french: {
    male: ['Philippe', 'Laurent', 'Pascal', 'Thierry', 'Olivier', 'François', 'Jean-Luc', 'Michel'],
    female: ['Nathalie', 'Isabelle', 'Sylvie', 'Catherine', 'Christine', 'Véronique', 'Dominique', 'Anne'],
    last: ['Martin', 'Bernard', 'Dubois', 'Thomas', 'Robert', 'Richard', 'Petit', 'Durand']
  },
  spanish: {
    male: ['Javier', 'Carlos', 'Miguel', 'Andrés', 'Fernando', 'Ricardo', 'José', 'Luis'],
    female: ['Carmen', 'Elena', 'Pilar', 'Rosa', 'Isabel', 'Lucía', 'Marta', 'Teresa'],
    last: ['García', 'Rodríguez', 'Martínez', 'López', 'González', 'Pérez', 'Sánchez', 'Ramírez']
  },
  portuguese: {
    male: ['João', 'Pedro', 'Rafael', 'Bruno', 'Felipe', 'Marcelo', 'Eduardo', 'Gustavo'],
    female: ['Ana', 'Beatriz', 'Mariana', 'Camila', 'Fernanda', 'Juliana', 'Isabela', 'Patrícia'],
    last: ['Silva', 'Santos', 'Oliveira', 'Souza', 'Pereira', 'Costa', 'Almeida', 'Ferreira']
  },
  russian: {
    male: ['Dmitry', 'Alexei', 'Sergey', 'Nikolai', 'Pavel', 'Andrei', 'Mikhail', 'Vladimir'],
    female: ['Tatiana', 'Elena', 'Olga', 'Natalia', 'Irina', 'Svetlana', 'Ekaterina', 'Lyudmila'],
    last: ['Ivanov', 'Smirnov', 'Kuznetsov', 'Popov', 'Vasiliev', 'Petrov', 'Sokolov', 'Mikhailov']
  },
  polish: {
    male: ['Marek', 'Piotr', 'Tomasz', 'Krzysztof', 'Andrzej', 'Janusz', 'Michał', 'Wojciech'],
    female: ['Anna', 'Magdalena', 'Katarzyna', 'Agnieszka', 'Ewa', 'Marta', 'Barbara', 'Halina'],
    last: ['Nowak', 'Kowalski', 'Wiśniewski', 'Wójcik', 'Kowalczyk', 'Kamiński', 'Lewandowski', 'Zieliński']
  },
  italian: {
    male: ['Marco', 'Andrea', 'Davide', 'Luca', 'Francesco', 'Giovanni', 'Stefano', 'Alessandro'],
    female: ['Giulia', 'Sofia', 'Martina', 'Chiara', 'Francesca', 'Alessia', 'Elena', 'Sara'],
    last: ['Rossi', 'Russo', 'Ferrari', 'Esposito', 'Bianchi', 'Romano', 'Colombo', 'Ricci']
  },
  dutch: {
    male: ['Jan', 'Pieter', 'Willem', 'Hendrik', 'Bram', 'Jeroen', 'Maarten', 'Sander'],
    female: ['Anne', 'Marieke', 'Sanne', 'Femke', 'Els', 'Ingrid', 'Karin', 'Linda'],
    last: ['de Jong', 'Jansen', 'de Vries', 'van den Berg', 'van Dijk', 'Bakker', 'Visser', 'Smit']
  },
  turkish: {
    male: ['Mehmet', 'Ahmet', 'Mustafa', 'Murat', 'Burak', 'Kerem', 'Deniz', 'Yusuf'],
    female: ['Zeynep', 'Elif', 'Defne', 'Selin', 'Ayşe', 'Ece', 'Derya', 'Merve'],
    last: ['Yılmaz', 'Kaya', 'Demir', 'Şahin', 'Çelik', 'Yıldız', 'Aydın', 'Arslan']
  },
  arabic: {
    male: ['Omar', 'Ahmed', 'Khalid', 'Youssef', 'Karim', 'Tariq', 'Sami', 'Hassan'],
    female: ['Layla', 'Noor', 'Salma', 'Hana', 'Yara', 'Amina', 'Farah', 'Rania'],
    last: ['Al-Hassan', 'Khalil', 'Nasser', 'Haddad', 'Mansour', 'Saleh', 'Aziz', 'Farouk']
  },
  persian: {
    male: ['Reza', 'Amir', 'Navid', 'Farhad', 'Sina', 'Omid', 'Arash', 'Bahram'],
    female: ['Niloufar', 'Sara', 'Leila', 'Shirin', 'Yasmin', 'Parisa', 'Mina', 'Roya'],
    last: ['Hosseini', 'Ahmadi', 'Karimi', 'Mohammadi', 'Rezaei', 'Moradi', 'Jafari', 'Shah']
  },
  southAsian: {
    male: ['Imran', 'Bilal', 'Faisal', 'Arif', 'Rahim', 'Zahid', 'Hamza', 'Rashed'],
    female: ['Sana', 'Ayesha', 'Fatima', 'Nazia', 'Farhana', 'Sadia', 'Hira', 'Rukhsana'],
    last: ['Khan', 'Ahmed', 'Hussain', 'Rahman', 'Chowdhury', 'Ali', 'Malik', 'Islam']
  },
  indonesian: {
    male: ['Agus', 'Budi', 'Dimas', 'Fajar', 'Bayu', 'Arif', 'Hafiz', 'Slamet'],
    female: ['Siti', 'Dewi', 'Putri', 'Ayu', 'Rina', 'Indah', 'Nurul', 'Fitri'],
    last: ['Santoso', 'Wijaya', 'Pratama', 'Saputra', 'Hidayat', 'Nugroho', 'Rahman', 'Ismail']
  },
  thai: {
    male: ['Somchai', 'Nattapong', 'Anan', 'Kittisak', 'Preecha', 'Chaiwat', 'Thanakorn', 'Phurin'],
    female: ['Siriporn', 'Nattaya', 'Pimchanok', 'Kanya', 'Anong', 'Ratchanee', 'Supaporn', 'Chalisa'],
    last: ['Srisuk', 'Chaiyaporn', 'Wongchai', 'Rattanakul', 'Suwannarat', 'Phromma', 'Thongchai', 'Khamdee']
  },
  vietnamese: {
    male: ['Minh', 'Anh', 'Hùng', 'Dũng', 'Quang', 'Tuấn', 'Phúc', 'Nam'],
    female: ['Linh', 'Mai', 'Lan', 'Hương', 'Thảo', 'Ngọc', 'Trang', 'Hà'],
    last: ['Nguyễn', 'Trần', 'Lê', 'Phạm', 'Hoàng', 'Huỳnh', 'Võ', 'Đặng']
  },
  japanese: {
    male: ['Hiroshi', 'Takashi', 'Kenji', 'Akira', 'Satoshi', 'Naoki', 'Toshio', 'Kazuo'],
    female: ['Yuko', 'Keiko', 'Michiko', 'Sachiko', 'Akiko', 'Emiko', 'Noriko', 'Yumi'],
    last: ['Sato', 'Suzuki', 'Takahashi', 'Tanaka', 'Watanabe', 'Ito', 'Yamamoto', 'Nakamura']
  },
  korean: {
    male: ['Junho', 'Sangwoo', 'Minsoo', 'Hyunwoo', 'Jisung', 'Taeyang', 'Doyun', 'Seokjin'],
    female: ['Hyunsook', 'Sunhee', 'Youngmi', 'Jisoo', 'Minji', 'Yerin', 'Soeun', 'Eunji'],
    last: ['Kim', 'Lee', 'Park', 'Choi', 'Jung', 'Kang', 'Cho', 'Yoon']
  },
  centralAsian: {
    male: ['Temur', 'Batbayar', 'Nursultan', 'Alikhan', 'Ganbold', 'Yerlan', 'Munkh', 'Azamat'],
    female: ['Anu', 'Aigerim', 'Saruul', 'Dilnaz', 'Nomin', 'Zhanar', 'Khulan', 'Aruzhan'],
    last: ['Batmunkh', 'Kassenov', 'Erdenebat', 'Zhumabek', 'Altankhuyag', 'Suleimenov', 'Ganbaatar', 'Bekturov']
  }
};

export const COUNTRY_PLAN = [
  { code: 'US', country: '美国', cities: ['New York', 'San Francisco', 'Seattle', 'Boston'], timezone: 'America/New_York', languages: ['en'], pool: 'anglo', count: 13 },
  { code: 'GB', country: '英国', cities: ['London', 'Manchester', 'Edinburgh'], timezone: 'Europe/London', languages: ['en'], pool: 'anglo', count: 6 },
  { code: 'CA', country: '加拿大', cities: ['Toronto', 'Vancouver', 'Montreal'], timezone: 'America/Toronto', languages: ['en', 'fr'], pool: 'anglo', count: 5 },
  { code: 'AU', country: '澳大利亚', cities: ['Sydney', 'Melbourne', 'Brisbane'], timezone: 'Australia/Sydney', languages: ['en'], pool: 'anglo', count: 4 },
  { code: 'NZ', country: '新西兰', cities: ['Auckland', 'Wellington'], timezone: 'Pacific/Auckland', languages: ['en'], pool: 'anglo', count: 2 },
  { code: 'IE', country: '爱尔兰', cities: ['Dublin', 'Cork'], timezone: 'Europe/Dublin', languages: ['en'], pool: 'anglo', count: 2 },
  { code: 'SG', country: '新加坡', cities: ['Singapore'], timezone: 'Asia/Singapore', languages: ['en', 'zh'], pool: 'anglo', count: 3 },
  { code: 'IN', country: '印度', cities: ['New Delhi', 'Mumbai', 'Bengaluru', 'Chennai'], timezone: 'Asia/Kolkata', languages: ['en', 'hi'], pool: 'indian', count: 8 },
  { code: 'PH', country: '菲律宾', cities: ['Manila', 'Cebu'], timezone: 'Asia/Manila', languages: ['en'], pool: 'anglo', count: 3 },
  { code: 'NG', country: '尼日利亚', cities: ['Lagos', 'Abuja'], timezone: 'Africa/Lagos', languages: ['en'], pool: 'african', count: 4 },
  { code: 'KE', country: '肯尼亚', cities: ['Nairobi', 'Mombasa'], timezone: 'Africa/Nairobi', languages: ['en', 'sw'], pool: 'african', count: 3 },
  { code: 'ZA', country: '南非', cities: ['Johannesburg', 'Cape Town'], timezone: 'Africa/Johannesburg', languages: ['en'], pool: 'african', count: 3 },
  { code: 'GH', country: '加纳', cities: ['Accra', 'Kumasi'], timezone: 'Africa/Accra', languages: ['en'], pool: 'african', count: 2 },
  { code: 'DE', country: '德国', cities: ['Berlin', 'Munich', 'Hamburg'], timezone: 'Europe/Berlin', languages: ['de', 'en'], pool: 'german', count: 6 },
  { code: 'FR', country: '法国', cities: ['Paris', 'Lyon', 'Marseille'], timezone: 'Europe/Paris', languages: ['fr', 'en'], pool: 'french', count: 7 },
  { code: 'ES', country: '西班牙', cities: ['Madrid', 'Barcelona', 'Valencia'], timezone: 'Europe/Madrid', languages: ['es'], pool: 'spanish', count: 4 },
  { code: 'MX', country: '墨西哥', cities: ['Mexico City', 'Guadalajara', 'Monterrey'], timezone: 'America/Mexico_City', languages: ['es'], pool: 'spanish', count: 4 },
  { code: 'BR', country: '巴西', cities: ['São Paulo', 'Rio de Janeiro', 'Brasília'], timezone: 'America/Sao_Paulo', languages: ['pt'], pool: 'portuguese', count: 6 },
  { code: 'PT', country: '葡萄牙', cities: ['Lisbon', 'Porto'], timezone: 'Europe/Lisbon', languages: ['pt'], pool: 'portuguese', count: 2 },
  { code: 'AR', country: '阿根廷', cities: ['Buenos Aires', 'Córdoba'], timezone: 'America/Argentina/Buenos_Aires', languages: ['es'], pool: 'spanish', count: 3 },
  { code: 'CL', country: '智利', cities: ['Santiago', 'Valparaíso'], timezone: 'America/Santiago', languages: ['es'], pool: 'spanish', count: 2 },
  { code: 'RU', country: '俄罗斯', cities: ['Moscow', 'Saint Petersburg', 'Novosibirsk'], timezone: 'Europe/Moscow', languages: ['ru'], pool: 'russian', count: 6 },
  { code: 'UA', country: '乌克兰', cities: ['Kyiv', 'Lviv'], timezone: 'Europe/Kyiv', languages: ['uk', 'ru'], pool: 'russian', count: 3 },
  { code: 'PL', country: '波兰', cities: ['Warsaw', 'Kraków'], timezone: 'Europe/Warsaw', languages: ['pl'], pool: 'polish', count: 3 },
  { code: 'IT', country: '意大利', cities: ['Rome', 'Milan', 'Florence'], timezone: 'Europe/Rome', languages: ['it'], pool: 'italian', count: 4 },
  { code: 'NL', country: '荷兰', cities: ['Amsterdam', 'Rotterdam'], timezone: 'Europe/Amsterdam', languages: ['nl', 'en'], pool: 'dutch', count: 3 },
  { code: 'TR', country: '土耳其', cities: ['Istanbul', 'Ankara', 'Izmir'], timezone: 'Europe/Istanbul', languages: ['tr'], pool: 'turkish', count: 4 },
  { code: 'EG', country: '埃及', cities: ['Cairo', 'Alexandria'], timezone: 'Africa/Cairo', languages: ['ar'], pool: 'arabic', count: 4 },
  { code: 'MA', country: '摩洛哥', cities: ['Casablanca', 'Rabat'], timezone: 'Africa/Casablanca', languages: ['ar', 'fr'], pool: 'arabic', count: 3 },
  { code: 'SA', country: '沙特阿拉伯', cities: ['Riyadh', 'Jeddah'], timezone: 'Asia/Riyadh', languages: ['ar'], pool: 'arabic', count: 3 },
  { code: 'AE', country: '阿联酋', cities: ['Dubai', 'Abu Dhabi'], timezone: 'Asia/Dubai', languages: ['ar', 'en'], pool: 'arabic', count: 2 },
  { code: 'IR', country: '伊朗', cities: ['Tehran', 'Isfahan'], timezone: 'Asia/Tehran', languages: ['fa'], pool: 'persian', count: 3 },
  { code: 'PK', country: '巴基斯坦', cities: ['Karachi', 'Lahore', 'Islamabad'], timezone: 'Asia/Karachi', languages: ['ur', 'en'], pool: 'southAsian', count: 4 },
  { code: 'ID', country: '印度尼西亚', cities: ['Jakarta', 'Bandung', 'Surabaya'], timezone: 'Asia/Jakarta', languages: ['id'], pool: 'indonesian', count: 4 },
  { code: 'MY', country: '马来西亚', cities: ['Kuala Lumpur', 'Penang'], timezone: 'Asia/Kuala_Lumpur', languages: ['ms', 'en'], pool: 'indonesian', count: 3 },
  { code: 'TH', country: '泰国', cities: ['Bangkok', 'Chiang Mai'], timezone: 'Asia/Bangkok', languages: ['th'], pool: 'thai', count: 3 },
  { code: 'VN', country: '越南', cities: ['Hanoi', 'Ho Chi Minh City'], timezone: 'Asia/Ho_Chi_Minh', languages: ['vi'], pool: 'vietnamese', count: 3 },
  { code: 'JP', country: '日本', cities: ['Tokyo', 'Osaka', 'Kyoto'], timezone: 'Asia/Tokyo', languages: ['ja'], pool: 'japanese', count: 6 },
  { code: 'KR', country: '韩国', cities: ['Seoul', 'Busan'], timezone: 'Asia/Seoul', languages: ['ko'], pool: 'korean', count: 5 },
  { code: 'MN', country: '蒙古', cities: ['Ulaanbaatar'], timezone: 'Asia/Ulaanbaatar', languages: ['mn'], pool: 'centralAsian', count: 2 },
  { code: 'KZ', country: '哈萨克斯坦', cities: ['Almaty', 'Astana'], timezone: 'Asia/Almaty', languages: ['kk', 'ru'], pool: 'centralAsian', count: 2 }
];

export const LANGUAGE_LABELS = {
  zh: '中文', en: 'English', es: 'Español', fr: 'Français', de: 'Deutsch',
  ru: 'Русский', uk: 'Українська', ar: 'العربية', pt: 'Português', ja: '日本語',
  ko: '한국어', it: 'Italiano', nl: 'Nederlands', pl: 'Polski', tr: 'Türkçe',
  id: 'Bahasa Indonesia', ms: 'Bahasa Melayu', vi: 'Tiếng Việt', th: 'ไทย',
  hi: 'हिन्दी', ur: 'اردو', fa: 'فارسی', sw: 'Kiswahili', mn: 'Монгол', kk: 'Қазақша'
};

export const DEPARTMENT_PLAN = [
  {
    id: 'd1', name: '常任理事会', count: 4,
    leaderTitle: '常务理事',
    titles: ['常务理事', '理事', '秘书长', '副秘书长'],
    focus: '组织治理与全球战略', internationalShare: 0.5
  },
  {
    id: 'd5', name: '科学顾问委员会', count: 16,
    leaderTitle: '首席科学顾问',
    titles: ['首席科学顾问', '高级科学顾问', '科学顾问', '研究员'],
    focus: '科学咨询与研究方向的把握', internationalShare: 0.7
  },
  {
    id: 'd6', name: '项目管理部', count: 28,
    leaderTitle: '项目总监',
    titles: ['项目总监', '高级项目经理', '项目经理', '项目专员'],
    focus: '项目交付与跨部门协同', internationalShare: 0.35
  },
  {
    id: 'd7', name: '国际合作部', count: 40,
    leaderTitle: '国际合作总监',
    titles: ['国际合作总监', '区域合作经理', '国际合作专员', '翻译'],
    focus: '国际伙伴关系与区域合作', internationalShare: 0.85
  },
  {
    id: 'd8', name: '科学传播部', count: 24,
    leaderTitle: '传播总监',
    titles: ['传播总监', '内容策划', '新媒体运营', '视频编导', '视觉设计师'],
    focus: '科学传播与品牌内容', internationalShare: 0.3
  },
  {
    id: 'd9', name: '志愿者人力资源部', count: 18,
    leaderTitle: '人力资源总监',
    titles: ['人力资源总监', '招聘经理', '志愿者协调员', '人事专员'],
    focus: '志愿者招募与人才发展', internationalShare: 0.3
  },
  {
    id: 'd10', name: '财务与合规部', count: 16,
    leaderTitle: '财务总监',
    titles: ['财务总监', '财务经理', '会计', '合规专员', '法务顾问'],
    focus: '财务合规与风险控制', internationalShare: 0.2
  },
  {
    id: 'd11', name: '校园发展部', count: 36,
    leaderTitle: '校园发展总监',
    titles: ['校园发展总监', '高校合作经理', '校园大使协调员', '活动策划'],
    focus: '校园网络与青年发展', internationalShare: 0.25
  },
  {
    id: 'd12', name: '青年动员委员会', count: 34,
    leaderTitle: '青年动员总监',
    titles: ['青年动员总监', '区域协调人', '青年项目官', '社区运营'],
    focus: '青年动员与社区行动', internationalShare: 0.35
  },
  {
    id: 'd13', name: '生态保护项目委员会', count: 36,
    leaderTitle: '生态项目总监',
    titles: ['生态项目总监', '保护项目官员', '野外项目协调员', '生态研究员'],
    focus: '生态保护与野外项目', internationalShare: 0.5
  },
  {
    id: 'd14', name: '环境政策与法律委员会', count: 20,
    leaderTitle: '政策研究总监',
    titles: ['政策研究总监', '环境政策研究员', '法律顾问', '政策分析师'],
    focus: '环境政策与法律研究', internationalShare: 0.5
  },
  {
    id: 'd15', name: '技术与数据委员会', count: 28,
    leaderTitle: '技术总监',
    titles: ['技术总监', '数据科学家', '平台工程师', '产品经理', '数据工程师'],
    focus: '平台技术与数据治理', internationalShare: 0.45
  },
  {
    id: 'd16', name: '国际事务委员会', count: 28,
    leaderTitle: '国际事务总监',
    titles: ['国际事务总监', '多边合作官员', '区域代表', '礼宾协调员'],
    focus: '多边事务与国际交流', internationalShare: 0.85
  },
  {
    id: 'd17', name: '教育科普委员会', count: 28,
    leaderTitle: '教育项目总监',
    titles: ['教育项目总监', '课程设计师', '科普讲师', '教育项目经理'],
    focus: '教育科普与课程设计', internationalShare: 0.3
  },
  {
    id: 'd18', name: '外包劳务派遣人员', count: 6,
    leaderTitle: '行政主管',
    titles: ['行政主管', '行政助理', '司机', '安保专员'],
    focus: '行政支持与后勤保障', internationalShare: 0
  }
];

export const PERSONALITIES = [
  '热情直接，回复简短但很有行动力',
  '沉稳严谨，习惯先确认信息再表态',
  '幽默健谈，喜欢用轻松的比喻',
  '温和细致，会主动照顾别人的感受',
  '理性克制，关注数据和事实',
  '创意发散，经常提出新点子',
  '耐心倾听，擅长总结和推进',
  '干脆利落，喜欢把问题拆成清单'
];

export const INTERESTS = [
  '城市徒步', '手冲咖啡', '摄影', '开源社区', '纪录片', '跑步', '阅读',
  '旅行', '桌游', '志愿服务', '海洋保护', '气候议题', '教育公益', '设计',
  '人工智能', '数据可视化', '音乐', '烹饪', '骑行', '攀岩', '观鸟', '茶文化'
];

/** 既有语料：用于播种历史消息和模型失败时的兜底。 */
export const SEED_LINES = {
  zh: [
    '早上好，今天重庆这边降温了，大家出门记得加件外套。',
    '本周的项目周报我已经整理好，稍后同步到云盘。',
    '有人参加周四晚上的线上分享吗？主题是青年气候行动。',
    '刚看完新一版的传播方案，视觉方向比上一版清楚很多。',
    '提醒一下，今天 18:00 前需要提交本周的进展。',
    '国际合作部这边刚和内罗毕的伙伴开完会，后续会把纪要发出来。',
    '请问会议室 B 下午三点有人用吗？',
    '校园大使的招募海报已经出稿，欢迎提意见。',
    '今天的地铁有点挤，大家线上会议可能要晚几分钟。',
    '刚上传了一组野外监测照片，在云盘「生态项目 / 12月」。',
    '财务这边提醒：本月报销截止到 25 号。',
    '有谁熟悉问卷星的数据导出？想请教一下。',
    '感谢昨天帮忙校对报告的小伙伴，已经提交了。',
    '这周的读书会主题是《重新想象城市》，欢迎旁听。',
    '刚跑完 5 公里，回来继续改方案。',
    '技术委员会明天会做一次平台稳定性复盘，相关同学记得参加。',
    '新来的同事如果需要办公用品，可以找行政领取。',
    '今天的咖啡角有手冲，下午三点开始。',
    '看到大家对青年行动营的反馈了，我们会再优化报名流程。',
    '请问有谁在用 Notion 做项目看板？想交流一下经验。',
    '刚刚把会议纪要更新到公告系统，请相关伙伴确认。',
    '周末有去南山徒步的吗？可以一起。',
    '这版数据看板加了一个新的筛选维度，欢迎大家试用。',
    '国际事务委员会正在收集各国伙伴的节日问候素材。',
    '今天的学习分享很受启发，尤其是关于跨文化沟通的部分。',
    '提醒：明天上午 10:30 设计评审，材料已上传。',
    '刚收到合作方的确认邮件，项目可以按计划推进。',
    '有需要报修办公设备的同事，可以直接在工作台提交。',
    '本周志愿者排班表已更新，请值日的伙伴查看。',
    '大家好，我是新加入的生态项目协调员，请多关照。'
  ],
  en: [
    'Good morning from Nairobi. The field team finished the morning survey and everyone is safe.',
    'Just uploaded the latest project deck to the shared drive.',
    'Is anyone joining the climate action webinar on Thursday?',
    'Quick reminder: weekly updates are due by 18:00 today.',
    'The new dashboard is live. Feedback is welcome.',
    'We had a productive call with our partners in Southeast Asia this morning.',
    'Sharing a few photos from the coastal cleanup in the drive folder.',
    'Does anyone know a good tool for multilingual surveys?',
    'The volunteer onboarding guide has been updated.',
    'Thanks to everyone who helped review the report yesterday.',
    'Coffee corner is open at 3 pm today, come by if you are around.',
    'The design review has moved to tomorrow at 10:30.',
    'Looking for a teammate to co-host the next community call.',
    'The finance team reminds everyone that expense reports are due on the 25th.',
    'Great discussion in the education working group today.',
    'We are collecting holiday greetings from all regional teams.',
    'The platform maintenance window is scheduled for Saturday night.',
    'Could someone share the link to the project brief?',
    'Welcome to the new colleagues joining us this week!',
    'Just finished a 5k run and back to the proposal.'
  ],
  es: [
    'Buenos días desde Madrid, ya subí las fotos del evento al drive.',
    '¿Alguien se une a la reunión de clima del jueves?',
    'Recordatorio: el informe semanal vence hoy a las 18:00.',
    'El nuevo panel de datos ya está disponible, ¡espero sus comentarios!',
    'Hoy tuvimos una reunión muy productiva con los socios de la región.'
  ],
  fr: [
    'Bonjour depuis Paris, le compte rendu de la réunion est en ligne.',
    'Quelqu’un participe au webinaire de jeudi ?',
    'Petit rappel : les mises à jour hebdomadaires sont à rendre avant 18 h.',
    'Les photos de l’atelier sont dans le dossier partagé.',
    'Merci à toutes les personnes qui ont relu le rapport hier.'
  ],
  ar: [
    'صباح الخير من القاهرة، تم رفع تقرير المشروع على السحابة.',
    'هل يشارك أحد في جلسة العمل يوم الخميس؟',
    'تذكير: آخر موعد لتحديثات الأسبوع اليوم الساعة 18:00.'
  ],
  ru: [
    'Доброе утро из Москвы, отчёт по проекту уже в облаке.',
    'Кто-нибудь участвует в вебинаре в четверг?',
    'Напоминание: недельные отчёты нужно сдать сегодня до 18:00.'
  ],
  ja: [
    'おはようございます。東京からです。資料を共有フォルダに上げました。',
    '木曜日のオンライン共有会に参加される方はいますか？',
    '本日の週次報告は18時までにお願いします。'
  ],
  ko: [
    '안녕하세요, 서울에서 인사드립니다. 회의 자료를 공유 드라이브에 올렸습니다.',
    '목요일 온라인 세미나에 참여하실 분 계신가요?'
  ],
  de: [
    'Guten Morgen aus Berlin, die Projektunterlagen sind im Laufwerk.',
    'Wer nimmt am Donnerstag am Online-Workshop teil?'
  ],
  pt: [
    'Bom dia de São Paulo, o relatório do projeto já está no drive.',
    'Alguém participa do webinar de quinta-feira?'
  ]
};

export const APPROVAL_TEMPLATES = {
  zh: [
    { type: '请假', titles: ['年假申请', '调休申请', '事假申请'], reason: '因家中有事需要处理，工作已与同事交接，申请休假。', form: { 假期类型: '年假', 时长: '2 天' } },
    { type: '报销', titles: ['差旅报销', '活动物料报销', '交通费报销'], reason: '参加区域交流活动的差旅与物料费用，发票已整理并上传。', form: { 费用类型: '差旅', 发票: '4 张' } },
    { type: '采购', titles: ['办公设备采购', '活动物资采购'], reason: '项目现场需要补充设备和物资，已比较供应商报价。', form: { 采购物品: '项目设备', 数量: '1' } },
    { type: '出差', titles: ['项目调研出差', '合作伙伴拜访'], reason: '前往项目现场进行调研和伙伴沟通，行程已初步确认。', form: { 目的地: '项目现场', 时长: '3 天' } },
    { type: '用印', titles: ['合作协议用印', '项目文件用印'], reason: '合作协议已完成法务审核，申请用印并归档。', form: { 文件类型: '合作协议', 份数: '2' } },
    { type: '付款', titles: ['项目服务付款', '活动场地付款'], reason: '服务已完成验收，按合同节点申请付款。', form: { 付款类型: '服务费', 币种: 'CNY' } }
  ],
  en: [
    { type: '请假', titles: ['Annual leave request', 'Personal leave request'], reason: 'Requesting leave for a family matter. Work has been handed over to the team.', form: { 假期类型: '年假', 时长: '2 天' } },
    { type: '报销', titles: ['Travel expense claim', 'Event materials claim'], reason: 'Travel and materials for the regional workshop. Receipts are attached.', form: { 费用类型: '差旅', 发票: '4 张' } },
    { type: '采购', titles: ['Equipment purchase request'], reason: 'The field project needs additional equipment. Quotes have been compared.', form: { 采购物品: '项目设备', 数量: '1' } },
    { type: '出差', titles: ['Field research trip'], reason: 'Traveling to the project site for research and partner meetings.', form: { 目的地: '项目现场', 时长: '3 天' } },
    { type: '用印', titles: ['Partnership agreement seal'], reason: 'The agreement has passed legal review. Requesting signature and filing.', form: { 文件类型: '合作协议', 份数: '2' } },
    { type: '付款', titles: ['Service payment request'], reason: 'The service has been accepted. Requesting payment per the contract milestone.', form: { 付款类型: '服务费', 币种: 'CNY' } }
  ]
};

/**
 * 标点习惯：模拟真实同事之间不同的输入习惯。
 * 生成后会按这里的规则做一次轻量后处理，避免整段文字都像同一个人写的。
 */
export const PUNCTUATION_STYLES = [
  {
    id: 'zh_full',
    label: '中文标点',
    instruction: '使用中文标点，逗号用，句号用。问号用？感叹号用！'
  },
  {
    id: 'zh_end_only',
    label: '整段只在结尾加中文句号',
    instruction: '整段话中间不要加任何标点，靠空格或换行分开短句，只在整段最后加一个中文句号。'
  },
  {
    id: 'en_full',
    label: '英文标点',
    instruction: '使用英文标点 . , ! ?，不要使用中文全角标点。'
  },
  {
    id: 'en_end_only',
    label: '整段只在结尾加英文句号',
    instruction: '整段话中间不要加任何标点，靠空格分开短句，只在整段最后加一个英文句号。'
  },
  {
    id: 'none',
    label: '完全不打标点',
    instruction: '整段话不要使用任何标点符号，用空格或换行分开短句。'
  },
  {
    id: 'mixed',
    label: '中英标点混用',
    instruction: '可以自然混用中英文标点，但不要使用引号。'
  }
];

export const TONE_STYLES = {
  formal: '偏公文口吻，措辞克制、完整，常用现将、有关、按照、请予、特此说明等表达，但不要写成红头文件全文；日常同事交流不必真的写成公文。',
  casual: '日常口语，像同事之间聊天，句子短，偶尔用收到、我这边、回头、稍等这类口语。',
  warm: '温和友善，先回应对方的情绪或处境，再表达自己的看法；不是一味说好话，遇到问题也要如实指出。',
  dry: '简洁直接，只讲事实和下一步，不寒暄；可以有正常的感谢和关心，不要像没有情绪的工单系统。',
  humorous: '轻松一点，偶尔用一句不冒犯人的玩笑或自嘲，但不要强行搞笑；对方明显焦虑、疲惫或遇到事故时先认真回应。'
};

/**
 * 不同部门的默认情绪温度。只是基线，最终还会受个人语气风格和稳定个体差异影响。
 * 财务、法务、合规、治理等岗位不适合过度活泼；人力、青年、传播、教育等更适合有温度的表达。
 */
export const DEPT_WARMTH = {
  d1: 0.24,
  d5: 0.34,
  d6: 0.68,
  d7: 0.64,
  d8: 0.9,
  d9: 0.86,
  d10: 0.2,
  d11: 0.9,
  d12: 0.92,
  d13: 0.58,
  d14: 0.22,
  d15: 0.48,
  d16: 0.3,
  d17: 0.88,
  d18: 0.76
};

const TONE_WARMTH_DELTA = {
  formal: -0.16,
  casual: 0.04,
  warm: 0.18,
  dry: -0.18,
  humorous: 0.16
};

function stablePersonaJitter(id) {
  const text = String(id || '');
  let hash = 0;
  for (let i = 0; i < text.length; i += 1) hash = (hash * 31 + text.charCodeAt(i)) >>> 0;
  return ((hash % 100) / 100 - 0.5) * 0.16;
}

export function clampWarmth(value) {
  return Math.max(0.05, Math.min(0.98, Number(value) || 0.5));
}

/** 老数据没有 warmth 字段也能得到稳定人设，不必重新播种。 */
export function personaWarmth(persona = {}) {
  if (Number.isFinite(Number(persona.warmth))) return clampWarmth(persona.warmth);
  const base = DEPT_WARMTH[persona.deptId] ?? 0.56;
  const toneDelta = TONE_WARMTH_DELTA[persona.toneStyle] ?? 0;
  return clampWarmth(base + toneDelta + stablePersonaJitter(persona.id));
}

export function personaInitiative(persona = {}) {
  const stored = Number(persona.initiative);
  if (persona.initiativeVersion >= 2 && Number.isFinite(stored)) {
    return Math.max(0.1, Math.min(1, stored));
  }
  // 旧种子的 initiative 只有 0.2~0.65；与新温度融合后适度提高，且无需迁移数据库。
  const legacy = Number.isFinite(stored) ? Math.max(0, Math.min(1, stored)) : 0.4;
  return clampWarmth(0.3 + personaWarmth(persona) * 0.5 + legacy * 0.18);
}

export function emotionalSpeechInstruction(persona = {}, { groupScope = 'group' } = {}) {
  const warmth = personaWarmth(persona);
  const language = persona.primaryLanguage || 'zh';
  const lines = [
    '你不是客服、播报器或工作总结机器人。先像真实同事一样捕捉对方的情绪和处境，再回应事情：好消息可以真诚开心，对方疲惫或遇到麻烦时可以先表示理解，协作完成后可以自然道谢。',
    '关心要具体、适度，不说教、不空泛安慰、不替对方做保证，也不要每条消息都强行共情或追问。'
  ];
  if (groupScope === 'department') {
    lines.push('这是相对熟悉的部门群，可以有同事间的默契、轻松调侃和互相照应；但不要窥探隐私，也不要拿别人的失误开玩笑。');
  } else if (groupScope === 'allHands') {
    lines.push('这是跨部门全员群，彼此熟悉程度不同，友好、大方、有分寸；不要假装和每个人都很熟，也不要把部门内部梗带到全员群。');
  }
  if (language === 'zh') {
    if (warmth >= 0.72) {
      lines.push('你的表达可以活泼自然，允许在合适的句子里使用啊、呀、啦、呢、嘛、哦、哈等语气助词，例如“收到啦”“这个主意不错呀”“辛苦啦，我来跟进”。通常一句话最多一个，不要每句都用，更不要连续堆叠“啊啊呀啦呢嘛”。');
      lines.push('不要使用亲亲、宝子、喵、嘤嘤等刻意卖萌或客服口吻；男性、女性和不同职务都按各自性格自然说话，不能所有人都用同一种甜腻语气。');
    } else if (warmth >= 0.43) {
      lines.push('你的语气温和自然，偶尔可以用呢、吧、啊、哈等轻微语气词，但不要每条都用；认真讨论问题时直接说事实。');
    } else {
      lines.push('你的表达偏克制，基本不使用啊、啦、呀、嘛等语气词，也不卖萌；但不等于冷漠，可以用“辛苦了”“谢谢”“我理解你的顾虑”“麻烦确认一下”等正常表达。');
    }
  } else if (language === 'ja') {
    lines.push(warmth >= 0.55 ? '自然な範囲で「ね」「よ」「ですね」などの柔らかい終助詞を使ってよいが、毎回は使わない。' : '落ち着いた丁寧な口調を保ち、過度な感情表現や甘えた話し方はしない。');
  } else if (language === 'ko') {
    lines.push(warmth >= 0.55 ? '자연스러운 대화에서 가끔 부드러운 종결 어미나 감탄을 사용하되, 매 문장에 넣지 않는다.' : '차분하고 간결한 존댓말을 유지하며 과도한 애교나 감정 표현은 피한다.');
  } else if (language === 'en') {
    lines.push(warmth >= 0.55 ? 'Sound warm and human; occasional natural particles or reactions such as “haha”, “nice”, “got it”, “thanks a lot” are fine, but do not force them into every sentence.' : 'Stay calm and concise. You can still say “thanks”, “I understand”, or “appreciate it”; do not sound cold or robotic.');
  }
  return lines.join('\n');
}

/** 所有模拟成员共用的反 AI 腔规则。 */
export const HUMAN_RULES = [
  '你是一个真实存在的人，不要提到自己是人工智能、语言模型、机器人或模拟账号。',
  '不要使用引号、双引号、书名号来强调词语，也不要堆叠括号补充说明。',
  '不要使用首先其次最后、综上所述、总的来说、希望对你有帮助这类明显的 AI 或客服话术。',
  '不要用 markdown 列表、编号列表、加粗或小标题，像普通聊天一样直接说话。',
  '不要每句都完整、工整、对称，允许口语、省略和轻微的停顿。',
  '不要重复对方刚说过的话，也不要复述自己的职位和部门。',
  '不要编造敏感政治、医疗、法律结论，不传播未经证实的消息。',
  '回复要短，通常一到三句话；除非对方明确要求详细说明。'
].join('\n');

/** 每个部门当前正在推进的具体事项，用来让发言有真实的工作上下文。 */
export const PROJECTS_BY_DEPT = {
  d1: ['全球治理框架修订', '2027 战略规划', '理事会换届筹备'],
  d5: ['气候风险评估报告', '青年科学家网络', '科学顾问年度会议'],
  d6: ['全球青年行动营', '区域项目协同平台', '项目季度复盘'],
  d7: ['东南亚伙伴网络', '欧洲区域合作备忘录', '国际志愿者交流'],
  d8: ['年度传播计划', '多语言内容矩阵', '短视频栏目'],
  d9: ['志愿者招募季', '区域培训体系', '人才盘点'],
  d10: ['年度预算编制', '项目资金合规检查', '采购流程优化'],
  d11: ['校园大使计划', '高校联合课程', '青年论坛'],
  d12: ['社区行动月', '青年气候倡议', '区域动员网络'],
  d13: ['红树林修复项目', '野生动物监测', '社区共管试点'],
  d14: ['环境政策白皮书', '气候诉讼研究', '政策倡导培训'],
  d15: ['协同办公平台升级', '数据治理规范', 'AI 助手试点'],
  d16: ['多边会议筹备', '国际伙伴访问', '全球倡议对接'],
  d17: ['科普课程包', '教师培训营', '青少年科学营'],
  d18: ['办公区改造', '大型活动后勤', '资产盘点']
};

export const LIFE_DETAILS = [
  '最近在准备周末的城市徒步',
  '孩子刚上初中，晚上要辅导作业',
  '在学做手冲咖啡',
  '刚搬了家，还在整理书架',
  '每周三固定去打羽毛球',
  '最近在补一档历史纪录片',
  '父母从老家过来住了一阵',
  '在练隶书，写得还不太好',
  '养了一只橘猫，最近特别黏人',
  '周末常去菜市场买菜做饭',
  '正在准备一个半程马拉松',
  '喜欢坐地铁时看书',
  '最近在研究茶具',
  '假期想带家人去周边自驾',
  '在整理这些年拍的照片',
  '最近睡眠不太好，开始早睡',
  '学了两句西班牙语',
  '阳台上种了几盆香草'
];

export const COMMUNICATION_HABITS = [
  '习惯先问一句对方方便吗',
  '喜欢用短句，一次只说一件事',
  '说话前会先确认事实',
  '偶尔夹一个英文词',
  '喜欢用反问句推进话题',
  '回复时经常先应一声',
  '不爱寒暄，直接说重点',
  '会把问题拆成两三点说',
  '喜欢用生活里的比喻',
  '遇到不确定的事会直接说不确定',
  '经常补一句时间安排',
  '偶尔自嘲一下'
];

export const MENTION_HABITS = [
  '偶尔会在群里@具体负责的同事',
  '遇到跨部门的事会@对应负责人',
  '不太主动@人，除非确实需要对方回应',
  '喜欢在群里@人确认进度'
];


