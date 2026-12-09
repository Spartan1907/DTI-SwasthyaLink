package org.swasthyalink.rural.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.data.Profile
import org.swasthyalink.rural.data.Role
import org.swasthyalink.rural.mesh.MeshPermissions
import org.swasthyalink.rural.mesh.MeshService
import org.swasthyalink.rural.ui.theme.Muted

enum class Tab(val label: String, val icon: ImageVector) {
    COMPOSE("New referral", Icons.Filled.Add),
    OUTBOX("Outbox", Icons.AutoMirrored.Filled.Send),
    REQUESTS("Requests", Icons.Filled.Notifications),
    RESOURCES("Stock & beds", Icons.Filled.Build),
    DISPATCH("Dispatch", Icons.Filled.LocationOn),
    FACILITIES("Facilities", Icons.Filled.Home),
    NETWORK("Network", Icons.Filled.Share),
}

fun tabsFor(role: Role): List<Tab> = when (role) {
    Role.ASHA -> listOf(Tab.COMPOSE, Tab.OUTBOX, Tab.FACILITIES, Tab.NETWORK)
    Role.FACILITY -> listOf(Tab.REQUESTS, Tab.RESOURCES, Tab.FACILITIES, Tab.NETWORK)
    Role.DISTRICT -> listOf(Tab.DISPATCH, Tab.FACILITIES, Tab.NETWORK)
    Role.RELAY -> listOf(Tab.NETWORK, Tab.FACILITIES)
}

sealed interface Overlay {
    data class Detail(val id: String) : Overlay
    data object Settings : Overlay
}

@Composable
fun AppRoot(app: SwasthyaApp) {
    val profile by app.repo.profile.collectAsState()
    val p = profile
    if (p == null) {
        SetupScreen(app.repo)
    } else {
        MainShell(app, p)
    }
}

/** Starts the mesh service once permissions are in place; offers a launcher to ask for them. */
@Composable
fun rememberMeshStarter(app: SwasthyaApp): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (MeshPermissions.hasAll(ctx)) MeshService.start(ctx)
    }
    return {
        if (MeshPermissions.hasAll(ctx)) MeshService.start(ctx) else launcher.launch(MeshPermissions.toRequest())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(app: SwasthyaApp, profile: Profile) {
    val ctx = LocalContext.current
    val tabs = tabsFor(profile.role)
    var tab by rememberSaveable(profile.role) { mutableStateOf(tabs.first()) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val mesh by app.mesh.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val startMesh = rememberMeshStarter(app)

    // The whole point is to keep relaying, so start the mesh automatically when allowed.
    LaunchedEffect(profile.nodeId) {
        if (MeshPermissions.hasAll(ctx)) MeshService.start(ctx) else startMesh()
    }

    BackHandler(enabled = overlay != null) { overlay = null }

    val notify: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }

    when (val o = overlay) {
        is Overlay.Detail -> {
            ReferralDetailScreen(app, profile, o.id, onBack = { overlay = null }, notify = notify)
            return
        }
        Overlay.Settings -> {
            SettingsScreen(app, profile, onBack = { overlay = null })
            return
        }
        null -> Unit
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("SwasthyaLink", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${profile.displayName} · ${profile.role.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { overlay = Overlay.Settings }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                MeshBanner(mesh) { tab = Tab.NETWORK }
            }
        },
        bottomBar = {
            if (tabs.size > 1) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = t == tab,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val open: (String) -> Unit = { id -> overlay = Overlay.Detail(id) }
        val mod = Modifier.padding(pad)
        when (tab) {
            Tab.COMPOSE -> ComposeReferralScreen(app, profile, mod, onSaved = { id ->
                notify("Saved to outbox. It will move as soon as a device is in reach.")
                open(id)
            })
            Tab.OUTBOX -> OutboxScreen(app, profile, mod, open)
            Tab.REQUESTS -> RequestsScreen(app, profile, mod, open)
            Tab.RESOURCES -> ResourcesEditorScreen(app, profile, mod, notify)
            Tab.DISPATCH -> DispatchBoardScreen(app, profile, mod, open)
            Tab.FACILITIES -> FacilitiesBoardScreen(app, mod)
            Tab.NETWORK -> NetworkScreen(app, profile, mod, startMesh)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}
