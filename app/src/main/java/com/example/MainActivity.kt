package com.example

import android.Manifest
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
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TuitionTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: AppVM = viewModel()
                    val ctx = LocalContext.current
                    val msg = vm.message
                    LaunchedEffect(msg) {
                        if (msg != null) {
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            vm.message = null
                        }
                    }
                    val u = vm.user
                    when {
                        !vm.ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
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
    val teacher = user.role == "TEACHER"
    var screen by rememberSaveable { mutableStateOf("dashboard") }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val studs by vm.students.collectAsState()
    LaunchedEffect(studs, user.studentId, user.allKids) { vm.ensureValidChild() }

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

    val items = if (teacher) listOf(
        "dashboard" to "🏠  Dashboard",
        "students" to "👩‍🎓  Students",
        "attendance" to "📅  Attendance",
        "presence" to "🏫  Entry / Exit",
        "fees" to "💰  Fees & Trend",
        "homework" to "📎  Homework",
        "chat" to "💬  Messages",
        "announcements" to "📢  Announcements",
        "payment" to "💳  Payments",
        "export" to "📤  Export & Reports"
    ) else listOf(
        "dashboard" to "🏠  Dashboard",
        "profile" to "👤  Student Profile",
        "attendance" to "📅  Attendance",
        "presence" to "🏫  Entry / Exit",
        "fees" to "💰  Fees & Payments",
        "homework" to "📎  Homework",
        "chat" to "💬  Messages",
        "announcements" to "📢  Announcements"
    )

    val title = if (screen == "studentForm") (if (editId == null) "Add student" else "Edit student")
    else if (screen == "chat" && vm.chatTitle != null) "💬  ${vm.chatTitle}"
    else items.find { it.first == screen }?.second?.trim() ?: "Tuition Tracker"

    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(!drawer.isOpen && screen != "dashboard") {
        screen = if (screen == "studentForm") "students" else "dashboard"
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Tuition Tracker", style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(user.name, style = MaterialTheme.typography.bodyLarge)
                    Text(if (teacher) "Teacher" else "Student / Parent", style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider()
                items.forEach { (key, label) ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        selected = screen == key,
                        onClick = {
                            if (key == "chat" && screen == "chat") vm.chatReset++
                            screen = key
                            scope.launch { drawer.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavigationDrawerItem(
                    label = { Text("🚪  Logout") },
                    selected = false,
                    onClick = { vm.logout() },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
            }
        }
    ) {
        Scaffold(
            bottomBar = { if (!imeVisible) BottomTabs(screen, user, vm) { screen = it } },
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    }
                )
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (screen) {
                    "dashboard" -> Dashboard(vm, user) { screen = it }
                    "students" -> StudentList(
                        vm,
                        onAdd = { editId = null; screen = "studentForm" },
                        onOpen = { editId = it; screen = "studentForm" }
                    )
                    "studentForm" -> StudentForm(vm, editId) { screen = "students" }
                    "profile" -> Profile(vm, user)
                    "attendance" -> AttendanceScreen(vm, user)
                    "fees" -> FeesScreen(vm, user) { screen = it }
                    "homework" -> HomeworkScreen(vm, user)
                    "announcements" -> AnnouncementScreen(vm, user)
                    "export" -> ExportScreen(vm)
                    "payment" -> PaymentScreen(vm, user)
                    "chat" -> ChatScreen(vm, user)
                    "presence" -> PresenceScreen(vm, user)
                }
            }
        }
    }
}

/** Always-visible shortcuts, hidden while the keyboard is open. */
@Composable
private fun BottomTabs(screen: String, user: User, vm: AppVM, onSelect: (String) -> Unit) {
    val chats by vm.chats.collectAsState()
    val role = if (user.role == "TEACHER") "TEACHER" else "PARENT"
    val unread = chats.count { it.unreadFor(role) }
    val tabs = listOf(
        Triple("dashboard", "🏠", "Dashboard"),
        Triple("homework", "📎", "Homework"),
        Triple("chat", "💬", "Messages"),
        Triple("announcements", "📢", "Announcements")
    )
    NavigationBar {
        tabs.forEach { (key, emoji, label) ->
            NavigationBarItem(
                selected = screen == key,
                onClick = {
                    if (key == "chat" && screen == "chat") vm.chatReset++
                    onSelect(key)
                },
                icon = {
                    if (key == "chat" && unread > 0) {
                        BadgedBox(badge = { Badge { Text(unread.toString()) } }) { Text(emoji, fontSize = 20.sp) }
                    } else {
                        Text(emoji, fontSize = 20.sp)
                    }
                },
                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                alwaysShowLabel = true
            )
        }
    }
}
