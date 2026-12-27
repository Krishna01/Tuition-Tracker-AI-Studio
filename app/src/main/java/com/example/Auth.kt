package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.GoogleSignInButton

@Composable
fun AuthScreen(vm: AppVM) {
    var msg by remember { mutableStateOf<String?>(null) }
    var showLang by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppLogo(88.dp)
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.auth_tagline),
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
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName
        )
    }

    if (showLang) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLang = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(ctx, tag)
            },
            onDismiss = { showLang = false }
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
    var showLang by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val currentLang = remember(ctx) { LocaleHelper.currentLanguage(ctx) }
    val fw = Modifier.fillMaxWidth()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        LanguageChipButton(
            onClick = { showLang = true },
            currentLabel = currentLang.nativeName,
            modifier = Modifier.align(Alignment.End)
        )
        AppLogo(64.dp)
        Text(stringResource(R.string.setup_almost_done), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.setup_who_are_you), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = role == "TEACHER",
                onClick = { role = "TEACHER"; code = ""; msg = null },
                label = { Text(stringResource(R.string.role_teacher)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("role_teacher_chip")
            )
            FilterChip(
                selected = role == "PARENT",
                onClick = { role = "PARENT"; code = ""; msg = null },
                label = { Text(stringResource(R.string.role_parent)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("role_parent_chip")
            )
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.setup_your_name)) },
            singleLine = true,
            modifier = fw.testTag("setup_name_input")
        )
        if (role == "PARENT") {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text(stringResource(R.string.setup_parent_code)) },
                singleLine = true,
                modifier = fw.testTag("setup_parent_code_input")
            )
            Text(
                stringResource(R.string.setup_parent_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                stringResource(R.string.setup_teacher_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        Button(
            modifier = fw.defaultMinSize(minHeight = 48.dp).testTag("setup_continue_button"),
            enabled = !busy,
            onClick = {
                msg = null
                busy = true
                val cb: (String?) -> Unit = { err -> busy = false; msg = err }
                if (role == "TEACHER") vm.completeTeacher(name, cb) else vm.completeParent(name, code, cb)
            }
        ) {
            Text(stringResource(if (busy) R.string.setup_please_wait else R.string.setup_continue))
        }
        TextButton(
            onClick = { vm.logout() },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) { Text(stringResource(R.string.setup_different_account)) }
        TextButton(
            onClick = { showDeleteAccount = true },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) { Text(stringResource(R.string.account_delete_menu)) }
    }

    if (showLang) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLang = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(ctx, tag)
            },
            onDismiss = { showLang = false }
        )
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            vm = vm,
            isTeacher = false,
            onDismiss = { showDeleteAccount = false }
        )
    }
}
