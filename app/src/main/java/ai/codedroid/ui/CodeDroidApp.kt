package ai.codedroid.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ai.codedroid.data.Account
import ai.codedroid.data.AgentMode
import ai.codedroid.data.AppSettings
import ai.codedroid.data.ModelInfo
import ai.codedroid.data.ProviderKind
import ai.codedroid.data.ReasoningEffort
import ai.codedroid.data.Store
import ai.codedroid.data.SwitchStrategy
import ai.codedroid.net.ChatApi
import ai.codedroid.net.ChatException
import ai.codedroid.net.ChatMessage
import ai.codedroid.net.ProviderApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    var models by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }
    var modelsLoading by remember { mutableStateOf(true) }
    var modelsError by remember { mutableStateOf<String?>(null) }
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
                    val all = mutableListOf<ModelInfo>()
                    all += ProviderApi.fetchModels(accounts.firstOrNull { it.provider == ProviderKind.OPENROUTER })
                    accounts.filter { it.provider == ProviderKind.GENERIC }.forEach { account ->
                        runCatching { all += ProviderApi.fetchModels(account) }
                    }
                    all
                }
                models = loaded
            } catch (e: Exception) {
                modelsError = e.message ?: "Modelle konnten nicht geladen werden"
            } finally {
                modelsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { reloadModels() }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        icon = { Text(entry.label.take(1)) },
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
                Tab.PROJECTS -> ProjectsScreen()
                Tab.AGENT -> AgentScreen(accounts, models, settings) { tab = Tab.MODELS }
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
private fun ProjectsScreen() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Neues Projekt", style = MaterialTheme.typography.titleMedium)
                Text("Android-App aus Vorlage erstellen und optional mit einem neuen GitHub-Repo verknüpfen.")
                Button(onClick = {}, enabled = false) { Text("Kommt in M3") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vorhandenes Repo", style = MaterialTheme.typography.titleMedium)
                Text("GitHub-Repo auswählen oder per URL verknüpfen, Branch wählen und lokal spiegeln.")
                Button(onClick = {}, enabled = false) { Text("Kommt in M3") }
            }
        }
    }
}

