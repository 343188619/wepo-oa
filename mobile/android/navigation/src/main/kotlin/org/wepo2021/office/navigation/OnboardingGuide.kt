package org.wepo2021.office.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeOfficialLogo
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme

private data class GuidePoint(val title: String, val detail: String)

private data class GuidePage(
    val icon: ImageVector,
    val tag: String,
    val title: String,
    val lead: String,
    val points: List<GuidePoint>,
    val tips: List<String> = emptyList(),
)

private fun guidePages(userName: String): List<GuidePage> = listOf(
    GuidePage(
        icon = WeIcons.Shield,
        tag = "第 1 步 · 全功能总览",
        title = "欢迎使用维科办公",
        lead = "${userName.ifBlank { "同事" }}，欢迎加入维科生态协会的内部加密办公系统。接下来我们会逐页、手把手带你认识每一个入口和操作，读完后点击最后一页的「我已了解，开始使用」即可进入应用。",
        points = listOf(
            GuidePoint(
                "底部五个标签",
                "「消息」收发单聊/群聊，顶部还有审批、公文、待办、公告快捷入口；「通讯录」查找同事、发起聊天/通话或添加好友；「工作台」进入审批、考勤、公告、日程、云盘、会议、朋友圈、公文等办公应用；「加速」开启全球加速专线；「我的」管理资料、安全加密、权限复查与退出登录。",
            ),
            GuidePoint(
                "红色角标 = 待处理数量",
                "标签、快捷芯片和会话上的红色数字是未读消息、待办或待审批数量，点开对应入口即可处理。",
            ),
            GuidePoint(
                "版画风格与自适应布局",
                "应用采用深绿画布 + 暖米纸 + 沙金的版画视觉：页面上滑时标题区自动收起，回滑展开；平板与横屏会自动切换为侧栏或顶部标签布局，内容按宽度增列，不再拉伸变形。",
            ),
            GuidePoint(
                "向导不可跳过",
                "本向导共 ${guidePagesCount()} 页，覆盖消息、聊天、DING、音视频通话、审批、工作台、液态玻璃悬浮通知、权限与保活等全部功能，请逐页点击「下一步」完成。",
            ),
        ),
        tips = listOf(
            "底部标签栏只在一级页面显示；进入聊天、审批详情等二级页面时会自动隐藏，返回后恢复。",
        ),
    ),
    GuidePage(
        icon = WeIcons.Chat,
        tag = "第 2 步 · 消息与会话",
        title = "消息：一眼找到要紧事",
        lead = "打开底部「消息」标签，所有会话与办公提醒都从这里进入。",
        points = listOf(
            GuidePoint(
                "顶部四个快捷芯片",
                "「审批 / 公文 / 待办 / 公告」带红色角标提示待处理数量，点一下直接跳到对应列表，不必层层翻找。",
            ),
            GuidePoint(
                "筛选与搜索",
                "列表上方可切换「全部 / 未读 / 群聊」；点击放大镜输入关键词即可搜索会话与消息。",
            ),
            GuidePoint(
                "长按会话管理",
                "长按任意会话可将其「置顶 / 免打扰 / 删除并退出（群聊）」：常用同事固定在顶部，太吵的群设为免打扰。",
            ),
            GuidePoint(
                "未读与免打扰",
                "会话右侧显示未读红点数字；免打扰会话不响铃、不弹横幅，但仍会累计未读（被别人 @ 时依然会提醒）。",
            ),
            GuidePoint(
                "进入与返回",
                "点击会话进入聊天；返回会话列表时会保持原来的滚动位置，不会跳回顶部。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Send,
        tag = "第 3 步 · 聊天操作",
        title = "聊天：长文、语音、引用与内置网页",
        lead = "进入任意单聊或群聊，输入区与长按菜单覆盖了日常沟通的全部操作。",
        points = listOf(
            GuidePoint(
                "发送文字与全屏长文输入",
                "点击底部输入框直接打字；输入内容超过 3 行时会自动进入全屏输入模式，长文编辑更从容，写完点发送即可发出。",
            ),
            GuidePoint(
                "语音消息",
                "使用 48kHz 高品质录音，点击语音气泡即可播放，声音清晰不易听漏。",
            ),
            GuidePoint(
                "长按消息菜单",
                "长按任意一条消息可「引用回复」、复制、撤回（自己的消息）或删除等；对图片、视频、链接卡片与文件长按同样会弹出操作菜单（保存、转发、打开等）。",
            ),
            GuidePoint(
                "引用回复精准跳转",
                "引用内容会显示在被回复消息下方；点击引用卡片会精准跳到原消息并以呼吸高亮提示，不用翻半天上下文。",
            ),
            GuidePoint(
                "内置网页与阅读位置",
                "点击聊天中的链接卡片会在应用内打开网页，并自动显示真实网页标题；返回聊天时仍停留在进入网页前的阅读位置，不会跳回最底部。",
            ),
            GuidePoint(
                "发起通话与 DING",
                "在单聊会话中可通过通话入口发起语音/视频通话（第 5 步详解），也可以发送 DING 强提醒（第 4 步详解）或分享图片、视频、文件。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Ding,
        tag = "第 4 步 · DING 强提醒",
        title = "DING：重要的事一定看得见",
        lead = "DING 用于必须立刻响应的紧急事务：发出后会以最高优先级提醒对方，直到对方查看。",
        points = listOf(
            GuidePoint(
                "酒红鎏金 DING 卡片",
                "在聊天中发送 DING 后，发送方与接收方的聊天里都会显示「酒红鎏金 · DING 强提醒 / 紧急」卡片，内容与发送人一目了然。",
            ),
            GuidePoint(
                "前台全屏提醒 + 语音播报",
                "对方正在使用应用时会弹出全屏酒红鎏金提醒卡片，同时把闹钟音量拉到最大，语音播报两遍：「维科生态协会 · 部门 · 职务 · 姓名 发来了一条Ding消息，请及时打开内部加密办公系统查看」。",
            ),
            GuidePoint(
                "后台居中大尺寸悬浮卡片",
                "对方在桌面或其他应用时，屏幕中央弹出居中大尺寸酒红鎏金悬浮卡片，可点「立即查看」或「稍后处理」，并伴随强振动提醒。",
            ),
            GuidePoint(
                "锁屏与兜底提醒",
                "对方锁屏或不允许悬浮窗时，由高优先级 DING 通知 + 全屏提醒页兜底弹出，确保不会漏掉。",
            ),
            GuidePoint(
                "查看与收起",
                "点「立即查看」直接进入对应会话；悬浮提醒到期自动收起，语音播报固定朗读两遍后停止。",
            ),
        ),
        tips = listOf(
            "请保持「通知」「DING 全屏强提醒」「悬浮通知」「后台弹出界面」全部开启，任何一项关闭都会影响锁屏或后台的弹出效果。",
        ),
    ),
    GuidePage(
        icon = WeIcons.Video,
        tag = "第 5 步 · 音视频通话",
        title = "音视频通话：不错过、点接听就能通",
        lead = "单聊里可以直接拨打语音或视频电话，无论对方在前台、后台还是锁屏都能接到提醒。",
        points = listOf(
            GuidePoint(
                "发起通话",
                "进入与同事的单聊，点击通话入口选择语音或视频通话；呼叫中会循环播放自研回铃音，接通与挂断各有独立提示音。",
            ),
            GuidePoint(
                "来电提醒的三种形态",
                "前台：直接弹出全屏来电界面（大头像呼吸光圈 + 「拒绝 / 接听」）；后台：弹出顶部/居中来电接听卡片并响铃振动；锁屏：由系统全屏来电提醒拉起。",
            ),
            GuidePoint(
                "点击接听立即接通",
                "在后台悬浮来电卡片上点「接听」，应用会立即回到前台并进入通话界面开始通话。若系统限制了后台弹出界面，请在第 9 步的权限页开启「后台弹出界面」。",
            ),
            GuidePoint(
                "90 秒无人接听 → 未接来电卡片",
                "主叫等待 90 秒无人接听会自动结束，并在对方会话中发出「未接来电卡片」提醒回电；对方不在线时也会立即提示并生成未接来电卡片。",
            ),
            GuidePoint(
                "未接通前对方挂断同步结束",
                "还没接通时对方挂断或拒接，我方界面会立即同步结束并播放挂断提示音，不会继续等待；来电 35 秒无人接听会自动拒接并同步给主叫。",
            ),
            GuidePoint(
                "通话中的控制",
                "通话界面可静音、开关摄像头、切换免提/听筒、开始/停止录音、挂断；录音结束时自动保存到云盘。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Check,
        tag = "第 6 步 · 审批",
        title = "审批：提交、处理与固定底栏",
        lead = "从工作台或消息页顶部的「审批」进入审批中心；新版本把操作栏固定在屏幕底部，按钮始终看得见、点得到。",
        points = listOf(
            GuidePoint(
                "三个分类",
                "审批列表分为「待我审批 / 我发起 / 全部」；待处理数量显示在页头与入口角标上。",
            ),
            GuidePoint(
                "发起审批",
                "点击右上角「＋」，填写标题、类型（请假 / 报销 / 出差 / 采购 / 用印）、事由与金额（可选），选择审批人后提交。",
            ),
            GuidePoint(
                "处理审批（底部固定操作栏）",
                "点开待处理的审批，页面底部固定操作栏包含审批意见输入框与「驳回 / 通过」按钮：填写意见（可选）后点击即可处理。操作栏会自动避开底部手势导航条，不再被屏幕底边遮挡。",
            ),
            GuidePoint(
                "审批流程状态",
                "每个节点显示处理进度，正在处理的节点以深绿圆点标记为「处理中」；已处理节点显示已通过 / 已驳回与审批意见。",
            ),
            GuidePoint(
                "撤回与重新提交",
                "自己发起的待审批可在底部点「撤回审批」；被驳回后会出现「重新提交」按钮，可修改后再次提交。",
            ),
            GuidePoint(
                "管理员终审",
                "平台管理员 / 高管可对任意待处理审批执行终审（页面显示「管理员终审」标识），节点轮到本人时也会自动显示处理按钮。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Grid,
        tag = "第 7 步 · 工作台",
        title = "工作台：今天的办公都在这里",
        lead = "「工作台」按「今天要处理什么」聚合待办与日程，下方应用宫格覆盖全部办公模块。",
        points = listOf(
            GuidePoint(
                "今日卡片",
                "顶部显示待审批、待办与未读公告数量；今日常程与公告直接展示，点一下即可查看全部。",
            ),
            GuidePoint(
                "应用宫格",
                "审批、考勤、公告、日程、云盘、会议、朋友圈、公文；平台管理员还会看到「管理后台」，相关角色可见「人事中心」。",
            ),
            GuidePoint(
                "考勤打卡",
                "基于定位完成上下班打卡，需要保持定位权限开启；首次打卡会申请定位并记录打卡位置。",
            ),
            GuidePoint(
                "云盘与文件",
                "上传、预览、下载文件；通话录音、聊天文件可直接转存或分享到云盘，也可把云盘文件发送到会话。",
            ),
            GuidePoint(
                "会议、日程与公告",
                "查看会议、加入会议与日程安排；重要事项会通过通知与悬浮横幅提醒，公告可在线查看并标记已读。",
            ),
            GuidePoint(
                "从其他应用分享进来",
                "在相册、文件管理等任意应用点「分享」→ 选择「维科办公」，可以把图片、视频、文件或文字直接发到指定会话、好友或群聊。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Bell,
        tag = "第 8 步 · 新功能",
        title = "液态玻璃悬浮横幅与后台提醒",
        lead = "当你在使用其他应用或停留在桌面时，新消息会以全新的「液态玻璃」悬浮横幅在屏幕顶部居中弹出。",
        points = listOf(
            GuidePoint(
                "液态玻璃外观",
                "半透明暖米白玻璃渐变 + 圆角 22dp + 白色高光描边，左侧为维科生态协会官方 Logo，品牌行标明「维科办公 · WEPO」，一眼识别消息来自维科办公；宽度为屏幕的 2/3（手机/平板/横屏都清晰醒目），居中显示，不再随平板/横屏通栏拉伸。",
            ),
            GuidePoint(
                "不遮挡、不妨碍后方内容",
                "横幅不做背景模糊，后方内容保持清晰、可正常阅读和操作；横幅只覆盖自身区域，区域外的触摸直接穿透到后面的应用；回到维科办公时横幅自动收起，不会盖在自己的页面上。",
            ),
            GuidePoint(
                "操作方式",
                "点横幅直接跳转到对应会话或通知；点右侧「×」立即关闭；同时到达多条只保留最新一条，约 8 秒后自动消失。",
            ),
            GuidePoint(
                "提示音与振动",
                "悬浮横幅展示时会同步播放提示音并振动；免打扰会话不提醒（被别人 @ 时除外）。",
            ),
            GuidePoint(
                "后台大尺寸悬浮卡片",
                "后台收到 DING 或音视频来电时，会分别弹出居中的酒红鎏金紧急卡片 / 加密通话接听卡片，可直接接听、拒绝或立即查看。",
            ),
        ),
    ),
    GuidePage(
        icon = WeIcons.Lock,
        tag = "第 9 步 · 权限与保活",
        title = "权限与保活：第一次进入必读",
        lead = "维科办公是内部加密 OA，依靠后台常驻连接实时接收消息、DING 与全球加速隧道。进入应用前会先经过强制权限门禁，缺任何一项都会停留在授权页，全部开启后自动进入。",
        points = listOf(
            GuidePoint(
                "强制权限清单",
                "通知、DING 全屏强提醒、悬浮通知、后台弹出界面（小米/OPPO/vivo 等机型）、电池优化白名单、精确闹钟守护、自启动 / 后台运行（部分机型）、安装应用权限，以及定位、相机、麦克风、照片与文件权限。",
            ),
            GuidePoint(
                "「后台弹出界面」的作用",
                "专门用于在后台弹出 DING 提醒与音视频来电接听界面；未开启时，在后台来电卡片上点「接听」可能无法把通话界面带到前台。",
            ),
            GuidePoint(
                "授权与自动复查",
                "在权限页逐项点「去授权」并允许；返回应用后自动重新检测，全部开启即可进入；每次回到前台也会复查，权限被系统关闭时会重新拦截提醒。",
            ),
            GuidePoint(
                "多任务锁定（强烈建议）",
                "打开系统最近任务列表，下拉或长按「维科办公」卡片选择锁定/加锁，并在系统设置中允许自启动；这样一键清理后台也不会断开消息、DING 与全球加速。",
            ),
            GuidePoint(
                "权限随时可复查",
                "进入「我的 → 后台与提醒」可重新开启电池优化、通知与 DING 全屏提醒；「我的 → 安全与加密」可查看端到端加密开关、本机密钥指纹与密钥自动备份。",
            ),
        ),
        tips = listOf(
            "小米 / HyperOS、OPPO / 一加 / realme、vivo / iQOO 等机型请在系统设置中允许「后台弹出界面」与「自启动」，并按引导逐项开启。",
        ),
    ),
    GuidePage(
        icon = WeIcons.Globe,
        tag = "第 10 步 · 完成",
        title = "安全加密、全球加速与开始使用",
        lead = "${userName.ifBlank { "同事" }}，到这里你已经了解维科办公的全部主要功能。再记住下面几点，就可以开始高效办公了。",
        points = listOf(
            GuidePoint(
                "端到端加密",
                "消息默认开启端到端加密（可在「我的 → 安全与加密」查看本机密钥指纹，或关闭后发送普通消息；已加密的旧消息仍会自动解密展示）。",
            ),
            GuidePoint(
                "全球加速与桌面入口",
                "底部「加速」标签可一键开启全球加速专线；在桌面添加「维科办公」智能卡片、桌面小卡片或控制中心磁贴，也能一键加速并查看待办、审批、未读与实时流量图表。",
            ),
            GuidePoint(
                "版本更新",
                "检测到新版本会弹出更新提示；标记为强制更新时必须完成更新才能继续使用。权限页中的「安装应用权限」用于下载完成后直接拉起安装。",
            ),
            GuidePoint(
                "个人设置",
                "「我的」里可以修改资料、切换主题与语言、开启减少动态效果、管理登录设备、修改密码、维护黑名单、清空本地聊天记录与清除缓存等。",
            ),
            GuidePoint(
                "紧急事务用 DING，立刻沟通用通话",
                "需要马上被看到请发 DING；需要直接沟通请发起语音/视频通话；审批、考勤、日程、云盘、会议都在工作台。",
            ),
            GuidePoint(
                "开始使用",
                "点击下方「我已了解，开始使用」，向导不会再次出现；之后可随时在「我的」中探索各项设置。",
            ),
        ),
        tips = listOf(
            "本向导仅首次进入时展示一次，且不可跳过；完成后会将状态保存在本机。",
        ),
    ),
)

private fun guidePagesCount(): Int = 10

/**
 * 首次进入使用向导：全屏、逐页、手把手介绍各类功能与操作（重点覆盖 DING、音视频通话、审批底栏、
 * 液态玻璃悬浮通知、后台弹出界面权限等新功能）。不可跳过：无关闭/跳过按钮，返回键被拦截，
 * 只有读完最后一页并点击「我已了解，开始使用」才会回调 [onFinish]。
 */
@Composable
fun OnboardingGuide(userName: String, onFinish: () -> Unit) {
    val colors = WeTheme.colors
    val pages = remember(userName) { guidePages(userName) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val safeIndex = index.coerceIn(0, pages.lastIndex)
    val page = pages[safeIndex]
    val isLast = safeIndex == pages.lastIndex
    val scroll = rememberScrollState()
    LaunchedEffect(safeIndex) { runCatching { scroll.scrollTo(0) } }
    // 不可跳过：拦截系统返回键
    BackHandler(enabled = true) { }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // —— 顶部品牌行 + 步骤计数 ——
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeOfficialLogo(size = 34.dp)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = "维科办公 · 首次使用向导",
                        style = WeTheme.type.headline.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.headerInk,
                    )
                    WeText(
                        text = "手把手带你熟悉全部功能 · 不可跳过",
                        style = WeTheme.type.caption2.copy(letterSpacing = 0.5.sp),
                        color = colors.headerInk.copy(alpha = 0.62f),
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.sand)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    WeText(
                        text = "${safeIndex + 1} / ${pages.size}",
                        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // —— 分段进度条 ——
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                pages.indices.forEach { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (i <= safeIndex) colors.sand else colors.headerInk.copy(alpha = 0.16f),
                            ),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            // —— 纸面内容卡片（每页独立滚动） ——
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.page)
                    .border(1.dp, colors.sand.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .verticalScroll(scroll)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(colors.header, colors.canvas))),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(page.icon, contentDescription = null, size = 22.dp, tint = colors.sand)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.accentSoft)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        WeText(
                            text = page.tag,
                            style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
                            color = colors.accent,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                WeText(
                    text = page.title,
                    style = WeTheme.type.title1.copy(fontSize = 22.sp, lineHeight = 29.sp),
                    color = colors.ink,
                )
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = page.lead,
                    style = WeTheme.type.subhead,
                    color = colors.ink2,
                )
                Spacer(Modifier.height(14.dp))
                WeText(
                    text = "手把手操作",
                    style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp),
                    color = colors.ink3,
                )
                Spacer(Modifier.height(8.dp))
                page.points.forEachIndexed { i, point ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.header),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeText(
                                text = (i + 1).toString(),
                                style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.sand,
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = point.title,
                                style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(2.dp))
                            WeText(
                                text = point.detail,
                                style = WeTheme.type.footnote,
                                color = colors.ink2,
                            )
                        }
                    }
                }
                if (page.tips.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(
                                1.dp,
                                colors.sand.copy(alpha = 0.65f),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(12.dp),
                    ) {
                        WeText(
                            text = "小提示",
                            style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        page.tips.forEach { tip ->
                            WeText(
                                text = "· $tip",
                                style = WeTheme.type.caption1,
                                color = colors.ink2,
                            )
                            Spacer(Modifier.height(3.dp))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(10.dp))

            // —— 底部操作区：仅上一步 / 下一步（最后一页「我已了解，开始使用」），无跳过 ——
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (safeIndex > 0) {
                    WeButton(
                        text = "上一步",
                        onClick = { index = (safeIndex - 1).coerceAtLeast(0) },
                        variant = WeButtonVariant.Secondary,
                        modifier = Modifier.weight(0.42f),
                    )
                }
                WeButton(
                    text = if (isLast) "我已了解，开始使用" else "下一步",
                    onClick = {
                        if (isLast) onFinish() else index = (safeIndex + 1).coerceAtMost(pages.lastIndex)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            WeText(
                text = if (isLast) {
                    "点击「我已了解，开始使用」后进入维科办公"
                } else {
                    "请逐页阅读并点击「下一步」继续（不可跳过）"
                },
                style = WeTheme.type.caption2,
                color = colors.headerInk.copy(alpha = 0.62f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
