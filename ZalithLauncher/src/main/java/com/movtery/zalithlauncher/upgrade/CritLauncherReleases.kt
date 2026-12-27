// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.upgrade

import com.movtery.zalithlauncher.BuildConfig
import com.movtery.zalithlauncher.upgrade.RemoteData.RemoteFile
import com.movtery.zalithlauncher.upgrade.RemoteData.RemoteFile.Arch
import com.movtery.zalithlauncher.utils.network.httpGetJson
import java.time.OffsetDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val REPOSITORY = "snigglaberry/crit-android"
private const val RELEASES_URL = "https://api.github.com/repos/$REPOSITORY/releases?per_page=100"
internal const val CRIT_RELEASES_PAGE = "https://github.com/$REPOSITORY/releases"

// GitHub sorts by release date. Only Android version codes determine upgrade order.
private val releaseTag = Regex("""v([0-9]+\.[0-9]+\.[0-9]+(?:-crit\.[0-9]+)?)\+([1-9][0-9]{0,9})""")

internal data class CritLauncherReleases(val highestCode: Int?, val compatible: RemoteData?) {
    companion object {
        suspend fun fetch(): CritLauncherReleases = select(
            releases = httpGetJson<List<Release>>(RELEASES_URL),
            device = Arch.current(),
            debug = BuildConfig.DEBUG
        )

        internal fun select(releases: List<Release>, device: Arch, debug: Boolean): CritLauncherReleases {
            var highest: Int? = null
            var best: RemoteData? = null
            for (release in releases) {
                if (release.draft || release.prerelease) continue
                val (version, build) = releaseTag.matchEntire(release.tag)?.destructured ?: continue
                val code = build.toIntOrNull()?.takeIf { it <= 2_100_000_000 } ?: continue
                val date = release.publishedAt ?: continue
                if (runCatching { OffsetDateTime.parse(date) }.isFailure) continue
                highest = maxOf(highest ?: 0, code)
                if (code <= (best?.code ?: 0)) continue

                val files = listOfNotNull(
                    release.apk(version, device, debug),
                    if (device != Arch.ALL) release.apk(version, Arch.ALL, debug) else null
                )
                if (files.isEmpty()) continue
                best = RemoteData(
                    code = code,
                    version = version,
                    createdAt = date,
                    files = files,
                    notes = release.body.orEmpty()
                )
            }
            return CritLauncherReleases(highest, best)
        }
    }

    @Serializable
    internal class Release(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean,
        val prerelease: Boolean,
        @SerialName("published_at") val publishedAt: String? = null,
        val body: String? = null,
        val assets: List<Asset> = emptyList()
    ) {
        fun apk(version: String, arch: Arch, debug: Boolean): RemoteFile? {
            // The two application IDs cannot update one another. Keep the Gradle output names,
            // and accept the two local Windows build shortcuts only for the debug application.
            val prefix = if (debug) "CritLauncher-Debug" else "CritLauncher"
            val suffix = if (arch == Arch.ALL) "" else "-${arch.abi}"
            val names = buildList {
                add("$prefix-$version$suffix.apk")
                if (debug && (arch == Arch.ARM64 || arch == Arch.X86_64)) add("CritLauncher$suffix-debug.apk")
            }
            for (name in names) {
                val asset = assets.singleOrNull { it.name == name } ?: continue
                if (asset.state != "uploaded" || asset.size <= 0) continue
                // GitHub can percent-encode the '+' in the tag. Require the exact repository,
                // tag and file and never follow a download URL supplied in the release notes.
                val url = asset.url.replace("%2B", "+", ignoreCase = true)
                if (url != "$CRIT_RELEASES_PAGE/download/$tag/$name") continue
                return RemoteFile(name, asset.url, arch, asset.size)
            }
            return null
        }
    }

    @Serializable
    internal class Asset(
        val name: String,
        val state: String,
        val size: Long,
        @SerialName("browser_download_url") val url: String
    )
}
