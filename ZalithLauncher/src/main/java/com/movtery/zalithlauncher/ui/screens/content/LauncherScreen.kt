/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.ui.screens.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movtery.zalithlauncher.game.account.Account
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.account.wardrobe.cape.AccountCapeStore
import com.movtery.zalithlauncher.game.account.wardrobe.cape.ResolvedAccountCape
import com.movtery.zalithlauncher.game.account.wardrobe.skin.AccountSkinStore
import com.movtery.zalithlauncher.game.account.wardrobe.skin.ResolvedAccountSkin
import com.movtery.zalithlauncher.ui.base.BaseScreen
import com.movtery.zalithlauncher.ui.screens.NormalNavKey
import com.movtery.zalithlauncher.utils.logging.Logger
import com.movtery.zalithlauncher.viewmodel.ScreenBackStackViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "LauncherScreen"

@Composable
fun LauncherScreen(backStackViewModel: ScreenBackStackViewModel, onLaunchGame: () -> Unit) {
    BaseScreen(
        screenKey = NormalNavKey.LauncherMain,
        currentKey = backStackViewModel.mainScreen.currentKey
    ) {
        CritHome(
            openInstances = { backStackViewModel.selectTab(NormalNavKey.VersionsManager) },
            play = onLaunchGame
        )
    }
}

internal data class PlayerAppearance(val skin: ResolvedAccountSkin?, val cape: ResolvedAccountCape?)

/** Resolve both textures together so switching profiles only requests one new preview. */
@Composable
internal fun rememberPlayerAppearance(account: Account?): PlayerAppearance? {
    if (account == null) return PlayerAppearance(null, null)
    val refreshWardrobe by AccountsManager.refreshWardrobe.collectAsStateWithLifecycle()
    val skinRevision by AccountSkinStore.revision.collectAsStateWithLifecycle()
    val capeRevision by AccountCapeStore.revision.collectAsStateWithLifecycle()
    var appearance by remember(account) { mutableStateOf<PlayerAppearance?>(null) }
    LaunchedEffect(account, skinRevision, capeRevision, refreshWardrobe) {
        appearance = withContext(Dispatchers.IO) {
            val skin = runCatching { AccountSkinStore.currentSkin(account) }
                .onFailure { Logger.error(TAG, "Failed to resolve the account skin", it) }.getOrNull()
            val cape = runCatching { AccountCapeStore.currentCape(account) }
                .onFailure { Logger.error(TAG, "Failed to resolve the account cape", it) }.getOrNull()
            PlayerAppearance(skin, cape)
        }
    }
    return appearance
}
