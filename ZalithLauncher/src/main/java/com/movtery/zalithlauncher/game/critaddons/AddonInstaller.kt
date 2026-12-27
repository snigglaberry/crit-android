// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.Platform
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeFile
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.getSHA1
import com.movtery.zalithlauncher.game.download.engine.BatchDownloader
import com.movtery.zalithlauncher.game.download.engine.DownloadRequest
import com.movtery.zalithlauncher.game.version.mod.MOD_READERS
import java.io.File
import java.net.URI
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jackhuang.hmcl.util.DigestUtils

private val sha1Pattern = Regex("[0-9a-fA-F]{40}")
private val sha512Pattern = Regex("[0-9a-fA-F]{128}")
private val curseForgeHosts = setOf("edge.forgecdn.net", "mediafilez.forgecdn.net", "media.forgecdn.net")
private val modrinthHosts = curseForgeHosts + setOf(
    "cdn.modrinth.com", "cdn-raw.modrinth.com", "github.com", "raw.githubusercontent.com",
    "objects.githubusercontent.com", "gitlab.com"
)

internal class AddonDownload private constructor(
    val source: Platform,
    val fileName: String,
    urls: List<String>,
    private val size: Long,
    private val sha1: String,
    private val sha512: String?
) {
    companion object {
        fun modrinth(name: String, urls: List<String>, size: Long, sha1: String, sha512: String) =
            AddonDownload(Platform.MODRINTH, name, urls, size, sha1, sha512)

        fun curseForge(name: String, url: String, size: Long, sha1: String) =
            AddonDownload(Platform.CURSEFORGE, name, listOf(url.replace(" ", "%20")), size, sha1, null)
    }

    private val sources = urls.filter { url ->
        val uri = runCatching { URI(url) }.getOrNull() ?: return@filter false
        val downloadHosts = if (source == Platform.CURSEFORGE) curseForgeHosts else modrinthHosts
        uri.scheme == "https" && uri.host?.lowercase() in downloadHosts && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443)
    }

    init {
        checkAddonPath(fileName)
        checkAddon('/' !in fileName, "Unsafe add-on file name.")
        checkAddon(sources.isNotEmpty(), "No trusted download URL for a required file.")
        checkAddon(size in 1..2_147_483_648L && sha1Pattern.matches(sha1) &&
            (source == Platform.CURSEFORGE || sha512Pattern.matches(sha512.orEmpty())),
            "Invalid file size or checksum.")
    }

    fun request(file: File) = DownloadRequest(sources, file, sha1, size)

    fun sameContent(other: AddonDownload) = size == other.size && sha1.equals(other.sha1, true) &&
        sha512.equals(other.sha512, true)

    // Recheck existing files too. CurseForge publishes SHA-1; Modrinth also supplies SHA-512.
    fun matches(file: File): Boolean = file.isFile && file.length() == size &&
        if (sha512 != null) file.sha512().equals(sha512, true)
        else DigestUtils.digestToString("SHA-1", file.toPath()).equals(sha1, true)
}

internal fun CurseForgeFile.toResolvedAddon(kind: AddonKind): ResolvedAddon {
    val name = fileName ?: throw AddonFailure("Missing CurseForge file name.")
    val url = downloadUrl ?: throw AddonFailure("CurseForge does not offer a download for $name.")
    val hash = getSHA1() ?: throw AddonFailure("Missing CurseForge checksum for $name.")
    return ResolvedAddon(kind, AddonDownload.curseForge(name, url, fileLength, hash))
}

private fun File.sha512() = DigestUtils.digestToString("SHA-512", toPath())

internal fun checkAddonPath(path: String) {
    checkAddon(path.length in 1..1024 && path.split('/').all { segment ->
        segment.isNotBlank() && segment.length <= 255 && segment != "." && segment != ".." &&
            segment == segment.trim() && !segment.endsWith('.') &&
            segment.none { it.isISOControl() || it in "\\:*?\"<>|" }
    }, "Unsafe add-on path.")
}

private fun File.destination(path: String): File {
    checkAddonPath(path)
    val file = resolve(path)
    // Reject links into other parts of the instance too (e.g. config -> saves).
    checkAddon(file.canonicalFile == file && !Files.isSymbolicLink(file.toPath()), "Unsafe add-on destination.")
    return file
}

internal class AddonPlan(private val stage: File) {
    class Entry(val path: String, val source: File, val download: AddonDownload?)

    private val files = linkedMapOf<String, Entry>()
    val entries: Collection<Entry> get() = files.values

    fun add(path: String, download: AddonDownload? = null): File {
        checkAddonPath(path)
        val key = path.lowercase()
        files[key]?.let { previous ->
            checkAddon(download != null && previous.download?.sameContent(download) == true,
                "Conflicting files: ${path.substringAfterLast('/')}.")
            return previous.source
        }
        checkAddon(files.size < 10_000, "Too many files in this pack.")
        val entry = Entry(path, stage.resolve(files.size.toString()), download)
        files[key] = entry
        return entry.source
    }