@Composable
private fun AgentScreen(
    accounts: List<Account>,
    models: List<ModelInfo>,
    settings: AppSettings,
    onPickModel: () -> Unit
) {
    var mode by remember { mutableStateOf(AgentMode.ASK) }
    var input by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var roundRobinIndex by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    var sendJob by remember { mutableStateOf<Job?>(null) }

    fun systemPrompt(): String = when (mode) {
        AgentMode.ASK -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
            "Ask-Modus: Beantworte Fragen und erkläre Code. Ändere nichts. Antworte auf Deutsch."
        AgentMode.PLAN -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
            "Plan-Modus: Erstelle einen konkreten Umsetzungsplan mit Schritten, betroffenen Dateien, " +
            "Risiken und offenen Rückfragen. Schreibe noch keinen Code. Antworte auf Deutsch."
        AgentMode.BUILD -> "Du bist CodeDroid, ein KI-Coding-Agent für Android-Apps. " +
            "Build-Modus: Beschreibe die Umsetzung Schritt für Schritt mit Code. " +
            "Dateiänderungen und GitHub-Push folgen in M3/M4. Antworte auf Deutsch."
    }

    fun send() {
        val text = input.trim()
        if (text.isBlank() || sending) return
        if (settings.selectedModelId.isBlank()) {
            status = "Bitte zuerst ein Modell auswählen."
            return
        }
        val candidates = accounts.filter { it.provider.label == settings.selectedProviderLabel }
        if (candidates.isEmpty()) {
            status = "Kein Account für ${settings.selectedProviderLabel}. " +
                "Bitte in den Einstellungen einen Account hinzufügen."
            return
        }
        val ordered = when (settings.switchStrategy) {
            SwitchStrategy.MANUAL -> listOf(candidates.first())
            SwitchStrategy.ROUND_ROBIN -> {
                val start = roundRobinIndex % candidates.size
                roundRobinIndex += 1
                candidates.drop(start) + candidates.take(start)
            }
            SwitchStrategy.AUTO_ON_ERROR, SwitchStrategy.PRIORITY -> candidates
        }
        val modelSupportsReasoning = models.firstOrNull { it.id == settings.selectedModelId }
            ?.supportsReasoning ?: (settings.selectedProviderLabel == ProviderKind.OPENROUTER.label)

        input = ""
        status = null
        val history = messages + ChatMessage("user", text)
        messages = history + ChatMessage("assistant", "")
        sending = true

        sendJob = scope.launch {
            var lastError: String? = null
            var succeeded = false
            for ((index, account) in ordered.withIndex()) {
                try {
                    if (index > 0) {
                        status = "Wechsle zu Account „${account.name}“ …"
                        messages = history + ChatMessage("assistant", "")
                    }
                    withContext(Dispatchers.IO) {
                        ChatApi.streamChat(
                            account = account,
                            modelId = settings.selectedModelId,
                            messages = listOf(ChatMessage("system", systemPrompt())) + history,
                            settings = settings,
                            modelSupportsReasoning = modelSupportsReasoning
                        ) { contentDelta, reasoningDelta ->
                            scope.launch(Dispatchers.Main) {
                                val current = messages
                                if (current.isNotEmpty()) {
                                    val last = current.last()
                                    messages = current.dropLast(1) + last.copy(
                                        content = last.content + contentDelta,
                                        reasoning = last.reasoning + reasoningDelta
                                    )
                                }
                            }
                        }
                    }
                    succeeded = true
                    status = if (index > 0) "Antwort über Account „${account.name}“." else null
                    break
                } catch (e: ChatException) {
                    lastError = e.message
                    if (!e.isRetryableWithNextAccount) break
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) {
                        status = "Abgebrochen."
                        sending = false
                        return@launch
                    }
                    lastError = e.message ?: e.javaClass.simpleName
                    // Network errors also try the next account when strategy allows it.
                    if (settings.switchStrategy == SwitchStrategy.MANUAL) break
                }
            }
            if (!succeeded) {
                status = "Fehler: ${lastError ?: "unbekannt"}"
                if (messages.lastOrNull()?.content.isNullOrBlank()) {
                    messages = history
                }
            }
            sending = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AgentMode.entries.forEach { entry ->
                Chip(entry.label, mode == entry) { mode = entry }
            }
            Spacer(Modifier.weight(1f))
            if (messages.isNotEmpty() && !sending) {
                TextButton(onClick = { messages = emptyList(); status = null }) { Text("Leeren") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (settings.selectedModelId.isBlank()) "Kein Modell ausgewählt"
                    else "${settings.selectedProviderLabel} · ${settings.selectedModelId}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Reasoning: ${settings.reasoningEffort.label}" +
                        (if (settings.reasoningExclude) " (Ausgabe ausgeblendet)" else "") +
                        " · Wechsel: ${settings.switchStrategy.label}",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = onPickModel) { Text("Modell wählen") }
            }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (message.role == "user") "Du" else "CodeDroid",
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (message.reasoning.isNotBlank() && !settings.reasoningExclude) {
                            Text(
                                message.reasoning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            message.content.ifBlank { if (sending) "…" else "" },
                            style = MaterialTheme.typography.bodyMedium
                        )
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
                        AgentMode.BUILD -> "Aufgabe beschreiben"
                    }
                )
            },
            minLines = 2,
            enabled = !sending
        )
        if (sending) {
            Button(onClick = { sendJob?.cancel() }) { Text("Stopp") }
        } else {
            Button(onClick = { send() }, enabled = input.isNotBlank()) { Text("Senden") }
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
    onAccountsChange: (List<Account>) -> Unit,
    onSettingsChange: (AppSettings) -> Unit
) {
    var showAddAccount by remember { mutableStateOf(false) }
    val testResults = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()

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
                        Text("${account.provider.label} · ${account.name}", style = MaterialTheme.typography.titleSmall)
                        Text(account.baseUrl.ifBlank { account.provider.defaultBaseUrl }, style = MaterialTheme.typography.bodySmall)
                        testResults.value[account.id]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                testResults.value = testResults.value + (account.id to "Teste …")
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { ProviderApi.testConnection(account) }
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
            Text("Token, Repo-Verknüpfung und Actions-Verhalten kommen in M3.")
        }
        SettingsGroup("Darstellung") {
            Text("Theme und Code-Schriftgröße kommen in M6.")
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
    var provider by remember { mutableStateOf(ProviderKind.OPENROUTER) }
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderKind.entries.forEach { entry ->
                        Chip(entry.label, provider == entry) { provider = entry }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (z. B. Haupt-Account)") },
                    singleLine = true
                )
                if (provider == ProviderKind.GENERIC) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base-URL (https://…/v1)") },
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(
                        Account(
                            id = UUID.randomUUID().toString(),
                            provider = provider,
                            name = name.ifBlank { provider.label },
                            baseUrl = if (provider == ProviderKind.GENERIC) baseUrl.trim()
                            else provider.defaultBaseUrl,
                            apiKey = apiKey.trim()
                        )
                    )
                },
                enabled = apiKey.isNotBlank() &&
                    (provider == ProviderKind.OPENROUTER || baseUrl.isNotBlank())
            ) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
