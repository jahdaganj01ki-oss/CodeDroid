package ai.codedroid.net

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

data class GitHubRepo(
    val owner: String,
    val name: String,
    val fullName: String,
    val defaultBranch: String,
    val private: Boolean
)

data class ActionsRun(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val headSha: String,
    val htmlUrl: String
)

object GitHubApi {
    private const val API = "https://api.github.com"

    private fun request(
        token: String,
        method: String,
        path: String,
        body: JSONObject? = null
    ): Pair<Int, String> {
        val connection = URL(API + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        if (token.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        return code to text
    }

    private fun checked(token: String, method: String, path: String, body: JSONObject? = null): String {
        val (code, text) = request(token, method, path, body)
        if (code !in 200..299) {
            val message = runCatching { JSONObject(text).optString("message") }
                .getOrNull()?.ifBlank { null } ?: text.take(300)
            throw IllegalStateException("GitHub HTTP $code: $message")
        }
        return text
    }

    fun currentUser(token: String): String =
        JSONObject(checked(token, "GET", "/user")).optString("login")

    fun listMyRepos(token: String): List<GitHubRepo> {
        val array = JSONArray(checked(token, "GET", "/user/repos?per_page=100&sort=updated"))
        return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            GitHubRepo(
                owner = item.optJSONObject("owner")?.optString("login") ?: "",
                name = item.optString("name"),
                fullName = item.optString("full_name"),
                defaultBranch = item.optString("default_branch", "main"),
                private = item.optBoolean("private")
            )
        }
    }

    fun getRepo(token: String, owner: String, repo: String): GitHubRepo {
        val item = JSONObject(checked(token, "GET", "/repos/$owner/$repo"))
        return GitHubRepo(
            owner = item.optJSONObject("owner")?.optString("login") ?: owner,
            name = item.optString("name"),
            fullName = item.optString("full_name"),
            defaultBranch = item.optString("default_branch", "main"),
            private = item.optBoolean("private")
        )
    }

    fun createRepo(token: String, name: String, private: Boolean, description: String): GitHubRepo {
        val body = JSONObject()
            .put("name", name)
            .put("private", private)
            .put("description", description)
            .put("auto_init", true)
        val item = JSONObject(checked(token, "POST", "/user/repos", body))
        return GitHubRepo(
            owner = item.optJSONObject("owner")?.optString("login") ?: "",
            name = item.optString("name"),
            fullName = item.optString("full_name"),
            defaultBranch = item.optString("default_branch", "main"),
            private = item.optBoolean("private")
        )
    }

    fun listFiles(token: String, owner: String, repo: String, branch: String): List<String> {
        val encodedBranch = URLEncoder.encode(branch, "UTF-8")
        val json = JSONObject(
            checked(token, "GET", "/repos/$owner/$repo/git/trees/$encodedBranch?recursive=1")
        )
        val tree = json.optJSONArray("tree") ?: return emptyList()
        val files = mutableListOf<String>()
        for (i in 0 until tree.length()) {
            val item = tree.getJSONObject(i)
            if (item.optString("type") == "blob") files.add(item.optString("path"))
        }
        return files.sorted()
    }

    fun readFile(token: String, owner: String, repo: String, branch: String, path: String): String {
        val encodedPath = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val encodedBranch = URLEncoder.encode(branch, "UTF-8")
        val json = JSONObject(
            checked(token, "GET", "/repos/$owner/$repo/contents/$encodedPath?ref=$encodedBranch")
        )
        val content = json.optString("content").replace("\n", "")
        return String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
    }

    /** Pushes files as one commit on top of [branch] via the Git Data API. Returns commit SHA. */
    fun pushFiles(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        files: Map<String, String>,
        message: String
    ): String {
        val ref = JSONObject(checked(token, "GET", "/repos/$owner/$repo/git/ref/heads/$branch"))
        val headSha = ref.getJSONObject("object").getString("sha")
        val headCommit = JSONObject(checked(token, "GET", "/repos/$owner/$repo/git/commits/$headSha"))
        val baseTreeSha = headCommit.getJSONObject("tree").getString("sha")

        val treeEntries = JSONArray()
        files.forEach { (path, content) ->
            val blob = JSONObject(
                checked(
                    token, "POST", "/repos/$owner/$repo/git/blobs",
                    JSONObject().put("content", content).put("encoding", "utf-8")
                )
            )
            treeEntries.put(
                JSONObject()
                    .put("path", path)
                    .put("mode", "100644")
                    .put("type", "blob")
                    .put("sha", blob.getString("sha"))
            )
        }
        val tree = JSONObject(
            checked(
                token, "POST", "/repos/$owner/$repo/git/trees",
                JSONObject().put("base_tree", baseTreeSha).put("tree", treeEntries)
            )
        )
        val commit = JSONObject(
            checked(
                token, "POST", "/repos/$owner/$repo/git/commits",
                JSONObject()
                    .put("message", message)
                    .put("tree", tree.getString("sha"))
                    .put("parents", JSONArray().put(headSha))
            )
        )
        val commitSha = commit.getString("sha")
        checked(
            token, "PATCH", "/repos/$owner/$repo/git/refs/heads/$branch",
            JSONObject().put("sha", commitSha)
        )
        return commitSha
    }

    /** Downloads the Actions run logs (ZIP) and returns the relevant error lines. */
    fun downloadRunLogs(token: String, owner: String, repo: String, runId: Long): String {
        val connection = URL("$API/repos/$owner/$repo/actions/runs/$runId/logs")
            .openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
        val code = connection.responseCode
        val bytes: ByteArray = when (code) {
            302, 303, 307, 308 -> {
                val location = connection.getHeaderField("Location")
                    ?: throw IllegalStateException("Log-Download ohne Weiterleitung")
                connection.disconnect()
                val download = URL(location).openConnection() as HttpURLConnection
                download.connectTimeout = 20_000
                download.readTimeout = 60_000
                val data = download.inputStream.use { it.readBytes() }
                download.disconnect()
                data
            }
            in 200..299 -> connection.inputStream.use { it.readBytes() }
            else -> {
                connection.disconnect()
                throw IllegalStateException("GitHub HTTP $code beim Log-Download")
            }
        }
        val lines = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val text = zip.readBytes().toString(Charsets.UTF_8)
                    lines += text.lines()
                }
                entry = zip.nextEntry
            }
        }
        val interesting = lines.filter { line ->
            val lower = line.lowercase()
            "error" in lower || "failed" in lower || "exception" in lower ||
                line.contains("e: ") || "unresolved" in lower
        }
        val selected = if (interesting.isNotEmpty()) interesting else lines
        return selected.takeLast(200).joinToString("\n").takeLast(12000)
    }

    fun listActionsRuns(token: String, owner: String, repo: String): List<ActionsRun> {
        val json = JSONObject(
            checked(token, "GET", "/repos/$owner/$repo/actions/runs?per_page=5")
        )
        val runs = json.optJSONArray("workflow_runs") ?: return emptyList()
        return List(runs.length()) { i ->
            val item = runs.getJSONObject(i)
            ActionsRun(
                id = item.optLong("id"),
                name = item.optString("name"),
                status = item.optString("status"),
                conclusion = item.optString("conclusion").ifBlank { null },
                headSha = item.optString("head_sha"),
                htmlUrl = item.optString("html_url")
            )
        }
    }
}
