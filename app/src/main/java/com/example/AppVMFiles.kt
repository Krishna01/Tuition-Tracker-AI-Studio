package com.example

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MAX_ATTACHMENT_BYTES = 700_000

private fun prepareAttachment(bytes: ByteArray, mime: String): Pair<ByteArray, String>? {
    if (!mime.startsWith("image/")) return if (bytes.size <= MAX_ATTACHMENT_BYTES) bytes to mime else null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    var q = 85
    while (q >= 25) {
        val bo = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, q, bo)
        if (bo.size() <= MAX_ATTACHMENT_BYTES) return bo.toByteArray() to "image/jpeg"
        q -= 15
    }
    return null
}

private suspend fun AppVM.readPrepared(uri: Uri): Triple<ByteArray, String, String>? {
    val cr = getApplication<Application>().contentResolver
    var name = "file"
    var size = -1L
    cr.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0) name = c.getString(i) ?: "file"
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
        }
    }
    if (size > 25_000_000) {
        message = str(R.string.err_file_too_large)
        return null
    }
    val mime = cr.getType(uri) ?: "application/octet-stream"
    val p = withContext(Dispatchers.IO) {
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        prepareAttachment(bytes, mime)
    }
    if (p == null) {
        message = str(R.string.err_attachment_too_big)
        return null
    }
    val outName = if (p.second == "image/jpeg" && mime != "image/jpeg") {
        name.substringBeforeLast('.') + ".jpg"
    } else {
        name
    }
    return Triple(p.first, p.second, outName)
}

// ---------- Homework (stored in Firestore) ----------

