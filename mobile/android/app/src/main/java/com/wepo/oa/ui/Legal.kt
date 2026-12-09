package com.wepo.oa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wepo.oa.R
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2

private val BrandDeep = Color(0xFF096870)

object LegalDocs {
    const val VERSION = 1
    const val UPDATED = "2026年12月6日"

    val userAgreement = """
维科办公用户协议

更新日期：2026年12月6日
生效日期：2026年12月6日

一、协议主体与适用范围
1.1 维科办公（以下简称“本应用”）由维科生态协会（WEPO，以下简称“协会”）面向协会成员、合作伙伴及经授权人员提供，是协会内部协同办公平台。
1.2 本协议是你与协会之间关于使用本应用所订立的协议。你点击“同意并继续”，即表示你已完整阅读、理解并同意本协议全部内容。
1.3 本应用仅限协会授权的内部人员使用，账号由协会管理员统一开通、变更或注销，不对外开放注册。

二、账号与身份
2.1 你应使用协会分配的账号（手机号或工号）登录，并妥善保管密码与短信验证码。
2.2 账号仅限本人使用，不得出借、转让或与他人共享。因你保管不善造成的损失由你自行承担。
2.3 如发现账号异常，请立即修改密码并联系协会信息管理员。

三、服务内容
3.1 本应用提供消息与音视频通话、通讯录、工作台、云盘、日程、考勤、审批、公文、公告、会议、人事等内部办公功能。
3.2 协会可根据业务需要调整、暂停或终止部分功能，并通过应用内公告等方式告知。

四、使用规范
4.1 你应遵守中华人民共和国法律法规及协会内部管理制度，不得利用本应用制作、复制、发布、传播违法或侵权信息。
4.2 不得从事危害网络安全、干扰系统正常运行、未经授权访问他人数据等行为。
4.3 不得对本应用进行反向工程、恶意攻击、批量爬取数据，或将其用于任何商业目的。

五、内容与知识产权
5.1 本应用的软件、界面设计、商标、标识（含 WEPO 名称与徽标）及相关文档的知识产权归协会或相应权利人所有。
5.2 你在使用过程中产生的业务数据归协会所有，协会依法依规进行管理与保护。

六、服务中断与免责
6.1 因网络故障、设备故障、系统维护、不可抗力或第三方服务异常导致的服务中断，协会将尽力恢复，并在法律允许范围内不承担由此产生的间接损失。
6.2 你应自行备份重要资料；对因你违反本协议或操作不当造成的损失，协会不承担责任。

七、协议变更与终止
7.1 协会可根据法律法规或业务需要修订本协议，修订后将在应用内提示。你继续使用即视为接受修订内容。
7.2 你离职、被取消授权或违反本协议时，协会可暂停或终止你的账号使用权限。

八、法律适用与争议解决
8.1 本协议适用中华人民共和国法律。
8.2 因本协议产生的争议，双方应友好协商；协商不成的，提交协会所在地有管辖权的人民法院解决。

九、联系我们
邮箱：contact@wepo2021.org
电话：+86 023-8616-1804
地址：重庆市两江新区兴盛大道33号内
""".trimIndent()

