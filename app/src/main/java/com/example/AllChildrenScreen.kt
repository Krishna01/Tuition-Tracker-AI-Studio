package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.ui.AppCard
import com.example.ui.AppPrimaryButton
import com.example.ui.AppSectionTitle
import com.example.ui.AppSpacing

/**
 * Displays every linked child grouped by tuition across the signed-in account.
 * Revoked or deleted tuitions are isolated with a clear notice without hiding other tuitions.
 */
@Composable
fun AllChildrenScreen(
    vm: AppVM,
    onLinkChild: () -> Unit,
    onSelectChild: (tuitionId: String, studentId: String) -> Unit
) {
    val memberships by vm.tuitionMemberships.collectAsState()
    val groups by vm.allChildrenGroups.collectAsState()
    val loading by vm.allChildrenLoading.collectAsState()
    val hasUnavailable by vm.allChildrenHasUnavailable.collectAsState()
    val activeTid by vm.activeTuitionId.collectAsState()

    LaunchedEffect(memberships) {
        vm.loadAllLinkedChildren()
    }

    val totalChildren = groups.sumOf { it.children.size }
    val activeTuitions = groups.count { !it.unavailable && it.children.isNotEmpty() }

    if (loading && groups.isEmpty()) {
        LoadingView(stringResource(R.string.all_children_loading))
        return
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            if (hasUnavailable) {
                item {
                    AppCard(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        contentPadding = PaddingValues(AppSpacing.md),
                        modifier = Modifier.testTag("all_children_unavailable_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            Icon(
                                Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                stringResource(R.string.all_children_inaccessible_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (totalChildren > 0) {
                item {
                    Text(
                        stringResource(R.string.all_children_count, totalChildren, activeTuitions),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (groups.isEmpty() && !loading) {
                item {
                    EmptyView(
                        icon = Icons.Outlined.Groups,
                        title = stringResource(R.string.all_children_empty_title),
                        subtitle = stringResource(R.string.all_children_empty_sub),
                        actionLabel = stringResource(R.string.switcher_link_child),
                        onAction = onLinkChild
                    )
                }
            } else {
                items(groups, key = { it.tuitionId }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            AppSectionTitle(group.tuitionName, modifier = Modifier.weight(1f))
                            if (group.unavailable) {
                                StatusChip(
                                    stringResource(R.string.all_children_tuition_unavailable),
                                    MaterialTheme.colorScheme.errorContainer,
                                    MaterialTheme.colorScheme.onErrorContainer
                                )
                            } else if (group.tuitionId == activeTid) {
                                StatusChip(
                                    stringResource(R.string.switcher_active_label),
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        if (!group.unavailable) {
                            group.children.forEach { child ->
                                AppCard(
                                    onClick = { onSelectChild(child.tuitionId, child.studentId) },
                                    onClickLabel = stringResource(
                                        R.string.all_children_open_action,
                                        child.studentName,
                                        child.tuitionName
                                    ),
                                    contentPadding = PaddingValues(AppSpacing.md),
                                    modifier = Modifier.testTag("all_children_item_${child.tuitionId}_${child.studentId}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Avatar(child.studentName, 48.dp)
                                        Spacer(Modifier.width(AppSpacing.md))
                                        Column(Modifier.weight(1f)) {
                                            Text(child.studentName, style = MaterialTheme.typography.titleMedium)
                                            val classText = child.grade.takeIf { it.isNotBlank() }
                                                ?.let { stringResource(R.string.audience_class, it) }
                                            if (!classText.isNullOrBlank()) {
                                                Text(
                                                    classText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (batchLabel(child.batchTime).isNotBlank()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Schedule,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        batchLabel(child.batchTime),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(AppSpacing.md)) }
        }

        Column(Modifier.padding(AppSpacing.lg)) {
            AppPrimaryButton(
                text = stringResource(R.string.switcher_link_child),
                onClick = onLinkChild,
                icon = Icons.Outlined.ChildCare,
                testTag = "all_children_link_button",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
