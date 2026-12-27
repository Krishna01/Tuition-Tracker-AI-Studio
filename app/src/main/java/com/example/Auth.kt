package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.GoogleSignInButton

@Composable
fun AuthScreen(vm: AppVM) {
    var msg by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppLogo(88.dp)
        Text("Tuition Tracker", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Attendance, entry/exit, fees, homework & messages in one place.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        msg?.let {
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        GoogleSignInButton(
            onAuthSuccess = {
                msg = null
                vm.onSignedInWithGoogle()
            },
            onAuthError = { err -> msg = err }
        )
    }
}

/** Shown once right after first Google sign-in: choose Teacher or Student / Parent. */
@Composable
fun SetupScreen(vm: AppVM) {
    var role by remember { mutableStateOf("TEACHER") }
    var name by remember { mutableStateOf(vm.defaultDisplayName()) }
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val fw = Modifier.fillMaxWidth()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(32.dp))
        AppLogo(64.dp)
        Text("Almost done", style = MaterialTheme.typography.headlineMedium)
        Text("Who are you?", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = role == "TEACHER",
                onClick = { role = "TEACHER"; code = ""; msg = null },
                label = { Text("Teacher") },
                modifier = Modifier.testTag("role_teacher_chip")
            )
            FilterChip(
                selected = role == "PARENT",
                onClick = { role = "PARENT"; code = ""; msg = null },
                label = { Text("Student / Parent") },
                modifier = Modifier.testTag("role_parent_chip")
            )
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Your name") },
            singleLine = true,
            modifier = fw.testTag("setup_name_input")
        )
        if (role == "PARENT") {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Parent code from your teacher") },
                singleLine = true,
                modifier = fw.testTag("setup_parent_code_input")
            )
            Text(
                "Ask your teacher for the 8-character parent code shown inside the student's profile.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                "You can add students, share 8-character parent codes, track attendance, fees, homework, and announcements.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        Button(
            modifier = fw.testTag("setup_continue_button"),
            enabled = !busy,
            onClick = {
                msg = null
                busy = true
                val cb: (String?) -> Unit = { err -> busy = false; msg = err }
                if (role == "TEACHER") vm.completeTeacher(name, cb) else vm.completeParent(name, code, cb)
            }
        ) {
            Text(if (busy) "Please wait…" else "Continue")
        }
        TextButton(onClick = { vm.logout() }) { Text("Use a different account") }
    }
}
