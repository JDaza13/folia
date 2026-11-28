package app.folia.ui.picker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.Employee
import app.folia.core.security.EmployeeVerifier
import app.folia.core.security.VerificationInput
import app.folia.core.security.VerificationRequirement
import app.folia.core.session.SessionManager
import app.folia.data.repository.ActivityLogger
import app.folia.data.repository.BusinessProfileRepository
import app.folia.data.repository.EmployeeRepository
import app.folia.ui.common.EmployeeAvatar
import app.folia.ui.common.LanguageChips
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PickerState(
    val loading: Boolean = true,
    val businessName: String = "",
    val employees: List<Employee> = emptyList(),
)

@HiltViewModel
class PickerViewModel @Inject constructor(
    employees: EmployeeRepository,
    profiles: BusinessProfileRepository,
    private val verifier: EmployeeVerifier,
    private val session: SessionManager,
    private val log: ActivityLogger,
) : ViewModel() {

    val state: StateFlow<PickerState> = combine(employees.observeAll(), profiles.observe()) { list, profile ->
        PickerState(loading = false, businessName = profile.name, employees = list.filter { it.active })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerState())

    /** Employee waiting for a PIN, if the verifier asked for one. */
    private val _pinFor = MutableStateFlow<Employee?>(null)
    val pinFor: StateFlow<Employee?> = _pinFor.asStateFlow()

    private val _pinError = MutableStateFlow(false)
    val pinError: StateFlow<Boolean> = _pinError.asStateFlow()

    fun pick(employee: Employee) {
        when (verifier.requirementFor(employee)) {
            VerificationRequirement.None -> verifyAndStart(employee, VerificationInput.None)
            VerificationRequirement.Pin -> {
                _pinError.value = false
                _pinFor.value = employee
            }
        }
    }

    fun submitPin(pin: String) {
        val employee = _pinFor.value ?: return
        verifyAndStart(employee, VerificationInput.Pin(pin))
    }

    fun dismissPin() {
        _pinFor.value = null
        _pinError.value = false
    }

    private fun verifyAndStart(employee: Employee, input: VerificationInput) {
        viewModelScope.launch {
            if (verifier.verify(employee, input)) {
                _pinFor.value = null
                session.start(employee)
                log.log(ActivityLogger.Action.SESSION_START, ActivityLogger.Entity.EMPLOYEE, employee.id)
            } else {
                _pinError.value = true
            }
        }
    }
}

@Composable
fun PickerScreen(onManageEmployees: () -> Unit, vm: PickerViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val pinFor by vm.pinFor.collectAsStateWithLifecycle()
    val pinError by vm.pinError.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(
                text = state.businessName.ifBlank { stringResource(R.string.app_name) } + " · " + stringResource(R.string.picker_locked),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LanguageChips(includeSystem = false)
        }

        if (!state.loading && state.employees.isEmpty()) {
            EmptyPicker(onManageEmployees)
            return@Column
        }

        Text(
            stringResource(R.string.picker_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            stringResource(R.string.picker_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
        )

        // Adaptive: 2 columns on a phone, more on a tablet.
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(state.employees, key = { it.id }) { employee ->
                EmployeeTile(employee) { vm.pick(employee) }
            }
        }

        TextButton(onClick = onManageEmployees, modifier = Modifier.padding(top = 8.dp)) {
            Icon(Icons.Filled.Person, contentDescription = null)
            Text(stringResource(R.string.picker_manage), modifier = Modifier.padding(start = 8.dp))
        }
    }

    pinFor?.let { employee ->
        PinDialog(
            employee = employee,
            error = pinError,
            onSubmit = vm::submitPin,
            onDismiss = vm::dismissPin,
        )
    }
}

@Composable
private fun EmployeeTile(employee: Employee, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp),
        ) {
            EmployeeAvatar(employee, size = 56.dp)
            Text(
                employee.name,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (employee.role.isNotBlank()) {
                Text(
                    employee.role,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyPicker(onAdd: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(stringResource(R.string.picker_empty_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.picker_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp).widthIn(max = 360.dp),
        )
        Button(onClick = onAdd) { Text(stringResource(R.string.picker_empty_action)) }
        Spacer(Modifier.height(48.dp))
    }
}

/** Only shown when the bound [EmployeeVerifier] requires a PIN (not the case today). */
@Composable
private fun PinDialog(employee: Employee, error: Boolean, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember(employee.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { EmployeeAvatar(employee, size = 48.dp) },
        title = { Text(stringResource(R.string.pin_title)) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { value -> pin = value.filter(Char::isDigit).take(8) },
                label = { Text(stringResource(R.string.pin_label)) },
                isError = error,
                supportingText = { if (error) Text(stringResource(R.string.pin_wrong)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(pin) }, enabled = pin.length >= 4) {
                Text(stringResource(R.string.action_continue))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
