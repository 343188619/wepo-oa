#!/usr/bin/env python3
"""WEPO OA Android 界面预览用本地 Mock 服务。

仅返回虚构演示数据，不连接、不读取、不转发任何真实 WEPO 数据。
用于配合 `-Pwepo.oaBase=http://10.0.2.2:8791 -Pwepo.gaBase=http://10.0.2.2:8791 -Pwepo.preview=true`
构建的预览包，在 Android 模拟器中生成 README 界面预览图。

启动：python3 server.py [端口，默认 8791]
登录：任意账号密码均可（例如 preview / preview123）。
"""
import base64
import hashlib
import json
import socket
import sys
import threading
import time
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8791
TZ = timezone(timedelta(hours=8))


def iso(dt):
    return dt.astimezone(TZ).isoformat(timespec="seconds")


def now():
    return datetime.now(TZ)


def build_demo():
    today = now().replace(second=0, microsecond=0)

    depts = [
        {"id": "d1", "name": "理事会", "parentId": None, "memberCount": 2, "leaderId": "u1", "leaderName": "顾清和"},
        {"id": "d2", "name": "秘书处", "parentId": "d1", "memberCount": 3, "leaderId": "u4", "leaderName": "许嘉木"},
        {"id": "d3", "name": "国际合作部", "parentId": "d1", "memberCount": 3, "leaderId": "u2", "leaderName": "沈星遥"},
        {"id": "d4", "name": "数字治理部", "parentId": "d1", "memberCount": 3, "leaderId": "u3", "leaderName": "周予安"},
        {"id": "d5", "name": "产品设计部", "parentId": "d1", "memberCount": 3, "leaderId": "u_me", "leaderName": "林知夏"},
        {"id": "d6", "name": "品牌传播部", "parentId": "d1", "memberCount": 2, "leaderId": "u5", "leaderName": "苏晚晴"},
        {"id": "d7", "name": "研究发展部", "parentId": "d1", "memberCount": 2, "leaderId": "u6", "leaderName": "陆景行"},
    ]

    def user(uid, name, title, role, dept, phone, email, online=True, verified=True):
        return {
            "id": uid,
            "name": name,
            "username": "preview_" + uid,
            "title": title,
            "role": role,
            "deptId": dept,
            "phone": phone,
            "email": email,
            "gender": "男",
            "employeeNo": "WEPO-P%03d" % (abs(hash(uid)) % 900 + 100),
            "joinDate": "2025-09-01",
            "status": "active",
            "verified": verified,
            "online": online,
            "accelEnabled": False,
            "storageQuota": 20 * 1024 ** 3,
            "storageUsed": 1024 ** 3,
        }

    me = user("u_me", "林知夏", "产品经理", "manager", "d5", "13800000001", "zhixia@preview.wepo.local")
    users = [
        me,
        user("u1", "顾清和", "秘书长", "admin", "d1", "13800000002", "qinghe@preview.wepo.local"),
        user("u2", "沈星遥", "项目主管", "manager", "d3", "13800000003", "xingyao@preview.wepo.local"),
        user("u3", "周予安", "平台工程师", "employee", "d4", "13800000004", "yuan@preview.wepo.local", online=False),
        user("u4", "许嘉木", "行政专员", "employee", "d2", "13800000005", "jiamu@preview.wepo.local"),
        user("u5", "苏晚晴", "视觉设计师", "manager", "d6", "13800000006", "wanqing@preview.wepo.local"),
        user("u6", "陆景行", "研究员", "employee", "d7", "13800000007", "jingxing@preview.wepo.local", online=False),
        {
            "id": "bot", "name": "维科 AI", "username": "wepo_ai", "title": "智能助手", "role": "bot",
            "deptId": "d1", "status": "active", "verified": True, "online": True, "accelEnabled": False,
        },
    ]

    convs = [
        {
            "id": "c_group", "type": "group", "name": "国际事务委员会工作群",
            "memberIds": ["u_me", "u1", "u2", "u3", "u4"], "memberCount": 12,
            "ownerId": "u1", "adminIds": ["u1", "u2"], "allHands": False,
            "announcement": "本周重点：全球青年交流计划申报材料请于周五前汇总。",
            "description": "国际项目的日常协作与进度同步",
        },
        {
            "id": "c_all", "type": "group", "name": "WEPO 全球全员群",
            "memberIds": ["u_me", "u1", "u2", "u3", "u4", "u5", "u6"], "memberCount": 126,
            "ownerId": "u1", "adminIds": ["u1"], "allHands": True,
            "announcement": "全员群：制度发布、活动通知与跨部门协作。",
        },
        {
            "id": "c_direct_u1", "type": "direct", "name": "顾清和",
            "memberIds": ["u_me", "u1"], "memberCount": 2,
        },
        {
            "id": "c_ai", "type": "direct", "name": "维科 AI", "ai": True, "peerId": "bot",
            "memberIds": ["u_me", "bot"], "memberCount": 2,
        },
        {
            "id": "c_direct_u2", "type": "direct", "name": "沈星遥",
            "memberIds": ["u_me", "u2"], "memberCount": 2,
        },
        {
            "id": "c_direct_u5", "type": "direct", "name": "苏晚晴",
            "memberIds": ["u_me", "u5"], "memberCount": 2,
        },
    ]

    def msg(mid, conv, sender, minutes_ago, content, mtype="text", meta=None, read_by=None):
        created = today - timedelta(minutes=minutes_ago)
        m = {
            "id": mid, "conversationId": conv, "senderId": sender,
            "senderName": next((u["name"] for u in users if u["id"] == sender), ""),
            "type": mtype, "content": content, "createdAt": iso(created),
            "readBy": read_by if read_by is not None else ["u_me"],
            "readCount": len(read_by or ["u_me"]), "recipientCount": 5, "isRead": True,
        }
        if meta:
            m["meta"] = meta
        return m

    msgs = [
        msg("m1", "c_group", "u2", 90, "大家早上好，全球青年交流计划的本周排期已经整理好了，稍后发到群里。"),
        msg("m2", "c_group", "u1", 82, "收到。请把预算审批单也一并同步，周四前完成内部会签。"),
        msg("m3", "c_group", "u3", 70, "技术侧的线上报名系统已经联调完成，支持多语言切换和材料上传。"),
        msg("m4", "c_group", "u_me", 58, "设计稿今天下午更新一版，重点优化移动端报名流程。"),
        msg("m5", "c_group", "u2", 18, "太好了！申报入口的文案我同步更新到共享文档，大家有空确认一下。"),
        msg("m6", "c_group", "u4", 8, "会议纪要已整理：周五 15:00 前提交最终名单。"),
        msg("m7", "c_all", "u1", 180, "各位同事，本周五下午三点召开季度全员会，请提前查看议程。"),
        msg("m8", "c_all", "u5", 120, "年度视觉规范 v2 已发布，欢迎在云盘品牌素材目录查看。"),
        msg("m9", "c_all", "u6", 75, "十二月研究简报已上传，本期聚焦全球青年协作趋势。"),
        msg("m10", "c_all", "u_me", 40, "产品设计部本周已完成新版工作台评审，下周进入开发。"),
        msg("m11", "c_all", "u2", 14, "国际交流项目第二批名单正在公示，感谢各位配合。"),
        msg("m12", "c_direct_u1", "u1", 50, "知夏，全球协作白皮书的初稿进度怎么样？"),
        msg("m13", "c_direct_u1", "u_me", 45, "初稿主体已完成，今天傍晚补充案例和图表后发您审阅。"),
        msg("m14", "c_direct_u1", "u1", 6, "好的，重点看一下第三章的数据口径。"),
        msg("m15", "c_ai", "bot", 10, "早上好，今天有 2 项待办、1 个待审批和 1 场会议，需要我帮你梳理吗？"),
        msg("m16", "c_direct_u2", "u2", 300, "下周的外事参访行程确认单已经发到邮箱。"),
        msg("m17", "c_direct_u2", "u_me", 280, "收到，我核对后今晚回复。"),
        msg("m18", "c_direct_u2", "u2", 22, "好的，参访名单还需要补一位青年代表。"),
        msg("m19", "c_direct_u5", "u5", 600, "新版品牌插画已经放到云盘，有空帮我看看配色。"),
        msg("m20", "c_direct_u5", "u_me", 560, "看过了，整体很清爽，主视觉可以再突出一点绿色。"),
    ]

    unread = {"c_group": 3, "c_all": 5, "c_direct_u1": 1, "c_ai": 1}

    approvals = [
        {
            "id": "ap1", "title": "2026 年第四季度国际交流项目预算申请", "type": "付款申请",
            "status": "pending", "applicantId": "u2", "applicantName": "沈星遥",
            "reason": "用于第四季度全球青年交流计划的场地、翻译及材料制作费用。",
            "amount": "86,500.00", "createdAt": iso(today - timedelta(hours=3)), "revision": 1,
            "currentStep": "部门负责人审批",
            "steps": [
                {"approverId": "u_me", "approverName": "林知夏", "status": "current"},
                {"approverId": "u1", "approverName": "顾清和", "status": "pending"},
            ],
        },
        {
            "id": "ap2", "title": "外事参访行程审批", "type": "出差申请",
            "status": "pending", "applicantId": "u_me", "applicantName": "林知夏",
            "reason": "赴合作机构交流访问，确认年度项目合作细节。",
            "amount": "12,800.00", "createdAt": iso(today - timedelta(days=1, hours=2)), "revision": 0,
            "currentStep": "秘书长审批",
            "steps": [
                {"approverId": "u1", "approverName": "顾清和", "status": "current"},
            ],
        },
        {
            "id": "ap3", "title": "办公设备采购申请", "type": "采购申请",
            "status": "approved", "applicantId": "u4", "applicantName": "许嘉木",
            "reason": "为设计团队采购两台高分辨率显示器。",
            "amount": "6,400.00", "createdAt": iso(today - timedelta(days=4)), "revision": 1,
            "currentStep": "已完成",
            "steps": [
                {"approverId": "u_me", "approverName": "林知夏", "status": "approved", "comment": "同意，按预算执行。", "time": iso(today - timedelta(days=3))},
                {"approverId": "u1", "approverName": "顾清和", "status": "approved", "comment": "同意。", "time": iso(today - timedelta(days=2))},
            ],
        },
    ]

    announcements = [
        {
            "id": "an1", "title": "关于 2027 年度全球青年交流计划申报的通知",
            "content": "各部门：2027 年度全球青年交流计划现已开放申报，请围绕年度重点方向组织材料，并于本周五 15:00 前完成内部会签。",
            "authorId": "u1", "scope": "全员", "category": "活动通知",
            "createdAt": iso(today - timedelta(hours=5)), "readBy": [], "shownBy": ["u_me"],
            "pinned": True, "showOnEntry": False, "showOnce": True,
        },
        {
            "id": "an2", "title": "十二月信息安全与账号使用提醒",
            "content": "请各位成员妥善保管账号凭据，开启设备锁，不在公共设备上保存登录状态；如发现异常登录请及时联系管理员。",
            "authorId": "u3", "scope": "全员", "category": "安全提醒",
            "createdAt": iso(today - timedelta(days=2)), "readBy": ["u_me"], "shownBy": ["u_me"],
            "pinned": False, "showOnEntry": False, "showOnce": True,
        },
        {
            "id": "an3", "title": "年度总结与表彰大会安排",
            "content": "协会年度总结与表彰大会定于下月上旬举行，请各部门提前准备年度成果展示材料。",
            "authorId": "u4", "scope": "全员", "category": "会议安排",
            "createdAt": iso(today - timedelta(days=5)), "readBy": [], "shownBy": ["u_me"],
            "pinned": False, "showOnEntry": False, "showOnce": True,
        },
    ]

    todos = [
        {"id": "t1", "title": "完善全球协作白皮书初稿", "due": iso(today + timedelta(hours=5)), "done": False, "priority": "high"},
        {"id": "t2", "title": "确认年度交流计划名单", "due": iso(today + timedelta(days=1, hours=3)), "done": False, "priority": "medium"},
        {"id": "t3", "title": "整理项目复盘要点", "done": True, "priority": "low"},
    ]

    events = [
        {"id": "e1", "title": "全球协作周筹备会", "start": iso(today + timedelta(hours=2)), "end": iso(today + timedelta(hours=3)), "location": "总部 A 座 3 层会议室", "attendees": ["u_me", "u1", "u2"], "ownerId": "u_me", "type": "会议"},
        {"id": "e2", "title": "产品设计评审", "start": iso(today + timedelta(days=1, hours=1)), "end": iso(today + timedelta(days=1, hours=2)), "location": "线上会议", "attendees": ["u_me", "u5"], "ownerId": "u_me", "type": "日程"},
    ]

    meetings = [
        {
            "id": "mt1", "title": "全球协作周·启动会", "roomCode": "WEPO-2036",
            "start": iso(today + timedelta(hours=1)), "duration": 45, "hostId": "u1",
            "status": "upcoming", "kind": "meeting", "visibility": "public", "hasPassword": False,
            "participants": ["u1", "u2", "u3", "u_me", "u5"],
        },
        {
            "id": "mt2", "title": "十二月项目复盘", "roomCode": "WEPO-5712",
            "start": iso(today - timedelta(days=1)), "duration": 30, "hostId": "u_me",
            "status": "ended", "kind": "meeting", "visibility": "public", "hasPassword": False,
            "participants": ["u_me", "u2", "u3"],
        },
        {
            "id": "mt3", "title": "设计系统同步会", "roomCode": "WEPO-6835",
            "start": iso(today + timedelta(days=1, hours=4)), "duration": 40, "hostId": "u_me",
            "status": "upcoming", "kind": "meeting", "visibility": "public", "hasPassword": False,
            "participants": ["u_me", "u5", "u3"],
        },
    ]

    drive = [
        {"id": "f1", "name": "国际交流项目", "type": "folder", "size": 0, "updatedAt": iso(today - timedelta(days=1)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f2", "name": "品牌视觉素材", "type": "folder", "size": 0, "updatedAt": iso(today - timedelta(days=2)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f3", "name": "2026 年度国际合作报告.pdf", "type": "file", "size": 4865392, "mime": "application/pdf", "updatedAt": iso(today - timedelta(hours=6)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f4", "name": "全球协作白皮书（初稿）.docx", "type": "file", "size": 1287654, "mime": "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "updatedAt": iso(today - timedelta(hours=9)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f5", "name": "季度预算明细.xlsx", "type": "file", "size": 524288, "mime": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "updatedAt": iso(today - timedelta(days=1)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f6", "name": "品牌视觉规范 v2.pdf", "type": "file", "size": 8601234, "mime": "application/pdf", "updatedAt": iso(today - timedelta(days=3)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
        {"id": "f7", "name": "项目排期与分工表.xlsx", "type": "file", "size": 286720, "mime": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "parentId": "f1", "updatedAt": iso(today - timedelta(hours=12)), "ownerId": "u_me", "visibility": "private", "savedToDrive": True},
    ]

    notifications = [
        {"id": "n1", "type": "approval", "title": "新的待审批事项", "body": "沈星遥提交了「2026 年第四季度国际交流项目预算申请」，等待你审批。", "createdAt": iso(today - timedelta(hours=3)), "read": False, "link": "/approvals/ap1"},
        {"id": "n2", "type": "announcement", "title": "新公告：全球青年交流计划申报", "body": "2027 年度全球青年交流计划现已开放申报，请及时查看。", "createdAt": iso(today - timedelta(hours=5)), "read": False, "link": "/announcements"},
        {"id": "n3", "type": "meeting", "title": "会议提醒", "body": "「全球协作周·启动会」将在 1 小时后开始。", "createdAt": iso(today - timedelta(minutes=20)), "read": False, "link": "/meetings"},
    ]

    attendance = [
        {"id": "att1", "date": today.strftime("%Y-%m-%d"), "clockIn": "08:52", "status": "正常", "location": "总部办公区", "method": "GPS 打卡"},
        {"id": "att2", "date": (today - timedelta(days=1)).strftime("%Y-%m-%d"), "clockIn": "09:01", "clockOut": "18:24", "status": "正常", "location": "总部办公区", "method": "GPS 打卡"},
    ]

    moments = [
        {
            "id": "mo1", "authorId": "u2", "content": "全球青年交流计划第一批伙伴已经抵达，接下来的三天会有工作坊与城市探索，期待大家的精彩碰撞。",
            "images": [], "visibility": "全员可见", "createdAt": iso(today - timedelta(hours=4)),
            "likes": ["u_me", "u1", "u5"], "comments": [
                {"id": "mc1", "userId": "u1", "content": "欢迎各位伙伴，期待成果分享！", "createdAt": iso(today - timedelta(hours=3))},
                {"id": "mc2", "userId": "u_me", "content": "设计团队已经准备好物料，随时支援。", "createdAt": iso(today - timedelta(hours=2))},
            ],
        },
        {
            "id": "mo2", "authorId": "u5", "content": "新版品牌视觉规范 v2 完成，主色更明快，组件库也做了统一更新。",
            "images": [], "visibility": "全员可见", "createdAt": iso(today - timedelta(days=1)),
            "likes": ["u_me", "u6"], "comments": [],
        },
    ]

    documents = [
        {
            "id": "doc1", "title": "关于加强全球青年协作网络建设的指导意见", "docNo": "WEPO〔2026〕18 号",
            "type": "发文", "secrecy": "内部", "status": "会签中", "authorId": "u2",
            "content": "为进一步提升全球青年协作效率，现就项目申报、资源配置与成果转化提出如下指导意见。",
            "createdAt": iso(today - timedelta(hours=8)),
            "steps": [
                {"name": "拟稿", "userId": "u2", "status": "done"},
                {"name": "核稿", "userId": "u_me", "status": "current"},
                {"name": "签发", "userId": "u1", "status": "waiting"},
            ],
            "attachments": [],
        },
        {
            "id": "doc2", "title": "2026 年度工作总结与 2027 年工作计划", "docNo": "WEPO〔2026〕12 号",
            "type": "签报", "secrecy": "内部", "status": "已签发", "authorId": "u4",
            "content": "现将 2026 年度重点工作完成情况及 2027 年工作安排报告如下。",
            "createdAt": iso(today - timedelta(days=6)),
            "steps": [
                {"name": "拟稿", "userId": "u4", "status": "done"},
                {"name": "签发", "userId": "u1", "status": "done"},
            ],
            "attachments": [],
        },
    ]

    friends = [u for u in users if u["id"] in ("u1", "u2", "u3", "u4", "u5", "u6")]
    friend_requests = [
        {"id": "fr1", "from": "u5", "to": "u_me", "message": "你好，我是品牌传播部的苏晚晴。", "status": "pending", "createdAt": iso(today - timedelta(hours=2))}
    ]

    return {
        "tenant": {"name": "维科生态协会 · 界面预览", "short": "WEPO", "sub": "GLOBAL YOUTH NETWORK", "slogan": "数字，重构协作引力"},
        "me": me,
        "users": users,
        "departments": depts,
        "conversations": convs,
        "messages": msgs,
        "unreadCounts": unread,
        "friends": friends,
        "friendRequests": friend_requests,
        "approvals": approvals,
        "announcements": announcements,
        "todos": todos,
        "events": events,
        "meetings": meetings,
        "drive": drive,
        "notifications": notifications,
        "attendance": attendance,
        "moments": moments,
        "documents": documents,
        "keys": {},
        "deviceKeys": {},
        "keyHistory": {},
        "blockedIds": [],
        "historyClearedAt": {},
        "messagesByConversation": {},
        "fullSync": True,
        "auditLogs": [],
    }


DEMO = build_demo()
TOKEN = "preview-demo-token"


class Handler(BaseHTTPRequestHandler):
    server_version = "WepoPreview/1.0"
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stdout.write("[preview] %s %s\n" % (self.command, self.path))
        sys.stdout.flush()

    def _json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def _ws(self):
        key = self.headers.get("Sec-WebSocket-Key", "")
        accept = base64.b64encode(hashlib.sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
        self.send_response(101, "Switching Protocols")
        self.send_header("Upgrade", "websocket")
        self.send_header("Connection", "Upgrade")
        self.send_header("Sec-WebSocket-Accept", accept)
        self.end_headers()
        sock = self.connection
        sock.settimeout(320)
        try:
            while True:
                hdr = self.rfile.read(2)
                if len(hdr) < 2:
                    break
                opcode = hdr[0] & 0x0F
                length = hdr[1] & 0x7F
                masked = hdr[1] & 0x80
                if length == 126:
                    length = int.from_bytes(self.rfile.read(2), "big")
                elif length == 127:
                    length = int.from_bytes(self.rfile.read(8), "big")
                mask = self.rfile.read(4) if masked else b""
                payload = self.rfile.read(length) if length else b""
                if masked:
                    payload = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
                if opcode == 0x8:
                    break
                if opcode == 0x9:
                    self.wfile.write(bytes([0x8A, len(payload)]) + payload)
                    self.wfile.flush()
        except (socket.timeout, ConnectionError, OSError):
            pass

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "*")
        self.send_header("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS")
        self.end_headers()

    def do_GET(self):
        path = urlparse(self.path).path
        if path == "/ws":
            return self._ws()
        if path == "/api/health":
            return self._json({"ok": True, "preview": True})
        if path == "/api/bootstrap":
            return self._json(DEMO)
        if path == "/api/app/update":
            return self._json({
                "code": 0, "success": True, "enabled": False, "eligible": False,
                "versionCode": 0, "versionName": "3.4.8", "latestVersion": "3.4.8",
                "force": False, "hasUpdate": False, "update": False,
                "url": "", "apkUrl": "", "notes": "",
            })
        if path == "/api/app/config":
            return self._json({
                "enabled": False, "version": 1, "updatedAt": iso(now()),
                "splash": None, "popups": [], "banners": [], "festival": None,
                "chatBackground": None, "floating": [], "entries": [],
                "flags": {}, "texts": {},
            })
        if path == "/api/notice":
            return self._json({"code": 0, "success": True, "data": {"active": False}})
        if path == "/api/e2e/directory":
            return self._json({"keys": {}, "deviceKeys": {}, "keyHistory": {}})
        if path == "/api/accel/state":
            return self._json({"code": 0, "success": True, "data": {"accel_enabled": False}})
        if path.startswith("/api/conversations/") and path.endswith("/messages"):
            cid = path.split("/")[3]
            items = [m for m in DEMO["messages"] if m["conversationId"] == cid]
            return self._json({"messages": items, "hasMore": False})
        if path == "/api/assistant/consent":
            return self._json({"accepted": True, "version": 2})
        if path == "/api/assistant/quick-prompts":
            return self._json({"prompts": []})
        return self._json({"code": 0, "success": True, "data": {}})

    def do_POST(self):
        path = urlparse(self.path).path
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(min(length, 2_000_000))
        if path == "/api/login":
            return self._json({"code": 0, "success": True, "token": TOKEN, "user": DEMO["me"]})
        if path in ("/api/login/sms", "/api/login/sms/send"):
            return self._json({"code": 0, "success": True, "token": TOKEN, "user": DEMO["me"], "expiresIn": 60})
        if path == "/api/logout":
            return self._json({"code": 0, "success": True})
        return self._json({"code": 0, "success": True, "data": {}})

    def do_PATCH(self):
        return self.do_POST()

    def do_PUT(self):
        return self.do_POST()

    def do_DELETE(self):
        return self.do_POST()


def main():
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    srv.daemon_threads = True
    print("WEPO preview mock server: http://127.0.0.1:%d (emulator: http://10.0.2.2:%d)" % (PORT, PORT), flush=True)
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
