package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.example.ui.AppAmountField
import com.example.ui.AppCard
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import com.example.ui.AppTextField

@Composable
fun PaymentScreen(vm: AppVM, user: User) {
    val upi by vm.upi.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val claims by vm.claims.collectAsState()

    if (!user.isOwner()) {
        val supporting = user.isSupportingTeacher()
        EmptyView(
            icon = Icons.Outlined.CreditCard,
            title = stringResource(if (supporting) R.string.team_owner_only_title else R.string.pay_parent_redirect_title),
            subtitle = stringResource(if (supporting) R.string.team_owner_only_sub else R.string.pay_parent_redirect_sub)
        )
        return
    }

    val loading = vm.isLoading(loaded, errors, "settings", "paymentClaims", "students")
    val err = vm.errorFor(errors, "settings", "paymentClaims", "students")

    if (loading && claims.isEmpty() && upi.upiId.isBlank()) {
        LoadingView(stringResource(R.string.pay_loading))
        return
    }
    if (err != null && claims.isEmpty() && upi.upiId.isBlank()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
        ClaimsInbox(vm)
        HorizontalDivider()
        UpiSetup(vm, upi)
    }
}

@Composable
private fun UpiSetup(vm: AppVM, upi: UpiSettings) {
    var id by remember(upi) { mutableStateOf(upi.upiId) }
    var name by remember(upi) { mutableStateOf(upi.payeeName) }
    var centre by remember(upi) { mutableStateOf(upi.centreName) }
    var upiError by remember { mutableStateOf<String?>(null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val errUpiId = stringResource(R.string.pay_err_upi_id)
    val errPayeeName = stringResource(R.string.pay_err_payee_name)

    AppCard {
        Text(stringResource(R.string.pay_setup_title), style = MaterialTheme.typography.titleMedium)
        AppTextField(
            value = centre,
            onValueChange = { centre = it },
            label = stringResource(R.string.pay_centre_name),
            enabled = !saving,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
        )
        Text(
            stringResource(R.string.pay_upi_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppTextField(
            value = id,
            onValueChange = { id = it; upiError = null },
            label = stringResource(R.string.pay_upi_id),
            error = upiError,
            enabled = !saving,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            )
        )
        AppTextField(
            value = name,
            onValueChange = { name = it; nameError = null },
            label = stringResource(R.string.pay_payee_name),
            error = nameError,
            enabled = !saving,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )
        AppPrimaryButton(
            text = if (saving) stringResource(R.string.setup_please_wait) else stringResource(R.string.common_save),
            loading = saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val cleanId = id.trim()
                val cleanName = name.trim()
                var valid = true
                if (!cleanId.contains("@")) {
                    upiError = errUpiId
                    valid = false
                }
                if (cleanName.isBlank()) {
                    nameError = errPayeeName
                    valid = false
                }
                if (valid) {
                    saving = true
                    vm.saveUpi(cleanId, cleanName, centre.trim()) { saving = false }
                }
            }
        )
        Text(
            stringResource(R.string.pay_teacher_after_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun PaySection(vm: AppVM, s: Student, due: Double, upi: UpiSettings) {
    val ctx = LocalContext.current
    var amount by remember(due) { mutableStateOf(if (due <= 0) "" else if (due % 1.0 == 0.0) due.toLong().toString() else due.toString()) }
    var err by remember { mutableStateOf<String?>(null) }
    val errAmount = stringResource(R.string.pay_err_amount)
    val upiNote = stringResource(R.string.fees_upi_note_suffix, s.name)
    val anyUpiLabel = stringResource(R.string.pay_any_upi_app)
    val apps: List<Pair<String, String?>> = listOf(
        "Google Pay" to "com.google.android.apps.nbu.paisa.user",
        "PhonePe" to "com.phonepe.app",
        "Paytm" to "net.one97.paytm",
        anyUpiLabel to null
    )

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        Text(stringResource(R.string.pay_online_title), style = MaterialTheme.typography.titleMedium)
        if (upi.upiId.isBlank()) {
            Text(stringResource(R.string.pay_not_set_up), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.pay_paying_to, upi.payeeName, upi.upiId), style = MaterialTheme.typography.bodyMedium)
            AppAmountField(
                value = amount,
                onValueChange = { amount = it; err = null },
                label = stringResource(R.string.fees_amount_inr),
                error = err,
                imeAction = ImeAction.Done
            )
            apps.forEach { (label, pkg) ->
                AppPrimaryButton(
                    text = stringResource(R.string.pay_with_app, label),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val a = amount.toDoubleOrNull()
                        if (a == null || a <= 0) err = errAmount
                        else payUpi(ctx, pkg, upi, a, upiNote)
                    }
                )
            }
            AppSecondaryButton(
                text = stringResource(R.string.pay_copy_upi),
                icon = Icons.Outlined.ContentCopy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("UPI ID", upi.upiId))
                    Toast.makeText(ctx, ctx.getString(R.string.pay_upi_copied), Toast.LENGTH_SHORT).show()
                }
            )
            Text(
                stringResource(R.string.pay_upi_fallback_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ClaimForm(vm, s, amount)
    }
}

@Composable
private fun ClaimForm(vm: AppVM, s: Student, amount0: String) {
    val allClaims by vm.claims.collectAsState()
    val hasMore by vm.hasMoreClaims.collectAsState()
    val loadingMore by vm.loadingMoreClaims.collectAsState()
    val claims = allClaims.filter { it.studentId == s.id }
    var amount by remember(amount0) { mutableStateOf(amount0) }
    var note by remember { mutableStateOf("") }
    var proof by remember { mutableStateOf<Uri?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) proof = it }
    val ctx = LocalContext.current
    val info = remember(proof) { proof?.let { fileInfo(ctx, it) } }
    val errAmount = stringResource(R.string.claim_err_amount)

    AppCard {
        Text(stringResource(R.string.claim_form_title), style = MaterialTheme.typography.titleMedium)
        AppAmountField(
            value = amount,
            onValueChange = { amount = it; err = null },
            label = stringResource(R.string.claim_amount_paid),
            error = err,
            enabled = !saving,
            imeAction = ImeAction.Next
        )
        AppTextField(
            value = note,
            onValueChange = { note = it },
            label = stringResource(R.string.claim_note_opt),
            enabled = !saving,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )
        AppSecondaryButton(
            text = stringResource(if (proof == null) R.string.claim_attach_proof else R.string.claim_change_attachment),
            icon = Icons.Outlined.AttachFile,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }
        )
        info?.let { FileDetails(it) { if (!saving) proof = null } }
        AppPrimaryButton(
            text = if (saving) stringResource(R.string.setup_please_wait) else stringResource(R.string.claim_submit),
            loading = saving,
            enabled = (info == null || fileProblem(ctx, info) == null) && !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val a = amount.toDoubleOrNull()
                if (a == null || a <= 0) {
                    err = errAmount
                } else {
                    err = null
                    saving = true
                    vm.submitClaim(s.id, a, note.trim(), proof) { ok ->
                        saving = false
                        if (ok) {
                            proof = null
                            note = ""
                        }
                    }
                }
            }
        )
    }
    if (claims.isNotEmpty()) {
        Text(stringResource(R.string.claim_your_submissions), style = MaterialTheme.typography.titleSmall)
        claims.forEach { c ->
            AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${inr(c.amount)} • ${c.date}", style = MaterialTheme.typography.titleMedium)
                        if (c.note.isNotBlank()) Text(c.note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when (c.status) {
                        "CONFIRMED" -> StatusChip(stringResource(R.string.claim_status_confirmed), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Outlined.CheckCircle)
                        "REJECTED" -> StatusChip(stringResource(R.string.claim_status_rejected), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Outlined.Cancel)
                        else -> StatusChip(stringResource(R.string.claim_status_pending), GoldContainer, OnGoldContainer, Icons.Outlined.Schedule)
                    }
                }
            }
        }
        if (hasMore) {
            LoadMoreButton(
                label = stringResource(R.string.claim_load_older_submissions),
                loading = loadingMore,
                onClick = { vm.loadMoreClaims() }
            )
        }
    }
}

