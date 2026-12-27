// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critclient

import com.movtery.inputmap.keycodes.ControlEventKeycode
import com.movtery.layer_controller.data.ButtonPosition
import com.movtery.layer_controller.data.DefaultSize
import com.movtery.layer_controller.data.NormalData
import com.movtery.layer_controller.data.TextAlignment
import com.movtery.layer_controller.data.VisibilityType
import com.movtery.layer_controller.data.createWidgetWithUUID
import com.movtery.layer_controller.data.lang.createTranslatable
import com.movtery.layer_controller.event.ClickEvent
import com.movtery.layer_controller.layout.ControlLayout
import com.movtery.zalithlauncher.game.version.mod.LocalMod
import com.movtery.zalithlauncher.game.version.mod.isEnabled

// default_layout.json is unpacked under a random filename. Its tab layer is toggled by GUI.
private const val DEFAULT_TAB_LAYER_ID = "b7859a69d0d3"
private const val CRIT_CLIENT_LABEL = "crit client"

internal fun detectCritClientMod(mods: List<LocalMod>): Boolean =
    mods.any { it.id == "critclient" && it.file.isEnabled() }

internal fun ControlLayout.withCritClientButton(enabled: Boolean): ControlLayout {
    if (!enabled || info.name.default != "default") return this
    val tab = layers.singleOrNull { it.uuid == DEFAULT_TAB_LAYER_ID } ?: return this
    val rightShift = ClickEvent(ClickEvent.Type.Key, ControlEventKeycode.GLFW_KEY_RIGHT_SHIFT)
    val hasShortcut = layers.any { layer ->
        layer.normalButtons.any { button ->
            rightShift in button.clickEvents || button.text.default.equals(CRIT_CLIENT_LABEL, ignoreCase = true)
        }
    }
    if (hasShortcut) return this

    val button = createWidgetWithUUID { uuid ->
        NormalData(
            text = createTranslatable(CRIT_CLIENT_LABEL),
            uuid = uuid,
            // Below GUI, with the same height and extra width for the label.
            position = ButtonPosition(x = 10000, y = 1400),
            buttonSize = DefaultSize.copy(widthPercentage = 2700, heightPercentage = 1100),
            buttonStyle = styles.firstOrNull { it.name == "rounded" }?.uuid,
            textAlignment = TextAlignment.Center,
            visibilityType = VisibilityType.ALWAYS,
            _clickEvents = listOf(rightShift),
            isSwipple = false,
            isPenetrable = false,
            isToggleable = false
        )
    }
    return copy(layers = layers.map { layer ->
        if (layer === tab) layer.copy(normalButtons = layer.normalButtons + button) else layer
    })
}
