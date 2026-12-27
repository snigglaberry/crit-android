// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.PlatformDependencyType
import com.movtery.zalithlauncher.game.download.addon.platform.PlatformReleaseType
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthFile
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthModLoaderCategory
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthVersion
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.toModrinthRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AddonResolverTest {
    private val target = AddonTarget("1.21.1", ModrinthModLoaderCategory.FABRIC, "0.16.10")

    private fun dependency(project: String?, version: String? = null, type: PlatformDependencyType = PlatformDependencyType.REQUIRED) =
        ModrinthVersion.Dependency(projectId = project, versionId = version, dependencyType = type)

    private fun version(
        project: String,
        id: String = project,
        day: Int = 1,
        game: String = target.minecraft,
        loader: String = "fabric",
        dependencies: Array<ModrinthVersion.Dependency> = emptyArray(),
        filename: String = "$id.jar"
    ): ModrinthVersion {
        fun file(name: String, primary: Boolean) = ModrinthFile(
            ModrinthFile.Hash("a".repeat(40), "b".repeat(128)), "https://cdn.modrinth.com/$name", name, primary, 1
        )
        return ModrinthVersion(
            name = id, versionNumber = id, id = id, projectId = project, authorId = "author",
            datePublished = "2026-01-0${day}T00:00:00Z", downloads = 0, status = "listed", featured = false,
            gameVersions = arrayOf(game), loaders = arrayOf(loader), versionType = PlatformReleaseType.RELEASE,
            dependencies = dependencies, files = arrayOf(file("sources.jar", false), file(filename, true))
        )
    }

    @Test
    fun searchUsesHitOffsetsAndOnlyAppliesModLoaderFiltersWhereRelevant() {
        val kind = AddonKind.MODPACK
        val request = kind.searchFilter(target, 40).toModrinthRequest("pack", kind.platform)
        assertEquals(40, request.offset)
        assertEquals(20, request.limit)
        assertEquals(listOf("project_type:modpack", "versions:1.21.1", "categories:fabric"),
            request.facets.map { it.describe() })
        assertNull(AddonKind.SHADER.searchFilter(target, 0).modloader)
        assertNull(AddonKind.RESOURCE_PACK.searchFilter(target, 0).modloader)
        assertEquals("", AddonKind.MOD.searchFilter(null, 0).gameVersion)
    }

    @Test
    fun choosesLatestCompatiblePrimaryAndCanSkipDependencies() = runBlocking {
        val resolver = AddonResolver(target, { _, _ -> listOf(
            version("root", "wrongLoader", day = 6, loader = "forge"),
            version("root", "old", day = 1),
            version("root", "wrongGame", day = 7, game = "1.20.1"),
            version("root", "new", day = 4, dependencies = arrayOf(dependency("ignored"))),
            version("root", "wrongFile", day = 5, filename = "data.zip")
        ) }, { error("Unexpected pin") }, { error("Unexpected dependency") })
        val files = resolver.resolve("root", AddonKind.MOD, dependencies = false)
        assertEquals("new.jar", files.single().file.fileName)
    }

    @Test
    fun followsOnlyRequiredEdgesAndReplacesEarlierChoicesWithPins() = runBlocking {
        val graph = listOf(
            version("root", dependencies = arrayOf(
                dependency("lib"), dependency("bridge"), dependency("lib"),
                dependency("optional", type = PlatformDependencyType.OPTIONAL),
                dependency("embedded", type = PlatformDependencyType.EMBEDDED)
            )),
            version("lib", "latest", dependencies = arrayOf(dependency("stale"))),
            version("bridge", dependencies = arrayOf(dependency(null, "pin"), dependency("lib", "pin"))),
            version("leaf", dependencies = arrayOf(dependency("root")))
        ).associateBy { it.projectId }
        val lookups = mutableListOf<String>()
        val resolver = AddonResolver(target, { id, _ ->
            lookups.add(id)
            listOf(graph.getValue(id))
        }, { key ->
            lookups.add(key)
            version("lib", "pin", dependencies = arrayOf(dependency("leaf")))
        }, { AddonKind.MOD })
        val files = resolver.resolve("root", AddonKind.MOD, true)
        assertEquals(listOf("root.jar", "pin.jar", "bridge.jar", "leaf.jar"), files.map { it.file.fileName })
        assertEquals(lookups.distinct(), lookups)
    }

    @Test
    fun reusesCompatibleInstalledLibrariesWithoutOverridingPins() = runBlocking {
        val root = version("root", dependencies = arrayOf(dependency("library"), dependency("pinned", "exact")))
        val resolver = AddonResolver(target, { id, _ ->
            if (id == "root") listOf(root) else listOf(version(id, "old"), version(id, "latest", day = 5))
        }, { version("pinned", it) }, { AddonKind.MOD }, { it.fileName == "old.jar" })
        val files = resolver.resolve("root", AddonKind.MOD, true)
        assertEquals(listOf("root.jar", "old.jar", "exact.jar"), files.map { it.file.fileName })
    }

    @Test
    fun rejectsConflictingIncompatibleAndMisdirectedPins() {
        fun reject(vararg pins: String, lookup: (String) -> ModrinthVersion) {
            val root = version("root", dependencies = pins.map { dependency("lib", it) }.toTypedArray())
            val resolver = AddonResolver(target, { _, _ -> listOf(root) }, { lookup(it) }, { AddonKind.MOD })
            assertThrows(AddonFailure::class.java) { runBlocking { resolver.resolve("root", AddonKind.MOD, true) } }
        }
        reject("pin1", "pin2") { version("lib", it) }
        reject("pin") { version("lib", it, loader = "neoforge") }
        reject("pin") { version("lib", it, game = "1.20.1") }
        reject("pin") { version("other", it) }
    }

    @Test
    fun resourcePacksAndShadersUseGameVersionWithoutModLoader() = runBlocking {
        val vanilla = AddonTarget("1.21.1", null, null)
        for (type in listOf(AddonKind.RESOURCE_PACK, AddonKind.SHADER)) {
            val resolver = AddonResolver(vanilla, { id, _ -> listOf(
                version(id, loader = "iris", filename = "pack.zip"),
                version(id, game = "1.20.1", day = 2, filename = "wrong.zip")
            ) }, { error("Unexpected pin") }, { error("Unexpected dependency") })
            assertEquals("pack.zip", resolver.resolve("pack", type, true).single().file.fileName)
        }
    }
}
