package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppCard
import com.example.ui.AppIconButton
import com.example.ui.AppSpacing
import kotlinx.coroutines.launch

private data class NavItem(
    val key: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppCheckInit.install(this)
        enableEdgeToEdge()
        setContent {
            TuitionTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: AppVM = viewModel()
                    val ctx = LocalContext.current
                    val msg = vm.message
                    val profileErr by vm.profileError.collectAsState()
                    LaunchedEffect(msg) {
                        if (msg != null) {
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            vm.message = null
                        }
                    }
                    val u = vm.user
                    when {
                        !vm.ready -> LoadingView(stringResource(R.string.common_loading_account))
                        vm.emailNeedsVerification -> VerifyEmailScreen(vm)
                        profileErr != null && u == null -> ErrorView(
                            message = profileErr ?: stringResource(R.string.common_could_not_load_profile),
                            onRetry = { vm.onSignedInWithGoogle() },
                            secondaryLabel = stringResource(R.string.common_sign_out),
                            onSecondary = { vm.logout() }
                        )
                        u != null -> MainShell(vm, u)
                        vm.signedIn -> SetupScreen(vm)
                        else -> AuthScreen(vm)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(vm: AppVM, user: User) {
    val isOwner = user.isOwner()
    val isStaff = user.role == "TEACHER"
    var screen by rememberSaveable { mutableStateOf("dashboard") }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var deleteTuitionTarget by remember { mutableStateOf<TuitionMembership?>(null) }
    var showSwitcherDialog by remember { mutableStateOf(false) }
    var showCreateTuitionDialog by remember { mutableStateOf(false) }
    var showJoinInviteDialog by remember { mutableStateOf(false) }
    var showLinkChildDialog by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val studs by vm.students.collectAsState()
    val memberships by vm.tuitionMemberships.collectAsState()
    val activeTid by vm.activeTuitionId.collectAsState()
    val activeTuitionMeta by vm.activeTuitionMeta.collectAsState()
    val activeMembership = memberships.firstOrNull { it.tuitionId == activeTid }
    val parentTuitionCount = memberships.count { it.role == "PARENT" && it.studentIds.isNotEmpty() }
    val activeTuitionName = activeTuitionMeta?.name?.takeIf { it.isNotBlank() }
        ?: activeMembership?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.app_name)
    val activeRoleLabel = stringResource(roleLabelRes(user.tuitionRole))
    val activeStatus = activeTuitionMeta?.status?.takeIf { it.isNotBlank() }
        ?: activeMembership?.status
        ?: TUITION_STATUS_ACTIVE
    val activeIsDeletingOwner = isOwner && activeStatus == TUITION_STATUS_DELETING && activeTid.isNotBlank()

    LaunchedEffect(studs, user.studentId, user.allKids) { vm.ensureValidChild() }
    LaunchedEffect(user.tuitionId, user.tuitionRole, screen) {
        if (!isNavAllowedForUser(screen, user)) {
            screen = "dashboard"
        }
    }

    val appCtx = LocalContext.current
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        Notifs.ensureChannel(appCtx)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val items = when {
        isOwner -> listOf(
            NavItem("dashboard", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home),
            NavItem("students", R.string.nav_students, Icons.Filled.School, Icons.Outlined.School),
            NavItem("attendance", R.string.nav_attendance, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
            NavItem("holidays", R.string.nav_holidays, Icons.Filled.BeachAccess, Icons.Outlined.BeachAccess),
            NavItem("presence", R.string.nav_presence, Icons.Filled.MeetingRoom, Icons.Outlined.MeetingRoom),
            NavItem("progress", R.string.nav_progress, Icons.AutoMirrored.Filled.TrendingUp, Icons.AutoMirrored.Outlined.TrendingUp),
            NavItem("fees", R.string.nav_fees_teacher, Icons.Filled.Payments, Icons.Outlined.Payments),
            NavItem("homework", R.string.nav_homework, Icons.Filled.Assignment, Icons.Outlined.Assignment),
            NavItem("chat", R.string.nav_messages, Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
            NavItem("announcements", R.string.nav_announcements, Icons.Filled.Campaign, Icons.Outlined.Campaign),
            NavItem("team", R.string.nav_team, Icons.Filled.Groups, Icons.Outlined.Groups),
            NavItem("payment", R.string.nav_payments, Icons.Filled.CreditCard, Icons.Outlined.CreditCard),
            NavItem("export", R.string.nav_export, Icons.Filled.FileUpload, Icons.Outlined.FileUpload)
        )
        isStaff -> listOf(
            NavItem("dashboard", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home),
            NavItem("students", R.string.nav_students, Icons.Filled.School, Icons.Outlined.School),
            NavItem("attendance", R.string.nav_attendance, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
            NavItem("holidays", R.string.nav_holidays, Icons.Filled.BeachAccess, Icons.Outlined.BeachAccess),
            NavItem("presence", R.string.nav_presence, Icons.Filled.MeetingRoom, Icons.Outlined.MeetingRoom),
            NavItem("progress", R.string.nav_progress, Icons.AutoMirrored.Filled.TrendingUp, Icons.AutoMirrored.Outlined.TrendingUp),
            NavItem("homework", R.string.nav_homework, Icons.Filled.Assignment, Icons.Outlined.Assignment),
            NavItem("chat", R.string.nav_messages, Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
            NavItem("announcements", R.string.nav_announcements, Icons.Filled.Campaign, Icons.Outlined.Campaign),
            NavItem("team", R.string.nav_team, Icons.Filled.Groups, Icons.Outlined.Groups)
        )
        else -> buildList {
            add(NavItem("dashboard", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home))
            if (parentTuitionCount > 1) {
                add(NavItem("allChildren", R.string.nav_all_children, Icons.Filled.Groups, Icons.Outlined.Groups))
            }
            add(NavItem("profile", R.string.nav_student_profile, Icons.Filled.Person, Icons.Outlined.Person))
            add(NavItem("attendance", R.string.nav_attendance, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth))
            add(NavItem("holidays", R.string.nav_holidays, Icons.Filled.BeachAccess, Icons.Outlined.BeachAccess))
            add(NavItem("presence", R.string.nav_presence, Icons.Filled.MeetingRoom, Icons.Outlined.MeetingRoom))
            add(NavItem("progress", R.string.nav_progress, Icons.AutoMirrored.Filled.TrendingUp, Icons.AutoMirrored.Outlined.TrendingUp))
            add(NavItem("fees", R.string.nav_fees_parent, Icons.Filled.Payments, Icons.Outlined.Payments))
            add(NavItem("homework", R.string.nav_homework, Icons.Filled.Assignment, Icons.Outlined.Assignment))
            add(NavItem("chat", R.string.nav_messages, Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat))
            add(NavItem("announcements", R.string.nav_announcements, Icons.Filled.Campaign, Icons.Outlined.Campaign))
        }
    }

    val title = when {
        screen == "studentForm" -> stringResource(
            when {
                !isOwner -> R.string.nav_student_profile
                editId == null -> R.string.nav_add_student
                else -> R.string.nav_edit_student
            }
        )
        screen == "team" -> stringResource(R.string.nav_team)
        screen == "allChildren" -> stringResource(R.string.nav_all_children)
        screen == "chat" && vm.chatTitle != null -> vm.chatTitle.orEmpty()
        else -> items.find { it.key == screen }?.let { stringResource(it.labelRes) } ?: stringResource(R.string.app_name)
    }

    val currentLang = remember(appCtx) { LocaleHelper.currentLanguage(appCtx) }

    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(!drawer.isOpen && screen != "dashboard" && screen != "studentForm" && screen != "studentView") {
        screen = "dashboard"
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(AppSpacing.lg)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(40.dp)
                        Spacer(Modifier.width(AppSpacing.md))
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(AppSpacing.sm))
                    Text(user.name, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(AppSpacing.sm))
                    AppCard(
                        onClick = {
                            scope.launch { drawer.close() }
                            showSwitcherDialog = true
                        },
                        onClickLabel = stringResource(R.string.switcher_open_desc),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentPadding = PaddingValues(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
                        modifier = Modifier.fillMaxWidth().testTag("tuition_switcher_drawer_button")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                            ) {
                                Text(
                                    text = activeTuitionName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TuitionRoleChip(user.tuitionRole)
                            }
                            Icon(
                                imageVector = Icons.Default.UnfoldMore,
                                contentDescription = stringResource(R.string.switcher_open_desc),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider()
                Spacer(Modifier.height(AppSpacing.sm))
                items.forEach { item ->
                    val selected = screen == item.key
                    NavigationDrawerItem(
                        icon = {
                            Icon(
                                if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(item.labelRes)) },
                        selected = selected,
                        onClick = {
                            if (item.key == "chat" && screen == "chat") vm.chatReset++
                            screen = item.key
                            scope.launch { drawer.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = AppSpacing.sm))
                NavigationDrawerItem(
                    icon = { Icon(Icons.Outlined.Language, contentDescription = null) },
                    label = { Text("${stringResource(R.string.language_menu)}: ${currentLang.nativeName}") },
                    selected = false,
                    onClick = {
                        scope.launch { drawer.close() }
                        showLanguageDialog = true
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_logout)) },
                    selected = false,
                    onClick = { vm.logout() },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            Icons.Outlined.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    label = {
                        Text(
                            stringResource(R.string.account_delete_menu),
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawer.close() }
                        showDeleteAccountDialog = true
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                Spacer(Modifier.height(AppSpacing.md))
                }
            }
        }
    ) {
        Scaffold(
            bottomBar = { if (!imeVisible && screen != "studentForm" && screen != "studentView") BottomTabs(screen, user, vm) { screen = it } },
            topBar = {
                if (screen != "studentForm" && screen != "studentView") {
                    TopAppBar(
                        title = {
                            Column(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = AppSpacing.touchTarget)
                                    .clickable { showSwitcherDialog = true }
                                    .testTag("tuition_switcher_topbar_button"),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                                ) {
                                    Text(
                                        text = "$activeTuitionName • $activeRoleLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Default.UnfoldMore,
                                        contentDescription = stringResource(R.string.switcher_open_desc),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            AppIconButton(
                                icon = Icons.Default.Menu,
                                contentDescription = stringResource(R.string.nav_open_menu),
                                tint = MaterialTheme.colorScheme.onSurface,
                                onClick = { scope.launch { drawer.open() } }
                            )
                        }
                    )
                }
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (activeIsDeletingOwner) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                        ) {
                            Text(
                                text = stringResource(R.string.tuition_deleting_banner_text, activeTuitionName),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = AppSpacing.touchTarget)
                                    .testTag("resume_tuition_deletion_banner_button"),
                                onClick = {
                                    deleteTuitionTarget = activeMembership ?: TuitionMembership(
                                        tuitionId = activeTid,
                                        name = activeTuitionName,
                                        role = "OWNER",
                                        status = TUITION_STATUS_DELETING
                                    )
                                }
                            ) {
                                Text(
                                    stringResource(R.string.tuition_resume_delete_button),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!isNavAllowedForUser(screen, user)) {
                    EmptyView(
                        icon = Icons.Outlined.Groups,
                        title = stringResource(R.string.team_owner_only_title),
                        subtitle = stringResource(R.string.team_owner_only_sub),
                        actionLabel = stringResource(R.string.nav_dashboard),
                        onAction = { screen = "dashboard" }
                    )
                } else when (screen) {
                    "dashboard" -> Dashboard(vm, user) { screen = it }
                    "students" -> StudentList(
                        vm = vm,
                        isOwner = isOwner,
                        onAdd = { if (isOwner) { editId = null; screen = "studentForm" } },
                        onOpen = { editId = it; screen = if (isOwner) "studentForm" else "studentView" }
                    )
                    "studentForm" -> StudentForm(vm, editId, isOwner = true) { screen = "students" }
                    "studentView" -> StudentForm(vm, editId, isOwner = false) { screen = "students" }
                    "profile" -> Profile(vm, user)
                    "allChildren" -> AllChildrenScreen(
                        vm = vm,
                        onLinkChild = { showLinkChildDialog = true },
                        onSelectChild = { tid, sid ->
                            vm.switchTuitionAndChild(tid, sid) { ok ->
                                if (ok) screen = "dashboard"
                            }
                        }
                    )
                    "attendance" -> AttendanceScreen(vm, user)
                    "holidays" -> HolidaysScreen(vm, user)
                    "progress" -> ProgressScreen(vm, user)
                    "fees" -> FeesScreen(vm, user) { screen = it }
                    "homework" -> HomeworkScreen(vm, user)
                    "announcements" -> AnnouncementScreen(vm, user)
                    "team" -> TeamScreen(
                        vm = vm,
                        user = user,
                        onCreateTuition = { showCreateTuitionDialog = true },
                        onJoinByInvite = { showJoinInviteDialog = true },
                        onLeftTuition = { screen = "dashboard" }
                    )
                    "export" -> ExportScreen(vm)
                    "payment" -> PaymentScreen(vm, user)
                    "chat" -> ChatScreen(vm, user)
                    "presence" -> PresenceScreen(vm, user)
                }
                }
            }
        }
    }

    if (showSwitcherDialog) {
        TuitionSwitcherDialog(
            memberships = memberships,
            activeTuitionId = activeTid,
            onSelect = { tid ->
                showSwitcherDialog = false
                if (tid != activeTid) {
                    vm.switchTuition(tid) { ok ->
                        if (ok) screen = "dashboard"
                    }
                }
            },
            onCreateTuition = {
                showSwitcherDialog = false
                showCreateTuitionDialog = true
            },
            onJoinByInvite = {
                showSwitcherDialog = false
                showJoinInviteDialog = true
            },
            onLinkChild = {
                showSwitcherDialog = false
                showLinkChildDialog = true
            },
            onViewAllChildren = if (parentTuitionCount > 0) {
                {
                    showSwitcherDialog = false
                    screen = "allChildren"
                }
            } else null,
            onDismiss = { showSwitcherDialog = false }
        )
    }

    if (showLinkChildDialog) {
        LinkChildDialog(
            vm = vm,
            onDismiss = { showLinkChildDialog = false },
            onLinked = { screen = "dashboard" }
        )
    }

    if (showCreateTuitionDialog) {
        CreateTuitionDialog(
            vm = vm,
            onDismiss = { showCreateTuitionDialog = false },
            onCreated = { screen = "dashboard" }
        )
    }

    if (showJoinInviteDialog) {
        JoinByInviteDialog(
            vm = vm,
            onDismiss = { showJoinInviteDialog = false },
            onJoined = { screen = "dashboard" }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentTag = currentLang.tag,
            onSelect = { tag ->
                showLanguageDialog = false
                if (tag != currentLang.tag) LocaleHelper.applyLanguage(appCtx, tag)
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountDialog(
            vm = vm,
            isTeacher = isStaff,
            onDismiss = { showDeleteAccountDialog = false },
            onOpenDeleteTuition = { m ->
                showDeleteAccountDialog = false
                deleteTuitionTarget = m
            }
        )
    }

    deleteTuitionTarget?.let { target ->
        DeleteTuitionDialog(
            vm = vm,
            tuitionId = target.tuitionId,
            tuitionName = target.name.ifBlank { target.tuitionId },
            isResuming = target.status == TUITION_STATUS_DELETING,
            onDismiss = { deleteTuitionTarget = null },
            onDeleted = { screen = "dashboard" }
        )
    }
}

/** Always-visible shortcuts, hidden while the keyboard is open. */
@Composable
private fun BottomTabs(screen: String, user: User, vm: AppVM, onSelect: (String) -> Unit) {
    val chats by vm.chats.collectAsState()
    val role = if (user.role == "TEACHER") "TEACHER" else "PARENT"
    val unread = chats.count { it.unreadFor(role) }
    val tabs = listOf(
        NavItem("dashboard", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home),
        NavItem("homework", R.string.nav_homework, Icons.Filled.Assignment, Icons.Outlined.Assignment),
        NavItem("chat", R.string.nav_messages, Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
        NavItem("announcements", R.string.nav_announcements, Icons.Filled.Campaign, Icons.Outlined.Campaign)
    )
    NavigationBar {
        tabs.forEach { tab ->
            val selected = screen == tab.key
            val label = stringResource(tab.labelRes)
            NavigationBarItem(
                selected = selected,
                onClick = {
                    if (tab.key == "chat" && screen == "chat") vm.chatReset++
                    onSelect(tab.key)
                },
                icon = {
                    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
                    if (tab.key == "chat" && unread > 0) {
                        BadgedBox(
                            badge = {
                                Badge { Text(unread.toString()) }
                            }
                        ) {
                            Icon(icon, contentDescription = stringResource(R.string.nav_messages_unread_desc, label, unread))
                        }
                    } else {
                        Icon(icon, contentDescription = null)
                    }
                },
                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                alwaysShowLabel = true
            )
        }
    }
}
