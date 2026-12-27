// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.account.wardrobe.skin

import com.movtery.zalithlauncher.game.account.wardrobe.shared.rawPngSha256
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CritSkinCatalogTest {
    @get:Rule val temp = TemporaryFolder()

    // A known Git blob. Inject the decoder so the disk and request tests need no Android runtime.
    private val content = "hello\n".toByteArray()
    private val blob = "ce013625030ba8dba906f756967f9e9ca394464a"
    private val testSkin = CritCatalogSkin("skin/t/test skin.png", blob)
    private val valid = ValidatedSkinPng(SkinType.DualLayer, isSlim = true, width = 64, height = 64, isHd = false)

    private fun tree(name: String) =
        """{"tree":[{"path":"skin/t/$name.png","sha":"$blob","type":"blob"}],"truncated":false}""".toByteArray()

    @Test
    fun onlyIndexesSkinFilesAndEncodesRawPaths() {
        val index = CritSkinCatalog(temp.root).parse("""{"tree":[
            {"type":"blob","sha":"$blob","path":"skin/z/zebra.PNG"},
            {"type":"blob","sha":"$blob","path":"skin/t/test skin #1.png"},
            {"type":"blob","sha":"$blob","path":"skin/t/test skin #1.png"},
            {"type":"tree","sha":"$blob","path":"skin/folder.png"},
            {"type":"blob","sha":"$blob","path":"skin/link.png","mode":"120000"},
            {"type":"blob","sha":"$blob","path":"skin/../outside.png"},
            {"type":"blob","sha":"$blob","path":"other/icon.png"},
            {"type":"blob","sha":"$blob","path":"skin/name.png.txt"},
            {"type":"blob","sha":"../bad","path":"skin/t/bad.png"}
        ]}""")
        assertEquals(listOf("Test Skin #1", "Zebra"), index.skins.map { it.name })
        assertEquals(
            "https://raw.githubusercontent.com/snigglaberry/critical-skin-api/main/skin/t/test%20skin%20%231.png",
            index.skins.first().url
        )
    }

    @Test
    fun cachesAcrossRestartsAndKeepsLastGoodIndexOnOfflineOrPartialResponses() = runBlocking {
        val original = CritSkinCatalog(temp.root) { url ->
            assertEquals("https://api.github.com/repos/snigglaberry/critical-skin-api/git/trees/main?recursive=1", url)
            tree("first")
        }.index()
        val offline = CritSkinCatalog(temp.root) { throw IOException("rate limited") }
        assertFalse(original.stale)
        assertEquals(original, offline.index())
        val updated = CritSkinCatalog(temp.root) { tree("second") }.index(force = true)
        assertEquals("Second", updated.skins.single().name)
        val file = temp.root.resolve("index.json")
        assertTrue(file.setLastModified(System.currentTimeMillis() - 7_200_000L))
        assertEquals(updated.copy(stale = true), offline.index())
        val partial = CritSkinCatalog(temp.root) { """{"truncated":true,"tree":[]}""".toByteArray() }
        assertEquals(updated.copy(stale = true), partial.index())
        assertArrayEquals(tree("second"), file.readBytes())
    }

    @Test
    fun surfacesFailuresAndPropagatesCancellationWithACachedTree() {
        assertThrows(IOException::class.java) {
            runBlocking { CritSkinCatalog(temp.root) { throw IOException("offline") }.index() }
        }
        runBlocking { CritSkinCatalog(temp.root) { tree("first") }.index() }
        assertThrows(CancellationException::class.java) {
            runBlocking { CritSkinCatalog(temp.root) { throw CancellationException() }.index(force = true) }
        }
    }

    @Test
    fun thumbnailAndPreviewShareOneDownloadAndRepairCorruptCache() = runBlocking {
        val calls = AtomicInteger()
        val catalog = CritSkinCatalog(temp.root, validate = { valid }) { url ->
            assertEquals(testSkin.url, url)
            calls.incrementAndGet()
            content
        }
        val (preview, tile) = List(2) { async { catalog.texture(testSkin) } }.awaitAll()
        assertEquals(preview, tile)
        assertEquals(rawPngSha256(content), tile.sha256)
        assertEquals(SkinModelType.ALEX, tile.model)
        assertEquals(1, calls.get())
        assertEquals(tile, CritSkinCatalog(temp.root, validate = { valid }) { error("cache miss") }.texture(testSkin))
        tile.file.writeText("damaged")
        assertEquals(tile, catalog.texture(testSkin))
        assertEquals(2, calls.get())
        assertArrayEquals(content, tile.file.readBytes())
    }

    @Test
    fun doesNotPublishMismatchedOrInvalidTextures() {
        val changed = CritSkinCatalog(temp.root, validate = { valid }) { "changed".toByteArray() }
        assertThrows(IOException::class.java) { runBlocking { changed.texture(testSkin) } }
        val invalid = CritSkinCatalog(temp.root) { content }
        assertThrows(InvalidSkinException::class.java) { runBlocking { invalid.texture(testSkin) } }
        assertFalse(temp.root.resolve("$blob.png").exists())
    }
}
