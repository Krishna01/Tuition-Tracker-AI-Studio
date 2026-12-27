package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun timeText(t: Timestamp): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(t.toDate())

private fun Presence?.statusText(batch: String): String {
    val p = currentPresence(this, batch)
    val entry = p?.entryAt
    val exit = p?.exitAt
    return when {
        exit != null && entry != null -> "Entered ${timeText(entry)} • Left ${timeText(exit)}"
        exit != null -> "Left ${timeText(exit)}"
        entry != null -> "In class since ${timeText(entry)}"
        else -> "Not arrived yet"
    }
}

@Composable
fun PresenceScreen(vm: AppVM, user: User) {
    val students by vm.students.collectAsState()
    val presence by vm.presence.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }

    if (user.role != "TEACHER") {
        val kids = if (user.allKids) students.filter { it.id in user.children() } else listOfNotNull(students.find { it.id == user.studentId })
        if (kids.isEmpty()) {
            Text("No student linked to this account.", Modifier.padding(16.dp))
            return
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (user.children().size > 1) ChildPicker(vm, user, students)
            kids.forEach { s -> PresenceBig(s, presence) }
            Text(
                "This may not be accurate. The teacher updates it when time allows during class.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(
                "Updates when the teacher marks entry or exit. It clears automatically 1 hour before the batch time.",
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Tap Entry when a student arrives and Exit when they leave. Parents are notified. The status clears automatically 1 hour before the student's batch time.")
        }
        item { OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) { Text("Reset today") } }
        if (students.none { isActive(it) }) item { Text("No active students.") }
        items(students.filter { isActive(it) }, key = { it.id }) { s ->
            val p = currentPresence(presence.find { it.id == s.id }, s.batchTime)
            val inClass = p?.entryAt != null && p.exitAt == null
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium)
                    Text(presence.find { it.id == s.id }.statusText(s.batchTime))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.markEntry(s.id) }, enabled = !inClass) { Text("Entry") }
                        OutlinedButton(onClick = { vm.markExit(s.id) }, enabled = inClass) { Text("Exit") }
                    }
                }
            }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset today?") },
            text = { Text("This clears today's entry and exit for all students.") },
            confirmButton = { TextButton(onClick = { vm.resetPresence(); confirmReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PresenceBig(s: Student, presence: List<Presence>) {
    val p = currentPresence(presence.find { it.id == s.id }, s.batchTime)
    val entry = p?.entryAt
    val exit = p?.exitAt
    val iconRes = when {
        exit != null -> R.drawable.ic_exit
        entry != null -> R.drawable.ic_entry
        else -> R.drawable.ic_waiting
    }
    val headline = when {
        exit != null -> "Left class"
        entry != null -> "In class"
        else -> "Not arrived yet"
    }
    val bg = when {
        exit != null -> MaterialTheme.colorScheme.secondaryContainer
        entry != null -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val circle = if (entry != null && exit == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Text(s.name, style = MaterialTheme.typography.headlineSmall)
    Text(SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date()), style = MaterialTheme.typography.titleMedium)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
                Icon(painterResource(iconRes), contentDescription = headline, tint = Color.White, modifier = Modifier.size(52.dp))
            }
            Text(headline, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            if (entry != null) Text("Entered at ${timeText(entry)}", style = MaterialTheme.typography.titleLarge)
            if (exit != null) Text("Left at ${timeText(exit)}", style = MaterialTheme.typography.titleLarge)
        }
    }
}
