package io.github.mk3core.coresms.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import io.github.mk3core.coresms.ui.theme.LocalChatStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mk3core.coresms.R
import io.github.mk3core.coresms.data.Conversation
import io.github.mk3core.coresms.data.Inbox
import io.github.mk3core.coresms.data.MessageHit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import io.github.mk3core.coresms.data.Words
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import kotlinx.coroutines.delay
import io.github.mk3core.coresms.ui.theme.LocalChatColors
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.launch

/** What the list needs to know to place each conversation. */
data class ListSections(
    val pinned: List<Conversation>,
    /** Unread, waiting MMS, and recently active: the first screen. */
    val attention: List<Conversation>,
    /** Everything already dealt with, "below the screen". */
    val earlier: List<Conversation>,
)

class ListActions(
    val onOpen: (Conversation) -> Unit,
    val onShowTab: (Inbox) -> Unit,
    /** Opens or closes search; closing it returns to the humans tab. */
    val onSearching: (Boolean) -> Unit,
    val onNew: () -> Unit,
    val onSettings: () -> Unit,
    val onTogglePin: (Conversation) -> Unit,
    val onToggleRead: (Conversation) -> Unit,
    val onDelete: (Conversation) -> Unit,
    /** Moves a conversation to another tab, remembered for its sender. */
    val onMove: (Conversation, to: Inbox) -> Unit,
    val onFixPermissions: () -> Unit,
    val onAddNumber: () -> Unit,
    /** Messages containing the query's words, best first (see SearchIndex). */
    val onSearchMessages: suspend (String) -> List<MessageHit>,
    val onOpenMessage: (MessageHit) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    sections: ListSections,
    showPermissionBanner: Boolean,
    showNumberBanner: Boolean,
    /** Search looks inside every message, not just names and latest messages. */
    messageSearch: Boolean,
    /** The tab showing. */
    tab: Inbox,
    searching: Boolean,
    /** Changes each time you come back to the list; both tabs then start at the top. */
    visit: Int,
    actions: ListActions,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Search can also be closed from outside (coming up from a conversation).
    LaunchedEffect(searching) { if (!searching) query = "" }
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeSearch() {
        keyboard?.hide()
        actions.onSearching(false)
    }
    // Back (button or gesture) leaves search for the conversation list, not the app.
    BackHandler(enabled = searching) { closeSearch() }
    var confirmDelete by remember { mutableStateOf<Conversation?>(null) }
    // Back from bots returns to humans before leaving the app.
    // Back from bots or bad bots returns to humans before leaving the app.
    BackHandler(enabled = tab != Inbox.Humans && !searching) { actions.onShowTab(Inbox.Humans) }
    // The tab a conversation was just moved to, which pulses to show where it went.
    var arrival by remember { mutableStateOf<Arrival?>(null) }
    // The newest arrival already animated. Tabs leave the screen during search,
    // and without this they'd replay the last pulse when they come back.
    var playedArrival by remember { mutableStateOf(0) }
    fun move(conversation: Conversation, to: Inbox) {
        actions.onMove(conversation, to)
        // Bad bots stays quiet: no pulse, no +1.
        if (to != Inbox.BadBots) arrival = Arrival(to, (arrival?.id ?: 0) + 1)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        if (searching) {
                            IconButton(onClick = ::closeSearch) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                            }
                        }
                    },
                    title = {
                        if (searching) {
                            SearchField(query, messageSearch, onChange = { query = it })
                        } else {
                            ListTitle()
                        }
                    },
                    actions = {
                        if (!searching) {
                            IconButton(onClick = { actions.onSearching(true) }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
                            IconButton(onClick = actions.onSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                        }
                    },
                )
                if (!searching) {
                    val botsWaiting = remember(sections) { sections.all().count { it.inbox == Inbox.Bots && it.needsAttention } }
                    InboxTabs(
                        tab,
                        botsWaiting,
                        arrival,
                        isNew = { it > playedArrival },
                        onPlayed = { playedArrival = maxOf(playedArrival, it) },
                        onSelect = actions.onShowTab,
                    )
                }
            }
        },
        floatingActionButton = {
            if (!searching) {
                val lift = Modifier
                if (LocalChatStyle.current.retro) {
                    NewMessageText(actions.onNew, lift)
                } else {
                    FloatingActionButton(
                        onClick = actions.onNew,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        modifier = lift,
                    ) {
                        Icon(Icons.Filled.Edit, stringResource(R.string.new_message))
                    }
                }
            }
        },
    ) { padding ->
        val menu = RowMenu(actions, onAskDelete = { confirmDelete = it }, onMove = ::move)
        if (searching) {
            SearchResults(sections, query, messageSearch, actions, menu, Modifier.padding(padding))
        } else {
            // A fresh list, at the top, for every tab switch and every return to
            // the list. One shared list carried humans' position into bots, and a
            // remembered position hid new conversations above the screen.
            key(tab, visit) {
                PlainList(
                    sections, tab, showPermissionBanner, showNumberBanner, actions, menu,
                    Modifier.padding(padding),
                )
            }
        }
    }

    confirmDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_conversation_title)) },
            text = { Text(stringResource(R.string.delete_conversation_body, conversation.title)) },
            confirmButton = {
                TextButton(onClick = { actions.onDelete(conversation); confirmDelete = null }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun ListSections.all(): List<Conversation> = pinned + attention + earlier

/** A conversation just moved into humans (false) or bots (true); [id] tells repeat moves apart. */
private data class Arrival(val to: Inbox, val id: Int)

/** humans | bots | bad bots, under the title. bots shows how many are waiting. */
@Composable
private fun InboxTabs(
    tab: Inbox,
    botsWaiting: Int,
    arrival: Arrival?,
    isNew: (Int) -> Boolean,
    onPlayed: (Int) -> Unit,
    onSelect: (Inbox) -> Unit,
) {
    // The wide gap leaves clear room for the "+1" beside "humans".
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
        InboxTab(
            stringResource(R.string.tab_conversations),
            selected = tab == Inbox.Humans,
            arrival = arrival?.takeIf { it.to == Inbox.Humans },
            isNew = isNew,
            onPlayed = onPlayed,
            onClick = { onSelect(Inbox.Humans) },
        )
        InboxTab(
            stringResource(R.string.tab_updates) + if (botsWaiting > 0) " $botsWaiting" else "",
            selected = tab == Inbox.Bots,
            arrival = arrival?.takeIf { it.to == Inbox.Bots },
            isNew = isNew,
            onPlayed = onPlayed,
            onClick = { onSelect(Inbox.Bots) },
        )
        // Only there to check for mistakes: no count, and dimmer than the others.
        InboxTab(
            stringResource(R.string.tab_bad_bots),
            selected = tab == Inbox.BadBots,
            arrival = null,
            isNew = isNew,
            onPlayed = onPlayed,
            dim = true,
            onClick = { onSelect(Inbox.BadBots) },
        )
    }
}

/** One tab. When a conversation lands in it, its name swells briefly and a "+1" floats up and fades. */
@Composable
private fun InboxTab(
    label: String,
    selected: Boolean,
    arrival: Arrival?,
    isNew: (Int) -> Boolean,
    onPlayed: (Int) -> Unit,
    dim: Boolean = false,
    onClick: () -> Unit,
) {
    val pulse = remember { Animatable(1f) }
    val plusOne = remember { Animatable(0f) }
    LaunchedEffect(arrival?.id) {
        // Only a move that hasn't been shown yet; the key stays the same while it plays.
        if (arrival == null || !isNew(arrival.id)) return@LaunchedEffect
        onPlayed(arrival.id)
        launch {
            pulse.animateTo(1.25f, tween(140))
            pulse.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
        plusOne.snapTo(1f)
        plusOne.animateTo(0f, tween(1100, delayMillis = 300))
    }
    val highlighted = selected || plusOne.value > 0f
    val color = when {
        highlighted -> MaterialTheme.colorScheme.onBackground
        dim -> LocalChatColors.current.subtle.copy(alpha = 0.6f)
        else -> LocalChatColors.current.subtle
    }
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = color,
                modifier = Modifier.graphicsLayer {
                    scaleX = pulse.value
                    scaleY = pulse.value
                },
            )
            if (plusOne.value > 0f) {
                Text(
                    "+1",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        // Takes up no width, so the tabs never shift while it shows;
                        // it's drawn just past the label's end instead.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                            layout(0, placeable.height) { placeable.place(6.dp.roundToPx(), 0) }
                        }
                        .graphicsLayer {
                            alpha = plusOne.value
                            translationY = -(1f - plusOne.value) * 18.dp.toPx()
                        },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(28.dp)
                .height(2.dp)
                .background(if (selected) color else Color.Transparent, RoundedCornerShape(1.dp)),
        )
    }
}

