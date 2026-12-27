// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.PlatformDependencyType
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthFile
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthVersion
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.getPrimary
import com.movtery.zalithlauncher.utils.string.parseInstantOrNull
import java.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class ResolvedAddon(val kind: AddonKind, val file: AddonDownload) {
    constructor(kind: AddonKind, file: ModrinthFile) : this(kind, AddonDownload.modrinth(
        file.fileName, listOf(file.url), file.size, file.hashes.sha1, file.hashes.sha512
    ))
}

private val modrinthId = Regex("[a-zA-Z0-9]{1,64}")
private const val MAX_PROJECTS = 128

internal class AddonResolver(
    private val target: AddonTarget,
    private val versions: suspend (String, AddonKind) -> List<ModrinthVersion>,
    private val pinned: suspend (String) -> ModrinthVersion,
    private val dependencyKind: suspend (String) -> AddonKind,
    private val installedMod: (ModrinthFile) -> Boolean = { false }
) {
    suspend fun resolve(project: String, kind: AddonKind, dependencies: Boolean): List<ResolvedAddon> {
        checkAddon(modrinthId.matches(project), "Invalid Modrinth project ID.")
        val kinds = mutableMapOf(project to kind)
        val latest = mutableMapOf<String, ModrinthVersion>()
        val exact = mutableMapOf<String, ModrinthVersion>()
        var previousPins = emptyMap<String, String>()

        // A transitive pin can arrive after an unpinned request. Rewalk from the root in that
        // case so dependencies of the superseded version do not leak into the install.
        repeat(MAX_PROJECTS) {
            val selected = linkedMapOf<String, ModrinthVersion>()
            val pins = mutableMapOf<String, String>()
            val pending = linkedSetOf(project)
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val id = pending.first().also { pending.remove(it) }
                val type = kinds.getOrPut(id) { dependencyKind(id) }
                checkAddon(type != AddonKind.MOD || target.loader != null, "Select an instance with a mod loader.")
                val pin = pins[id] ?: previousPins[id]
                val version = if (pin != null && id != project) {
                    exact.getValue(pin).also {
                        checkAddon(it.compatible(type), "Required version $pin is incompatible with this instance.")
                    }
                } else latest.getOrPut(id) {
                    val compatible = versions(id, type)
                        .filter { it.projectId == id && it.status == "listed" && it.compatible(type) }
                        .sortedByDescending { parseInstantOrNull(it.datePublished) ?: Instant.MIN }
                    // Reuse a compatible library already present in the pack unless a dependency pins it.
                    val existing = if (id == project || type != AddonKind.MOD) null else
                        compatible.firstOrNull { installedMod(it.files.getPrimary()!!) }
                    existing ?: compatible.firstOrNull()
                        ?: throw AddonFailure("No compatible version for Minecraft ${target.minecraft}" +
                            (target.loaderFor(type)?.let { " (${it.getDisplayName()})" } ?: "") + ".")
                }
                selected[id] = version
                if (!dependencies) break
                for (dependency in version.dependencies) {
                    if (dependency.dependencyType != PlatformDependencyType.REQUIRED) continue
                    val versionId = dependency.versionId
                    val forced = versionId?.let { key ->
                        checkAddon(modrinthId.matches(key), "Invalid dependency version ID.")
                        exact.getOrPut(key) { pinned(key) }.also {
                            checkAddon(it.id == key && (dependency.projectId == null || dependency.projectId == it.projectId),
                                "The pinned version belongs to a different project.")
                        }
                    }
                    val child = forced?.projectId ?: dependency.projectId
                        ?: throw AddonFailure("A required dependency has no Modrinth ID.")
                    checkAddon(modrinthId.matches(child), "Invalid dependency project ID.")
                    if (versionId != null) {
                        val old = pins.put(child, versionId)
                        checkAddon((old == null || old == versionId) &&
                            (child != project || versionId == selected.getValue(project).id),
                            "Conflicting required versions for $child.")
                        if (child in selected && selected.getValue(child).id != versionId) {
                            previousPins = previousPins + pins
                            return@repeat
                        }
                    }
                    if (child !in selected) pending.add(child)
                    checkAddon(pending.size + selected.size <= MAX_PROJECTS && exact.size <= MAX_PROJECTS,
                        "Too many required dependencies.")
                }
            }
            if (previousPins.keys.all { it in pins }) {
                return selected.map { (id, version) -> ResolvedAddon(kinds.getValue(id), version.files.getPrimary()!!) }
            }
            previousPins = pins
        }
        throw AddonFailure("Conflicting dependency requirements.")
    }

    private fun ModrinthVersion.compatible(kind: AddonKind): Boolean {
        if (target.minecraft !in gameVersions || status !in setOf("listed", "unlisted", "archived")) return false
        if (environment == "server_only" || environment == "dedicated_server" || environment == "server") return false
        val name = files.getPrimary()?.fileName ?: return false
        val loader = target.loader?.facetValue()
        return when (kind) {
            AddonKind.MOD -> loader != null && loader in loaders &&
                (name.endsWith(".jar", true) || loader == "liteloader" && name.endsWith(".litemod", true))
            AddonKind.MODPACK -> name.endsWith(".mrpack", true) &&
                (if (loader == null) loaders.isEmpty() || "minecraft" in loaders || "vanilla" in loaders else loader in loaders)
            AddonKind.RESOURCE_PACK, AddonKind.SHADER -> name.endsWith(".zip", true)
        }
    }
}
