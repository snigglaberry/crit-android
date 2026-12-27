// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.account.wardrobe.skin

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.game.account.wardrobe.shared.atomicReplaceFile
import com.movtery.zalithlauncher.game.account.wardrobe.shared.rawPngSha256
import com.movtery.zalithlauncher.path.DOWNLOAD_OKHTTP_CLIENT
import com.movtery.zalithlauncher.path.createRequestBuilder
import com.movtery.zalithlauncher.utils.logging.Logger
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.ByteString.Companion.toByteString
import okio.buffer
import okio.source

private const val REPOSITORY = "snigglaberry/critical-skin-api"
private const val INDEX_URL = "https://api.github.com/repos/$REPOSITORY/git/trees/main?recursive=1"
private const val REMOTE_LIMIT = 4L * 1024 * 1024
private val BLOB_ID = Regex("[0-9a-f]{40}")

internal data class CritCatalogSkin(val path: String, val blob: String) {
    val name = path.substringAfterLast('/').dropLast(4).replace('_', ' ').trim()
        .split(' ').joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
    val url: String get() = "https://raw.githubusercontent.com/$REPOSITORY/main/".toHttpUrl()
        .newBuilder().addPathSegments(path).build().toString()
}

internal data class CritSkinIndex(val skins: List<CritCatalogSkin>, val stale: Boolean = false)

internal data class CritSkinTexture(
    val file: File, val sha256: String, val model: SkinModelType, val hd: Boolean
)

/** User-picked documents can contain HD skins. Bound the stream even if its provider omits the size. */
internal fun InputStream.readCritSkinPng(): ByteArray = source().buffer().use { input ->
    if (input.request(20L * 1024 * 1024 + 1)) throw InvalidSkinException("Skin file too large")
    input.readByteArray()
}

/** Fetch the tree once, then only the textures that enter the viewport. */
internal class CritSkinCatalog(
    private val cache: File,
    private val validate: (ByteArray) -> ValidatedSkinPng = ::validateSkinPng,
    private val fetch: suspend (String) -> ByteArray = ::fetchCatalogBytes
) {
    private val indexLock = Mutex()
    private val textureLocks = ConcurrentHashMap<String, Mutex>()
    private val downloads = Semaphore(4)

    suspend fun index(force: Boolean = false): CritSkinIndex = withContext(Dispatchers.IO) {
        indexLock.withLock {
            val file = File(cache, "index.json")
            val cached = if (file.isFile && file.length() <= REMOTE_LIMIT) {
                runCatching { parse(file.readText()) }.getOrNull()
            } else null
            val age = System.currentTimeMillis() - file.lastModified()
            if (!force && cached != null && age in 0 until TimeUnit.HOURS.toMillis(1)) {
                return@withLock cached
            }
            val bytes: ByteArray
            val index: CritSkinIndex
            try {
                bytes = fetch(INDEX_URL)
                index = parse(bytes.decodeToString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withLock cached?.copy(stale = true) ?: throw e
            }
            try {
                atomicReplaceFile(file, bytes)
                val live = index.skins.mapTo(hashSetOf()) { it.blob }
                cache.listFiles()?.filter { it.extension == "png" && it.nameWithoutExtension !in live }
                    ?.forEach { it.delete() }
            } catch (e: IOException) {
                Logger.warning("CritSkinCatalog", "Could not cache the skin index", e)
            }
            index
        }
    }

    suspend fun texture(skin: CritCatalogSkin): CritSkinTexture = withContext(Dispatchers.IO) {
        require(BLOB_ID.matches(skin.blob))
        // The selected tile and the large preview can request the same texture simultaneously.
        textureLocks.getOrPut(skin.blob) { Mutex() }.withLock {
            val file = File(cache, "${skin.blob}.png")
            val cached = if (file.isFile && file.length() <= REMOTE_LIMIT) {
                file.readBytes().takeIf { it.gitBlobId() == skin.blob }
            } else null
            val png = cached ?: downloads.withPermit { fetch(skin.url) }.also {
                // main may have moved since the tree was fetched. Never cache new bytes under an old id.
                if (it.gitBlobId() != skin.blob) throw IOException("Skin has changed; refresh the catalog")
            }
            val info = validate(png)
            if (cached == null) atomicReplaceFile(file, png)
            val model = if (info.isSlim) SkinModelType.ALEX else SkinModelType.STEVE
            CritSkinTexture(file, rawPngSha256(png), model, info.isHd)
        }
    }

    internal fun parse(json: String): CritSkinIndex {
        val root = JsonParser.parseString(json).asJsonObject
        require(root.get("truncated")?.asBoolean != true) { "Incomplete GitHub tree" }
        val tree = requireNotNull(root.getAsJsonArray("tree"))
        val skins = tree.mapNotNull { entry ->
            if (entry !is JsonObject || entry.get("type")?.asString != "blob") return@mapNotNull null
            val path = entry.get("path")?.asString ?: return@mapNotNull null
            val sha = entry.get("sha")?.asString ?: return@mapNotNull null
            if (!BLOB_ID.matches(sha) || entry.get("mode")?.asString == "120000") return@mapNotNull null
            if (!path.startsWith("skin/") || !path.endsWith(".png", ignoreCase = true)) return@mapNotNull null
            if (path.any { it == '\\' || it.isISOControl() } ||
                path.split('/').any { it.isBlank() || it == "." || it == ".." }) return@mapNotNull null
            CritCatalogSkin(path, sha).takeIf { it.name.isNotBlank() }
        }.distinctBy { it.path }.sortedBy { it.name.lowercase() }
        return CritSkinIndex(skins)
    }
}

private fun ByteArray.gitBlobId(): String {
    val digest = MessageDigest.getInstance("SHA-1")
    digest.update("blob $size\u0000".toByteArray())
    return digest.digest(this).toByteString().hex()
}

private suspend fun fetchCatalogBytes(url: String) = runInterruptible(Dispatchers.IO) {
    val call = DOWNLOAD_OKHTTP_CLIENT.newCall(createRequestBuilder(url).build())
    call.timeout().timeout(15, TimeUnit.SECONDS)
    call.execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val source = response.body.source()
        if (source.request(REMOTE_LIMIT + 1)) throw IOException("Skin catalog response too large")
        source.readByteArray()
    }
}
