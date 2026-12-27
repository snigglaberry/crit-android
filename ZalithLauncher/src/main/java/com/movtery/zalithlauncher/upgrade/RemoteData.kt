/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.upgrade

import com.movtery.zalithlauncher.utils.device.Architecture

/** A published Crit release with at least one APK for this device and application ID. */
data class RemoteData(
    val code: Int,
    val version: String,
    val createdAt: String,
    val files: List<RemoteFile>,
    val notes: String
) {
    val tag: String get() = "v$version+$code"

    data class RemoteFile(
        val fileName: String,
        val uri: String,
        val arch: Arch,
        val size: Long
    ) {
        enum class Arch(val abi: String) {
            ALL("universal"),
            ARM("armeabi-v7a"),
            ARM64("arm64-v8a"),
            X86("x86"),
            X86_64("x86_64");

            companion object {
                fun current(): Arch {
                    val abi = Architecture.archAsStringAndroid(Architecture.getDeviceArchitecture())
                    return entries.firstOrNull { it.abi == abi } ?: ALL
                }
            }
        }
    }
}