@Composable
private fun ClaimsInbox(vm: AppVM) {
    val claims by vm.claims.collectAsState()
    val hasMore by vm.hasMoreClaims.collectAsState()
    val loadingMore by vm.loadingMoreClaims.collectAsState()
    val busyClaimIds by vm.busyClaimIds.collectAsState()
    val students by vm.students.collectAsState()
    val pending = claims.filter { it.status == "PENDING" }
    val recent = claims.filter { it.status != "PENDING" }
    val unknown = stringResource(R.string.common_unknown_student)

    Text(stringResource(R.string.claim_inbox_title, pending.size), style = MaterialTheme.typography.titleMedium)
    if (pending.isEmpty()) {
        EmptyView(
            icon = Icons.Outlined.CreditCard,
            title = stringResource(R.string.claim_empty_title),
            subtitle = stringResource(R.string.claim_empty_sub)
        )
    }
    pending.forEach { c ->
        AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
            Text("${students.find { it.id == c.studentId }?.name ?: unknown} • ${inr(c.amount)} • ${prettyDate(c.date)}", style = MaterialTheme.typography.titleSmall)
            if (c.note.isNotBlank()) Text(c.note, style = MaterialTheme.typography.bodyMedium)
            if (c.proofName.isNotBlank()) {
                AppTextButton(
                    text = stringResource(R.string.claim_view_attachment),
                    onClick = { vm.openClaimProof(c) }
                )
            }
            val busy = c.id in busyClaimIds
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                AppPrimaryButton(
                    text = stringResource(R.string.claim_confirm_record),
                    loading = busy,
                    enabled = !busy,
                    onClick = { vm.confirmClaim(c) }
                )
                AppSecondaryButton(
                    text = stringResource(R.string.claim_reject),
                    enabled = !busy,
                    onClick = { vm.rejectClaim(c) }
                )
            }
        }
    }
    if (recent.isNotEmpty()) {
        Text(stringResource(R.string.claim_recent_decisions), style = MaterialTheme.typography.titleSmall)
        recent.forEach { c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${students.find { it.id == c.studentId }?.name ?: unknown} • ${inr(c.amount)} • ${prettyDate(c.date)}",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (c.status == "CONFIRMED") StatusChip(stringResource(R.string.claim_status_confirmed), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Outlined.CheckCircle)
                else StatusChip(stringResource(R.string.claim_status_rejected), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Outlined.Cancel)
            }
        }
    }
    if (hasMore) {
        LoadMoreButton(
            label = stringResource(R.string.claim_load_older_decisions),
            loading = loadingMore,
            onClick = { vm.loadMoreClaims() }
        )
    }
}
