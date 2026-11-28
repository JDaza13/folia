package app.folia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.folia.core.model.BusinessProfile
import app.folia.core.model.ThemePreset
import app.folia.core.session.Session
import app.folia.core.session.SessionManager
import app.folia.data.repository.BusinessProfileRepository
import app.folia.ui.employees.EmployeesScreen
import app.folia.ui.home.HomeScreen
import app.folia.ui.picker.PickerScreen
import app.folia.ui.settings.SettingsScreen
import app.folia.ui.theme.FoliaTheme
import app.folia.ui.theme.LocalTerms
import app.folia.ui.theme.resolve
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(
    profiles: BusinessProfileRepository,
    session: SessionManager,
) : ViewModel() {
    val profile: StateFlow<BusinessProfile?> = profiles.observe()
        .onEach { session.setAutoLockMinutes(it.autoLockMinutes) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val session: StateFlow<Session?> = session.current
}

// Routes. Locked graph: picker + employee management. Unlocked graph: the app itself.
@Serializable private data object PickerRoute
@Serializable private data object LockedEmployeesRoute
@Serializable private data object HomeRoute
@Serializable private data object EmployeesRoute
@Serializable private data object SettingsRoute

/**
 * The lock gate. With no session only the locked graph exists; when a session starts the
 * unlocked graph is created from scratch, and when it ends that graph (and every screen's
 * state in it) is thrown away. Nothing from one employee's session leaks into the next.
 */
@Composable
fun FoliaRoot(vm: RootViewModel = hiltViewModel()) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()

    FoliaTheme(preset = profile?.theme ?: ThemePreset.TEAL) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val loaded = profile ?: return@Box
            val active = session
            CompositionLocalProvider(LocalTerms provides loaded.terminology.resolve()) {
                if (active == null) {
                    LockedGraph()
                } else {
                    // Keyed by session: a new session always starts from a fresh graph.
                    key(active.startedAtMillis, active.employee.id) { UnlockedGraph() }
                }
            }
        }
    }
}

@Composable
private fun LockedGraph() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = PickerRoute) {
        composable<PickerRoute> {
            PickerScreen(onManageEmployees = { nav.navigate(LockedEmployeesRoute) })
        }
        composable<LockedEmployeesRoute> {
            EmployeesScreen(onBack = { nav.popBackStack() })
        }
    }
}

@Composable
private fun UnlockedGraph() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onEmployees = { nav.navigate(EmployeesRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<EmployeesRoute> { EmployeesScreen(onBack = { nav.popBackStack() }) }
        composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
