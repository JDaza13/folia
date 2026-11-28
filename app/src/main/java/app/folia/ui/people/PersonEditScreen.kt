package app.folia.ui.people

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.BLOOD_TYPES
import app.folia.core.model.Gender
import app.folia.core.model.IdTypes
import app.folia.core.model.PersonDraft
import app.folia.core.model.PersonField
import app.folia.core.model.StoredPhoto
import app.folia.core.model.ageOn
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.PersonRepository
import app.folia.data.repository.SavePersonResult
import app.folia.ui.common.SectionHeader
import app.folia.ui.photos.AvatarEditor
import app.folia.ui.theme.LocalTerms
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** What the screen should do after a save attempt. */
sealed interface EditOutcome {
    data class Saved(val id: Long, val wasNew: Boolean) : EditOutcome
    data object NotAllowed : EditOutcome
    data object Gone : EditOutcome
}

@HiltViewModel
class PersonEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val people: PersonRepository,
    private val session: SessionManager,
    private val policy: AccessPolicy,
    private val photos: PhotoStore,
) : ViewModel() {
    /** Avatar photos encrypted on this screen and not (yet) saved; discarded when it closes. */
    private val unsavedPhotos = mutableSetOf<String>()

    fun setPhoto(stored: StoredPhoto?) {
        stored?.let { unsavedPhotos += it.fileName }
        update { it.copy(photoFile = stored?.fileName) }
    }

    override fun onCleared() {
        unsavedPhotos.forEach(photos::discard)
    }

    /** 0 = new person (see PersonEditRoute). */
    private val personId: Long = savedState.get<Long>("id") ?: 0L
    private var original: PersonDraft? = if (personId == 0L) PersonDraft() else null

    var draft by mutableStateOf(PersonDraft(id = personId)); private set
    var loaded by mutableStateOf(personId == 0L); private set
    var triedSave by mutableStateOf(false); private set
    var duplicateId by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set

    val actorName: String = session.currentEmployee?.name.orEmpty()

    private val _outcomes = MutableSharedFlow<EditOutcome>(extraBufferCapacity = 1)
    val outcomes: SharedFlow<EditOutcome> = _outcomes.asSharedFlow()

    init {
        if (personId != 0L) {
            viewModelScope.launch {
                val person = people.get(personId)
                if (person == null) _outcomes.emit(EditOutcome.Gone)
                else { draft = PersonDraft.from(person); original = draft; loaded = true }
            }
        }
    }

    val isDirty: Boolean get() = loaded && draft != original

    fun update(transform: (PersonDraft) -> PersonDraft) {
        val next = transform(draft)
        if (next.idNumber != draft.idNumber) duplicateId = false
        draft = next
    }

    fun errors(today: LocalDate): Set<PersonField> = if (triedSave) draft.validate(today) else emptySet()

    fun save() {
        if (saving || !loaded) return
        triedSave = true
        if (draft.validate(LocalDate.now()).isNotEmpty()) return
        val permission = if (draft.isNew) Permission.CREATE_RECORDS else Permission.EDIT_RECORDS
        if (!policy.can(session.currentEmployee, permission)) { _outcomes.tryEmit(EditOutcome.NotAllowed); return }
        saving = true
        viewModelScope.launch {
            when (val result = people.save(draft)) {
                is SavePersonResult.Saved -> {
                    draft.photoFile?.let(unsavedPhotos::remove)
                    original = draft
                    _outcomes.emit(EditOutcome.Saved(result.id, wasNew = draft.isNew))
                }
                is SavePersonResult.DuplicateId -> duplicateId = true
                SavePersonResult.NotFound -> _outcomes.emit(EditOutcome.Gone)
                // The app locked mid-save; this whole screen is being discarded anyway.
                SavePersonResult.NoSession -> Unit
            }
            saving = false
        }
    }
}

