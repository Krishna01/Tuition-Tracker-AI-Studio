package com.example

import android.content.Context
import androidx.core.content.edit

/**
 * Shared persistent watermark and seen-alert registry for both live snapshot listeners
 * and the background WorkManager worker, preventing duplicate notifications across runs.
 */
object NotificationStore {
    private const val PREFS = "notif_state"
    private const val MAX_SEEN_KEYS = 500

    private fun initKey(uid: String) = "init_$uid"
    private fun lastMsKey(uid: String) = "last_ms_$uid"
    private fun seenKey(uid: String) = "seen_$uid"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun isInitialized(ctx: Context, uid: String): Boolean {
        if (uid.isBlank()) return false
        return prefs(ctx).getBoolean(initKey(uid), false)
    }

    @Synchronized
    fun ensureInitialized(ctx: Context, uid: String, nowMs: Long = System.currentTimeMillis()) {
        if (uid.isBlank()) return
        val p = prefs(ctx)
        if (!p.getBoolean(initKey(uid), false)) {
            p.edit {
                putBoolean(initKey(uid), true)
                putLong(lastMsKey(uid), nowMs)
            }
        }
    }

    @Synchronized
    fun lastCheckMs(ctx: Context, uid: String): Long {
        if (uid.isBlank()) return 0L
        return prefs(ctx).getLong(lastMsKey(uid), 0L)
    }

    @Synchronized
    fun querySinceMs(ctx: Context, uid: String): Long {
        val last = lastCheckMs(ctx, uid)
        return (last - NotificationLogic.CLOCK_SKEW_BUFFER_MS).coerceAtLeast(0L)
    }

    @Synchronized
    fun recordSeen(ctx: Context, uid: String, keys: Collection<String>) {
        if (uid.isBlank() || keys.isEmpty()) return
        val p = prefs(ctx)
        val seen = readSeenLocked(p, uid)
        var changed = false
        for (k in keys) {
            if (k.isNotBlank() && seen.add(k)) changed = true
        }
        if (changed) {
            trimSeenLocked(seen)
            p.edit { putString(seenKey(uid), seen.joinToString("\n")) }
        }
    }

    @Synchronized
    fun filterNewAndMarkSeen(
        ctx: Context,
        uid: String,
        items: List<AlertItem>,
        advanceToMs: Long? = null
    ): List<AlertItem> {
        if (uid.isBlank()) return emptyList()
        val p = prefs(ctx)
        val seen = readSeenLocked(p, uid)
        val fresh = mutableListOf<AlertItem>()
        var seenChanged = false
        for (item in items) {
            if (item.key.isBlank()) continue
            if (seen.add(item.key)) {
                fresh += item
                seenChanged = true
            }
        }
        val currentLast = p.getLong(lastMsKey(uid), 0L)
        val maxEvent = items.maxOfOrNull { it.eventTimeMs } ?: 0L
        val targetLast = maxOf(currentLast, advanceToMs ?: 0L, maxEvent)
        val shouldAdvance = targetLast > currentLast
        if (seenChanged || shouldAdvance) {
            if (seenChanged) trimSeenLocked(seen)
            p.edit {
                if (seenChanged) putString(seenKey(uid), seen.joinToString("\n"))
                if (shouldAdvance) {
                    putBoolean(initKey(uid), true)
                    putLong(lastMsKey(uid), targetLast)
                }
            }
        }
        return fresh
    }

    @Synchronized
    fun advanceWatermark(ctx: Context, uid: String, toMs: Long) {
        if (uid.isBlank()) return
        val p = prefs(ctx)
        val current = p.getLong(lastMsKey(uid), 0L)
        if (toMs > current) {
            p.edit {
                putBoolean(initKey(uid), true)
                putLong(lastMsKey(uid), toMs)
            }
        }
    }

    fun scopeKey(uid: String, tuitionId: String): String =
        if (tuitionId.isBlank()) uid else "${uid}__$tuitionId"

    @Synchronized
    fun clearTuition(ctx: Context, uid: String, tuitionId: String) {
        if (uid.isBlank() || tuitionId.isBlank()) return
        clear(ctx, scopeKey(uid, tuitionId))
    }

    @Synchronized
    fun clearAllForAccount(ctx: Context, uid: String) {
        if (uid.isBlank()) return
        val p = prefs(ctx)
        val prefix = "${uid}__"
        val keysToRemove = p.all.keys.filter { key ->
            key == initKey(uid) || key == lastMsKey(uid) || key == seenKey(uid) ||
                key.startsWith("init_$prefix") || key.startsWith("last_ms_$prefix") || key.startsWith("seen_$prefix")
        }
        if (keysToRemove.isNotEmpty()) {
            p.edit { keysToRemove.forEach { remove(it) } }
        }
    }

    @Synchronized
    fun clear(ctx: Context, uid: String) {
        if (uid.isBlank()) return
        prefs(ctx).edit {
            remove(initKey(uid))
            remove(lastMsKey(uid))
            remove(seenKey(uid))
        }
    }

    private fun readSeenLocked(p: android.content.SharedPreferences, uid: String): LinkedHashSet<String> {
        val raw = p.getString(seenKey(uid), "").orEmpty()
        val set = LinkedHashSet<String>()
        if (raw.isNotEmpty()) {
            raw.lineSequence().filter { it.isNotBlank() }.forEach { set.add(it) }
        }
        return set
    }

    private fun trimSeenLocked(seen: LinkedHashSet<String>) {
        val excess = seen.size - MAX_SEEN_KEYS
        if (excess > 0) {
            val iter = seen.iterator()
            repeat(excess) {
                if (iter.hasNext()) {
                    iter.next()
                    iter.remove()
                }
            }
        }
    }
}
