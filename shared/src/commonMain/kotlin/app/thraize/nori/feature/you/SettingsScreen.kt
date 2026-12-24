package app.thraize.nori.feature.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.nav.SettingsPage
import app.thraize.nori.core.ui.Biometrics
import app.thraize.nori.core.ui.PrivacyScreen
import app.thraize.nori.core.ui.components.ActionRow
import app.thraize.nori.core.ui.components.ChoiceRow
import app.thraize.nori.core.ui.components.Hairline
import app.thraize.nori.core.ui.components.NoriDialog
import app.thraize.nori.core.ui.components.NoriSwitch
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.components.SettingBlock
import app.thraize.nori.core.ui.components.SettingDivider
import app.thraize.nori.core.ui.components.SettingRow
import app.thraize.nori.core.ui.components.SettingsCard
import app.thraize.nori.core.ui.components.SettingsTitle
import app.thraize.nori.core.ui.components.ToggleRow
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.BackupManager
import app.thraize.nori.data.ImageQuality
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.RestoreResult
import app.thraize.nori.data.Settings
import app.thraize.nori.data.source.SourceState
import app.thraize.nori.data.source.SourceStatus
import app.thraize.nori.data.source.lastWorkedText
import app.thraize.nori.feature.files.rememberImportPicker
import app.thraize.nori.feature.reader.BehaviorOptions
import app.thraize.nori.feature.reader.LayoutOptions
import app.thraize.nori.feature.reader.LookOptions
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal val SettingsPage.title: String
    get() = when (this) {
        SettingsPage.Reading -> "Reading"
        SettingsPage.Downloads -> "Downloads"
        SettingsPage.Sources -> "Sources"
        SettingsPage.Files -> "Files & backup"
        SettingsPage.Noir -> "Noir"
    }

/** One page of settings, opened from the You tab: a back button, a title, and only that page's controls. */
@Composable
fun SettingsScreen(page: SettingsPage, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
            Text(page.title, style = NoriType.screenTitle, color = c.ink, maxLines = 1)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            SettingsPageContent(page)
            Spacer(Modifier.navigationBarsPadding().height(40.dp))
        }
    }
}

@Composable
internal fun SettingsPageContent(page: SettingsPage) = when (page) {
    SettingsPage.Reading -> ReadingPage()
    SettingsPage.Downloads -> DownloadsPage()
    SettingsPage.Sources -> SourcesPage()
    SettingsPage.Files -> FilesPage()
    SettingsPage.Noir -> NoirPage()
}

@Composable
private fun ReadingPage(settings: Settings = koinInject()) {
    val data by settings.data.collectAsState()
    SettingsTitle("Layout")
    SettingsCard(padded = true) { LayoutOptions(data, settings::update) }
    Spacer(Modifier.height(22.dp))
    SettingsTitle("Look")
    SettingsCard(padded = true) { LookOptions(data, settings::update) }
    Spacer(Modifier.height(22.dp))
    SettingsTitle("Behavior")
    SettingsCard(padded = true) { BehaviorOptions(data, settings::update) }
}

@Composable
private fun DownloadsPage(settings: Settings = koinInject()) {
    val data by settings.data.collectAsState()
    val aheadChoices = listOf(0, 1, 3, 5, 10)
    SettingsCard(padded = true) {
        SettingBlock("Quality") {
            // Order matches ImageQuality: full-size originals, or the lighter data-saver copies.
            ChoiceRow(
                options = listOf(NoriIcons.Picture to "Original", NoriIcons.Leaf to "Data saver"),
                selected = data.downloadQuality.ordinal,
                onSelect = { i -> settings.update { it.copy(downloadQuality = ImageQuality.entries[i]) } },
            )
        }
        SettingBlock("Download ahead", value = if (data.downloadAhead == 0) "Off" else "${data.downloadAhead} chapters") {
            ChoiceRow(
                options = aheadChoices.map { null to if (it == 0) "Off" else it.toString() },
                selected = aheadChoices.indexOf(data.downloadAhead).coerceAtLeast(0),
                onSelect = { i -> settings.update { it.copy(downloadAhead = aheadChoices[i]) } },
            )
        }
        Column {
            if (data.downloadAhead > 0) {
                ToggleRow("Wi-Fi only", data.downloadAheadWifiOnly) { on -> settings.update { it.copy(downloadAheadWifiOnly = on) } }
                Hairline()
            }
            ToggleRow("Delete after reading", data.deleteAfterRead) { on -> settings.update { it.copy(deleteAfterRead = on) } }
        }
    }
}