/**
 * Pinned conversations across the top, then every conversation newest first.
 * Unread ones stand out by weight and their count, not by position.
 * [tab] picks which tab's conversations.
 */
@Composable
private fun PlainList(
    sections: ListSections,
    tab: Inbox,
    showPermissionBanner: Boolean,
    showNumberBanner: Boolean,
    actions: ListActions,
    menu: RowMenu,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val all = remember(sections, tab) {
        (sections.attention + sections.earlier).filter { it.inbox == tab }.sortedByDescending { it.date }
    }
    val pinned = remember(sections, tab) { sections.pinned.filter { it.inbox == tab } }
    // At the top when the list changes, stay at the top. Otherwise the list keeps
    // the row that was first on screen in place, and a new conversation lands
    // above it, out of sight. canScrollBackward still describes the old list here.
    val atTop = Snapshot.withoutReadObservation { !listState.canScrollBackward }
    val pin = remember(all, pinned) { TopPin(atTop) }
    SideEffect {
        if (pin.pending) {
            pin.pending = false
            listState.requestScrollToItem(0)
        }
    }
    val emptyText = when (tab) {
        Inbox.Humans -> null
        Inbox.Bots -> R.string.updates_empty
        Inbox.BadBots -> R.string.bad_bots_empty
    }
    val showEmpty = emptyText != null && all.isEmpty() && pinned.isEmpty()
    val hasTop = showPermissionBanner || showNumberBanner || pinned.isNotEmpty() || showEmpty
    LazyColumn(
        modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = 96.dp),
        // Android's usual stretch at the ends, like a conversation: a little
        // give that shows the pull. (v0.7.8 turned it off; v0.7.9's fixes made
        // that unnecessary.)
    ) {
        // Only when it has something in it: an empty item at the top gave the
        // list nothing real to hold on to there.
        if (hasTop) item(key = "top") {
            Column(Modifier.fillMaxWidth()) {
                if (showPermissionBanner) {
                    InfoCard(
                        title = stringResource(R.string.banner_permissions_title),
                        body = stringResource(R.string.banner_permissions_body),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) { TextButton(onClick = actions.onFixPermissions) { Text(stringResource(R.string.allow)) } }
                }
                if (showNumberBanner) {
                    InfoCard(
                        title = stringResource(R.string.banner_number_title),
                        body = stringResource(R.string.banner_number_body),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) { TextButton(onClick = actions.onAddNumber) { Text(stringResource(R.string.banner_number_button)) } }
                }
                if (pinned.isNotEmpty()) PinnedRow(pinned, menu)
                if (showEmpty && emptyText != null) {
                    Text(
                        stringResource(emptyText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalChatColors.current.subtle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                    )
                }
            }
        }
        items(all, key = { it.threadId }) {
            // Rows fade in and out but don't glide to new places: the slow glide
            // dragged the whole list down the screen when it reloaded at the top.
            SwipeToMove(it, menu, Modifier.animateItem(placementSpec = null)) {
                ConversationRow(it, emphasized = it.needsAttention && tab != Inbox.BadBots, menu = menu)
            }
        }
    }
}

