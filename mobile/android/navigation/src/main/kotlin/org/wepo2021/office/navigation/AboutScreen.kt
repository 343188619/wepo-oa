package org.wepo2021.office.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeListRow
import org.wepo2021.office.designsystem.material.WeOfficialLogo
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.feature.auth.LegalDoc
import org.wepo2021.office.feature.auth.legalDocuments

private fun openExternal(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** 关于页：应用信息 + 维科生态协会（WEPO）组织介绍与联系方式 + 三份协议条款全文入口。 */
@Composable
fun AboutScreen(
    language: WeLang,
    versionName: String,
    versionCode: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zh = language == WeLang.Zh
    val docs = remember(language) { legalDocuments(language) }
    var legalIndex by rememberSaveable { mutableIntStateOf(-1) }
    if (legalIndex in docs.indices) {
        LegalReaderScreen(
            docs = docs,
            initialIndex = legalIndex,
            onBack = { legalIndex = -1 },
            modifier = modifier,
        )
        return
    }

    val colors = WeTheme.colors
    val context = LocalContext.current

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = if (zh) "关于" else "About",
                onBack = onBack,
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            Spacer(Modifier.height(16.dp))

            // 应用信息
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.surface)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(WeRadius.r16))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    // 官方 Logo（透明底 PNG，含留白，放大展示使徽记与 WEPO 字标清晰）
                    WeOfficialLogo(size = 78.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = if (zh) "维科办公" else "WEPO Office",
                        style = WeTheme.type.title2,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(3.dp))
                    WeText(
                        text = if (zh) "维科生态协会（WEPO）官方办公协作客户端" else "Official workspace app of WEPO",
                        style = WeTheme.type.caption1,
                        color = colors.ink2,
                    )
                    Spacer(Modifier.height(4.dp))
                    WeText(
                        text = if (zh) "版本 $versionName（$versionCode）" else "Version $versionName ($versionCode)",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 组织介绍
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.surface)
                    .padding(16.dp),
            ) {
                WeText(
                    text = if (zh) "维科生态协会" else "Weco Ecology Protection Organization",
                    style = WeTheme.type.headline,
                    color = colors.ink,
                )
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = if (zh) "Weco Ecology Protection Organization（WEPO）" else "WEPO",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.accentSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column {
                        WeText(
                            text = if (zh) "通过科学与教育，激发积极变革" else "Inspiring positive change through science and education",
                            style = WeTheme.type.callout,
                            color = colors.header,
                        )
                        Spacer(Modifier.height(3.dp))
                        WeText(
                            text = if (zh) "Est. 2021 · Chongqing, China" else "Est. 2021 · Chongqing, China",
                            style = WeTheme.type.caption2,
                            color = colors.ink2,
                        )
                        Spacer(Modifier.height(3.dp))
                        WeText(
                            text = if (zh) "青年主导 · 科学赋能 · 立足本土 · 链接全球" else "Youth-led · Science-driven · Local roots · Global reach",
                            style = WeTheme.type.caption2,
                            color = colors.ink2,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                WeText(
                    text = if (zh) {
                        "维科生态协会（WEPO）由康朝凯联合邓骁、陈是圳等核心创始成员于 2021 年在中国重庆发起成立，是志愿者遍布全球 30 余个国家和地区、专业工作人员 500 余名、注册志愿者超过一万人、落地项目超 100 项的新生代青年环保组织。\n\n" +
                            "协会以「弥合发展与保护的鸿沟」为使命，通过青年行动、科学科普与示范项目，探索人与自然协调共存的路径。\n\n" +
                            "本应用为协会成员、志愿者与合作伙伴提供通讯录、即时通讯、审批、公告、考勤、日程、会议、云盘与公文等办公协作服务。"
                    } else {
                        "Founded in Chongqing, China in 2021 by ChaoKai Kang together with core founding members Xiao Deng and Shizhen Chen, WEPO is a new-generation youth environmental organization whose volunteers span 30+ countries and regions, with 500+ professional staff, over 10,000 registered volunteers and 100+ delivered projects.\n\n" +
                            "With the mission of bridging development and conservation, WEPO explores paths for people and nature to coexist through youth action, science education and demonstration projects.\n\n" +
                            "This app provides members, volunteers and partners with directory, messaging, approvals, announcements, attendance, schedules, meetings, cloud drive and document collaboration."
                    },
                    style = WeTheme.type.subhead,
                    color = colors.ink2,
                )
            }

            Spacer(Modifier.height(12.dp))

            // 联系方式
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.surface),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)) {
                    WeText(
                        text = if (zh) "联系我们" else "Contact",
                        style = WeTheme.type.headline,
                        color = colors.ink,
                    )
                }
                WeListRow(
                    title = if (zh) "官方网站" else "Website",
                    subtitle = "wepo2021.org",
                    leading = { WeIcon(WeIcons.Globe, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                    showChevron = true,
                    onClick = { openExternal(context, "https://wepo2021.org") },
                )
                WeDivider(inset = 16.dp)
                WeListRow(
                    title = if (zh) "电子邮箱" else "Email",
                    subtitle = "contact@wepo2021.org",
                    leading = { WeIcon(WeIcons.Send, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                    showChevron = true,
                    onClick = { openExternal(context, "mailto:contact@wepo2021.org") },
                )
                WeDivider(inset = 16.dp)
                WeListRow(
                    title = if (zh) "联系电话" else "Phone",
                    subtitle = "+86 023-8616-1804",
                    leading = { WeIcon(WeIcons.Chat, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                    showChevron = true,
                    onClick = { openExternal(context, "tel:+8602386161804") },
                )
                WeDivider(inset = 16.dp)
                WeListRow(
                    title = if (zh) "国际事务" else "International affairs",
                    subtitle = "international@wepo2021.org",
                    leading = { WeIcon(WeIcons.Shield, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                    showChevron = true,
                    onClick = { openExternal(context, "mailto:international@wepo2021.org") },
                )
                WeDivider(inset = 16.dp)
                WeListRow(
                    title = if (zh) "协会总部" else "Headquarters",
                    subtitle = if (zh) "重庆市两江新区兴盛大道33号内" else "No. 33 Shengxing Avenue, Liangjiang New Area, Chongqing, China",
                    leading = { WeIcon(WeIcons.Location, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                )
            }

            Spacer(Modifier.height(12.dp))

            // 协议与条款
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.surface),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)) {
                    WeText(
                        text = if (zh) "条款与政策" else "Terms & policies",
                        style = WeTheme.type.headline,
                        color = colors.ink,
                    )
                }
                docs.forEachIndexed { index, doc ->
                    WeListRow(
                        title = doc.title,
                        subtitle = if (zh) "最近更新：2026 年 8 月" else "Last updated: August 2026",
                        leading = { WeIcon(if (index == 0) WeIcons.File else if (index == 1) WeIcons.Shield else WeIcons.Person, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        showChevron = true,
                        onClick = { legalIndex = index },
                    )
                    if (index != docs.lastIndex) WeDivider(inset = 16.dp)
                }
            }

            Spacer(Modifier.height(18.dp))
            WeText(
                text = if (zh) {
                    "© 2021–2026 维科生态协会 WEPO · 保留所有权利\n本会为非营利公益组织，项目信息仅供参考。"
                } else {
                    "© 2021–2026 Weco Ecology Protection Organization (WEPO) · All Rights Reserved\nWEPO is a non-profit organization; project information is for reference only."
                },
                style = WeTheme.type.caption2,
                color = colors.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 协议全文阅读：三份文件分段切换，正文可滚动。 */
@Composable
private fun LegalReaderScreen(
    docs: List<LegalDoc>,
    initialIndex: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    var index by rememberSaveable { mutableIntStateOf(initialIndex.coerceIn(0, docs.lastIndex)) }
    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = docs[index].title,
                onBack = onBack,
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(8.dp))
            WeSegmented(
                options = docs.map { it.title },
                selectedIndex = index,
                onSelect = { index = it },
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12)),
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    WeText(
                        text = docs[index].body,
                        style = WeTheme.type.subhead,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
