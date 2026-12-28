package com.example

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.OperationType
import com.example.data.friendlyFirestoreMessage
import com.example.data.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal const val MESSAGE_PAGE_SIZE = 30L
internal const val LIST_PAGE_SIZE = 25L
internal const val ATTENDANCE_WINDOW_DAYS = 60
internal const val PAYMENT_WINDOW_DAYS = 90

internal data class RetryPlan(
    val fullAttach: Boolean,
    val sections: Set<String>,
    val retryThread: Boolean
)

internal fun planRetrySections(failedSections: Set<String>, hasThreadError: Boolean): RetryPlan =
    when {
        failedSections.isNotEmpty() -> RetryPlan(fullAttach = false, sections = failedSections, retryThread = hasThreadError)
        hasThreadError -> RetryPlan(fullAttach = false, sections = emptySet(), retryThread = true)
        else -> RetryPlan(fullAttach = true, sections = emptySet(), retryThread = true)
    }

class AppVM(app: Application) : AndroidViewModel(app) {
    internal val auth = Firebase.auth
    internal val db: FirebaseFirestore =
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
    val holidays = MutableStateFlow<List<Holiday>>(emptyList())
    val progress = MutableStateFlow<List<ProgressRecord>>(emptyList())

    val loadedSections = MutableStateFlow<Set<String>>(emptySet())
    val sectionErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val profileError = MutableStateFlow<String?>(null)

    /** Bumped when the Messages tab/menu item is tapped again, to go back to the inbox */
    var chatReset by mutableIntStateOf(0)
    val thread = MutableStateFlow<List<ChatMessage>>(emptyList())
    val threadLoading = MutableStateFlow(false)
    val threadError = MutableStateFlow<String?>(null)
    val hasMoreMessages = MutableStateFlow(false)
    val loadingMoreMessages = MutableStateFlow(false)
    internal var threadReg: ListenerRegistration? = null
    internal var activeThreadId: String? = null
    internal var latestMessages: List<ChatMessage> = emptyList()
    internal var olderMessages: List<ChatMessage> = emptyList()
    internal var oldestMessageDoc: DocumentSnapshot? = null

    // Pagination state for long lists
    val hasMoreAnnouncements = MutableStateFlow(false)
    val loadingMoreAnnouncements = MutableStateFlow(false)
    internal var latestAnnouncements: List<Announcement> = emptyList()
    internal var olderAnnouncements: List<Announcement> = emptyList()
    internal var oldestAnnouncementDoc: DocumentSnapshot? = null

    val hasMoreHomework = MutableStateFlow(false)
    val loadingMoreHomework = MutableStateFlow(false)
    internal var latestHomeworkByKey = mutableMapOf<String, List<Homework>>()
    internal var olderHomeworkByKey = mutableMapOf<String, List<Homework>>()
    internal var homeworkCursors = mutableMapOf<String, DocumentSnapshot?>()
    internal var homeworkHasMoreByKey = mutableMapOf<String, Boolean>()

    val hasMoreClaims = MutableStateFlow(false)
    val loadingMoreClaims = MutableStateFlow(false)
    val busyClaimIds = MutableStateFlow<Set<String>>(emptySet())
    internal var pendingClaimsLive: List<PaymentClaim> = emptyList()
    internal var latestClaimsByKey = mutableMapOf<String, List<PaymentClaim>>()
    internal var olderClaimsByKey = mutableMapOf<String, List<PaymentClaim>>()
    internal var claimCursors = mutableMapOf<String, DocumentSnapshot?>()
    internal var claimHasMoreByKey = mutableMapOf<String, Boolean>()

    // Windowed & cached attendance
    val attendanceWindowCutoff: String get() = _attendanceCutoff
    internal var _attendanceCutoff: String = daysAgoIso(ATTENDANCE_WINDOW_DAYS)
    internal var recentAttendanceByKey = mutableMapOf<String, List<Attendance>>()
    internal val attendanceMonthCache = mutableMapOf<String, List<Attendance>>()
    internal val attendanceSummaryMonthCache = mutableMapOf<String, List<Attendance>>()
    internal val attendanceDateCache = mutableMapOf<String, List<Attendance>>()
    internal var exportOlderAttendanceCache: List<Attendance>? = null
    val loadingAttendanceHistory = MutableStateFlow(false)
    val attendanceHistoryError = MutableStateFlow<String?>(null)
    val loadingSummaryAttendance = MutableStateFlow(false)
    val summaryAttendanceError = MutableStateFlow<String?>(null)
    val loadingExportAttendance = MutableStateFlow(false)
    val exportImport = ExportImportState()
    internal var exportJob: Job? = null

