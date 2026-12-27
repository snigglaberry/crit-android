// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critaddons

import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthFile
import com.movtery.zalithlauncher.game.download.addon.platform.modrinth.models.ModrinthModLoaderCategory
import com.movtery.zalithlauncher.game.download.engine.DownloadRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.jackhuang.hmcl.util.DigestUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AddonInstallerTest {
    @get:Rule val temp = TemporaryFolder()
    private val target = AddonTarget("1.21.1", ModrinthModLoaderCategory.FABRIC, "0.16.10")
    private val payloads = mutableMapOf<String, ByteArray>()
    private val downloads = mutableListOf<String>()

    private fun remote(name: String, bytes: ByteArray = name.toByteArray()): ModrinthFile {
        val url = "https://cdn.modrinth.com/data/$name"
        payloads[url] = bytes
        val hashes = ModrinthFile.Hash(DigestUtils.digestToString("SHA-1", bytes), DigestUtils.digestToString("SHA-512", bytes))
        return ModrinthFile(hashes, url, name, true, bytes.size.toLong())
    }

    private fun fetch(request: DownloadRequest) {
        val url = request.urls.single()
        downloads.add(url.substringAfterLast('/'))
        val bytes = payloads.getValue(url)
        assertEquals(bytes.size.toLong(), request.expectedSize)
        assertEquals(DigestUtils.digestToString("SHA-1", bytes), request.sha1)
        request.targetFile.writeBytes(bytes)
    }

    private fun install(root: File, vararg addons: ResolvedAddon, download: (DownloadRequest) -> Unit = ::fetch) =
        runBlocking {
            installAddons(root.canonicalFile, target, addons.toList(), {}) { requests, _ -> requests.forEach(download) }
        }

    private fun entry(path: String, client: String? = null): String {
        val file = remote(path.substringAfterLast('/'))
        val env = if (client == null) "" else """"env":{"client":"$client"},"""
        return """{"path":"$path",$env"hashes":{"sha1":"${file.hashes.sha1}","sha512":"${file.hashes.sha512}"},
            "downloads":["${file.url}"],"fileSize":${file.size}}"""
    }

    private fun pack(
        files: String = entry("mods/main.jar"),
        overrides: Map<String, String> = emptyMap(),
        game: String = target.minecraft,
        loader: String = "fabric-loader",
        loaderVersion: String = "0.16.10",
        format: Int = 1
    ): ResolvedAddon {
        val index = """{"game":"minecraft","formatVersion":$format,"name":"Pack","versionId":"1",
            "dependencies":{"minecraft":"$game","$loader":"$loaderVersion"},"files":[$files]}"""
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, text) in overrides + ("modrinth.index.json" to index)) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return ResolvedAddon(AddonKind.MODPACK, remote("pack.mrpack", bytes.toByteArray()))
    }

    @Test
    fun installsOnlySelectedClientContentAndPreservesExistingData() {
        val instance = temp.newFolder("selected")
        val other = temp.newFolder("other")
        instance.resolve("config").mkdir()
        instance.resolve("config/user.txt").writeText("mine")
        val pack = pack(
            files = listOf(entry("mods/core.jar"), entry("mods/client.jar", "required"),
                entry("mods/server.jar", "unsupported"), entry("mods/optional.jar", "optional")).joinToString(),
            overrides = linkedMapOf(
                "client-overrides/config/theme.txt" to "client", "overrides/config/theme.txt" to "base",
                "overrides/config/user.txt" to "overwrite", "overrides/saves/World/level.dat" to "world",
                "overrides/selected.json" to "metadata", "server-overrides/mods/server.jar" to "server"
            )
        )
        assertEquals(3, install(instance, pack))
        assertEquals(listOf("pack.mrpack", "core.jar", "client.jar"), downloads)
        assertEquals("client", instance.resolve("config/theme.txt").readText())
        assertEquals("mine", instance.resolve("config/user.txt").readText())
        assertEquals(setOf("core.jar", "client.jar"), instance.resolve("mods").list()!!.toSet())
        assertEquals(setOf("config", "mods"), instance.list()!!.toSet())
        assertTrue(other.list()!!.isEmpty())
        assertEquals(0, install(instance, pack))
        assertEquals(1, downloads.count { it == "core.jar" })
    }

    @Test
    fun rejectsIncompatibleOrUnsafePacksBeforeInstallingAnything() {
        val instance = temp.newFolder()
        fun reject(archive: ResolvedAddon) {
            assertThrows(AddonFailure::class.java) { install(instance, archive) }
            assertTrue(instance.list()!!.isEmpty())
        }
        reject(pack(game = "1.20.1"))
        reject(pack(loader = "forge"))
        reject(pack(loaderVersion = "0.15.0"))
        reject(pack(format = 2))
        reject(pack(files = entry("mods/../../escape.jar")))
        reject(pack(files = entry("saves/World/level.dat")))
        reject(pack(files = entry("mods/test.jar").replace("https://cdn.modrinth.com", "http://localhost")))
        reject(pack(overrides = mapOf("overrides/config/../../escape.jar" to "bad")))
        assertFalse(temp.root.resolve("escape.jar").exists())
        assertTrue(downloads.all { it == "pack.mrpack" })
    }

    @Test
    fun reusesIdenticalFilesAndRefusesNameCollisions() {
        val instance = temp.newFolder()
        val shader = ResolvedAddon(AddonKind.SHADER, remote("shade.zip"))
        val resource = ResolvedAddon(AddonKind.RESOURCE_PACK, remote("pack.zip"))
        assertEquals(2, install(instance, shader, shader, resource))
        assertTrue(instance.resolve("shaderpacks/shade.zip").isFile)
        assertTrue(instance.resolve("resourcepacks/pack.zip").isFile)
        assertEquals(0, install(instance, shader, resource))
        assertEquals(2, downloads.size)
        instance.resolve("shaderpacks/shade.zip").writeText("personal copy")
        assertThrows(AddonFailure::class.java) { install(instance, shader) }
        assertEquals("personal copy", instance.resolve("shaderpacks/shade.zip").readText())
        assertThrows(AddonFailure::class.java) { install(instance, ResolvedAddon(AddonKind.MOD, remote("../bad.jar"))) }
    }

    @Test
    fun detectsRenamedAndConflictingInstalledModsById() {
        fun fabric(version: String): ByteArray {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("fabric.mod.json"))
                zip.write("""{"schemaVersion":1,"id":"library","name":"Library","version":"$version"}""".toByteArray())
                zip.closeEntry()
            }
            return output.toByteArray()
        }
        val instance = temp.newFolder()
        val mods = instance.resolve("mods").apply { mkdir() }
        val original = fabric("1.0")
        mods.resolve("renamed.jar").writeBytes(original)
        assertEquals(0, install(instance, ResolvedAddon(AddonKind.MOD, remote("library.jar", original))))
        assertThrows(AddonFailure::class.java) {
            install(instance, ResolvedAddon(AddonKind.MOD, remote("other.jar", fabric("2.0"))))
        }
        assertEquals(listOf("renamed.jar"), mods.list()!!.toList())
    }

    @Test
    fun discardsStagedFilesOnBadChecksumOrCancellationAndRollsBackLateConflicts() {
        val instance = temp.newFolder()
        val a = ResolvedAddon(AddonKind.MOD, remote("a.jar"))
        val b = ResolvedAddon(AddonKind.MOD, remote("b.jar"))
        assertThrows(AddonFailure::class.java) {
            install(instance, a, b) { it.targetFile.writeText("wrong") }
        }
        assertTrue(instance.list()!!.isEmpty())
        assertThrows(CancellationException::class.java) {
            install(instance, a, b) { fetch(it); throw CancellationException() }
        }
        assertTrue(instance.list()!!.isEmpty())
        assertThrows(IOException::class.java) {
            install(instance, a, b) {
                fetch(it)
                if (it.urls.single().endsWith("b.jar")) {
                    instance.resolve("mods").mkdir()
                    instance.resolve("mods/b.jar").writeText("mine")
                }
            }
        }
        assertFalse(instance.resolve("mods/a.jar").exists())
        assertEquals("mine", instance.resolve("mods/b.jar").readText())
        assertEquals(listOf("mods"), instance.list()!!.toList())
    }
}
