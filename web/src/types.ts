export interface Tenant {
  name: string;
  short: string;
  sub: string;
  slogan: string;
  domain: string;
  founded: string;
}

export interface User {
  id: string;
  name: string;
  username: string;
  title: string;
  deptId: string;
  role: 'admin' | 'exec' | 'manager' | 'employee' | 'bot';
  employeeNo: string;
  joinDate: string;
  email: string;
  phone: string;
  avatarTone: number;
  avatarUrl?: string;
  coverUrl?: string;
  gender?: '男' | '女' | '其他' | string;
  birthDate?: string;
  status: string;
  online: boolean;
  searchableByViewer?: boolean;
  storageQuota?: number;
  storageUsed?: number;
  settings?: Record<string, unknown>;
}

export interface Department {
  id: string;
  name: string;
  parentId: string | null;
  leaderId: string;
  memberCount: number;
}

export interface Conversation {
  id: string;
  type: 'direct' | 'group' | 'system';
  name: string;
  ownerId: string;
  memberIds: string[];
  memberCount: number;
  description?: string;
  announcement?: string;
  allHands?: boolean;
  departmentId?: string;
  adminIds?: string[];
  pinned: string[];
  muted: string[];
  createdAt: string;
  e2e?: {
    createdBy: string;
    envelopes: Record<string, { iv: string; data: string }>;
    createdAt?: string;
  } | null;
}

export interface MessageMeta {
  url?: string;
  name?: string;
  size?: number;
  ext?: string;
  duration?: number;
  title?: string;
  desc?: string;
  action?: string;
  [key: string]: unknown;
}

export interface Message {
  id: string;
  conversationId: string;
  senderId: string;
  type: 'text' | 'image' | 'video' | 'file' | 'voice' | 'link' | 'card' | 'system';
  content: string;
  meta: MessageMeta;
  createdAt: string;
  readBy: string[];
  readCount?: number;
  recipientCount?: number;
  isRead?: boolean;
  recalled: boolean;
  replyTo?: string | null;
  encrypted?: boolean;
  iv?: string | null;
  e2e?: 'direct' | 'group' | null;
  favoritedBy?: string[];
  favoriteAt?: Record<string, string>;
}

export interface Comment {
  id: string;
  userId: string;
  content: string;
  createdAt: string;
}

export interface Moment {
  id: string;
  authorId: string;
  content: string;
  images: string[];
  visibility: string;
  createdAt: string;
  likes: string[];
  comments: Comment[];
}

export interface ApprovalStep {
  name: string;
  approverId: string;
  status: 'pending' | 'current' | 'waiting' | 'approved' | 'rejected' | 'skipped';
  comment?: string;
  time?: string | null;
}

export interface Approval {
  id: string;
  title: string;
  type: string;
  applicantId: string;
  amount: number | null;
  reason: string;
  status: 'pending' | 'approved' | 'rejected' | 'withdrawn';
  revision?: number;
  steps: ApprovalStep[];
  createdAt: string;
  form?: Record<string, string>;
}

export interface DocumentStep {
  name: string;
  userId: string;
  status: 'done' | 'current' | 'waiting' | 'rejected';
  time?: string | null;
  comment?: string;
}

export interface DocumentItem {
  id: string;
  title: string;
  docNo: string;
  type: '发文' | '收文' | '签报' | string;
  secrecy: string;
  status: string;
  authorId: string;
  createdAt: string;
  content: string;
  steps: DocumentStep[];
  attachments: string[];
  signature?: string;
}

export interface Announcement {
  id: string;
  title: string;
  content: string;
  authorId: string;
  scope: string;
  category: string;
  pinned: boolean;
  showOnEntry?: boolean;
  showOnce?: boolean;
  createdAt: string;
  readBy: string[];
  shownBy?: string[];
}

export interface DriveItem {
  id: string;
  name: string;
  type: 'folder' | 'file';
  parentId: string | null;
  ownerId: string;
  createdAt: string;
  size: number;
  mime?: string;
  ext?: string;
  storedName?: string;
}

export interface EventItem {
  id: string;
  title: string;
  start: string;
  end: string;
  location: string;
  ownerId: string;
  attendees: string[];
  type: string;
}

export interface Todo {
  id: string;
  title: string;
  done: boolean;
  due: string;
  ownerId: string;
  priority: 'high' | 'medium' | 'low' | string;
  related: string;
}

export interface Meeting {
  id: string;
  title: string;
  start: string;
  duration: number;
  hostId: string;
  participants: string[];
  status: string;
  roomCode: string;
  hasPassword?: boolean;
  kind?: 'meeting' | 'call' | string;
  mode?: 'audio' | 'video' | string;
  visibility?: 'public' | 'private' | string;
  chat?: { id: string; userId: string; name: string; text: string; at: string }[];
  notes?: string;
}

export interface AttendanceRecord {
  id: string;
  userId: string;
  date: string;
  clockIn: string | null;
  clockOut: string | null;
  status: string;
  location: string;
  method: string;
}

export interface Notification {
  id: string;
  userId: string;
  type: string;
  title: string;
  body: string;
  read: boolean;
  createdAt: string;
  link: string;
}

export interface AuditLog {
  id: string;
  userId: string;
  action: string;
  target: string;
  ip: string;
  createdAt: string;
}

export interface FriendRequest {
  id: string;
  from: string;
  to: string;
  message: string;
  status: 'pending' | 'accepted' | 'rejected' | 'withdrawn' | string;
  direction: 'incoming' | 'outgoing';
  fromUser: User;
  toUser: User;
  createdAt: string;
  updatedAt?: string;
}

export interface FriendSearchUser extends User {
  isFriend?: boolean;
  requestStatus?: 'pending' | null;
}

export interface Bootstrap {
  tenant: Tenant;
  me: User;
  users: User[];
  departments: Department[];
  conversations: Conversation[];
  messages: Message[];
  messagePageSize?: number;
  unreadCounts?: Record<string, number>;
  moments: Moment[];
  approvals: Approval[];
  documents: DocumentItem[];
  announcements: Announcement[];
  drive: DriveItem[];
  events: EventItem[];
  todos: Todo[];
  meetings: Meeting[];
  attendance: AttendanceRecord[];
  notifications: Notification[];
  auditLogs: AuditLog[];
  publicKeys?: Record<string, JsonWebKey>;
  friends?: User[];
  friendRequests?: FriendRequest[];
}

export interface SearchResult {
  contacts: User[];
  messages: Message[];
  documents: DocumentItem[];
  announcements: Announcement[];
  files: DriveItem[];
  approvals: Approval[];
}