@Composable
private fun SourcesPage(settings: Settings = koinInject(), repository: MangaRepository = koinInject()) {
    val c = Nori.colors
    val data by settings.data.collectAsState()
    val sourceStatus by repository.sourceStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }

    SettingsCard {
        repository.sourceKinds.forEachIndexed { i, kind ->
            if (i > 0) SettingDivider()
            val status = sourceStatus[kind] ?: SourceStatus()
            SettingRow(
                title = kind.title,
                // The dot says online or not; words only when a source is down, with the reason.
                hint = if (status.state == SourceState.Offline) {
                    listOfNotNull(status.detail ?: "Not responding", status.lastWorkedText()).joinToString(" · ")
                } else null,
                lead = {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(c.pastels[(kind.ordinal * 2 + 1) % c.pastels.size]),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(10.dp).clip(CircleShape).background(
                                when (status.state) {
                                    SourceState.Online -> c.statusOngoing
                                    SourceState.Offline -> c.statusCancelled
                                    SourceState.Unknown -> c.inkSoft.copy(alpha = 0.4f)
                                },
                            ),
                        )
                    }
                },
            ) {
                NoriSwitch(
                    checked = kind.name !in data.mutedSources,
                    onCheckedChange = { on ->
                        settings.update { it.copy(mutedSources = if (on) it.mutedSources - kind.name else it.mutedSources + kind.name) }
                    },
                )
            }
        }
        SettingDivider()
        ActionRow("Check now", if (checking) "Checking…" else "Check") {
            if (!checking) {
                checking = true
                scope.launch { try { repository.checkSources() } finally { checking = false } }
            }
        }
    }

    if (data.blockedGroups.isNotEmpty()) {
        Spacer(Modifier.height(22.dp))
        SettingsTitle("Hidden groups")
        SettingsCard {
            data.blockedGroups.sorted().forEachIndexed { i, group ->
                if (i > 0) SettingDivider()
                SettingRow(title = group) {
                    PillButton(onClick = { settings.update { it.copy(blockedGroups = it.blockedGroups - group) } }, text = "Show", filled = false)
                }
            }
        }
    }
}

@Composable
private fun FilesPage(backup: BackupManager = koinInject()) {
    val importFile = rememberImportPicker()
    var confirmRestore by remember { mutableStateOf(false) }
    var restoreResult by remember { mutableStateOf<RestoreResult?>(null) }

    SettingsCard {
        ActionRow("Import CBZ, ZIP or PDF", "Import", onClick = importFile)
        SettingDivider()
        ActionRow("Export backup", "Export") { backup.export() }
        SettingDivider()
        ActionRow("Restore backup", "Restore") { confirmRestore = true }
    }

    if (confirmRestore) {
        NoriDialog(
            title = "Restore a backup?",
            body = "Your library, progress, bookmarks, lists and settings are replaced by the ones in the backup. Saved chapters are not touched.",
            confirm = "Choose file",
            destructive = true,
            onConfirm = {
                confirmRestore = false
                backup.restore { restoreResult = it }
            },
            onDismiss = { confirmRestore = false },
        )
    }
    restoreResult?.let { result ->
        NoriDialog(
            title = if (result is RestoreResult.Restored) "Backup restored" else "Couldn't restore",
            body = when (result) {
                is RestoreResult.Restored -> "${result.titles} titles in your library, ${result.read} chapters marked read."
                is RestoreResult.Invalid -> result.reason
            },
            confirm = "Done",
            onConfirm = { restoreResult = null },
            onDismiss = { restoreResult = null },
        )
    }
}

@Composable
private fun NoirPage(
    settings: Settings = koinInject(),
    noir: NoirMode = koinInject(),
    privacy: PrivacyScreen = koinInject(),
    biometrics: Biometrics = koinInject(),
) {
    val data by settings.data.collectAsState()
    SettingsCard {
        if (privacy.supported) {
            ToggleRow("Hide in app switcher", data.noirCover) { on -> settings.update { it.copy(noirCover = on) }; noir.applyCover() }
            Hairline()
        }
        if (biometrics.supported) {
            ToggleRow("Lock", data.noirLock) { on -> settings.update { it.copy(noirLock = on) } }
            Hairline()
        }
        ToggleRow("Incognito reading", data.noirIncognito) { on -> settings.update { it.copy(noirIncognito = on) } }
    }
}
