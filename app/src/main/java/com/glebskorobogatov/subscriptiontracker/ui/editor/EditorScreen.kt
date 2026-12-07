package com.glebskorobogatov.subscriptiontracker.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.time.LocalDate
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, exitRequest: Int, userBackRequest: Int = 0,
    liveNotificationSequence: Long? = null, boundExitSequence: Long? = null,
    onSaved: (java.util.UUID) -> Unit = {}, onExitArmed: (Long?) -> Unit = {},
    onExitCancelled: () -> Unit = {}, onExitAbandoned: () -> Unit = {}, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogOpen by rememberSaveable { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.selectImage(uri)
    }
    fun applyBack(effects: List<EditorBackEffect>) {
        for (effect in effects) when (effect) {
            EditorBackEffect.CloseSheet -> { picker = null; catalogOpen = false }
            EditorBackEffect.ConfirmDirty -> {
                // Arm once, with the sequence captured when the exit was requested.
                if (!confirm) onExitArmed(liveNotificationSequence)
                confirm = true
            }
            EditorBackEffect.Leave -> { onExitAbandoned(); onBack() }
            EditorBackEffect.Ignore -> Unit
        }
    }
    fun backEffects(external: Boolean) = editorBackEffects(
        sheetOpen = picker != null || catalogOpen, external = external, saving = state.saving, dirty = state.dirty)
    BackHandler(enabled = picker == null && !catalogOpen) { applyBack(backEffects(external = false)) }
    var lastUserBack by remember { mutableIntStateOf(userBackRequest) }
    LaunchedEffect(userBackRequest) {
        if (lastUserBack == userBackRequest) return@LaunchedEffect
        lastUserBack = userBackRequest
        applyBack(backEffects(external = false))
    }
    var lastExit by remember { mutableIntStateOf(exitRequest) }
    LaunchedEffect(exitRequest, state.saving, state.done) {
        when (resolveEditorExit(exitRequest, lastExit, state.saving, state.done)) {
            EditorExitResolution.AlreadyHandled, EditorExitResolution.Pending -> Unit
            EditorExitResolution.SavedOwnsExit -> lastExit = exitRequest
            EditorExitResolution.Leave -> {
                lastExit = exitRequest
                applyBack(backEffects(external = true))
            }
        }
    }
    LaunchedEffect(state.done) { if (state.done) { onSaved(vm.savedSubscriptionId); onExitAbandoned(); onBack() } }
    if (confirm) EditorUnsavedDialog(
        onDiscard = { vm.discardImageDraft(); onExitAbandoned(); onBack() },
        onContinue = { confirm = false; onExitCancelled() },
        tag = "editor_exit_${boundExitSequence?.toString() ?: "unbound"}_live_${liveNotificationSequence?.toString() ?: "none"}")
    EditorForm(state, vm::change, vm::save, { vm.reload(false) }, { vm.reload() }, { applyBack(backEffects(external = false)) }, { picker = it },
        onRemoveImage = vm::removeImage, onPickCatalog = { catalogOpen = true }, onChangeFrequency = vm::changeFrequency,
        onFrequencyMode = vm::setFrequencyMode)
    if (catalogOpen) CatalogPickerDialog(state.catalogLogoId, { catalogOpen = false }, { catalogId ->
        vm.selectCatalog(catalogId)
        catalogOpen = false
    }, onPickImage = {
        catalogOpen = false
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    })
    picker?.let { key ->
        val allowed = if (key == "date") editorPaymentDateRange(state.fields, state.today) else null
        if (key == "date" && (allowed == null || calendarPickerDates(allowed).isEmpty())) {
            LaunchedEffect(key) { picker = null }
        } else {
            TrackerCalendarSheet(readDraftDate(state.fields[key]), editorDateFallback(state, key), { picker = null },
                allowedDates = allowed) { date -> vm.change(key, date.toString()) }
        }
    }
}

