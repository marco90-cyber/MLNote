package com.marco.mlnote

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLSwitchRow
import com.marco.mltheme.MLThemeSettingsGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(store: Store, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val looks = Looks.get(ctx)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) toast(ctx, if (store.export(uri)) "Backup salvato" else "Backup non riuscito")
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) toast(ctx, if (store.restore(uri)) "Liste ripristinate" else "Questo file non è un backup valido")
    }
    val version = remember { Updater.currentVersion(ctx) }
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    // risultato dell'ultimo controllo fatto da qui
    var outcome by remember { mutableStateOf("Hai la versione $version") }
    var checking by remember { mutableStateOf(false) }

    fun check() {
        if (checking) return
        checking = true
        outcome = "Controllo…"
        scope.launch {
            outcome = try {
                update = Updater.check(ctx)
                update?.let { "Disponibile la ${it.version}" } ?: "Hai già l’ultima versione, la $version"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Non riesco a controllare. C’è la connessione?"
            }
            checking = false
        }
    }
    update?.let { UpdateDialog(it) { update = null } }
    MLSettingsScaffold("Impostazioni", onBack) {
        MLGroup("Aspetto di MLNote") {
            MLSwitchRow("Griglia", "Schede piccole nella schermata principale", looks.grid, icon = Icons.Filled.GridView) { looks.grid = it }
        }
        MLThemeSettingsGroup()
        MLGroup("Backup") {
            MLNavRow("Salva un backup", "Liste e foto in un file zip", icon = Icons.Filled.Save) {
                save.launch("MLNote-${LocalDate.now()}.zip")
            }
            MLNavRow("Ripristina un backup", "Aggiunge le liste; quelle già presenti vengono sostituite", icon = Icons.Filled.Restore) {
                load.launch(arrayOf("application/zip", "application/octet-stream"))
            }
        }
        MLGroup("Aggiornamenti") {
            MLNavRow("Cerca aggiornamenti", outcome, icon = Icons.Filled.SystemUpdate) { check() }
            MLSwitchRow("Controllo automatico", "Quando apri l’app, al massimo due volte al giorno", looks.autoUpdate, icon = Icons.Filled.Autorenew) { looks.autoUpdate = it }
        }
        Text("MLNote $version", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp))
    }
}
