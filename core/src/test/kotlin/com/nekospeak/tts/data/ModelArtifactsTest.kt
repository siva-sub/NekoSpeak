package com.nekospeak.tts.data

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ModelArtifactsTest {
    @Test fun installedPathsAreRelativeAndResolutionHasNoSideEffects() {
        val root = java.nio.file.Files.createTempDirectory("model-layout").toFile()
        try {
            val layout = ModelArtifacts(root)
            assertEquals(File(root, "pocket/cloned_voices/id.bin"), layout.resolve("${ModelArtifacts.POCKET_CLONES}/id.bin"))
            for (invalid in listOf("", "/external.onnx", "pocket/../other")) {
                assertThrows(IllegalArgumentException::class.java) { layout.resolve(invalid) }
            }
            assertTrue(root.listFiles()!!.isEmpty())
        } finally { root.delete() }
    }
}
