// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critclient

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.coroutine.TaskFlowExecutor
import com.movtery.zalithlauncher.coroutine.TaskFlowInfo
import com.movtery.zalithlauncher.coroutine.TaskFlowRegistration
import com.movtery.zalithlauncher.coroutine.TaskFlowType
import com.movtery.zalithlauncher.coroutine.addTask
import com.movtery.zalithlauncher.coroutine.buildPhase
import com.movtery.zalithlauncher.game.addons.modloader.ModLoader
import com.movtery.zalithlauncher.game.addons.modloader.fabriclike.fabric.FabricVersions
import com.movtery.zalithlauncher.game.download.game.GameDownloadInfo
import com.movtery.zalithlauncher.game.download.game.GameInstaller
import com.movtery.zalithlauncher.game.path.getGameHome
import com.movtery.zalithlauncher.game.path.getVersionsHome
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.version.installed.VersionConfig
import com.movtery.zalithlauncher.game.version.installed.VersionFolders
import com.movtery.zalithlauncher.game.version.installed.VersionsManager
import com.movtery.zalithlauncher.path.PathManager
import com.movtery.zalithlauncher.ui.androidText
import com.movtery.zalithlauncher.ui.components.LocalFileRevisions
import com.movtery.zalithlauncher.utils.GSON
import com.movtery.zalithlauncher.utils.file.copyDirectoryContents
import com.movtery.zalithlauncher.utils.logging.Logger
import com.movtery.zalithlauncher.utils.network.downloadFile
import com.movtery.zalithlauncher.utils.network.fetchStringFromUrl
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.io.FileUtils

private const val TAG = "CritClientManager"
private const val RELEASES_URL = "https://api.github.com/repos/snigglaberry/crit-client/releases?per_page=100"
private val ASSET_PATTERN = Regex("^crit-client-(.+)\\.(jar|zip)$")
private val SAFE_VERSION_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

data class CritClientAsset(
    val minecraftVersion: String,
    val name: String,
    val url: String,
    val sha256: String?,
    val size: Long,
    val releaseTag: String,
    val publishedAt: String
)

data class CritClientBuild(
    val minecraftVersion: String,
    val modpack: CritClientAsset,
    val mod: CritClientAsset
)

data class CritClientCatalog(val builds: List<CritClientBuild>, val stale: Boolean = false) {
    fun forMinecraft(version: String): CritClientBuild? = builds.firstOrNull { it.minecraftVersion == version }
}

object CritClientReleases {
    private val lock = Mutex()

