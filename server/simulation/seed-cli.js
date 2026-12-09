import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildSimulationPlan, buildAssetManifest } from './personas.js';
import { SIM_ALL_HANDS_ID } from './data.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..', '..');
const dataDir = process.env.WEPO_DATA_DIR ? path.resolve(process.env.WEPO_DATA_DIR) : path.join(rootDir, 'data');
const uploadDir = process.env.WEPO_UPLOAD_DIR ? path.resolve(process.env.WEPO_UPLOAD_DIR) : path.join(rootDir, 'uploads');
const dbFile = path.join(dataDir, 'db.json');
const args = process.argv.slice(2);
const flag = (name) => args.includes(`--${name}`);
const valueOf = (name) => {
  const index = args.indexOf(`--${name}`);
  return index >= 0 ? args[index + 1] : '';
};

function readDb() {
  if (!fs.existsSync(dbFile)) {
    throw new Error(`未找到数据文件：${dbFile}`);
  }
  return JSON.parse(fs.readFileSync(dbFile, 'utf8'));
}

function stamp() {
  return new Date().toISOString().replace(/[:.]/g, '-');
}

function backup(db) {
  const dir = path.join(dataDir, 'backups');
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, `db-before-simulation-${stamp()}.json`);
  fs.writeFileSync(file, JSON.stringify(db, null, 2));
  // 同时更新 store.js 使用的兜底备份，避免主文件异常时回退到旧数据。
  fs.writeFileSync(path.join(dataDir, 'db.json.bak'), JSON.stringify(db, null, 2));
  return file;
}

