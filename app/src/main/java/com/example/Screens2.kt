package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================= FEES =======================

@Composable
fun FeesScreen(vm: AppVM, user: User, go: (String) -> Unit) {
    val teacher = user.role == "TEACHER"
    val upiSettings by vm.upi.collectAsState()
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    var sel by remember { mutableStateOf<String?>(null) }
    val sid = if (teacher) sel else user.studentId
    val student = students.find { it.id == sid }
    val shown = when {
        !teacher -> pays.filter { it.studentId in user.kidIds() }
        sel == null -> pays
        else -> pays.filter { it.studentId == sel }
    }
    var showAdd by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (teacher) item { StudentPicker(students, sel, true) { sel = it } }
        if (!teacher && students.count { it.id in user.children() } > 1) item { ChildPicker(vm, user, students) }
        if (!teacher && user.allKids) {
            items(students.filter { it.id in user.children() }, key = { it.id }) { k ->
                FeeSummary(k, pays, false, onRemind = {}, onPay = {})
            }
            item { Text("Select a child above to pay online.", style = MaterialTheme.typography.labelMedium) }
        }
        if (student != null) item {
            FeeSummary(
                student,
                pays,
                teacher,
                onRemind = { sendReminder(ctx, student, feeStat(student, pays).due) },
                onPay = { go("fees") }
            )
        }
        if (!teacher && student != null) item {
            PaySection(vm, student, feeStat(student, pays).due.coerceAtLeast(0.0), upiSettings)
        }
        if (teacher) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Fee received trend", style = MaterialTheme.typography.titleMedium)
                    TrendChart(shown)
                }
            }
        }
        if (teacher) item {
            Button(onClick = { showAdd = true }, enabled = student != null, modifier = Modifier.fillMaxWidth()) {
                Text(if (student != null) "Record a payment" else "Select a student to record a payment")
            }
        }
        if (shown.isNotEmpty()) item { Text("Payment history", style = MaterialTheme.typography.titleSmall) }
        items(shown, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${inr(p.amount)} • ${p.date}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${students.find { it.id == p.studentId }?.name ?: "?"} • ${p.mode}" +
                                (if (p.note.isNotBlank()) " • ${p.note}" else "")
                        )
                    }
                    TextButton(onClick = {
                        val st = students.find { it.id == p.studentId }
                        if (st != null) Export.receipt(ctx, st, p, feeStat(st, pays), vm.upi.value.centreName)
                    }) { Text("Receipt") }
                    if (teacher) IconButton(onClick = { vm.deletePayment(p) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete payment")
                    }
                }
            }
        }
    }

    if (showAdd && student != null) {
        var amount by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(today()) }
        var mode by remember { mutableStateOf("UPI") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Payment from ${student.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true)
                    DateField("Date", date, { date = it })
                    OutlinedTextField(mode, { mode = it }, label = { Text("Mode (Cash / UPI / Bank)") }, singleLine = true)
                    OutlinedTextField(note, { note = it }, label = { Text("Note (e.g. Oct fee)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val a = amount.toDoubleOrNull()
                    if (a != null && a > 0) {
                        vm.addPayment(Payment(studentId = student.id, date = date, amount = a, mode = mode.trim(), note = note.trim()))
                        showAdd = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// ======================= HOMEWORK =======================

private val FILE_TYPES = arrayOf(
    "image/*",
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain"
)

@Composable
fun HomeworkScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val students by vm.students.collectAsState()
    val hw by vm.homework.collectAsState()
    var sel by remember { mutableStateOf<String?>(null) }
    val sid = if (teacher) sel else user.studentId
    val list = hw.filter { if (teacher) (sel == null || it.studentId == sel) else it.studentId in user.kidIds() }
    val pName = { h: Homework -> if (user.allKids) students.find { it.id == h.studentId }?.name ?: "" else "" }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pending = uri; title = ""; due = "" }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (teacher) item { StudentPicker(students, sel, true) { sel = it } }
        if (!teacher && students.count { it.id in user.children() } > 1) item { ChildPicker(vm, user, students) }
        item {
            Button(onClick = { picker.launch(FILE_TYPES) }, enabled = sid != null, modifier = Modifier.fillMaxWidth()) {
                Text(if (sid != null) "📎 Choose file (image / PDF / Word)" else "Select a student to upload")
            }
        }
        val pu = pending
        if (pu != null && sid != null) item {
            val info = remember(pu) { fileInfo(ctx, pu) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FileDetails(info) { pending = null }
                OutlinedTextField(title, { title = it }, label = { Text("Title (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (teacher) DateField("Due date (optional)", due, { due = it }, allowClear = true)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = fileProblem(info) == null,
                    onClick = { vm.addHomework(pu, title, sid, if (teacher) "Teacher" else "Parent", due); pending = null }
                ) { Text("Upload") }
            }
        }
        if (list.isEmpty()) item { Text("No files yet.") }
        if (teacher) {
            items(list, key = { it.id }) { h ->
                HomeworkCard(h, students.find { it.id == h.studentId }?.name ?: "", true, { vm.openHomework(h) }, { vm.deleteHomework(h) })
            }
        } else {
            val fromTeacher = list.filter { it.uploadedBy == "Teacher" }
            val mine = list.filter { it.uploadedBy != "Teacher" }
            if (fromTeacher.isNotEmpty()) item { Text("From teacher", style = MaterialTheme.typography.titleSmall) }
            items(fromTeacher, key = { it.id }) { h -> HomeworkCard(h, pName(h), false, { vm.openHomework(h) }, { vm.deleteHomework(h) }) }
            if (mine.isNotEmpty()) item { Text("My uploads", style = MaterialTheme.typography.titleSmall) }
            items(mine, key = { it.id }) { h -> HomeworkCard(h, pName(h), true, { vm.openHomework(h) }, { vm.deleteHomework(h) }) }
        }
    }
}

@Composable
private fun HomeworkCard(h: Homework, studentName: String, canDelete: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable { onOpen() }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(fileIcon(h.mime, h.fileName), fontSize = 28.sp, modifier = Modifier.width(44.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(h.title, style = MaterialTheme.typography.titleMedium)
                Text(h.fileName, style = MaterialTheme.typography.labelMedium)
                Text(
                    listOf(prettyDate(h.date), "by ${h.uploadedBy}", studentName).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall
                )
                if (h.dueDate.isNotBlank()) {
                    val late = h.dueDate < today()
                    StatusChip(
                        "Due ${prettyDate(h.dueDate)}",
                        if (late) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        if (late) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (canDelete) IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete file") }
        }
    }
}

// ======================= ANNOUNCEMENTS =======================

@Composable
fun AnnouncementScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val all by vm.announcements.collectAsState()
    val students by vm.students.collectAsState()
    val mine = students.filter { it.id in user.kidIds() }
    val list = if (teacher) all else all.filter { a -> a.audience == "ALL" || mine.any { a.visibleTo(it) } }
    var show by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Text("No announcements.") }
            items(list, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(a.title, style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(prettyDate(a.date), style = MaterialTheme.typography.labelSmall)
                                if (teacher && a.audience != "ALL") {
                                    StatusChip("To: ${audienceLabel(a.audience)}", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                                if (a.validUntil.isNotBlank()) {
                                    if (a.validUntil < today()) StatusChip("Ended", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    else StatusChip("Until ${prettyDate(a.validUntil)}", GoldContainer, MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            Text(a.body)
                        }
                        if (teacher) IconButton(onClick = { vm.deleteAnnouncement(a) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
        if (teacher) FloatingActionButton(onClick = { show = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Default.Add, contentDescription = "New announcement")
        }
    }

    if (show) {
        var t by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        var aud by remember { mutableStateOf("ALL") }
        var menu by remember { mutableStateOf(false) }
        var until by remember { mutableStateOf("") }
        val options = listOf("ALL") +
            students.map { it.grade }.filter { it.isNotBlank() }.distinct().sorted().map { "class:$it" } +
            students.map { it.batchTime }.filter { it.isNotBlank() }.distinct().sorted().map { "batch:$it" }
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("New announcement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(t, { t = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(b, { b = it }, label = { Text("Message") }, minLines = 3)
                    Box {
                        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text("Send to: ${audienceLabel(aud)}") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            options.forEach { o -> DropdownMenuItem(text = { Text(audienceLabel(o)) }, onClick = { aud = o; menu = false }) }
                        }
                    }
                    DateField("Valid until (optional)", until, { until = it }, allowClear = true)
                    Text("After this date it is hidden from the parent dashboard.", style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { if (t.isNotBlank()) { vm.addAnnouncement(t.trim(), b.trim(), aud, until); show = false } }) { Text("Post") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } }
        )
    }
}

// ======================= PAYMENT (UPI) =======================

@Composable
fun PaymentScreen(vm: AppVM, user: User) {
    val upi by vm.upi.collectAsState()
    if (user.role == "TEACHER") {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClaimsInbox(vm)
            HorizontalDivider()
            UpiSetup(vm, upi)
        }
    } else {
        Text("Open Fees & Payments from the menu to pay.", Modifier.padding(16.dp))
    }
}

@Composable
private fun UpiSetup(vm: AppVM, upi: UpiSettings) {
    var id by remember(upi) { mutableStateOf(upi.upiId) }
    var name by remember(upi) { mutableStateOf(upi.payeeName) }
    var centre by remember(upi) { mutableStateOf(upi.centreName) }
    var err by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Payment and receipt details", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(centre, { centre = it }, label = { Text("Tuition centre name (shown on receipts)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Parents pay this UPI ID from their Pay Fees screen (Google Pay, PhonePe, Paytm or any UPI app).")
        OutlinedTextField(id, { id = it }, label = { Text("UPI ID (e.g. name@okaxis)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(name, { name = it }, label = { Text("Payee name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            if (!id.contains("@") || name.isBlank()) err = "Enter a valid UPI ID and payee name"
            else { err = null; vm.saveUpi(id.trim(), name.trim(), centre.trim()) }
        }) { Text("Save") }
        Text(
            "After a parent pays, confirm their claim above (or record it in Fees & Trend) so pending amounts and receipts update.",
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun PaySection(vm: AppVM, s: Student, due: Double, upi: UpiSettings) {
    val ctx = LocalContext.current
    var amount by remember(due) { mutableStateOf(if (due <= 0) "" else if (due % 1.0 == 0.0) due.toLong().toString() else due.toString()) }
    var err by remember { mutableStateOf<String?>(null) }
    val apps: List<Pair<String, String?>> = listOf(
        "Google Pay" to "com.google.android.apps.nbu.paisa.user",
        "PhonePe" to "com.phonepe.app",
        "Paytm" to "net.one97.paytm",
        "Any UPI app" to null
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Pay online", style = MaterialTheme.typography.titleMedium)
        if (upi.upiId.isBlank()) {
            Text("Your teacher has not set up online payment yet.")
        } else {
            Text("Paying to ${upi.payeeName} (${upi.upiId})")
            OutlinedTextField(amount, { amount = it; err = null }, label = { Text("Amount (₹)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            apps.forEach { (label, pkg) ->
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    val a = amount.toDoubleOrNull()
                    if (a == null || a <= 0) err = "Enter the amount to pay"
                    else payUpi(ctx, pkg, upi, a, "${s.name} tuition fee")
                }) { Text("Pay with $label") }
            }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("UPI ID", upi.upiId))
                Toast.makeText(ctx, "UPI ID copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy UPI ID") }
            Text(
                "If your UPI app declines the payment, open it, choose Pay to UPI ID, paste the ID and enter the amount.",
                style = MaterialTheme.typography.labelMedium
            )
        }
        ClaimForm(vm, s, amount)
    }
}

@Composable
private fun ClaimForm(vm: AppVM, s: Student, amount0: String) {
    val allClaims by vm.claims.collectAsState()
    val claims = allClaims.filter { it.studentId == s.id }
    var amount by remember(amount0) { mutableStateOf(amount0) }
    var note by remember { mutableStateOf("") }
    var proof by remember { mutableStateOf<Uri?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) proof = it }
    val ctx = LocalContext.current
    val info = remember(proof) { proof?.let { fileInfo(ctx, it) } }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Already paid? Tell your teacher", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(amount, { amount = it }, label = { Text("Amount paid (₹)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Note / UPI reference (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
                Text(if (proof == null) "📎 Attach screenshot / PDF (optional)" else "📎 Change attachment")
            }
            info?.let { FileDetails(it) { proof = null } }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = info == null || fileProblem(info) == null,
                onClick = {
                    val a = amount.toDoubleOrNull()
                    if (a == null || a <= 0) err = "Enter the amount you paid"
                    else { err = null; vm.submitClaim(s.id, a, note.trim(), proof); proof = null; note = "" }
                }
            ) { Text("Submit to teacher") }
        }
    }
    if (claims.isNotEmpty()) {
        Text("Your submissions", style = MaterialTheme.typography.titleSmall)
        claims.forEach { c ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${inr(c.amount)} • ${c.date}", style = MaterialTheme.typography.titleMedium)
                        if (c.note.isNotBlank()) Text(c.note, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(when (c.status) { "CONFIRMED" -> "✅ Confirmed"; "REJECTED" -> "❌ Rejected"; else -> "⏳ Pending" })
                }
            }
        }
    }
}

@Composable
private fun ClaimsInbox(vm: AppVM) {
    val claims by vm.claims.collectAsState()
    val students by vm.students.collectAsState()
    val pending = claims.filter { it.status == "PENDING" }
    val recent = claims.filter { it.status != "PENDING" }.take(5)

    Text("Parent payment claims (${pending.size} pending)", style = MaterialTheme.typography.titleMedium)
    if (pending.isEmpty()) Text("No pending claims.")
    pending.forEach { c ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("${students.find { it.id == c.studentId }?.name ?: "?"} • ${inr(c.amount)} • ${prettyDate(c.date)}", style = MaterialTheme.typography.titleSmall)
                if (c.note.isNotBlank()) Text(c.note)
                if (c.proofName.isNotBlank()) TextButton(onClick = { vm.openClaimProof(c) }) { Text("View attachment") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.confirmClaim(c) }) { Text("Confirm & record") }
                    OutlinedButton(onClick = { vm.rejectClaim(c) }) { Text("Reject") }
                }
            }
        }
    }
    if (recent.isNotEmpty()) {
        Text("Recent decisions", style = MaterialTheme.typography.titleSmall)
        recent.forEach { c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${students.find { it.id == c.studentId }?.name ?: "?"} • ${inr(c.amount)} • ${prettyDate(c.date)}",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (c.status == "CONFIRMED") StatusChip("Confirmed", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                else StatusChip("Rejected", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun FeeSummary(student: Student, pays: List<Payment>, teacher: Boolean, onRemind: () -> Unit, onPay: () -> Unit) {
    val f = feeStat(student, pays)
    val due = f.due.coerceAtLeast(0.0)
    val progress = if (f.expected <= 0) 1f else (f.paid / f.expected).toFloat().coerceIn(0f, 1f)
    val months = remember(student, pays) { runCatching { feeMonths(student, f.paid) }.getOrDefault(emptyList()) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(student.name, style = MaterialTheme.typography.titleMedium)
            Text(
                if (due > 0) "${inr(due)} pending" else "All fees paid",
                style = MaterialTheme.typography.headlineSmall,
                color = if (due > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
            Text("Paid ${inr(f.paid)} of ${inr(f.expected)} • ${inr(student.monthlyFee)} per month", style = MaterialTheme.typography.bodyMedium)
            if (months.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    months.takeLast(8).forEach { (label, state) ->
                        when (state) {
                            "PAID" -> StatusChip("$label ✓", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                            "PART" -> StatusChip("$label part", GoldContainer, MaterialTheme.colorScheme.onSurface)
                            else -> StatusChip("$label due", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
            if (due > 0) {
                if (teacher && student.phone.isNotBlank()) OutlinedButton(onClick = onRemind) { Text("Send SMS reminder") }
            }
        }
    }
}