    /** Share the GitHub request budget across app restarts. Pull-to-refresh always checks upstream. */
    internal suspend fun load(
        force: Boolean = false,
        cacheFile: File = File(PathManager.DIR_CACHE, "crit-releases.json"),
        fetch: suspend () -> String = { fetchStringFromUrl(RELEASES_URL) }
    ): CritClientCatalog = withContext(Dispatchers.IO) {
        lock.withLock {
            val cached = if (cacheFile.isFile) runCatching { parse(cacheFile.readText()) }.getOrNull() else null
            val age = System.currentTimeMillis() - cacheFile.lastModified()
            if (!force && cached != null && age in 0L until TimeUnit.HOURS.toMillis(1)) {
                return@withLock cached
            }

            val json: String
            val catalog: CritClientCatalog
            try {
                json = fetch()
                catalog = parse(json)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return@withLock cached?.copy(stale = true) ?: throw error
            }
            if (catalog.builds.isEmpty()) {
                cacheFile.delete()
            } else {
                val temp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                try {
                    temp.writeText(json)
                    Files.move(temp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (error: IOException) {
                    temp.delete()
                    Logger.warning(TAG, "Could not save Crit Client releases", error)
                }
            }
            catalog
        }
    }

    /** Pair within a single release first: a newer jar alone must never replace half a pack. */
    internal fun parse(json: String): CritClientCatalog {
        val latest = mutableMapOf<String, CritClientBuild>()
        for (release in JsonParser.parseString(json).asJsonArray) {
            if (release !is JsonObject || release.get("draft")?.asBoolean != false) continue
            val tag = release.get("tag_name")?.asString?.takeIf { it.isNotBlank() } ?: continue
            val published = release.get("published_at")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            val assets = mutableMapOf<String, CritClientAsset>()
            for (raw in release.getAsJsonArray("assets") ?: continue) {
                if (raw !is JsonObject) continue
                val name = raw.get("name")?.asString ?: continue
                val version = ASSET_PATTERN.matchEntire(name)?.groupValues?.get(1) ?: continue
                if (!SAFE_VERSION_PATTERN.matches(version)) continue
                val url = raw.get("browser_download_url")?.asString?.takeIf { it.isNotBlank() } ?: continue
                val digest = raw.get("digest")?.takeUnless { it.isJsonNull }?.asString
                    ?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                assets[name] = CritClientAsset(version, name, url, digest, raw.get("size")?.asLong ?: 0L, tag, published)
            }
            for (pack in assets.values) {
                if (!pack.name.endsWith(".zip")) continue
                val mod = assets[pack.name.removeSuffix(".zip") + ".jar"] ?: continue
                val version = pack.minecraftVersion
                val current = latest[version]
                if (current == null || published > current.mod.publishedAt) {
                    latest[version] = CritClientBuild(version, pack, mod)
                }
            }
        }
        return CritClientCatalog(latest.values.sortedWith { a, b -> compareMinecraftVersions(b.minecraftVersion, a.minecraftVersion) })
    }

    private fun compareMinecraftVersions(first: String, second: String): Int {
        val firstParts = Regex("\\d+|[^\\d]+0*").findAll(first).map { it.value }.toList()
        val secondParts = Regex("\\d+|[^\\d]+0*").findAll(second).map { it.value }.toList()
        for (index in 0 until minOf(firstParts.size, secondParts.size)) {
            val leftNumber = firstParts[index].toLongOrNull()
            val rightNumber = secondParts[index].toLongOrNull()
            val comparison = if (leftNumber != null && rightNumber != null) {
                leftNumber.compareTo(rightNumber)
            } else {
                firstParts[index].compareTo(secondParts[index], ignoreCase = true)
            }
            if (comparison != 0) return comparison
        }
        return firstParts.size.compareTo(secondParts.size)
    }
}

enum class CritModStatus { NOT_COMPATIBLE, NOT_INSTALLED, INSTALLED, CURRENT, UPDATE_AVAILABLE }

data class CritModInstallState(
    val status: CritModStatus,
    val target: CritClientAsset? = null,
    val installedFile: File? = null
)

/** Inspect Fabric instances and keep all file operations on the IO dispatcher. */
suspend fun inspectCritClient(version: Version, catalog: CritClientCatalog?): CritModInstallState = withContext(Dispatchers.IO) {
    val info = version.getVersionInfo()
    if (info?.hasLoader(ModLoader.FABRIC) != true) return@withContext CritModInstallState(CritModStatus.NOT_COMPATIBLE)
    val target = catalog?.forMinecraft(info.minecraftVersion)?.mod
    val modsDir = VersionFolders.MOD.getDir(version.getGameDir())
    // A regular install only needs one manifest read. Still recognize user-renamed jars.
    val regular = readCritClientMod(File(modsDir, "crit-client-${info.minecraftVersion}.jar"))
    if (target == null && regular == null) return@withContext CritModInstallState(CritModStatus.NOT_COMPATIBLE)
    val installed = regular ?: findCritClientMods(modsDir).firstOrNull()
        ?: return@withContext CritModInstallState(CritModStatus.NOT_INSTALLED, target)
    // An old catalog cannot establish that a mod is current or that replacing it would be an upgrade.
    if (target == null || catalog.stale) {
        return@withContext CritModInstallState(CritModStatus.INSTALLED, installedFile = installed.file)
    }

    val installedFile = installed.file
    val isCurrent = if (target.sha256 != null) {
        try {
            installedFile.sha256().equals(target.sha256, ignoreCase = true)
        } catch (_: IOException) {
            // The instance can be moved or deleted while its card is being loaded.
            return@withContext CritModInstallState(CritModStatus.NOT_COMPATIBLE)
        }
    } else {
        installed.version?.trimStart('v', 'V') == target.releaseTag.trimStart('v', 'V')
    }
    CritModInstallState(if (isCurrent) CritModStatus.CURRENT else CritModStatus.UPDATE_AVAILABLE, target, installedFile)
}

private data class InstalledCritMod(val file: File, val version: String?)

private fun readCritClientMod(file: File): InstalledCritMod? {
    if (!file.extension.equals("jar", true) || !file.isFile) return null
    return runCatching {
        ZipFile(file).use { jar ->
            val entry = jar.getEntry("fabric.mod.json") ?: return@use null
            val json = jar.getInputStream(entry).bufferedReader().use { GSON.fromJson(it, JsonObject::class.java) }
            if (json.get("id")?.asString == "critclient") InstalledCritMod(file, json.get("version")?.asString) else null
        }
    }.getOrNull()
}

private fun findCritClientMods(modsDir: File): Sequence<InstalledCritMod> =
    modsDir.listFiles().orEmpty().asSequence().mapNotNull(::readCritClientMod)

private fun File.sha256(): String = inputStream().buffered().use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
    }
    digest.digest().joinToString("") { "%02x".format(it) }
}

