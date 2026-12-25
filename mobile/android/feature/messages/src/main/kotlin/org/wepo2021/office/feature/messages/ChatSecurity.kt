package org.wepo2021.office.feature.messages

import androidx.compose.runtime.Composable
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.repo.ConversationSecurity
import org.wepo2021.office.core.repo.E2eStatus
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings

/** 群类型标识：全员群 / 部门群 / 普通群。 */
fun groupBadge(conversation: WeConversation?): String? {
    if (conversation == null || !conversation.isGroup) return null
    return when {
        conversation.allHands -> "全员群"
        !conversation.departmentId.isNullOrBlank() -> "部门群"
        else -> "普通群"
    }
}

/** 会话顶栏/资料页里的加密状态短标签（与 Web 端一致）。 */
@Composable
fun securityLabel(security: ConversationSecurity): String {
    val zh = LocalStrings.current === ZhStrings
    return when (security.status) {
        E2eStatus.Disabled -> if (zh) "端到端加密未开启" else "Encryption off"
        E2eStatus.DirectReady -> if (zh) "端到端加密" else "End-to-end encrypted"
        E2eStatus.DirectNoKey -> if (zh) "对方未注册密钥" else "Peer has no key"
        E2eStatus.GroupTransport -> if (zh) "传输加密" else "Transport encrypted"
        E2eStatus.GroupReady -> if (zh) "群密钥加密" else "Group key encrypted"
        E2eStatus.GroupNotReady -> if (zh) "群密钥未就绪" else "Group key pending"
    }
}

/** 会话信息里的加密状态说明段落。 */
@Composable
fun securityDetail(security: ConversationSecurity): String {
    val zh = LocalStrings.current === ZhStrings
    return when (security.status) {
        E2eStatus.Disabled ->
            if (zh) "端到端加密未开启（默认关闭），消息以普通方式传输。可在会话「更多」中按会话开启：单聊需双方都开启，群聊由群主或管理员开启。"
            else "End-to-end encryption is off by default. Messages are sent unencrypted; enable it per chat in More (both sides for direct chats, owner/admin for groups)."
        E2eStatus.DirectReady ->
            if (zh) "单聊已启用端到端加密：双方公钥在本机协商会话密钥，服务端只保存密文。" else "End-to-end encrypted: the session key is negotiated on this device; the server only stores ciphertext."
        E2eStatus.DirectNoKey ->
            if (zh) "对方尚未在当前设备注册加密公钥，消息暂时以普通方式传输。对方登录后自动升级为端到端加密。" else "The peer has not registered a key yet. Messages fall back to plain until they sign in."
        E2eStatus.GroupTransport ->
            if (zh) "全员群/部门群为保证实时性与审计能力，采用传输加密与服务端留存。" else "Organization groups use transport encryption and server retention."
        E2eStatus.GroupReady ->
            if (zh) "群聊已启用群密钥端到端加密：每位成员持有一份加密的群密钥信封。" else "Group key end-to-end encryption is on: every member holds an encrypted copy of the group key."
        E2eStatus.GroupNotReady ->
            if (zh) "群密钥尚未就绪：需要全部成员登录并注册公钥后，首次发送会自动创建群密钥。" else "Group key is not ready yet. It is created automatically on first send once every member has a key."
    }
}
