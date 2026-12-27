// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.ui.screens.content

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.legacyfabric.LegacyFabricVersion
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.legacyfabric.LegacyFabricVersions
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.quilt.QuiltVersion
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.quilt.QuiltVersions
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.fabric.FabricVersion
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.fabric.FabricVersions
import com.movtery.zalithlauncher.game.addons.modloader.forgelike.forge.ForgeVersion
import com.movtery.zalithlauncher.game.addons.modloader.forgelike.forge.ForgeVersions
import com.movtery.zalithlauncher.game.addons.modloader.forgelike.neoforge.NeoForgeVersion
import com.movtery.zalithlauncher.game.addons.modloader.forgelike.neoforge.NeoForgeVersions
import com.movtery.zalithlauncher.game.addons.modloader.optifine.OptiFineVersion
import com.movtery.zalithlauncher.game.addons.modloader.optifine.OptiFineVersions
import com.movtery.zalithlauncher.game.critclient.CritClientBuild
import com.movtery.zalithlauncher.game.critclient.CritClientCatalog
import com.movtery.zalithlauncher.game.critclient.CritClientModInstaller
import com.movtery.zalithlauncher.game.critclient.CritModInstallState
import com.movtery.zalithlauncher.game.critclient.CritModStatus
import com.movtery.zalithlauncher.game.critclient.inspectCritClient
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.download.game.GameDownloadInfo
import com.movtery.zalithlauncher.game.versioninfo.MinecraftVersion
import com.movtery.zalithlauncher.game.versioninfo.MinecraftVersions
import com.movtery.zalithlauncher.ui.androidText
import com.movtery.zalithlauncher.ui.components.AppDialog
import com.movtery.zalithlauncher.ui.screens.content.elements.VersionIconImage
import com.movtery.zalithlauncher.ui.screens.content.elements.VersionsOperation
import com.movtery.zalithlauncher.ui.theme.cardColor
import com.movtery.zalithlauncher.ui.theme.onCardColor
import com.movtery.zalithlauncher.ui.toAndroidString
import com.movtery.zalithlauncher.utils.string.getMessageOrToString
import com.movtery.zalithlauncher.viewmodel.ErrorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val CritLeaf = Color(0xFF5DBB3A)
private val CritPine = Color(0xFF0C231E)
private val GalleryTileHeight = 188.dp

