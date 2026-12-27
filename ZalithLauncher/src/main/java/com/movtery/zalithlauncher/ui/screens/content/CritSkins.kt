// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.ui.screens.content

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.getFileName
import com.movtery.zalithlauncher.game.account.Account
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.account.isMicrosoftAccount
import com.movtery.zalithlauncher.game.account.isReloginRequired
import com.movtery.zalithlauncher.game.account.wardrobe.shared.WardrobeApplyStatus
import com.movtery.zalithlauncher.game.account.wardrobe.skin.AccountSkinStore
import com.movtery.zalithlauncher.game.account.wardrobe.skin.CritCatalogSkin
import com.movtery.zalithlauncher.game.account.wardrobe.skin.CritSkinCatalog
import com.movtery.zalithlauncher.game.account.wardrobe.skin.DefaultSkins
import com.movtery.zalithlauncher.game.account.wardrobe.skin.InvalidSkinException
import com.movtery.zalithlauncher.game.account.wardrobe.skin.SkinModelType
import com.movtery.zalithlauncher.game.account.wardrobe.skin.WardrobeImportType
import com.movtery.zalithlauncher.game.account.wardrobe.skin.readCritSkinPng
import com.movtery.zalithlauncher.game.account.wardrobe.skin.toArmModel
import com.movtery.zalithlauncher.game.account.wardrobe.skin.toSkinModelType
import com.movtery.zalithlauncher.ui.components.AppDialog
import com.movtery.zalithlauncher.ui.components.LocalImage
import com.movtery.zalithlauncher.ui.components.PetModelView
import com.movtery.zalithlauncher.ui.components.SimpleAlertDialog
import com.movtery.zalithlauncher.ui.components.SmallOutlinedEditField
import com.movtery.zalithlauncher.ui.components.rememberLocalImageModel
import com.movtery.zalithlauncher.ui.screens.content.account.WARDROBE_RENDER_MIN_WIDTH_PX
import com.movtery.zalithlauncher.ui.screens.content.account.WardrobeGroup
import com.movtery.zalithlauncher.ui.screens.content.account.WardrobeSlot
import com.movtery.zalithlauncher.ui.screens.content.account.WardrobeThumbnailRenderer
import com.movtery.zalithlauncher.ui.screens.content.account.WardrobeThumbnailSpec
import com.movtery.zalithlauncher.ui.screens.content.account.canApplyWardrobeSlot
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Pine = Color(0xFF0C231E)
private val Fern = Color(0xFF1D4035)
private val Leaf = Color(0xFF5DBB3A)
private val Mint = Color(0xFFAFE99A)
private val Mist = Color(0xFFE8F0DC)
private val Panel = RoundedCornerShape(16.dp)
private val Control = RoundedCornerShape(9.dp)

private data class GallerySkin(
    val name: String,
    val local: WardrobeSlot? = null,
    val remote: CritCatalogSkin? = null
) {
    val key = local?.id ?: requireNotNull(remote).path
}

private inline fun <T> skinResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

private class SkinGallery(private val app: Context) : ViewModel() {
    val catalog = CritSkinCatalog(File(app.cacheDir, "crit_skins"))
    val renderer = WardrobeThumbnailRenderer(app)
    // The shared wardrobe indexes PNGs by content. Keep the original display names separately.
    private val names = app.getSharedPreferences("crit_skin_names", Context.MODE_PRIVATE)
    var library by mutableStateOf<Result<List<GallerySkin>>?>(null)
    var online by mutableStateOf<Result<List<GallerySkin>>?>(null)
    var browsingCatalog by mutableStateOf(false)
    var loadingCatalog by mutableStateOf(false)
    var query by mutableStateOf("")
    var selection by mutableStateOf<String?>(null)
    var scrollTo by mutableStateOf<String?>(null)
    var libraryReload by mutableIntStateOf(0)
    var previewReload by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<Int?>(null)