/** A list change that should keep the list at its top, done once after it's shown. */
private class TopPin(var pending: Boolean)

/** Retro's new-message button: plain text in a box, white on black like everything else. */
@Composable
private fun NewMessageText(onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, shape)
            .clickable(onClickLabel = stringResource(R.string.new_message), onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            stringResource(R.string.new_message_short),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun ListTitle() {
    Text(stringResource(R.string.list_title), style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun PinnedRow(pinned: List<Conversation>, menu: RowMenu) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(pinned, key = { it.threadId }) { conversation ->
            WithMenu(conversation, menu) { modifier ->
                Column(
                    modifier.widthIn(max = 84.dp).padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        ConversationAvatar(conversation.people, 64.dp)
                        if (conversation.needsAttention) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .size(16.dp)
                                    .background(MaterialTheme.colorScheme.background, LocalChatStyle.current.roundShape)
                                    .padding(2.dp)
                                    .background(LocalChatColors.current.unreadDot, LocalChatStyle.current.roundShape),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        conversation.people.singleOrNull()?.name?.substringBefore(' ') ?: conversation.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (conversation.needsAttention) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(conversation: Conversation, emphasized: Boolean, menu: RowMenu) {
    val context = LocalContext.current
    val chat = LocalChatColors.current
    val unread = conversation.needsAttention
    WithMenu(conversation, menu) { modifier ->
        Row(
            modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConversationAvatar(conversation.people, if (emphasized) 54.dp else 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conversation.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (unread) FontWeight.Bold else if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Times.short(context, conversation.date),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (unread) chat.unreadDot else chat.subtle,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        if (conversation.hasPendingMms && conversation.snippet.isBlank()) {
                            stringResource(R.string.preview_mms_waiting)
                        } else {
                            conversation.snippet
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (unread) MaterialTheme.colorScheme.onSurface else chat.subtle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (conversation.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .padding(top = 2.dp)
                                .heightIn(min = 20.dp)
                                .widthIn(min = 20.dp)
                                .background(chat.unreadDot, if (LocalChatStyle.current.retro) RoundedCornerShape(4.dp) else RoundedCornerShape(10.dp))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                conversation.unreadCount.coerceAtMost(99).toString(),
                                color = if (LocalChatStyle.current.retro) MaterialTheme.colorScheme.background else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else if (conversation.hasPendingMms) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.padding(top = 6.dp).size(10.dp).background(chat.failed, LocalChatStyle.current.roundShape))
                    }
                }
            }
        }
    }
}

private class RowMenu(
    val actions: ListActions,
    val onAskDelete: (Conversation) -> Unit,
    val onMove: (Conversation, to: Inbox) -> Unit,
)

/**
 * Swipe a row toward the tab it should go to. The tabs run humans | bots |
 * bad bots, so a swipe right moves a row one tab right and a swipe left one
 * tab left. Humans never swipe straight to bad bots: blocking a person takes
 * the long-press menu, so a stray swipe can't do it.
 */
@Composable
private fun SwipeToMove(conversation: Conversation, menu: RowMenu, modifier: Modifier, content: @Composable () -> Unit) {
    val right = rightOf(conversation.inbox)
    val left = leftOf(conversation.inbox)
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    // A fresh state per tab, and deliberately not saved: the list saves state by
    // conversation, so a saved one would come back "swiped off" when the
    // conversation shows up in another tab, where that direction may be
    // disabled, and the swipe layout crashes placing it (v0.7.1).
    val state = remember(conversation.threadId, conversation.inbox) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { threshold })
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = right != null,
        enableDismissFromEndToStart = left != null,
        // The row has slid off screen; the list drops it right away and closes the gap.
        onDismiss = { direction ->
            val to = if (direction == SwipeToDismissBoxValue.StartToEnd) right else left
            if (to != null) menu.onMove(conversation, to)
        },
        backgroundContent = {
            val towardRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val to = if (towardRight) right else left
            Box(
                Modifier.fillMaxSize().background(LocalChatColors.current.subtle.copy(alpha = 0.18f)).padding(horizontal = 24.dp),
                // The label sits in the space the row uncovers as it slides away.
                contentAlignment = if (towardRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (to != null) {
                    Text(
                        stringResource(swipeLabel(to, towardRight)),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() }
    }
}

/** The tab a swipe right moves a row to, if any. Humans skip bad bots on purpose (see SwipeToMove). */
private fun rightOf(inbox: Inbox): Inbox? = when (inbox) {
    Inbox.Humans -> Inbox.Bots
    Inbox.Bots -> Inbox.BadBots
    Inbox.BadBots -> null
}

/** The tab a swipe left moves a row to, if any. */
private fun leftOf(inbox: Inbox): Inbox? = when (inbox) {
    Inbox.Humans -> null
    Inbox.Bots -> Inbox.Humans
    Inbox.BadBots -> Inbox.Bots
}

private fun swipeLabel(to: Inbox, towardRight: Boolean): Int = when (to) {
    Inbox.Humans -> R.string.swipe_to_conversations
    Inbox.Bots -> if (towardRight) R.string.swipe_to_updates else R.string.swipe_back_to_bots
    Inbox.BadBots -> R.string.swipe_to_bad_bots
}

/** Tap to open, long-press for pin / read / move / delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithMenu(conversation: Conversation, menu: RowMenu, content: @Composable (Modifier) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        content(
            Modifier.combinedClickable(
                onClick = { menu.actions.onOpen(conversation) },
                onLongClick = { open = true },
            ),
        )
        ChatMenu(open, onDismiss = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (conversation.pinned) R.string.unpin else R.string.pin)) },
                onClick = { open = false; menu.actions.onTogglePin(conversation) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (conversation.unreadCount > 0) R.string.mark_read else R.string.mark_unread)) },
                onClick = { open = false; menu.actions.onToggleRead(conversation) },
            )
            // Every other tab, so anything can go anywhere, a person to bad bots included.
            Inbox.entries.filter { it != conversation.inbox }.forEach { to ->
                DropdownMenuItem(
                    text = { Text(stringResource(moveLabel(to))) },
                    onClick = { open = false; menu.onMove(conversation, to) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                onClick = { open = false; menu.onAskDelete(conversation) },
            )
        }
    }
}

private fun moveLabel(to: Inbox): Int = when (to) {
    Inbox.Humans -> R.string.move_to_humans
    Inbox.Bots -> R.string.move_to_bots
    Inbox.BadBots -> R.string.move_to_bad_bots
}

/** humans, then bots, whose name or latest message matches, then matching messages from any conversation. */
@Composable
private fun SearchResults(
    sections: ListSections,
    query: String,
    messageSearch: Boolean,
    actions: ListActions,
    menu: RowMenu,
    modifier: Modifier,
) {
    val q = query.trim()
    // Bad bots are blocked, so search leaves them out; their tab is where to look.
    val all = remember(sections) { sections.all().filter { it.inbox != Inbox.BadBots } }
    val byThread = remember(all) { all.associateBy { it.threadId } }
    val conversations = if (q.isEmpty()) emptyList() else all.filter { it.matches(q) }
    var hits by remember { mutableStateOf(emptyList<MessageHit>()) }
    var searchedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q, messageSearch) {
        if (q.isEmpty() || !messageSearch) {
            hits = emptyList()
            searchedFor = q
            return@LaunchedEffect
        }
        delay(SEARCH_PAUSE_MS) // wait for typing to pause
        hits = actions.onSearchMessages(q)
        searchedFor = q
    }
    // Messages from conversations that have since been deleted (or blocked) are left out.
    val shown = hits.filter { it.threadId in byThread }
    // Scrolling through results puts the keyboard away.
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) keyboard?.hide()
    }
    LazyColumn(modifier.fillMaxSize(), state = listState) {
        // Grouped by where each conversation lives now, so a moved one shows under its new tab.
        val humans = conversations.filter { it.inbox == Inbox.Humans }
        val bots = conversations.filter { it.inbox == Inbox.Bots }
        if (humans.isNotEmpty()) {
            item(key = "h-humans") { SectionHeader(stringResource(R.string.search_section_conversations)) }
            items(humans, key = { it.threadId }) { ConversationRow(it, emphasized = it.needsAttention, menu = menu) }
        }
        if (bots.isNotEmpty()) {
            item(key = "h-bots") { SectionHeader(stringResource(R.string.search_section_bots)) }
            items(bots, key = { it.threadId }) { ConversationRow(it, emphasized = it.needsAttention, menu = menu) }
        }
        if (shown.isNotEmpty()) {
            item(key = "h-msg") { SectionHeader(stringResource(R.string.search_section_messages)) }
            items(shown, key = { it.messageKey }) { hit ->
                MessageHitRow(hit, byThread.getValue(hit.threadId), q, onClick = { actions.onOpenMessage(hit) })
            }
        }
        if (q.isNotEmpty() && searchedFor == q && conversations.isEmpty() && shown.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.search_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalChatColors.current.subtle,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                )
            }
        }
    }
}

private const val SEARCH_PAUSE_MS = 200L

/** Space between the humans and bots tabs, on top of each tab's own padding. */
private val TAB_GAP = 28.dp

/** How far a row must slide before letting go moves it (Material's default). */
private val SWIPE_THRESHOLD = 56.dp

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = LocalChatColors.current.subtle,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** One message found by search: who it's with, when, and the words that matched in bold. */
@Composable
private fun MessageHitRow(hit: MessageHit, conversation: Conversation, query: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val chat = LocalChatColors.current
    val strong = MaterialTheme.colorScheme.onSurface
    val text = remember(hit.body, query) {
        val (snippet, ranges) = Words.snippet(hit.body, Words.matches(hit.body, query))
        buildAnnotatedString {
            append(snippet)
            ranges.forEach { range ->
                if (range.last < snippet.length) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strong), range.first, range.last + 1)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationAvatar(conversation.people, 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    conversation.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (conversation.inbox == Inbox.Bots) {
                    Text(stringResource(R.string.search_bot_tag), style = MaterialTheme.typography.labelMedium, color = chat.subtle)
                    Text(" · ", style = MaterialTheme.typography.labelMedium, color = chat.subtle)
                }
                Text(Times.short(context, hit.date), style = MaterialTheme.typography.labelMedium, color = chat.subtle)
            }
            Spacer(Modifier.height(2.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = chat.subtle, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SearchField(query: String, messageSearch: Boolean, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Ready to type as soon as search opens.
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(if (messageSearch) R.string.search_hint_messages else R.string.search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The keyboard's search key tucks the keyboard away to show the results.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

private fun Conversation.matches(query: String): Boolean {
    val q = query.trim()
    return title.contains(q, ignoreCase = true) ||
        snippet.contains(q, ignoreCase = true) ||
        people.any { it.address.filter(Char::isDigit).contains(q.filter(Char::isDigit).ifEmpty { "\u0000" }) }
}
