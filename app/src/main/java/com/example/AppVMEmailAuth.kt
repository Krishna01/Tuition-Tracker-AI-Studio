package com.example

import androidx.lifecycle.viewModelScope
import com.example.auth.EmailAuthValidationError
import com.example.auth.isValidEmail
import com.example.auth.mapEmailAuthExceptionMessage
import com.example.auth.usesPasswordProvider
import com.example.auth.validateEmailRegister
import com.example.auth.validateEmailSignIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

fun AppVM.usesPasswordAuth(): Boolean = usesPasswordProvider(auth.currentUser)

fun AppVM.emailAuthErrorText(err: EmailAuthValidationError): String = when (err) {
    EmailAuthValidationError.INVALID_EMAIL -> str(R.string.auth_err_invalid_email)
    EmailAuthValidationError.EMPTY_PASSWORD -> str(R.string.auth_err_empty_password)
    EmailAuthValidationError.WEAK_PASSWORD -> str(R.string.auth_err_weak_password)
    EmailAuthValidationError.PASSWORD_MISMATCH -> str(R.string.auth_err_password_mismatch)
}

fun AppVM.signInWithEmail(
    email: String,
    password: String,
    onResult: (error: String?) -> Unit
) {
    validateEmailSignIn(email, password)?.let {
        onResult(emailAuthErrorText(it))
        return
    }
    val trimmedEmail = email.trim()
    viewModelScope.launch {
        try {
            auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            val cu = auth.currentUser
            if (cu != null && !cu.isEmailVerified) {
                // Reload in case the user verified their link before signing in again.
                try {
                    cu.reload().await()
                    if (cu.isEmailVerified) {
                        cu.getIdToken(true).await()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            profileError.value = null
            loadProfile()
            onResult(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onResult(mapEmailAuthExceptionMessage(localizedContext(), e))
        }
    }
}

fun AppVM.registerWithEmail(
    email: String,
    password: String,
    confirmPassword: String,
    onResult: (error: String?) -> Unit
) {
    validateEmailRegister(email, password, confirmPassword)?.let {
        onResult(emailAuthErrorText(it))
        return
    }
    val trimmedEmail = email.trim()
    viewModelScope.launch {
        try {
            val result = auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            val newUser = result.user
            var sendWarn: String? = null
            if (newUser != null) {
                try {
                    newUser.sendEmailVerification().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sendWarn = mapEmailAuthExceptionMessage(localizedContext(), e)
                }
            }
            clearLocalState()
            profileError.value = null
            user = null
            signedIn = true
            currentEmail = trimmedEmail
            emailNeedsVerification = true
            if (sendWarn != null) {
                message = sendWarn
            }
            onResult(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onResult(mapEmailAuthExceptionMessage(localizedContext(), e))
        }
    }
}

fun AppVM.resendVerificationEmail(onResult: (ok: Boolean, message: String) -> Unit) {
    val cu = auth.currentUser ?: run {
        onResult(false, str(R.string.err_sign_in_first))
        return
    }
    viewModelScope.launch {
        try {
            cu.sendEmailVerification().await()
            onResult(true, str(R.string.auth_verify_resent))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onResult(false, mapEmailAuthExceptionMessage(localizedContext(), e))
        }
    }
}

fun AppVM.refreshEmailVerification(onResult: (verified: Boolean, message: String?) -> Unit) {
    val cu = auth.currentUser ?: run {
        onResult(false, str(R.string.err_sign_in_first))
        return
    }
    viewModelScope.launch {
        try {
            cu.reload().await()
            if (cu.isEmailVerified) {
                // Force-refresh ID token so Firestore rules see email_verified == true immediately.
                cu.getIdToken(true).await()
                emailNeedsVerification = false
                profileError.value = null
                loadProfile()
                onResult(true, null)
            } else {
                onResult(false, str(R.string.auth_verify_not_yet))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onResult(false, mapEmailAuthExceptionMessage(localizedContext(), e))
        }
    }
}

fun AppVM.sendPasswordReset(
    email: String,
    onResult: (ok: Boolean, message: String) -> Unit
) {
    if (!isValidEmail(email)) {
        onResult(false, str(R.string.auth_err_invalid_email))
        return
    }
    val trimmedEmail = email.trim()
    viewModelScope.launch {
        try {
            auth.sendPasswordResetEmail(trimmedEmail).await()
            onResult(true, str(R.string.auth_reset_sent))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onResult(false, mapEmailAuthExceptionMessage(localizedContext(), e))
        }
    }
}