    suspend fun loadLibrary(account: Account?) {
        library = skinResult {
            withContext(Dispatchers.IO) {
                val active = account?.let { skinResult { AccountSkinStore.currentSkin(it) }.getOrNull()?.hash }
                val personal = AccountSkinStore.listLibrary().mapIndexed { index, entry ->
                    val name = names.getString(entry.sha256, null) ?: app.getString(R.string.crit_skins_unnamed, index + 1)
                    GallerySkin(name, local = WardrobeSlot(
                        id = entry.sha256, sha256 = entry.sha256, model = entry.config.model.toSkinModelType(),
                        group = WardrobeGroup.LIBRARY, file = entry.skinFile, hd = entry.config.hd,
                        inUse = active == entry.sha256
                    ))
                }
                val defaults = DefaultSkins.slots.map { skin ->
                    val model = AccountSkinStore.defaultSkinModel(skin)
                    val variant = skin.variantFor(model)
                    GallerySkin(skin.id.replaceFirstChar { it.titlecase() }, local = WardrobeSlot(
                        id = "default:${skin.id}", sha256 = variant.sha256, model = model,
                        group = WardrobeGroup.DEFAULT, assetPath = variant.assetPath, inUse = active == variant.sha256
                    ))
                }
                (personal + defaults).sortedByDescending { it.local?.inUse == true }
            }
        }
    }

    fun showCatalog(show: Boolean) {
        browsingCatalog = show
        query = ""
        selection = null
        if (show && online == null) loadCatalog(force = false)
    }

    fun loadCatalog(force: Boolean = true) {
        if (loadingCatalog) return
        loadingCatalog = true
        viewModelScope.launch {
            try {
                online = skinResult {
                    val index = catalog.index(force)
                    if (index.stale) toast(app.getString(R.string.crit_skins_stale))
                    index.skins.map { GallerySkin(it.name, remote = it) }
                }
                previewReload++
            } finally {
                loadingCatalog = false
            }
        }
    }

    fun pick(uri: Uri) = change(R.string.crit_skins_import_error) {
        val (name, png) = withContext(Dispatchers.IO) {
            val name = app.getFileName(uri)?.substringAfterLast('/')?.substringBeforeLast('.')
                ?.filterNot { it.isISOControl() }?.trim()?.take(100).orEmpty()
            val png = requireNotNull(app.contentResolver.openInputStream(uri)).readCritSkinPng()
            name to png
        }
        save(name, png, openLibrary = true)
    }

    fun importSkin(name: String, png: ByteArray) = change(R.string.crit_skins_import_error) {
        save(name, png, openLibrary = false)
    }

    private suspend fun save(name: String, png: ByteArray, openLibrary: Boolean) {
        val result = AccountSkinStore.importSkin(png)
        val entry = result.entry
        if (name.isNotBlank() && !names.contains(entry.sha256)) {
            names.edit().putString(entry.sha256, name).apply()
        }
        libraryReload++
        if (openLibrary || entry.defaultSkinId != null) {
            showCatalog(false)
            selection = entry.defaultSkinId?.let { "default:$it" } ?: entry.sha256
            scrollTo = selection
        }
        toast(when {
            result.type == WardrobeImportType.EXISTING_LIBRARY -> app.getString(R.string.wardrobe_duplicate)
            name.isBlank() -> app.getString(R.string.crit_skins_saved)
            else -> app.getString(R.string.crit_skins_imported, name)
        })
    }

    fun apply(account: Account, slot: WardrobeSlot, png: ByteArray) = change(R.string.wardrobe_apply_failed) {
        check(AccountsManager.currentAccountFlow.value?.uniqueUUID == account.uniqueUUID)
        check(canApplyWardrobeSlot(account, slot))
        val result = when {
            slot.group == WardrobeGroup.DEFAULT -> AccountSkinStore.applyDefault(
                account, requireNotNull(DefaultSkins.findByHash(slot.sha256)), slot.model, png
            )
            account.isMicrosoftAccount() -> AccountSkinStore.applyUpload(account, png, slot.model)
            else -> AccountSkinStore.applyLibrary(account, slot.sha256)
        }
        when {
            result.status == WardrobeApplyStatus.REMOTE_APPLIED_LOCAL_SYNC_PENDING ->
                error = R.string.wardrobe_remote_applied_mirror_failed
            account.isMicrosoftAccount() -> toast(app.getString(R.string.account_change_skin_update_toast))
            else -> toast(app.getString(R.string.crit_skins_wearing, account.username))
        }
    }

