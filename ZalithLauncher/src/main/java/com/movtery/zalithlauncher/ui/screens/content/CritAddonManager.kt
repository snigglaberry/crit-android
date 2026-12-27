// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.ui.screens.content

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.nonInteractiveScrollbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.game.critaddons.AddonKind
import com.movtery.zalithlauncher.game.critaddons.AddonProject
import com.movtery.zalithlauncher.game.critaddons.AddonResults
import com.movtery.zalithlauncher.game.critaddons.CritAddons
import com.movtery.zalithlauncher.game.download.addon.platform.Platform
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.version.installed.VersionsManager
import com.movtery.zalithlauncher.ui.components.AppDialog
import com.movtery.zalithlauncher.ui.components.SmallOutlinedEditField
import com.movtery.zalithlauncher.ui.screens.content.download.addon.elements.AddonIcon
import com.movtery.zalithlauncher.ui.screens.content.download.addon.elements.getDrawable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Pine = Color(0xFF0C231E)
private val Spruce = Color(0xFF193D33)
private val Leaf = Color(0xFF5DBB3A)
private val Mint = Color(0xFFA5E590)
private val Mist = Color(0xFFC2D8CE)
private val Warning = Color(0xFFFFB4A9)
private val FieldShape = RoundedCornerShape(10.dp)

// Keep the destination shown in the dialog even if the launcher refreshes its current version.
private data class AddonSelection(val project: AddonProject, val kind: AddonKind, val version: Version?)

@Composable
internal fun CritAddonManager() {
    val versions by VersionsManager.versions.collectAsStateWithLifecycle()
    val current by VersionsManager.currentVersion.collectAsStateWithLifecycle()
    val refreshing by VersionsManager.isRefreshing.collectAsStateWithLifecycle()
    val instances by key(versions) {
        produceState<List<Version>?>(null) {
            value = withContext(Dispatchers.IO) { versions.filter(Version::isValid) }
        }
    }
    val loading = refreshing || instances == null
    val options = instances.orEmpty()
    var instanceName by rememberSaveable { mutableStateOf<String?>(null) }
    val preferred = instanceName ?: current?.getVersionName()
    val target = options.firstOrNull { it.getVersionName() == preferred }
        ?: current?.takeIf { it in options } ?: options.firstOrNull()

    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(AddonKind.MOD) }
    var source by rememberSaveable { mutableStateOf(Platform.MODRINTH) }
    var page by rememberSaveable(query, kind, preferred, source) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf<AddonSelection?>(null) }
    val focus = LocalFocusManager.current

    LaunchedEffect(input) {
        if (input.isNotBlank()) delay(350)
        query = input.trim()
    }
    val result = if (loading) null else rememberSearchResult(query, kind, target, page, source, retry)
    val projects = result?.getOrNull()?.projects
    val hasNext = result?.getOrNull()?.hasNext == true

    Surface(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp), color = Pine.copy(alpha = 0.95f), contentColor = Color.White
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 570.dp && LocalDensity.current.fontScale <= 1.3f
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SourcePicker(source, wide) {
                        source = it
                        query = input.trim()
                    }
                    AddonSearchField(
                        modifier = Modifier.weight(1f), wide = wide, source = source, input = input,
                        onChange = { input = it },
                        onSearch = { query = input.trim(); page = 0 }
                    )
                    InstancePicker(
                        modifier = Modifier.weight(if (wide) 0.66f else 0.8f), wide = wide,
                        versions = options, target = target, loading = loading,
                        onPick = { instanceName = it.getVersionName() }
                    )
                }
            }
            AddonFilters(
                kind = kind, page = page, hasNext = hasNext,
                onKind = { focus.clearFocus(); kind = it },
                onPage = { focus.clearFocus(); page = it }
            )
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                when {
                    result == null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Mint, strokeWidth = 2.dp)
                        Text(if (loading) stringResource(R.string.generic_loading)
                            else stringResource(R.string.crit_addons_searching, source.displayName))
                    }
                    projects == null -> GalleryMessage(
                        title = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.crit_addons_search_failed, source.displayName),
                        action = stringResource(R.string.generic_retry), onClick = { retry++ }
                    )
                    projects.isEmpty() && page > 0 && !hasNext -> GalleryMessage(
                        title = stringResource(R.string.crit_addons_end),
                        action = stringResource(R.string.download_addon_result_previous_page), onClick = { page-- }
                    )
                    projects.isEmpty() -> GalleryMessage(
                        title = stringResource(R.string.crit_addons_empty),
                        detail = stringResource(R.string.crit_addons_empty_hint),
                        action = if (input.isNotEmpty()) stringResource(R.string.generic_clear) else null,
                        onClick = { input = "" }
                    )
                    else -> ProjectGrid(projects, canDownload = target != null) { project ->
                        focus.clearFocus()
                        selection = AddonSelection(project, kind, target)
                    }
                }
            }
        }
    }
    selection?.let { DownloadDialog(it, onDismiss = { selection = null }) }
}

