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

package com.movtery.zalithlauncher.viewmodel

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.movtery.zalithlauncher.BuildConfig
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.components.SimpleAlertDialog
import com.movtery.zalithlauncher.ui.upgrade.UpgradeDialog
import com.movtery.zalithlauncher.ui.upgrade.UpgradeFilesDialog
import com.movtery.zalithlauncher.upgrade.CRIT_RELEASES_PAGE
import com.movtery.zalithlauncher.upgrade.CritLauncherReleases
import com.movtery.zalithlauncher.upgrade.RemoteData
import com.movtery.zalithlauncher.upgrade.UpgradePrefs
import com.movtery.zalithlauncher.utils.logging.Logger
import io.ktor.client.plugins.ClientRequestException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface LauncherUpgradeOperation {
    data object None : LauncherUpgradeOperation
    data object Checking : LauncherUpgradeOperation
    data class Message(@StringRes val text: Int) : LauncherUpgradeOperation
    data class Upgrade(val data: RemoteData) : LauncherUpgradeOperation
    data class SelectApk(val data: RemoteData) : LauncherUpgradeOperation
}

class LauncherUpgradeViewModel : ViewModel() {
    var operation by mutableStateOf<LauncherUpgradeOperation>(LauncherUpgradeOperation.None)
        private set

    private var checkJob: Job? = null
    private var recent: CritLauncherReleases? = null

    fun checkOnAppStart() {
        val elapsed = System.currentTimeMillis() - UpgradePrefs.lastUpgradeCheck
        if (elapsed !in 0L until TimeUnit.HOURS.toMillis(1)) check()
    }

    fun checkManually() {
        if (operation != LauncherUpgradeOperation.None) return
        // If a startup request is running, show its progress and honor the manual request
        // even when the user previously chose to ignore this version.
        operation = LauncherUpgradeOperation.Checking
        check()
    }

    private fun check() {
        if (checkJob?.isActive == true) return
        checkJob = viewModelScope.launch {
            val elapsed = System.currentTimeMillis() - UpgradePrefs.lastUpgradeCheck
            val cached = recent?.takeIf { elapsed in 0L until TimeUnit.SECONDS.toMillis(5) }
            val releases = try {
                cached ?: withContext(Dispatchers.IO) { CritLauncherReleases.fetch() }.also {
                    recent = it
                    UpgradePrefs.lastUpgradeCheck = System.currentTimeMillis()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.warning("LauncherUpgradeVM", "Could not check Crit Launcher releases", e)
                if (operation == LauncherUpgradeOperation.Checking) {
                    val response = (e as? ClientRequestException)?.response
                    val limited = response?.status?.value == 429 ||
                        (response?.status?.value == 403 && (response.headers["X-RateLimit-Remaining"] == "0" ||
                            response.headers["Retry-After"] != null))
                    operation = LauncherUpgradeOperation.Message(
                        if (limited) R.string.crit_update_rate_limit else R.string.upgrade_get_remote_failed
                    )
                }
                return@launch
            }

            val manual = operation == LauncherUpgradeOperation.Checking
            val update = releases.compatible?.takeIf { it.code > BuildConfig.VERSION_CODE }
            if (update != null) {
                if (manual || update.code != UpgradePrefs.lastIgnoredVersion) {
                    operation = LauncherUpgradeOperation.Upgrade(update)
                }
            } else if (manual) {
                val message = when {
                    releases.highestCode == null -> R.string.crit_update_empty
                    releases.highestCode <= BuildConfig.VERSION_CODE -> R.string.upgrade_is_latest
                    BuildConfig.DEBUG -> R.string.crit_update_no_debug_apk
                    else -> R.string.crit_update_no_apk
                }
                operation = LauncherUpgradeOperation.Message(message)
            }
        }
    }

    fun dismiss() {
        if (operation == LauncherUpgradeOperation.Checking) checkJob?.cancel()
        operation = LauncherUpgradeOperation.None
    }

    fun selectApk(data: RemoteData) {
        operation = LauncherUpgradeOperation.SelectApk(data)
    }
}

@Composable
fun LauncherUpgradeOperation(
    viewModel: LauncherUpgradeViewModel,
    onLinkClick: (String) -> Unit
) {
    when (val operation = viewModel.operation) {
        LauncherUpgradeOperation.None -> Unit
        LauncherUpgradeOperation.Checking -> SimpleAlertDialog(
            title = stringResource(R.string.crit_update_checking),
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmText = stringResource(R.string.generic_cancel),
            onDismiss = viewModel::dismiss
        )
        is LauncherUpgradeOperation.Message -> SimpleAlertDialog(
            title = stringResource(R.string.upgrade_title),
            text = stringResource(operation.text),
            confirmText = stringResource(R.string.crit_update_releases),
            dismissText = stringResource(R.string.generic_close),
            onConfirm = {
                viewModel.dismiss()
                onLinkClick(CRIT_RELEASES_PAGE)
            },
            onDismiss = viewModel::dismiss
        )
        is LauncherUpgradeOperation.Upgrade -> UpgradeDialog(
            data = operation.data,
            onDismissRequest = viewModel::dismiss,
            onFilesClick = { viewModel.selectApk(operation.data) },
            onIgnored = { UpgradePrefs.lastIgnoredVersion = operation.data.code },
            onLinkClick = onLinkClick
        )
        is LauncherUpgradeOperation.SelectApk -> UpgradeFilesDialog(
            data = operation.data,
            onDismissRequest = viewModel::dismiss,
            onFileSelected = { file -> onLinkClick(file.uri) }
        )
    }
}
