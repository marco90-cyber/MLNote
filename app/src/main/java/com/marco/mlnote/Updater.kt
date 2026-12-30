package com.marco.mlnote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val url: String, val size: Long)

/** Aggiornamenti dalle Release di GitHub del repo. */
object Updater {
    private const val API = "https://api.github.com/repos/marco90-cyber/MLNote/releases/latest"
    private const val EVERY = 12 * 60 * 60 * 1000L

    fun currentVersion(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Legge la risposta di GitHub: null se la release non è più nuova di [local] o non ha l'APK. */
    fun parse(json: String, local: String): UpdateInfo? {
        val r = JSONObject(json)
        val tag = r.getString("tag_name")
        val assets = r.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.find { it.getString("name").endsWith(".apk") } ?: return null
        return if (isNewer(tag, local)) UpdateInfo(tag.removePrefix("v"), apk.getString("browser_download_url"), apk.optLong("size")) else null
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000
        readTimeout = 30000
        setRequestProperty("User-Agent", "MLNote")
        if (responseCode != 200) throw IOException("Risposta $responseCode")
    }

    /** L'aggiornamento, null se l'app è già l'ultima. Lancia un'eccezione se non riesce a controllare. */
    suspend fun check(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        parse(open(API).inputStream.bufferedReader().use { it.readText() }, currentVersion(ctx))
    }

    /** Controllo all'apertura, al massimo due volte al giorno; senza rete non dice niente. */
    suspend fun autoCheck(ctx: Context, looks: Looks): UpdateInfo? {
        val now = System.currentTimeMillis()
        if (!looks.autoUpdate || now - looks.lastCheck in 0 until EVERY) return null
        return try {
            check(ctx).also { looks.lastCheck = now }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Scarica l'APK nella cache; [progress] va da 0 a 1. */
    suspend fun download(ctx: Context, info: UpdateInfo, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "MLNote-${info.version}.apk")
        var done = 0L
        open(info.url).inputStream.use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    done += n
                    if (info.size > 0) progress((done.toFloat() / info.size).coerceIn(0f, 1f))
                }
            }
        }
        if (info.size > 0 && done != info.size) throw IOException("Scaricati $done di ${info.size}")
        out
    }

    /** Apre l'installazione di Android, che accetta solo un APK con la stessa firma. */
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Finestra con la nuova versione: scarica e installa. */
@Composable
fun UpdateDialog(info: UpdateInfo, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var apk by remember { mutableStateOf<File?>(null) }

    fun install(file: File) {
        Updater.install(ctx, file)
        onClose()
    }
    // al ritorno dalla schermata "installa app sconosciute" si riparte da soli
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (ctx.packageManager.canRequestPackageInstalls()) apk?.let { install(it) }
        else toast(ctx, "Senza il permesso MLNote non può aggiornarsi da sola")
    }
    fun ready(file: File) {
        if (ctx.packageManager.canRequestPackageInstalls()) install(file)
        else {
            toast(ctx, "Consenti a MLNote di installare app, poi torna indietro")
            allow.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Aggiornamento disponibile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("MLNote ${info.version}, hai la ${Updater.currentVersion(ctx)}. Liste e note restano al loro posto.")
                if (info.size > 0) Text("Da scaricare: ${Formatter.formatShortFileSize(ctx, info.size)}")
                if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val done = apk
                if (done != null) ready(done) else scope.launch {
                    busy = true
                    try {
                        val file = Updater.download(ctx, info) { progress = it }
                        apk = file
                        ready(file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(ctx, "Aggiornamento non riuscito, riprova")
                    }
                    busy = false
                }
            }) { Text(if (busy) "Scarico…" else if (apk != null) "Installa" else "Scarica e installa") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Più tardi") } })
}
