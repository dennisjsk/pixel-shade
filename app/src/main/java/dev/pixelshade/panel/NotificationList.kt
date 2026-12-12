package dev.pixelshade.panel

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import android.widget.RemoteViews
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.EditNotifications
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pixelshade.notifications.NotificationAction
import dev.pixelshade.notifications.NotificationItem
import dev.pixelshade.notifications.NotificationProgress
import dev.pixelshade.notifications.NotificationMessage
import dev.pixelshade.notifications.Notifications
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

private val OuterCorner = 24.dp
private val InnerCorner = 6.dp
private val CardGap = 2.dp
private val IconSize = 40.dp
private val IconGap = 14.dp
private val CardPadding = 16.dp
private val CornerButtonSize = 36.dp
private val BadgeSize = 18.dp
private val ExpandedMinHeight = 64.dp
private val SnoozeOptions = listOf(15, 30, 60, 120)
private const val CLEAR_STAGGER = 40L
private const val ACTION_NOTIFICATION_HISTORY = "android.settings.NOTIFICATION_HISTORY"
private const val CLEAR_SETTLE = 300L
private const val SHOW_NOTIFICATION_SNOOZE = "show_notification_snooze"

private class CardActions(
    val open: (NotificationItem) -> Unit,
    val openSettings: (NotificationItem) -> Unit,
    val openChannelSettings: (NotificationItem) -> Unit,
    val isExpanded: (String) -> Boolean,
    val toggle: (String) -> Unit,
    val runAction: (NotificationAction) -> Unit,
    val reply: (NotificationAction, String, Boolean) -> Unit,
    val snooze: (NotificationItem, Int) -> Unit,
    val canSnooze: Boolean,
)

@Composable
fun NotificationList(window: PanelWindow, listState: LazyListState, now: Date, modifier: Modifier) {
    val items by Notifications.items.collectAsState()
    val isDndOn = window.status.state.collectAsState().value.isDndOn
    val alerting = items.filterNot { it.isSilent }.groupedByApp()
    val silent = items.filter { it.isSilent }.groupedByApp()
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }
    var clearRequest by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val clearAll = {
        clearRequest++
        scope.launch {
            delay(CLEAR_STAGGER * (alerting.size + silent.size) + CLEAR_SETTLE)
            Notifications.clearAll()
            if (items.all { it.isClearable }) window.close()
        }
        Unit
    }
    val actions = remember {
        CardActions(
            open = { item ->
                Notifications.open(window.context, item)
                window.close()
            },
            openSettings = { item ->
                window.openSettings(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, item.packageName),
                )
            },
            openChannelSettings = { item ->
                val channelId = item.channelId
                window.openSettings(
                    if (channelId == null) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    } else {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                    }.putExtra(Settings.EXTRA_APP_PACKAGE, item.packageName),
                )
            },
            isExpanded = { expandedGroups[it] == true },
            toggle = { expandedGroups[it] = expandedGroups[it] != true },
            runAction = { action ->
                Notifications.runAction(window.context, action)
                if (action.intent.isActivity) window.close()
            },
            reply = { action, text, isChoice -> Notifications.reply(window.context, action, text, isChoice) },
            snooze = { item, minutes -> Notifications.snooze(item, minutes) },
            canSnooze = isSnoozeEnabled(window.context),
        )
    }

    LazyColumn(
        modifier,
        state = listState,
        userScrollEnabled = false,
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 16.dp,
            end = 16.dp,
            bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        if (items.isEmpty()) {
            item(key = "empty") {
                if (isDndOn) {
                    EmptyState(Icons.Rounded.DoNotDisturbOn, "Notifications paused by Do Not Disturb", Modifier.fillParentMaxSize())
                } else {
                    EmptyState(Icons.Rounded.EmojiEvents, "You're all caught up", Modifier.fillParentMaxSize())
                }
            }
            return@LazyColumn
        }
        cards("alerting", alerting, now.time, actions, clearRequest, firstIndex = 0)
        if (silent.isNotEmpty()) {
            item(key = "silent-header") {
                SectionHeader("Silent", isFirst = alerting.isEmpty(), Modifier.animateItem())
            }
            cards("silent", silent, now.time, actions, clearRequest, firstIndex = alerting.size)
        }
        item(key = "footer") {
            Footer(window, hasClearable = items.any { it.isClearable }, onClearAll = clearAll, Modifier.animateItem())
        }
    }
}