@Composable
private fun rememberSearchResult(
    query: String, kind: AddonKind, target: Version?, page: Int, source: Platform, retry: Int
): Result<AddonResults>? = key(query, kind, target, page, source, retry) {
    // A new request starts with an empty grid so stale hits cannot be installed into a new target.
    val result by produceState<Result<AddonResults>?>(null) {
        value = try {
            Result.success(CritAddons.search(query, kind, target, page * CritAddons.PAGE_SIZE, source))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    result
}

@Composable
private fun SourcePicker(source: Platform, wide: Boolean, onPick: (Platform) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box {
        Row(
            Modifier.heightIn(min = 44.dp).clip(FieldShape).background(Spruce)
                .border(1.dp, Leaf.copy(alpha = 0.6f), FieldShape)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.crit_addons_choose_source)) {
                    focus.clearFocus()
                    expanded = true
                }
                .padding(horizontal = if (wide) 9.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (wide) 6.dp else 2.dp)
        ) {
            Image(painterResource(source.getDrawable()), if (wide) null else source.displayName, Modifier.size(24.dp))
            if (wide) Text(source.displayName, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            Icon(painterResource(R.drawable.ic_keyboard_arrow_down), null, Modifier.size(18.dp), tint = Mist)
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            shape = FieldShape, containerColor = Spruce
        ) {
            listOf(Platform.MODRINTH, Platform.CURSEFORGE).forEach { option ->
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = option == source },
                    text = { Text(option.displayName, color = Color.White) },
                    leadingIcon = { Image(painterResource(option.getDrawable()), null, Modifier.size(24.dp)) },
                    trailingIcon = {
                        if (option == source) Icon(painterResource(R.drawable.ic_check), null, tint = Mint)
                    },
                    onClick = { expanded = false; onPick(option) }
                )
            }
        }
    }
}

@Composable
private fun AddonSearchField(
    modifier: Modifier, wide: Boolean, source: Platform, input: String, onChange: (String) -> Unit, onSearch: () -> Unit
) {
    val label = stringResource(R.string.crit_addons_search, source.displayName)
    SmallOutlinedEditField(
        modifier = modifier.heightIn(min = 44.dp).background(Spruce, FieldShape)
            .semantics { contentDescription = label },
        value = input, onValueChange = onChange, singleLine = true, shape = FieldShape,
        textStyle = MaterialTheme.typography.bodyMedium, contentColor = Color.White,
        cursorBrush = SolidColor(Mint),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Leaf, unfocusedBorderColor = Mist.copy(alpha = 0.25f)
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        leadingIcon = {
            if (wide) Icon(
                painterResource(R.drawable.ic_search), null,
                Modifier.padding(top = 8.dp, bottom = 8.dp, end = 8.dp).size(20.dp), tint = Mist
            )
        },
        placeholder = {
            Text(
                if (wide) stringResource(R.string.crit_addons_search_projects) else label,
                color = Mist, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = {
            if (input.isNotEmpty()) {
                IconButton(modifier = Modifier.size(36.dp), onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_clear), tint = Mist)
                }
            }
        }
    )
}