private fun verifyAsset(file: File, expected: String?) {
    if (expected != null && !file.sha256().equals(expected, ignoreCase = true)) {
        throw IOException("SHA-256 verification failed for ${file.name}")
    }
}

class CritClientModInstaller(
    private val scope: CoroutineScope = com.movtery.zalithlauncher.coroutine.TaskSystem.applicationScope
) {
    private val executor: TaskFlowExecutor = TaskFlowExecutor(
        scope = scope,
        registration = TaskFlowRegistration(
            type = TaskFlowType.MOD_UPDATE,
            title = androidText(R.string.crit_mod_task_title),
            onCancel = { cancel() }
        )
    )

    fun install(version: Version, asset: CritClientAsset, onComplete: () -> Unit, onCancel: () -> Unit, onError: (Throwable) -> Unit) {
        executor.executePhasesAsync(
            onStart = {
                executor.addPhase(buildPhase {
                    addTask(
                        title = androidText(R.string.crit_mod_task_download),
                        icon = R.drawable.ic_download_2_filled,
                        id = "CritClient.Mod.${version.getVersionName()}"
                    ) { task ->
                        val modsDir = VersionFolders.MOD.getDir(version.getGameDir())
                        if (!modsDir.exists() && !modsDir.mkdirs()) throw IOException("Cannot create ${modsDir.absolutePath}")
                        val target = File(modsDir, asset.name)
                        val temporary = File(modsDir, ".${asset.name}.download")
                        val backup = File(modsDir, ".${asset.name}.previous")
                        temporary.delete()
                        backup.delete()
                        try {
                            var received = 0L
                            downloadFile(asset.url, temporary) { bytes ->
                                received += bytes
                                if (asset.size > 0) task.updateProgress((received.toDouble() / asset.size).toFloat().coerceIn(0f, 1f))
                            }
                            verifyAsset(temporary, asset.sha256)
                            val previous = findCritClientMods(modsDir).map { it.file }.toList()
                            if (target.exists() && !target.renameTo(backup)) throw IOException("Cannot stage the previous Crit Client file")
                            try {
                                if (!temporary.renameTo(target)) throw IOException("Cannot install Crit Client into ${modsDir.absolutePath}")
                                previous.filter { it != target }.forEach { previousFile -> previousFile.delete() }
                                backup.delete()
                            } catch (e: Throwable) {
                                target.delete()
                                if (backup.exists()) backup.renameTo(target)
                                throw e
                            }
                            LocalFileRevisions.notifyChanged(target)
                        } finally {
                            temporary.delete()
                        }
                    }
                })
            },
            onComplete = onComplete,
            onCancel = onCancel,
            onError = onError
        )
    }

    fun cancel(): Unit {
        executor.cancel()
    }
}