    // Windowed recent live payments + one-shot historical payments (immutable in rules)
    internal var _paymentsCutoff: String = daysAgoIso(PAYMENT_WINDOW_DAYS)
    internal var recentPaymentsByKey = mutableMapOf<String, List<Payment>>()
    internal var historicalPaymentsByKey = mutableMapOf<String, List<Payment>>()
    internal var historicalPaymentsLoadedKeys = mutableSetOf<String>()
    internal var recentPaymentsSettledKeys = mutableSetOf<String>()

    // Shared per-child listener merge buffers (allows incremental addChild without re-attaching all)
    internal val studentParts = mutableMapOf<String, Student>()
    internal val studentSettled = mutableSetOf<String>()
    internal val chatParts = mutableMapOf<String, Chat>()
    internal val chatSettled = mutableSetOf<String>()
    internal val presenceParts = mutableMapOf<String, Presence>()
    internal val presenceSettled = mutableSetOf<String>()
    internal val attendanceSettled = mutableSetOf<String>()
    internal val homeworkSettled = mutableSetOf<String>()
    internal val claimsSettled = mutableSetOf<String>()
    internal val progressByKey = mutableMapOf<String, List<ProgressRecord>>()
    internal val progressSettled = mutableSetOf<String>()
    internal val notifBaselineSections = mutableSetOf<String>()

    var user by mutableStateOf<User?>(null)
        internal set

    /** True when a Firebase account is signed in (profile may still need SetupScreen) */
    var signedIn by mutableStateOf(false)
        internal set
    /** True when the signed-in account's email address is not yet verified */
    var emailNeedsVerification by mutableStateOf(false)
        internal set
    var currentEmail by mutableStateOf("")
        internal set
    var ready by mutableStateOf(false)
        private set

    /** Student name shown in the top bar while the teacher has a chat open */
    var chatTitle by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    internal val regsBySection = mutableMapOf<String, MutableList<ListenerRegistration>>()
    internal val childPrefs
        get() = getApplication<Application>().getSharedPreferences("child", Context.MODE_PRIVATE)

    init {
        viewModelScope.launch {
            if (auth.currentUser != null) loadProfile()
            ready = true
        }
    }

    internal fun localizedContext(): Context = LocaleHelper.wrapContext(getApplication())

    internal fun str(@StringRes id: Int, vararg args: Any): String =
        localizedContext().getString(id, *args)

    internal fun friendlyErr(e: Throwable, @StringRes fallbackRes: Int, vararg args: Any): String {
        val ctx = localizedContext()
        return friendlyFirestoreMessage(e, ctx.getString(fallbackRes, *args), ctx)
    }

