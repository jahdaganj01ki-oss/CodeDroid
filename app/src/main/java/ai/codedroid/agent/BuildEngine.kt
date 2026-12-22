package ai.codedroid.agent

data class ParsedChanges(
    val explanation: String,
    val commitMessage: String,
    val files: Map<String, String>
)

/**
 * File-block protocol for Build mode. The model answers with an explanation,
 * a commit message and complete file contents:
 *
 * <<<COMMIT>>> Short commit message
 * <<<FILE app/src/main/java/.../MainActivity.kt>>>
 * ...complete file content...
 * <<<END>>>
 */
object BuildEngine {

    const val FORMAT_INSTRUCTIONS = """
        Antworte in genau diesem Format:
        1. Kurze Erklärung, was du änderst (auf Deutsch).
        2. Eine Zeile: <<<COMMIT>>> gefolgt von einer kurzen Commit-Nachricht auf Englisch.
        3. Für jede neue oder geänderte Datei ein Block:
        <<<FILE pfad/zur/datei>>>
        ...vollständiger neuer Dateiinhalt...
        <<<END>>>
        Gib immer den vollständigen Dateiinhalt an, keine Diffs und keine Auslassungen.
        Ändere nur Dateien, die für die Aufgabe nötig sind.
    """

    fun parse(response: String): ParsedChanges {
        val files = linkedMapOf<String, String>()
        val fileRegex = Regex(
            """<<<FILE\s+([^>]+)>>>\s*\n(.*?)\n?<<<END>>>""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        fileRegex.findAll(response).forEach { match ->
            val path = match.groupValues[1].trim().trimStart('/')
            val content = match.groupValues[2]
            if (path.isNotBlank() && !path.contains("..")) {
                files[path] = if (content.endsWith("\n")) content else content + "\n"
            }
        }
        val commitMessage = Regex("""<<<COMMIT>>>\s*(.+)""")
            .find(response)?.groupValues?.get(1)?.trim()
            ?.ifBlank { null } ?: "CodeDroid build changes"
        val explanation = response
            .replace(fileRegex, "")
            .replace(Regex("""<<<COMMIT>>>.*"""), "")
            .trim()
        return ParsedChanges(explanation, commitMessage, files)
    }

    /** Renders the current project files as prompt context, capped for token safety. */
    fun projectContext(files: Map<String, String>): String {
        val builder = StringBuilder()
        builder.append("Aktuelle Dateien des Projekts:\n")
        var total = 0
        for ((path, content) in files) {
            if (total + content.length > 180_000) {
                builder.append("\n(Weitere Dateien aus Platzgründen ausgelassen.)\n")
                break
            }
            total += content.length
            builder.append("\n<<<FILE ").append(path).append(">>>\n")
            builder.append(content)
            if (!content.endsWith("\n")) builder.append("\n")
            builder.append("<<<END>>>\n")
        }
        return builder.toString()
    }

    fun isTextFile(path: String): Boolean {
        val lower = path.lowercase()
        return listOf(
            ".kt", ".kts", ".xml", ".md", ".txt", ".properties", ".toml",
            ".yml", ".yaml", ".json", ".gradle", ".gitignore", ".pro"
        ).any { lower.endsWith(it) } || lower == ".gitignore"
    }

    /** Simple line-based diff summary: (addedLines, removedLines). */
    fun diffStats(oldContent: String?, newContent: String): Pair<Int, Int> {
        val oldLines = oldContent?.lines()?.toSet() ?: emptySet()
        val newLines = newContent.lines().toSet()
        return (newLines - oldLines).size to (oldLines - newLines).size
    }
}
