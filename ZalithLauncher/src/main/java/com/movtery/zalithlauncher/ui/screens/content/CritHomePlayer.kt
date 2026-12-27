// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.ui.screens.content

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.account.wardrobe.skin.toArmModel
import com.movtery.zalithlauncher.ui.components.PetModelView

private const val PLAYER_FRAME_HEIGHT = 38f

@Composable
internal fun CritHomePlayer(modifier: Modifier) {
    val account by AccountsManager.currentAccountFlow.collectAsStateWithLifecycle()
    val appearance = rememberPlayerAppearance(account)
    val description = account?.username?.let { stringResource(R.string.crit_skin, it) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val (skin, cape) = appearance ?: return@BoxWithConstraints
        if (constraints.maxWidth < 2 || constraints.maxHeight < 2) return@BoxWithConstraints
        // Keep the portrait height, allowing extra room for the arms and cape as the player turns.
        val height = minOf(maxHeight, maxWidth / 0.60f)
        val width = minOf(maxWidth, height * (32f / PLAYER_FRAME_HEIGHT))

        PetModelView(
            skin = skin?.bytes,
            cape = cape?.bytes,
            arm = skin?.model?.toArmModel(),
            yaw = Math.toRadians(35.0).toFloat(),
            // PetLib's orthographic camera spans 44 model pixels horizontally at distance 1.
            cameraDistance = PLAYER_FRAME_HEIGHT * (width / height) / 44f,
            modifier = Modifier.size(width, height)
                .clipToBounds()
                .offset(y = height * 0.031f)
                .semantics { if (description != null) contentDescription = description }
                .drawWithCache {
                    val center = Offset(size.width * 0.5f, size.height * 0.91f)
                    val radius = size.height * 0.24f
                    val shadow = Brush.radialGradient(
                        listOf(Color.Black.copy(alpha = 0.48f), Color.Transparent), center, radius
                    )
                    onDrawBehind {
                        scale(1f, 0.2f, center) { drawCircle(shadow, radius, center) }
                    }
                }
        )
    }
}