    internal fun io(path: String? = null, op: OperationType = OperationType.WRITE, block: suspend () -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, op, path)
                message = friendlyErr(e, R.string.common_something_went_wrong)
            }
        }

    internal fun ioResult(
        path: String? = null,
        op: OperationType = OperationType.WRITE,
        onDone: ((Boolean) -> Unit)? = null,
        block: suspend () -> Boolean
    ) = viewModelScope.launch {
        var ok = false
        try {
            ok = block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, path)
            message = friendlyErr(e, R.string.common_something_went_wrong)
        } finally {
            onDone?.invoke(ok)
        }
    }

    fun isLoading(loaded: Set<String>, errors: Map<String, String>, vararg sections: String): Boolean =
        sections.any { it !in loaded && it !in errors }

    fun errorFor(errors: Map<String, String>, vararg sections: String): String? =
        sections.firstNotNullOfOrNull { errors[it] }

    internal fun markLoaded(section: String) {
        if (section !in loadedSections.value) {
            loadedSections.value = loadedSections.value + section
        }
        if (section in sectionErrors.value) {
            sectionErrors.value = sectionErrors.value - section
        }
    }

    internal fun markError(section: String, err: Throwable) {
        sectionErrors.value = sectionErrors.value + (section to friendlyErr(err, R.string.common_could_not_load_data))
    }

    fun retrySync() {
        val u = user
        if (u != null) {
            val plan = planRetrySections(sectionErrors.value.keys, threadError.value != null && activeThreadId != null)
            if (plan.fullAttach) {
                attach(u)
                activeThreadId?.let { openThread(it) }
            } else {
                if (plan.sections.isNotEmpty()) {
                    sectionErrors.value = sectionErrors.value - plan.sections
                    plan.sections.forEach { section -> retrySection(u, section) }
                }
                if (plan.retryThread) {
                    activeThreadId?.let { openThread(it) }
                }
            }
        } else if (auth.currentUser != null) {
            onSignedInWithGoogle()
        }
    }

    // ---------- Auth ----------

    fun defaultDisplayName(): String = auth.currentUser?.displayName.orEmpty()

    fun onSignedInWithGoogle() {
        viewModelScope.launch {
            ready = false
            profileError.value = null
            loadProfile()
            ready = true
        }
    }

    internal suspend fun loadProfile() {
        val cu = auth.currentUser ?: return
        try {
            signedIn = true
            currentEmail = cu.email.orEmpty()
            profileError.value = null
            if (!cu.isEmailVerified) {
                AttachmentCache.clear(getApplication())
                clearLocalState()
                user = null
                emailNeedsVerification = true
                return
            }
            AttachmentCache.ensureOwner(getApplication(), cu.uid)
            emailNeedsVerification = false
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
                NotificationStore.ensureInitialized(getApplication(), cu.uid)
                NotificationScheduler.schedule(getApplication())
                attach(u)
            } else {
                user = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/${cu.uid}")
            clearLocalState()
            profileError.value = friendlyErr(e, R.string.common_could_not_load_profile_retry)
        }
    }

    fun completeTeacher(name: String, cb: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { cb(str(R.string.err_sign_in_first)); return }
        if (name.isBlank()) { cb(str(R.string.err_enter_name)); return }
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
                cb(friendlyErr(e, R.string.err_create_teacher))
            }
        }
    }

    fun completeParent(name: String, code: String, cb: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { cb(str(R.string.err_sign_in_first)); return }
        val c = code.uppercase().filter { it.isLetterOrDigit() }
        if (name.isBlank() || c.length != 8) {
            cb(str(R.string.err_enter_name_and_code))
            return
        }
        viewModelScope.launch {
            try {
                val d = db.collection("codes").document(c).get().await()
                val sid = d.getString("studentId")
                if (!d.exists() || sid == null) {
                    cb(str(R.string.err_code_not_found))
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
                cb(friendlyErr(e, R.string.err_code_not_found_net))
            }
        }
    }

    internal fun addReg(section: String, reg: ListenerRegistration) {
        regsBySection.getOrPut(section) { mutableListOf() }.add(reg)
    }

    internal fun detachSection(section: String) {
        regsBySection.remove(section)?.forEach { it.remove() }
    }

    private fun detach() {
        regsBySection.values.flatten().forEach { it.remove() }
        regsBySection.clear()
    }

    private fun clearPaginationBuffers() {
        latestAnnouncements = emptyList()
        olderAnnouncements = emptyList()
        oldestAnnouncementDoc = null
        hasMoreAnnouncements.value = false
        loadingMoreAnnouncements.value = false

        latestHomeworkByKey.clear()
        olderHomeworkByKey.clear()
        homeworkCursors.clear()
        homeworkHasMoreByKey.clear()
        homeworkSettled.clear()
        hasMoreHomework.value = false
        loadingMoreHomework.value = false

        pendingClaimsLive = emptyList()
        latestClaimsByKey.clear()
        olderClaimsByKey.clear()
        claimCursors.clear()
        claimHasMoreByKey.clear()
        claimsSettled.clear()
        hasMoreClaims.value = false
        loadingMoreClaims.value = false

        recentAttendanceByKey.clear()
        attendanceMonthCache.clear()
        attendanceSummaryMonthCache.clear()
        attendanceDateCache.clear()
        exportOlderAttendanceCache = null
        attendanceSettled.clear()
        loadingAttendanceHistory.value = false
        attendanceHistoryError.value = null
        loadingSummaryAttendance.value = false
        summaryAttendanceError.value = null

        recentPaymentsByKey.clear()
        historicalPaymentsByKey.clear()
        historicalPaymentsLoadedKeys.clear()
        recentPaymentsSettledKeys.clear()

        studentParts.clear()
        studentSettled.clear()
        chatParts.clear()
        chatSettled.clear()
        presenceParts.clear()
        presenceSettled.clear()
        progressByKey.clear()
        progressSettled.clear()
        notifBaselineSections.clear()
    }

    internal fun clearLocalState() {
        detach()
        clearPaginationBuffers()
        students.value = emptyList()
        attendance.value = emptyList()
        payments.value = emptyList()
        homework.value = emptyList()
        announcements.value = emptyList()
        upi.value = UpiSettings()
        claims.value = emptyList()
        busyClaimIds.value = emptySet()
        chats.value = emptyList()
        presence.value = emptyList()
        holidays.value = emptyList()
        progress.value = emptyList()
        loadedSections.value = emptySet()
        sectionErrors.value = emptyMap()
        exportJob?.cancel()
        exportJob = null
        exportImport.reset()
        closeThread()
    }

    fun logout() {
        val oldUid = auth.currentUser?.uid
        NotificationScheduler.cancel(getApplication())
        if (!oldUid.isNullOrBlank()) NotificationStore.clear(getApplication(), oldUid)
        AttachmentCache.clear(getApplication())
        clearLocalState()
        profileError.value = null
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
                    emailNeedsVerification = false
                    currentEmail = ""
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

    internal fun <T : Any> listen(
        path: String,
        q: Query,
        cls: Class<T>,
        withId: (T, String) -> T,
        out: MutableStateFlow<List<T>>,
        sort: (List<T>) -> List<T>,
        estimateTimestamps: Boolean = false,
        onUpdate: ((List<T>) -> Unit)? = null
    ) {
        addReg(
            path,
            q.addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, path)
                    markError(path, err)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    val behavior = if (estimateTimestamps) {
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    } else {
                        DocumentSnapshot.ServerTimestampBehavior.NONE
                    }
                    val list = sort(snap.documents.mapNotNull { d -> d.toObject(cls, behavior)?.let { withId(it, d.id) } })
                    out.value = list
                    markLoaded(path)
                    onUpdate?.invoke(list)
                }
            }
        )
    }

    private fun attachHolidaysListener() {
        listen("holidays", db.collection("holidays"), Holiday::class.java, { o, id -> o.copy(id = id) }, holidays, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
    }

    private fun attachSettingsListener() {
        addReg(
            "settings",
            db.collection("settings").document("payment").addSnapshotListener { s, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.GET, "settings/payment")
                    markError("settings", err)
                    return@addSnapshotListener
                }
                upi.value = s?.toObject(UpiSettings::class.java) ?: UpiSettings()
                markLoaded("settings")
            }
        )
    }

    private fun attachTeacherCoreSection(section: String) {
        when (section) {
            "students" -> listen("students", db.collection("students"), Student::class.java, { o, id -> o.copy(id = id) }, students, { l -> l.sortedBy { it.name } }, onUpdate = { flushNotifBaselinesIfReady() })
            "chats" -> listen("chats", db.collection("chats"), Chat::class.java, { o, id -> o.copy(id = id) }, chats, { it }, estimateTimestamps = true, onUpdate = { notifyLiveChats(it) })
            "presence" -> listen("presence", db.collection("presence"), Presence::class.java, { o, id -> o.copy(id = id) }, presence, { it }, estimateTimestamps = true)
            "progress" -> listen("progress", db.collection("progress"), ProgressRecord::class.java, { o, id -> o.copy(id = id) }, progress, { l -> l.sortedByDescending { it.date } }, estimateTimestamps = true)
            "attendance" -> attachTeacherAttendanceListener()
            "payments" -> attachTeacherPaymentsListener(onlyMissingHistory = true)
            "homework" -> attachTeacherHomeworkListener()
            "paymentClaims" -> attachTeacherClaimsListeners()
        }
    }

    private fun retrySection(u: User, section: String) {
        detachSection(section)
        when (section) {
            "holidays" -> attachHolidaysListener()
            "settings" -> attachSettingsListener()
            "announcements" -> attachAnnouncementsListener()
            else -> if (u.role == "TEACHER") {
                attachTeacherCoreSection(section)
            } else {
                val kids = u.children()
                if (kids.isNotEmpty()) {
                    retryParentSection(section, kids)
                } else {
                    markLoaded(section)
                }
            }
        }
    }

    private fun attach(u: User) {
        detach()
        clearPaginationBuffers()
        _attendanceCutoff = daysAgoIso(ATTENDANCE_WINDOW_DAYS)
        _paymentsCutoff = daysAgoIso(PAYMENT_WINDOW_DAYS)
        loadedSections.value = emptySet()
        sectionErrors.value = emptyMap()

        if (u.role == "TEACHER") {
            attachTeacherCoreSection("students")
            attachTeacherCoreSection("chats")
            attachTeacherCoreSection("presence")
            attachTeacherCoreSection("progress")
            attachTeacherPaginatedListeners()
        } else {
            val kids = u.children()
            if (kids.isNotEmpty()) {
                kids.forEach { sid -> attachSingleChildListeners(sid, kids) }
            } else {
                listOf("students", "chats", "presence", "attendance", "payments", "homework", "paymentClaims", "progress")
                    .forEach { markLoaded(it) }
            }
        }

        attachHolidaysListener()
        attachSettingsListener()
        attachAnnouncementsListener()
    }
}