/** Presentation adapter: all validation, persistence and schedule commands stay in EditorViewModel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorForm(state: EditorState, onChange: (String, String) -> Unit, onSave: () -> Unit,
    onRetry: () -> Unit, onReload: () -> Unit, onExit: () -> Unit, onPickDate: (String) -> Unit,
    onRemoveImage: () -> Unit = {}, onPickCatalog: () -> Unit = {},
    onChangeFrequency: (String, String) -> Unit = { unit, count ->
        onChange("manual", "false"); onChange("unit", unit); onChange("count", count)
    },
    onFrequencyMode: (Boolean) -> Unit = {}) {
    val horizontal = trackerPageHorizontalPadding()
    val imeVisible = WindowInsets.isImeVisible
    val movingDates = remember { mutableStateMapOf<String, Boolean>() }
    val errorRequester = remember { BringIntoViewRequester() }
    val firstFieldError = state.errors.keys.firstOrNull()
    var saveAttempts by remember { mutableIntStateOf(0) }
    fun errorTarget(key: String) = if (state.error == null && firstFieldError == key) {
        Modifier.bringIntoViewRequester(errorRequester)
    } else Modifier
    LaunchedEffect(state.error, firstFieldError, saveAttempts) {
        if (state.error != null || firstFieldError != null) {
            withFrameNanos { }
            errorRequester.bringIntoView()
        }
    }
    val blocked = state.saving || state.importingImage || state.loading || state.conflict ||
        state.loadFailure || state.notFound || state.done
    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))) {
        Column(Modifier.fillMaxSize().imePadding().wrapContentWidth().widthIn(max = EditorPageMaxWidth).fillMaxWidth()
            .testTag("subscription_editor")) {
            if (state.loading) {
                Row(Modifier.padding(horizontal), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.editor_loading))
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontal)
                    .padding(top = TrackerDimensions.contentSpacing, bottom = TrackerDimensions.sectionSpacing),
                    verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                    state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.bringIntoViewRequester(errorRequester)
                            .semantics { liveRegion = LiveRegionMode.Polite }) }
                    if (state.loadFailure) TrackerPrimaryButton(stringResource(R.string.retry_loading), onRetry, Modifier.fillMaxWidth())
                    if (state.notFound) {
                        Text(stringResource(R.string.subscription_not_found))
                        TrackerSecondaryButton(stringResource(R.string.navigate_back), onExit)
                    } else {
                        if (state.conflict) TrackerPrimaryButton(stringResource(R.string.editor_reload), onReload, Modifier.fillMaxWidth())
                        fun value(key: String) = state.fields[key].orEmpty()
                        val enabled = !state.saving && !state.importingImage && !state.loadFailure
                        val manual = state.fields.manualPayment()
                        val paymentRange = editorPaymentDateRange(state.fields, state.today)
                        val paymentDate = readDraftDate(value("date"))
                        fun editable(key: String) = enabled && (state.scheduleEditable || key !in setOf("count", "date", "anchorDay", "start"))
                        @Composable fun field(key: String, label: Int) {
                            TrackerTextField(value(key), { onChange(key, it) }, stringResource(label),
                                modifier = errorTarget(key),
                                enabled = editable(key), errorMessage = state.errors[key]?.let { stringResource(it) },
                                inputModifier = EditorFieldVisibility(imeVisible).testTag("field_$key"),
                                keyboardOptions = KeyboardOptions(keyboardType = when (key) {
                                    "amount" -> KeyboardType.Decimal; "count", "anchorDay" -> KeyboardType.Number; else -> KeyboardType.Text
                                }),
                                suffix = if (key == "amount") {{ Text(stringResource(R.string.editor_ruble_suffix)) }} else null)
                        }
                        @Composable fun date(key: String, label: Int) {
                            TrackerDateField(
                                readDraftDate(value(key)), editorDateFallback(state, key), label, "field_$key",
                                "date_picker_$key", editable(key) && (key != "date" || paymentRange != null),
                                onChange = { onChange(key, it?.toString().orEmpty()) },
                                onOpenCalendar = { onPickDate(key) },
                                onMotion = { movingDates[key] = it },
                                optional = key == "start", error = state.errors[key]?.let { stringResource(it) },
                                allowedDates = paymentRange.takeIf { key == "date" },
                                animateCorrection = key == "date" && state.dateAdjusted,
                                errorModifier = errorTarget(key),
                            )
                        }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                            Box(Modifier.testTag("editor_icon"), contentAlignment = Alignment.Center) {
                                // The design system defines one icon size. The editor centers that 54 dp mark above the fields.
                                SubscriptionImage(value("name"), if (state.imageRemoved || state.catalogLogoId != null) null else state.logoAssetId,
                                    size = TrackerDimensions.logoSize, pendingId = state.pendingImageId, catalogId = state.catalogLogoId)
                            }
                            TrackerSecondaryButton(stringResource(R.string.editor_choose_catalog), onPickCatalog,
                                Modifier.testTag("editor_choose_catalog"), enabled = enabled)
                            if ((state.logoAssetId != null && !state.imageRemoved) || state.pendingImageId != null || state.catalogLogoId != null) {
                                TrackerSecondaryButton(stringResource(R.string.editor_remove_image), onRemoveImage, enabled = enabled)
                            }
                        }
                        field("name", R.string.editor_name)
                        field("label", R.string.editor_label)
                        field("amount", R.string.editor_amount)
                        Text(stringResource(R.string.editor_frequency), style = MaterialTheme.typography.labelLarge)
                        val preset = editorFrequencySelection(value("unit"), value("count"), state.customFrequency, manual)
                        val scheduleEnabled = enabled && state.scheduleEditable
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
                            verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                            EditorPeriodPreset.entries.forEach { choice ->
                                TrackerSelectedCapsule(stringResource(choice.label), preset == choice, {
                                    when (choice) {
                                        EditorPeriodPreset.MANUAL -> onChange("manual", "true")
                                        EditorPeriodPreset.CUSTOM -> if (preset != EditorPeriodPreset.CUSTOM) {
                                            onFrequencyMode(true)
                                            onChangeFrequency(choice.unit, choice.count)
                                        }
                                        else -> {
                                            onFrequencyMode(false)
                                            onChangeFrequency(choice.unit, choice.count)
                                        }
                                    }
                                }, Modifier.testTag(choice.tag), enabled = scheduleEnabled)
                            }
                        }
                        if (preset == EditorPeriodPreset.CUSTOM) {
                            TrackerTextField(value("count"), {
                                onFrequencyMode(true)
                                onChange("count", it)
                            }, stringResource(R.string.editor_custom_count), enabled = editable("count"),
                                modifier = errorTarget("count"),
                                errorMessage = state.errors["count"]?.let { stringResource(it) },
                                inputModifier = EditorFieldVisibility(imeVisible).testTag("field_count"),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
                                verticalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing)) {
                                listOf("DAY" to R.string.editor_unit_day, "WEEK" to R.string.editor_unit_week,
                                    "MONTH" to R.string.editor_unit_month, "YEAR" to R.string.editor_unit_year).forEach { (unit, label) ->
                                    TrackerSelectedCapsule(stringResource(label), value("unit") == unit, {
                                        onFrequencyMode(true)
                                        onChange("unit", unit)
                                    }, Modifier.testTag("frequency_unit_$unit"), enabled = scheduleEnabled)
                                }
                            }
                        }
                        date("date", R.string.editor_date)
                        if (state.dateAdjusted) Text(stringResource(R.string.billing_date_adjusted),
                            color = TrackerDesign.colors.textSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (state.scheduleEditable && paymentRange != null && paymentDate != null &&
                            paymentDate !in calendarPickerDates(paymentRange)) {
                            val message = if (manual && paymentDate < state.today) R.string.manual_payment_update_due
                                else R.string.billing_repair_date
                            Text(stringResource(message), color = TrackerDesign.colors.textSecondary)
                        }
                        if (state.fields["displayedDue"] == "" && value("date").isBlank())
                            Text(stringResource(R.string.projection_calendar_error), color = TrackerDesign.colors.error)
                        if (!state.scheduleEditable) Text(stringResource(R.string.editor_restore_schedule), color = TrackerDesign.colors.textSecondary)
                        Text(stringResource(if (manual) R.string.billing_manual_explanation else R.string.editor_series),
                            color = TrackerDesign.colors.textSecondary)
                        if (!manual) {
                            var expanded by rememberSaveable { mutableStateOf(false) }
                            val open = editorExtraVisible(expanded, state.errors)
                            val expandedState = stringResource(if (open) R.string.ui_expanded else R.string.ui_collapsed)
                            TrackerSecondaryButton(stringResource(R.string.editor_extra), { expanded = !expanded },
                                Modifier.testTag("editor_extra").semantics { stateDescription = expandedState })
                            if (open) {
                                field("anchorDay", R.string.editor_anchor_day)
                                date("start", R.string.editor_start)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(TrackerDimensions.itemSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (imeVisible) EditorBackControl(onExit, Modifier.testTag("editor_ime_back"))
                            TrackerPrimaryButton(
                                stringResource(if (state.saving) R.string.editor_saving else R.string.editor_save),
                                onClick = { saveAttempts++; onSave() },
                                modifier = Modifier.weight(1f).testTag("editor_save"),
                                enabled = !blocked && movingDates.values.none { it },
                                loading = state.saving,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun editorDateFallback(state: EditorState, key: String): LocalDate {
    val selected = readDraftDate(state.fields["date"])
    return if (key == "start") selected?.takeIf { it > LocalDate.MIN }?.minusDays(1)?.coerceAtMost(state.today) ?: state.today
    else selected ?: state.today
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorFieldVisibility(imeVisible: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    LaunchedEffect(focused, imeVisible, ime, target, density) {
        if (focused && imeVisible) {
            snapshotFlow { ime.getBottom(density) >= target.getBottom(density) }.first { it }
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return Modifier.onFocusChanged { focused = it.hasFocus }.bringIntoViewRequester(requester)
}
