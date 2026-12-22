# CodeDroid — Konzept

Stand: 2026-12-22 · Status: in Ausarbeitung mit dem Nutzer

## Vision

CodeDroid ist ein KI-Coding-Agent als native Android-App, mit dem komplette
Android-Apps direkt vom Handy entwickelt werden können. Der Agent plant,
schreibt und ändert Code, synchronisiert Projekte mit GitHub und lässt Builds,
Unit-Tests und Lint in GitHub Actions laufen. Bei roten Builds liest er die
CI-Logs, behebt die Ursache und startet den Build erneut, bis eine
installierbare Debug-APK als Artifact bereitsteht.

## Modi

- **Ask** — Fragen zum Projekt/Code beantworten, nur lesen, nichts ändern.
- **Plan** — Aufgabe analysieren, Plan mit Schritten, betroffenen Dateien und
  Risiken erstellen, Rückfragen stellen. Keine Schreibzugriffe.
- **Build** — Plan ausführen: Dateien erstellen/ändern, Diff anzeigen,
  committen/pushen, Actions-Lauf beobachten, Fehler im Fix-Loop beheben.
  Riskante Aktionen brauchen eine Freigabe des Nutzers.

Moduswechsel jederzeit möglich. Ein Plan kann per Knopfdruck in den Buildmodus
übernommen werden.

## Projekte

- **Neues Projekt** — Name, Paketname, Beschreibung, Vorlage
  (Kotlin + Jetpack Compose), optional neues GitHub-Repo anlegen/verknüpfen.
- **Vorhandenes Repo** — Repo auswählen (eigene Repos listen oder URL eingeben),
  Branch wählen, Projekt lokal spiegeln.
- Projektliste mit Status: lokal geändert / synchronisiert / Build grün / rot.
- Dateibaum, Datei ansehen, Diff ansehen.

## Provider

Alle Provider hinter einer gemeinsamen Schnittstelle (Chat, Streaming,
Tool-Calls, Modellliste, Fehlerklassifikation):

| Provider | Basis-URL | Besonderheiten |
|---|---|---|
| OpenRouter | `https://openrouter.ai/api/v1` | OpenAI-kompatibel, `:free`-Modelle, Modell-Metadaten mit Preisen/Modalitäten |
| Kilo Gateway | `https://ai-gateway.kilo.ai/api/v1` | OpenAI-kompatibel, Free-Modelle, `kilo-auto/*`-Router |
| NVIDIA NIM | `https://integrate.api.nvidia.com/v1` | OpenAI-kompatibel, Free Endpoints, Rate-Limits |
| OpenCode Zen | `https://opencode.ai/zen/v1` | Mehrere Endpunkt-Familien je Modell (siehe unten) |
| OpenAI-kompatibel (generisch) | frei konfigurierbar | Base-URL, Key, optionale Header, Modellliste per `/models` oder manuell |
| Cloudflare Workers AI | `https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1` | Account-ID pro Account nötig, OpenAI-kompatibel, Modell-IDs mit `@cf/`-Präfix |

### OpenCode Zen: Endpunkt-Familien

Zen serviert Modelle über verschiedene Endpunkte. CodeDroid routet pro Modell:

- `/chat/completions` — OpenAI-Format (die meisten Modelle)
- `/responses` — OpenAI Responses API (z. B. GPT-/Muse-Spark-Modelle)
- `/messages` — Anthropic Messages API (z. B. Claude-/Qwen-Modelle)

Die Modellliste (`GET /models`) liefert die Zuordnung; nicht-chat-fähige
Modelle (Bild, Video, Audio, Embedding) werden aus der Chat-Auswahl gefiltert.
Anfragen laufen grundsätzlich streamend und mit Tool-Definitionen, wie es ein
Coding-Agent ohnehin tut.

