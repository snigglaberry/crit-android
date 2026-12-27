// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.ui.screens.content

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movtery.zalithlauncher.BuildKeys
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.version.installed.VersionsManager
import com.movtery.zalithlauncher.setting.LauncherSettings
import com.movtery.zalithlauncher.ui.screens.NormalNavKey
import com.movtery.zalithlauncher.ui.screens.content.elements.PlayerFace

private val Pine = Color(0xFF0C231E)
private val Leaf = Color(0xFF5DBB3A)
private val Mist = Color(0xFFE8F0DC)
private val ControlShape = RoundedCornerShape(10.dp)

internal enum class CritTab(val key: NormalNavKey, val label: Int) {
    Home(NormalNavKey.LauncherMain, R.string.crit_tab_home),
    Instances(NormalNavKey.VersionsManager, R.string.page_title_version_list),
    Addons(NormalNavKey.AddonManager, R.string.crit_tab_addons),
    Skins(NormalNavKey.Skins, R.string.crit_tab_skins)
}

@Composable
internal fun CritBackdrop(useCustomBackground: Boolean) {
    if (!useCustomBackground) {
        Image(
            painter = painterResource(R.drawable.leatherclientbg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            // Keep the sun above the horizon in a wide landscape crop.
            alignment = BiasAlignment(0f, -0.68f)
        )
    }
    // Keep the title readable against the sky even on shorter phone screens.
    val fadeHeight = with(LocalDensity.current) { 106.dp.toPx() }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Pine.copy(alpha = 0.86f),
        0.46f to Pine.copy(alpha = 0.63f),
        1f to Color.Transparent,
        endY = fadeHeight
    )).background(Brush.verticalGradient(0.58f to Color.Transparent, 1f to Pine.copy(alpha = 0.68f))))
}

@Composable
internal fun CritHeader(
    modifier: Modifier,
    activeTab: CritTab,
    selectTab: (NormalNavKey) -> Unit,
    showTasks: Boolean,
    tasksExpanded: Boolean,
    toggleTasks: () -> Unit,
    selectAccount: () -> Unit,
    openSite: (String) -> Unit,
    settings: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.background(if (activeTab == CritTab.Home) Color.Transparent else Pine)) {
            val available = maxWidth - (if (showTasks) 48.dp else 0.dp)
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val stacked = available < 608.dp * fontScale || fontScale > 1.2f
            val compact = available < (if (stacked) 418.dp else 736.dp) * fontScale
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().height(if (stacked) 48.dp else 60.dp)
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.clip(ControlShape).clickable(
                            role = Role.Button,
                            onClickLabel = BuildKeys.URL_HOME,
                            onClick = { openSite(BuildKeys.URL_HOME) }
                        ).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(painterResource(R.drawable.img_launcher), null, Modifier.size(32.dp))
                        Column(Modifier.widthIn(max = 166.dp)) {
                            Text(
                                BuildKeys.LAUNCHER_NAME, color = Color.White,
                                fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.ExtraBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                stringResource(R.string.crit_unofficial), color = Mist,
                                fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HeaderAccountAction(compact = compact, onClick = selectAccount)
                    if (stacked) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        LauncherTabs(activeTab, selectTab, Modifier.weight(1f).wrapContentWidth(Alignment.End), compact)
                    }
                    if (showTasks) {
                        IconButton(onClick = toggleTasks) {
                            Icon(painterResource(R.drawable.ic_assignment_filled), stringResource(R.string.main_task_menu),
                                tint = if (tasksExpanded) Mist else Leaf)
                        }
                    }
                    IconButton(onClick = settings) {
                        Icon(painterResource(R.drawable.ic_settings_filled), stringResource(R.string.generic_setting),
                            Modifier.size(23.dp), tint = Color.White)
                    }
                }
                if (stacked) LauncherTabs(activeTab, selectTab, Modifier.fillMaxWidth().wrapContentWidth(), compact = true)
            }
        }
    }
}

@Composable
private fun LauncherTabs(activeTab: CritTab, selectTab: (NormalNavKey) -> Unit, modifier: Modifier, compact: Boolean) {
    val showGuide = remember(activeTab) {
        activeTab == CritTab.Home && LauncherSettings.instanceGuidePending.getValue()
    }
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
        CritTab.entries.forEach { tab ->
            val content: @Composable () -> Unit = {
                LauncherTab(tab, tab == activeTab, compact) { selectTab(tab.key) }
            }
            if (showGuide && tab == CritTab.Instances) InstanceGuide(content) else content()
        }
    }
}