    val privacyPolicy = """
维科办公隐私政策

更新日期：2026年12月6日

维科生态协会（WEPO）深知个人信息对你的重要性。本政策说明我们在你使用维科办公时如何收集、使用、存储、共享和保护你的个人信息，以及你享有的权利。

一、我们收集的信息
1. 账号与身份信息：手机号、姓名、工号、部门、职务、头像、登录凭证。用于账号开通、身份识别与权限控制。
2. 通讯与办公数据：消息、文件、日程、考勤记录、审批与公文内容、公告已读状态等。用于实现协同办公功能。
3. 设备与日志信息：设备型号、操作系统版本、应用版本、网络状态、登录时间与操作日志。用于保障连接稳定、故障排查与安全审计。
4. 你主动提供的信息：通过相机拍摄或从相册选择的图片与视频、通过麦克风录制的语音、选择上传的文件、考勤定位信息。

二、权限使用说明
- 相机：用于扫码、拍摄并上传照片或视频、音视频通话。
- 麦克风：用于发送语音消息、音视频通话与会议。
- 相册与文件：用于选择并上传头像、图片、视频与办公文件。
- 位置：仅在你使用考勤打卡等需要定位的功能时获取，用于确认打卡地点。
- 通知：用于推送新消息、DING 提醒、审批与公告通知。
- 网络与存储：用于与服务器通信、缓存必要数据，以及保存你主动下载的文件。
上述权限均在你实际使用对应功能时申请。你可以拒绝授权，但相应功能可能无法使用。

三、我们如何使用信息
用于提供与维护办公服务、身份认证与权限校验、消息同步与提醒、安全审计与风险防控、故障排查与产品优化，以及履行法律法规规定的义务。我们不会将你的个人信息用于与本应用无关的商业营销。

四、存储与保护
4.1 你的个人信息存储于中华人民共和国境内的服务器。
4.2 我们采用传输加密（HTTPS/WSS）、访问控制、权限最小化、日志审计等措施保护你的信息。
4.3 我们仅在实现本政策所述目的所必需的期限内保留你的信息，法律法规另有规定的除外。

五、共享、转让与公开披露
5.1 我们不会向第三方出售你的个人信息。
5.2 为实现短信验证码、云存储、消息推送等功能，我们可能接入受协议约束的服务提供商（如短信服务商 cn.apihz.cn、云服务器与对象存储服务商），并要求其仅在必要范围内处理信息。
5.3 除法律法规要求、司法机关或行政机关依法要求，或为保护协会与你重大合法权益所必需外，我们不会对外提供你的个人信息。

六、你的权利
你可以通过“我的-个人设置”或联系管理员查询、更正你的资料；可以申请删除特定信息、撤回授权、注销账号或退出本应用。我们将在核实身份后依法处理。撤回同意不影响撤回前基于同意已进行的处理。

七、未成年人保护
本应用为内部办公应用，不面向未成年人。若你未满14周岁，请在监护人同意和指导下使用，详见《儿童个人信息保护政策》。

八、政策更新
本政策更新后将在应用内提示；涉及处理目的、方式或信息种类的重大变更，我们会再次征得你的同意。

九、联系我们
邮箱：contact@wepo2021.org
电话：+86 023-8616-1804
地址：重庆市两江新区兴盛大道33号内
""".trimIndent()

    val childrenPolicy = """
维科办公儿童个人信息保护政策

更新日期：2026年12月6日

维科办公是维科生态协会面向成员提供的内部办公平台，并非面向儿童的产品或服务。我们高度重视儿童个人信息保护，依据《中华人民共和国个人信息保护法》《儿童个人信息网络保护规定》等法律法规制定本政策。

一、适用范围
本政策所称儿童，指不满十四周岁的未成年人。若你为未满十四周岁的未成年人，应由监护人阅读并同意本政策后，在监护人的指导下使用本应用。

二、收集与使用
1. 我们不会主动收集儿童个人信息，也不会将本应用用于儿童营销或商业推广。
2. 如因协会内部事务确需未成年人使用，我们仅在监护人同意的前提下，收集实现该事务所必需的最小范围信息（如姓名、所属单位或学校、联系方式），并仅用于该特定目的。
3. 如你发现我们在未获监护人同意的情况下收集了儿童个人信息，请立即联系我们，我们将在核实后及时删除。

三、存储与保护
1. 儿童个人信息存储于中华人民共和国境内。
2. 我们采取加密传输、访问控制、权限最小化等措施，并限制仅授权人员访问。
3. 我们仅在实现处理目的所必需的期限内保留儿童个人信息，超出期限后予以删除或匿名化处理。

四、监护人的权利
监护人可以通过本政策所列联系方式，查询、更正、删除儿童个人信息，或撤回同意、注销账号。我们将在核实监护人身份后及时处理。

五、共享与披露
除法律法规规定或监护人明确同意外，我们不会向第三方共享、转让或公开披露儿童个人信息。

六、政策更新
本政策更新后将在应用内提示；涉及处理目的、方式或信息种类的重大变更，我们将再次征得监护人同意。

七、联系我们
邮箱：contact@wepo2021.org
电话：+86 023-8616-1804
地址：重庆市两江新区兴盛大道33号内
""".trimIndent()