Hinweis: Der kostenlose Zen-Tarif ist laut Provider für die Nutzung in
OpenCode selbst vorgesehen und lehnt andere Clients mit `FreeTierError` ab.
CodeDroid nutzt die korrekten Endpunkte und Anfrageformen; ob Free-Modelle
außerhalb von OpenCode laufen, entscheidet der Provider. Mit eigenem
(bezahltem) Zen-Key gelten die normalen Bedingungen. Bei Ablehnung greift die
Account-/Modell-Fallback-Logik statt eines Abbruchs der ganzen Aufgabe.

Zusätzlich gibt es eine durchsuchbare Preset-Liste mit weiteren
OpenAI-kompatiblen Providern, die zum Programmieren nützlich sind
(ausgewählt aus https://github.com/KhairallahA/awesome-free-ai, Stand
2026-12-22): u. a. Groq, Google AI Studio (Gemini), Cerebras, Z.ai (GLM
Flash), SiliconFlow, Together AI, Cohere, Requesty, Routeway, Nous Portal,
Vercel AI Gateway, AIHubMix, AnyAPI, BazaarLink, Inferbase, Munito AI,
Synap, Gonka Broker, BlockRun und OVHcloud (ohne Key), etablierte Provider
mit Start-Credits (Novita, Nscale, Regolo u. a.) sowie lokale Server
(Ollama, LM Studio, Jan, LocalAI, LiteLLM). Weggelassen wurden reine
Bild-/Voice-/Embedding-Dienste, regionbeschränkte Angebote und Dienste,
die alle Prompts loggen.

## Accounts und Wechselstrategien

- Jeder Provider kann **mehrere Accounts** haben: mehrere API-Keys, mehrere
  OAuth-Logins (wo der Provider OAuth anbietet), anonyme/Free-Zugänge wo
  erlaubt. Cloudflare-Accounts speichern zusätzlich die Account-ID,
  generische Provider ihre Base-URL.
- Keys/Tokens verschlüsselt auf dem Gerät (Android Keystore), nie im Klartext
  in Logs oder Commits.
- **Wechselstrategie** pro Provider (und optional global) wählbar:
  - *Manuell* — aktiver Account bleibt, Wechsel nur durch den Nutzer.
  - *Automatisch bei Fehlern* — bei Rate-Limit (429), Quota/Credits (402),
    Serverfehlern (5xx) oder Timeout zum nächsten Account wechseln,
    mit Cooldown und Backoff. Auth-Fehler (401/403) markieren den Account
    als defekt statt endlos zu rotieren.
  - *Round Robin* — Anfragen der Reihe nach auf Accounts verteilen.
  - *Priorität/Fallback-Kette* — Reihenfolge festlegen, erst bei Erschöpfung
    weitergehen.
- Pro Account sichtbar: Status (aktiv, Cooldown bis …, Fehler), letzte
  Nutzung, geschätztes Kontingent wo bekannt.
- Optional auch Modell-Fallback: gleiches Modell bei anderem Provider/Account.

## Modellauswahl

- Durchsuchbar (Name, ID, Anbieter) und **nach Provider gruppiert**.
- Filter: **Free**, **Vision**, Tool-Calls, Reasoning, Mindest-Kontext,
  nur Favoriten, nur verfügbare Accounts.
- Pro Modell: Kontextlänge, Preise (falls bekannt), Modalitäten, Badges
  (Free/Vision/Tools), Account-Verfügbarkeit.
- Favoriten und zuletzt genutzte Modelle oben.
- Modelllisten werden live von den Providern geladen und gecacht;
  manuelle Modell-IDs sind möglich.

## Einstellungen

Eigene Einstellungsseite, gruppiert:

- **Provider & Accounts** — Provider einrichten, Accounts verwalten,
  Wechselstrategie, Verbindungstest.
- **Modelle** — Standardmodell je Modus (Ask/Plan/Build), Filter-Defaults,
  Favoriten.
