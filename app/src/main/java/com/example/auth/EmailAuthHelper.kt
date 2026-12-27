package com.example.auth

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

enum class EmailAuthValidationError {
    INVALID_EMAIL,
    EMPTY_PASSWORD,
    WEAK_PASSWORD,
    PASSWORD_MISMATCH
}

private val EMAIL_REGEX = Regex(
    "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$"
)

fun isValidEmail(email: String): Boolean {
    val trimmed = email.trim()
    return trimmed.isNotEmpty() && !trimmed.contains("..") && EMAIL_REGEX.matches(trimmed)
}

fun validateEmailSignIn(email: String, password: String): EmailAuthValidationError? {
    if (!isValidEmail(email)) return EmailAuthValidationError.INVALID_EMAIL
    if (password.isEmpty()) return EmailAuthValidationError.EMPTY_PASSWORD
    return null
}

fun validateEmailRegister(
    email: String,
    password: String,
    confirmPassword: String
): EmailAuthValidationError? {
    if (!isValidEmail(email)) return EmailAuthValidationError.INVALID_EMAIL
    if (password.length < 6) return EmailAuthValidationError.WEAK_PASSWORD
    if (password != confirmPassword) return EmailAuthValidationError.PASSWORD_MISMATCH
    return null
}

fun usesPasswordProvider(user: FirebaseUser?): Boolean =
    user?.providerData?.any { it.providerId == EmailAuthProvider.PROVIDER_ID } == true

fun mapEmailAuthExceptionMessage(context: Context, e: Exception): String = when (e) {
    is FirebaseAuthWeakPasswordException -> context.getString(R.string.auth_err_weak_password)
    is FirebaseAuthInvalidCredentialsException,
    is FirebaseAuthInvalidUserException -> context.getString(R.string.auth_err_wrong_credentials)
    is FirebaseAuthUserCollisionException -> context.getString(R.string.auth_err_email_in_use)
    is FirebaseTooManyRequestsException -> context.getString(R.string.auth_err_too_many_requests)
    is FirebaseNetworkException -> context.getString(R.string.auth_err_network)
    else -> e.localizedMessage ?: context.getString(R.string.err_auth_failed)
}

/**
 * Re-authenticates a password-based Firebase user before sensitive actions like account deletion.
 */
suspend fun reauthenticateWithPassword(context: Context, password: String): ReauthResult {
    val currentUser = Firebase.auth.currentUser
        ?: return ReauthResult.Error(context.getString(R.string.err_sign_in_first))
    val email = currentUser.email
        ?: return ReauthResult.Error(context.getString(R.string.auth_err_invalid_email))
    if (password.isEmpty()) {
        return ReauthResult.Error(context.getString(R.string.auth_err_empty_password))
    }
    return try {
        val credential = EmailAuthProvider.getCredential(email, password)
        currentUser.reauthenticate(credential).await()
        ReauthResult.Success
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        Log.w("Auth", "Password re-auth invalid credentials: ${e.message}")
        ReauthResult.Error(context.getString(R.string.auth_err_wrong_password))
    } catch (e: FirebaseTooManyRequestsException) {
        Log.w("Auth", "Password re-auth throttled: ${e.message}")
        ReauthResult.Error(context.getString(R.string.auth_err_too_many_requests))
    } catch (e: FirebaseNetworkException) {
        Log.w("Auth", "Password re-auth network error: ${e.message}")
        ReauthResult.Error(context.getString(R.string.auth_err_network))
    } catch (e: Exception) {
        Log.e("Auth", "Password re-auth failed", e)
        ReauthResult.Error(e.localizedMessage ?: context.getString(R.string.err_auth_failed))
    }
}