    val docs = listOf(
        "用户协议" to userAgreement,
        "隐私政策" to privacyPolicy,
        "儿童政策" to childrenPolicy
    )

    val localizedDocs: List<Pair<String, String>>
        @Composable get() = docs.map { (title, body) ->
            t(title) to if (I18n.isEnglish) t(body) else body
        }
}

/** 首次进入时的法律条款同意门禁：同意前不渲染任何业务界面。 */
@Composable
fun LegalConsentScreen(onAccept: () -> Unit, onDecline: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var agreed by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text("维科办公", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Ink, letterSpacing = 0.5.sp)
                Text("维科生态协会 · WEPO", fontSize = 9.sp, color = Muted, letterSpacing = 1.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("INTERNAL", fontSize = 9.sp, color = Faint, letterSpacing = 1.5.sp)
        }

        Spacer(Modifier.height(22.dp))
        Text(
            "欢迎使用维科办公",
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            color = Ink,
            letterSpacing = (-0.5).sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "开始前，请阅读并同意以下条款。我们仅在实现办公功能所必需的范围内处理你的信息。",
            fontSize = 12.sp,
            color = Muted,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(16.dp))
        LegalTabs(tab) { tab = it }
        Spacer(Modifier.height(12.dp))
        LegalBody(LegalDocs.localizedDocs[tab].second, Modifier.weight(1f))

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickableNoRipple { agreed = !agreed }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (agreed) BrandDeep else Color.Transparent)
                    .border(1.dp, if (agreed) BrandDeep else Line, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (agreed) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "我已阅读并同意《用户协议》《隐私政策》《儿童个人信息保护政策》",
                fontSize = 11.sp,
                color = Ink,
                lineHeight = 17.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("同意并继续", enabled = agreed, onClick = onAccept)
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .pressClickableNoRipple { onDecline() },
            contentAlignment = Alignment.Center
        ) {
            Text("不同意并退出", fontSize = 12.sp, color = Muted)
        }
    }
}

/** 同意后再次查看法律条款（登录页、我的页面入口）。 */
@Composable
fun LegalReaderDialog(initialTab: Int = 0, onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Paper)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("法律条款", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.weight(1f))
                Text(
                    "关闭",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Muted,
                    modifier = Modifier
                        .pressClickableNoRipple { onDismiss() }
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            LegalTabs(tab) { tab = it }
            Spacer(Modifier.height(12.dp))
            LegalBody(LegalDocs.localizedDocs[tab].second, Modifier.weight(1f))
            Spacer(Modifier.height(10.dp))
            Text(
                "更新日期：${LegalDocs.UPDATED} · 版本 v${LegalDocs.VERSION}",
                fontSize = 10.sp,
                color = Faint
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun LegalTabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Paper2)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        LegalDocs.localizedDocs.forEachIndexed { index, doc ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) Panel else Color.Transparent)
                    .pressClickableNoRipple { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    doc.first,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Black else FontWeight.Medium,
                    color = if (active) Ink else Muted
                )
            }
        }
    }
}

@Composable
private fun LegalBody(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(text, fontSize = 12.sp, lineHeight = 20.sp, color = Ink)
            Spacer(Modifier.height(10.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Line))
            Spacer(Modifier.height(10.dp))
            Text(
                "维科生态协会（WEPO）· 维科办公",
                fontSize = 10.sp,
                color = Faint,
                letterSpacing = 0.5.sp
            )
        }
    }
}
