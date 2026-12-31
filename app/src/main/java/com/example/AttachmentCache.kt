package com.example

import android.content.Context
import androidx.core.content.edit
import java.io.File

/**
 * Disk cache for downloaded Firestore attachment payloads (`homeworkData` and `claimProofs`).
 * Files live under `cacheDir/shared/attachments/` so the existing FileProvider `<cache-path name="shared" />`
 * serves them directly without additional manifest/XML changes.
 */
object AttachmentCache {
    const val KIND_HOMEWORK = "hw"
    const val KIND_PROOF = "proof"

    private const val PREFS_NAME = "attachment_cache"
    private const val KEY_OWNER_UID = "owner_uid"
    private const val KEY_TUITION_ID = "owner_tuition_id"
    private const val SUBDIR = "shared/attachments"

    private fun dir(ctx: Context, create: Boolean = true): File =
        File(ctx.cacheDir, SUBDIR).apply { if (create) mkdirs() }

    private fun sanitize(raw: String, fallback: String): String {
        val cleaned = raw
            .replace('\\', '_')
            .replace('/', '_')
            .replace("..", "_")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_', '.')
        return if (cleaned.isBlank()) fallback else cleaned.take(120)
    }

    internal fun fileFor(
        ctx: Context,
        kind: String,
        docId: String,
        fileName: String,
        createDir: Boolean = true
    ): File? {
        if (docId.isBlank()) return null
        val baseDir = dir(ctx, create = createDir)
        if (!createDir && !baseDir.exists()) return null
        val safeKind = sanitize(kind, "file")
        val safeId = sanitize(docId, "doc")
        val safeName = sanitize(fileName, "attachment")
        val candidate = File(baseDir, "${safeKind}_${safeId}_$safeName")
        val baseCanonical = baseDir.canonicalPath + File.separator
        return if (candidate.canonicalPath.startsWith(baseCanonical)) candidate else null
    }

    fun get(ctx: Context, kind: String, docId: String, fileName: String): File? {
        val f = fileFor(ctx, kind, docId, fileName, createDir = false) ?: return null
        return if (f.isFile && f.length() > 0L) f else null
    }

    fun put(ctx: Context, kind: String, docId: String, fileName: String, bytes: ByteArray): File {
        val target = fileFor(ctx, kind, docId, fileName, createDir = true)
            ?: File(dir(ctx, create = true), "${sanitize(kind, "file")}_${sanitize(fileName, "attachment")}")
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            tmp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        return target
    }

    fun remove(ctx: Context, kind: String, docId: String, fileName: String) {
        val f = fileFor(ctx, kind, docId, fileName, createDir = false) ?: return
        if (f.exists()) f.delete()
    }

    /** Clears cached files if the signed-in account changed since the last cached write/open. */
    fun ensureOwner(ctx: Context, uid: String?) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY_OWNER_UID, null)
        if (previous != null && previous != uid) {
            deleteAllFiles(ctx)
            prefs.edit { remove(KEY_TUITION_ID) }
        }
        if (uid.isNullOrBlank()) {
            deleteAllFiles(ctx)
            prefs.edit {
                remove(KEY_OWNER_UID)
                remove(KEY_TUITION_ID)
            }
        } else {
            prefs.edit { putString(KEY_OWNER_UID, uid) }
        }
    }

    /** Clears cached files whenever either the signed-in account or active tuition changes. */
    fun ensureScope(ctx: Context, uid: String?, tuitionId: String?) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevUid = prefs.getString(KEY_OWNER_UID, null)
        val prevTid = prefs.getString(KEY_TUITION_ID, null)
        val changed = (prevUid != null && prevUid != uid) || (prevTid != null && prevTid != tuitionId)
        if (changed || uid.isNullOrBlank() || tuitionId.isNullOrBlank()) {
            deleteAllFiles(ctx)
        }
        if (uid.isNullOrBlank()) {
            prefs.edit {
                remove(KEY_OWNER_UID)
                remove(KEY_TUITION_ID)
            }
        } else if (tuitionId.isNullOrBlank()) {
            prefs.edit {
                putString(KEY_OWNER_UID, uid)
                remove(KEY_TUITION_ID)
            }
        } else {
            prefs.edit {
                putString(KEY_OWNER_UID, uid)
                putString(KEY_TUITION_ID, tuitionId)
            }
        }
    }

    fun clear(ctx: Context) {
        deleteAllFiles(ctx)
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            remove(KEY_OWNER_UID)
            remove(KEY_TUITION_ID)
        }
    }

    private fun deleteAllFiles(ctx: Context) {
        val target = File(ctx.cacheDir, SUBDIR)
        if (target.exists()) {
            target.deleteRecursively()
        }
    }
}
