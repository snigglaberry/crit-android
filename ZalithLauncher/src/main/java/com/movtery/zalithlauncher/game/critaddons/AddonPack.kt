// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.google.gson.Strictness
import com.movtery.zalithlauncher.game.download.modpack.platform.modrinth.ModrinthManifest
import com.movtery.zalithlauncher.utils.GSON
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val MAX_INDEX_BYTES = 8L * 1024 * 1024
private const val MAX_OVERRIDE_BYTES = 2L * 1024 * 1024 * 1024

// A pack can supply add-on content and defaults, never instance metadata, saves or account data.
private val contentFolders = setOf(
    "mods", "resourcepacks", "shaderpacks", "config", "defaultconfigs", "kubejs", "scripts",
    "resources", "datapacks", "global_packs", "globalpacks", "openloader", "patchouli_books"
)

private fun isPackContent(path: String): Boolean {
    checkAddonPath(path)
    return path == "options.txt" || path == "optionsof.txt" ||
        ('/' in path && path.substringBefore('/') in contentFolders)
}

private fun ModrinthManifest.validate(target: AddonTarget) {
    checkAddon(formatVersion == 1 && game == "minecraft" && name.isNotBlank() && versionId.isNotBlank(),
        "Invalid Modrinth pack manifest.")
    checkAddon(dependencies["minecraft"] == target.minecraft, "This pack requires a different Minecraft version.")
    val loaders = dependencies - "minecraft"
    checkAddon(loaders.size <= 1, "This pack requires multiple loaders.")
    for ((key, version) in loaders) {
        val loader = when (key) {
            "fabric-loader" -> "fabric"
            "quilt-loader" -> "quilt"
            "forge", "neoforge" -> key
            else -> throw AddonFailure("Unsupported pack loader.")
        }
        checkAddon(version.isNotBlank() && target.loader?.facetValue() == loader && target.loaderVersion == version,
            "This pack requires $loader $version.")
    }
    checkAddon(files.size <= 10_000, "Too many files in this pack.")
}

internal suspend fun <M> ZipFile.readManifest(indexName: String, type: Class<M>): M {
    checkAddon(size() <= 20_000, "Too many entries in this pack.")
    val index = entries().asSequence().singleOrNull { it.name == indexName }
        ?: throw AddonFailure("Expected one $indexName in the modpack.")
    checkAddon(index.size in 1..MAX_INDEX_BYTES, "Invalid modpack manifest size.")
    val json = ByteArrayOutputStream(index.size.toInt()).also { copyEntry(index, it) }
    return GSON.newBuilder().setStrictness(Strictness.STRICT).create().fromJson(json.toString("UTF-8"), type)
        ?: throw AddonFailure("Empty modpack manifest.")
}

internal suspend fun AddonPlan.readModrinthPack(archive: File, target: AddonTarget) {
    ZipFile(archive).use { zip ->
        val manifest = zip.readManifest("modrinth.index.json", ModrinthManifest::class.java)
        manifest.validate(target)

        var required = 0
        for (file in manifest.files) {
            currentCoroutineContext().ensureActive()
            when (file.env?.client) {
                "optional", "unsupported" -> continue
                "required", null -> Unit
                else -> throw AddonFailure("Invalid client requirement in the modpack.")
            }
            checkAddon(isPackContent(file.path), "Unsupported destination in the modpack.")
            checkAddon(!file.path.startsWith("mods/") || manifest.dependencies.size > 1,
                "This pack does not specify a mod loader.")
            add(file.path, AddonDownload.modrinth(file.path.substringAfterLast('/'), file.downloads.toList(),
                file.fileSize, file.hashes.sha1, file.hashes.sha512))
            required++
        }

        val overrides = readOverrides(zip, "overrides", manifest.dependencies.size > 1, clientOverrides = true)
        checkAddon(required > 0 || overrides > 0, "No client files in this pack.")
    }
}

internal suspend fun AddonPlan.readOverrides(
    zip: ZipFile, folder: String, allowMods: Boolean, clientOverrides: Boolean = false
): Int {
    checkAddonPath(folder)
    // Decide precedence before extraction. ZIP entry order is arbitrary.
    val overrides = linkedMapOf<String, ZipEntry>()
    val seen = mutableSetOf<String>()
    for (entry in zip.entries()) {
        if (entry.isDirectory) continue
        val client = clientOverrides && entry.name.startsWith("client-overrides/")
        val prefix = if (client) "client-overrides/" else "$folder/"
        if (!entry.name.startsWith(prefix)) continue
        val path = entry.name.removePrefix(prefix)
        if (!isPackContent(path)) continue
        checkAddon(!path.startsWith("mods/") || allowMods, "This pack does not specify a mod loader.")
        checkAddon(seen.add(entry.name), "Duplicate modpack override.")
        if (client || path !in overrides) overrides[path] = entry
    }
    var remaining = MAX_OVERRIDE_BYTES
    for ((path, entry) in overrides) {
        checkAddon(entry.size in 0..remaining, "Modpack overrides are too large.")
        remaining -= entry.size
        add(path).outputStream().use { zip.copyEntry(entry, it) }
    }
    return overrides.size
}

private suspend fun ZipFile.copyEntry(entry: ZipEntry, output: OutputStream) {
    getInputStream(entry).use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = entry.size
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count == -1) break
            remaining -= count
            checkAddon(remaining >= 0, "Invalid modpack entry size.")
            output.write(buffer, 0, count)
        }
        checkAddon(remaining == 0L, "Incomplete modpack entry.")
    }
}
