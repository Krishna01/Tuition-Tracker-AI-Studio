package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun DeleteAccountDialog(
    vm: AppVM,
    isTeacher: Boolean,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var eraseAll by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        if (isTeacher) R.string.account_delete_teacher_body
                        else R.string.account_delete_parent_body
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isTeacher) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(enabled = !busy) { eraseAll = !eraseAll },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = eraseAll,
                            onCheckedChange = { if (!busy) eraseAll = it },
                            modifier = Modifier.testTag("delete_erase_all_checkbox")
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(R.string.account_delete_teacher_erase_all),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Text(
                    stringResource(R.string.account_delete_reauth_note),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errMsg?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_delete_account_button"),
                onClick = {
                    errMsg = null
                    busy = true
                    vm.deleteAccount(
                        uiContext = ctx,
                        eraseAllTeacherData = isTeacher && eraseAll
                    ) { error, cancelled ->
                        busy = false
                        when {
                            cancelled -> Unit
                            error != null -> errMsg = error
                            else -> onDismiss()
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.account_deleting))
                } else {
                    Text(stringResource(R.string.account_delete_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}