function writeDb(db) {
  const tmp = `${dbFile}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(db, null, 2));
  fs.renameSync(tmp, dbFile);
}

function recalcDepartments(db, removedIds = new Set()) {
  for (const dept of db.departments || []) {
    dept.memberCount = (db.users || []).filter(
      (user) => user.deptId === dept.id && user.role !== 'bot' && (user.status || 'active') !== 'frozen'
    ).length;
    if (removedIds.has(dept.leaderId)) dept.leaderId = '';
  }
}

function applySeed(db, { force = false } = {}) {
  const existingSimulated = (db.users || []).filter((user) => user?.simulated);
  if (existingSimulated.length && !force) {
    console.log(`[seed] 已存在 ${existingSimulated.length} 位模拟成员，使用 --force 可重新播种。`);
    return;
  }
  if (existingSimulated.length && force) {
    console.log('[seed] 检测到旧模拟数据，先清理。');
    removeSeed(db);
  }

  const plan = buildSimulationPlan({ existingUsers: db.users || [] });
  const existingIds = new Set((db.users || []).map((user) => user.id));
  const addedUsers = plan.users.filter((user) => !existingIds.has(user.id));
  db.users = [...(db.users || []), ...addedUsers];

  // 部门人数与负责人。
  for (const patch of plan.departmentPatches) {
    const dept = (db.departments || []).find((item) => item.id === patch.id);
    if (!dept) continue;
    dept.memberCount = patch.memberCount;
    if ((!dept.leaderId || dept.leaderId === 'bot') && patch.fakeLeaderId) {
      dept.leaderId = patch.fakeLeaderId;
    }
  }
  recalcDepartments(db);

  // 全员群：已存在则更新成员，避免重复创建。
  const existingAllHands = (db.conversations || []).find((conv) => conv.allHands);
  if (existingAllHands) {
    existingAllHands.memberIds = plan.allHands.memberIds;
    existingAllHands.memberCount = plan.allHands.memberCount;
    existingAllHands.description = plan.allHands.description;
    existingAllHands.ownerId = existingAllHands.ownerId || plan.allHands.ownerId;
  } else {
    db.conversations = [plan.allHands, ...(db.conversations || [])];
  }

  // 清理旧的模拟消息，再写入种子消息。
  db.messages = (db.messages || []).filter((message) => !(message.simulated && message.conversationId === SIM_ALL_HANDS_ID));
  db.messages = [...db.messages, ...plan.seedMessages];
  db.messages.sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt));
  if (db.messages.length > 200000) db.messages = db.messages.slice(-150000);

  // 审批、通知、审计。
  db.approvals = (db.approvals || []).filter((approval) => !approval.simulated);
  db.approvals = [...plan.seedApprovals, ...db.approvals];
  db.notifications = (db.notifications || []).filter((notification) => !notification.simulated);
  db.notifications = [...plan.notifications, ...db.notifications];
  db.auditLogs = (db.auditLogs || []).filter((log) => !log.simulated);
  db.auditLogs = [...plan.auditSeeds, ...db.auditLogs];

  // 模拟成员初始在线状态，进入 App 后能直接看到在线人数。
  for (let i = 0; i < addedUsers.length; i += 4) {
    addedUsers[i].online = true;
  }

  // 初始化每个人的短期记忆，保证后续发言能接上前文。
  const personas = plan.personas;
  for (const message of plan.seedMessages) {
    const persona = personas[message.senderId];
    if (!persona) continue;
    persona.memory = persona.memory || { lines: [], topics: [], lastSpokeAt: null };
    persona.memory.lines = [...(persona.memory.lines || []), {
      at: message.createdAt,
      conversationId: message.conversationId,
      text: message.content
    }].slice(-40);
    persona.memory.lastSpokeAt = message.createdAt;
  }

  const now = Date.now();
  db.simulation = {
    version: 1,
    enabled: true,
    seededAt: new Date(now).toISOString(),
    personas,
    leaders: plan.leaders,
    queue: [],
    stats: { ambient: 0, replies: 0, approvals: 0 },
    nextBatchAt: new Date(now + 45 * 1000).toISOString(),
    nextApprovalAt: new Date(now + 40 * 60 * 1000).toISOString(),
    lastBatchAt: null,
    presenceInitialized: true,
    lastPresenceAt: null
  };

  writeDb(db);
  const missingAssets = plan.users.filter((user) => {
    const persona = plan.personas[user.id];
    const ext = persona.avatarFile.split('.').pop();
    return !fs.existsSync(path.join(uploadDir, 'sim-assets', 'avatars', `${user.id}.${ext}`))
      || !fs.existsSync(path.join(uploadDir, 'sim-assets', 'covers', `${user.id}.jpg`));
  }).length;
  console.log(`[seed] 完成：新增 ${addedUsers.length} 位模拟成员，全员群 ${plan.allHands.memberCount} 人。`);
  console.log(`[seed] 种子消息 ${plan.seedMessages.length} 条，审批 ${plan.seedApprovals.length} 条，通知 ${plan.notifications.length} 条。`);
  if (missingAssets) {
    console.log(`[seed] 警告：仍有 ${missingAssets} 位成员的头像或封面素材未上传到 ${path.join(uploadDir, 'sim-assets')}`);
  }
}

function removeSeed(db) {
  const simIds = new Set((db.users || []).filter((user) => user?.simulated).map((user) => user.id));
  if (!simIds.size) {
    console.log('[remove] 没有需要清理的模拟成员。');
    delete db.simulation;
    return;
  }
  const removedConversations = new Set(
    (db.conversations || [])
      .filter((conv) => conv.simulated || (conv.memberIds || []).some((id) => simIds.has(id)))
      .map((conv) => conv.id)
  );
  db.users = (db.users || []).filter((user) => !simIds.has(user.id));
  db.conversations = (db.conversations || []).filter((conv) => !removedConversations.has(conv.id));
  db.messages = (db.messages || []).filter(
    (message) => !simIds.has(message.senderId) && !removedConversations.has(message.conversationId)
  );
  db.approvals = (db.approvals || []).filter(
    (approval) => !approval.simulated && !simIds.has(approval.applicantId)
  );
  db.notifications = (db.notifications || []).filter(
    (notification) => !notification.simulated && !simIds.has(notification.userId)
  );
  db.auditLogs = (db.auditLogs || []).filter((log) => !log.simulated && !simIds.has(log.userId));
  db.moments = (db.moments || [])
    .filter((moment) => !simIds.has(moment.authorId))
    .map((moment) => ({
      ...moment,
      comments: (moment.comments || []).filter((comment) => !simIds.has(comment.userId)),
      likes: (moment.likes || []).filter((id) => !simIds.has(id))
    }));
  db.friendships = (db.friendships || []).filter((item) => !simIds.has(item.userId) && !simIds.has(item.friendId));
  db.friendRequests = (db.friendRequests || []).filter((item) => !simIds.has(item.from) && !simIds.has(item.to));
  db.events = (db.events || []).filter((event) => !simIds.has(event.ownerId));
  db.todos = (db.todos || []).filter((todo) => !simIds.has(todo.ownerId));
  db.attendance = (db.attendance || []).filter((record) => !simIds.has(record.userId));
  db.meetings = (db.meetings || [])
    .filter((meeting) => !simIds.has(meeting.hostId))
    .map((meeting) => ({
      ...meeting,
      participants: (meeting.participants || []).filter((id) => !simIds.has(id))
    }));
  delete db.simulation;
  recalcDepartments(db, simIds);
  writeDb(db);
  console.log(`[remove] 已清除 ${simIds.size} 位模拟成员及关联数据。`);
}

function main() {
  if (!fs.existsSync(dataDir)) {
    console.error(`[seed] 数据目录不存在：${dataDir}`);
    process.exit(1);
  }
  const db = readDb();

  if (flag('manifest')) {
    const out = valueOf('manifest');
    const plan = buildSimulationPlan({ existingUsers: db.users || [] });
    const manifest = buildAssetManifest(plan);
    if (out) {
      fs.mkdirSync(path.dirname(out), { recursive: true });
      fs.writeFileSync(out, JSON.stringify({ generatedAt: new Date().toISOString(), assets: manifest }, null, 2));
      console.log(`[manifest] 已写入 ${out}，共 ${manifest.length} 位成员。`);
    } else {
      console.log(JSON.stringify({ assets: manifest }, null, 2));
    }
    return;
  }

  if (flag('remove')) {
    if (!flag('yes')) {
      console.log('[remove] 该操作会删除所有模拟成员及关联数据。确认请追加 --yes。');
      return;
    }
    const backupFile = backup(db);
    console.log(`[remove] 已备份到 ${backupFile}`);
    removeSeed(db);
    return;
  }

  const dryRun = flag('dry-run');
  const plan = buildSimulationPlan({ existingUsers: db.users || [] });
  console.log(`[seed] 计划：${plan.counts.fakeUsers} 位模拟成员（中国 ${plan.counts.chinese}，国际 ${plan.counts.international}），${plan.allHands.memberCount} 人全员群。`);
  if (dryRun) {
    console.log('[seed] dry-run 模式，不写入数据。');
    return;
  }
  const backupFile = backup(db);
  console.log(`[seed] 已备份到 ${backupFile}`);
  applySeed(db, { force: flag('force') });
}

main();
