package com.example

import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.friendlyFirestoreMessage
import com.example.data.handleFirestoreError
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

// ---------- Students ----------

internal fun genCode(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val r = SecureRandom()
    return (1..8).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

fun AppVM.saveStudent(s: Student, onDone: ((Boolean) -> Unit)? = null) = ioResult("students", onDone = onDone) {
    val ref = if (s.id.isBlank()) db.collection("students").document() else db.collection("students").document(s.id)
    val code = if (s.parentCode.isBlank()) genCode() else s.parentCode
    val b = db.batch()
    val data = mutableMapOf<String, Any?>(
        "name" to s.name,
        "dob" to s.dob,
        "joinDate" to s.joinDate,
        "endDate" to s.endDate,
        "monthlyFee" to s.monthlyFee,
        "guardianName" to s.guardianName,
        "phone" to s.phone,
        "grade" to s.grade,
        "subjects" to s.subjects,
        "notes" to s.notes,
        "parentCode" to code,
        "batchTime" to s.batchTime
    )
    val cleanHistory = normalizeFeeHistory(s.feeHistory)
    if (cleanHistory.isNotEmpty()) {
        data["feeHistory"] = cleanHistory.map { mapOf("from" to it.from, "fee" to it.fee) }
    }
    b.set(ref, data)
    b.set(db.collection("codes").document(code), mapOf("studentId" to ref.id))
    b.commit().await()
    true
}

/** Makes a fresh parent code. Parents already linked keep their access. */
fun AppVM.newParentCode(s: Student) = io("students/${s.id}", OperationType.UPDATE) {
    val code = genCode()
    val b = db.batch()
    if (s.parentCode.isNotBlank()) b.delete(db.collection("codes").document(s.parentCode))
    b.set(db.collection("codes").document(code), mapOf("studentId" to s.id))
    b.update(db.collection("students").document(s.id), "parentCode", code)
    b.commit().await()
}

fun AppVM.deleteStudent(s: Student) = io("students/${s.id}", OperationType.DELETE) {
    val refs = mutableListOf<DocumentReference>()
    listOf("attendance", "payments", "homework", "homeworkData", "paymentClaims", "claimProofs", "messages", "progress").forEach { c ->
        db.collection(c).whereEqualTo("studentId", s.id).get().await().documents.forEach { refs += it.reference }
    }
    refs += db.collection("chats").document(s.id)
    refs += db.collection("presence").document(s.id)
    if (s.parentCode.isNotBlank()) refs += db.collection("codes").document(s.parentCode)
    refs += db.collection("students").document(s.id)
    refs.chunked(400).forEach { chunk ->
        val b = db.batch()
        chunk.forEach { b.delete(it) }
        b.commit().await()
    }
}

// ---------- Attendance ----------

fun AppVM.setAttendance(sid: String, date: String, present: Boolean?) = io("attendance/${sid}_$date") {
    if (holidays.value.any { it.date == date }) return@io
    val ref = db.collection("attendance").document("${sid}_$date")
    if (present == null) ref.delete().await()
    else ref.set(mapOf("studentId" to sid, "date" to date, "present" to present)).await()
    updateAttendanceInCaches(sid, date, present)
}

fun AppVM.markAllPresent(ids: List<String>, date: String) = io("attendance") {
    if (holidays.value.any { it.date == date }) return@io
    val existing = if (date < attendanceWindowCutoff) {
        val remote = db.collection("attendance")
            .whereEqualTo("date", date)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Attendance::class.java)?.copy(id = d.id) }
        attendanceDateCache[date] = remote
        rebuildAttendance()
        remote.map { it.studentId }.filter { it.isNotBlank() }.toSet()
    } else {
        attendance.value.filter { it.date == date }.map { it.studentId }.toSet()
    }
    val targetIds = ids.distinct().filter { it !in existing }
    if (targetIds.isEmpty()) return@io
    val b = db.batch()
    targetIds.forEach {
        b.set(
            db.collection("attendance").document("${it}_$date"),
            mapOf("studentId" to it, "date" to date, "present" to true)
        )
    }
    b.commit().await()
    targetIds.forEach { updateAttendanceInCaches(it, date, true) }
}

// ---------- Fees ----------