/** New / edit person. Same form for both; [onSaved] gets the id and whether it was new. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonEditScreen(
    onClose: () -> Unit,
    onSaved: (id: Long, wasNew: Boolean) -> Unit,
    vm: PersonEditViewModel = hiltViewModel(),
) {
    val terms = LocalTerms.current
    val person = terms.personOne.lowercase()
    val draft = vm.draft
    val today = LocalDate.now()
    val errors = vm.errors(today)
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.outcomes.collect { outcome ->
            when (outcome) {
                is EditOutcome.Saved -> onSaved(outcome.id, outcome.wasNew)
                EditOutcome.NotAllowed -> snackbar.showSnackbar(context.getString(R.string.employees_no_permission))
                EditOutcome.Gone -> onClose()
            }
        }
    }

    val requestClose = { if (vm.isDirty) confirmDiscard = true else onClose() }
    BackHandler(enabled = vm.isDirty) { confirmDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (draft.isNew) stringResource(R.string.people_new, person)
                        else stringResource(R.string.person_edit_title, person),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    TextButton(onClick = vm::save, enabled = vm.loaded && !vm.saving) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                AvatarEditor(
                    photoFile = draft.photoFile,
                    initials = listOf(draft.firstName, draft.lastName).mapNotNull { it.trim().firstOrNull() }.joinToString("").uppercase(),
                    colorIndex = draft.id.toInt(),
                    onChange = vm::setPhoto,
                )
                SectionHeader(stringResource(R.string.person_section_required), Modifier.padding(top = 8.dp))
                TextInput(
                    value = draft.firstName,
                    onChange = { v -> vm.update { it.copy(firstName = v) } },
                    label = required(stringResource(R.string.person_first_name)),
                    error = errorText(PersonField.FIRST_NAME in errors),
                )
                TextInput(
                    value = draft.lastName,
                    onChange = { v -> vm.update { it.copy(lastName = v) } },
                    label = required(stringResource(R.string.person_last_name)),
                    error = errorText(PersonField.LAST_NAME in errors),
                )

                Text(required(stringResource(R.string.person_gender)), style = MaterialTheme.typography.bodyMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Gender.entries.forEachIndexed { index, g ->
                        SegmentedButton(
                            selected = draft.gender == g,
                            onClick = { vm.update { it.copy(gender = g) } },
                            shape = SegmentedButtonDefaults.itemShape(index, Gender.entries.size),
                        ) { Text(genderLabel(g)) }
                    }
                }
                if (PersonField.GENDER in errors) ErrorLine(stringResource(R.string.person_error_required))

                BirthDateField(
                    value = draft.birthDate,
                    today = today,
                    error = when {
                        PersonField.BIRTH_DATE !in errors -> null
                        draft.birthDate == null -> stringResource(R.string.person_error_required)
                        else -> stringResource(R.string.person_error_future_date)
                    },
                    onPick = { pickDate = true },
                )

                Text(stringResource(R.string.person_id_type), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IdTypes.DEFAULT.forEach { code ->
                        FilterChip(
                            selected = draft.idType == code,
                            // Tapping the selected type again clears it (the type is optional).
                            onClick = { vm.update { it.copy(idType = if (it.idType == code) null else code) } },
                            label = { Text(idTypeLabel(code)) },
                        )
                    }
                }
                TextInput(
                    value = draft.idNumber,
                    onChange = { v -> vm.update { it.copy(idNumber = v) } },
                    label = required(stringResource(R.string.person_id_number)),
                    error = when {
                        PersonField.ID_NUMBER in errors -> stringResource(R.string.person_error_required)
                        vm.duplicateId -> stringResource(R.string.person_error_duplicate_id, person)
                        else -> null
                    },
                    capitalization = KeyboardCapitalization.Characters,
                )

                SectionHeader(stringResource(R.string.person_section_optional), Modifier.padding(top = 12.dp))
                TextInput(
                    value = draft.phone,
                    onChange = { v -> vm.update { it.copy(phone = v) } },
                    label = stringResource(R.string.person_phone),
                    keyboardType = KeyboardType.Phone,
                )

                Text(stringResource(R.string.person_blood_type), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BLOOD_TYPES.forEach { type ->
                        FilterChip(
                            selected = draft.bloodType == type,
                            onClick = { vm.update { it.copy(bloodType = if (it.bloodType == type) null else type) } },
                            label = { Text(type) },
                        )
                    }
                }

                AllergiesInput(
                    allergies = draft.allergies,
                    onAdd = { text -> vm.update { it.withAllergy(text) } },
                    onRemove = { a -> vm.update { it.copy(allergies = it.allergies - a) } },
                )

                Text(stringResource(R.string.person_emergency), style = MaterialTheme.typography.bodyMedium)
                TextInput(
                    value = draft.emergencyName,
                    onChange = { v -> vm.update { it.copy(emergencyName = v) } },
                    label = stringResource(R.string.person_emergency_name),
                )
                TextInput(
                    value = draft.emergencyPhone,
                    onChange = { v -> vm.update { it.copy(emergencyPhone = v) } },
                    label = stringResource(R.string.person_emergency_phone),
                    keyboardType = KeyboardType.Phone,
                )
                OutlinedTextField(
                    value = draft.pinnedRemark,
                    onValueChange = { v -> vm.update { it.copy(pinnedRemark = v) } },
                    label = { Text(stringResource(R.string.person_pinned_remark)) },
                    supportingText = { Text(stringResource(R.string.person_pinned_remark_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    stringResource(R.string.person_required_hint) + "\n" +
                        stringResource(R.string.person_saved_as, vm.actorName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Button(
                    onClick = vm::save,
                    enabled = !vm.saving,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(stringResource(R.string.action_save)) }
            }
        }
    }

    if (pickDate) {
        BirthDatePicker(
            initial = draft.birthDate,
            today = today,
            onDismiss = { pickDate = false },
            onPicked = { date -> vm.update { it.copy(birthDate = date) }; pickDate = false },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.person_discard_title)) },
            text = { Text(stringResource(R.string.person_discard_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onClose() }) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_keep_editing)) }
            },
        )
    }
}

private fun required(label: String) = "$label *"

@Composable
private fun errorText(show: Boolean): String? = if (show) stringResource(R.string.person_error_required) else null

@Composable
private fun ErrorLine(text: String) =
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

@Composable
private fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboardType == KeyboardType.Text) capitalization else KeyboardCapitalization.None,
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Read-only field that opens the date picker; shows the computed age underneath. */
@Composable
private fun BirthDateField(value: LocalDate?, today: LocalDate, error: String?, onPick: () -> Unit) {
    val formatter = rememberDateFormatter()
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Release) onPick() }
    }
    val age = value?.let { ageOn(it, today) }
    OutlinedTextField(
        value = value?.let(formatter::format).orEmpty(),
        onValueChange = {},
        readOnly = true,
        label = { Text(required(stringResource(R.string.person_birth_date))) },
        trailingIcon = {
            IconButton(onClick = onPick) {
                Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.person_pick_date))
            }
        },
        isError = error != null,
        supportingText = when {
            error != null -> { { Text(error) } }
            age != null -> { { Text(pluralStringResource(R.plurals.person_age_years, age, age)) } }
            else -> null
        },
        interactionSource = interaction,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthDatePicker(initial: LocalDate?, today: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val todayUtc = today.toEpochDay() * DAY_MS
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.let { it.toEpochDay() * DAY_MS },
        yearRange = 1900..today.year,
        // Typing a birth date is faster than scrolling back decades.
        initialDisplayMode = DisplayMode.Input,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    // The picker works in UTC midnight millis.
                    state.selectedDateMillis?.let { onPicked(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) } ?: onDismiss()
                },
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllergiesInput(allergies: List<String>, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val add = { onAdd(input); input = "" }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.person_allergies), style = MaterialTheme.typography.bodyMedium)
        if (allergies.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allergies.forEach { a ->
                    InputChip(
                        selected = false,
                        onClick = { onRemove(a) },
                        label = { Text(a) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.person_allergy_remove, a),
                                modifier = Modifier.size(InputChipDefaults.IconSize),
                            )
                        },
                        colors = InputChipDefaults.inputChipColors(
                            containerColor = AllergyChipBackground,
                            labelColor = AllergyChipText,
                            trailingIconColor = AllergyChipText,
                        ),
                        border = null,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.person_allergy_add)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                // Add and stay in the field so several can be typed in a row.
                keyboardActions = KeyboardActions(onDone = { if (input.isBlank()) keyboard?.hide() else add() }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = add, enabled = input.isNotBlank()) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add))
            }
        }
    }
}

private const val DAY_MS = 86_400_000L
