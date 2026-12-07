package com.glebskorobogatov.subscriptiontracker.ui.details

import androidx.lifecycle.*
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.data.integration.SubscriptionDetails as Detail
import com.glebskorobogatov.subscriptiontracker.data.integration.calculationOrNull
import com.glebskorobogatov.subscriptiontracker.data.lifecycle.CancellationDateChanged
import com.glebskorobogatov.subscriptiontracker.data.lifecycle.LifecycleConflict
import com.glebskorobogatov.subscriptiontracker.data.room.SubscriptionEntity
import com.glebskorobogatov.subscriptiontracker.data.mapping.SubscriptionSnapshot
import com.glebskorobogatov.subscriptiontracker.domain.lifecycle.*
import com.glebskorobogatov.subscriptiontracker.domain.subscription.*
import com.glebskorobogatov.subscriptiontracker.domain.model.*
import com.glebskorobogatov.subscriptiontracker.ui.subscriptions.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class DetailsPhase { Loading, Content, NotFound, Error, OperationInProgress }
enum class DetailsAction { Disable, Archive, Reactivate, Delete }
data class DetailsUiState(val today: LocalDate = LocalDate.now(), val phase: DetailsPhase = DetailsPhase.Loading, val data: Detail? = null,
    val error: Int? = null, val action: DetailsAction? = null, val fields: Map<String,String> = emptyMap(),
    val frozen: Boolean = false, val conflicted: Boolean = false, val deleted: Boolean = false,
    val archived: Boolean = false, val customFrequency: Boolean? = null, val completedActionFeedback: Int? = null) {
    val manualReactivation: Boolean get() = fields["unit"] == MANUAL_REACTIVATION
    val reactivationDateRange: ClosedRange<LocalDate>? get() = reactivationRange(fields, today)

    val cancellationReview: CancellationReview? get() {
        if (frozen && fields.containsKey("reviewedEnd")) {
            return CancellationReview(fields["reviewedEnd"]?.takeIf(String::isNotEmpty)?.let(LocalDate::parse))
        }
        return data?.takeIf { it.subscription.state == SubscriptionState.ACTIVE && !it.calendarError }
            ?.let { CancellationReview(it.period.due) }
    }
}

private const val MANUAL_REACTIVATION = "MANUAL"

private fun reactivationFrequency(fields: Map<String, String>): Frequency? {
    val unit = FrequencyUnit.entries.firstOrNull { it.name == fields["unit"] } ?: return null
    val count = fields["count"]?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return Frequency(unit, count)
}

private fun reactivationRange(fields: Map<String, String>, today: LocalDate): ClosedRange<LocalDate>? =
    if (fields["unit"] == MANUAL_REACTIVATION) paymentDateRange(today, null)
    else reactivationFrequency(fields)?.let { paymentDateRange(today, it) }