fun AppVM.addPayment(p: Payment, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("payments", OperationType.CREATE, onDone) {
        db.collection("payments").add(
            mapOf(
                "studentId" to p.studentId,
                "date" to p.date,
                "amount" to p.amount,
                "mode" to p.mode,
                "note" to p.note,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        true
    }

fun AppVM.deletePayment(p: Payment) = io("payments/${p.id}", OperationType.DELETE) {
    db.collection("payments").document(p.id).delete().await()
    removePaymentFromHistory(p.id)
}

// ---------- Announcements ----------

fun AppVM.addAnnouncement(
    title: String,
    body: String,
    audience: String = "ALL",
    validUntil: String = "",
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("announcements", OperationType.CREATE, onDone) {
    db.collection("announcements").add(
        mapOf(
            "title" to title,
            "body" to body,
            "date" to today(),
            "audience" to audience,
            "validUntil" to validUntil,
            "createdAt" to FieldValue.serverTimestamp()
        )
    ).await()
    true
}

fun AppVM.deleteAnnouncement(a: Announcement) = io("announcements/${a.id}", OperationType.DELETE) {
    db.collection("announcements").document(a.id).delete().await()
    removeAnnouncementFromOlder(a.id)
}

// ---------- Payment setup ----------

fun AppVM.saveUpi(
    id: String,
    name: String,
    centre: String = "",
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("settings/payment", onDone = onDone) {
    db.collection("settings").document("payment")
        .set(mapOf("upiId" to id, "payeeName" to name, "centreName" to centre)).await()
    message = str(R.string.common_saved)
    true
}

// ---------- Entry / exit (today only, no history) ----------

fun AppVM.markEntry(sid: String) = io("presence/$sid") {
    db.collection("presence").document(sid)
        .set(mapOf("date" to today(), "entryAt" to FieldValue.serverTimestamp(), "exitAt" to null)).await()
}

fun AppVM.markExit(sid: String) = io("presence/$sid") {
    val cur = currentPresence(presence.value.find { it.id == sid }, students.value.find { it.id == sid }?.batchTime ?: "")
    val ref = db.collection("presence").document(sid)
    if (cur != null) ref.set(mapOf("date" to today(), "exitAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
    else ref.set(mapOf("date" to today(), "entryAt" to null, "exitAt" to FieldValue.serverTimestamp())).await()
}

fun AppVM.resetPresence() = io("presence", OperationType.DELETE) {
    val b = db.batch()
    presence.value.forEach { b.delete(db.collection("presence").document(it.id)) }
    b.commit().await()
}

// ---------- Parent edits their own contact details ----------

fun AppVM.updateContact(
    studentId: String,
    name: String,
    phone: String,
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("students/$studentId", OperationType.UPDATE, onDone) {
    db.collection("students").document(studentId)
        .update(mapOf("guardianName" to name.trim(), "phone" to phone.trim())).await()
    message = str(R.string.profile_contact_saved)
    true
}

// ---------- Several children on one parent account ----------

/** If the selected child no longer exists (teacher deleted the student), fall back to one that does. */
fun AppVM.ensureValidChild() {
    val u = user ?: return
    if (u.role != "PARENT" || u.allKids) return
    val ids = students.value.map { it.id }
    if (ids.isNotEmpty() && u.studentId !in ids) selectChild(ids.first())
}

fun AppVM.selectChild(sid: String?) {
    val u = user ?: return
    closeThread()
    if (sid == null) {
        if (u.children().size < 2) return
        childPrefs.edit { putString("child_${u.id}", "ALL") }
        user = u.copy(studentId = null, allKids = true)
    } else {
        if (sid !in u.children()) return
        childPrefs.edit { putString("child_${u.id}", sid) }
        user = u.copy(studentId = sid, allKids = false)
    }
}

fun AppVM.addChild(code: String, cb: (String?) -> Unit) {
    val u = user ?: return
    val c = code.uppercase().filter { it.isLetterOrDigit() }
    if (c.length != 8) { cb(str(R.string.err_enter_code_8)); return }
    viewModelScope.launch {
        try {
            val d = db.collection("codes").document(c).get().await()
            val sid = d.getString("studentId")
            if (!d.exists() || sid == null) { cb(str(R.string.err_code_not_found)); return@launch }
            val kids = u.children()
            if (sid in kids) { cb(str(R.string.err_child_already_added)); return@launch }
            if (kids.size >= 10) { cb(str(R.string.err_max_children)); return@launch }
            val nextKids = kids + sid
            db.collection("users").document(u.id)
                .update(mapOf("studentIds" to nextKids, "lastCode" to c)).await()
            childPrefs.edit { putString("child_${u.id}", sid) }
            user = u.copy(studentIds = nextKids, studentId = sid, allKids = false)
            attachSingleChildListeners(sid, nextKids)
            cb(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${u.id}")
            cb(friendlyErr(e, R.string.err_add_child_failed))
        }
    }
}

// ---------- Holidays ----------

fun AppVM.addHoliday(date: String, title: String, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("holidays/$date", OperationType.WRITE, onDone) {
        val cleanTitle = title.trim()
        if (date.isBlank() || cleanTitle.isBlank()) return@ioResult false
        db.collection("holidays").document(date)
            .set(
                mapOf(
                    "date" to date,
                    "title" to cleanTitle,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        true
    }

fun AppVM.deleteHoliday(h: Holiday) = io("holidays/${h.id}", OperationType.DELETE) {
    db.collection("holidays").document(h.id).delete().await()
}

// ---------- Progress (test scores & notes) ----------

fun AppVM.addProgress(rec: ProgressRecord, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("progress", OperationType.CREATE, onDone) {
        db.collection("progress").add(
            mapOf(
                "studentId" to rec.studentId,
                "title" to rec.title.trim(),
                "date" to rec.date,
                "marks" to rec.marks,
                "maxMarks" to rec.maxMarks,
                "note" to rec.note.trim(),
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        true
    }

fun AppVM.deleteProgress(rec: ProgressRecord) = io("progress/${rec.id}", OperationType.DELETE) {
    db.collection("progress").document(rec.id).delete().await()
}
