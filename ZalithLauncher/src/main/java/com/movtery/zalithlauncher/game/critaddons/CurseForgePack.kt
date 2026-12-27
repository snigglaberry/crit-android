// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.CurseForgeSearcher
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeData
import com.movtery.zalithlauncher.game.download.addon.platform.curseforge.models.CurseForgeFile
import com.movtery.zalithlauncher.game.download.modpack.platform.curseforge.CurseForgeManifest
import com.movtery.zalithlauncher.game.download.modpack.platform.curseforge.CurseForgeManifest.ManifestFile
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private fun CurseForgeManifest.validate(target: AddonTarget) {
    checkAddon(manifestType == "minecraftModpack" && manifestVersion == 1 && name.isNotBlank(),
        "Invalid CurseForge pack manifest.")
    checkAddon(minecraft.gameVersion == target.minecraft, "This pack requires Minecraft ${minecraft.gameVersion}.")
    checkAddon(minecraft.modLoaders.size <= 1, "This pack requires multiple loaders.")
    minecraft.modLoaders.singleOrNull()?.let { loader ->
        val type = loader.id.substringBefore('-').lowercase()
        val version = loader.id.substringAfter('-', "")
        checkAddon(type in setOf("fabric", "quilt", "forge", "neoforge") && version.isNotBlank() &&
            type == target.loader?.facetValue() && version == target.loaderVersion, "This pack requires $type $version.")
    }
    checkAddon(files.size <= 10_000, "Too many files in this pack.")
    val pins = mutableMapOf<Int, Int>()
    for (pin in files) {
        if (!pin.required) continue
        checkAddon(pin.projectID > 0 && pin.fileID > 0, "Invalid CurseForge pack file ID.")
        val old = pins.put(pin.projectID, pin.fileID)
        checkAddon(old == null || old == pin.fileID, "The pack requires conflicting versions of project ${pin.projectID}.")
    }
}

internal suspend fun AddonPlan.readCurseForgePack(archive: File, target: AddonTarget, progress: (String) -> Unit) {
    val (pins, allowMods) = ZipFile(archive).use { zip ->
        val manifest = zip.readManifest("manifest.json", CurseForgeManifest::class.java)
        manifest.validate(target)
        val folder = manifest.overrides?.trimEnd('/') ?: "overrides"
        val mods = manifest.minecraft.modLoaders.isNotEmpty()
        val overrides = readOverrides(zip, folder, allowMods = mods)
        val required = manifest.files.filter { it.required }.distinctBy { it.projectID }
        checkAddon(required.isNotEmpty() || overrides > 0, "No client files in this pack.")
        required to mods
    }
    // Resolve exact project/file pairs. A manifest-supplied URL must never replace the catalog metadata.
    val api = CurseForgeSearcher()
    var useBatches = true
    var completed = 0
    for (chunk in pins.chunked(40)) {
        currentCoroutineContext().ensureActive()
        progress("Resolving $completed of ${pins.size} CurseForge files…")
        val files = addonStep("Could not retrieve the required CurseForge pack files.") {
            if (!useBatches) api.individualFiles(chunk) else try {
                val projects = api.getProjects(chunk.map { it.projectID }).associateBy { it.id }
                val versions = api.getFiles(chunk.map { it.fileID }).associateBy { it.id }
                chunk.map { pin ->
                    val project = projects[pin.projectID] ?: throw AddonFailure("Missing CurseForge project ${pin.projectID}.")
                    val file = versions[pin.fileID] ?: throw AddonFailure("Missing CurseForge file ${pin.fileID}: ${project.name}.")
                    project to file
                }
            } catch (e: ClientRequestException) {
                // Some Workers only expose the individual GET routes.
                if (e.response.status != HttpStatusCode.MethodNotAllowed && e.response.status != HttpStatusCode.NotFound) throw e
                useBatches = false
                api.individualFiles(chunk)
            }
        }
        for ((i, pin) in chunk.withIndex()) {
            val (project, file) = files[i]
            val kind = project.requiredKind(pin.projectID)
            checkAddon(kind != AddonKind.MOD || allowMods, "This pack does not specify a mod loader.")
            checkAddon(file.id == pin.fileID && file.modId == pin.projectID &&
                file.compatible(kind, target.curseForgeLoaderFor(kind), pinned = true),
                "Unavailable or incompatible pack file: ${project.name} (${pin.fileID}).")
            add(file.toResolvedAddon(kind))
        }
        completed += chunk.size
    }
}

private suspend fun CurseForgeSearcher.individualFiles(pins: List<ManifestFile>): List<Pair<CurseForgeData, CurseForgeFile>> =
    coroutineScope {
        pins.chunked(4).flatMap { group ->
            group.map { pin ->
                async {
                    val projectId = pin.projectID.toString()
                    getProject(projectId).data to getVersion(projectId, pin.fileID.toString()).data
                }
            }.awaitAll()
        }
    }