@Composable
private fun InstancePicker(
    modifier: Modifier, wide: Boolean, versions: List<Version>, target: Version?, loading: Boolean,
    onPick: (Version) -> Unit
) {
    var expanded by remember(versions) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(FieldShape).background(Spruce)
                .border(1.dp, Leaf.copy(alpha = 0.6f), FieldShape)
                .clickable(
                    enabled = !loading && versions.isNotEmpty(), role = Role.Button,
                    onClickLabel = stringResource(R.string.crit_addons_choose_instance)
                ) { focus.clearFocus(); expanded = true }
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (wide) Icon(painterResource(R.drawable.ic_dashboard_filled), null, Modifier.size(20.dp), tint = Mint)
            if (loading) {
                Text(stringResource(R.string.generic_loading), style = MaterialTheme.typography.bodySmall)
            } else {
                InstanceLabel(target, Modifier.weight(1f))
                if (target != null) Icon(painterResource(R.drawable.ic_keyboard_arrow_down), null, tint = Mist)
            }
        }
        DropdownMenu(
            expanded = expanded && !loading, onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 200.dp, max = 320.dp).heightIn(max = 240.dp),
            shape = FieldShape, containerColor = Spruce
        ) {
            versions.forEach { version ->
                DropdownMenuItem(
                    text = { InstanceLabel(version) },
                    trailingIcon = {
                        if (version == target) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.crit_instance_selected), tint = Mint)
                    },
                    onClick = { expanded = false; onPick(version) }
                )
            }
        }
    }
}

