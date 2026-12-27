package com.example

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Dashboard(vm: AppVM, user: User, go: (String) -> Unit) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    val presence by vm.presence.collectAsState()
    val chats by vm.chats.collectAsState()
    val claims by vm.claims.collectAsState()
    val anns by vm.announcements.collectAsState()
    val hw by vm.homework.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Hello, ${user.name} 👋", style = MaterialTheme.typography.headlineSmall)
        if (user.role == "TEACHER") {
            TeacherHome(students, pays, att, presence, claims, go)
        } else {
            ChildPicker(vm, user, students, showAddWhenSingle = true)
            ParentHome(vm, user, students, pays, att, presence, chats, anns, hw, go)
        }
    }
}

@Composable
private fun ShortcutTile(emoji: String, title: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.aspectRatio(1f).clickable(onClick = onClick)) {
        Column(
            Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(emoji, fontSize = 28.sp)
            Spacer(Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
            Text(
                detail,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TeacherHome(
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    claims: List<PaymentClaim>,
    go: (String) -> Unit
) {
    val active = students.filter { isActive(it) }
    val day = today()
    val present = active.count { s -> att.any { it.studentId == s.id && it.date == day && it.present } }
    val marked = active.count { s -> att.any { it.studentId == s.id && it.date == day } }
    val inClass = active.count { s ->
        currentPresence(presence.find { it.id == s.id }, s.batchTime)?.let { it.entryAt != null && it.exitAt == null } == true
    }
    val pendingClaims = claims.count { it.status == "PENDING" }
    val stats = students.map { feeStat(it, pays) }

    if (pendingClaims > 0) {
        Card(
            Modifier.fillMaxWidth().clickable { go("payment") },
            colors = CardDefaults.cardColors(containerColor = GoldContainer)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("💳 $pendingClaims pending payment claim${if (pendingClaims > 1) "s" else ""} to review", style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutTile("📅", "Attendance", if (marked == 0) "Not marked yet" else "$present of ${active.size} present", Modifier.weight(1f)) { go("attendance") }
        ShortcutTile("🏫", "Entry / Exit", "$inClass in class now", Modifier.weight(1f)) { go("presence") }
        ShortcutTile("👩‍🎓", "Students", "${active.size} active", Modifier.weight(1f)) { go("students") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Fees received", inr(pays.sumOf { it.amount }), Modifier.weight(1f))
        StatCard("Fees pending", inr(stats.sumOf { it.due }.coerceAtLeast(0.0)), Modifier.weight(1f))
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Fee received trend", style = MaterialTheme.typography.titleMedium)
            TrendChart(pays)
        }
    }

    val birthdays = birthdaysToday(students)
    val upcoming = upcomingBirthdays(students).take(3)
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (birthdays.isNotEmpty()) GoldContainer else MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🎂 Birthdays", style = MaterialTheme.typography.titleMedium)
            if (birthdays.isEmpty()) Text("No birthdays today")
            birthdays.forEach { (s, age) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(s.name, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                        Text("Turns $age today", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (upcoming.isNotEmpty()) {
                HorizontalDivider()
                Text("Coming up (next 7 days)", style = MaterialTheme.typography.labelMedium)
                upcoming.forEach { (s, dateIso, age) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(s.name, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall)
                            Text("Turns $age", style = MaterialTheme.typography.labelMedium)
                        }
                        Text(prettyDayMonth(dateIso), style = MaterialTheme.typography.titleSmall)
                    }
                }
            } else {
                Text("No upcoming birthdays in the next 7 days", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ParentHome(
    vm: AppVM,
    user: User,
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    chats: List<Chat>,
    anns: List<Announcement>,
    hw: List<Homework>,
    go: (String) -> Unit
) {
    if (user.allKids) {
        AllKidsHome(vm, user, students, pays, att, presence, chats, anns, hw, go)
        return
    }
    val s = students.find { it.id == user.studentId }
    if (s == null) {
        Text("No student linked to this account.")
        return
    }
    val due = feeStat(s, pays).due.coerceAtLeast(0.0)
    val mine = att.filter { it.studentId == s.id }
    val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
    val pr = currentPresence(presence.find { it.id == s.id }, s.batchTime)
    val status = when {
        pr?.exitAt != null -> "Left at ${clockText(pr.exitAt)}"
        pr?.entryAt != null -> "In class since ${clockText(pr.entryAt)}"
        else -> "Not arrived yet"
    }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (due > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fees", style = MaterialTheme.typography.labelMedium)
                Text(if (due > 0) "${inr(due)} pending" else "All fees paid", style = MaterialTheme.typography.titleLarge)
            }
            if (due > 0) Button(onClick = { go("fees") }) { Text("Pay now") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutTile("📅", "Attendance", if (mine.isEmpty()) "No records yet" else "$pct • ${mine.count { !it.present }} absent", Modifier.weight(1f)) { go("attendance") }
        ShortcutTile("🏫", "Entry / Exit", status, Modifier.weight(1f)) { go("presence") }
        ShortcutTile("👤", "Profile", s.name, Modifier.weight(1f)) { go("profile") }
    }
    val chat = chats.find { it.id == s.id }
    if (chat != null && chat.unreadFor("PARENT")) {
        Card(Modifier.fillMaxWidth().clickable { go("chat") }) {
            Column(Modifier.padding(12.dp)) {
                Text("💬 New message from teacher", style = MaterialTheme.typography.titleSmall)
                Text(chat.lastText, maxLines = 2)
            }
        }
    }
    NewsCards(listOf(s), anns, hw, go)
}

@Composable
private fun NewsCards(kids: List<Student>, anns: List<Announcement>, hw: List<Homework>, go: (String) -> Unit) {
    val ids = kids.map { it.id }
    val sevenAgo = remember { daysAgoIso(7) }
    val fourteenAgo = remember { daysAgoIso(14) }
    anns.firstOrNull { a ->
        (a.audience == "ALL" || kids.any { a.visibleTo(it) }) &&
            (if (a.validUntil.isNotBlank()) a.validUntil >= today() else a.date >= sevenAgo)
    }?.let { a ->
        Card(Modifier.fillMaxWidth().clickable { go("announcements") }) {
            Column(Modifier.padding(12.dp)) {
                Text("📢 ${a.title}", style = MaterialTheme.typography.titleSmall)
                Text(prettyDate(a.date), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    hw.firstOrNull {
        it.studentId in ids && it.uploadedBy == "Teacher" &&
            (it.dueDate >= today() || it.date >= fourteenAgo)
    }?.let { h ->
        Card(Modifier.fillMaxWidth().clickable { go("homework") }) {
            Column(Modifier.padding(12.dp)) {
                Text("${fileIcon(h.mime, h.fileName)} Latest homework: ${h.title}", style = MaterialTheme.typography.titleSmall)
                if (h.dueDate.isNotBlank()) Text("Due ${prettyDate(h.dueDate)}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Summary of every child on one screen (parent chose "All children"). */
@Composable
private fun AllKidsHome(
    vm: AppVM,
    user: User,
    students: List<Student>,
    pays: List<Payment>,
    att: List<Attendance>,
    presence: List<Presence>,
    chats: List<Chat>,
    anns: List<Announcement>,
    hw: List<Homework>,
    go: (String) -> Unit
) {
    val kids = students.filter { it.id in user.children() }
    val due = kids.sumOf { feeStat(it, pays).due.coerceAtLeast(0.0) }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (due > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fees (all children)", style = MaterialTheme.typography.labelMedium)
                Text(if (due > 0) "${inr(due)} pending" else "All fees paid", style = MaterialTheme.typography.titleLarge)
            }
            if (due > 0) Button(onClick = { go("fees") }) { Text("Pay now") }
        }
    }
    kids.forEach { k ->
        val d = feeStat(k, pays).due.coerceAtLeast(0.0)
        val mine = att.filter { it.studentId == k.id }
        val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
        val pr = currentPresence(presence.find { it.id == k.id }, k.batchTime)
        val status = when {
            pr?.exitAt != null -> "Left at ${clockText(pr.exitAt)}"
            pr?.entryAt != null -> "In class since ${clockText(pr.entryAt)}"
            else -> "Not arrived yet"
        }
        Card(Modifier.fillMaxWidth().clickable { vm.selectChild(k.id) }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(k.name, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(k.name, style = MaterialTheme.typography.titleMedium)
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                    Text("Attendance $pct", style = MaterialTheme.typography.labelMedium)
                }
                if (d > 0) StatusChip("Due ${inr(d)}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                else StatusChip("Paid", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
    chats.firstOrNull { it.unreadFor("PARENT") }?.let { c ->
        Card(Modifier.fillMaxWidth().clickable { go("chat") }) {
            Column(Modifier.padding(12.dp)) {
                Text("💬 New message from teacher", style = MaterialTheme.typography.titleSmall)
                Text("${kids.find { it.id == c.id }?.name ?: ""}: ${c.lastText}", maxLines = 2)
            }
        }
    }
    NewsCards(kids, anns, hw, go)
}

@Composable
fun StudentList(vm: AppVM, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    val withFee = students.map { it to feeStat(it, pays) }
    val dueCount = withFee.count { (s, f) -> isActive(s) && f.due > 0 }
    val activeCount = students.count { isActive(it) }
    val list = withFee.filter { (s, f) ->
        s.name.contains(q, ignoreCase = true) && when (filter) {
            "DUE" -> isActive(s) && f.due > 0
            "ACTIVE" -> isActive(it = s)
            "ENDED" -> !isActive(s)
            else -> true
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            OutlinedTextField(q, { q = it }, label = { Text("Search students") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == "ALL", { filter = "ALL" }, label = { Text("All (${students.size})") })
                FilterChip(filter == "DUE", { filter = "DUE" }, label = { Text("Due ($dueCount)") })
                FilterChip(filter == "ACTIVE", { filter = "ACTIVE" }, label = { Text("Active ($activeCount)") })
                FilterChip(filter == "ENDED", { filter = "ENDED" }, label = { Text("Ended (${students.size - activeCount})") })
            }
            if (students.isEmpty()) Text("No students yet. Tap + to add one.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.first.id }) { (s, f) ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(s.id) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name, 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                val sub = listOfNotNull(
                                    s.grade.takeIf { it.isNotBlank() }?.let { "Class $it" },
                                    s.subjects.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
                                if (batchLabel(s.batchTime).isNotBlank()) Text("🕓 ${batchLabel(s.batchTime)}", style = MaterialTheme.typography.labelMedium)
                            }
                            when {
                                !isActive(s) -> StatusChip("Ended", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                f.due > 0 -> StatusChip("Due ${inr(f.due)}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                else -> StatusChip("Paid", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_student_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add student")
        }
    }
}

private fun isActive(it: Student): Boolean = isActive(s = it)

@Composable
private fun FormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
fun StudentForm(vm: AppVM, id: String?, done: () -> Unit) {
    val students by vm.students.collectAsState()
    val ex = students.find { it.id == id }
    var name by remember(id) { mutableStateOf(ex?.name ?: "") }
    var dob by remember(id) { mutableStateOf(ex?.dob ?: "") }
    var join by remember(id) { mutableStateOf(ex?.joinDate ?: today()) }
    var end by remember(id) { mutableStateOf(ex?.endDate ?: "") }
    var fee by remember(id) { mutableStateOf(ex?.monthlyFee?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var guardian by remember(id) { mutableStateOf(ex?.guardianName ?: "") }
    var phone by remember(id) { mutableStateOf(ex?.phone ?: "") }
    var grade by remember(id) { mutableStateOf(ex?.grade ?: "") }
    var subjects by remember(id) { mutableStateOf(ex?.subjects ?: "") }
    var batch by remember(id) { mutableStateOf(ex?.batchTime ?: "") }
    var notes by remember(id) { mutableStateOf(ex?.notes ?: "") }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val fw = Modifier.fillMaxWidth()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FormSection("Basic details") {
            OutlinedTextField(name, { name = it }, label = { Text("Student name") }, modifier = fw, singleLine = true)
            OutlinedTextField(grade, { grade = it }, label = { Text("Class / grade") }, modifier = fw, singleLine = true)
            OutlinedTextField(subjects, { subjects = it }, label = { Text("Subjects") }, modifier = fw, singleLine = true)
            DateField("Date of birth (optional)", dob, { dob = it }, allowClear = true)
        }
        FormSection("Batch and dates") {
            TimeField("Batch start time (optional)", batch, { batch = it })
            Text("Entry / Exit status clears 1 hour before this time. If empty, it clears at midnight.", style = MaterialTheme.typography.labelMedium)
            DateField("Joining date", join, { join = it })
            DateField("Ending date", end, { end = it }, allowClear = true)
        }
        FormSection("Fees") {
            OutlinedTextField(
                fee, { fee = it }, label = { Text("Fee per month (₹)") }, modifier = fw, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        FormSection("Parent / guardian") {
            OutlinedTextField(guardian, { guardian = it }, label = { Text("Parent / guardian name") }, modifier = fw, singleLine = true)
            OutlinedTextField(
                phone, { phone = it }, label = { Text("Phone") }, modifier = fw, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
        }
        FormSection("Notes") {
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = fw, minLines = 2)
        }
        if (ex != null) {
            val ctx = LocalContext.current
            FormSection("Parent code") {
                if (ex.parentCode.isBlank()) {
                    Text("No code yet.")
                    OutlinedButton(onClick = { vm.newParentCode(ex) }) { Text("Generate parent code") }
                } else {
                    Text(codeLabel(ex.parentCode), style = MaterialTheme.typography.headlineSmall)
                    Text("Give this code to the parent. They choose Student / Parent after signing in and enter it.", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                                Intent.EXTRA_TEXT,
                                "Tuition Tracker: sign in with Google, choose Student / Parent and enter this code for ${ex.name}: ${codeLabel(ex.parentCode)}"
                            )
                            ctx.startActivity(Intent.createChooser(i, "Share code"))
                        }) { Text("Share code") }
                        OutlinedButton(onClick = { vm.newParentCode(ex) }) { Text("New code") }
                    }
                }
            }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            modifier = fw.testTag("save_student_button"),
            onClick = {
                val f = fee.toDoubleOrNull()
                when {
                    name.isBlank() -> err = "Enter the student's name"
                    f == null -> err = "Enter a valid monthly fee"
                    end.isNotBlank() && end < join -> err = "Ending date is before joining date"
                    else -> {
                        vm.saveStudent(
                            Student(
                                id = ex?.id ?: "",
                                name = name.trim(),
                                dob = dob,
                                joinDate = join,
                                endDate = end.ifBlank { null },
                                monthlyFee = f,
                                guardianName = guardian.trim(),
                                phone = phone.trim(),
                                grade = grade.trim(),
                                subjects = subjects.trim(),
                                notes = notes.trim(),
                                parentCode = ex?.parentCode ?: "",
                                batchTime = batch
                            )
                        )
                        done()
                    }
                }
            }
        ) { Text("Save") }
        if (ex != null) OutlinedButton(modifier = fw, onClick = { confirmDelete = true }) { Text("Delete student") }
    }
    if (confirmDelete && ex != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${ex.name}?") },
            text = { Text("This permanently removes the student's attendance, fee records and homework files.") },
            confirmButton = { TextButton(onClick = { vm.deleteStudent(ex); confirmDelete = false; done() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun Profile(vm: AppVM, user: User) {
    val students by vm.students.collectAsState()
    val pays by vm.payments.collectAsState()
    val att by vm.attendance.collectAsState()
    var showEdit by remember { mutableStateOf(false) }

    if (user.allKids) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChildPicker(vm, user, students)
            Text("Select a child above to view their profile.")
        }
        return
    }
    val s = students.find { it.id == user.studentId }
    if (s == null) {
        Text("No student linked to this account.", Modifier.padding(16.dp))
        return
    }
    val due = feeStat(s, pays).due.coerceAtLeast(0.0)
    val mine = att.filter { it.studentId == s.id }
    val pct = if (mine.isEmpty()) "–" else "${mine.count { it.present } * 100 / mine.size}%"
    val initials = s.name.trim().split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    val sub = listOfNotNull(s.grade.takeIf { it.isNotBlank() }?.let { "Class $it" }, s.subjects.takeIf { it.isNotBlank() }).joinToString(" • ")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (user.children().size > 1) ChildPicker(vm, user, students)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Text(initials, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(s.name, style = MaterialTheme.typography.headlineSmall)
                    if (sub.isNotBlank()) Text(sub)
                    if (batchLabel(s.batchTime).isNotBlank()) Text("🕓 Batch ${batchLabel(s.batchTime)}", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickStat("Fee / month", inr(s.monthlyFee), Modifier.weight(1f))
            QuickStat("Pending", inr(due), Modifier.weight(1f), warn = due > 0)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickStat("Attendance", pct, Modifier.weight(1f))
            QuickStat("Joined", prettyDate(s.joinDate), Modifier.weight(1f))
        }
        InfoSection(
            "Class details",
            listOf(
                Triple("🎓", "Class", s.grade),
                Triple("📚", "Subjects", s.subjects),
                Triple("🕓", "Batch time", batchLabel(s.batchTime)),
                Triple("🏁", "Ends on", s.endDate?.let { prettyDate(it) } ?: "")
            )
        )
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("📞", fontSize = 20.sp, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.guardianName.ifBlank { "Parent / guardian" }, style = MaterialTheme.typography.labelMedium)
                    Text(s.phone.ifBlank { "No phone number added" })
                }
                TextButton(onClick = { showEdit = true }) { Text("Edit") }
            }
        }
        InfoSection("More", listOf(Triple("🎂", "Date of birth", if (s.dob.isBlank()) "" else prettyDate(s.dob)), Triple("📝", "Notes", s.notes)))
        Text("Other details are view only. Contact the teacher to change them.", style = MaterialTheme.typography.labelMedium)
    }
    if (showEdit) {
        var name by remember { mutableStateOf(s.guardianName) }
        var phone by remember { mutableStateOf(s.phone) }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text("Edit contact details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Parent / guardian name") }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone number") }, singleLine = true)
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        name.isBlank() -> err = "Enter a name"
                        phone.count { it.isDigit() } !in 10..15 -> err = "Enter a valid phone number"
                        else -> { vm.updateContact(s.id, name, phone); showEdit = false }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEdit = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun QuickStat(label: String, value: String, modifier: Modifier, warn: Boolean = false) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun InfoSection(title: String, rows: List<Triple<String, String, String>>) {
    val shown = rows.filter { it.third.isNotBlank() }
    if (shown.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
            shown.forEachIndexed { i, (icon, label, value) ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(icon, fontSize = 20.sp, modifier = Modifier.width(36.dp))
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                        Text(value)
                    }
                }
            }
        }
    }
}

@Composable
fun ChildPicker(vm: AppVM, user: User, students: List<Student>, allowAll: Boolean = true, showAddWhenSingle: Boolean = false) {
    var isOpen by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val kids = students.filter { it.id in user.children() }
    if (kids.size <= 1 && !showAddWhenSingle) return
    if (kids.size <= 1) {
        TextButton(onClick = { showAdd = true }) { Text("+ Add another child") }
    } else {
        val label = if (user.allKids) "All children" else kids.find { it.id == user.studentId }?.name ?: "Select a child"
        Box {
            OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("Child: $label") }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                if (allowAll) DropdownMenuItem(text = { Text("All children") }, onClick = { vm.selectChild(null); isOpen = false })
                kids.forEach { k -> DropdownMenuItem(text = { Text(k.name) }, onClick = { vm.selectChild(k.id); isOpen = false }) }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("+ Add child") }, onClick = { isOpen = false; showAdd = true })
            }
        }
    }
    if (showAdd) {
        var code by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add another child") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the parent code the teacher gave you for your other child.")
                    OutlinedTextField(code, { code = it; err = null }, label = { Text("Parent code") }, singleLine = true)
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    vm.addChild(code) { e -> busy = false; if (e == null) showAdd = false else err = e }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// ======================= ATTENDANCE =======================

@Composable
fun AttendanceScreen(vm: AppVM, user: User) {
    val teacher = user.role == "TEACHER"
    val students by vm.students.collectAsState()
    val att by vm.attendance.collectAsState()
    var tab by remember { mutableStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        if (teacher) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Mark day") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("History") })
            }
        }
        if (teacher && tab == 0) MarkDay(vm, students, att) else AttendanceHistory(students, att, user)
    }
}

@Composable
private fun MarkDay(vm: AppVM, students: List<Student>, att: List<Attendance>) {
    var date by remember { mutableStateOf(today()) }
    var batch by remember { mutableStateOf<String?>(null) }
    val onDay = students.filter { isActive(it, date) }
    val batches = onDay.map { it.batchTime }.filter { it.isNotBlank() }.distinct().sorted()
    val list = onDay.filter { batch == null || it.batchTime == batch }
    val present = list.count { s -> att.any { it.studentId == s.id && it.date == date && it.present } }
    val absent = list.count { s -> att.any { it.studentId == s.id && it.date == date && !it.present } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { DateField("Date", date, { date = it }) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Present", present.toString(), Modifier.weight(1f))
                StatCard("Absent", absent.toString(), Modifier.weight(1f))
                StatCard("Not marked", (list.size - present - absent).toString(), Modifier.weight(1f))
            }
        }
        if (batches.size > 1) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(batch == null, { batch = null }, label = { Text("All batches") })
                batches.forEach { b -> FilterChip(batch == b, { batch = b }, label = { Text(batchLabel(b)) }) }
            }
        }
        item {
            Button(onClick = { vm.markAllPresent(list.map { it.id }, date) }, enabled = list.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text("Mark all present")
            }
        }
        if (list.isEmpty()) item { Text("No active students on this date.") }
        items(list, key = { it.id }) { s ->
            val rec = att.find { it.studentId == s.id && it.date == date }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                        if (batchLabel(s.batchTime).isNotBlank()) Text("🕓 ${batchLabel(s.batchTime)}", style = MaterialTheme.typography.labelMedium)
                    }
                    FilterChip(
                        selected = rec?.present == true,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == true) null else true) },
                        label = { Text("Present") }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = rec?.present == false,
                        onClick = { vm.setAttendance(s.id, date, if (rec?.present == false) null else false) },
                        label = { Text("Absent") }
                    )
                }
            }
        }
    }
}

@Composable
private fun AttendanceHistory(students: List<Student>, att: List<Attendance>, user: User) {
    val teacher = user.role == "TEACHER" || user.allKids
    var sel by remember { mutableStateOf<String?>(null) }
    val currentMonth = remember { YearMonthKey.now() }
    var month by remember { mutableStateOf(currentMonth) }
    val sid = if (teacher) (sel ?: students.firstOrNull()?.id) else user.studentId
    val recs = att.filter { it.studentId == sid }
    val byDate = recs.associateBy { it.date }
    val monthRecs = recs.filter { it.date.startsWith(month.toString()) }
    val present = monthRecs.count { it.present }
    val total = monthRecs.size
    val pct = if (total == 0) 0f else present.toFloat() / total
    val overall = if (recs.isEmpty()) "–" else "${recs.count { it.present } * 100 / recs.size}%"
    val offset = month.firstDayOfWeekOffset()
    val days = month.lengthOfMonth()
    val weeks = (offset + days + 6) / 7
    val green = Color(0xFF2E9E5B)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (teacher) item { StudentPicker(students, sid, false) { sel = it } }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { pct },
                            modifier = Modifier.size(72.dp),
                            strokeWidth = 8.dp,
                            color = green,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Text("${(pct * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("${month.fullMonthName()} ${month.year}", style = MaterialTheme.typography.titleMedium)
                        Text("Present $present • Absent ${total - present} • Marked $total")
                        Text("Overall attendance $overall", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹ Previous") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { month = month.plusMonths(1) }, enabled = month.isBefore(currentMonth)) { Text("Next ›") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth()) {
                listOf("S", "M", "T", "W", "T", "F", "S").forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        items((0 until weeks).toList()) { w ->
            Row(Modifier.fillMaxWidth()) {
                for (c in 0..6) {
                    val day = w * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day in 1..days) {
                            val ds = month.isoDay(day)
                            val r = byDate[ds]
                            val bg = when {
                                r?.present == true -> green
                                r != null -> MaterialTheme.colorScheme.error
                                else -> Color.Transparent
                            }
                            var m = Modifier.fillMaxSize().clip(CircleShape).background(bg)
                            if (ds == today()) m = m.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            Box(m, contentAlignment = Alignment.Center) {
                                Text("$day", color = if (r != null) Color.White else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("🟢 Present", style = MaterialTheme.typography.labelMedium)
                Text("🔴 Absent", style = MaterialTheme.typography.labelMedium)
                Text("⚪ Not marked", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
