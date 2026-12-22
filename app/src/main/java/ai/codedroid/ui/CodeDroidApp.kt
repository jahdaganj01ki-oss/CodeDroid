package ai.codedroid.ui

import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ai.codedroid.CodeDroidTheme
import ai.codedroid.agent.BuildEngine
import ai.codedroid.agent.OpenCodeRuntime
import ai.codedroid.agent.ParsedChanges
import ai.codedroid.data.Account
import ai.codedroid.data.AgentMode
import ai.codedroid.data.AutoModelProfile
import ai.codedroid.data.ThemeMode
import ai.codedroid.data.AppSettings
import ai.codedroid.data.ModelInfo
import ai.codedroid.data.Project
import ai.codedroid.data.ProviderKind
import ai.codedroid.data.ProviderPreset
import ai.codedroid.data.ProviderPresets
import ai.codedroid.data.Template
import ai.codedroid.data.ReasoningEffort
import ai.codedroid.data.Store
import ai.codedroid.data.SwitchStrategy
import ai.codedroid.net.ActionsRun
import ai.codedroid.net.Attachment
import ai.codedroid.net.ChatApi
import ai.codedroid.net.GitHubApi
import ai.codedroid.net.GitHubRepo
import ai.codedroid.net.ChatException
import ai.codedroid.net.ChatMessage
import ai.codedroid.net.ProviderApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class Tab(val label: String) {
    PROJECTS("Projekte"),
    AGENT("Agent"),
    MODELS("Modelle"),
    SETTINGS("Einstellungen")
}

@Composable
fun CodeDroidApp() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var tab by remember { mutableStateOf(Tab.AGENT) }
    var accounts by remember { mutableStateOf(store.loadAccounts()) }
    var settings by remember { mutableStateOf(store.loadSettings()) }
    var models by remember { mutableStateOf(store.loadCachedModels()) }
    var modelsLoading by remember { mutableStateOf(models.isEmpty()) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var projects by remember { mutableStateOf(store.loadProjects()) }
    var selectedProjectId by remember { mutableStateOf(store.loadSelectedProjectId()) }
    var githubToken by remember { mutableStateOf(store.loadGitHubToken()) }
    val scope = rememberCoroutineScope()

    fun updateSettings(newSettings: AppSettings) {
        settings = newSettings
        store.saveSettings(newSettings)
    }

    fun reloadModels() {
        modelsLoading = true
        modelsError = null
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    if (accounts.any { it.provider == ProviderKind.OPENCODE_SERVER }) {
                        runCatching { OpenCodeRuntime.ensureStarted(context) }
                    }
                    coroutineScope {
                        val jobs = mutableListOf<kotlinx.coroutines.Deferred<List<ModelInfo>>>()
                        if (accounts.none { it.provider == ProviderKind.OPENROUTER }) {
                            jobs += async {
                                runCatching { ProviderApi.fetchModels(null) }
                                    .getOrDefault(emptyList())
                            }
                        }
                        if (accounts.none { it.provider == ProviderKind.OPENCODE_ZEN }) {
                            jobs += async {
                                runCatching {
                                    ProviderApi.fetchModels(
                                        Account("", ProviderKind.OPENCODE_ZEN, "", ProviderKind.OPENCODE_ZEN.defaultBaseUrl, "")
                                    )
                                }.getOrDefault(emptyList())
                            }
                        }
                        accounts.forEach { account ->
                            jobs += async {
                                runCatching { ProviderApi.fetchModels(account) }
                                    .getOrDefault(emptyList())
                            }
                        }
                        jobs.awaitAll().flatten()
                            .distinctBy { it.providerLabel + "|" + it.id }
                    }
                }
                if (loaded.isNotEmpty()) {
                    models = loaded
                    store.saveCachedModels(loaded)
                }
            } catch (e: Exception) {
                modelsError = e.message ?: "Modelle konnten nicht geladen werden"
            } finally {
                modelsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        reloadModels()
        if (accounts.any { it.provider == ProviderKind.OPENCODE_SERVER }) {
            withContext(Dispatchers.IO) {
                runCatching { OpenCodeRuntime.ensureStarted(context) }
            }
        }
    }

    CodeDroidTheme(settings) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        icon = {
                            Icon(
                                imageVector = when (entry) {
                                    Tab.PROJECTS -> Icons.Filled.Folder
                                    Tab.AGENT -> Icons.Filled.SmartToy
                                    Tab.MODELS -> Icons.Filled.Psychology
                                    Tab.SETTINGS -> Icons.Filled.Settings
                                },
                                contentDescription = entry.label
                            )
                        },
                        label = { Text(entry.label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Text("CodeDroid", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            when (tab) {
                Tab.PROJECTS -> ProjectsScreen(
                    projects = projects,
                    selectedProjectId = selectedProjectId,
                    githubToken = githubToken,
                    onProjectsChange = { updated ->
                        projects = updated
                        store.saveProjects(updated)
                    },
                    onSelectProject = { id ->
                        selectedProjectId = id
                        store.saveSelectedProjectId(id)
                    }
                )
                Tab.AGENT -> AgentScreen(accounts, models, settings, projects.firstOrNull { it.id == selectedProjectId }, githubToken, { updateSettings(it) }) { tab = Tab.MODELS }
                Tab.MODELS -> ModelsScreen(
                    models = models,
                    loading = modelsLoading,
                    error = modelsError,
                    selectedModelId = settings.selectedModelId,
                    onReload = { reloadModels() },
                    onSelect = { model ->
                        updateSettings(
                            settings.copy(
                                selectedModelId = model.id,
                                selectedProviderLabel = model.providerLabel
                            )
                        )
                    }
                )
                Tab.SETTINGS -> SettingsScreen(
                    accounts = accounts,
                    settings = settings,
                    githubToken = githubToken,
                    onGitHubTokenChange = { token ->
                        githubToken = token
                        store.saveGitHubToken(token)
                    },
                    onAccountsChange = { updated ->
                        accounts = updated
                        store.saveAccounts(updated)
                        reloadModels()
                    },
                    onSettingsChange = { updateSettings(it) }
                )
            }
        }
    }
    }
    }
}


