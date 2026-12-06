package com.nekospeak.tts.engine

import org.junit.Test
import org.junit.Assert.*
import java.io.File

/**
 * Test for Open JTalk CMake build configuration
 * Task: Set up Open JTalk C source and CMake build configuration
 */
class OpenJtalkBuildTest {

    private fun findFile(relativePath: String): File {
        val f1 = File(relativePath)
        if (f1.exists()) return f1
        val stripped = relativePath.removePrefix("app/")
        val f2 = File(stripped)
        if (f2.exists()) return f2
        // Return original so assertion shows it
        return f1
    }

    @Test
    fun `test cmake configuration includes openjtalk target`() {
        // Test that CMakeLists.txt includes libopenjtalk build target
        val cmakeFile = findFile("app/src/main/cpp/CMakeLists.txt")
        assertTrue("CMakeLists.txt should exist", cmakeFile.exists())

        val content = cmakeFile.readText()
        assertTrue("CMakeLists.txt should include openjtalk target", content.contains("openjtalk"))
    }

    @Test
    fun `test open_jtalk source directory exists`() {
        // Test that Open JTalk source is present
        val openJtalkDir = findFile("app/src/main/cpp/open_jtalk")
        assertTrue("open_jtalk source directory should exist", openJtalkDir.exists() && openJtalkDir.isDirectory)
    }

    @Test
    fun `test cmake can find open_jtalk headers`() {
        // Test that required header files exist
        val requiredHeaders = listOf(
            "app/src/main/cpp/open_jtalk/src/jpcommon/jpcommon.h",
            "app/src/main/cpp/open_jtalk/src/mecab/src/mecab.h"
        )

        requiredHeaders.forEach { headerPath ->
            val header = findFile(headerPath)
            assertTrue("Required header should exist: $headerPath", header.exists())
        }
    }
}