class DetailsViewModel(private val saved: SavedStateHandle, private val owner: SubscriptionsViewModel,
    private val id: UUID) : ViewModel() {
    private fun restored(): DetailsUiState {
        val action = DetailsAction.entries.firstOrNull { it.name == saved.get<String>("action") }
        val valid = action != null && runCatching { expected().id == id }.getOrDefault(false)
        saved.remove<String>("operation") // Former payment receipt identity has no consumer.
        if (!valid) {
            clearSavedDraft()
            return DetailsUiState()
        }
        val legacyFields = saved.get<HashMap<String,String>>("fields").orEmpty()
        val fields = legacyFields.filterKeys { it in setOf("date", "unit", "count", "amount", "anchorDay", "reviewedEnd") }
            .filter { (key, value) -> key != "reviewedEnd" || value.isEmpty() || runCatching { LocalDate.parse(value) }.isSuccess }
        saved["fields"] = HashMap(fields)
        val custom = if (action == DetailsAction.Reactivate) saved.get<Boolean>("frequencyCustom") else null
        if (custom == null) saved.remove<Boolean>("frequencyCustom")
        return DetailsUiState(action = action, fields = fields, frozen = saved["sent"] ?: false, customFrequency = custom)
    }
    private val mutable = MutableStateFlow(restored())
    val state = mutable.asStateFlow()

    internal fun takeOperationFeedback(): Int? {
        val current = mutable.value
        val feedback = current.completedActionFeedback ?: return null
        mutable.value = current.copy(completedActionFeedback = null)
        return feedback
    }
    private var reader: Job? = null
    private var operation: Job? = null
    init { refresh(discard = false) }
    override fun onCleared() { reader?.cancel(); operation?.cancel() }
    fun refresh() = refresh(discard = true)
    private fun refresh(discard: Boolean) {
        if (state.value.phase == DetailsPhase.OperationInProgress) return
        // Explicit refresh can abandon an uncertain non-payment draft and read authoritative state.
        if (discard && (state.value.conflicted || state.value.frozen)) clearDraft()
        if (owner.state.value is SubscriptionsUiState.Error) owner.retry()
        reader?.cancel()
        reader = owner.viewModelScope.launch {
            mutable.value = state.value.copy(phase = DetailsPhase.Loading, error = null)
            try {
                check(owner.state.first { it !is SubscriptionsUiState.Loading }.let { it !is SubscriptionsUiState.Error && it !is SubscriptionsUiState.StorageBlocked })
                combine(owner.details(id), owner.todayChanges(), ::Pair).collect { (detail, today) ->
                    mutable.value = state.value.copy(data = detail,today = today,
                        phase = if (state.value.phase == DetailsPhase.OperationInProgress) DetailsPhase.OperationInProgress
                            else if (detail == null) DetailsPhase.NotFound else DetailsPhase.Content)
                    if (state.value.action == DetailsAction.Reactivate && !state.value.frozen) updateReactivationDate(state.value.fields)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // A failed observer must not release the navigation or duplicate-submit guard before the write returns.
                val current = state.value
                if (current.phase != DetailsPhase.OperationInProgress) {
                    mutable.value = current.copy(phase = DetailsPhase.Error, error = R.string.details_load_error)
                }
            }
        }
    }
    private fun allowed(row: SubscriptionEntity, action: DetailsAction): Boolean = when (action) {
        DetailsAction.Disable -> row.state == SubscriptionState.ACTIVE
        DetailsAction.Archive -> row.state != SubscriptionState.ARCHIVED
        DetailsAction.Reactivate -> row.state != SubscriptionState.ACTIVE
        DetailsAction.Delete -> true
    }
    fun open(action: DetailsAction) {
        if (state.value.phase != DetailsPhase.Content || state.value.action != null) return
        val row = state.value.data?.subscription ?: return
        if (!allowed(row, action)) return
        val today = owner.today()
        val manualDate = row.manualPaymentDate
        val fields = hashMapOf("amount" to RubPrice(row.priceMinor).format(),
            "date" to (manualDate?.takeUnless { it < today } ?: today).toString(),
            "unit" to (if (manualDate == null) row.intervalUnit.name else MANUAL_REACTIVATION),
            "count" to row.intervalCount.toString())
        saved["snapshot"] = SubscriptionSnapshot.snapshot(row)
        owner.activeDatasetId()?.let { saved["generation"] = it.toString() }
        saved["fields"] = fields; saved["action"] = action.name
        saved.remove<Boolean>("frequencyCustom")
        mutable.value = state.value.copy(action = action,fields = fields,error = null,conflicted = false,customFrequency = null)
    }
    /** Presentation only. Custom editing stays on «Другая» until a preset capsule is chosen. */
    fun setFrequencyMode(custom: Boolean) {
        if (state.value.action != DetailsAction.Reactivate || state.value.frozen || state.value.phase == DetailsPhase.OperationInProgress) return
        if (saved.get<Boolean>("frequencyCustom") == custom && state.value.customFrequency == custom) return
        saved["frequencyCustom"] = custom
        mutable.value = state.value.copy(customFrequency = custom)
    }
    /** One observation for a preset or custom pair. The lifecycle command is still built at submit. */
    fun changeFrequency(unit: String, count: String) {
        if (state.value.action != DetailsAction.Reactivate || state.value.frozen || state.value.phase == DetailsPhase.OperationInProgress) return
        val fields = if (unit == MANUAL_REACTIVATION) {
            state.value.fields + ("unit" to unit) - "anchorDay"
        } else {
            if (FrequencyUnit.entries.none { it.name == unit }) return
            val parsed = count.toIntOrNull()?.takeIf { it > 0 } ?: return
            state.value.fields + ("unit" to unit) + ("count" to parsed.toString())
        }
        updateReactivationDate(fields, clearError = true)
    }
    fun change(key: String, value: String) {
        if (key !in setOf("date", "unit", "count", "amount", "anchorDay") || state.value.action != DetailsAction.Reactivate || state.value.frozen || state.value.phase == DetailsPhase.OperationInProgress) return
        updateReactivationDate(state.value.fields + (key to value), clearError = true)
    }

    private fun updateReactivationDate(fields: Map<String, String>, clearError: Boolean = false) {
        val state = state.value
        val date = fields["date"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val range = reactivationRange(fields, state.today)
        val corrected = date?.let { selected -> range?.let { selected.coerceIn(it) } }
        val changed = corrected != null && date != corrected
        val updated = if (changed) fields + ("date" to corrected.toString()) else fields
        if (updated != state.fields || clearError) {
            saved["fields"] = HashMap(updated)
            mutable.value = state.copy(fields = updated, error = when {
                changed -> R.string.billing_date_adjusted
                clearError -> null
                else -> state.error
            })
        }
    }
    private fun expected() = SubscriptionSnapshot.row(requireNotNull(saved.get<ArrayList<String>>("snapshot")))
    fun dismiss() {
        if (state.value.phase == DetailsPhase.OperationInProgress) return
        if (state.value.frozen) { mutable.value = state.value.copy(error = R.string.details_retry_same); return }
        clearDraft()
    }
    private fun clearSavedDraft() {
        listOf("action","fields","snapshot","sent","operation","generation","frequencyCustom").forEach { saved.remove<Any>(it) }
    }
    private fun clearDraft() {
        clearSavedDraft()
        mutable.value = state.value.copy(action = null,fields = emptyMap(),frozen = false,conflicted = false,error = null,customFrequency = null)
    }
    fun submit() = submit(null)

    fun submitCancellation(review: CancellationReview) {
        if (state.value.action == DetailsAction.Disable) submit(review)
    }

    private fun submit(cancellationReview: CancellationReview?) {
        if (state.value.phase == DetailsPhase.OperationInProgress || state.value.action == null || state.value.conflicted) return
        val action = state.value.action!!
        val fields = state.value.fields
        val snapshot: SubscriptionEntity
        val command: LifecycleCommand?
        val generation: String?
        try {
            snapshot = expected()
            require(snapshot.id == id && allowed(snapshot, action))
            generation = saved.get<String>("generation")
            if (generation != null && generation != owner.activeDatasetId()?.toString()) { conflict(); return }
            command = when (action) {
                DetailsAction.Disable -> LifecycleCommand.Cancel(requireNotNull(cancellationReview))
                DetailsAction.Archive -> LifecycleCommand.Archive
                DetailsAction.Reactivate -> {
                    val date = LocalDate.parse(fields.getValue("date"))
                    val frequency = if (state.value.manualReactivation) null else requireNotNull(reactivationFrequency(fields))
                    val anchorText = fields["anchorDay"]?.takeIf(String::isNotBlank)
                    val anchor = anchorText?.toIntOrNull()
                    if (anchorText != null && (frequency == null || anchor == null || !validAnchor(date, frequency, anchor))) {
                        mutable.value = state.value.copy(error = R.string.details_anchor_invalid)
                        return
                    }
                    LifecycleCommand.Reactivate(RubPrice.parse(fields.getValue("amount")), ScheduleEdit(date, frequency, anchor))
                }
                DetailsAction.Delete -> null
            }
        } catch (_: Exception) { mutable.value = state.value.copy(error = R.string.details_invalid); return }
        val submittedFields = if (command is LifecycleCommand.Cancel) {
            fields + ("reviewedEnd" to command.reviewed?.endExclusive?.toString().orEmpty())
        } else fields
        saved["fields"] = HashMap(submittedFields)
        saved["sent"] = true
        mutable.value = state.value.copy(phase = DetailsPhase.OperationInProgress,error = null,frozen = true,fields = submittedFields)
        operation = owner.viewModelScope.launch {
            try {
                val updated = owner.perform { use ->
                    if (generation != null && generation != owner.activeDatasetId()?.toString()) throw LifecycleConflict()
                    if (action == DetailsAction.Delete) {
                        use.deleteSubscription(snapshot, confirmed = true)
                        null
                    }
                    else use.changeLifecycle(snapshot,requireNotNull(command),Instant.now())
                }
                clearDraft()
                val feedback = when (action) {
                    DetailsAction.Archive -> R.string.subscription_archived_feedback
                    DetailsAction.Delete -> R.string.subscription_deleted_feedback
                    DetailsAction.Reactivate -> R.string.subscription_restored_feedback
                        .takeIf { snapshot.state == SubscriptionState.ARCHIVED }
                    DetailsAction.Disable -> R.string.subscription_archived_feedback.takeIf { updated?.state == SubscriptionState.ARCHIVED }
                }
                mutable.value = state.value.copy(phase = if (state.value.data == null) DetailsPhase.NotFound else DetailsPhase.Content,
                    deleted = action == DetailsAction.Delete, archived = updated?.state == SubscriptionState.ARCHIVED,
                    completedActionFeedback = feedback)
            } catch (e: CancellationException) {
                // Keep the submitted snapshot locked. An interrupted response establishes neither success nor failure.
                val current = state.value
                mutable.value = current.copy(phase = if (current.data == null) DetailsPhase.NotFound else DetailsPhase.Content)
                throw e
            }
            catch (_: LifecycleConflict) { conflict() }
            catch (_: CancellationDateChanged) {
                owner.refreshToday()
                rejected(R.string.cancellation_date_changed)
            }
            catch (_: IllegalArgumentException) { rejected(R.string.details_invalid) }
            catch (_: Exception) {
                mutable.value = state.value.copy(phase = if (state.value.data == null) DetailsPhase.NotFound else DetailsPhase.Content,
                    error = R.string.details_retry_same)
            }
        }
    }
    private fun validAnchor(date: LocalDate, frequency: Frequency, anchor: Int): Boolean = try {
        calculationOrNull { RecurringSchedule.starting(date, frequency, anchor) } != null
    } catch (_: IllegalArgumentException) { false }

    private fun rejected(message: Int) {
        saved["sent"] = false
        mutable.value = state.value.copy(phase = DetailsPhase.Content,frozen = false,error = message)
    }
    private fun conflict() {
        saved["sent"] = false
        mutable.value = state.value.copy(phase = if (state.value.data == null) DetailsPhase.NotFound else DetailsPhase.Content,
            frozen = false,conflicted = true,error = R.string.editor_conflict)
    }
}
