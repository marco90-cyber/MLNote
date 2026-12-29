package com.marco.mlnote

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.Instant
import java.time.ZoneId

val REPEATS = listOf("no" to "Mai", "day" to "Ogni giorno", "week" to "Ogni settimana", "month" to "Ogni mese")

/** Promemoria di una lista o nota: [first] è la data scelta, [next] la prossima volta che suona. */
data class Reminder(val first: Long, val repeat: String = "no", val next: Long = first) {
    /**
     * Il promemoria aggiornato a dopo [now], null se non si ripete ed è già passato.
     * Si conta sempre dalla prima data: "ogni mese il 31" torna al 31 anche dopo febbraio.
     */
    fun after(now: Long, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
        if (next > now) return this
        val start = Instant.ofEpochMilli(first).atZone(zone)
        var n = 1L
        while (true) {
            val t = when (repeat) {
                "day" -> start.plusDays(n)
                "week" -> start.plusWeeks(n)
                "month" -> start.plusMonths(n)
                else -> return null
            }.toInstant().toEpochMilli()
            if (t > now) return copy(next = t)
            n++
        }
    }
}

/** Una sola sveglia di Android, sempre sul promemoria più vicino. */
object Reminders {
    const val EXTRA_LIST = "list"
    private const val CHANNEL = "promemoria"

    private fun waiting(lists: List<NoteList>) = lists.filter { it.trashedAt == null && it.reminder != null }

    fun schedule(ctx: Context, lists: List<NoteList>) {
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = waiting(lists).minOfOrNull { it.reminder!!.next } ?: return alarms.cancel(fire)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
    }

    /** Mostra i promemoria arrivati (anche quelli saltati a telefono spento) e prepara i prossimi. */
    fun fireDue(ctx: Context, store: Store) {
        val now = System.currentTimeMillis()
        waiting(store.lists).filter { it.reminder!!.next <= now }.forEach { l ->
            show(ctx, l)
            store.update(l.id, touch = false) { it.copy(reminder = it.reminder?.after(now)) }
        }
        schedule(ctx, store.lists)
    }

    fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun show(ctx: Context, l: NoteList) {
        if (!allowed(ctx)) return
        val manager = ctx.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Promemoria", NotificationManager.IMPORTANCE_HIGH))
        val missing = l.items.filter { !it.have }
        val text = when {
            l.isNote -> l.body.ifBlank { "Promemoria" }
            l.items.isEmpty() -> "Promemoria"
            missing.isEmpty() -> "Hai già tutto"
            else -> "Ti manca: " + missing.joinToString(", ") { it.name }
        }
        val open = PendingIntent.getActivity(ctx, l.id.hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_LIST, l.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(l.id, 1, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(l.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }
}

/** Suona la sveglia, e la rimette dopo riavvio, aggiornamento o cambio dell'ora. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.fireDue(context, Store.get(context))
}
