package com.example

import android.app.NotificationManager
import android.content.Context
import androidx.core.content.edit
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.viewModelScope
import com.example.auth.ReauthResult
import com.example.auth.reauthenticateWithGoogle
import com.example.auth.reauthenticateWithPassword
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private val TEACHER_ERASABLE_COLLECTIONS = listOf(
    "attendance",
    "payments",
    "homework",
    "homeworkData",
    "paymentClaims",
    "claimProofs",
    "messages",
    "chats",
    "presence",
    "codes",
    "announcements",
    "holidays",
    "progress",
    "settings",
    "students"
)

/**
 * Deletes the signed-in user's Tuition Tracker profile and Firebase Auth account.
 * Re-authenticates with Google or password first so cancelling leaves all cloud data intact.
 */
fun AppVM.deleteAccount(
    uiContext: Context,
    eraseAllTeacherData: Boolean,
    password: String? = null,
    onResult: (error: String?, cancelled: Boolean) -> Unit
) {
    val currentUser = auth.currentUser ?: run {
        onResult(str(R.string.err_sign_in_first), false)
        return
    }
    val uid = currentUser.uid
    val isTeacher = user?.role == "TEACHER"
    val usePassword = usesPasswordAuth()

    viewModelScope.launch {
        try {
            val reauth = if (usePassword) {
                reauthenticateWithPassword(uiContext, password.orEmpty())
            } else {
                reauthenticateWithGoogle(uiContext)
            }
            when (reauth) {
                ReauthResult.Cancelled -> {
                    onResult(null, true)
                    return@launch
                }
                ReauthResult.WrongAccount -> {
                    onResult(str(R.string.account_delete_wrong_account), false)
                    return@launch
                }
                is ReauthResult.Error -> {
                    onResult(reauth.message, false)
                    return@launch
                }
                ReauthResult.Success -> Unit
            }

            // Erase tuition collections first while users/{uid} still grants isTeacher().
            if (isTeacher && eraseAllTeacherData) {
                for (collection in TEACHER_ERASABLE_COLLECTIONS) {
                    val refs = db.collection(collection).get().await().documents.map { it.reference }
                    refs.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it) }
                        batch.commit().await()
                    }
                }
            }

            // Remove user profile doc (if setup was completed and email is verified).
            if (currentUser.isEmailVerified) {
                db.collection("users").document(uid).delete().await()
            }

            // Remove Firebase Auth account.
            currentUser.delete().await()

            // Clear local state, preferences, notifications, and Credential Manager state.
            withContext(NonCancellable) {
                val app = getApplication<android.app.Application>()
                NotificationScheduler.cancel(app)
                NotificationStore.clear(app, uid)
                AttachmentCache.clear(app)
                clearLocalState()
                profileError.value = null
                childPrefs.edit { remove("child_$uid") }
                app.getSystemService(NotificationManager::class.java)
                    ?.cancelAll()
                try {
                    CredentialManager.create(getApplication())
                        .clearCredentialState(ClearCredentialStateRequest())
                } catch (_: Exception) {
                }
                user = null
                signedIn = false
                emailNeedsVerification = false
                currentEmail = ""
                message = str(R.string.account_deleted_msg)
            }
            onResult(null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            onResult(friendlyErr(e, R.string.account_delete_failed), false)
        }
    }
}
