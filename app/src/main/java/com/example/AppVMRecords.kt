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
    val tid = requireTuitionId()
    val tRef = tuitionDocRef(tid)
    val studentsCol = tuitionCol(TuitionPaths.SUB_STUDENTS, tid)
    val isCreate = s.id.isBlank()
    val ref = if (isCreate) studentsCol.document() else studentsCol.document(s.id)
    val code = if (s.parentCode.isBlank()) genCode() else s.parentCode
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
    if (isCreate) {
        db.runTransaction { tx ->
            val tSnap = tx.get(tRef)
            val currentCount = tSnap.getLong("studentCount") ?: 0L
            val maxStudents = tSnap.getLong("maxStudents") ?: MAX_STUDENTS_PER_TUITION
            if (tSnap.getString("status") != TUITION_STATUS_ACTIVE) {
                throw IllegalStateException("Tuition is not active")
            }
            if (currentCount >= maxStudents) {
                throw IllegalStateException("Student limit reached ($maxStudents)")
            }
            tx.set(ref, data)
            tx.set(TuitionPaths.codeDoc(db, code), TuitionPaths.parentCodePayload(tid, ref.id))
            tx.update(tRef, TuitionPaths.studentCreateTuitionUpdate(currentCount + 1L, ref.id))
            null
        }.await()
    } else {
        if (s.parentCode.isBlank()) {
            val b = db.batch()
            b.set(ref, data)
            b.set(TuitionPaths.codeDoc(db, code), TuitionPaths.parentCodePayload(tid, ref.id))
            b.commit().await()
        } else {
            ref.set(data).await()
        }
    }
    true
}

/** Makes a fresh parent code. Parents already linked keep their access. */
fun AppVM.newParentCode(s: Student) = io("students/${s.id}", OperationType.UPDATE) {
    val tid = requireTuitionId()
    val code = genCode()
    val b = db.batch()
    if (s.parentCode.isNotBlank()) b.delete(TuitionPaths.codeDoc(db, s.parentCode))
    b.set(TuitionPaths.codeDoc(db, code), TuitionPaths.parentCodePayload(tid, s.id))
    b.update(tuitionCol(TuitionPaths.SUB_STUDENTS, tid).document(s.id), "parentCode", code)
    b.commit().await()
}

fun AppVM.deleteStudent(s: Student) = io("students/${s.id}", OperationType.DELETE) {
    val tid = requireTuitionId()
    val refs = mutableListOf<DocumentReference>()
    TuitionPaths.STUDENT_LINKED_SUBCOLLECTIONS.forEach { c ->
        tuitionCol(c, tid).whereEqualTo("studentId", s.id).get().await().documents.forEach { refs += it.reference }
    }
    refs += tuitionCol(TuitionPaths.SUB_CHATS, tid).document(s.id)
    refs += tuitionCol(TuitionPaths.SUB_PRESENCE, tid).document(s.id)
    refs.chunked(400).forEach { chunk ->
        val b = db.batch()
        chunk.forEach { b.delete(it) }
        b.commit().await()
    }
    // Delete student + parent code one at a time inside a transaction updating studentCount and lastStudentId.
    val tRef = tuitionDocRef(tid)
    val studentRef = tuitionCol(TuitionPaths.SUB_STUDENTS, tid).document(s.id)
    db.runTransaction { tx ->
        val tSnap = tx.get(tRef)
        val currentCount = tSnap.getLong("studentCount") ?: 0L
        val nextCount = (currentCount - 1L).coerceAtLeast(0L)
        if (s.parentCode.isNotBlank()) {
            tx.delete(TuitionPaths.codeDoc(db, s.parentCode))
        }
        tx.delete(studentRef)
        tx.update(tRef, TuitionPaths.studentDeleteTuitionUpdate(nextCount, s.id))
        null
    }.await()
}

// ---------- Attendance ----------

fun AppVM.setAttendance(sid: String, date: String, present: Boolean?) = io("attendance/${sid}_$date") {
    if (holidays.value.any { it.date == date }) return@io
    val ref = tuitionCol(TuitionPaths.SUB_ATTENDANCE).document("${sid}_$date")
    if (present == null) ref.delete().await()
    else ref.set(mapOf("studentId" to sid, "date" to date, "present" to present)).await()
    updateAttendanceInCaches(sid, date, present)
}

fun AppVM.markAllPresent(ids: List<String>, date: String) = io("attendance") {
    if (holidays.value.any { it.date == date }) return@io
    val token = scopeToken
    val attCol = tuitionCol(TuitionPaths.SUB_ATTENDANCE)
    val existing = if (date < attendanceWindowCutoff) {
        val remote = attCol
            .whereEqualTo("date", date)
            .get()
            .await()
            .documents
            .mapNotNull { d -> d.toObject(Attendance::class.java)?.copy(id = d.id) }
        if (token != scopeToken) return@io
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
            attCol.document("${it}_$date"),
            mapOf("studentId" to it, "date" to date, "present" to true)
        )
    }
    b.commit().await()
    if (token != scopeToken) return@io
    targetIds.forEach { updateAttendanceInCaches(it, date, true) }
}

// ---------- Fees ----------