@Composable
internal fun NewInstanceGalleryTile(firstInstance: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = GalleryTileHeight),
        shape = MaterialTheme.shapes.large,
        border = if (firstInstance) BorderStroke(2.dp, CritLeaf) else null,
        color = cardColor(false),
        contentColor = onCardColor(),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (firstInstance) CritLeaf else CritLeaf.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_add), null, tint = if (firstInstance) CritPine else CritLeaf,
                    modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.crit_instance_new), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            val hint = if (firstInstance) {
                stringResource(R.string.crit_instance_first_hint,
                    stringResource(R.string.crit_instance_type_standard), stringResource(R.string.crit_instance_type_pack))
            } else stringResource(R.string.crit_instance_new_hint)
            Text(hint, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun CritGalleryVersionCard(
    version: Version,
    selected: Boolean,
    catalog: CritClientCatalog?,
    refreshKey: Int,
    operations: (VersionsOperation) -> Unit,
    onSelect: () -> Unit,
    onLaunch: () -> Unit,
    onSettings: () -> Unit,
    onExport: () -> Unit,
    onPinned: () -> Unit,
    onModChanged: () -> Unit,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    val state by produceState<CritModInstallState?>(null, version, catalog, refreshKey) {
        value = inspectCritClient(version, catalog)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installing by remember(version) { mutableStateOf(false) }
    var menuExpanded by remember(version) { mutableStateOf(false) }
    val info = version.getVersionInfo()
    val modState = state
    val valid = version.isValid()

    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = GalleryTileHeight),
        shape = MaterialTheme.shapes.large,
        color = cardColor(false),
        contentColor = onCardColor(),
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                VersionIconImage(
                    version = version,
                    modifier = Modifier.size(36.dp),
                    critModInstalled = modState?.installedFile != null
                )
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(version.getVersionName(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(info?.minecraftVersion ?: stringResource(R.string.versions_manage_invalid), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                IconButton(
                    onClick = {
                        runCatching { version.setPinnedAndSave(!version.pinnedState) }
                            .onSuccess { onPinned() }
                            .onFailure { error ->
                                submitError(
                                    ErrorViewModel.ThrowableMessage(
                                        androidText(R.string.versions_config_failed_to_save),
                                        androidText(error.getMessageOrToString())
                                    )
                                )
                            }
                    },
                    enabled = valid
                ) {
                    Crossfade(targetState = version.pinnedState, label = "crit-version-pin") { pinned ->
                        Icon(
                            modifier = Modifier.rotate(45f),
                            painter = painterResource(if (pinned) R.drawable.ic_pinned_filled else R.drawable.ic_pinned_outlined),
                            contentDescription = stringResource(R.string.versions_manage_pin)
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(painterResource(R.drawable.ic_more_horiz), stringResource(R.string.generic_more))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        GalleryMenuItem(R.string.generic_rename, R.drawable.ic_edit_filled) { operations(VersionsOperation.Rename(version)); menuExpanded = false }
                        GalleryMenuItem(R.string.generic_copy, R.drawable.ic_file_copy_filled) { operations(VersionsOperation.Copy(version)); menuExpanded = false }
                        GalleryMenuItem(R.string.versions_export, R.drawable.ic_folder_zip_filled) { onExport(); menuExpanded = false }
                        GalleryMenuItem(R.string.generic_delete, R.drawable.ic_delete_filled) { operations(VersionsOperation.Delete(version)); menuExpanded = false }
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info?.loaderInfos?.forEach { loader ->
                    Surface(shape = RoundedCornerShape(50), color = CritLeaf.copy(alpha = 0.14f)) {
                        Text("${loader.loader.displayName} ${loader.version}", Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (info?.loaderInfos.isNullOrEmpty()) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(stringResource(R.string.crit_instance_vanilla), Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (selected) {
                    Surface(shape = RoundedCornerShape(50), color = CritLeaf) {
                        Text(stringResource(R.string.crit_instance_selected), Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = CritPine, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Keep mod status on its own line so neither action depends on scrolling text.
            when (modState?.status) {
                CritModStatus.NOT_INSTALLED, CritModStatus.UPDATE_AVAILABLE -> {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !installing,
                        onClick = {
                            val asset = modState.target ?: return@OutlinedButton
                            installing = true
                            CritClientModInstaller().install(
                                version = version,
                                asset = asset,
                                onComplete = {
                                    scope.launch(Dispatchers.Main.immediate) { installing = false; onModChanged() }
                                },
                                onCancel = { scope.launch(Dispatchers.Main.immediate) { installing = false } },
                                onError = { error ->
                                    scope.launch(Dispatchers.Main.immediate) {
                                        installing = false
                                        submitError(ErrorViewModel.ThrowableMessage(androidText(R.string.crit_mod_task_title), androidText(error.getMessageOrToString())))
                                    }
                                }
                            )
                        }
                    ) {
                        if (installing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(stringResource(if (modState.status == CritModStatus.NOT_INSTALLED) R.string.crit_mod_install else R.string.crit_mod_update))
                    }
                }
                CritModStatus.INSTALLED, CritModStatus.CURRENT -> Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(if (modState.status == CritModStatus.CURRENT) R.string.crit_mod_current else R.string.crit_mod_installed),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                else -> Spacer(Modifier.height(18.dp))
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSettings, enabled = valid) {
                    Icon(painterResource(R.drawable.ic_settings_filled), stringResource(R.string.versions_manage_settings))
                }
                if (!selected) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f), onClick = onSelect, enabled = valid,
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text(stringResource(R.string.crit_instance_use), style = MaterialTheme.typography.labelMedium) }
                }
                Button(
                    modifier = Modifier.weight(1f), onClick = onLaunch, enabled = valid,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_play_arrow_filled), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.main_launch_game))
                }
            }
        }
    }
}

@Composable
private fun GalleryMenuItem(label: Int, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(20.dp)) },
        onClick = onClick
    )
}

internal data class NewCritInstance(
    val gameInfo: GameDownloadInfo,
    val build: CritClientBuild?
)

private enum class InstanceLoaderKind(val label: String) {
    VANILLA("Vanilla"),
    OPTIFINE("OptiFine"),
    FORGE("Forge"),
    NEOFORGE("NeoForge"),
    FABRIC("Fabric"),
    LEGACY_FABRIC("Legacy Fabric"),
    QUILT("Quilt")
}

private data class InstanceLoaderCatalog(
    val optifine: List<OptiFineVersion> = emptyList(),
    val forge: List<ForgeVersion> = emptyList(),
    val neoforge: List<NeoForgeVersion> = emptyList(),
    val fabric: List<FabricVersion> = emptyList(),
    val legacyFabric: List<LegacyFabricVersion> = emptyList(),
    val quilt: List<QuiltVersion> = emptyList()
) {
    fun availableKinds(): List<InstanceLoaderKind> = buildList {
        add(InstanceLoaderKind.VANILLA)
        if (optifine.isNotEmpty()) add(InstanceLoaderKind.OPTIFINE)
        if (forge.isNotEmpty()) add(InstanceLoaderKind.FORGE)
        if (neoforge.isNotEmpty()) add(InstanceLoaderKind.NEOFORGE)
        if (fabric.isNotEmpty()) add(InstanceLoaderKind.FABRIC)
        if (legacyFabric.isNotEmpty()) add(InstanceLoaderKind.LEGACY_FABRIC)
        if (quilt.isNotEmpty()) add(InstanceLoaderKind.QUILT)
    }

    fun versionLabels(kind: InstanceLoaderKind): List<String> = when (kind) {
        InstanceLoaderKind.VANILLA -> emptyList()
        InstanceLoaderKind.OPTIFINE -> optifine.map { it.displayName }
        InstanceLoaderKind.FORGE -> forge.map { it.versionName }
        InstanceLoaderKind.NEOFORGE -> neoforge.map { it.versionName }
        InstanceLoaderKind.FABRIC -> fabric.map { it.version }
        InstanceLoaderKind.LEGACY_FABRIC -> legacyFabric.map { it.version }
        InstanceLoaderKind.QUILT -> quilt.map { it.version }
    }

    fun defaultVersion(kind: InstanceLoaderKind): String? = when (kind) {
        InstanceLoaderKind.VANILLA -> null
        InstanceLoaderKind.OPTIFINE -> optifine.firstOrNull()?.displayName
        InstanceLoaderKind.FORGE -> forge.firstOrNull { it.isRecommended }?.versionName ?: forge.firstOrNull()?.versionName
        InstanceLoaderKind.NEOFORGE -> neoforge.firstOrNull { !it.isBeta }?.versionName ?: neoforge.firstOrNull()?.versionName
        InstanceLoaderKind.FABRIC -> fabric.firstOrNull { it.stable }?.version ?: fabric.firstOrNull()?.version
        InstanceLoaderKind.LEGACY_FABRIC -> legacyFabric.firstOrNull { it.stable }?.version ?: legacyFabric.firstOrNull()?.version
        InstanceLoaderKind.QUILT -> quilt.firstOrNull { it.stable }?.version ?: quilt.firstOrNull()?.version
    }

    fun toGameInfo(gameVersion: String, name: String, kind: InstanceLoaderKind, loaderVersion: String?): GameDownloadInfo? {
        val optifineVersion = optifine.firstOrNull { it.displayName == loaderVersion }
        val forgeVersion = forge.firstOrNull { it.versionName == loaderVersion }
        val neoforgeVersion = neoforge.firstOrNull { it.versionName == loaderVersion }
        val fabricVersion = fabric.firstOrNull { it.version == loaderVersion }
        val legacyVersion = legacyFabric.firstOrNull { it.version == loaderVersion }
        val quiltVersion = quilt.firstOrNull { it.version == loaderVersion }
        return when (kind) {
            InstanceLoaderKind.VANILLA -> GameDownloadInfo(gameVersion, name)
            InstanceLoaderKind.OPTIFINE -> optifineVersion?.let { GameDownloadInfo(gameVersion, name, optifine = it) }
            InstanceLoaderKind.FORGE -> forgeVersion?.let { GameDownloadInfo(gameVersion, name, forge = it) }
            InstanceLoaderKind.NEOFORGE -> neoforgeVersion?.let { GameDownloadInfo(gameVersion, name, neoforge = it) }
            InstanceLoaderKind.FABRIC -> fabricVersion?.let { GameDownloadInfo(gameVersion, name, fabric = it) }
            InstanceLoaderKind.LEGACY_FABRIC -> legacyVersion?.let { GameDownloadInfo(gameVersion, name, legacyFabric = it) }
            InstanceLoaderKind.QUILT -> quiltVersion?.let { GameDownloadInfo(gameVersion, name, quilt = it) }
        }
    }
}

private suspend fun loadInstanceLoaderCatalog(gameVersion: String): InstanceLoaderCatalog = coroutineScope {
    suspend fun <T> fetch(block: suspend () -> List<T>?): List<T> = try {
        block().orEmpty()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        emptyList()
    }

    val optifine = async { fetch { OptiFineVersions.fetchOptiFineList(gameVersion = gameVersion) } }
    val forge = async { fetch { ForgeVersions.fetchForgeList(gameVersion) } }
    val neoforge = async { fetch { NeoForgeVersions.fetchNeoForgeList(gameVersion = gameVersion) } }
    val fabric = async { fetch { FabricVersions.fetchFabricLoaderList(gameVersion) } }
    val legacyFabric = async { fetch { LegacyFabricVersions.fetchFabricLoaderList(gameVersion) } }
    val quilt = async { fetch { QuiltVersions.fetchQuiltLoaderList(gameVersion) } }
    InstanceLoaderCatalog(
        optifine = optifine.await(),
        forge = forge.await(),
        neoforge = neoforge.await(),
        fabric = fabric.await(),
        legacyFabric = legacyFabric.await(),
        quilt = quilt.await()
    )
}

@Composable
internal fun CritNewInstanceDialog(
    catalog: CritClientCatalog?,
    catalogLoading: Boolean,
    catalogError: String?,
    onReloadCatalog: () -> Unit,
    onDismiss: () -> Unit,
    onCreate: (NewCritInstance) -> Unit
) {
    val context = LocalContext.current
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp.dp - 28.dp).coerceAtLeast(250.dp)
    var critPack by remember { mutableStateOf(true) }
    var customName by remember(critPack) { mutableStateOf<String?>(null) }
    var standardVersions by remember { mutableStateOf<List<String>>(emptyList()) }
    var preferredVersion by remember { mutableStateOf("") }
    val minecraftVersions = if (critPack) catalog?.builds?.map { it.minecraftVersion }.orEmpty() else standardVersions
    val selectedMinecraft = preferredVersion.takeIf { it in minecraftVersions } ?: minecraftVersions.firstOrNull().orEmpty()
    val name = customName ?: "${if (critPack) "Crit Client" else "Minecraft"} $selectedMinecraft".trim()
    var loaderCatalog by remember { mutableStateOf(InstanceLoaderCatalog()) }
    var selectedLoaderKind by remember { mutableStateOf(InstanceLoaderKind.VANILLA) }
    var selectedLoaderVersion by remember { mutableStateOf("") }
    var loaderLoading by remember(critPack, selectedMinecraft) { mutableStateOf(!critPack && selectedMinecraft.isNotBlank()) }
    var versionMenu by remember { mutableStateOf(false) }
    var loaderMenu by remember { mutableStateOf(false) }
    var loaderVersionMenu by remember { mutableStateOf(false) }
    var invalidName by remember(name) { mutableStateOf<String?>(null) }

    LaunchedEffect(critPack) {
        if (!critPack && standardVersions.isEmpty()) {
            try {
                MinecraftVersions.refreshVersions()
                standardVersions = MinecraftVersions.allVersions.value
                    .filter { it.type == MinecraftVersion.Type.Release }
                    .map { it.version.id }
                    .distinct()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                standardVersions = emptyList()
            }
        }
    }

    LaunchedEffect(selectedMinecraft, critPack) {
        if (selectedMinecraft.isBlank() || critPack) {
            loaderCatalog = InstanceLoaderCatalog()
            loaderLoading = false
        } else {
            loaderLoading = true
            try {
                val fetched = loadInstanceLoaderCatalog(selectedMinecraft)
                loaderCatalog = fetched
                if (selectedLoaderKind !in fetched.availableKinds()) selectedLoaderKind = InstanceLoaderKind.VANILLA
                selectedLoaderVersion = fetched.defaultVersion(selectedLoaderKind).orEmpty()
            } finally {
                loaderLoading = false
            }
        }
    }

    val loaderKinds = loaderCatalog.availableKinds()
    val loaderVersionOptions = if (critPack) emptyList() else loaderCatalog.versionLabels(selectedLoaderKind)
    val selectedGameInfo = if (selectedMinecraft.isBlank()) null else if (critPack) {
        GameDownloadInfo(selectedMinecraft, name, fabric = null)
    } else {
        loaderCatalog.toGameInfo(selectedMinecraft, name, selectedLoaderKind, selectedLoaderVersion)
    }
    val createEnabled = selectedMinecraft.isNotBlank() && !loaderLoading && selectedGameInfo != null &&
        (!critPack || catalog?.forMinecraft(selectedMinecraft) != null)

    AppDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.imePadding().padding(horizontal = 14.dp)
                .widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxDialogHeight),
            shape = MaterialTheme.shapes.extraLarge,
            color = cardColor(false),
            contentColor = onCardColor(),
            tonalElevation = 8.dp
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(painterResource(R.drawable.img_launcher), null, Modifier.size(30.dp), tint = Color.Unspecified)
                    Text(stringResource(R.string.crit_instance_new), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close)) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TypeChoice(
                        modifier = Modifier.weight(1f),
                        selected = critPack,
                        title = stringResource(R.string.crit_instance_type_pack),
                        detail = stringResource(if (catalog?.stale == true) R.string.crit_instance_cached else R.string.crit_instance_type_pack_hint),
                        onClick = { critPack = true }
                    )
                    TypeChoice(
                        modifier = Modifier.weight(1f),
                        selected = !critPack,
                        title = stringResource(R.string.crit_instance_type_standard),
                        detail = stringResource(R.string.crit_instance_type_standard_hint),
                        onClick = { critPack = false }
                    )
                }

                if (critPack && selectedMinecraft.isBlank()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (catalogLoading) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.crit_instance_loading_releases), style = MaterialTheme.typography.bodySmall)
                        } else {
                            val message = when {
                                catalogError == null -> stringResource(R.string.crit_instance_no_versions)
                                catalogError.contains("rate limit", ignoreCase = true) -> stringResource(R.string.crit_instance_rate_limit)
                                else -> catalogError
                            }
                            Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onReloadCatalog) { Text(stringResource(R.string.generic_refresh)) }
                        }
                    }
                    return@Column
                }

                Row(horizontalArrangement = Arrangement.Absolute.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.crit_instance_loader), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        if (critPack) {
                            // The manifest fixes the loader. Keep it readable without advertising a menu.
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painterResource(R.drawable.img_loader_fabric), null, Modifier.size(22.dp), tint = Color.Unspecified)
                                Text(stringResource(R.string.crit_instance_fabric), style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            SelectField(
                                value = if (loaderLoading) context.getString(R.string.generic_loading) else selectedLoaderKind.label,
                                options = loaderKinds.map { it.label },
                                expanded = loaderMenu,
                                enabled = !loaderLoading,
                                onExpandedChange = { loaderMenu = it },
                                onSelected = { label ->
                                    selectedLoaderKind = loaderKinds.first { it.label == label }
                                    selectedLoaderVersion = loaderCatalog.defaultVersion(selectedLoaderKind).orEmpty()
                                }
                            )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.crit_instance_game_version), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        SelectField(
                            value = selectedMinecraft.ifBlank { context.getString(R.string.crit_instance_no_versions) },
                            options = minecraftVersions,
                            expanded = versionMenu,
                            onExpandedChange = { versionMenu = it },
                            onSelected = { preferredVersion = it }
                        )
                    }
                }

                if (!critPack && selectedLoaderKind != InstanceLoaderKind.VANILLA && loaderVersionOptions.isEmpty() && !loaderLoading) {
                    Text(stringResource(R.string.crit_instance_no_loader_versions), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }

                Row(horizontalArrangement = Arrangement.Absolute.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!critPack && selectedLoaderKind != InstanceLoaderKind.VANILLA) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.crit_instance_loader_version, selectedLoaderKind.label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            SelectField(
                                value = selectedLoaderVersion.ifBlank { context.getString(R.string.generic_loading) },
                                options = loaderVersionOptions,
                                expanded = loaderVersionMenu,
                                enabled = !loaderLoading,
                                onExpandedChange = { loaderVersionMenu = it },
                                onSelected = { selectedLoaderVersion = it }
                            )
                        }
                    }
                    OutlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = name,
                        onValueChange = { customName = it },
                        label = { Text(stringResource(R.string.crit_instance_name)) },
                        singleLine = true,
                        isError = invalidName != null
                    )
                }
                invalidName?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.generic_cancel)) }
                    Button(
                        enabled = createEnabled,
                        onClick = {
                            val invalid = com.movtery.zalithlauncher.ui.screens.content.elements.getVersionNameInvalidText(name)
                            if (invalid != null) {
                                invalidName = invalid.toAndroidString(context)
                            } else {
                                val build = if (critPack) catalog?.forMinecraft(selectedMinecraft) ?: return@Button else null
                                onCreate(NewCritInstance(selectedGameInfo ?: return@Button, build))
                            }
                        }
                    ) { Text(stringResource(R.string.crit_instance_create)) }
                }
            }
        }
    }
}

@Composable
private fun TypeChoice(modifier: Modifier, selected: Boolean, title: String, detail: String, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = if (selected) CritLeaf.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, if (selected) CritLeaf else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Column {
                Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SelectField(
    value: String,
    options: List<String>,
    expanded: Boolean,
    enabled: Boolean = true,
    onExpandedChange: (Boolean) -> Unit,
    onSelected: (String) -> Unit
) {
    Box {
        OutlinedButton(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 9.dp), onClick = { onExpandedChange(true) }, enabled = enabled && options.isNotEmpty()) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_arrow_drop_down_rounded), null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.heightIn(max = 280.dp)
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onSelected(option); onExpandedChange(false) }
                )
            }
        }
    }
}