- **Agent** — Freigaben (Diff vor Anwenden, Push-Freigabe), Fix-Loop-
  Rundenlimit, Kontext-/Token-Limits, Temperatur/Reasoning wo unterstützt.
- **GitHub** — Token/OAuth, Standard-Branch, Commit-Nachrichten-Format,
  Actions-Verhalten (Build automatisch nach Push, Artifact-Download).
- **Darstellung** — Theme (hell/dunkel/System), Schriftgröße im Code,
  Sprache.
- **Daten & Sicherheit** — Keys verwalten/löschen, Cache, Logs exportieren,
  Projekte löschen.

## GitHub und Builds

- Repo verknüpfen oder neu anlegen, Branch wählen/erstellen.
- Commit + Push über die Git-Data-API (Blobs/Trees/Commits), Diff vorher
  anzeigen.
- Actions-Lauf nach Push beobachten: Status, Jobs, Logs in der App.
- Fix-Loop mit einstellbarem Rundenlimit: Fehler aus Logs klassifizieren,
  Korrektur committen, erneut laufen lassen, Bericht am Ende.
- Debug-APK als Artifact herunterladen und installieren.

## Architektur (Vorschlag)

- Kotlin + Jetpack Compose, Material 3, Min SDK 26, Target/Compile SDK 35.
- Module: `app`, `core` (Modelle/Fehler), `providers` (Provider-Adapter,
  Account-Rotation), `agent` (Modi, Tools, Fix-Loop), `github` (Sync,
  Actions), `data` (Room/DataStore, Keystore), `ui`.
- Streaming durchgängig (SSE), Tool-Calls als strukturierte Agent-Aktionen
  mit Freigabe-Karten in der UI.

## Meilensteine (Vorschlag)

1. **M1 Fundament** — Navigation, Einstellungen-Gerüst, Provider-/Account-
   Verwaltung mit sicherer Key-Ablage, Verbindungstest, Modellauswahl
   (gruppiert, Suche, Free/Vision-Filter) für OpenRouter + generisch.
2. **M2 Ask/Plan** — Chat mit Streaming, Projektkontext lesen, Plan-Karten.
3. **M3 Projekte + GitHub** — neues Projekt aus Vorlage, vorhandenes Repo
   verknüpfen, Dateibaum, Commit/Push, Actions-Status.
4. **M4 Build-Modus + Fix-Loop** — Dateiänderungen mit Diff/Freigabe,
   CI-Logs, automatische Korrekturen, APK-Download.
5. **M5 Alle Provider** — Kilo, NVIDIA NIM, OpenCode Zen (Endpunkt-Routing),
   Cloudflare Workers AI, Account-Wechselstrategien komplett.
6. **M6 Feinschliff** — Favoriten, Statistiken, Fehlerberichte, Release-Build.

## Reasoning-Einstellungen

- Reasoning-Stufe einstellbar: Aus, Niedrig, Mittel, Hoch, Extra hoch —
  global und optional je Modus (Ask/Plan/Build) überschreibbar.
- Optional: Reasoning-Ausgabe ausblenden (`exclude`), Reasoning-Token-Budget
  (`max_tokens`) begrenzen, wo der Provider es unterstützt.
- Die Einstellung wird nur an Modelle gesendet, die Reasoning unterstützen;
  die Modellauswahl hat einen Reasoning-Filter.

## Entscheidungen (2026-12-22)

1. Erster Provider in M1: **OpenRouter** (plus generisch OpenAI-kompatibel).
2. Standard-Wechselstrategie: **automatisch bei Fehlern**.
3. Build-Modus pusht **direkt auf `main`**.

## Offene Entscheidungen

1. OAuth: Bei welchen Providern ist OAuth-Login gewünscht/möglich, wo reicht
   API-Key?
2. Vorlagen: nur Compose oder auch XML-Views?
3. Soll der Agent auch Nicht-Android-Projekte können oder strikt Android?
