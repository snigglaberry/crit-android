// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.addons.modloader.ModLoader
import com.movtery.zalithlauncher.game.download.addon.platform.Platform
import com.movtery.zalithlauncher.game.download.addon.platform.PlatformClasses
import com.movtery.zalithlauncher.game.download.addon.platform.PlatformSearchFilter
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CURSEFORGE_MAX_PAGINATION_RESULTS
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CurseForgeSearcher
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.getSHA1
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.isApproved
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.ModrinthSearcher
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthModLoaderCategory
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthSide
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.version.installed.VersionInfo
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jackhuang.hmcl.util.DigestUtils

enum class AddonKind { MOD, MODPACK, RESOURCE_PACK, SHADER }

data class AddonProject(
    val id: String,
    val title: String,
    val description: String,
    val icon: String?,
    val author: String,
    val source: Platform,
    val downloadable: Boolean = true
)

data class AddonResults(val projects: List<AddonProject>, val hasNext: Boolean)

object CritAddons {
    const val PAGE_SIZE = 20
    private val modrinth = ModrinthSearcher()
    private val curseForge = CurseForgeSearcher()
    private val installLock = Mutex()

    suspend fun search(
        query: String, kind: AddonKind, version: Version?, offset: Int, source: Platform = Platform.MODRINTH
    ): AddonResults = withContext(Dispatchers.IO) {
        addonStep("Could not search ${source.displayName}. Check your connection and try again.") {
            val target = version?.getVersionInfo()?.let(::AddonTarget)
            val filter = kind.searchFilter(target, offset, source)
            when (source) {
                Platform.MODRINTH -> {
                    val result = modrinth.searchAddons(query.trim(), filter, kind.platform)
                    val projects = result.hits.map { hit ->
                        AddonProject(
                            hit.projectId, hit.title ?: hit.slug ?: hit.projectId,
                            hit.description.orEmpty(), hit.iconUrl, hit.author, source
                        )
                    }
                    AddonResults(projects, projects.size == PAGE_SIZE && offset + PAGE_SIZE < result.totalHits)
                }
                Platform.CURSEFORGE -> {
                    val result = curseForge.searchAddons(query.trim(), filter, kind.platform)
                    val projects = result.data.filter {
                        it.id > 0 && it.gameId == MINECRAFT_GAME_ID && it.classId == kind.platform.curseforge.classID && it.isApproved()
                    }.distinctBy { it.id }.map { hit ->
                        AddonProject(
                            hit.id.toString(), hit.name, hit.summary, hit.logo?.url,
                            hit.authors.joinToString(", ") { it.name }, source,
                            downloadable = hit.isAvailable && hit.allowModDistribution != false
                        )
                    }
                    val next = offset + PAGE_SIZE
                    AddonResults(projects, result.pagination.resultCount == PAGE_SIZE &&
                        next < result.pagination.totalCount && next < CURSEFORGE_MAX_PAGINATION_RESULTS)
                }
            }
        }
    }

