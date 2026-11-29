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
import app.folia.ui.sessions.SessionEditScreen
import app.folia.ui.settings.ServicesScreen
import app.folia.ui.people.PersonEditScreen
import app.folia.ui.people.PersonProfileScreen
import app.folia.ui.picker.PickerScreen
import app.folia.ui.settings.SettingsScreen
import app.folia.ui.theme.FoliaTheme
import app.folia.core.model.Appearance
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
@Serializable private data object ServicesRoute
@Serializable private data class PersonRoute(val id: Long)
/** [id] = 0 creates a new person. ViewModels read the "id" argument by name. */
@Serializable private data class PersonEditRoute(val id: Long = 0L)
/** [sessionId] = 0 starts a new session (or resumes the employee's draft); [camera] opens the camera first. */
@Serializable private data class SessionEditRoute(val personId: Long, val sessionId: Long = 0L, val camera: Boolean = false)

/** Set on the home entry by the profile after a delete, so home can offer "Undo". */
private const val DELETED_PERSON_KEY = "deleted_person"

/**
 * The lock gate. With no session only the locked graph exists; when a session starts the
 * unlocked graph is created from scratch, and when it ends that graph (and every screen's
 * state in it) is thrown away. Nothing from one employee's session leaks into the next.
 */
@Composable
fun FoliaRoot(vm: RootViewModel = hiltViewModel()) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()

    val dark = (profile?.appearance ?: Appearance.SYSTEM).isDark(isSystemInDarkTheme())
    SystemBarIcons(dark)
    FoliaTheme(preset = profile?.theme ?: ThemePreset.TEAL, dark = dark) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val loaded = profile ?: return@Box
            val active = session
            // Text outside a Scaffold/Surface (e.g. the lock screen) takes the theme's ink, not black.
            CompositionLocalProvider(
                LocalTerms provides loaded.terminology.resolve(),
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            ) {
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
        composable<HomeRoute> { entry ->
            val deleted by entry.savedStateHandle.getStateFlow<Long?>(DELETED_PERSON_KEY, null)
                .collectAsStateWithLifecycle()
            HomeScreen(
                onEmployees = { nav.navigate(EmployeesRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
                onNewPerson = { nav.navigate(PersonEditRoute()) },
                onOpenPerson = { id -> nav.navigate(PersonRoute(id)) },
                deletedPersonId = deleted,
                onDeletedPersonHandled = { entry.savedStateHandle[DELETED_PERSON_KEY] = null },
            )
        }
        composable<EmployeesRoute> { EmployeesScreen(onBack = { nav.popBackStack() }) }
        composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }, onServices = { nav.navigate(ServicesRoute) }) }
        composable<ServicesRoute> { ServicesScreen(onBack = { nav.popBackStack() }) }
        composable<PersonRoute> {
            PersonProfileScreen(
                onBack = { nav.popBackStack() },
                onEdit = { id -> nav.navigate(PersonEditRoute(id)) },
                onNewSession = { personId, camera -> nav.navigate(SessionEditRoute(personId, camera = camera)) },
                onOpenSession = { personId, sessionId -> nav.navigate(SessionEditRoute(personId, sessionId)) },
                onDeleted = { id ->
                    nav.getBackStackEntry<HomeRoute>().savedStateHandle[DELETED_PERSON_KEY] = id
                    nav.popBackStack<HomeRoute>(inclusive = false)
                },
            )
        }
        composable<SessionEditRoute> { SessionEditScreen(onClose = { nav.popBackStack() }) }
        composable<PersonEditRoute> {
            PersonEditScreen(
                onClose = { nav.popBackStack() },
                onSaved = { id, wasNew ->
                    if (wasNew) {
                        // Land on the new profile; back from there returns to the list.
                        nav.navigate(PersonRoute(id)) { popUpTo<PersonEditRoute> { inclusive = true } }
                    } else {
                        nav.popBackStack()
                    }
                },
            )
        }
    }
}

/**
 * Status and navigation bar icons follow the app's appearance (which can differ from the
 * device's): light icons on the dark theme, dark icons on the light one.
 */
@Composable
private fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
