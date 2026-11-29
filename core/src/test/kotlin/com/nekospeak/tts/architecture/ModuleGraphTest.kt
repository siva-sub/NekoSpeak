package com.nekospeak.tts.architecture

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ModuleGraphTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
    private val pure = setOf("core", "audio", "g2p")
    private val allowed = mapOf(
        "core" to emptySet(), "audio" to emptySet(), "g2p" to emptySet(),
        "data" to setOf("core"), "native" to setOf("g2p"), "runtime-onnx" to emptySet(),
        "engines" to setOf("core", "audio", "g2p", "native", "data", "runtime-onnx"),
        "service" to setOf("core", "audio", "g2p", "engines", "native", "data", "runtime-onnx"),
    )

    @Test fun lowerLayersCannotGainAUiOrUpstreamDependency() {
        val dependency = Regex("""project *[(] *":([^"]+)" *[)]""")
        assertEquals("core", dependency.find("implementation(project(\":core\"))")?.groupValues?.get(1))
        for ((module, downstream) in allowed) {
            val build = File(root, "$module/build.gradle.kts").readText()
            val actual = dependency.findAll(build).map { it.groupValues[1] }.toSet()
            assertTrue(":$module may not depend on ${actual - downstream}", downstream.containsAll(actual))
            val forbidden = if (module in pure) Regex("""\b(?:android|androidx)[.](?:content|icu|util|app|os|media|speech|compose|lifecycle|core)[.]|^ *import +(android|androidx)[.]""")
                else Regex("""^ *import +com[.]nekospeak[.]tts[.]ui[.]""")
            val violations = File(root, "$module/src/main").walkTopDown().filter { it.extension in setOf("kt", "java") }
                .filter { src -> src.useLines { lines -> lines.any(forbidden::containsMatchIn) } }.toList()
            assertTrue("Forbidden import in $violations", violations.isEmpty())
        }
    }
}