class CritInstanceInstaller(
    private val context: Context,
    private val scope: CoroutineScope = com.movtery.zalithlauncher.coroutine.TaskSystem.applicationScope
) {
    private val executor: TaskFlowExecutor = TaskFlowExecutor(
        scope = scope,
        registration = TaskFlowRegistration(
            type = TaskFlowType.GAME_INSTALL,
            title = androidText(R.string.crit_instance_task_title),
            onCancel = { cancel() }
        )
    )

    fun install(
        gameInfo: GameDownloadInfo,
        build: CritClientBuild?,
        onError: (Throwable) -> Unit
    ) {
        val name = gameInfo.customVersionName
        val minecraftVersion = gameInfo.gameVersion
        val gameHome = getGameHome()
        fun installed() {
            if (getGameHome() == gameHome) VersionsManager.refresh("Instance installed", name)
        }
        if (build == null) {
            GameInstaller(
                context, gameInfo, scope, targetGameFolder = File(gameHome),
                flowTitle = androidText(R.string.crit_instance_task_title)
            ).installGame(
                onInstalled = { installed() },
                onGameAlreadyInstalled = { onError(IOException(context.getString(R.string.versions_manage_install_exists))) },
                onError = onError
            )
            return
        }

        val pack = build.modpack
        val workDir = File(PathManager.DIR_CACHE, "crit_client/${executor.uuid}")
        val archive = File(workDir, pack.name)
        val overrides = File(workDir, "overrides")
        executor.updateInfo(TaskFlowInfo.InstallTarget(File(getVersionsHome(gameHome)), name))
        executor.executePhasesAsync(
            onStart = {
                executor.addPhase(buildPhase {
                    addTask(androidText(R.string.crit_pack_task_download), R.drawable.ic_download_2_filled, "CritClient.Pack.Download.$name") { task ->
                        if (!workDir.mkdirs()) throw IOException("Cannot create Crit Client staging directory")
                        var received = 0L
                        downloadFile(pack.url, archive) { bytes ->
                            received += bytes
                            if (pack.size > 0) task.updateProgress((received.toDouble() / pack.size).toFloat().coerceIn(0f, 1f))
                        }
                        verifyAsset(archive, pack.sha256)
                    }
                    addTask(androidText(R.string.crit_pack_task_extract), R.drawable.ic_unarchive_outlined, "CritClient.Pack.Extract.$name") {
                        val loaderVersion = prepareCritPack(archive, overrides, minecraftVersion, build.mod)
                        val fabric = FabricVersions.fetchFabricLoaderList(minecraftVersion)
                            ?.firstOrNull { it.version == loaderVersion }
                            ?: throw IOException("Fabric $loaderVersion is not available for Minecraft $minecraftVersion")
                        val installer = GameInstaller(
                            context, gameInfo.copy(fabric = fabric), scope, targetGameFolder = File(gameHome)
                        )
                        executor.addPhases(installer.getTaskPhase(createIsolation = true) { targetVersion ->
                            copyDirectoryContents(overrides, targetVersion)
                            VersionConfig.parseConfig(targetVersion).apply {
                                versionSummary = "Crit Client ${pack.releaseTag} · Minecraft $minecraftVersion"
                            }.save()
                        })
                    }
                })
            },
            onComplete = {
                FileUtils.deleteQuietly(workDir)
                installed()
            },
            onError = { error ->
                FileUtils.deleteQuietly(workDir)
                Logger.error(TAG, "Crit Client instance installation failed", error)
                onError(error)
            },
            onCancel = { FileUtils.deleteQuietly(workDir) }
        )
    }

    fun cancel(): Unit {
        executor.cancel()
    }

}

/** Stage only the pack's overrides. Reuse a bundled mod if it matches the release asset. */
internal suspend fun prepareCritPack(
    archive: File,
    destination: File,
    expectedMinecraft: String,
    mod: CritClientAsset,
    fetchMod: suspend (String, File) -> Unit = { url, file -> downloadFile(url, file) }
): String {
    if (!destination.mkdirs()) throw IOException("Cannot create Crit Client staging directory")
    val fabricLoader = ZipFile(archive).use { zip ->
        val manifest = zip.getEntry("manifest.json") ?: throw IOException("Crit Client modpack has no manifest.json")
        val manifestJson = zip.getInputStream(manifest).bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
        val minecraft = manifestJson.getAsJsonObject("minecraft")
        val version = minecraft?.get("version")?.asString
        if (version != expectedMinecraft || mod.minecraftVersion != expectedMinecraft) {
            throw IOException("Incompatible Crit Client pack or mod for Minecraft $expectedMinecraft")
        }
        val loader = minecraft.getAsJsonArray("modLoaders")?.firstNotNullOfOrNull { entry ->
            entry.asJsonObject.get("id")?.asString?.takeIf { it.startsWith("fabric-") }?.removePrefix("fabric-")
        }?.takeIf { it.isNotBlank() } ?: throw IOException("Crit Client modpack does not declare Fabric")
        val root = destination.canonicalFile.toPath()
        var copied = 0
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.startsWith("overrides/")) continue
            val relative = entry.name.removePrefix("overrides/")
            if (relative.isBlank()) continue
            val output = File(destination, relative).canonicalFile
            if (!output.toPath().startsWith(root)) throw IOException("Unsafe path in Crit Client modpack")
            output.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input -> output.outputStream().use(input::copyTo) }
            copied++
        }
        if (copied == 0) throw IOException("Crit Client modpack contains no override files")
        loader
    }
    val modsDir = VersionFolders.MOD.getDir(destination)
    val candidate = File(modsDir, mod.name)
    if (!candidate.isFile) {
        modsDir.mkdirs()
        fetchMod(mod.url, candidate)
    }
    verifyAsset(candidate, mod.sha256)
    return fabricLoader
}
