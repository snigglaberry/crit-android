// SPDX-License-Identifier: GPL-3.0-or-later
package com.movtery.zalithlauncher.game.critclient

import com.movtery.inputmap.keycodes.ControlEventKeycode
import com.movtery.layer_controller.data.lang.createTranslatable
import com.movtery.layer_controller.event.ClickEvent
import com.movtery.layer_controller.event.EventHandler
import com.movtery.layer_controller.layout.EmptyControlLayout
import com.movtery.layer_controller.layout.loadLayoutFromFile
import com.movtery.layer_controller.observable.ObservableControlLayout
import com.movtery.zalithlauncher.game.addons.modloader.ModLoader
import com.movtery.zalithlauncher.game.version.mod.LocalMod
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CritClientControlsTest {
    private val layout by lazy { loadLayoutFromFile(File("src/main/assets/default_layout.json")) }
    private val rightShift = ClickEvent(ClickEvent.Type.Key, ControlEventKeycode.GLFW_KEY_RIGHT_SHIFT)

    @Test
    fun onlyEnabledModIdCountsRegardlessOfFilename() {
        fun mod(id: String, file: String) = LocalMod(
            modFile = File(file), fileSize = 0, id = id, loader = ModLoader.FABRIC,
            name = "Crit Client", authors = emptyList()
        )
        val others = listOf(mod("other", "critclient.jar"), mod("critclient", "crit.jar.disabled"))
        assertFalse(detectCritClientMod(others))
        assertTrue(detectCritClientMod(others + mod("critclient", "renamed.jar")))
        assertFalse(detectCritClientMod(emptyList()))
    }

    @Test
    fun addsOneTemporaryButtonThatPressesAndReleasesRightShift() {
        val live = layout.withCritClientButton(true)
        assertSame(live, live.withCritClientButton(true))
        val tab = live.layers.single { it.name == "tab" }
        val shortcut = tab.normalButtons.single { it.text.default == "crit client" }
        assertEquals(listOf(rightShift), shortcut.clickEvents)
        assertFalse(shortcut.isToggleable)
        assertEquals(layout, live.copy(layers = live.layers.map {
            if (it === tab) it.copy(normalButtons = it.normalButtons - shortcut) else it
        }))

        val layers = ObservableControlLayout(live).layers.value
        val button = layers.flatMap { it.normalButtons.value }.single { it.uuid == shortcut.uuid }
        val events = mutableListOf<Pair<ClickEvent, Boolean>>()
        val handler = EventHandler { event, pressed -> events += event to pressed }
        button.onTouchEvent(handler, layers, emptyList(), {}, {})
        button.onReleaseEvent(handler, layers)
        assertEquals(listOf(rightShift to true, rightShift to false), events)
    }

    @Test
    fun leavesOtherInstancesCustomLayoutsAndExistingBindingsAlone() {
        assertSame(layout, layout.withCritClientButton(false))
        assertSame(EmptyControlLayout, EmptyControlLayout.withCritClientButton(true))
        val custom = layout.copy(info = layout.info.copy(name = createTranslatable("custom")))
        assertSame(custom, custom.withCritClientButton(true))
        val existing = layout.copy(layers = layout.layers.map { layer ->
            if (layer.name != "gui") layer else layer.copy(normalButtons = layer.normalButtons.map {
                it.copy(_clickEvents = listOf(rightShift))
            })
        })
        assertSame(existing, existing.withCritClientButton(true))
    }
}