fun AppVM.addHomework(
    uri: Uri,
    title: String,
    studentId: String,
    by: String,
    dueDate: String = "",
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("homework", OperationType.CREATE, onDone) {
    val att = readPrepared(uri) ?: return@ioResult false
    val (data, outMime, outName) = att
    message = str(R.string.common_uploading)
    val ref = tuitionCol(TuitionPaths.SUB_HOMEWORK).document()
    val b = db.batch()
    b.set(
        tuitionCol(TuitionPaths.SUB_HOMEWORK_DATA).document(ref.id),
        mapOf("studentId" to studentId, "data" to Base64.encodeToString(data, Base64.NO_WRAP))
    )
    b.set(
        ref,
        mapOf(
            "studentId" to studentId,
            "title" to title.ifBlank { outName },
            "fileName" to outName,
            "mime" to outMime,
            "sizeKb" to (data.size / 1024).toLong(),
            "uploadedBy" to by,
            "date" to today(),
            "dueDate" to dueDate,
            "createdAt" to FieldValue.serverTimestamp()
        )
    )
    b.commit().await()
    message = str(R.string.common_uploaded)
    true
}

fun AppVM.openHomework(h: Homework) = io("homeworkData/${h.id}", OperationType.GET) {
    val ctx = getApplication<Application>()
    val cached = withContext(Dispatchers.IO) {
        AttachmentCache.get(ctx, AttachmentCache.KIND_HOMEWORK, h.id, h.fileName)
    }
    val token = scopeToken
    val f = if (cached != null) {
        cached
    } else {
        val d = tuitionCol(TuitionPaths.SUB_HOMEWORK_DATA).document(h.id).get().await()
        if (token != scopeToken) return@io
        val b64 = d.getString("data") ?: run { message = str(R.string.common_file_not_found); return@io }
        withContext(Dispatchers.IO) {
            if (token != scopeToken) null
            else AttachmentCache.put(
                ctx,
                AttachmentCache.KIND_HOMEWORK,
                h.id,
                h.fileName,
                Base64.decode(b64, Base64.DEFAULT)
            )
        } ?: return@io
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, h.mime)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}

fun AppVM.deleteHomework(h: Homework) = io("homework/${h.id}", OperationType.DELETE) {
    val token = scopeToken
    val b = db.batch()
    b.delete(tuitionCol(TuitionPaths.SUB_HOMEWORK).document(h.id))
    b.delete(tuitionCol(TuitionPaths.SUB_HOMEWORK_DATA).document(h.id))
    b.commit().await()
    withContext(Dispatchers.IO) {
        AttachmentCache.remove(getApplication(), AttachmentCache.KIND_HOMEWORK, h.id, h.fileName)
    }
    if (token == scopeToken) removeHomeworkFromOlder(h.id)
}

// ---------- Parent payment claims ("I've paid") ----------

fun AppVM.submitClaim(
    sid: String,
    amount: Double,
    note: String,
    proof: Uri?,
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("paymentClaims", OperationType.CREATE, onDone) {
    val att = if (proof != null) (readPrepared(proof) ?: return@ioResult false) else null
    message = str(R.string.common_sending)
    val ref = tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS).document()
    val b = db.batch()
    if (att != null) {
        b.set(
            tuitionCol(TuitionPaths.SUB_CLAIM_PROOFS).document(ref.id),
            mapOf("studentId" to sid, "data" to Base64.encodeToString(att.first, Base64.NO_WRAP))
        )
    }
    b.set(
        ref,
        mapOf(
            "studentId" to sid,
            "amount" to amount,
            "date" to today(),
            "note" to note,
            "status" to "PENDING",
            "proofName" to (att?.third ?: ""),
            "proofMime" to (att?.second ?: ""),
            "createdAt" to FieldValue.serverTimestamp()
        )
    )
    b.commit().await()
    message = str(R.string.common_sent_to_teacher)
    true
}

fun AppVM.confirmClaim(c: PaymentClaim) {
    if (c.id.isBlank() || c.id in busyClaimIds.value) return
    busyClaimIds.value = busyClaimIds.value + c.id
    val defaultNote = str(R.string.claim_default_confirmed_note)
    val token = scopeToken
    val tid = currentTuitionIdOrNull() ?: return
    viewModelScope.launch {
        try {
            val claimRef = tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid).document(c.id)
            val confirmed = db.runTransaction { tx ->
                val snap = tx.get(claimRef)
                if (!snap.exists() || snap.getString("status") != "PENDING") {
                    return@runTransaction false
                }
                val studentId = snap.getString("studentId") ?: c.studentId
                val date = snap.getString("date") ?: c.date
                val amount = (snap.get("amount") as? Number)?.toDouble() ?: c.amount
                val note = (snap.getString("note") ?: c.note).ifBlank { defaultNote }
                val payRef = tuitionCol(TuitionPaths.SUB_PAYMENTS, tid).document()
                tx.set(
                    payRef,
                    mapOf(
                        "studentId" to studentId,
                        "date" to date,
                        "amount" to amount,
                        "mode" to "UPI",
                        "note" to note,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    claimRef,
                    mapOf("status" to "CONFIRMED", "decidedAt" to FieldValue.serverTimestamp())
                )
                true
            }.await()
            if (confirmed && token == scopeToken) {
                updateClaimStatusInOlder(c.id, "CONFIRMED")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "paymentClaims/${c.id}")
            message = friendlyErr(e, R.string.common_something_went_wrong)
        } finally {
            busyClaimIds.value = busyClaimIds.value - c.id
        }
    }
}

fun AppVM.rejectClaim(c: PaymentClaim) {
    if (c.id.isBlank() || c.id in busyClaimIds.value) return
    busyClaimIds.value = busyClaimIds.value + c.id
    val token = scopeToken
    val tid = currentTuitionIdOrNull() ?: return
    viewModelScope.launch {
        try {
            tuitionCol(TuitionPaths.SUB_PAYMENT_CLAIMS, tid).document(c.id)
                .update(mapOf("status" to "REJECTED", "decidedAt" to FieldValue.serverTimestamp())).await()
            if (token == scopeToken) updateClaimStatusInOlder(c.id, "REJECTED")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "paymentClaims/${c.id}")
            message = friendlyErr(e, R.string.common_something_went_wrong)
        } finally {
            busyClaimIds.value = busyClaimIds.value - c.id
        }
    }
}

fun AppVM.openClaimProof(c: PaymentClaim) = io("claimProofs/${c.id}", OperationType.GET) {
    val ctx = getApplication<Application>()
    val cached = withContext(Dispatchers.IO) {
        AttachmentCache.get(ctx, AttachmentCache.KIND_PROOF, c.id, c.proofName)
    }
    val token = scopeToken
    val f = if (cached != null) {
        cached
    } else {
        val d = tuitionCol(TuitionPaths.SUB_CLAIM_PROOFS).document(c.id).get().await()
        if (token != scopeToken) return@io
        val b64 = d.getString("data") ?: run { message = str(R.string.common_attachment_not_found); return@io }
        withContext(Dispatchers.IO) {
            if (token != scopeToken) null
            else AttachmentCache.put(
                ctx,
                AttachmentCache.KIND_PROOF,
                c.id,
                c.proofName,
                Base64.decode(b64, Base64.DEFAULT)
            )
        } ?: return@io
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, c.proofMime)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}
