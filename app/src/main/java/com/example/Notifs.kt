package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Local notification helper for Tuition Tracker updates (both live and background). */
object Notifs {
    private const val CHANNEL = "updates"

    fun ensureChannel(ctx: Context, resCtx: Context = ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL,
                        resCtx.getString(R.string.notif_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply { description = resCtx.getString(R.string.notif_channel_desc) }
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, msgs: List<Pair<String, String>>, resCtx: Context = ctx) {
        if (msgs.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(ctx, resCtx)
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        val pi = PendingIntent.getActivity(
            ctx,
            0,
            launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val nm = NotificationManagerCompat.from(ctx)
        val base = (System.currentTimeMillis() % 100000).toInt()
        fun build(title: String, text: String) = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF00796B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        if (msgs.size <= 4) {
            msgs.forEachIndexed { i, (t, x) -> nm.notify(base + i, build(t, x)) }
        } else {
            nm.notify(
                base,
                build(
                    resCtx.getString(R.string.notif_many_updates, msgs.size),
                    msgs.take(3).joinToString("\n") { it.second } + "\n…"
                )
            )
        }
    }
}