    /** Returns the number of new files, excluding reused files and the pack archive. */
    suspend fun install(
        project: AddonProject,
        kind: AddonKind,
        version: Version,
        dependencies: Boolean,
        progress: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        installLock.withLock {
            addonStep("Cannot install files in this instance. Check storage and permissions.") {
                checkAddon(project.downloadable, "This project is unavailable for download through ${project.source.displayName}.")
                val root = version.installRoot()
                val info = version.getVersionInfo() ?: throw AddonFailure("Unknown Minecraft version.")
                val target = AddonTarget(info)
                checkAddon(target.minecraft.isNotBlank(), "Unknown Minecraft version.")
                progress("Finding a compatible version of ${project.title}…")
                val localMods by lazy { root.resolve("mods").listFiles().orEmpty().associateBy { it.name } }
                fun installed(name: String?, size: Long, algorithm: String, hash: String?): Boolean {
                    if (name == null || hash == null) return false
                    val existing = localMods[name] ?: return false
                    return existing.isFile && existing.length() == size &&
                        hash.equals(DigestUtils.digestToString(algorithm, existing.toPath()), true)
                }
                val addons = addonStep("Could not resolve versions on ${project.source.displayName}. Try again.") {
                    when (project.source) {
                        Platform.MODRINTH -> AddonResolver(
                            target = target,
                            versions = { id, type ->
                                modrinth.getProjectVersions(
                                    projectID = id,
                                    loaders = target.loaderFor(type)?.let { listOf(it.facetValue()) },
                                    gameVersions = listOf(target.minecraft)
                                )
                            },
                            pinned = modrinth::getVersion,
                            dependencyKind = { id ->
                                val dependency = modrinth.getProject(id)
                                checkAddon(dependency.id == id && dependency.clientSide != ModrinthSide.UNSUPPORTED,
                                    "A required dependency is unavailable on the client.")
                                progress("Resolving ${dependency.title}…")
                                AddonKind.entries.firstOrNull { it.platform.modrinth?.facetValue() == dependency.projectType }
                                    ?: throw AddonFailure("Unsupported dependency type: ${dependency.projectType}.")
                            },
                            installedMod = { installed(it.fileName, it.size, "SHA-512", it.hashes.sha512) }
                        ).resolve(project.id, kind, dependencies)
                        Platform.CURSEFORGE -> resolveCurseForge(
                            curseForge, project, kind, target, dependencies,
                            installedMod = { installed(it.fileName, it.fileLength, "SHA-1", it.getSHA1()) },
                            progress = progress
                        )
                    }
                }
                installAddons(root, target, addons, progress)
            }
        }
    }
}

internal val AddonKind.platform: PlatformClasses
    get() = when (this) {
        AddonKind.MOD -> PlatformClasses.MOD
        AddonKind.MODPACK -> PlatformClasses.MOD_PACK
        AddonKind.RESOURCE_PACK -> PlatformClasses.RESOURCE_PACK
        AddonKind.SHADER -> PlatformClasses.SHADERS
    }

internal fun AddonKind.searchFilter(target: AddonTarget?, offset: Int, source: Platform = Platform.MODRINTH) = PlatformSearchFilter(
    gameVersion = target?.minecraft.orEmpty(),
    modloader = when (source) {
        Platform.MODRINTH -> target?.loaderFor(this)
        Platform.CURSEFORGE -> target?.curseForgeLoaderFor(this)
    },
    index = offset.coerceAtLeast(0),
    limit = CritAddons.PAGE_SIZE
)

internal data class AddonTarget(
    val minecraft: String,
    val loader: ModrinthModLoaderCategory?,
    val loaderVersion: String?
) {
    constructor(info: VersionInfo) : this(
        info.minecraftVersion,
        when (info.primaryLoader?.loader) {
            ModLoader.FABRIC -> ModrinthModLoaderCategory.FABRIC
            ModLoader.LEGACY_FABRIC -> ModrinthModLoaderCategory.LEGACY_FABRIC
            ModLoader.BABRIC -> ModrinthModLoaderCategory.BABRIC
            ModLoader.QUILT -> ModrinthModLoaderCategory.QUILT
            ModLoader.FORGE -> ModrinthModLoaderCategory.FORGE
            ModLoader.NEOFORGE -> ModrinthModLoaderCategory.NEOFORGE
            ModLoader.LITE_LOADER -> ModrinthModLoaderCategory.LITELOADER
            else -> null
        },
        info.primaryLoader?.version
    )

    fun loaderFor(kind: AddonKind) = loader.takeIf { kind == AddonKind.MOD || kind == AddonKind.MODPACK }
}

private fun Version.installRoot(): File {
    checkAddon(isValid(), "Select a valid instance first.")
    val dir = getGameDir()
    val root = dir.canonicalFile
    checkAddon(root == getVersionPath().canonicalFile, "Enable version isolation before installing add-ons.")
    checkAddon(root.isDirectory && !Files.isSymbolicLink(dir.toPath()) &&
        root.parentFile == File(getVersionsFolder()).canonicalFile && root.name == getVersionName(),
        "Invalid instance directory.")
    return root
}

internal class AddonFailure(message: String, cause: Throwable? = null) : IOException(message, cause)

internal fun checkAddon(condition: Boolean, message: String) {
    if (!condition) throw AddonFailure(message)
}

internal inline fun <T> addonStep(message: String, block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: AddonFailure) {
    throw e
} catch (e: Exception) {
    throw AddonFailure(message, e)
}