    private fun change(failure: Int, operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                skinResult { operation() }.onFailure {
                    error = when {
                        it is InvalidSkinException -> R.string.account_change_skin_invalid
                        it.isReloginRequired() -> R.string.account_relogin_microsoft_message
                        else -> failure
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    private fun toast(message: String) = Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun CritSkins() {
    val app = LocalContext.current.applicationContext
    val gallery = viewModel { SkinGallery(app) }
    val account by AccountsManager.currentAccountFlow.collectAsStateWithLifecycle()
    val revision by AccountSkinStore.revision.collectAsStateWithLifecycle()
    LaunchedEffect(account?.uniqueUUID, revision, gallery.libraryReload) { gallery.loadLibrary(account) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(gallery::pick)
    }
    val add: () -> Unit = {
        try {
            picker.launch(arrayOf("image/png"))
        } catch (_: ActivityNotFoundException) {
            gallery.error = R.string.crit_skins_no_picker
        }
    }
    val source = if (gallery.browsingCatalog) gallery.online else gallery.library
    val entries = remember(source, gallery.query) {
        val query = gallery.query.trim()
        source?.getOrNull().orEmpty().filter { it.name.contains(query, ignoreCase = true) }
    }
    val stored = remember(gallery.library) {
        gallery.library?.getOrNull().orEmpty().mapNotNull { it.local }.associateBy { it.sha256 }
    }
    val selected = entries.firstOrNull { it.key == gallery.selection } ?: entries.firstOrNull()
    val preview: @Composable (Modifier, Boolean) -> Unit = { modifier, horizontal ->
        if (selected != null) {
            val resolved = rememberGallerySlot(gallery, selected, stored)
            SkinPreview(modifier, horizontal, gallery, selected.name, resolved, account)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        val previewWidth = (maxWidth * 0.27f).coerceIn(158.dp, 286.dp)
        val previewHeight = (maxHeight * 0.34f).coerceIn(126.dp, 230.dp)
        val compact = maxHeight < 158.dp || (maxWidth < 480.dp && maxHeight < 315.dp)
        var openPreview by remember(compact) { mutableStateOf(false) }
        val grid: @Composable (Modifier) -> Unit = { modifier ->
            SkinBrowser(modifier, gallery, entries, stored, selected, source?.isFailure == true, add) {
                gallery.selection = it
                openPreview = compact
            }
        }
        when {
            compact -> {
                grid(Modifier.fillMaxSize())
                if (openPreview && selected != null) {
                    AppDialog(onDismissRequest = { openPreview = false }) {
                        Box(Modifier.padding(8.dp).width(380.dp).height(218.dp)) {
                            preview(Modifier.fillMaxSize(), true)
                            IconButton(onClick = { openPreview = false }, modifier = Modifier.align(Alignment.TopStart)) {
                                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close), tint = Mist)
                            }
                        }
                    }
                }
            }
            maxWidth >= 480.dp -> Row(
                Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                grid(Modifier.weight(1f).fillMaxHeight())
                preview(Modifier.width(previewWidth).fillMaxHeight(), false)
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                grid(Modifier.weight(1f).fillMaxWidth())
                preview(Modifier.height(previewHeight).fillMaxWidth(), true)
            }
        }
    }

    gallery.error?.let { message ->
        SimpleAlertDialog(
            title = stringResource(R.string.wardrobe_cabinet_skins), text = stringResource(message),
            confirmText = stringResource(R.string.generic_close), onDismiss = { gallery.error = null }
        )
    }
}

/** A catalog entry becomes a wardrobe slot only after its PNG passes the wardrobe validator. */
@Composable
private fun rememberGallerySlot(
    gallery: SkinGallery, item: GallerySkin, stored: Map<String, WardrobeSlot>
): Result<WardrobeSlot>? {
    item.local?.let { return Result.success(it) }
    val remote = requireNotNull(item.remote)
    val resolved by key(remote, gallery.previewReload) {
        produceState<Result<WardrobeSlot>?>(null) {
            value = skinResult {
                val skin = gallery.catalog.texture(remote)
                WardrobeSlot(
                    id = remote.path, sha256 = skin.sha256, model = skin.model,
                    group = WardrobeGroup.ONLINE, file = skin.file, hd = skin.hd
                )
            }
        }
    }
    return resolved?.map { stored[it.sha256] ?: it }
}

@Composable
private fun SkinBrowser(
    modifier: Modifier,
    gallery: SkinGallery,
    entries: List<GallerySkin>,
    stored: Map<String, WardrobeSlot>,
    selected: GallerySkin?,
    failed: Boolean,
    add: () -> Unit,
    onSelect: (String) -> Unit
) {
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    val online = gallery.browsingCatalog
    val loading = if (online) gallery.loadingCatalog else gallery.library == null
    LaunchedEffect(online, gallery.query) { grid.scrollToItem(0) }
    LaunchedEffect(gallery.scrollTo, entries) {
        val index = entries.indexOfFirst { it.key == gallery.scrollTo }
        if (index >= 0) {
            grid.scrollToItem(index)
            gallery.scrollTo = null
        }
    }

    Column(
        modifier.clip(Panel).background(Pine.copy(alpha = 0.94f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SkinTools(gallery, entries.size, add)
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                entries.isNotEmpty() -> {
                    val tileHeight = ((maxHeight - 8.dp) / 2).coerceIn(80.dp, 154.dp)
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (maxWidth < 380.dp) 73.dp else 85.dp),
                        modifier = Modifier.fillMaxSize(), state = grid,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(entries, key = { it.key }) { item ->
                            val resolved = rememberGallerySlot(gallery, item, stored)
                            SkinTile(
                                item, tileHeight, resolved, gallery.renderer, item.key == selected?.key
                            ) {
                                focus.clearFocus()
                                onSelect(item.key)
                            }
                        }
                    }
                }
                loading -> SkinSpinner()
                failed -> SkinMessage(
                    if (online) R.string.crit_skins_catalog_error else R.string.crit_skins_library_error
                ) {
                    if (online) gallery.loadCatalog() else gallery.libraryReload++
                }
                gallery.query.isNotBlank() -> SkinMessage(R.string.crit_skins_no_matches)
                else -> SkinMessage(R.string.crit_skins_empty) { gallery.loadCatalog() }
            }
        }
    }
}

@Composable
private fun SkinTools(gallery: SkinGallery, count: Int, add: () -> Unit) {
    val focus = LocalFocusManager.current
    val online = gallery.browsingCatalog
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val wrap = maxWidth < 425.dp * fontScale
        val icons = maxWidth >= 500.dp * fontScale
        val search: @Composable (Modifier) -> Unit = { modifier ->
            SmallOutlinedEditField(
                modifier = modifier.height(40.dp), value = gallery.query, singleLine = true,
                onValueChange = { gallery.query = it }, shape = Control, contentColor = Mist,
                cursorBrush = SolidColor(Mint), textStyle = MaterialTheme.typography.bodySmall,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Mint, unfocusedBorderColor = Mist.copy(alpha = 0.3f)
                ),
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_search), null, Modifier.padding(end = 5.dp).size(17.dp), tint = Mint)
                },
                placeholder = {
                    Text(stringResource(R.string.crit_skins_search), color = Mist.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                trailingIcon = {
                    if (gallery.query.isNotEmpty()) {
                        IconButton(onClick = { gallery.query = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_clear),
                                Modifier.size(18.dp), tint = Mist)
                        }
                    } else if (count > 0) {
                        Text(count.toString(), color = Mint, style = MaterialTheme.typography.labelMedium)
                    }
                }
            )
            if (online) {
                IconButton(onClick = { gallery.loadCatalog() }, enabled = !gallery.loadingCatalog, modifier = Modifier.size(36.dp)) {
                    if (gallery.loadingCatalog) SkinSpinner()
                    else Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.generic_refresh), Modifier.size(20.dp), tint = Mist)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabWidth = (if (icons) 212.dp else 166.dp) * fontScale
                Row(
                    (if (wrap) Modifier.weight(1f) else Modifier.width(tabWidth)).height(40.dp)
                        .selectableGroup().clip(Control).background(Fern)
                ) {
                    for (catalog in listOf(false, true)) {
                        val active = online == catalog
                        val color = if (active) Pine else Mist
                        Row(
                            Modifier.weight(if (catalog) 1.12f else 1f).fillMaxHeight()
                                .background(if (active) Mint else Color.Transparent)
                                .selectable(active, role = Role.Tab) {
                                    focus.clearFocus()
                                    if (!active) gallery.showCatalog(catalog)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                        ) {
                            if (icons) Icon(
                                painterResource(if (catalog) R.drawable.ic_public else R.drawable.ic_checkroom),
                                null, Modifier.size(17.dp), tint = color
                            )
                            Text(
                                stringResource(if (catalog) R.string.crit_skins_catalog else R.string.crit_skins_mine),
                                color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (!wrap) search(Modifier.weight(1f))
                SkinAction(stringResource(R.string.crit_skins_add_png), R.drawable.ic_add, busy = gallery.busy) {
                    focus.clearFocus()
                    add()
                }
            }
            if (wrap) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { search(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SkinTile(
    item: GallerySkin,
    height: Dp,
    resolved: Result<WardrobeSlot>?,
    renderer: WardrobeThumbnailRenderer,
    selected: Boolean,
    onClick: () -> Unit
) {
    val slot = resolved?.getOrNull()
    val background = if (selected) Color(0xFF325B37) else Fern
    Box(
        Modifier.fillMaxWidth().height(height).clip(Control).background(background)
            .then(if (selected) Modifier.border(2.dp, Leaf, Control) else Modifier)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Column(Modifier.fillMaxSize().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
                when {
                    resolved == null -> SkinSpinner()
                    slot == null -> PreviewUnavailable()
                    else -> key(slot.sha256, slot.model) {
                        val image by produceState<Result<File>?>(null) {
                            value = skinResult {
                                renderer.render(WardrobeThumbnailSpec.Skin(slot), WARDROBE_RENDER_MIN_WIDTH_PX)
                            }
                        }
                        val model = rememberLocalImageModel(image?.getOrNull())
                        when {
                            image == null -> SkinSpinner()
                            model == null -> PreviewUnavailable()
                            else -> LocalImage(
                                model = model, crossfade = false,
                                // Wardrobe stills have a generous transparent margin around the player.
                                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.9f; scaleY = 1.9f }
                            )
                        }
                    }
                }
            }
            Text(
                item.name, Modifier.padding(horizontal = 2.dp), color = if (selected) Mint else Mist,
                fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (slot != null && (slot.inUse || (item.remote != null && slot.group != WardrobeGroup.ONLINE))) {
            Icon(
                painterResource(R.drawable.ic_check),
                stringResource(if (slot.inUse) R.string.crit_skins_active else R.string.crit_skins_saved),
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp)
                    .background(if (slot.inUse) Leaf else Mint, CircleShape).padding(2.dp), tint = Pine
            )
        }
    }
}

@Composable
private fun SkinPreview(
    modifier: Modifier,
    horizontal: Boolean,
    gallery: SkinGallery,
    name: String,
    resolved: Result<WardrobeSlot>?,
    account: Account?
) {
    val app = LocalContext.current.applicationContext
    val slot = resolved?.getOrNull()
    val data by key(slot?.sha256, gallery.previewReload) {
        produceState<Result<ByteArray>?>(null) {
            if (slot != null) value = skinResult { WardrobeThumbnailSpec.Skin(slot).skinBytes(app) }
        }
    }
    val png = data?.getOrNull()
    Box(
        modifier.clip(Panel).background(Pine.copy(alpha = 0.94f)).padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            resolved?.isFailure == true || data?.isFailure == true -> SkinMessage(R.string.crit_skins_preview_error) {
                gallery.previewReload++
            }
            slot == null || png == null -> SkinSpinner()
            else -> {
                val player: @Composable (Modifier) -> Unit = { area ->
                    Box(area.background(Brush.radialGradient(listOf(Fern, Color.Transparent)))) {
                        PetModelView(
                            modifier = Modifier.fillMaxSize(), skin = png, arm = slot.model.toArmModel(),
                            yaw = -0.35f, safeArea = 0.dp, gazeEnabled = false
                        )
                        Icon(
                            painterResource(R.drawable.ic_swipe), stringResource(R.string.crit_skins_rotate),
                            Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp), tint = Mist.copy(alpha = 0.7f)
                        )
                    }
                }
                val details: @Composable () -> Unit = {
                    Text(name, color = Color.White, fontSize = 16.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val arms = stringResource(if (slot.model == SkinModelType.ALEX) {
                        R.string.account_change_skin_arm_slim
                    } else R.string.account_change_skin_arm_wide)
                    val variant = when {
                        slot.group == WardrobeGroup.DEFAULT -> stringResource(R.string.crit_skins_default)
                        slot.hd -> "HD"
                        else -> null
                    }
                    Text(listOfNotNull(variant, arms).joinToString(" · "), color = Mint,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (horizontal) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        player(Modifier.weight(0.42f).fillMaxHeight())
                        Column(Modifier.weight(0.58f), horizontalAlignment = Alignment.CenterHorizontally) {
                            details()
                            SkinDecision(gallery, account, name, slot, png)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        details()
                        player(Modifier.weight(1f).fillMaxWidth())
                        SkinDecision(gallery, account, name, slot, png)
                    }
                }
            }
        }
    }
}

@Composable
private fun SkinDecision(gallery: SkinGallery, account: Account?, name: String, slot: WardrobeSlot, png: ByteArray) {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(40.dp), contentAlignment = Alignment.Center) {
        when {
            slot.group == WardrobeGroup.ONLINE -> SkinAction(
                stringResource(R.string.crit_skins_import), R.drawable.ic_download_2_filled,
                Modifier.fillMaxWidth(), gallery.busy
            ) { gallery.importSkin(name, png) }
            account == null -> SkinHint(stringResource(R.string.crit_skins_choose_account))
            slot.inUse -> SkinHint(stringResource(R.string.crit_skins_wearing, account.username), Mint)
            !canApplyWardrobeSlot(account, slot) -> SkinHint(stringResource(
                if (account.isMicrosoftAccount() && slot.hd) R.string.crit_skins_hd_offline
                else R.string.crit_skins_unsupported
            ))
            else -> {
                var confirm by remember(account.uniqueUUID, slot.sha256) { mutableStateOf(false) }
                SkinAction(
                    stringResource(R.string.crit_skins_apply, account.username), R.drawable.ic_checkroom,
                    Modifier.fillMaxWidth(), gallery.busy
                ) {
                    if (account.isMicrosoftAccount() || slot.hd) confirm = true
                    else gallery.apply(account, slot, png)
                }
                if (confirm) {
                    SimpleAlertDialog(
                        title = stringResource(if (slot.hd) R.string.wardrobe_hd_warning_title else R.string.account_change_skin),
                        text = if (slot.hd) stringResource(R.string.wardrobe_hd_warning_message)
                        else stringResource(R.string.crit_skins_confirm_upload, name, account.username),
                        confirmText = stringResource(R.string.generic_apply),
                        onConfirm = { confirm = false; gallery.apply(account, slot, png) },
                        onDismiss = { confirm = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun SkinAction(
    text: String, icon: Int, modifier: Modifier = Modifier, busy: Boolean = false, onClick: () -> Unit
) {
    Row(
        modifier.height(40.dp).clip(Control).background(Color(0xFF317329))
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .padding(bottom = 3.dp).clip(Control).background(Leaf).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) SkinSpinner(Pine) else Icon(painterResource(icon), null, Modifier.size(18.dp), tint = Pine)
        Text(text, color = Pine, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SkinHint(text: String, color: Color = Mist) {
    Text(text, color = color, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SkinMessage(message: Int, retry: (() -> Unit)? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SkinHint(stringResource(message))
        if (retry != null) SkinAction(stringResource(R.string.generic_retry), R.drawable.ic_refresh, onClick = retry)
    }
}

@Composable
private fun SkinSpinner(color: Color = Mint) {
    CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
}

@Composable
private fun PreviewUnavailable() {
    Icon(painterResource(R.drawable.ic_image_outlined), stringResource(R.string.crit_skins_preview_error),
        Modifier.size(24.dp), tint = Mist.copy(alpha = 0.65f))
}