fun AppVM.addPayment(p: Payment, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("payments", OperationType.CREATE, onDone) {
        tuitionCol(TuitionPaths.SUB_PAYMENTS).add(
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
    val token = scopeToken
    tuitionCol(TuitionPaths.SUB_PAYMENTS).document(p.id).delete().await()
    if (token == scopeToken) removePaymentFromHistory(p.id)
}

// ---------- Announcements ----------

fun AppVM.addAnnouncement(
    title: String,
    body: String,
    audience: String = "ALL",
    validUntil: String = "",
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("announcements", OperationType.CREATE, onDone) {
    tuitionCol(TuitionPaths.SUB_ANNOUNCEMENTS).add(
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
    val token = scopeToken
    tuitionCol(TuitionPaths.SUB_ANNOUNCEMENTS).document(a.id).delete().await()
    if (token == scopeToken) removeAnnouncementFromOlder(a.id)
}

// ---------- Payment setup ----------

fun AppVM.saveUpi(
    id: String,
    name: String,
    centre: String = "",
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("settings/payment", onDone = onDone) {
    tuitionCol(TuitionPaths.SUB_SETTINGS).document("payment")
        .set(mapOf("upiId" to id, "payeeName" to name, "centreName" to centre)).await()
    message = str(R.string.common_saved)
    true
}

// ---------- Entry / exit (today only, no history) ----------

fun AppVM.markEntry(sid: String) = io("presence/$sid") {
    tuitionCol(TuitionPaths.SUB_PRESENCE).document(sid)
        .set(mapOf("date" to today(), "entryAt" to FieldValue.serverTimestamp(), "exitAt" to null)).await()
}

fun AppVM.markExit(sid: String) = io("presence/$sid") {
    val cur = currentPresence(presence.value.find { it.id == sid }, students.value.find { it.id == sid }?.batchTime ?: "")
    val ref = tuitionCol(TuitionPaths.SUB_PRESENCE).document(sid)
    if (cur != null) ref.set(mapOf("date" to today(), "exitAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
    else ref.set(mapOf("date" to today(), "entryAt" to null, "exitAt" to FieldValue.serverTimestamp())).await()
}

fun AppVM.resetPresence() = io("presence", OperationType.DELETE) {
    val col = tuitionCol(TuitionPaths.SUB_PRESENCE)
    val b = db.batch()
    presence.value.forEach { b.delete(col.document(it.id)) }
    b.commit().await()
}

// ---------- Parent edits their own contact details ----------

fun AppVM.updateContact(
    studentId: String,
    name: String,
    phone: String,
    onDone: ((Boolean) -> Unit)? = null
) = ioResult("students/$studentId", OperationType.UPDATE, onDone) {
    tuitionCol(TuitionPaths.SUB_STUDENTS).document(studentId)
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
    val key = if (u.tuitionId.isNotBlank()) "child_${u.id}_${u.tuitionId}" else "child_${u.id}"
    closeThread()
    if (sid == null) {
        if (u.children().size < 2) return
        childPrefs.edit { putString(key, "ALL") }
        user = u.copy(studentId = null, allKids = true)
    } else {
        if (sid !in u.children()) return
        childPrefs.edit { putString(key, sid) }
        user = u.copy(studentId = sid, allKids = false)
    }
}

fun AppVM.addChild(code: String, cb: (String?) -> Unit) {
    val u = user ?: return
    val activeTid = currentTuitionIdOrNull() ?: return
    val c = code.uppercase().filter { it.isLetterOrDigit() }
    if (c.length != 8) { cb(str(R.string.err_enter_code_8)); return }
    val token = scopeToken
    viewModelScope.launch {
        try {
            val d = TuitionPaths.codeDoc(db, c).get().await()
            val codeTid = d.getString("tuitionId")
            val sid = d.getString("studentId")
            val active = d.getBoolean("active") == true
            if (!d.exists() || !active || codeTid.isNullOrBlank() || sid.isNullOrBlank()) {
                cb(str(R.string.err_code_not_found))
                return@launch
            }
            if (codeTid != activeTid) {
                cb(str(R.string.err_code_not_found))
                return@launch
            }
            val kids = u.children()
            if (sid in kids) { cb(str(R.string.err_child_already_added)); return@launch }
            if (kids.size >= 10) { cb(str(R.string.err_max_children)); return@launch }
            val nextKids = kids + sid
            TuitionPaths.parentAccessDoc(db, activeTid, u.id)
                .update(
                    mapOf(
                        "studentIds" to nextKids,
                        "lastCode" to c,
                        "consentAt" to FieldValue.serverTimestamp(),
                        "consentVersion" to CONSENT_VERSION_TESTING
                    )
                ).await()
            if (token != scopeToken) { cb(null); return@launch }
            childPrefs.edit { putString("child_${u.id}_$activeTid", sid) }
            user = u.copy(studentIds = nextKids, studentId = sid, allKids = false)
            attachSingleChildListeners(sid, nextKids)
            cb(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "tuitions/$activeTid/parentAccess/${u.id}")
            cb(friendlyErr(e, R.string.err_add_child_failed))
        }
    }
}

// ---------- Holidays ----------

fun AppVM.addHoliday(date: String, title: String, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("holidays/$date", OperationType.WRITE, onDone) {
        val cleanTitle = title.trim()
        if (date.isBlank() || cleanTitle.isBlank()) return@ioResult false
        tuitionCol(TuitionPaths.SUB_HOLIDAYS).document(date)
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
    tuitionCol(TuitionPaths.SUB_HOLIDAYS).document(h.id).delete().await()
}

// ---------- Progress (test scores & notes) ----------

fun AppVM.addProgress(rec: ProgressRecord, onDone: ((Boolean) -> Unit)? = null) =
    ioResult("progress", OperationType.CREATE, onDone) {
        tuitionCol(TuitionPaths.SUB_PROGRESS).add(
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
    tuitionCol(TuitionPaths.SUB_PROGRESS).document(rec.id).delete().await()
}
