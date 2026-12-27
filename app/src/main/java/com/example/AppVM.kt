package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.friendlyFirestoreMessage
import com.example.data.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

class AppVM(app: Application) : AndroidViewModel(app) {
    private val auth = Firebase.auth
    private val db: FirebaseFirestore =
        FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))

    val students = MutableStateFlow<List<Student>>(emptyList())
    val attendance = MutableStateFlow<List<Attendance>>(emptyList())
    val payments = MutableStateFlow<List<Payment>>(emptyList())
    val homework = MutableStateFlow<List<Homework>>(emptyList())
    val announcements = MutableStateFlow<List<Announcement>>(emptyList())
    val upi = MutableStateFlow(UpiSettings())
    val claims = MutableStateFlow<List<PaymentClaim>>(emptyList())
    val chats = MutableStateFlow<List<Chat>>(emptyList())
    val presence = MutableStateFlow<List<Presence>>(emptyList())

    /** Bumped when the Messages tab/menu item is tapped again, to go back to the inbox */
    var chatReset by mutableStateOf(0)
    val thread = MutableStateFlow<List<ChatMessage>>(emptyList())
    private var threadReg: ListenerRegistration? = null

    var user by mutableStateOf<User?>(null)
        private set

    /** True when a Firebase Google account is signed in (profile may still need SetupScreen) */
    var signedIn by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set

    /** Student name shown in the top bar while the teacher has a chat open */
    var chatTitle by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    private val regs = mutableListOf<ListenerRegistration>()
    private val childPrefs
        get() = getApplication<Application>().getSharedPreferences("child", Context.MODE_PRIVATE)

    init {
        viewModelScope.launch {
            if (auth.currentUser != null) loadProfile()
            ready = true
        }
    }

    private fun io(path: String? = null, op: OperationType = OperationType.WRITE, block: suspend () -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, op, path)
                message = friendlyFirestoreMessage(e, "Something went wrong")
            }
        }

    // ---------- Auth ----------

    fun defaultDisplayName(): String = auth.currentUser?.displayName.orEmpty()

    fun onSignedInWithGoogle() {
        viewModelScope.launch {
            ready = false
            loadProfile()
            ready = true
        }
    }

    private suspend fun loadProfile() {
        val cu = auth.currentUser ?: return
        try {
            signedIn = true
            val d = db.collection("users").document(cu.uid).get().await()
            if (d.exists()) {
                var u = (d.toObject(User::class.java) ?: User()).copy(id = cu.uid)
                if (u.role == "PARENT") {
                    val kids = u.children()
                    val saved = childPrefs.getString("child_${u.id}", null)
                    u = if (saved == "ALL" && kids.size > 1) {
                        u.copy(studentId = null, allKids = true)
                    } else {
                        u.copy(
                            studentId = if (saved != null && saved in kids) saved else kids.firstOrNull(),
                            allKids = false
                        )
                    }
                }
                user = u
                attach(u)
            } else {
                user = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/${cu.uid}")
            clearLocalState()
            message = "Could not load your profile. Check internet and sign in again."
        }
    }

    fun completeTeacher(name: String, cb: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { cb("Please sign in first"); return }
        if (name.isBlank()) { cb("Enter your name"); return }
        viewModelScope.launch {
            try {
                db.collection("users").document(uid)
                    .set(
                        mapOf(
                            "role" to "TEACHER",
                            "name" to name.trim(),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                loadProfile()
                cb(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, "users/$uid")
                cb(friendlyFirestoreMessage(e, "Could not create teacher profile. Check your internet."))
            }
        }
    }

    fun completeParent(name: String, code: String, cb: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { cb("Please sign in first"); return }
        val c = code.uppercase().filter { it.isLetterOrDigit() }
        if (name.isBlank() || c.length != 8) {
            cb("Enter your name and the 8-character code from your teacher")
            return
        }
        viewModelScope.launch {
            try {
                val d = db.collection("codes").document(c).get().await()
                val sid = d.getString("studentId")
                if (!d.exists() || sid == null) {
                    cb("Code not found. Check it with your teacher.")
                    return@launch
                }
                db.collection("users").document(uid)
                    .set(
                        mapOf(
                            "role" to "PARENT",
                            "name" to name.trim(),
                            "studentIds" to listOf(sid),
                            "parentCode" to c,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                loadProfile()
                cb(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, "users/$uid")
                cb(friendlyFirestoreMessage(e, "Code not found (or no internet)"))
            }
        }
    }

    private fun detach() {
        regs.forEach { it.remove() }
        regs.clear()
    }

    private fun clearLocalState() {
        detach()
        students.value = emptyList()
        attendance.value = emptyList()
        payments.value = emptyList()
        homework.value = emptyList()
        announcements.value = emptyList()
        upi.value = UpiSettings()
        claims.value = emptyList()
        chats.value = emptyList()
        presence.value = emptyList()
        closeThread()
    }

    fun logout() {
        clearLocalState()
        val cm = CredentialManager.create(getApplication())
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    cm.clearCredentialState(ClearCredentialStateRequest())
                } catch (_: Exception) {
                } finally {
                    auth.signOut()
                    user = null
                    signedIn = false
                }
            }
        }
    }

    override fun onCleared() {
        detach()
        closeThread()
        super.onCleared()
    }

    // ---------- Live data ----------

    private fun <T : Any> listen(
        path: String,
        q: Query,
        cls: Class<T>,
        withId: (T, String) -> T,
        out: MutableStateFlow<List<T>>,
        sort: (List<T>) -> List<T>,
        estimateTimestamps: Boolean = false
    ) {
        regs += q.addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, path)
                return@addSnapshotListener
            }
            if (snap != null) {
                val behavior = if (estimateTimestamps) {
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                } else {
                    DocumentSnapshot.ServerTimestampBehavior.NONE
                }
                out.value = sort(snap.documents.mapNotNull { d -> d.toObject(cls, behavior)?.let { withId(it, d.id) } })
            }
        }
    }

    /** One equality query per child (keeps the security rules simple), merged into one list. */
    private fun <T : Any> listenPerChild(
        kids: List<String>,
        collection: String,
        cls: Class<T>,
        withId: (T, String) -> T,
        out: MutableStateFlow<List<T>>,
        sort: (List<T>) -> List<T>,
        estimateTimestamps: Boolean = false
    ) {
        val parts = mutableMapOf<String, List<T>>()
        val behavior = if (estimateTimestamps) {
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        } else {
            DocumentSnapshot.ServerTimestampBehavior.NONE
        }
        kids.forEach { sid ->
            regs += db.collection(collection).whereEqualTo("studentId", sid).addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, collection)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    parts[sid] = snap.documents.mapNotNull { d -> d.toObject(cls, behavior)?.let { withId(it, d.id) } }
                    out.value = sort(parts.values.flatten())
                }
            }
        }
    }

    /** One document per child (students, chats, presence), merged into one list in the children's order. */
    private fun <T : Any> docsPerChild(
        kids: List<String>,
        collection: String,
        out: MutableStateFlow<List<T>>,
        parse: (DocumentSnapshot) -> T?
    ) {
        val parts = mutableMapOf<String, T>()
        kids.forEach { sid ->
            regs += db.collection(collection).document(sid).addSnapshotListener { d, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.GET, "$collection/$sid")
                    return@addSnapshotListener
                }
                val item = if (d != null && d.exists()) parse(d) else null
                if (item != null) parts[sid] = item else parts.remove(sid)
                out.value = kids.mapNotNull { parts[it] }
            }
        }
    }

    private fun attach(u: User) {
        detach()
        if (u.role == "TEACHER") {
            listen("students", db.collection("students"), Student::class.java, { o, id -> o.copy(id = id) }, students, { l -> l.sortedBy { it.name } })
            listen("attendance", db.collection("attendance"), Attendance::class.java, { o, id -> o.copy(id = id) }, attendance, { it })
            listen("payments", db.collection("payments"), Payment::class.java, { o, id -> o.copy(id = id) }, payments, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
            listen("homework", db.collection("homework"), Homework::class.java, { o, id -> o.copy(id = id) }, homework, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
            listen("paymentClaims", db.collection("paymentClaims"), PaymentClaim::class.java, { o, id -> o.copy(id = id) }, claims, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
            listen("chats", db.collection("chats"), Chat::class.java, { o, id -> o.copy(id = id) }, chats, { it }, estimateTimestamps = true)
            listen("presence", db.collection("presence"), Presence::class.java, { o, id -> o.copy(id = id) }, presence, { it }, estimateTimestamps = true)
        } else {
            val kids = u.children()
            if (kids.isNotEmpty()) {
                docsPerChild(kids, "students", students) { d -> d.toObject(Student::class.java)?.copy(id = d.id) }
                docsPerChild(kids, "chats", chats) { d ->
                    d.toObject(Chat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                }
                docsPerChild(kids, "presence", presence) { d ->
                    d.toObject(Presence::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                }
                listenPerChild(kids, "attendance", Attendance::class.java, { o, id -> o.copy(id = id) }, attendance, { it })
                listenPerChild(kids, "payments", Payment::class.java, { o, id -> o.copy(id = id) }, payments, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
                listenPerChild(kids, "homework", Homework::class.java, { o, id -> o.copy(id = id) }, homework, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
                listenPerChild(kids, "paymentClaims", PaymentClaim::class.java, { o, id -> o.copy(id = id) }, claims, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
            }
        }
        regs += db.collection("settings").document("payment").addSnapshotListener { s, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, "settings/payment")
                return@addSnapshotListener
            }
            upi.value = s?.toObject(UpiSettings::class.java) ?: UpiSettings()
        }
        listen("announcements", db.collection("announcements"), Announcement::class.java, { o, id -> o.copy(id = id) }, announcements, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
    }

    // ---------- Students ----------

    private fun genCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = SecureRandom()
        return (1..8).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    fun saveStudent(s: Student) = io("students") {
        val ref = if (s.id.isBlank()) db.collection("students").document() else db.collection("students").document(s.id)
        val code = if (s.parentCode.isBlank()) genCode() else s.parentCode
        val b = db.batch()
        b.set(
            ref,
            mapOf(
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
        )
        b.set(db.collection("codes").document(code), mapOf("studentId" to ref.id))
        b.commit().await()
    }

    /** Makes a fresh parent code. Parents already linked keep their access. */
    fun newParentCode(s: Student) = io("students/${s.id}", OperationType.UPDATE) {
        val code = genCode()
        val b = db.batch()
        if (s.parentCode.isNotBlank()) b.delete(db.collection("codes").document(s.parentCode))
        b.set(db.collection("codes").document(code), mapOf("studentId" to s.id))
        b.update(db.collection("students").document(s.id), "parentCode", code)
        b.commit().await()
    }

    fun deleteStudent(s: Student) = io("students/${s.id}", OperationType.DELETE) {
        val refs = mutableListOf<DocumentReference>()
        listOf("attendance", "payments", "homework", "homeworkData", "paymentClaims", "claimProofs", "messages").forEach { c ->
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

    fun setAttendance(sid: String, date: String, present: Boolean?) = io("attendance/${sid}_$date") {
        val ref = db.collection("attendance").document("${sid}_$date")
        if (present == null) ref.delete().await()
        else ref.set(mapOf("studentId" to sid, "date" to date, "present" to present)).await()
    }

    fun markAllPresent(ids: List<String>, date: String) = io("attendance") {
        val b = db.batch()
        ids.forEach {
            b.set(
                db.collection("attendance").document("${it}_$date"),
                mapOf("studentId" to it, "date" to date, "present" to true)
            )
        }
        b.commit().await()
    }

    // ---------- Fees ----------

    fun addPayment(p: Payment) = io("payments", OperationType.CREATE) {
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
    }

    fun deletePayment(p: Payment) = io("payments/${p.id}", OperationType.DELETE) {
        db.collection("payments").document(p.id).delete().await()
    }

    // ---------- Homework (stored in Firestore) ----------

    private val maxBytes = 700_000

    private fun prepare(bytes: ByteArray, mime: String): Pair<ByteArray, String>? {
        if (!mime.startsWith("image/")) return if (bytes.size <= maxBytes) bytes to mime else null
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
            if (bo.size() <= maxBytes) return bo.toByteArray() to "image/jpeg"
            q -= 15
        }
        return null
    }

    private suspend fun readPrepared(uri: Uri): Triple<ByteArray, String, String>? {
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
            message = "File is too large"
            return null
        }
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val p = withContext(Dispatchers.IO) {
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            prepare(bytes, mime)
        }
        if (p == null) {
            message = "Attachment too big: PDF/Word files must be under about 700 KB (photos are shrunk automatically)"
            return null
        }
        val outName = if (p.second == "image/jpeg" && mime != "image/jpeg") {
            name.substringBeforeLast('.') + ".jpg"
        } else {
            name
        }
        return Triple(p.first, p.second, outName)
    }

    fun addHomework(uri: Uri, title: String, studentId: String, by: String, dueDate: String = "") =
        io("homework", OperationType.CREATE) {
            val att = readPrepared(uri) ?: return@io
            val (data, outMime, outName) = att
            message = "Uploading…"
            val ref = db.collection("homework").document()
            val b = db.batch()
            b.set(
                db.collection("homeworkData").document(ref.id),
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
            message = "Uploaded"
        }

    fun openHomework(h: Homework) = io("homeworkData/${h.id}", OperationType.GET) {
        val d = db.collection("homeworkData").document(h.id).get().await()
        val b64 = d.getString("data") ?: run { message = "File not found"; return@io }
        val ctx = getApplication<Application>()
        val f = File(File(ctx.cacheDir, "shared").apply { mkdirs() }, h.fileName.replace("/", "_"))
        withContext(Dispatchers.IO) { f.writeBytes(Base64.decode(b64, Base64.DEFAULT)) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, h.mime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    fun deleteHomework(h: Homework) = io("homework/${h.id}", OperationType.DELETE) {
        val b = db.batch()
        b.delete(db.collection("homework").document(h.id))
        b.delete(db.collection("homeworkData").document(h.id))
        b.commit().await()
    }

    // ---------- Announcements ----------

    fun addAnnouncement(title: String, body: String, audience: String = "ALL", validUntil: String = "") =
        io("announcements", OperationType.CREATE) {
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
        }

    fun deleteAnnouncement(a: Announcement) = io("announcements/${a.id}", OperationType.DELETE) {
        db.collection("announcements").document(a.id).delete().await()
    }

    // ---------- Payment setup ----------

    fun saveUpi(id: String, name: String, centre: String = "") = io("settings/payment") {
        db.collection("settings").document("payment")
            .set(mapOf("upiId" to id, "payeeName" to name, "centreName" to centre)).await()
        message = "Saved"
    }

    // ---------- Parent payment claims ("I've paid") ----------

    fun submitClaim(sid: String, amount: Double, note: String, proof: Uri?) =
        io("paymentClaims", OperationType.CREATE) {
            val att = if (proof != null) (readPrepared(proof) ?: return@io) else null
            message = "Sending…"
            val ref = db.collection("paymentClaims").document()
            val b = db.batch()
            if (att != null) {
                b.set(
                    db.collection("claimProofs").document(ref.id),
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
            message = "Sent to your teacher"
        }

    fun confirmClaim(c: PaymentClaim) = io("paymentClaims/${c.id}", OperationType.UPDATE) {
        val b = db.batch()
        b.set(
            db.collection("payments").document(),
            mapOf(
                "studentId" to c.studentId,
                "date" to c.date,
                "amount" to c.amount,
                "mode" to "UPI",
                "note" to (if (c.note.isBlank()) "Parent payment (confirmed)" else c.note),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        b.update(
            db.collection("paymentClaims").document(c.id),
            mapOf("status" to "CONFIRMED", "decidedAt" to FieldValue.serverTimestamp())
        )
        b.commit().await()
    }

    fun rejectClaim(c: PaymentClaim) = io("paymentClaims/${c.id}", OperationType.UPDATE) {
        db.collection("paymentClaims").document(c.id)
            .update(mapOf("status" to "REJECTED", "decidedAt" to FieldValue.serverTimestamp())).await()
    }

    fun openClaimProof(c: PaymentClaim) = io("claimProofs/${c.id}", OperationType.GET) {
        val d = db.collection("claimProofs").document(c.id).get().await()
        val b64 = d.getString("data") ?: run { message = "Attachment not found"; return@io }
        val ctx = getApplication<Application>()
        val f = File(File(ctx.cacheDir, "shared").apply { mkdirs() }, c.proofName.replace("/", "_"))
        withContext(Dispatchers.IO) { f.writeBytes(Base64.decode(b64, Base64.DEFAULT)) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, c.proofMime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    // ---------- Messages (teacher <-> parent/student, one chat per child) ----------

    fun openThread(studentId: String) {
        threadReg?.remove()
        thread.value = emptyList()
        threadReg = db.collection("messages").whereEqualTo("studentId", studentId).addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.LIST, "messages")
                return@addSnapshotListener
            }
            if (snap != null) {
                thread.value = snap.documents.mapNotNull { d ->
                    d.toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.copy(id = d.id)
                }.sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
            }
        }
    }

    fun closeThread() {
        threadReg?.remove()
        threadReg = null
        thread.value = emptyList()
    }

    fun sendMessage(studentId: String, text: String) = io("messages", OperationType.CREATE) {
        val u = user ?: return@io
        val t = text.trim()
        if (t.isEmpty()) return@io
        val b = db.batch()
        b.set(
            db.collection("messages").document(),
            mapOf(
                "studentId" to studentId,
                "text" to t,
                "senderRole" to u.role,
                "senderName" to u.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        b.set(
            db.collection("chats").document(studentId),
            mapOf(
                "lastText" to t.take(80),
                "lastAt" to FieldValue.serverTimestamp(),
                "lastSenderRole" to u.role,
                "lastSenderName" to u.name
            ),
            SetOptions.merge()
        )
        b.commit().await()
    }

    fun markRead(studentId: String) = io("chats/$studentId", OperationType.UPDATE) {
        val field = if (user?.role == "TEACHER") "teacherReadAt" else "parentReadAt"
        db.collection("chats").document(studentId)
            .set(mapOf(field to FieldValue.serverTimestamp()), SetOptions.merge()).await()
    }

    // ---------- Entry / exit (today only, no history) ----------

    fun markEntry(sid: String) = io("presence/$sid") {
        db.collection("presence").document(sid)
            .set(mapOf("date" to today(), "entryAt" to FieldValue.serverTimestamp(), "exitAt" to null)).await()
    }

    fun markExit(sid: String) = io("presence/$sid") {
        val cur = currentPresence(presence.value.find { it.id == sid }, students.value.find { it.id == sid }?.batchTime ?: "")
        val ref = db.collection("presence").document(sid)
        if (cur != null) ref.set(mapOf("date" to today(), "exitAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
        else ref.set(mapOf("date" to today(), "entryAt" to null, "exitAt" to FieldValue.serverTimestamp())).await()
    }

    fun resetPresence() = io("presence", OperationType.DELETE) {
        val b = db.batch()
        presence.value.forEach { b.delete(db.collection("presence").document(it.id)) }
        b.commit().await()
    }

    // ---------- Parent edits their own contact details ----------

    fun updateContact(studentId: String, name: String, phone: String) = io("students/$studentId", OperationType.UPDATE) {
        db.collection("students").document(studentId)
            .update(mapOf("guardianName" to name.trim(), "phone" to phone.trim())).await()
        message = "Contact details saved"
    }

    // ---------- Several children on one parent account ----------

    /** If the selected child no longer exists (teacher deleted the student), fall back to one that does. */
    fun ensureValidChild() {
        val u = user ?: return
        if (u.role != "PARENT" || u.allKids) return
        val ids = students.value.map { it.id }
        if (ids.isNotEmpty() && u.studentId !in ids) selectChild(ids.first())
    }

    fun selectChild(sid: String?) {
        val u = user ?: return
        closeThread()
        if (sid == null) {
            if (u.children().size < 2) return
            childPrefs.edit().putString("child_${u.id}", "ALL").apply()
            user = u.copy(studentId = null, allKids = true)
        } else {
            if (sid !in u.children()) return
            childPrefs.edit().putString("child_${u.id}", sid).apply()
            user = u.copy(studentId = sid, allKids = false)
        }
    }

    fun addChild(code: String, cb: (String?) -> Unit) {
        val u = user ?: return
        val c = code.uppercase().filter { it.isLetterOrDigit() }
        if (c.length != 8) { cb("Enter the 8-character code from the teacher"); return }
        viewModelScope.launch {
            try {
                val d = db.collection("codes").document(c).get().await()
                val sid = d.getString("studentId")
                if (!d.exists() || sid == null) { cb("Code not found. Check it with your teacher."); return@launch }
                val kids = u.children()
                if (sid in kids) { cb("This child is already added"); return@launch }
                if (kids.size >= 10) { cb("You can add up to 10 children"); return@launch }
                db.collection("users").document(u.id)
                    .update(mapOf("studentIds" to kids + sid, "lastCode" to c)).await()
                childPrefs.edit().putString("child_${u.id}", sid).apply()
                loadProfile()
                cb(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, "users/${u.id}")
                cb(friendlyFirestoreMessage(e, "Could not add the child. Check the code and your internet."))
            }
        }
    }
}