private fun isSnoozeEnabled(context: Context) = runCatching {
    Settings.Secure.getInt(context.contentResolver, SHOW_NOTIFICATION_SNOOZE, 0) == 1
}.getOrDefault(true)

private fun List<NotificationItem>.groupedByApp(): List<List<NotificationItem>> = groupBy { it.groupKey }.values.toList()

private fun LazyListScope.cards(
    section: String,
    groups: List<List<NotificationItem>>,
    now: Long,
    actions: CardActions,
    clearRequest: Int,
    firstIndex: Int,
) {
    itemsIndexed(groups, key = { _, group -> "$section:${group.first().groupKey}" }) { index, group ->
        val top = if (index == 0) OuterCorner else InnerCorner
        val bottom = if (index == groups.lastIndex) OuterCorner else InnerCorner
        Dismissible(
            isDismissible = group.all { it.isClearable },
            onDismissed = { Notifications.dismissGroup(group.first().groupKey) },
            modifier = Modifier.animateItem(),
            clearRequest = clearRequest,
            clearDelay = CLEAR_STAGGER * (firstIndex + index),
        ) {
            Column(
                Modifier
                    .padding(bottom = if (index == groups.lastIndex) 0.dp else CardGap)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .animateContentSize(),
            ) {
                GroupCard(group, now, actions)
            }
        }
    }
}

