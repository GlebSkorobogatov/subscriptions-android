package com.glebskorobogatov.subscriptiontracker.ui.subscriptions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glebskorobogatov.subscriptiontracker.R
import com.glebskorobogatov.subscriptiontracker.ui.design.*
import java.util.UUID

@Composable
fun SubscriptionsScreen(
    state: SubscriptionsUiState,
    onAdd: () -> Unit,
    onOpen: (UUID) -> Unit,
    onRetry: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    val ready = state != SubscriptionsUiState.Loading
    val currentList = if (ready) listState else rememberLazyListState()
    BindRootList(TrackerTab.Subscriptions, currentList,
        canHide = state is SubscriptionsUiState.Content, ready = ready)
    val chrome = LocalRootContentPadding.current
    val horizontal = trackerPageHorizontalPadding()
    val chromeTop = chrome.calculateTopPadding()
    val chromeBottom = chrome.calculateBottomPadding()
    val empty = state is SubscriptionsUiState.Empty
    val spacing = TrackerDimensions.itemSpacing
    val animateRows = state is SubscriptionsUiState.Content && trackerMotionDuration(LocalTrackerAnimations.current) > 0
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val safeHeight = (maxHeight - chromeTop - chromeBottom - spacing * 2).coerceAtLeast(0.dp)
        val emptyViewport = if (empty) Modifier.padding(top = chromeTop, bottom = chromeBottom) else Modifier
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("subscriptions_screen").then(emptyViewport),
            state = currentList,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                start = horizontal, end = horizontal,
                top = if (empty) spacing else chromeTop + spacing,
                bottom = if (empty) spacing else chromeBottom + spacing,
            ),
        ) {
            when (state) {
                SubscriptionsUiState.Loading -> item("loading") { TrackerLoading(stringResource(R.string.subscriptions_loading)) }
                is SubscriptionsUiState.StorageBlocked -> item("storage") { StorageBlockedScreen(state.failure, onRetry) }
                SubscriptionsUiState.Error -> item("error") { LoadError(onRetry) }
                is SubscriptionsUiState.Empty -> item("empty") {
                    SubscriptionsEmptyState(
                        onAdd = onAdd,
                        hasArchive = state.names.isNotEmpty(),
                        modifier = Modifier.heightIn(min = safeHeight),
                    )
                }
                is SubscriptionsUiState.Content -> items(state.active + state.cancelled, key = { it.id.toString() }) {
                    SubscriptionRow(it, onOpen, animateRows)
                }
            }
        }
    }
}
@Composable internal fun SectionTitle(text: String,modifier: Modifier = Modifier) {
    Text(text,style = MaterialTheme.typography.titleMedium,modifier = modifier.semantics { heading() })
}
@Composable internal fun LoadError(onRetry: () -> Unit) {
    TrackerError(stringResource(R.string.subscriptions_error)+" "+stringResource(R.string.subscriptions_error_explanation),
        stringResource(R.string.retry_loading),onRetry,Modifier.fillMaxWidth().padding(vertical = 24.dp))
}
