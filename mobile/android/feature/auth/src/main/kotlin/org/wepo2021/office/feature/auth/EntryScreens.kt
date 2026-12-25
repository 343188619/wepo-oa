package org.wepo2021.office.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/** 语言选择：两个大行，选中态用沙金细环 + 勾，浅深色都清楚。 */
@Composable
fun LanguageScreen(
    selected: WeLang,
    onSelect: (WeLang) -> Unit,
    onContinue: () -> Unit,
    onOpenTerms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors

    WeScreen(modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            WeText(
                text = strings.languageTitle,
                style = WeTheme.type.title1,
                color = colors.ink,
            )
            Spacer(Modifier.height(8.dp))
            WeText(
                text = strings.languageSubtitle,
                style = WeTheme.type.subhead,
                color = colors.ink2,
            )
            Spacer(Modifier.height(32.dp))
            Column(
                Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LanguageOption(
                    label = strings.languageZh,
                    caption = "Simplified Chinese",
                    selected = selected == WeLang.Zh,
                    onClick = { onSelect(WeLang.Zh) },
                )
                LanguageOption(
                    label = strings.languageEn,
                    caption = "英语",
                    selected = selected == WeLang.En,
                    onClick = { onSelect(WeLang.En) },
                )
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.widthIn(max = 520.dp)) {
                WeButton(
                    text = strings.continueText,
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                WeText(
                    text = if (selected == WeLang.En) "Terms of Service" else "《用户协议》《隐私政策》《儿童政策》",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .pressable(onClick = onOpenTerms, scaleDown = 0.96f)
                        .padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun LanguageOption(
    label: String,
    caption: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.sand else colors.line,
                shape = RoundedCornerShape(WeRadius.r12),
            )
            .pressable(role = Role.RadioButton, onClick = onClick, scaleDown = 0.97f)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            WeText(text = label, style = WeTheme.type.headline, color = colors.ink)
            Spacer(Modifier.height(3.dp))
            WeText(text = caption, style = WeTheme.type.caption1, color = colors.ink3)
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) colors.header else colors.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                WeIcon(WeIcons.Check, contentDescription = null, size = 14.dp, tint = colors.headerInk)
            }
        }
    }
}

/** 条款页：三份文件分段切换，正文可滚动，底部固定同意按钮。 */
@Composable
fun TermsScreen(
    language: WeLang,
    onAccept: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val docs = legalDocuments(language)
    val selected = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }

    WeScreen(modifier = modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                org.wepo2021.office.designsystem.material.WeGlassBackButton(
                    label = if (language == WeLang.Zh) "返回" else "Back",
                    onClick = onBack,
                    tint = colors.ink,
                    onDark = false,
                )
                Spacer(Modifier.width(8.dp))
                WeText(text = strings.termsTitle, style = WeTheme.type.title3, color = colors.ink)
            }
            androidx.compose.foundation.layout.Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(6.dp))
                WeText(text = strings.termsSubtitle, style = WeTheme.type.caption1, color = colors.ink2)
                Spacer(Modifier.height(12.dp))
                org.wepo2021.office.designsystem.material.WeSegmented(
                    options = docs.map { it.title },
                    selectedIndex = selected.intValue.coerceIn(0, docs.lastIndex),
                    onSelect = { selected.intValue = it },
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12)),
                ) {
                    androidx.compose.foundation.lazy.LazyColumn(
                        Modifier.fillMaxSize().padding(16.dp),
                    ) {
                        item {
                            WeText(
                                text = strings.termsExampleNotice,
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                            )
                            Spacer(Modifier.height(12.dp))
                            WeText(
                                text = docs[selected.intValue].body,
                                style = WeTheme.type.subhead,
                                color = colors.ink,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                WeButton(
                    text = strings.termsAccept,
                    onClick = onAccept,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp, top = 2.dp),
                )
            }
        }
    }
}