@Composable
private fun GroupCard(group: List<NotificationItem>, now: Long, actions: CardActions) {
    val first = group.first()
    val isExpanded = actions.isExpanded(first.groupKey)
    val toggle = { actions.toggle(first.groupKey) }
    when {
        group.size == 1 -> NotificationRow(
            item = first,
            now = now,
            isExpanded = isExpanded,
            count = null,
            onClick = { actions.open(first) },
            onLongClick = { actions.openSettings(first) },
            onToggle = toggle,
            actions = actions,
        )
        !isExpanded -> NotificationRow(
            item = first,
            now = now,
            isExpanded = false,
            count = group.size,
            onClick = toggle,
            onLongClick = { actions.openSettings(first) },
            onToggle = toggle,
            actions = actions,
        )
        else -> {
            GroupHeader(first, group.size, onToggle = toggle, onLongClick = { actions.openSettings(first) })
            group.forEach { item ->
                key(item.key) {
                    Dismissible(isDismissible = item.isClearable, onDismissed = { Notifications.dismiss(item) }) {
                        NotificationRow(
                            item = item,
                            now = now,
                            isExpanded = actions.isExpanded(item.key),
                            count = null,
                            onClick = { actions.open(item) },
                            onLongClick = { actions.openSettings(item) },
                            onToggle = { actions.toggle(item.key) },
                            actions = actions,
                            showsIcon = false,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotificationRow(
    item: NotificationItem,
    now: Long,
    isExpanded: Boolean,
    count: Int?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggle: () -> Unit,
    actions: CardActions,
    showsIcon: Boolean = true,
) {
    var replyAction by remember(item.key) { mutableStateOf<NotificationAction?>(null) }
    var isSnoozing by remember(item.key) { mutableStateOf(false) }
    val canSnooze = actions.canSnooze && item.isClearable
    val cornerButtons = when {
        !isExpanded || replyAction != null -> 0
        isSnoozing || !canSnooze -> 1
        else -> 2
    }
    Box(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(
                        start = if (showsIcon) CardPadding else CardPadding + IconSize + IconGap,
                        end = CardPadding,
                        top = if (showsIcon) 14.dp else 8.dp,
                        bottom = 14.dp,
                    ),
            ) {
                if (showsIcon) {
                    AppIcon(item)
                    Spacer(Modifier.width(IconGap))
                }
                Column(Modifier.weight(1f).heightIn(min = if (isExpanded) ExpandedMinHeight else 0.dp)) {
                    if (isExpanded) {
                        MetaLine(if (showsIcon) "${item.appName} · ${relativeTime(item.time, now)}" else relativeTime(item.time, now))
                        val custom = item.bigCustomView ?: item.customView
                        if (custom != null) {
                            CustomContent(custom) { ExpandedText(item) }
                        } else {
                            ExpandedText(item)
                        }
                        item.progress?.let { ProgressBar(it) }
                        item.actions.firstOrNull { it.remoteInput != null }?.let { action ->
                            SuggestedReplies(item.replies) { text ->
                                actions.reply(action, text, true)
                                replyAction = null
                            }
                        }
                        when {
                            replyAction != null -> {}
                            isSnoozing -> PillRow(cornerButtons) {
                                SnoozeOptions.forEach { minutes ->
                                    Pill(snoozeLabel(minutes)) { actions.snooze(item, minutes) }
                                }
                            }
                            item.actions.isNotEmpty() -> PillRow(cornerButtons) {
                                item.actions.forEach { action ->
                                    Pill(action.title) {
                                        if (action.remoteInput != null) replyAction = action else actions.runAction(action)
                                    }
                                }
                            }
                            cornerButtons > 1 -> Spacer(Modifier.height(CornerButtonSize + 8.dp))
                        }
                    } else {
                        val custom = item.customView
                        if (custom != null) {
                            CustomContent(custom) { CollapsedText(item, now) }
                        } else {
                            CollapsedText(item, now)
                        }
                        item.progress?.let { ProgressBar(it) }
                    }
                }
                if (!isExpanded && item.conversationIcon == null) item.largeIcon?.let { LargeIcon(it, Modifier.padding(start = 12.dp)) }
                ExpandButton(isExpanded, count, onToggle, Modifier.padding(start = 8.dp))
            }
            val reply = replyAction
            if (isExpanded && reply != null) {
                ReplyField(reply, Modifier.padding(start = CardPadding, end = CardPadding - 8.dp, bottom = 14.dp)) { text ->
                    actions.reply(reply, text, false)
                    replyAction = null
                }
            }
        }
        if (cornerButtons > 0) {
            Row(Modifier.align(Alignment.BottomEnd).padding(end = CardPadding - 4.dp, bottom = 14.dp)) {
                if (isSnoozing) {
                    CornerButton(Icons.Rounded.Close, "Cancel snooze") { isSnoozing = false }
                } else {
                    if (canSnooze) CornerButton(Icons.Rounded.Snooze, "Snooze") { isSnoozing = true }
                    CornerButton(Icons.Rounded.EditNotifications, "Notification settings") { actions.openChannelSettings(item) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupHeader(item: NotificationItem, count: Int, onToggle: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onToggle, onLongClick = onLongClick)
            .padding(horizontal = CardPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(item)
        Spacer(Modifier.width(IconGap))
        Text(
            item.appName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        ExpandButton(isExpanded = true, count = count, onToggle = onToggle)
    }
}

@Composable
private fun CollapsedText(item: NotificationItem, now: Long) {
    TitleLine(item, now)
    if (item.text.isNotEmpty()) BodyText(item.text, maxLines = 1)
}

@Composable
private fun ExpandedText(item: NotificationItem) {
    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    ExpandedBody(item)
}

@Composable
private fun CustomContent(views: RemoteViews, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val view = remember(views, isDark) {
        val theme = if (isDark) android.R.style.Theme_DeviceDefault else android.R.style.Theme_DeviceDefault_Light
        val themed = ContextThemeWrapper(context, theme)
        runCatching { views.apply(themed, FrameLayout(themed)) }.getOrNull()
    }
    if (view == null) {
        fallback()
    } else {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ProgressBar(progress: NotificationProgress) {
    val modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).fillMaxWidth()
    if (progress.isIndeterminate) {
        LinearProgressIndicator(modifier)
    } else {
        LinearProgressIndicator(progress = { progress.fraction }, modifier = modifier)
    }
}

@Composable
private fun PillRow(cornerButtons: Int, content: @Composable () -> Unit) {
    Row(
        Modifier
            .padding(top = 8.dp, end = (CornerButtonSize * cornerButtons - 32.dp).coerceAtLeast(0.dp))
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(36.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun SuggestedReplies(replies: List<String>, onSend: (String) -> Unit) {
    if (replies.isEmpty()) return
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        replies.forEach { reply ->
            OutlinedButton(onClick = { onSend(reply) }, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(36.dp)) {
                Text(reply, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CornerButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(CornerButtonSize).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
    }
}

private fun snoozeLabel(minutes: Int) = if (minutes < 60) "$minutes min" else if (minutes == 60) "1 hour" else "${minutes / 60} hours"

@Composable
private fun ReplyField(action: NotificationAction, modifier: Modifier, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceContainerHighest)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (text.isEmpty()) {
                Text(
                    action.remoteInput?.label?.toString() ?: "Reply",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
        IconButton(onClick = { onSend(text.trim()) }, enabled = text.isNotBlank()) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = colors.primary.copy(alpha = if (text.isNotBlank()) 1f else 0.38f))
        }
    }
}

@Composable
private fun ExpandedBody(item: NotificationItem) {
    when {
        item.messages.isNotEmpty() -> Column(
            Modifier.padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item.messages.forEach { MessageRow(it, showsSender = item.isGroupConversation) }
        }
        item.inboxLines.isNotEmpty() -> Column(Modifier.padding(top = 2.dp)) {
            item.inboxLines.forEach { BodyText(it, maxLines = 1) }
        }
        else -> {
            val text = item.bigText ?: item.text
            if (text.isNotEmpty()) BodyText(text, maxLines = 12)
        }
    }
    item.picture?.let {
        Image(
            it,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
    }
}

@Composable
private fun MessageRow(message: NotificationMessage, showsSender: Boolean) {
    Row {
        val avatar = message.avatar
        if (showsSender && avatar != null) {
            Image(
                avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(top = 2.dp, end = 10.dp).size(24.dp).clip(CircleShape),
            )
        }
        Column {
            message.sender?.takeIf { showsSender }?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            BodyText(message.text, maxLines = 4)
        }
    }
}

@Composable
private fun TitleLine(item: NotificationItem, now: Long, onOverflow: (Boolean) -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { onOverflow(it.hasVisualOverflow) },
            modifier = Modifier.weight(1f, fill = false),
        )
        MetaLine(" · ${relativeTime(item.time, now)}")
    }
}

@Composable
private fun MetaLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun BodyText(text: String, maxLines: Int, onOverflow: (Boolean) -> Unit = {}) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { onOverflow(it.hasVisualOverflow) },
    )
}

@Composable
private fun LargeIcon(image: ImageBitmap, modifier: Modifier) {
    Image(
        image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(IconSize).clip(RoundedCornerShape(10.dp)),
    )
}

@Composable
private fun ExpandButton(isExpanded: Boolean, count: Int?, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onToggle)
            .padding(start = if (count != null) 10.dp else 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count != null) Text("$count", style = MaterialTheme.typography.labelMedium)
        Icon(
            if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun AppIcon(item: NotificationItem) {
    val avatar = item.conversationIcon
    if (avatar == null) {
        SmallIconCircle(item, IconSize, 22.dp)
        return
    }
    Box(Modifier.size(IconSize)) {
        Image(
            avatar,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(IconSize).clip(CircleShape),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 4.dp, y = 4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(2.dp),
        ) {
            SmallIconCircle(item, BadgeSize, 12.dp)
        }
    }
}

@Composable
private fun SmallIconCircle(item: NotificationItem, size: Dp, iconSize: Dp) {
    val accent = if (item.color != 0) Color(item.color).copy(alpha = 1f) else MaterialTheme.colorScheme.primary
    val tint = if (accent.luminance() > 0.5f) Color.Black else Color.White
    Box(
        Modifier.size(size).clip(CircleShape).background(accent),
        contentAlignment = Alignment.Center,
    ) {
        val icon = item.smallIcon
        if (icon != null) {
            Icon(icon, contentDescription = item.appName, tint = tint, modifier = Modifier.size(iconSize))
        } else {
            Icon(Icons.Rounded.Notifications, contentDescription = item.appName, tint = tint, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
private fun SectionHeader(title: String, isFirst: Boolean, modifier: Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 8.dp, top = if (isFirst) 0.dp else 20.dp, bottom = 10.dp),
    )
}

@Composable
private fun EmptyState(icon: ImageVector, text: String, modifier: Modifier) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Footer(window: PanelWindow, hasClearable: Boolean, onClearAll: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FooterButton(onClick = { window.openSettings(Intent(ACTION_NOTIFICATION_HISTORY)) }) {
            Icon(Icons.Rounded.History, contentDescription = "History")
        }
        if (hasClearable) {
            FooterButton(onClick = onClearAll, Modifier.weight(1f)) { Text("Clear all") }
        } else {
            Spacer(Modifier.weight(1f))
        }
        FooterButton(onClick = { window.openSettings(Intent(Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS)) }) {
            Icon(Icons.Rounded.EditNotifications, contentDescription = "Manage notifications")
        }
    }
}

@Composable
private fun FooterButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        content = content,
    )
}

private fun relativeTime(time: Long, now: Long): String {
    val minutes = ((now - time) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 24 * 60 -> "${minutes / 60}h"
        else -> "${minutes / (24 * 60)}d"
    }
}
