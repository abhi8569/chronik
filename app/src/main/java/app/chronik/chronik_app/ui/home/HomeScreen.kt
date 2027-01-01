package app.chronik.chronik_app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.ChatMessage
import app.chronik.chronik_app.data.DaybookContext
import app.chronik.chronik_app.data.DaybookRecap
import app.chronik.chronik_app.data.NextcloudConfig
import app.chronik.chronik_app.data.Recording
import app.chronik.chronik_app.data.RecordingStatus
import app.chronik.chronik_app.data.recipeById
import app.chronik.chronik_app.ui.components.ChronikCard
import app.chronik.chronik_app.ui.components.ChronikMark
import app.chronik.chronik_app.ui.components.EmptyState
import app.chronik.chronik_app.ui.components.MarkdownBlocks
import app.chronik.chronik_app.ui.components.StatusPill
import app.chronik.chronik_app.ui.components.ThinProgress
import app.chronik.chronik_app.ui.components.Wordmark
import app.chronik.chronik_app.util.TimeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private data class DaybookScope(
    val key: String,
    val kind: String,
    val title: String,
    val label: String,
    val context: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    recordings: List<Recording>,
    nextcloud: NextcloudConfig,
    container: AppContainer,
    onOpenRecording: (String) -> Unit,
    onRecord: () -> Unit,
    onAddProvider: () -> Unit,
    onOpenNextcloud: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val month = remember(monthText) { YearMonth.parse(monthText) }
    var selectedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedDate = selectedEpochDay?.let { LocalDate.ofEpochDay(it) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf<DaybookScope?>(null) }
    var recapBusy by remember { mutableStateOf<String?>(null) }
    var recapError by remember { mutableStateOf<String?>(null) }
    var chatBusy by remember { mutableStateOf(false) }
    var chatError by remember { mutableStateOf<String?>(null) }
    val autoAttempted = remember { mutableSetOf<String>() }
    val coroutineScope = rememberCoroutineScope()

    val dayRecaps by container.daybook.dayRecaps.collectAsStateWithLifecycle()
    val weekRecaps by container.daybook.weekRecaps.collectAsStateWithLifecycle()
    val dayChats by container.daybook.dayChats.collectAsStateWithLifecycle()
    val weekChats by container.daybook.weekChats.collectAsStateWithLifecycle()
    val providers by container.providers.providers.collectAsStateWithLifecycle()
    val providerSelection by container.providers.selection.collectAsStateWithLifecycle()
    val autoDayRecap by container.preferences.autoDayRecap.collectAsStateWithLifecycle()
    val autoWeekRecap by container.preferences.autoWeekRecap.collectAsStateWithLifecycle()
    val chatProvider = remember(providers, providerSelection) { container.providers.firstUsableChat() }

    val byDate = remember(recordings) {
        recordings.groupBy { recording ->
            Instant.ofEpochMilli(recording.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        }
    }
    val selectedRecordings = remember(selectedDate, byDate) {
        selectedDate?.let { byDate[it].orEmpty().sortedBy { item -> item.createdAt } }.orEmpty()
    }
    val filtered = remember(recordings, query) {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) emptyList() else recordings.filter { recording ->
            recording.title.lowercase().contains(needle) ||
                recording.gist.lowercase().contains(needle) ||
                recording.summary.orEmpty().lowercase().contains(needle) ||
                recording.transcript.any { it.text.lowercase().contains(needle) } ||
                recipeById(recording.recipeId).name.lowercase().contains(needle)
        }
    }

    fun dayContext(items: List<Recording>): String = DaybookContext.forRecordings(items)

    fun generateRecap(key: String, kind: String, label: String, context: String) {
        if (recapBusy != null) return
        val provider = chatProvider
        if (provider == null) {
            recapError = "No AI provider is configured. Add one in Settings first."
            return
        }
        coroutineScope.launch {
            recapBusy = key
            recapError = null
            try {
                val markdown = container.aiService.summarizeDaybook(provider, label, context)
                val recap = DaybookRecap(
                    key = key,
                    markdown = markdown,
                    model = provider.chatModel.orEmpty(),
                    provider = provider.name,
                    createdAt = System.currentTimeMillis()
                )
                if (kind == "week") container.daybook.saveWeekRecap(key, recap)
                else container.daybook.saveDayRecap(key, recap)
            } catch (e: Exception) {
                recapError = e.message ?: "Could not generate the recap."
            } finally {
                recapBusy = null
            }
        }
    }

    fun weekScope(date: LocalDate = today): DaybookScope? {
        val start = date.minusDays((date.dayOfWeek.value - 1).toLong())
        val days = (0..6).map { start.plusDays(it.toLong()) }.filter { byDate[it].orEmpty().isNotEmpty() }
        if (days.isEmpty()) return null
        val context = DaybookContext.forWeek(
            days.map { day -> Triple(day, byDate[day].orEmpty(), dayRecaps[day.toString()]) }
        )
        return DaybookScope(
            key = start.toString(),
            kind = "week",
            title = "This week",
            label = "the week of ${TimeFormat.weekLabel(date)}",
            context = context
        )
    }

    fun openDayChat(date: LocalDate) {
        val items = byDate[date].orEmpty()
        scope = DaybookScope(
            key = date.toString(),
            kind = "day",
            title = TimeFormat.dateLabel(date),
            label = TimeFormat.dateLabel(date),
            context = dayContext(items)
        )
    }

    fun sendQuestion(question: String) {
        val current = scope ?: return
        val provider = chatProvider
        if (provider == null) {
            chatError = "No AI provider is configured. Add one in Settings first."
            return
        }
        if (question.isBlank() || chatBusy) return
        coroutineScope.launch {
            chatBusy = true
            chatError = null
            try {
                val existing = if (current.kind == "week") weekChats[current.key].orEmpty()
                else dayChats[current.key].orEmpty()
                val userMessage = ChatMessage(
                    id = "u_${System.currentTimeMillis()}",
                    role = "user",
                    text = question.trim(),
                    createdAt = System.currentTimeMillis()
                )
                val answer = container.aiService.askDaybook(
                    provider = provider,
                    scopeLabel = current.label,
                    context = current.context,
                    question = question.trim(),
                    history = existing
                )
                val assistantMessage = ChatMessage(
                    id = "a_${System.currentTimeMillis()}",
                    role = "assistant",
                    text = answer,
                    createdAt = System.currentTimeMillis()
                )
                val next = existing + userMessage + assistantMessage
                if (current.kind == "week") container.daybook.saveWeekChat(current.key, next)
                else container.daybook.saveDayChat(current.key, next)
            } catch (e: Exception) {
                chatError = e.message ?: "Could not get an answer."
            } finally {
                chatBusy = false
            }
        }
    }

    // Auto day recap: completed days only; never during the current day.
    LaunchedEffect(autoDayRecap, recordings.size, selectedDate, dayRecaps.size, chatProvider?.id) {
        if (!autoDayRecap || chatProvider == null) return@LaunchedEffect
        val candidate = selectedDate?.takeIf { it.isBefore(today) }
            ?: byDate.keys.filter { it.isBefore(today) }.maxOrNull()
        if (candidate == null) return@LaunchedEffect
        val key = candidate.toString()
        if (dayRecaps.containsKey(key) || key in autoAttempted) return@LaunchedEffect
        val items = byDate[candidate].orEmpty()
        if (items.isEmpty()) return@LaunchedEffect
        if (items.none { it.hasTranscript || !it.summary.isNullOrBlank() }) return@LaunchedEffect
        autoAttempted.add(key)
        generateRecap(key, "day", TimeFormat.dateLabel(candidate), dayContext(items))
    }

    // Auto week recap: only completed weeks, never the current week.
    LaunchedEffect(autoWeekRecap, recordings.size, weekRecaps.size, chatProvider?.id) {
        if (!autoWeekRecap || chatProvider == null) return@LaunchedEffect
        val thisWeek = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val candidate = byDate.keys
            .filter { it.isBefore(thisWeek) }
            .maxOrNull()
            ?.let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }
            ?: return@LaunchedEffect
        val key = candidate.toString()
        if (weekRecaps.containsKey(key) || key in autoAttempted) return@LaunchedEffect
        val sc = weekScope(candidate)
        if (sc == null) return@LaunchedEffect
        autoAttempted.add(key)
        generateRecap(sc.key, "week", sc.label, sc.context)
    }

    BackHandler(enabled = selectedDate != null) {
        selectedEpochDay = null
    }
    BackHandler(enabled = selectedDate == null && searchOpen) {
        searchOpen = false
        query = ""
    }

    val sheetRecap: DaybookRecap? = scope?.let {
        if (it.kind == "week") weekRecaps[it.key] else dayRecaps[it.key]
    }
    val sheetMessages: List<ChatMessage> = scope?.let {
        if (it.kind == "week") weekChats[it.key].orEmpty() else dayChats[it.key].orEmpty()
    }.orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            if (selectedDate != null) {
                val date = selectedDate!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedEpochDay = null }) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to calendar")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            TimeFormat.dateLabel(date),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NextcloudChip(nextcloud, onOpenNextcloud)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Wordmark(modifier = Modifier.weight(1f))
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) query = "" }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search recordings")
                    }
                    NextcloudChip(nextcloud, onOpenNextcloud)
                }
                Text(
                    text = if (recordings.isEmpty()) "Nothing recorded yet"
                    else "${recordings.size} recording${if (recordings.size == 1) "" else "s"} · ${TimeFormat.approximateMinutes(recordings.sumOf { it.durationMs })}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                if (searchOpen) {
                    Spacer(Modifier.height(10.dp))
                    SearchField(query, { query = it })
                }
            }
        }

        if (selectedDate != null) {
            val date = selectedDate!!
            val items = selectedRecordings
            val key = date.toString()
            val recap = dayRecaps[key]
            val canAsk = items.any { it.hasTranscript || !it.summary.isNullOrBlank() }
            if (items.isNotEmpty() && canAsk) {
                item {
                    Button(
                        onClick = { openDayChat(date) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ask this day")
                    }
                }
            }
            item {
                DayRecapCard(
                    recap = recap,
                    busy = recapBusy == key,
                    enabled = items.isNotEmpty() && canAsk,
                    error = if (recapBusy == key) null else recapError,
                    onGenerate = { generateRecap(key, "day", TimeFormat.dateLabel(date), dayContext(items)) }
                )
            }
            if (items.isNotEmpty() && !canAsk) {
                item {
                    Text(
                        "Transcribe a recording first, then you can ask about this day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (items.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Mic,
                        title = "Nothing recorded on this day",
                        body = "Recordings appear here only when they are captured on this date."
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Recordings",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${items.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(items, key = { it.id }) { recording ->
                    RecordingCard(recording, onClick = { onOpenRecording(recording.id) })
                }
            }
        } else if (query.isNotBlank()) {
            if (filtered.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = "No matches",
                        body = "Try a different word, a speaker label or a topic from the notes."
                    )
                }
            } else {
                val grouped = filtered.groupBy { TimeFormat.dayLabel(it.createdAt) }
                grouped.forEach { (day, dayRecordings) ->
                    item(key = "search_header_$day") {
                        Text(
                            text = day,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                    items(dayRecordings, key = { it.id }) { recording ->
                        RecordingCard(recording, onClick = { onOpenRecording(recording.id) })
                    }
                }
            }
        } else {
            item {
                MonthCalendar(
                    month = month,
                    today = today,
                    selected = null,
                    datesWithRecordings = byDate.filterValues { it.isNotEmpty() }.keys,
                    onMonthChange = { monthText = it.toString() },
                    onSelect = { selectedEpochDay = it.toEpochDay() }
                )
            }
            item {
                val sc = weekScope(today)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "This week",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            TimeFormat.weekLabel(today),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { scope = sc }, enabled = sc != null) {
                        Text(if (sc != null && weekRecaps[sc.key] != null) "Open week recap" else "Week recap")
                    }
                }
            }
            if (recordings.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ChronikMark(modifier = Modifier.size(124.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Your conversations,\nremembered.",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Record a meeting, lecture or voice memo. Chronik keeps the audio on this device and turns it into notes through your own AI provider.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onRecord) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Record first note")
                        }
                        TextButton(onClick = onAddProvider) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add an AI provider")
                        }
                    }
                }
            } else {
                item {
                    Text(
                        "Tap a day to see that day's recordings and recap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }

    scope?.let { active ->
        ModalBottomSheet(
            onDismissRequest = { scope = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            DaybookSheet(
                scope = active,
                recap = sheetRecap,
                messages = sheetMessages,
                recapBusy = recapBusy == active.key,
                recapError = if (recapBusy == active.key) null else recapError,
                chatBusy = chatBusy,
                chatError = chatError,
                onDismiss = { scope = null },
                onGenerateRecap = {
                    generateRecap(active.key, active.kind, active.label, active.context)
                },
                onSend = { sendQuestion(it) }
            )
        }
    }
}

@Composable
private fun DayRecapCard(
    recap: DaybookRecap?,
    busy: Boolean,
    enabled: Boolean,
    error: String?,
    onGenerate: () -> Unit
) {
    var expanded by remember(recap?.key, recap?.createdAt) { mutableStateOf(false) }
    val longRecap = recap != null && recap.markdown.length > 700
    ChronikCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Day recap",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                } else {
                    TextButton(onClick = onGenerate, enabled = enabled) {
                        Text(if (recap == null) "Generate" else "Regenerate")
                    }
                }
            }
            if (recap != null && recap.markdown.isNotBlank()) {
                val shown = if (expanded || !longRecap) recap.markdown
                else recap.markdown.take(650).trimEnd() + "…"
                MarkdownBlocks(markdown = shown)
                if (longRecap) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Show less" else "Show full recap")
                    }
                }
                if (recap.model.isNotBlank() || recap.provider.isNotBlank()) {
                    Text(
                        listOf(recap.model, recap.provider).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    if (enabled) "A short recap of this day, made from all its recordings."
                    else "No recap yet. Transcribe a recording first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!error.isNullOrBlank()) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun MonthCalendar(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate?,
    datesWithRecordings: Set<LocalDate>,
    onMonthChange: (YearMonth) -> Unit,
    onSelect: (LocalDate) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(month) {
                var dragTotal = 0f
                val threshold = 64.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        dragTotal += dragAmount
                        change.consume()
                    },
                    onDragEnd = {
                        when {
                            dragTotal <= -threshold -> onMonthChange(month.plusMonths(1))
                            dragTotal >= threshold -> onMonthChange(month.minusMonths(1))
                        }
                        dragTotal = 0f
                    },
                    onDragCancel = { dragTotal = 0f }
                )
            },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonthChange(month.minusMonths(1)) }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month")
                }
                Text(
                    TimeFormat.monthTitle(month),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
                IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month")
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val offset = month.atDay(1).dayOfWeek.value - 1
            val length = month.lengthOfMonth()
            for (row in 0 until 6) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val dayNumber = row * 7 + col - offset + 1
                        if (dayNumber in 1..length) {
                            val date = month.atDay(dayNumber)
                            val isToday = date == today
                            val isSelected = date == selected
                            val hasRecordings = datesWithRecordings.contains(date)
                            Box(
                                modifier = Modifier.weight(1f).height(46.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                                    isToday -> MaterialTheme.colorScheme.surfaceContainerHigh
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .clickable { onSelect(date) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            dayNumber.toString(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                                isToday -> MaterialTheme.colorScheme.tertiary
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (hasRecordings) MaterialTheme.colorScheme.tertiary
                                                else Color.Transparent
                                            )
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f).height(46.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DaybookSheet(
    scope: DaybookScope,
    recap: DaybookRecap?,
    messages: List<ChatMessage>,
    recapBusy: Boolean,
    recapError: String?,
    chatBusy: Boolean,
    chatError: String?,
    onDismiss: () -> Unit,
    onGenerateRecap: () -> Unit,
    onSend: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var tab by remember(scope.key) { mutableStateOf("chat") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 12.dp)
    ) {
        Text(
            if (scope.kind == "week") "This week" else "This day",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            if (scope.kind == "week") scope.label else scope.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = tab == "chat",
                onClick = { tab = "chat" },
                label = { Text("Chat") }
            )
            FilterChip(
                selected = tab == "recap",
                onClick = { tab = "recap" },
                label = { Text("Recap") }
            )
        }
        Spacer(Modifier.height(8.dp))
        if (tab == "recap") {
        ChronikCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (scope.kind == "week") "Week recap" else "Day recap",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (recapBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    } else {
                        TextButton(onClick = onGenerateRecap) {
                            Text(if (recap == null) "Generate" else "Regenerate")
                        }
                    }
                }
                if (recap != null && recap.markdown.isNotBlank()) {
                    MarkdownBlocks(markdown = recap.markdown)
                } else {
                    Text(
                        "Generate a recap from all the recordings in this ${if (scope.kind == "week") "week" else "day"}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!recapError.isNullOrBlank()) {
                    Text(recapError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        } else {
        Spacer(Modifier.height(10.dp))
        Text(
            if (scope.kind == "week") "Ask about this week" else "Ask about this day",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (messages.isEmpty() && !chatBusy) {
            Text(
                "Ask what happened, what you agreed to, or what is still open. Answers cite recordings and times.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(messages, key = { it.id }) { message ->
                val isUser = message.isUser
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(0.9f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (isUser) {
                                Text(
                                    message.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                MarkdownBlocks(markdown = message.text)
                            }
                        }
                    }
                }
            }
            if (chatBusy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Text("Thinking…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (!chatError.isNullOrBlank()) {
            Text(chatError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f).height(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (input.isBlank()) {
                            Text(
                                "Ask about this ${if (scope.kind == "week") "week" else "day"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            IconButton(
                onClick = {
                    val question = input.trim()
                    if (question.isNotBlank() && !chatBusy) {
                        input = ""
                        onSend(question)
                    }
                },
                enabled = input.isNotBlank() && !chatBusy,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Send, contentDescription = "Send")
            }
        }
        }
    }
}

@Composable
private fun NextcloudChip(config: NextcloudConfig, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (config.connected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                if (config.connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (config.connected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (config.connected) "Nextcloud" else "Back up",
                style = MaterialTheme.typography.labelSmall,
                color = if (config.connected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (value.isBlank()) {
                    Text(
                        "Search recordings, speakers, ideas",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotBlank()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingCard(recording: Recording, onClick: () -> Unit) {
    val recipe = recipeById(recording.recipeId)
    val busy = recording.isBusy
    ChronikCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildMeta(recording),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                when {
                    busy -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    recording.status == RecordingStatus.ERROR -> StatusPill(
                        text = "Error",
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer
                    )
                    recording.backedUpAt != null -> StatusPill(
                        text = "Backed up",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    recording.nextcloudPath != null -> StatusPill(
                        text = "Needs backup",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            if (recording.gist.isNotBlank()) {
                Text(
                    text = recording.gist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (busy) {
                ThinProgress()
                Text(
                    text = if (recording.status == RecordingStatus.TRANSCRIBING) "Transcribing with your provider…"
                    else "Writing notes with your provider…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(text = recipe.name)
                    if (recording.speakerCount > 0) {
                        StatusPill(
                            text = "${recording.speakerCount} speaker${if (recording.speakerCount == 1) "" else "s"}"
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = when {
                            !recording.hasTranscript -> "Needs transcript"
                            recording.summary.isNullOrBlank() -> "Ready for notes"
                            else -> "v${maxOf(1, recording.summaryVersion)} notes"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!recording.hasTranscript) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun buildMeta(recording: Recording): String = buildList {
    add(TimeFormat.duration(recording.durationMs))
    add(recipeById(recording.recipeId).name)
    if (recording.photos.isNotEmpty()) add("${recording.photos.size} photo${if (recording.photos.size == 1) "" else "s"}")
    if (recording.marks.isNotEmpty()) add("${recording.marks.size} mark${if (recording.marks.size == 1) "" else "s"}")
    if (recording.tasks.isNotEmpty()) add("${recording.tasks.count { !it.done }} task${if (recording.tasks.count { !it.done } == 1) "" else "s"}")
}.joinToString(" · ")