@Composable
private fun LauncherTab(tab: CritTab, selected: Boolean, compact: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.height(44.dp).clip(ControlShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = if (compact) 9.dp else 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(tab.label),
            modifier = Modifier.drawBehind {
                if (selected) {
                    val y = size.height + 5.dp.toPx()
                    drawLine(Leaf, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
                }
            },
            color = if (selected) Color.White else Mist,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = if (compact) 13.sp else 14.sp, maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstanceGuide(content: @Composable () -> Unit) {
    val tip = rememberTooltipState(isPersistent = true)
    LaunchedEffect(tip) {
        LauncherSettings.instanceGuidePending.save(false)
        tip.show()
    }
    TooltipBox(
        state = tip,
        enableUserInput = false,
        hasAction = true,
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip(
                caretShape = TooltipDefaults.caretShape(),
                shape = ControlShape,
                containerColor = Mist,
                contentColor = Pine,
                maxWidth = 280.dp,
                shadowElevation = 4.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.crit_instance_guide, stringResource(CritTab.Instances.label),
                            stringResource(R.string.crit_instance_new)),
                        modifier = Modifier.weight(1f).padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    IconButton(onClick = tip::dismiss) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close), Modifier.size(18.dp))
                    }
                }
            }
        },
        content = content
    )
}

@Composable
private fun HeaderAccountAction(compact: Boolean, onClick: () -> Unit) {
    val accountState by AccountsManager.currentAccountFlow.collectAsStateWithLifecycle()
    val account = accountState
    val label = account?.username ?: stringResource(R.string.account_add_new_account)
    Row(
        modifier = Modifier
            .widthIn(max = 142.dp)
            .clip(ControlShape)
            .semantics { if (compact) contentDescription = label }
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.page_title_account_manage), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (account != null) {
            PlayerFace(account = account, avatarSize = 28.dp)
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_person_filled),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = Leaf
            )
        }
        if (!compact) {
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CritHome(
    openInstances: () -> Unit,
    play: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val margin = (maxWidth * 0.035f).coerceIn(12.dp, 40.dp)
        val bottom = (maxHeight * 0.08f).coerceIn(8.dp, 32.dp)
        val controlWidth = (maxWidth * 0.28f).coerceIn(212.dp, 320.dp).coerceAtMost(maxWidth * 0.48f)
        val playHeight = (maxHeight * 0.27f).coerceIn(72.dp, 92.dp)

        // Keep the physical layout fixed while allowing labels and icons to follow the locale.
        CritHomePlayer(Modifier.align(AbsoluteAlignment.CenterLeft).fillMaxWidth(0.46f).fillMaxHeight())

        val current by VersionsManager.currentVersion.collectAsStateWithLifecycle()
        val versions by VersionsManager.versions.collectAsStateWithLifecycle()
        val refreshing by VersionsManager.isRefreshing.collectAsStateWithLifecycle()
        val instance = current?.takeIf { it.isValid() }?.getVersionName()
        val label = when {
            refreshing -> R.string.generic_loading
            instance != null -> R.string.crit_play
            versions.isEmpty() -> R.string.crit_install
            else -> R.string.page_title_version_list
        }

        Column(
            modifier = Modifier.align(AbsoluteAlignment.BottomRight)
                .padding(horizontal = margin).padding(bottom = bottom)
                .width(controlWidth).heightIn(min = playHeight)
                .clip(ControlShape).background(Color(0xFF317329))
                .clickable(enabled = !refreshing, role = Role.Button,
                    onClick = if (instance != null) play else openInstances)
                .padding(bottom = 4.dp).clip(ControlShape).background(Leaf)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    refreshing -> CircularProgressIndicator(Modifier.size(22.dp), color = Pine, strokeWidth = 2.dp)
                    instance != null -> Icon(painterResource(R.drawable.ic_play_arrow_filled), null, Modifier.size(28.dp), tint = Pine)
                    versions.isEmpty() -> Icon(painterResource(R.drawable.ic_add), null, Modifier.size(24.dp), tint = Pine)
                }
                Text(
                    text = stringResource(label), color = Pine, fontWeight = FontWeight.ExtraBold,
                    fontSize = if (instance != null && !refreshing) 26.sp else 20.sp,
                    lineHeight = 30.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (instance != null && !refreshing) {
                Text(
                    text = instance, color = Pine, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
