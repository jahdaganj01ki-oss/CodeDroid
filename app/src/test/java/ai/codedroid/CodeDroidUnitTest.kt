package ai.codedroid

import ai.codedroid.agent.BuildEngine
import ai.codedroid.data.ModelInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeDroidUnitTest {

    @Test
    fun parseFileBlocks() {
        val response = """
            Erklärung hier.
            <<<COMMIT>>> Add settings screen
            <<<FILE app/src/main/java/Main.kt>>>
            fun main() {}
            <<<END>>>
            <<<FILE ../evil.kt>>>
            bad
            <<<END>>>
        """.trimIndent()
        val parsed = BuildEngine.parse(response)
        assertEquals("Add settings screen", parsed.commitMessage)
        assertEquals(setOf("app/src/main/java/Main.kt"), parsed.files.keys)
        assertTrue(parsed.files.values.first().contains("fun main()"))
    }

    @Test
    fun freeModelDetection() {
        val free = ModelInfo(
            id = "deepseek/deepseek-chat:free", name = "DeepSeek", providerLabel = "OpenRouter",
            contextLength = 128_000, promptPrice = 0.0, completionPrice = 0.0,
            inputModalities = listOf("text"), supportedParameters = listOf("tools")
        )
        val paid = free.copy(id = "openai/gpt-5", promptPrice = 1.0, completionPrice = 2.0)
        assertTrue(free.isFree)
        assertFalse(paid.isFree)
        assertTrue(free.supportsTools)
    }

    @Test
    fun textFileDetection() {
        assertTrue(BuildEngine.isTextFile("app/src/main/java/Main.kt"))
        assertTrue(BuildEngine.isTextFile("build.gradle.kts"))
        assertFalse(BuildEngine.isTextFile("app/src/main/res/drawable/icon.png"))
    }

    @Test
    fun diffStats() {
        val (added, removed) = BuildEngine.diffStats("a\nb\n", "a\nc\nd\n")
        assertEquals(2, added)
        assertEquals(1, removed)
    }
}