    fun add(addon: ResolvedAddon) {
        checkAddon(addon.kind != AddonKind.MODPACK, "A pack cannot contain another modpack.")
        add("${addon.kind.platform.versionFolder.folderName}/${addon.file.fileName}", addon.file)
    }
}

private suspend fun downloadBatch(requests: List<DownloadRequest>, progress: (String) -> Unit) {
    if (requests.isEmpty()) return
    progress("Downloading 0 of ${requests.size} files…")
    BatchDownloader(requests, maxConnections = 8, fileTimeoutMillis = 600_000).apply {
        onUpdate = { progress("Downloading ${it.downloadedFiles} of ${it.totalFiles} files…") }
    }.run()
}

/** All downloads and archive entries go to generated names on the instance's filesystem. */
internal suspend fun installAddons(
    root: File,
    target: AddonTarget,
    addons: List<ResolvedAddon>,
    progress: (String) -> Unit,
    download: suspend (List<DownloadRequest>, (String) -> Unit) -> Unit = ::downloadBatch
): Int {
    val stage = Files.createTempDirectory(root.toPath(), ".crit-addons-").toFile()
    try {
        val plan = AddonPlan(stage)
        for (addon in addons) {
            currentCoroutineContext().ensureActive()
            val remote = addon.file
            if (addon.kind == AddonKind.MODPACK) {
                val archive = stage.resolve("pack.zip")
                addonStep("Could not download the modpack.") { download(listOf(remote.request(archive)), progress) }
                checkAddon(remote.matches(archive), "Modpack verification failed.")
                progress("Checking modpack contents…")
                addonStep("Invalid ${remote.source.displayName} modpack.") {
                    when (remote.source) {
                        Platform.MODRINTH -> plan.readModrinthPack(archive, target)
                        Platform.CURSEFORGE -> plan.readCurseForgePack(archive, target, progress)
                    }
                }
                archive.delete()
            } else {
                plan.add(addon)
            }
        }
        checkAddon(plan.entries.isNotEmpty(), "No client files to install.")
        val pending = plan.entries.filter { entry ->
            currentCoroutineContext().ensureActive()
            val existing = root.destination(entry.path)
            if (!existing.exists()) return@filter true
            checkAddon(existing.isFile, "A directory blocks ${existing.name}.")
            // Keep the player's configuration. A different existing binary is a conflict.
            if (entry.path.substringBefore('/') in setOf("mods", "resourcepacks", "shaderpacks")) {
                val matches = entry.download?.matches(existing) ?: (existing.sha512() == entry.source.sha512())
                checkAddon(matches, "A different ${existing.name} is already installed.")
            }
            false
        }
        val requests = pending.mapNotNull { it.download?.request(it.source) }
        if (requests.isNotEmpty()) {
            addonStep("Download failed. Check your connection and storage.") { download(requests, progress) }
            progress("Verifying files…")
            for (entry in pending) {
                currentCoroutineContext().ensureActive()
                checkAddon(entry.download?.matches(entry.source) != false,
                    "Verification failed for ${entry.path.substringAfterLast('/')}.")
            }
        }
        val ready = checkModConflicts(root, pending)
        progress("Installing ${ready.size} files…")
        return commit(root, ready)
    } finally {
        stage.listFiles()?.forEach { it.delete() }
        stage.delete()
    }
}

/** A different file name is common when a pack already supplies an older version of a mod. */
private suspend fun checkModConflicts(root: File, pending: List<AddonPlan.Entry>): List<AddonPlan.Entry> {
    val jars = pending.filter { it.path.startsWith("mods/") && it.path.endsWith(".jar", true) }
    if (jars.isEmpty()) return pending
    suspend fun modId(file: File): String? {
        currentCoroutineContext().ensureActive()
        return MOD_READERS.getValue("jar").firstNotNullOfOrNull { reader ->
            try {
                reader.fromLocal(file).id.takeIf { it.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // Each reader only recognizes one metadata format.
            }
        }
    }
    val installed = mutableMapOf<String, File>()
    for (file in root.resolve("mods").listFiles().orEmpty()) {
        if (file.isFile && file.extension.equals("jar", true)) modId(file)?.let { installed[it] = file }
    }
    val reused = mutableSetOf<AddonPlan.Entry>()
    for (entry in jars) {
        val id = modId(entry.source) ?: continue
        val existing = installed.putIfAbsent(id, entry.source) ?: continue
        checkAddon(existing.sha512() == entry.source.sha512(),
            "A different version of $id is already present. Resolve the conflict in Instances first.")
        reused += entry
    }
    return pending.filterNot { it in reused }
}

private suspend fun commit(root: File, files: List<AddonPlan.Entry>): Int {
    val added = mutableListOf<File>()
    try {
        for (entry in files) {
            currentCoroutineContext().ensureActive()
            val file = root.destination(entry.path)
            Files.createDirectories(file.toPath().parent)
            // No REPLACE_EXISTING: even a file created during the download must survive.
            Files.move(entry.source.toPath(), file.toPath())
            added.add(file)
        }
        return added.size
    } catch (e: Throwable) {
        added.asReversed().forEach { it.delete() }
        throw e
    }
}
