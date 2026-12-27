// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.PlatformDependencyType
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CURSEFORGE_MAX_PAGE_SIZE
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CURSEFORGE_MAX_PAGINATION_RESULTS
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CurseForgeSearcher
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeData
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeFile
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeModLoader
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.isApproved
import com.movtery.zalithlauncher.utils.string.parseInstantOrNull
import java.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val MINECRAFT_GAME_ID = 432

private fun curseForgeLoader(tag: String) = CurseForgeModLoader.entries.firstOrNull { it.apiName.equals(tag, true) }

internal fun AddonTarget.curseForgeLoaderFor(kind: AddonKind): CurseForgeModLoader? =
    loaderFor(kind)?.facetValue()?.let(::curseForgeLoader)

internal fun CurseForgeData.requiredKind(projectId: Int): AddonKind {
    checkAddon(id == projectId && gameId == MINECRAFT_GAME_ID && isAvailable && isApproved() &&
        allowModDistribution != false, "A required CurseForge project is unavailable: $projectId.")
    return AddonKind.entries.firstOrNull { it != AddonKind.MODPACK && it.platform.curseforge.classID == classId }
        ?: throw AddonFailure("Unsupported CurseForge dependency: $name.")
}

internal suspend fun resolveCurseForge(
    api: CurseForgeSearcher,
    project: AddonProject,
    kind: AddonKind,
    target: AddonTarget,
    dependencies: Boolean,
    installedMod: (CurseForgeFile) -> Boolean,
    progress: (String) -> Unit
): List<ResolvedAddon> {
    val root = project.id.toIntOrNull()?.takeIf { it > 0 } ?: throw AddonFailure("Invalid CurseForge project ID.")
    val pending = linkedSetOf(root)
    val selected = linkedMapOf<Int, ResolvedAddon>()
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val id = pending.first().also { pending.remove(it) }
        val type = if (id == root) kind else {
            val data = api.getProject(id.toString()).data
            progress("Resolving ${data.name}…")
            data.requiredKind(id)
        }
        val reuse = installedMod.takeIf { id != root && type == AddonKind.MOD }
        val (file, addon) = api.selectFile(id, type, target, reuse)
        selected[id] = addon
        if (!dependencies || type == AddonKind.MODPACK) continue
        for (dependency in file.dependencies) {
            if (dependency.relationType != PlatformDependencyType.REQUIRED) continue
            val child = dependency.modId
            checkAddon(child > 0, "Invalid CurseForge dependency ID.")
            if (child !in selected) pending.add(child)
            checkAddon(pending.size + selected.size <= 128, "Too many required dependencies.")
        }
    }
    return selected.values.toList()
}

private suspend fun CurseForgeSearcher.selectFile(
    id: Int,
    kind: AddonKind,
    target: AddonTarget,
    installedMod: ((CurseForgeFile) -> Boolean)?
): Pair<CurseForgeFile, ResolvedAddon> {
    val loader = target.curseForgeLoaderFor(kind)
    if (kind == AddonKind.MOD || kind == AddonKind.MODPACK && target.loader != null) {
        checkAddon(loader != null, "Select an instance with a supported mod loader.")
    }
    var fallback: Pair<CurseForgeFile, ResolvedAddon>? = null
    var index = 0
    while (index < CURSEFORGE_MAX_PAGINATION_RESULTS) {
        currentCoroutineContext().ensureActive()
        val page = getVersions(
            projectID = id.toString(), gameVersion = target.minecraft, modLoader = loader, index = index,
            pageSize = minOf(CURSEFORGE_MAX_PAGE_SIZE, CURSEFORGE_MAX_PAGINATION_RESULTS - index)
        )
        if (page.data.isEmpty() || page.pagination.index != index) break
        for (file in page.data.sortedByDescending { parseInstantOrNull(it.fileDate) ?: Instant.MIN }) {
            if (file.modId != id || target.minecraft !in file.gameVersions || !file.compatible(kind, loader)) continue
            val addon = try {
                file.toResolvedAddon(kind)
            } catch (_: AddonFailure) {
                continue // An older file may have valid download metadata.
            }
            if (installedMod == null || installedMod(file)) return file to addon
            if (fallback == null) fallback = file to addon
        }
        index += page.data.size
        if (index >= page.pagination.totalCount) break
    }
    return fallback ?: throw AddonFailure("No compatible CurseForge download for Minecraft ${target.minecraft}" +
        (loader?.let { " (${it.apiName})" } ?: "") + ".")
}

internal fun CurseForgeFile.compatible(kind: AddonKind, loader: CurseForgeModLoader?, pinned: Boolean = false): Boolean {
    val name = fileName ?: return false
    if (id <= 0 || gameId != MINECRAFT_GAME_ID || !isAvailable ||
        isServerPack == true || isEarlyAccessContent == true) return false
    if (gameVersions.any { it.equals("Server", true) } && gameVersions.none { it.equals("Client", true) }) return false
    when (kind) {
        AddonKind.MOD -> if (!name.endsWith(".jar", true) &&
            !(loader == CurseForgeModLoader.LITE_LOADER && name.endsWith(".litemod", true))) return false
        AddonKind.MODPACK -> if (!name.endsWith(".zip", true) || exposeAsAlternative == true ||
            (parentProjectFileId ?: 0) != 0) return false
        AddonKind.RESOURCE_PACK, AddonKind.SHADER -> return name.endsWith(".zip", true)
    }
    val loaders = gameVersions.mapNotNull(::curseForgeLoader)
    // Older pack indexes can omit loader tags. The exact manifest still has to match.
    if (loaders.isEmpty()) return kind == AddonKind.MODPACK || (pinned && loader != null)
    if (loader == null) return false
    return loader in loaders || CurseForgeModLoader.ANY in loaders
}
