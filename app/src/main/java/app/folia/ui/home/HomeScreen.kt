package app.folia.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.BusinessProfile
import app.folia.core.session.LockReason
import app.folia.core.session.Session
import app.folia.core.session.SessionManager
import app.folia.data.repository.BusinessProfileRepository
import app.folia.ui.common.EmployeeAvatar
import app.folia.ui.theme.LocalTerms
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    profiles: BusinessProfileRepository,
    private val session: SessionManager,
) : ViewModel() {
    val profile: StateFlow<BusinessProfile> = profiles.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BusinessProfile())
    val current: StateFlow<Session?> = session.current

    fun lock() = session.lock(LockReason.MANUAL)
}

/**
 * Placeholder home for phase 1. Phase 2 replaces the body with the people list
 * (search, rows, "New ..." button) from the mockups.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onEmployees: () -> Unit,
    onSettings: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val session by vm.current.collectAsStateWithLifecycle()
    val employee = session?.employee ?: return
    val terms = LocalTerms.current
    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(profile.name.ifBlank { stringResource(R.string.app_name) }) },
                actions = {
                    // Current employee + lock: one tap returns to the picker.
                    TextButton(onClick = vm::lock) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmployeeAvatar(employee, size = 32.dp)
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = stringResource(R.string.home_lock, employee.name),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.home_menu))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_employees)) },
                            onClick = { menuOpen = false; onEmployees() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_settings)) },
                            onClick = { menuOpen = false; onSettings() },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
        ) {
            Text(terms.personMany, style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.home_empty, terms.personMany.lowercase()),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(R.string.home_coming_soon),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.home_signed_in, employee.name),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}