@Composable
private fun InstanceLabel(version: Version?, modifier: Modifier = Modifier) {
    val info = version?.getVersionInfo()
    val loader = info?.primaryLoader?.loader?.displayName ?: stringResource(R.string.crit_instance_vanilla)
    Column(modifier) {
        Text(
            version?.getVersionName() ?: stringResource(R.string.crit_addons_no_instance),
            color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            if (info == null) stringResource(R.string.crit_addons_browsing) else "$loader ${info.minecraftVersion}",
            color = Mist, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AddonFilters(
    kind: AddonKind, page: Int, hasNext: Boolean, onKind: (AddonKind) -> Unit, onPage: (Int) -> Unit
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AddonKind.entries.forEach { option ->
                val (label, icon) = when (option) {
                    AddonKind.MOD -> R.string.mods_manage to R.drawable.ic_extension_outlined
                    AddonKind.MODPACK -> R.string.crit_addons_modpacks to R.drawable.ic_package_2_outlined
                    AddonKind.RESOURCE_PACK -> R.string.crit_addons_resource_packs to R.drawable.ic_format_paint_outlined
                    AddonKind.SHADER -> R.string.crit_addons_shaders to R.drawable.ic_lightbulb
                }
                val selected = option == kind
                Row(
                    Modifier.clip(FieldShape).background(if (selected) Leaf else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onKind(option) })
                        .heightIn(min = 36.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(painterResource(icon), null, Modifier.size(17.dp), tint = if (selected) Pine else Mint)
                    Text(stringResource(label), color = if (selected) Pine else Color.White,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        IconButton(onClick = { onPage(page - 1) }, enabled = page > 0, modifier = Modifier.size(40.dp)) {
            Icon(painterResource(R.drawable.ic_keyboard_arrow_left), stringResource(R.string.download_addon_result_previous_page))
        }
        Text(stringResource(R.string.crit_addons_page, page + 1), color = Mist, style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { onPage(page + 1) }, enabled = hasNext, modifier = Modifier.size(40.dp)) {
            Icon(painterResource(R.drawable.ic_keyboard_arrow_right), stringResource(R.string.download_addon_result_next_page))
        }
    }
}

@Composable
private fun ProjectGrid(projects: List<AddonProject>, canDownload: Boolean, onSelect: (AddonProject) -> Unit) {
    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(232.dp), state = grid,
        modifier = Modifier.fillMaxSize().nonInteractiveScrollbar(
            state = grid.scrollIndicatorState!!, orientation = Orientation.Vertical
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(projects, key = { "${it.source.name}:${it.id}" }) { project ->
            val available = canDownload && project.downloadable
            Column(
                Modifier.clip(FieldShape).background(Spruce).clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (available) R.string.generic_download else R.string.generic_view),
                    onClick = { onSelect(project) }
                ).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                ProjectHeading(project) {
                    Icon(painterResource(if (available) R.drawable.ic_download_2_outlined else R.drawable.ic_info_outlined),
                        null, Modifier.size(20.dp), tint = Mint)
                }
                Text(
                    project.description, color = Mist, fontSize = 12.sp, lineHeight = 16.sp,
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ProjectHeading(project: AddonProject, expanded: Boolean = false, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AddonIcon(
            modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Pine),
            size = if (expanded) 48.dp else 40.dp, iconUrl = project.icon
        )
        Column(Modifier.weight(1f)) {
            Text(
                project.title, color = Color.White, fontWeight = FontWeight.Bold,
                style = if (expanded) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis
            )
            if (project.author.isNotBlank()) {
                Text(stringResource(R.string.crit_addons_by, project.author), color = Mint,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
private fun GalleryMessage(title: String, detail: String? = null, action: String?, onClick: () -> Unit) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!detail.isNullOrBlank()) {
            Text(detail, color = Mist, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (action != null) {
            Button(onClick = onClick, shape = FieldShape, colors = ButtonDefaults.buttonColors(Leaf, Pine)) {
                Text(action)
            }
        }
    }
}

@Composable
private fun DownloadDialog(selection: AddonSelection, onDismiss: () -> Unit) {
    val (project, kind, version) = selection
    val scope = rememberCoroutineScope()
    val updates = remember { MutableStateFlow("") }
    val progress by updates.collectAsStateWithLifecycle()
    var task by remember { mutableStateOf<Job?>(null) }
    var installed by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.crit_addons_download_failed)

    fun download(dependencies: Boolean) {
        if (version == null || task != null || installed != null) return
        error = null
        updates.value = ""
        task = scope.launch {
            try {
                installed = withContext(Dispatchers.IO) {
                    CritAddons.install(project, kind, version, dependencies) { updates.value = it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: failed
            } finally {
                task = null
            }
        }
    }

    val busy = task != null
    AppDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, dismissOnBackPress = !busy, dismissOnClickOutside = !busy
        )
    ) {
        Surface(
            Modifier.padding(12.dp).widthIn(max = 472.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp), color = Pine, contentColor = Color.White
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProjectHeading(project, expanded = true) {
                    if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = Mint, strokeWidth = 2.dp)
                    else IconButton(onClick = onDismiss) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close))
                    }
                }
                if (!busy && installed == null && error == null && project.description.isNotBlank()) {
                    Text(project.description, color = Mist, style = MaterialTheme.typography.bodyMedium)
                }
                if (!project.downloadable) {
                    Text(stringResource(R.string.crit_addons_unavailable, project.source.displayName), color = Mist)
                    return@Column
                }
                if (version == null) {
                    Text(
                        stringResource(R.string.crit_addons_create_instance,
                            stringResource(R.string.page_title_version_list), stringResource(R.string.crit_instance_new)),
                        color = Mint
                    )
                    return@Column
                }
                Text(
                    stringResource(R.string.crit_addons_destination, version.getVersionName()),
                    color = Mint, style = MaterialTheme.typography.titleSmall
                )
                val count = installed
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            progress.ifBlank { stringResource(R.string.crit_addons_preparing) },
                            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(onClick = { task?.cancel() }, shape = FieldShape, border = BorderStroke(1.dp, Mist)) {
                            Text(stringResource(R.string.generic_cancel), color = Mist)
                        }
                    }
                    count != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_check), null, tint = Mint)
                        Text(
                            if (count == 0) stringResource(R.string.crit_addons_already_installed)
                            else pluralStringResource(R.plurals.crit_addons_installed, count, count),
                            Modifier.weight(1f)
                        )
                        Button(onClick = onDismiss, shape = FieldShape, colors = ButtonDefaults.buttonColors(Leaf, Pine)) {
                            Text(stringResource(R.string.generic_done))
                        }
                    }
                    else -> {
                        error?.let { Text(it, color = Warning, style = MaterialTheme.typography.bodyMedium) }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            OutlinedButton(onClick = { download(false) }, shape = FieldShape, border = BorderStroke(1.dp, Mint)) {
                                Text(stringResource(R.string.generic_download), color = Mint)
                            }
                            Button(onClick = { download(true) }, shape = FieldShape, colors = ButtonDefaults.buttonColors(Leaf, Pine)) {
                                Text(stringResource(R.string.crit_addons_with_dependencies))
                            }
                        }
                    }
                }
            }
        }
    }
}
