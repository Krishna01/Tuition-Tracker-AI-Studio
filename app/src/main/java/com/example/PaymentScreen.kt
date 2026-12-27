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
import androidx.compose.ui.unit.dp

@Composable
fun PaymentScreen(vm: AppVM, user: User) {
    val upi by vm.upi.collectAsState()
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    val claims by vm.claims.collectAsState()

    if (user.role != "TEACHER") {
        EmptyView(
            icon = Icons.Outlined.CreditCard,
            title = stringResource(R.string.pay_parent_redirect_title),
            subtitle = stringResource(R.string.pay_parent_redirect_sub)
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
    var err by remember { mutableStateOf<String?>(null) }
    val invalidUpiErr = stringResource(R.string.pay_err_upi)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.pay_setup_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(centre, { centre = it }, label = { Text(stringResource(R.string.pay_centre_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.pay_upi_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(id, { id = it }, label = { Text(stringResource(R.string.pay_upi_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.pay_payee_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            onClick = {
                if (!id.contains("@") || name.isBlank()) err = invalidUpiErr
                else { err = null; vm.saveUpi(id.trim(), name.trim(), centre.trim()) }
            }
        ) { Text(stringResource(R.string.common_save)) }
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.pay_online_title), style = MaterialTheme.typography.titleMedium)
        if (upi.upiId.isBlank()) {
            Text(stringResource(R.string.pay_not_set_up), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.pay_paying_to, upi.payeeName, upi.upiId))
            OutlinedTextField(amount, { amount = it; err = null }, label = { Text(stringResource(R.string.fees_amount_inr)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            apps.forEach { (label, pkg) ->
                Button(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    onClick = {
                        val a = amount.toDoubleOrNull()
                        if (a == null || a <= 0) err = errAmount
                        else payUpi(ctx, pkg, upi, a, upiNote)
                    }
                ) { Text(stringResource(R.string.pay_with_app, label)) }
            }
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                onClick = {
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("UPI ID", upi.upiId))
                    Toast.makeText(ctx, ctx.getString(R.string.pay_upi_copied), Toast.LENGTH_SHORT).show()
                }
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pay_copy_upi))
            }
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) proof = it }
    val ctx = LocalContext.current
    val info = remember(proof) { proof?.let { fileInfo(ctx, it) } }
    val errAmount = stringResource(R.string.claim_err_amount)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.claim_form_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.claim_amount_paid)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.claim_note_opt)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (proof == null) R.string.claim_attach_proof else R.string.claim_change_attachment))
            }
            info?.let { FileDetails(it) { proof = null } }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                enabled = info == null || fileProblem(ctx, info) == null,
                onClick = {
                    val a = amount.toDoubleOrNull()
                    if (a == null || a <= 0) err = errAmount
                    else { err = null; vm.submitClaim(s.id, a, note.trim(), proof); proof = null; note = "" }
                }
            ) { Text(stringResource(R.string.claim_submit)) }
        }
    }
    if (claims.isNotEmpty()) {
        Text(stringResource(R.string.claim_your_submissions), style = MaterialTheme.typography.titleSmall)
        claims.forEach { c ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("${students.find { it.id == c.studentId }?.name ?: unknown} • ${inr(c.amount)} • ${prettyDate(c.date)}", style = MaterialTheme.typography.titleSmall)
                if (c.note.isNotBlank()) Text(c.note)
                if (c.proofName.isNotBlank()) {
                    TextButton(
                        onClick = { vm.openClaimProof(c) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text(stringResource(R.string.claim_view_attachment)) }
                }
                val busy = c.id in busyClaimIds
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.confirmClaim(c) },
                        enabled = !busy,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text(stringResource(R.string.claim_confirm_record)) }
                    OutlinedButton(
                        onClick = { vm.rejectClaim(c) },
                        enabled = !busy,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text(stringResource(R.string.claim_reject)) }
                }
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
