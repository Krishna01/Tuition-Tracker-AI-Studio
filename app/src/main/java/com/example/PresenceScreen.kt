package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppConfirmDialog
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSecondaryButton
import com.example.ui.AppSpacing
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun timeText(t: Timestamp): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(t.toDate())

private fun Presence?.statusText(ctx: Context, batch: String): String {
    val p = currentPresence(this, batch)
    val entry = p?.entryAt
    val exit = p?.exitAt
    return when {
        exit != null && entry != null -> ctx.getString(R.string.presence_entered_left, timeText(entry), timeText(exit))
        exit != null -> ctx.getString(R.string.presence_left_time, timeText(exit))
        entry != null -> ctx.getString(R.string.presence_in_class_since, timeText(entry))
        else -> ctx.getString(R.string.presence_not_arrived)
    }
}

@Composable
fun PresenceScreen(vm: AppVM, user: User) {
    val students by vm.students.collectAsState()
    val presence by vm.presence.collectAsState()
    val ctx = LocalContext.current
    val loaded by vm.loadedSections.collectAsState()
    val errors by vm.sectionErrors.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }

    val loading = vm.isLoading(loaded, errors, "students", "presence")
    val err = vm.errorFor(errors, "students", "presence")

    if (loading && students.isEmpty()) {
        LoadingView(stringResource(R.string.presence_loading))
        return
    }
    if (err != null && students.isEmpty()) {
        ErrorView(err, onRetry = { vm.retrySync() })
        return
    }

    if (user.role != "TEACHER") {
        val kids = if (user.allKids) students.filter { it.id in user.children() } else listOfNotNull(students.find { it.id == user.studentId })
        if (kids.isEmpty()) {
            EmptyView(
                icon = Icons.Outlined.PersonOff,
                title = stringResource(R.string.dash_no_student_linked),
                subtitle = stringResource(R.string.presence_no_student_sub)
            )
            return
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (err != null) ErrorBanner(err, onRetry = { vm.retrySync() })
            if (user.children().size > 1) ChildPicker(vm, user, students)
            kids.forEach { s -> PresenceBig(s, presence) }
            Text(
                stringResource(R.string.presence_parent_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.presence_parent_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val active = students.filter { isActive(it) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (err != null) item { ErrorBanner(err, onRetry = { vm.retrySync() }) }
        item {
            Text(
                stringResource(R.string.presence_teacher_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            AppSecondaryButton(
                text = stringResource(R.string.presence_reset_today),
                onClick = { confirmReset = true },
                enabled = presence.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (active.isEmpty()) item {
            EmptyView(
                icon = Icons.Outlined.Group,
                title = stringResource(R.string.presence_no_active_title),
                subtitle = stringResource(R.string.presence_no_active_sub)
            )
        }
        items(active, key = { it.id }) { s ->
            val p = currentPresence(presence.find { it.id == s.id }, s.batchTime)
            val inClass = p?.entryAt != null && p.exitAt == null
            AppCard(contentPadding = PaddingValues(AppSpacing.md)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    presence.find { it.id == s.id }.statusText(ctx, s.batchTime),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    AppPrimaryButton(
                        text = stringResource(R.string.presence_entry),
                        onClick = { vm.markEntry(s.id) },
                        enabled = !inClass
                    )
                    AppSecondaryButton(
                        text = stringResource(R.string.presence_exit),
                        onClick = { vm.markExit(s.id) },
                        enabled = inClass
                    )
                }
            }
        }
    }
    if (confirmReset) {
        AppConfirmDialog(
            title = stringResource(R.string.presence_reset_title),
            message = stringResource(R.string.presence_reset_body),
            confirmLabel = stringResource(R.string.common_reset),
            destructive = true,
            onConfirm = { vm.resetPresence(); confirmReset = false },
            onDismiss = { confirmReset = false }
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
        exit != null -> stringResource(R.string.presence_left_class)
        entry != null -> stringResource(R.string.presence_in_class)
        else -> stringResource(R.string.presence_not_arrived)
    }
    val bg = when {
        exit != null -> MaterialTheme.colorScheme.secondaryContainer
        entry != null -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val circle = if (entry != null && exit == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val iconTint = if (entry != null && exit == null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface
    Text(s.name, style = MaterialTheme.typography.headlineSmall)
    val locale = LocalLocale.current.platformLocale
    Text(SimpleDateFormat("EEEE, d MMM", locale).format(Date()), style = MaterialTheme.typography.titleMedium)
    AppCard(
        containerColor = bg,
        contentPadding = PaddingValues(AppSpacing.xl)
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
                Icon(painterResource(iconRes), contentDescription = headline, tint = iconTint, modifier = Modifier.size(52.dp))
            }
            Text(headline, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            if (entry != null) Text(stringResource(R.string.presence_entered_at, timeText(entry)), style = MaterialTheme.typography.titleLarge)
            if (exit != null) Text(stringResource(R.string.presence_left_at, timeText(exit)), style = MaterialTheme.typography.titleLarge)
        }
    }
}