@Composable
private fun MessageContent(content: String) {
    val parts = content.split("```")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEachIndexed { index, part ->
            if (part.isBlank()) return@forEachIndexed
            if (index % 2 == 1) {
                val code = part.substringAfter("\n", part).trimEnd()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.shapes.small
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = highlightCode(code),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                Text(part.trim(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun highlightCode(code: String): AnnotatedString = buildAnnotatedString {
    val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "if", "else", "when",
        "for", "while", "return", "import", "package", "private", "public",
        "suspend", "override", "data", "enum", "try", "catch", "null", "true",
        "false", "this", "new", "void", "int", "string", "bool", "def", "async", "await"
    )
    val tokenRegex = Regex(
        "(//[^\\n]*)|(\"[^\"]*\")|('[^']*')|\\b(\\d+)\\b|\\b([A-Za-z_][A-Za-z0-9_]*)\\b"
    )
    var last = 0
    tokenRegex.findAll(code).forEach { match ->
        if (match.range.first > last) append(code.substring(last, match.range.first))
        val token = match.value
        val color = when {
            token.startsWith("//") -> Color(0xFF8A8A9E)
            token.startsWith("\"") || token.startsWith("'") -> Color(0xFF7EE787)
            token.first().isDigit() -> Color(0xFFFFA657)
            token in keywords -> Color(0xFFC792EA)
            token.first().isUpperCase() -> Color(0xFF79C0FF)
            else -> null
        }
        if (color != null) {
            withStyle(SpanStyle(color = color)) { append(token) }
        } else {
            append(token)
        }
        last = match.range.last + 1
    }
    if (last < code.length) append(code.substring(last))
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun ProjectsScreen(
    projects: List<Project>,
    selectedProjectId: String,
    githubToken: String,
    onProjectsChange: (List<Project>) -> Unit,
    onSelectProject: (String) -> Unit
) {
    var showNew by remember { mutableStateOf(false) }
    var showExisting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf<List<String>>(emptyList()) }
    var fileContent by remember { mutableStateOf<Pair<String, String>?>(null) }
    var runs by remember { mutableStateOf<List<ActionsRun>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val selected = projects.firstOrNull { it.id == selectedProjectId }

    fun loadProjectDetails(project: Project) {
        if (githubToken.isBlank()) {
            status = "GitHub-Token fehlt (Einstellungen → GitHub)."
            return
        }
        busy = true
        scope.launch {
            try {
                val (loadedFiles, loadedRuns) = withContext(Dispatchers.IO) {
                    GitHubApi.listFiles(githubToken, project.owner, project.repo, project.branch) to
                        GitHubApi.listActionsRuns(githubToken, project.owner, project.repo)
                }
                files = loadedFiles
                runs = loadedRuns
                status = null
            } catch (e: Exception) {
                status = "Fehler: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(selectedProjectId) {
        fileContent = null
        files = emptyList()
        runs = emptyList()
        selected?.let { loadProjectDetails(it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showNew = true }) { Text("Neues Projekt") }
            OutlinedButton(onClick = { showExisting = true }) { Text("Vorhandenes Repo") }
        }
        if (githubToken.isBlank()) {
            Text(
                "Tipp: In den Einstellungen unter „GitHub“ einen Token eintragen, " +
                    "damit Repos erstellt, Dateien geladen und Builds angezeigt werden können.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        if (projects.isEmpty()) {
            Text("Noch keine Projekte.")
        }
        projects.forEach { project ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectProject(project.id) }
            ) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            (if (project.id == selectedProjectId) "✓ " else "") + project.name,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "${project.fullName} · ${project.branch}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = {
                        onProjectsChange(projects - project)
                        if (project.id == selectedProjectId) onSelectProject("")
                    }) { Text("Entfernen") }
                }
            }
        }

        if (selected != null) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Builds (GitHub Actions)", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(
                    onClick = { loadProjectDetails(selected) },
                    enabled = !busy
                ) { Text(if (busy) "Lädt …" else "Aktualisieren") }
            }
            if (runs.isEmpty() && !busy) Text("Keine Actions-Läufe gefunden.", style = MaterialTheme.typography.bodySmall)
            runs.forEach { run ->
                Text(
                    "• ${run.name} — ${run.status}" +
                        (run.conclusion?.let { " / $it" } ?: "") +
                        " (${run.headSha.take(7)})",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text("Dateien (${files.size})", style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(files) { path ->
                    Text(
                        path,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    try {
                                        val content = withContext(Dispatchers.IO) {
                                            GitHubApi.readFile(
                                                githubToken, selected.owner, selected.repo,
                                                selected.branch, path
                                            )
                                        }
                                        fileContent = path to content
                                    } catch (e: Exception) {
                                        status = "Fehler: ${e.message}"
                                    }
                                }
                            }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    fileContent?.let { (path, content) ->
        AlertDialog(
            onDismissRequest = { fileContent = null },
            title = { Text(path, style = MaterialTheme.typography.titleSmall) },
            text = {
                Text(
                    content.take(20000),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { fileContent = null }) { Text("Schließen") }
            }
        )
    }

    if (showNew) {
        NewProjectDialog(
            onDismiss = { showNew = false },
            onCreate = { name, packageName, repoName, private ->
                showNew = false
                if (githubToken.isBlank()) {
                    status = "GitHub-Token fehlt (Einstellungen → GitHub)."
                    return@NewProjectDialog
                }
                busy = true
                status = "Repo wird erstellt und Vorlage gepusht …"
                scope.launch {
                    try {
                        val project = withContext(Dispatchers.IO) {
                            val repo = GitHubApi.createRepo(
                                githubToken, repoName, private, "Android-App, erstellt mit CodeDroid"
                            )
                            GitHubApi.pushFiles(
                                githubToken, repo.owner, repo.name, repo.defaultBranch,
                                Template.files(name, packageName),
                                "Initial Android scaffold (CodeDroid)"
                            )
                            Project(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                owner = repo.owner,
                                repo = repo.name,
                                branch = repo.defaultBranch,
                                packageName = packageName
                            )
                        }
                        onProjectsChange(projects + project)
                        onSelectProject(project.id)
                        status = "Projekt „$name“ erstellt — der erste Actions-Build läuft."
                    } catch (e: Exception) {
                        status = "Fehler: ${e.message}"
                    } finally {
                        busy = false
                    }
                }
            }
        )
    }

    if (showExisting) {
        ExistingRepoDialog(
            githubToken = githubToken,
            onDismiss = { showExisting = false },
            onAdd = { owner, repo, branch ->
                showExisting = false
                val project = Project(
                    id = UUID.randomUUID().toString(),
                    name = repo,
                    owner = owner,
                    repo = repo,
                    branch = branch.ifBlank { "main" }
                )
                onProjectsChange(projects + project)
                onSelectProject(project.id)
            }
        )
    }
}

@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("com.example.app") }
    var repoName by remember { mutableStateOf("") }
    var private by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neues Projekt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (repoName.isBlank()) repoName = it.replace(" ", "-")
                    },
                    label = { Text("App-Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Paketname") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = repoName,
                    onValueChange = { repoName = it },
                    label = { Text("GitHub-Repo-Name") },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Privates Repo")
                    Switch(checked = private, onCheckedChange = { private = it })
                }
                Text(
                    "Erstellt das Repo und pusht die Compose-Vorlage inkl. Actions-Workflow auf main.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim(), packageName.trim(), repoName.trim(), private) },
                enabled = name.isNotBlank() && packageName.contains(".") && repoName.isNotBlank()
            ) { Text("Erstellen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun ExistingRepoDialog(
    githubToken: String,
    onDismiss: () -> Unit,
    onAdd: (String, String, String) -> Unit
) {
    var ownerRepo by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("main") }
    var myRepos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (githubToken.isNotBlank()) {
            try {
                myRepos = withContext(Dispatchers.IO) { GitHubApi.listMyRepos(githubToken) }
            } catch (e: Exception) {
                loadError = e.message
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vorhandenes Repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ownerRepo,
                    onValueChange = { ownerRepo = it },
                    label = { Text("owner/repo") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("Branch") },
                    singleLine = true
                )
                loadError?.let { Text("Repos konnten nicht geladen werden: $it", style = MaterialTheme.typography.bodySmall) }
                if (myRepos.isNotEmpty()) {
                    Text("Deine Repos:", style = MaterialTheme.typography.titleSmall)
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(myRepos) { repo ->
                            Text(
                                repo.fullName + if (repo.private) " (privat)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ownerRepo = repo.fullName
                                        branch = repo.defaultBranch
                                    }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parts = ownerRepo.trim().trim('/').split("/")
                    if (parts.size == 2) onAdd(parts[0], parts[1], branch.trim())
                },
                enabled = ownerRepo.count { it == '/' } == 1
            ) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

private data class PendingBuild(
    val changes: ParsedChanges,
    val currentFiles: Map<String, String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentScreen(
    accounts: List<Account>,
    models: List<ModelInfo>,
    settings: AppSettings,
    project: Project?,
    githubToken: String,
    onSettingsChange: (AppSettings) -> Unit,
    onPickModel: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(AgentMode.ASK) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var messages by remember(project?.id) {
        mutableStateOf(
            Store(context).loadChat(project?.id ?: "")
                .map { (role, content) -> ChatMessage(role, content) }
        )
    }
    LaunchedEffect(messages, sending) {
        if (!sending) {
            Store(context).saveChat(
                project?.id ?: "",
                messages.filter { it.content.isNotBlank() }
                    .map { it.role to it.content }
            )
        }
    }
    var status by remember { mutableStateOf<String?>(null) }
    var roundRobinIndex by remember { mutableStateOf(0) }
    var pendingBuild by remember { mutableStateOf<PendingBuild?>(null) }
    val scope = rememberCoroutineScope()
    var sendJob by remember { mutableStateOf<Job?>(null) }
    var attachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        try {
                            val resolver = context.contentResolver
                            val mime = resolver.getType(uri) ?: "application/octet-stream"
                            var name = "Datei"
                            resolver.query(uri, null, null, null, null)?.use { cursor ->
                                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (index >= 0 && cursor.moveToFirst()) {
                                    name = cursor.getString(index) ?: name
                                }
                            }
                            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: return@mapNotNull null
                            if (bytes.size > 10 * 1024 * 1024) return@mapNotNull null
                            val textLike = mime.startsWith("text/") ||
                                listOf(".md", ".txt", ".kt", ".kts", ".java", ".xml", ".json",
                                    ".gradle", ".properties", ".py", ".js", ".ts", ".html",
                                    ".css", ".csv", ".log").any { name.lowercase().endsWith(it) }
                            if (textLike) {
                                Attachment(name, mime, text = String(bytes, Charsets.UTF_8))
                            } else {
                                Attachment(
                                    name, mime,
                                    base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                )
                            }
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
                attachments = (attachments + loaded).take(5)
                if (loaded.size < uris.size) {
                    status = "Einige Dateien konnten nicht geladen werden (max. 10 MB pro Datei)."
                }
            }
        }
    }

    fun systemPrompt(): String {
        val projectContext = project?.let {
            " Aktuelles Projekt: ${it.name} (GitHub: ${it.fullName}, Branch ${it.branch})."
        } ?: ""
        return when (mode) {
            AgentMode.ASK -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
                "Ask-Modus: Beantworte Fragen und erkläre Code. Ändere nichts. Antworte auf Deutsch."
            AgentMode.PLAN -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
                "Plan-Modus: Erstelle einen konkreten Umsetzungsplan mit Schritten, betroffenen Dateien, " +
                "Risiken und offenen Rückfragen. Schreibe noch keinen Code. Antworte auf Deutsch."
            AgentMode.BUILD -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
                "Build-Modus: Setze die Aufgabe um. Antworte auf Deutsch.\n" +
                BuildEngine.FORMAT_INSTRUCTIONS
        } + projectContext
    }

    fun orderedAccounts(): List<Account> {
        val candidates = accounts.filter { it.providerLabel == settings.selectedProviderLabel }
        return when (settings.switchStrategy) {
            SwitchStrategy.MANUAL -> candidates.take(1)
            SwitchStrategy.ROUND_ROBIN -> {
                if (candidates.isEmpty()) candidates else {
                    val start = roundRobinIndex % candidates.size
                    roundRobinIndex += 1
                    candidates.drop(start) + candidates.take(start)
                }
            }
            SwitchStrategy.AUTO_ON_ERROR, SwitchStrategy.PRIORITY -> candidates
        }
    }

    val pendingContent = StringBuilder()
    val pendingReasoning = StringBuilder()
    var flushScheduled = false

    fun appendToLast(contentDelta: String, reasoningDelta: String) {
        synchronized(pendingContent) {
            pendingContent.append(contentDelta)
            pendingReasoning.append(reasoningDelta)
            if (flushScheduled) return
            flushScheduled = true
        }
        scope.launch(Dispatchers.Main) {
            delay(50)
            val content: String
            val reasoning: String
            synchronized(pendingContent) {
                content = pendingContent.toString()
                reasoning = pendingReasoning.toString()
                pendingContent.setLength(0)
                pendingReasoning.setLength(0)
                flushScheduled = false
            }
            val current = messages
            if (current.isNotEmpty() && (content.isNotEmpty() || reasoning.isNotEmpty())) {
                val last = current.last()
                messages = current.dropLast(1) + last.copy(
                    content = last.content + content,
                    reasoning = last.reasoning + reasoning
                )
            }
        }
    }

    fun setLastContent(content: String) {
        val current = messages
        if (current.isNotEmpty()) {
            messages = current.dropLast(1) + current.last().copy(content = content)
        }
    }

    /** Streams a model answer into the last assistant message, switching accounts per strategy. */
    suspend fun callModel(promptMessages: List<ChatMessage>): String {
        // Auto free model: score all free models of configured providers for
        // this task and try them in rank order (strictly free). Learned
        // health (failures/successes) influences the ranking.
        if (settings.autoFreeModel) {
            val lastUser = promptMessages.lastOrNull { it.role == "user" }
            val needsVision = lastUser?.attachments?.any {
                it.isImage && it.base64.isNotBlank()
            } == true
            val needsFile = lastUser?.attachments?.any {
                !it.isImage && it.text.isBlank() && it.base64.isNotBlank()
            } == true
            val promptChars = promptMessages.sumOf { it.content.length }
            val store = Store(context)
            val health = store.loadModelHealth()
            val now = System.currentTimeMillis()
            fun healthScore(model: ModelInfo): Int {
                val raw = health["${model.providerLabel}|${model.id}"] ?: return 0
                val parts = raw.split(",")
                val fails = parts.getOrNull(0)?.toIntOrNull() ?: 0
                val lastFail = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val successes = parts.getOrNull(2)?.toIntOrNull() ?: 0
                var score = minOf(successes, 5) * 2
                if (now - lastFail < 30 * 60_000L) score -= 40 + fails * 5
                else if (now - lastFail < 6 * 60 * 60_000L) score -= fails * 4
                return score
            }
            fun score(model: ModelInfo): Int {
                val id = model.id.lowercase()
                var s = 0
                // Coding strength by family
                s += when {
                    "deepseek" in id -> 30
                    "qwen" in id && "coder" in id -> 30
                    "glm" in id -> 26
                    "kimi" in id -> 26
                    "qwen" in id -> 24
                    "llama" in id -> 18
                    "gemma" in id -> 16
                    "mistral" in id || "mixtral" in id -> 16
                    "gpt-oss" in id -> 20
                    "big-pickle" in id -> 22
                    else -> 10
                }
                if (model.contextLength >= 200_000) s += 12
                else if (model.contextLength >= 128_000) s += 9
                else if (model.contextLength >= 32_000) s += 4
                if (promptChars > 60_000 && model.contextLength in 1..64_000) s -= 25
                if (model.supportsReasoning) s += 6
                if (model.supportsTools) s += 4
                if (model.isVision) s += 3
                val small = listOf("mini", "small", "flash", "lite", "nano", "8b", "7b", "3b", "1b")
                    .any { it in id }
                val large = listOf("70b", "72b", "120b", "235b", "405b", "max", "ultra", "pro")
                    .any { it in id }
                when (settings.autoModelProfile) {
                    AutoModelProfile.QUALITY -> {
                        if (large) s += 12
                        if (small) s -= 8
                        if (mode == AgentMode.BUILD || mode == AgentMode.PLAN) s += if (large) 6 else 0
                    }
                    AutoModelProfile.BALANCED -> {
                        if (large) s += 5
                        if (small && mode == AgentMode.ASK) s += 5
                    }
                    AutoModelProfile.SPEED -> {
                        if (small) s += 14
                        if (large) s -= 10
                        if (mode == AgentMode.BUILD && small) s -= 12
                    }
                }
                s += healthScore(model)
                return s
            }
            val candidates = models
                .filter { it.isFree }
                .filter { model -> accounts.any { it.providerLabel == model.providerLabel } }
                .filter { !needsVision || it.isVision }
                .filter { model ->
                    // Binary files/images cannot go through embedded OpenCode.
                    !(needsVision || needsFile) || accounts.any {
                        it.providerLabel == model.providerLabel &&
                            it.provider != ProviderKind.OPENCODE_SERVER
                    }
                }
                .sortedByDescending { score(it) }
                .take(6)
            if (candidates.isEmpty()) {
                throw IllegalStateException(
                    "Auto-Free-Modell: kein geeignetes Free-Modell gefunden " +
                        "(strikt Free). Bitte Provider-Accounts prüfen und Modelle neu laden."
                )
            }
            var autoError: String? = null
            for ((index, candidate) in candidates.withIndex()) {
                val candidateAccounts = accounts.filter {
                    it.providerLabel == candidate.providerLabel &&
                        (!(needsVision || needsFile) ||
                            it.provider != ProviderKind.OPENCODE_SERVER)
                }
                for (account in candidateAccounts) {
                    try {
                        status = "Auto (${settings.autoModelProfile.label}): " +
                            "${candidate.providerLabel} · ${candidate.id}" +
                            if (index > 0) " (Fallback ${index + 1})" else ""
                        if (index > 0 || account != candidateAccounts.first()) setLastContent("")
                        val builder = StringBuilder()
                        withContext(Dispatchers.IO) {
                            ChatApi.streamChat(
                                account = account,
                                modelId = candidate.id,
                                messages = promptMessages,
                                settings = settings,
                                modelSupportsReasoning = candidate.supportsReasoning
                            ) { contentDelta, reasoningDelta ->
                                builder.append(contentDelta)
                                appendToLast(contentDelta, reasoningDelta)
                            }
                        }
                        val key = "${candidate.providerLabel}|${candidate.id}"
                        val parts = (health[key] ?: "0,0,0").split(",")
                        health[key] = "${parts.getOrNull(0)?.toIntOrNull() ?: 0}," +
                            "${parts.getOrNull(1)?.toLongOrNull() ?: 0L}," +
                            "${(parts.getOrNull(2)?.toIntOrNull() ?: 0) + 1}"
                        store.saveModelHealth(health)
                        status = "Auto-Antwort über ${candidate.providerLabel} · ${candidate.id}."
                        return builder.toString()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        autoError = e.message
                        val key = "${candidate.providerLabel}|${candidate.id}"
                        val parts = (health[key] ?: "0,0,0").split(",")
                        health[key] = "${(parts.getOrNull(0)?.toIntOrNull() ?: 0) + 1}," +
                            "$now,${parts.getOrNull(2)?.toIntOrNull() ?: 0}"
                        store.saveModelHealth(health)
                        setLastContent("")
                    }
                }
            }
            throw IllegalStateException(
                "Auto-Free-Modell: alle ${candidates.size} Kandidaten fehlgeschlagen" +
                    (autoError?.let { " (zuletzt: $it)" } ?: "")
            )
        }
        // Binary attachments (images/PDF) cannot be read via the embedded
        // OpenCode generate endpoint, and need a vision-capable model.
        // Temporarily switch to a vision model of another configured
        // provider for this answer only; the selection stays unchanged,
        // so the next message automatically uses the original model again.
        val binaryAttachments = promptMessages.lastOrNull { it.role == "user" }
            ?.attachments?.filter { it.text.isBlank() && it.base64.isNotBlank() }
            ?: emptyList()
        if (binaryAttachments.isNotEmpty()) {
            val selectedModel = models.firstOrNull { it.id == settings.selectedModelId }
            val selectedIsOpenCodeServer = accounts.any {
                it.providerLabel == settings.selectedProviderLabel &&
                    it.provider == ProviderKind.OPENCODE_SERVER
            }
            val needsSwitch = selectedIsOpenCodeServer ||
                (binaryAttachments.any { it.isImage } && selectedModel?.isVision != true)
            if (needsSwitch) {
                val visionModel = models
                    .filter { it.isVision && it.providerLabel != settings.selectedProviderLabel }
                    .filter { model ->
                        accounts.any {
                            it.providerLabel == model.providerLabel &&
                                it.provider != ProviderKind.OPENCODE_SERVER
                        }
                    }
                    .sortedWith(
                        compareByDescending<ModelInfo> { it.isFree }
                            .thenBy { it.name.lowercase() }
                    )
                    .firstOrNull()
                val visionAccounts = visionModel?.let { model ->
                    accounts.filter {
                        it.providerLabel == model.providerLabel &&
                            it.provider != ProviderKind.OPENCODE_SERVER
                    }
                } ?: emptyList()
                if (visionModel != null && visionAccounts.isNotEmpty()) {
                    status = "Anhang braucht ein Vision-Modell — wechsle vorübergehend zu " +
                        "${visionModel.providerLabel} · ${visionModel.id} …"
                    var visionError: String? = null
                    for (visionAccount in visionAccounts) {
                        try {
                            val builder = StringBuilder()
                            withContext(Dispatchers.IO) {
                                ChatApi.streamChat(
                                    account = visionAccount,
                                    modelId = visionModel.id,
                                    messages = promptMessages,
                                    settings = settings,
                                    modelSupportsReasoning = visionModel.supportsReasoning
                                ) { contentDelta, reasoningDelta ->
                                    builder.append(contentDelta)
                                    appendToLast(contentDelta, reasoningDelta)
                                }
                            }
                            status = "Antwort über Vision-Modell " +
                                "${visionModel.providerLabel} · ${visionModel.id}. " +
                                "Zurück zu ${settings.selectedProviderLabel} · " +
                                "${settings.selectedModelId}."
                            return builder.toString()
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            visionError = e.message
                            setLastContent("")
                        }
                    }
                    status = "Vision-Modell ${visionModel.id} fehlgeschlagen" +
                        (visionError?.let { " ($it)" } ?: "") +
                        " — versuche es mit dem gewählten Modell."
                } else {
                    status = "Kein Vision-Modell eines anderen Providers verfügbar — " +
                        "bitte einen weiteren Provider-Account hinzufügen und Modelle neu laden."
                }
            }
        }
        val ordered = orderedAccounts()
        if (ordered.isEmpty()) {
            throw IllegalStateException(
                "Kein Account für ${settings.selectedProviderLabel}. " +
                    "Bitte in den Einstellungen einen Account hinzufügen."
            )
        }
        val modelSupportsReasoning = models.firstOrNull { it.id == settings.selectedModelId }
            ?.supportsReasoning ?: (settings.selectedProviderLabel == ProviderKind.OPENROUTER.label)
        var lastError: String? = null
        var freeTierGate = false
        for ((index, account) in ordered.withIndex()) {
            try {
                if (index > 0) {
                    status = "Wechsle zu Account „${account.name}“ …"
                    setLastContent("")
                }
                val builder = StringBuilder()
                withContext(Dispatchers.IO) {
                    ChatApi.streamChat(
                        account = account,
                        modelId = settings.selectedModelId,
                        messages = promptMessages,
                        settings = settings,
                        modelSupportsReasoning = modelSupportsReasoning
                    ) { contentDelta, reasoningDelta ->
                        builder.append(contentDelta)
                        appendToLast(contentDelta, reasoningDelta)
                    }
                }
                if (index > 0) status = "Antwort über Account „${account.name}“."
                return builder.toString()
            } catch (e: ChatException) {
                lastError = e.message
                if (e.isFreeTierGate) freeTierGate = true
                if (!e.isRetryableWithNextAccount) break
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e.message ?: e.javaClass.simpleName
                if (settings.switchStrategy == SwitchStrategy.MANUAL) break
            }
        }
        // Free models restricted to the provider's own client (e.g. OpenCode Zen):
        // fall back to a free model of another configured provider instead of aborting.
        if (freeTierGate) {
            val family = settings.selectedModelId.substringBefore("-").lowercase()
            val fallbackModel = models
                .filter { it.isFree && it.providerLabel != settings.selectedProviderLabel }
                .filter { model -> accounts.any { it.providerLabel == model.providerLabel } }
                .sortedByDescending { it.id.lowercase().contains(family) }
                .firstOrNull()
            val fallbackAccount = fallbackModel?.let { model ->
                accounts.firstOrNull { it.providerLabel == model.providerLabel }
            }
            if (fallbackModel != null && fallbackAccount != null) {
                status = "Free-Modell bei ${settings.selectedProviderLabel} nur im eigenen Client — " +
                    "weiche aus auf ${fallbackModel.providerLabel} · ${fallbackModel.id} …"
                setLastContent("")
                val builder = StringBuilder()
                withContext(Dispatchers.IO) {
                    ChatApi.streamChat(
                        account = fallbackAccount,
                        modelId = fallbackModel.id,
                        messages = promptMessages,
                        settings = settings,
                        modelSupportsReasoning = fallbackModel.supportsReasoning
                    ) { contentDelta, reasoningDelta ->
                        builder.append(contentDelta)
                        appendToLast(contentDelta, reasoningDelta)
                    }
                }
                status = "Antwort über Fallback ${fallbackModel.providerLabel} · ${fallbackModel.id}."
                return builder.toString()
            }
        }
        throw IllegalStateException(lastError ?: "Unbekannter Fehler")
    }

    suspend fun pushAndFixLoop(initial: PendingBuild) {
        val currentProject = project ?: return
        var currentFiles = initial.currentFiles
        var changes = initial.changes
        for (round in 0..settings.fixLoopRounds) {
            status = if (round == 0) "Pushe auf ${currentProject.branch} …"
            else "Fix-Runde $round: pushe Korrektur …"
            val commitSha = withContext(Dispatchers.IO) {
                GitHubApi.pushFiles(
                    githubToken, currentProject.owner, currentProject.repo,
                    currentProject.branch, changes.files, changes.commitMessage
                )
            }
            currentFiles = currentFiles + changes.files
            status = "Commit ${commitSha.take(7)} gepusht — Build läuft …"
            var run: ActionsRun? = null
            for (attempt in 0 until 48) {
                delay(if (attempt < 4) 8_000 else if (attempt < 12) 15_000 else 25_000)
                val runs = withContext(Dispatchers.IO) {
                    GitHubApi.listActionsRuns(githubToken, currentProject.owner, currentProject.repo)
                }
                run = runs.firstOrNull { it.headSha == commitSha }
                if (run != null) {
                    status = "Build ${run.status}" + (run.conclusion?.let { " / $it" } ?: "") +
                        " (Commit ${commitSha.take(7)})"
                    if (run.status == "completed") break
                }
            }
            val finishedRun = run
            if (finishedRun == null || finishedRun.status != "completed") {
                status = "Build-Status konnte nicht ermittelt werden. " +
                    "Bitte im Projekte-Tab nachsehen."
                return
            }
            if (finishedRun.conclusion == "success") {
                status = "Build grün ✅ Debug-APK liegt als Artifact im Actions-Lauf bereit."
                return
            }
            if (round >= settings.fixLoopRounds) {
                status = "Build rot nach ${settings.fixLoopRounds} Fix-Runden. " +
                    "Logs im Projekte-Tab bzw. auf GitHub ansehen."
                return
            }
            status = "Build rot — lese Logs und lasse das Modell korrigieren …"
            val logs = withContext(Dispatchers.IO) {
                GitHubApi.downloadRunLogs(
                    githubToken, currentProject.owner, currentProject.repo, finishedRun.id
                )
            }
            messages = messages + ChatMessage("assistant", "")
            val fixResponse = callModel(
                listOf(
                    ChatMessage("system", systemPrompt()),
                    ChatMessage(
                        "user",
                        "Der GitHub-Actions-Build ist fehlgeschlagen. Behebe die Ursache.\n\n" +
                            "Build-Logs (Auszug):\n$logs\n\n" +
                            BuildEngine.projectContext(currentFiles)
                    )
                )
            )
            val fixChanges = BuildEngine.parse(fixResponse)
            if (fixChanges.files.isEmpty()) {
                setLastContent(fixResponse)
                status = "Das Modell hat keine Dateiänderungen geliefert. Fix-Loop gestoppt."
                return
            }
            setLastContent(
                fixChanges.explanation + "\n\nGeänderte Dateien:\n" +
                    fixChanges.files.keys.joinToString("\n") { "• $it" }
            )
            changes = fixChanges
        }
    }

    fun startPush(pending: PendingBuild) {
        pendingBuild = null
        sending = true
        sendJob = scope.launch {
            try {
                pushAndFixLoop(pending)
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = "Abgebrochen."
            } catch (e: Exception) {
                status = "Fehler: ${e.message}"
            } finally {
                sending = false
            }
        }
    }

    fun sendBuild(text: String) {
        val currentProject = project
        if (currentProject == null) {
            status = "Bitte zuerst im Projekte-Tab ein Projekt auswählen."
            return
        }
        if (githubToken.isBlank()) {
            status = "GitHub-Token fehlt (Einstellungen → GitHub)."
            return
        }
        input = ""
        status = "Lade Projektdateien …"
        val history = messages + ChatMessage("user", text)
        messages = history + ChatMessage("assistant", "")
        sending = true
        sendJob = scope.launch {
            try {
                val currentFiles = withContext(Dispatchers.IO) {
                    val paths = GitHubApi.listFiles(
                        githubToken, currentProject.owner, currentProject.repo, currentProject.branch
                    ).filter { BuildEngine.isTextFile(it) }.take(60)
                    coroutineScope {
                        paths.map { path ->
                            async {
                                path to runCatching {
                                    GitHubApi.readFile(
                                        githubToken, currentProject.owner, currentProject.repo,
                                        currentProject.branch, path
                                    )
                                }.getOrDefault("")
                            }
                        }.awaitAll().toMap()
                            .filterValues { it.isNotEmpty() && it.length < 60_000 }
                    }
                }
                status = null
                val lastPlan = history.lastOrNull { it.role == "assistant" }?.content
                    ?.take(4000)?.let { "\n\nVorheriger Plan/Kontext:\n$it" } ?: ""
                val response = callModel(
                    listOf(
                        ChatMessage("system", systemPrompt()),
                        ChatMessage(
                            "user",
                            "Aufgabe: $text$lastPlan\n\n" + BuildEngine.projectContext(currentFiles)
                        )
                    )
                )
                val parsed = BuildEngine.parse(response)
                if (parsed.files.isEmpty()) {
                    status = "Keine Dateiänderungen in der Antwort gefunden."
                    return@launch
                }
                setLastContent(
                    parsed.explanation + "\n\nGeänderte Dateien:\n" +
                        parsed.files.keys.joinToString("\n") { "• $it" }
                )
                val pending = PendingBuild(parsed, currentFiles)
                if (settings.diffApproval) {
                    pendingBuild = pending
                    status = "Änderungen bereit — bitte prüfen und freigeben."
                } else {
                    pushAndFixLoop(pending)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = "Abgebrochen."
            } catch (e: Exception) {
                status = "Fehler: ${e.message}"
            } finally {
                sending = false
            }
        }
    }

    fun send() {
        val text = input.trim()
        if ((text.isBlank() && attachments.isEmpty()) || sending) return
        if (settings.selectedModelId.isBlank() && !settings.autoFreeModel) {
            status = "Bitte zuerst ein Modell auswählen."
            return
        }
        if (mode == AgentMode.BUILD) {
            sendBuild(text)
            return
        }
        input = ""
        status = null
        val sentAttachments = attachments
        attachments = emptyList()
        val displayText = text.ifBlank { "Bitte sieh dir die Anhänge an." } +
            if (sentAttachments.isEmpty()) "" else
                "\n\nAnhänge: " + sentAttachments.joinToString(", ") { it.name }
        val history = messages + ChatMessage("user", displayText, attachments = sentAttachments)
        messages = history + ChatMessage("assistant", "")
        sending = true
        sendJob = scope.launch {
            try {
                callModel(listOf(ChatMessage("system", systemPrompt())) + history)
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = "Abgebrochen."
            } catch (e: Exception) {
                status = "Fehler: ${e.message}"
                if (messages.lastOrNull()?.content.isNullOrBlank()) messages = history
            } finally {
                sending = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SingleChoiceSegmentedButtonRow {
                AgentMode.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = mode == entry,
                        onClick = { mode = entry },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index, count = AgentMode.entries.size
                        )
                    ) { Text(entry.label) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (messages.isNotEmpty() && !sending) {
                TextButton(onClick = {
                    messages = emptyList()
                    status = null
                    pendingBuild = null
                }) { Text("Leeren") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bestes Free-Modell automatisch")
            Switch(
                checked = settings.autoFreeModel,
                onCheckedChange = { onSettingsChange(settings.copy(autoFreeModel = it)) }
            )
        }
        if (settings.autoFreeModel) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoModelProfile.entries.forEach { profile ->
                    Chip(profile.label, settings.autoModelProfile == profile) {
                        onSettingsChange(settings.copy(autoModelProfile = profile))
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (settings.autoFreeModel)
                        "Auto-Free-Modell (${settings.autoModelProfile.label}, strikt Free)"
                    else if (settings.selectedModelId.isBlank()) "Kein Modell ausgewählt"
                    else "${settings.selectedProviderLabel} · ${settings.selectedModelId}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Reasoning: ${settings.reasoningEffort.label}" +
                        (if (settings.reasoningExclude) " (Ausgabe ausgeblendet)" else "") +
                        " · Wechsel: ${settings.switchStrategy.label}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = project?.let { "Projekt: ${it.name} (${it.fullName} · ${it.branch})" }
                        ?: "Kein Projekt ausgewählt",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = onPickModel) { Text("Modell wählen") }
            }
        }
        status?.let { currentStatus ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    currentStatus,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                if (currentStatus.startsWith("Fehler") && !sending) {
                    TextButton(onClick = {
                        val lastUser = messages.lastOrNull { it.role == "user" }
                            ?.content?.substringBefore("\n\nAnhänge:")
                        if (!lastUser.isNullOrBlank()) {
                            input = lastUser
                            status = "Nachricht wiederhergestellt — auf Senden tippen."
                        }
                    }) { Text("Erneut versuchen") }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                val isUser = message.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        modifier = Modifier.widthIn(max = 340.dp),
                        shape = MaterialTheme.shapes.large,
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 2.dp
                    ) {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                if (isUser) "Du" else "CodeDroid",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (message.reasoning.isNotBlank() && !settings.reasoningExclude) {
                                Text(
                                    message.reasoning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MessageContent(
                                message.content.ifBlank { if (sending) "…" else "" }
                            )
                        }
                    }
                }
            }
        }
        pendingBuild?.let { pending ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Änderungen freigeben?", style = MaterialTheme.typography.titleSmall)
                    Text("Commit: ${pending.changes.commitMessage}", style = MaterialTheme.typography.bodySmall)
                    pending.changes.files.forEach { (path, content) ->
                        val old = pending.currentFiles[path]
                        val (added, removed) = BuildEngine.diffStats(old, content)
                        Text(
                            "• $path " + if (old == null) "(neu, +$added Zeilen)"
                            else "(+$added / -$removed Zeilen)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        "Nach dem Push wird der Build beobachtet; bei Fehlern korrigiert " +
                            "das Modell automatisch (max. ${settings.fixLoopRounds} Runden).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { startPush(pending) }) { Text("Pushen & Build beobachten") }
                        TextButton(onClick = {
                            pendingBuild = null
                            status = "Änderungen verworfen."
                        }) { Text("Verwerfen") }
                    }
                }
            }
        }
        if (attachments.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attachments.forEach { attachment ->
                    Chip(attachment.name + " ✕", true) {
                        attachments = attachments - attachment
                    }
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = {
                Text(
                    when (mode) {
                        AgentMode.ASK -> "Frage stellen"
                        AgentMode.PLAN -> "Aufgabe für den Plan beschreiben"
                        AgentMode.BUILD -> "Aufgabe beschreiben (ändert Dateien im Projekt)"
                    }
                )
            },
            minLines = 2,
            enabled = !sending
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("*/*")) },
                enabled = !sending
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null)
                Spacer(Modifier.widthIn(min = 6.dp))
                Text("Anhängen")
            }
            Spacer(Modifier.weight(1f))
            if (sending) {
                Button(onClick = { sendJob?.cancel() }) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(Modifier.widthIn(min = 6.dp))
                    Text("Stopp")
                }
            } else {
                Button(
                    onClick = { send() },
                    enabled = input.isNotBlank() || attachments.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                    Spacer(Modifier.widthIn(min = 6.dp))
                    Text("Senden")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModelsScreen(
    models: List<ModelInfo>,
    loading: Boolean,
    error: String?,
    selectedModelId: String,
    onReload: () -> Unit,
    onSelect: (ModelInfo) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var freeOnly by remember { mutableStateOf(false) }
    var visionOnly by remember { mutableStateOf(false) }
    var reasoningOnly by remember { mutableStateOf(false) }
    var toolsOnly by remember { mutableStateOf(false) }

    val filtered = models.filter { model ->
        (query.isBlank() || model.name.contains(query, true) || model.id.contains(query, true)) &&
            (!freeOnly || model.isFree) &&
            (!visionOnly || model.isVision) &&
            (!reasoningOnly || model.supportsReasoning) &&
            (!toolsOnly || model.supportsTools)
    }
    val grouped = filtered.groupBy { it.providerLabel }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Modelle durchsuchen") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Free", freeOnly) { freeOnly = !freeOnly }
            Chip("Vision", visionOnly) { visionOnly = !visionOnly }
            Chip("Reasoning", reasoningOnly) { reasoningOnly = !reasoningOnly }
            Chip("Tools", toolsOnly) { toolsOnly = !toolsOnly }
        }
        when {
            loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text("Modelle werden geladen …")
            }
            error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onReload) { Text("Erneut laden") }
            }
            filtered.isEmpty() -> Text("Keine Modelle für diese Filter.")
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                grouped.forEach { (provider, providerModels) ->
                    item(key = "header-$provider") {
                        Text(
                            "$provider (${providerModels.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(providerModels, key = { provider + it.id }) { model ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(model) }
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    (if (model.id == selectedModelId) "✓ " else "") + model.name,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(model.id, style = MaterialTheme.typography.bodySmall)
                                val badges = buildList {
                                    if (model.isFree) add("Free")
                                    if (model.isVision) add("Vision")
                                    if (model.supportsReasoning) add("Reasoning")
                                    if (model.supportsTools) add("Tools")
                                    if (model.contextLength > 0) add("${model.contextLength / 1000}k Kontext")
                                }
                                if (badges.isNotEmpty()) {
                                    Text(badges.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun SettingsScreen(
    accounts: List<Account>,
    settings: AppSettings,
    githubToken: String,
    onGitHubTokenChange: (String) -> Unit,
    onAccountsChange: (List<Account>) -> Unit,
    onSettingsChange: (AppSettings) -> Unit
) {
    var showAddAccount by remember { mutableStateOf(false) }
    val testResults = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var openCodeStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsGroup("Provider & Accounts") {
            if (accounts.isEmpty()) {
                Text("Noch keine Accounts. OpenRouter-Modelle sind auch ohne Key sichtbar, für Chat wird ein Key gebraucht.")
            }
            accounts.forEach { account ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${account.providerLabel} · ${account.name}", style = MaterialTheme.typography.titleSmall)
                        Text(account.baseUrl.ifBlank { account.provider.defaultBaseUrl }, style = MaterialTheme.typography.bodySmall)
                        testResults.value[account.id]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                testResults.value = testResults.value + (account.id to "Teste …")
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        if (account.provider == ProviderKind.OPENCODE_SERVER) {
                                            OpenCodeRuntime.ensureStarted(context)
                                        }
                                        ProviderApi.testConnection(account)
                                    }
                                    testResults.value = testResults.value + (account.id to result)
                                }
                            }) { Text("Verbindung testen") }
                            TextButton(onClick = { onAccountsChange(accounts - account) }) { Text("Löschen") }
                        }
                    }
                }
            }
            Button(onClick = { showAddAccount = true }) { Text("Account hinzufügen") }
            Spacer(Modifier.height(4.dp))
            Text("OpenCode Free-Modelle in der App", style = MaterialTheme.typography.titleSmall)
            Text(
                "OpenCode ist in CodeDroid eingebettet und läuft direkt auf dem Handy — " +
                    "kein PC, kein Termux. Provider \"OpenCode Free-Modelle (in der App)\" " +
                    "hinzufügen, Server startet automatisch, Free-Modell im Modelle-Tab wählen.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = {
                openCodeStatus = "Starte OpenCode …"
                scope.launch {
                    openCodeStatus = withContext(Dispatchers.IO) {
                        OpenCodeRuntime.ensureStarted(context)
                    }
                }
            }) { Text("OpenCode-Server starten / prüfen") }
            openCodeStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(4.dp))
            Text("Account-Wechsel", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchStrategy.entries.take(2).forEach { strategy ->
                    Chip(strategy.label, settings.switchStrategy == strategy) {
                        onSettingsChange(settings.copy(switchStrategy = strategy))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchStrategy.entries.drop(2).forEach { strategy ->
                    Chip(strategy.label, settings.switchStrategy == strategy) {
                        onSettingsChange(settings.copy(switchStrategy = strategy))
                    }
                }
            }
        }

        SettingsGroup("Modelle & Reasoning") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bestes Free-Modell automatisch wählen")
                Switch(
                    checked = settings.autoFreeModel,
                    onCheckedChange = { onSettingsChange(settings.copy(autoFreeModel = it)) }
                )
            }
            if (settings.autoFreeModel) {
                Text(
                    "Strikt Free: Die App bewertet alle Free-Modelle deiner Provider " +
                        "für jeden Task (Coding, Kontext, Vision, Reasoning) und merkt " +
                        "sich Fehler/Rate-Limits.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoModelProfile.entries.forEach { profile ->
                        Chip(profile.label, settings.autoModelProfile == profile) {
                            onSettingsChange(settings.copy(autoModelProfile = profile))
                        }
                    }
                }
            }
            Text("Reasoning-Stufe", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReasoningEffort.entries.take(3).forEach { effort ->
                    Chip(effort.label, settings.reasoningEffort == effort) {
                        onSettingsChange(settings.copy(reasoningEffort = effort))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReasoningEffort.entries.drop(3).forEach { effort ->
                    Chip(effort.label, settings.reasoningEffort == effort) {
                        onSettingsChange(settings.copy(reasoningEffort = effort))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reasoning-Ausgabe ausblenden")
                Switch(
                    checked = settings.reasoningExclude,
                    onCheckedChange = { onSettingsChange(settings.copy(reasoningExclude = it)) }
                )
            }
            var maxTokensText by remember(settings.reasoningMaxTokens) {
                mutableStateOf(settings.reasoningMaxTokens?.toString() ?: "")
            }
            OutlinedTextField(
                value = maxTokensText,
                onValueChange = { value ->
                    maxTokensText = value.filter { it.isDigit() }
                    onSettingsChange(settings.copy(reasoningMaxTokens = maxTokensText.toIntOrNull()))
                },
                label = { Text("Reasoning-Token-Budget (optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true
            )
        }

        SettingsGroup("Agent") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Diff vor dem Anwenden zeigen")
                Switch(
                    checked = settings.diffApproval,
                    onCheckedChange = { onSettingsChange(settings.copy(diffApproval = it)) }
                )
            }
            Text("Fix-Loop-Rundenlimit: ${settings.fixLoopRounds}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10).forEach { rounds ->
                    Chip(rounds.toString(), settings.fixLoopRounds == rounds) {
                        onSettingsChange(settings.copy(fixLoopRounds = rounds))
                    }
                }
            }
            Text("Build-Modus pusht direkt auf main.", style = MaterialTheme.typography.bodySmall)
        }

        SettingsGroup("GitHub") {
            var tokenText by remember(githubToken) { mutableStateOf(githubToken) }
            var githubStatus by remember { mutableStateOf<String?>(null) }
            OutlinedTextField(
                value = tokenText,
                onValueChange = { tokenText = it },
                label = { Text("GitHub-Token (PAT)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Fine-grained Token mit Contents + Actions (Read/Write) und Administration " +
                    "für neue Repos. Wird verschlüsselt auf dem Gerät gespeichert.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onGitHubTokenChange(tokenText.trim())
                    githubStatus = "Token gespeichert."
                }) { Text("Speichern") }
                OutlinedButton(onClick = {
                    githubStatus = "Teste …"
                    scope.launch {
                        githubStatus = try {
                            val login = withContext(Dispatchers.IO) {
                                GitHubApi.currentUser(tokenText.trim())
                            }
                            "OK — angemeldet als $login"
                        } catch (e: Exception) {
                            "Fehler: ${e.message}"
                        }
                    }
                }) { Text("Verbindung testen") }
            }
            githubStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        SettingsGroup("Darstellung") {
            Text("Theme", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { theme ->
                    Chip(theme.label, settings.themeMode == theme) {
                        onSettingsChange(settings.copy(themeMode = theme))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Material You (Farben aus Hintergrundbild)")
                Switch(
                    checked = settings.dynamicColor,
                    onCheckedChange = { onSettingsChange(settings.copy(dynamicColor = it)) }
                )
            }
            Text("Akzentfarbe", style = MaterialTheme.typography.titleSmall)
            val presets = listOf(
                0xFF7C4DFFL, 0xFF00BFA5L, 0xFF00C853L, 0xFFFF6D00L,
                0xFFFF4081L, 0xFF2979FFL, 0xFFFFD600L, 0xFF00E5FFL
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                presets.forEach { preset ->
                    Surface(
                        modifier = Modifier
                            .widthIn(min = 36.dp)
                            .height(36.dp)
                            .clickable {
                                onSettingsChange(
                                    settings.copy(accentArgb = preset, dynamicColor = false)
                                )
                            },
                        shape = MaterialTheme.shapes.small,
                        color = Color(preset.toInt()),
                        border = if (settings.accentArgb == preset && !settings.dynamicColor) {
                            BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface)
                        } else null
                    ) {}
                }
            }
            var hue by remember(settings.accentArgb) {
                mutableStateOf(
                    android.graphics.Color.colorToHSV(
                        settings.accentArgb.toInt(), FloatArray(3)
                    ).let { FloatArray(3).also { hsv ->
                        android.graphics.Color.colorToHSV(settings.accentArgb.toInt(), hsv)
                    }[0] }
                )
            }
            var saturation by remember(settings.accentArgb) {
                mutableStateOf(
                    FloatArray(3).also { hsv ->
                        android.graphics.Color.colorToHSV(settings.accentArgb.toInt(), hsv)
                    }[1]
                )
            }
            var value by remember(settings.accentArgb) {
                mutableStateOf(
                    FloatArray(3).also { hsv ->
                        android.graphics.Color.colorToHSV(settings.accentArgb.toInt(), hsv)
                    }[2]
                )
            }
            fun applyHsv() {
                val argb = android.graphics.Color.HSVToColor(
                    floatArrayOf(hue, saturation, value)
                )
                onSettingsChange(
                    settings.copy(accentArgb = argb.toLong() and 0xFFFFFFFFL, dynamicColor = false)
                )
            }
            Text("Farbton: ${hue.toInt()}°", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = hue, onValueChange = { hue = it },
                onValueChangeFinished = { applyHsv() }, valueRange = 0f..360f
            )
            Text("Sättigung: ${(saturation * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = saturation, onValueChange = { saturation = it },
                onValueChangeFinished = { applyHsv() }, valueRange = 0f..1f
            )
            Text("Helligkeit: ${(value * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = value, onValueChange = { value = it },
                onValueChangeFinished = { applyHsv() }, valueRange = 0.2f..1f
            )
            Text("Eckenradius: ${settings.cornerDp} dp", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = settings.cornerDp.toFloat(),
                onValueChange = {
                    onSettingsChange(settings.copy(cornerDp = it.toInt()))
                },
                valueRange = 0f..36f
            )
            Text("Schriftgröße: ${settings.fontScalePct}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = settings.fontScalePct.toFloat(),
                onValueChange = {
                    onSettingsChange(settings.copy(fontScalePct = it.toInt()))
                },
                valueRange = 80f..130f
            )
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Vorschau", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "So sieht CodeDroid mit deinen Farben aus.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {}) { Text("Button") }
                        OutlinedButton(onClick = {}) { Text("Sekundär") }
                    }
                }
            }
        }
        SettingsGroup("Daten & Sicherheit") {
            Text("API-Keys werden mit dem Android Keystore verschlüsselt auf dem Gerät gespeichert.")
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showAddAccount) {
        AddAccountDialog(
            onDismiss = { showAddAccount = false },
            onAdd = { account ->
                onAccountsChange(accounts + account)
                showAddAccount = false
            }
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (Account) -> Unit) {
    var preset by remember { mutableStateOf(ProviderPresets.all.first()) }
    var presetQuery by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var cloudflareAccountId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }

    val filteredPresets = ProviderPresets.all.filter {
        presetQuery.isBlank() || it.name.contains(presetQuery, true) ||
            it.note.contains(presetQuery, true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = presetQuery,
                    onValueChange = { presetQuery = it },
                    label = { Text("Provider suchen (${ProviderPresets.all.size} Presets)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(180.dp)) {
                    items(filteredPresets) { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    preset = entry
                                    baseUrl = entry.baseUrl
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                (if (entry == preset) "✓ " else "") + entry.name,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(entry.note, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (z. B. Haupt-Account)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (preset.editableBaseUrl) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base-URL (https://…/v1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (preset.kind == ProviderKind.CLOUDFLARE) {
                    OutlinedTextField(
                        value = cloudflareAccountId,
                        onValueChange = { cloudflareAccountId = it },
                        label = { Text("Cloudflare Account-ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(if (preset.keyOptional) "API-Key (optional)" else "API-Key")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(
                        Account(
                            id = UUID.randomUUID().toString(),
                            provider = preset.kind,
                            name = name.ifBlank { preset.name },
                            baseUrl = when {
                                preset.kind == ProviderKind.CLOUDFLARE ->
                                    "https://api.cloudflare.com/client/v4/accounts/" +
                                        cloudflareAccountId.trim() + "/ai/v1"
                                preset.editableBaseUrl -> baseUrl.trim()
                                else -> preset.baseUrl
                            },
                            apiKey = apiKey.trim(),
                            displayProvider = preset.name
                        )
                    )
                },
                enabled = (preset.keyOptional || apiKey.isNotBlank()) &&
                    (!preset.editableBaseUrl || baseUrl.isNotBlank()) &&
                    (preset.kind != ProviderKind.CLOUDFLARE || cloudflareAccountId.isNotBlank())
            ) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
