package com.nekospeak.tts.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import org.junit.Assert.*
import org.junit.Test

/**
 * Real windows and wall clock, including the modal sheet, IME, and Android accessibility bridge.
 */
class CustomVoiceDiscoveryTest {
    private val inst
        get() = InstrumentationRegistry.getInstrumentation()

    private fun walk(n: Node?): Sequence<Node> = sequence {
        if (n != null) {
            yield(n)
            for (i in 0 until n.childCount) yieldAll(walk(n.getChild(i)))
        }
    }

    private fun nodes() = walk(inst.uiAutomation.rootInActiveWindow)

    private fun awaitNode(label: String, match: (Node) -> Boolean): Node {
        val end = SystemClock.uptimeMillis() + 15000
        do {
            nodes().firstOrNull(match)?.let {
                return it
            }
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < end)
        error("Missing $label: " + nodes().mapNotNull { it.text }.toList())
    }

    private fun text(s: String) = awaitNode(s) { it.text?.toString() == s }

    private fun click(n: Node) {
        var candidate: Node? = n
        while (candidate != null) {
            if (candidate.isClickable && candidate.performAction(Node.ACTION_CLICK)) return
            candidate = candidate.parent
        }
        error("Not clickable: ${n.text}")
    }

    private fun click(s: String) {
        // During a bottom-sheet transition its non-clickable title can have the same text as the launcher.
        awaitNode("clickable $s") { node ->
            if (node.text?.toString() != s) false
            else generateSequence(node) { it.parent }.any { it.isClickable && it.performAction(Node.ACTION_CLICK) }
        }
    }

    private fun back() {
        inst.uiAutomation.performGlobalAction(
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK,
        )
    }

    @Test
    fun allMethodsReachTheRightInputsAndCancelWithoutSwitching() {
        val ctx = inst.targetContext
        require(ctx.packageName.endsWith(".handsetqa"))
        val p = PrefsManager.forApp(ctx)
        val before = p.currentModel to p.currentVoice
        ctx.startActivity(
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        for (method in
            listOf(
                "Clone with Pocket",
                "Clone with Reverb",
                "Browse or import Phonon voices",
                "Browse multilingual presets",
            )) {
            click("Create or import a voice")
            if (method == "Clone with Pocket" && !com.nekospeak.tts.data.ModelRepository.isInstalled(ctx,"pocket_v1")) {
                text("Get Pocket TTS model")
                back()
                continue
            }
            click(method)
            if (
                method == "Browse or import Phonon voices" ||
                    method == "Browse multilingual presets"
            ) {
                val marker =
                    awaitNode("terms or voice library") {
                        it.text?.toString() in
                            setOf(
                                "Before using Phonon",
                                "Phonon English voices",
                                "Phonon multilingual voices",
                            )
                    }
                if (marker.text?.toString() == "Before using Phonon") {
                    click(awaitNode("terms checkbox") { it.isCheckable })
                    awaitNode("checked") { it.isCheckable && it.isChecked }
                    click("Agree and continue")
                }
            }
            when (method) {
                "Clone with Pocket" -> {
                    text("Record a sample")
                    text("Import WAV file")
                    back()
                }
                "Clone with Reverb" -> {
                    text("Record a sample")
                    text("Exact reference transcript")
                    back()
                }
                "Browse or import Phonon voices" -> {
                    assertFalse(nodes().any { it.text?.toString() == "Create from a recording" })
                    click("Import a .safetensors voice")
                    text("Choose .safetensors file")
                    back()
                }
                else -> {
                    assertFalse(nodes().any { it.text?.toString() == "Create from a recording" })
                    click("Browse 102 Gradium voices")
                    val input = awaitNode("search") { it.isEditable }
                    assertTrue(
                        input.performAction(
                            Node.ACTION_SET_TEXT,
                            Bundle().apply {
                                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Iker")
                            },
                        ),
                    )
                    text("Spanish (Spain)")
                    click("Back")
                    click("Close")
                }
            }
            text("Create or import a voice")
            assertEquals(before, p.currentModel to p.currentVoice)
        }
    }
}
