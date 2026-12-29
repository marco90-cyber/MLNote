package com.marco.mlnote

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLSwitchRow
import com.marco.mltheme.MLThemeSettingsGroup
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
    val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
    MLSettingsScaffold("Impostazioni", onBack) {
        MLGroup("Aspetto di MLNote") {
            MLSwitchRow("Colori carta", "Crema e marrone. Spento usa i colori scelti qui sotto", looks.paper, icon = Icons.Filled.Palette) { looks.paper = it }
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
        Text("MLNote $version", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp))
    }
}
