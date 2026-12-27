// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critclient

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CritClientManagerTest {
    @get:Rule val temp = TemporaryFolder()

    private val mod = CritClientAsset("26.2", "crit-client-26.2.jar", "https://example.org/mod", null, 0L, "v2.1", "")

    private fun release(tag: String, vararg assets: String): String {
        val files = assets.joinToString { name ->
            """{"name":"crit-client-$name","browser_download_url":"https://example.org/$tag/$name","digest":null}"""
        }
        return """{"tag_name":"$tag","draft":false,"published_at":"2026-06-0${tag.last()}","assets":[$files]}"""
    }

    @Test
    fun picksNewestCompleteReleaseForEachGameVersion() {
        val catalog = CritClientReleases.parse(listOf(
            release("v3", "26.2.jar", "26.1.zip"),
            release("v2", "26.2.jar", "26.2.zip", "1.21.10.zip", "1.21.10.jar"),
            release("v1", "26.2.jar", "26.2.zip", "26.1.jar", "1.21.9.zip", "1.21.9.jar")
        ).joinToString(prefix = "[", postfix = "]"))
        assertEquals(listOf("26.2", "1.21.10", "1.21.9"), catalog.builds.map { it.minecraftVersion })
        val selected = catalog.forMinecraft("26.2")!!
        assertEquals("v2", selected.modpack.releaseTag)
        assertEquals(selected.modpack.releaseTag, selected.mod.releaseTag)
        assertNull(selected.mod.sha256)
    }

    @Test
    fun preservesReleasesAcrossRestartsAndRateLimits() = runBlocking {
        val file = temp.root.resolve("releases.json")
        fun response(tag: String) = "[${release(tag, "26.2.jar", "26.2.zip")}]"
        val first = CritClientReleases.load(cacheFile = file) { response("v1") }
        assertFalse(first.stale)
        assertEquals(first, CritClientReleases.load(cacheFile = file) { error("Unnecessary request") })
        val updated = CritClientReleases.load(force = true, cacheFile = file) { response("v2") }
        assertEquals("v2", updated.forMinecraft("26.2")?.mod?.releaseTag)
        assertTrue(file.setLastModified(System.currentTimeMillis() - 7_200_000L))
        val fallback = CritClientReleases.load(cacheFile = file) { throw IOException("HTTP 403 - rate limit exceeded") }
        assertEquals(updated.copy(stale = true), fallback)
        assertEquals(response("v2"), file.readText())
    }

    @Test
    fun failedRefreshRespectsCancellationAndMissingCache() {
        val file = temp.newFile()
        file.writeText("invalid data")
        assertThrows(IOException::class.java) {
            runBlocking { CritClientReleases.load(cacheFile = file) { throw IOException("offline") } }
        }
        runBlocking { CritClientReleases.load(cacheFile = file) { "[${release("v1", "26.2.jar", "26.2.zip")}]" } }
        assertThrows(CancellationException::class.java) {
            runBlocking { CritClientReleases.load(force = true, cacheFile = file) { throw CancellationException() } }
        }
    }

    private fun pack(bundled: Boolean, loader: String = "fabric-0.20.1", game: String = "26.2"): File {
        val file = temp.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
            entry("manifest.json", """{"minecraft":{"version":"$game","modLoaders":[{"id":"$loader"}]}}""")
            entry("overrides/config/settings.txt", "example")
            if (bundled) entry("overrides/mods/${mod.name}", "bundled")
        }
        return file
    }

    @Test
    fun usesTheManifestLoaderAndOnlyFetchesTheJarWhenMissing() = runBlocking {
        for (bundled in listOf(true, false)) {
            val target = File(temp.root, "overrides-$bundled")
            val loader = prepareCritPack(pack(bundled), target, "26.2", mod) { url, file ->
                assertFalse(bundled)
                assertEquals(mod.url, url)
                file.writeText("downloaded")
            }
            assertEquals("0.20.1", loader)
            assertEquals("example", target.resolve("config/settings.txt").readText())
            assertEquals(if (bundled) "bundled" else "downloaded", target.resolve("mods/${mod.name}").readText())
            assertFalse(target.resolve("manifest.json").exists())
        }
    }

    @Test
    fun rejectsMismatchedGameLoaderOrJar() {
        fun reject(file: File, asset: CritClientAsset) {
            val target = temp.newFolder().resolve("staging")
            assertThrows(IOException::class.java) {
                runBlocking { prepareCritPack(file, target, "26.2", asset) { _, _ -> error("Unexpected download") } }
            }
        }
        reject(pack(true, game = "26.1"), mod)
        reject(pack(true), mod.copy(minecraftVersion = "26.1"))
        reject(pack(true, "forge-1.2"), mod)
        reject(pack(true, "fabric-"), mod)
        reject(pack(true), mod.copy(sha256 = "0".repeat(64)))
    }
}
