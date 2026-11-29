package app.folia.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.Appearance
import app.folia.core.model.BusinessProfile
import app.folia.core.model.Terminology
import app.folia.core.model.ThemePreset
import app.folia.data.repository.BusinessProfileRepository
import app.folia.data.repository.ServiceRepository
import kotlinx.coroutines.flow.map
import app.folia.ui.common.LanguageChips
import app.folia.ui.common.SectionHeader
import app.folia.ui.theme.brand
import app.folia.ui.theme.labelRes
import app.folia.ui.theme.manyRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Business profile editor. Access to this screen will go through
 * AccessPolicy(MANAGE_SETTINGS) once permissions exist; today everyone may open it.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val profiles: BusinessProfileRepository,
    services: ServiceRepository,
) : ViewModel() {
    val activeServices: StateFlow<Int> = services.observeAll().map { all -> all.count { it.active } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val profile: StateFlow<BusinessProfile?> = profiles.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun update(transform: (BusinessProfile) -> BusinessProfile) {
        // NonCancellable: a save started while leaving the screen (or on auto-lock) must finish
        // even though this ViewModel is about to be cleared.
        viewModelScope.launch { withContext(NonCancellable) { profiles.update(transform) } }
    }

    fun setName(name: String) = update { it.copy(name = name.trim()) }
    fun setTheme(theme: ThemePreset) = update { it.copy(theme = theme) }
    fun setTerminology(t: Terminology) = update { it.copy(terminology = t) }
    fun setAutoLock(minutes: Int) = update { it.copy(autoLockMinutes = minutes) }
    fun setAppearance(a: Appearance) = update { it.copy(appearance = a) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onServices: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val activeServices by vm.activeServices.collectAsStateWithLifecycle()
    val loaded = profile ?: return
    val keyboard = LocalSoftwareKeyboardController.current

    // The name is saved when the field loses focus, on "done", or when leaving the screen.
    var name by rememberSaveable { mutableStateOf(loaded.name) }
    val latestName by rememberUpdatedState(name)
    DisposableEffect(Unit) { onDispose { vm.setName(latestName) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .widthIn(max = 640.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.settings_business_name)) },
                supportingText = { Text(stringResource(R.string.settings_business_name_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                // Save and hide the keyboard, but keep focus: clearing focus here moved it to the
                // Back button, and a hardware keyboard's Enter key-up then "clicked" it.
                keyboardActions = KeyboardActions(onDone = { vm.setName(name); keyboard?.hide() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (!it.isFocused) vm.setName(name) },
            )

            Setting(stringResource(R.string.settings_theme)) {
                ThemePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = loaded.theme == preset,
                        onClick = { vm.setTheme(preset) },
                        label = { Text(stringResource(preset.labelRes)) },
                        leadingIcon = {
                            Surface(shape = CircleShape, color = preset.brand.primary, modifier = Modifier.size(16.dp)) {}
                        },
                    )
                }
            }

            Setting(stringResource(R.string.settings_appearance)) {
                listOf(
                    Appearance.SYSTEM to R.string.appearance_system,
                    Appearance.LIGHT to R.string.appearance_light,
                    Appearance.DARK to R.string.appearance_dark,
                ).forEach { (a, label) ->
                    FilterChip(
                        selected = loaded.appearance == a,
                        onClick = { vm.setAppearance(a) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }

            Setting(stringResource(R.string.settings_terminology)) {
                Terminology.entries.forEach { t ->
                    FilterChip(
                        selected = loaded.terminology == t,
                        onClick = { vm.setTerminology(t) },
                        label = { Text(stringResource(t.manyRes)) },
                    )
                }
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.services_title)) },
                supportingContent = { Text(pluralStringResource(R.plurals.settings_services_summary, activeServices, activeServices)) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onServices),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_language))
                LanguageChips(includeSystem = true)
            }

            Setting(stringResource(R.string.settings_autolock)) {
                BusinessProfile.AUTO_LOCK_CHOICES.forEach { minutes ->
                    FilterChip(
                        selected = loaded.autoLockMinutes == minutes,
                        onClick = { vm.setAutoLock(minutes) },
                        label = { Text(stringResource(R.string.settings_minutes, minutes)) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Setting(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}
