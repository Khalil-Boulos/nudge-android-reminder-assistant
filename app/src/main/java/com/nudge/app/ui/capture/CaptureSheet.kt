package com.nudge.app.ui.capture

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.capture.CaptureToken
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.domain.task.TaskLifecycle
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.TimeDialog
import com.nudge.app.ui.components.ValueChip
import com.nudge.app.ui.components.WhenSheet
import com.nudge.app.ui.tasks.RepeatSheet
import com.nudge.app.ui.tasks.label
import com.nudge.app.ui.theme.NudgeTheme
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

private enum class Panel { DAY, TIME, REPEAT, PRIORITY, CATEGORY }
private enum class Dialog { DAY, TIME, REPEAT }

/** Write (or say) it, see what Nudge understood, correct it with a tap if needed, done. */
@Composable
fun CaptureSheet(viewModel: CaptureViewModel, onAdded: (Long, String) -> Unit, onMore: (TaskDraft) -> Unit, onDismiss: () -> Unit, startWithVoice: Boolean = false) {
    NudgeSheet(onDismiss) { sheet ->
        CaptureContent(
            viewModel, startWithVoice,
            onAdd = { viewModel.add(onAdded); sheet.close(onDismiss) },
            onMore = { val draft = viewModel.draft; sheet.close { onDismiss(); onMore(draft) } },
        )
    }
}

@Composable
fun CaptureContent(viewModel: CaptureViewModel, startWithVoice: Boolean, onAdd: () -> Unit, onMore: () -> Unit) {
    val colors = NudgeTheme.colors
    val context = LocalContext.current
    val draft = viewModel.draft
    var panel by remember { mutableStateOf<Panel?>(null) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val canListen = remember { canUseVoice(context) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(viewModel::dictate)
    }
    val listen = { try { voice.launch(speechIntent()) } catch (_: ActivityNotFoundException) { } }
    var hasListened by remember { mutableStateOf(false) }

    // The keyboard only answers once this window has the focus.
    LaunchedEffect(isWindowFocused) {
        if (!isWindowFocused) return@LaunchedEffect
        if (startWithVoice && canListen && !hasListened) {
            hasListened = true
            listen()
        } else {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    Column(Modifier.fillMaxWidth()) {
        val style = MaterialTheme.typography.titleLarge
        BasicTextField(
            value = viewModel.text, onValueChange = viewModel::type,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).heightIn(min = 56.dp).focusRequester(focus)
                .semantics { contentDescription = PLACEHOLDER },
            textStyle = style.copy(color = colors.ink), cursorBrush = SolidColor(colors.signal), maxLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { if (draft.isSavable) onAdd() },
            visualTransformation = Understood(viewModel.capture.tokens, SpanStyle(color = colors.signalText, background = colors.signalSoft)),
            decorationBox = { field ->
                Box {
                    if (viewModel.text.text.isEmpty()) Text(PLACEHOLDER, style = style, color = colors.inkSecondary)
                    field()
                }
            },
        )
        Preview(draft, viewModel, Modifier.padding(horizontal = 24.dp))
        if (draft.description.isNotEmpty()) {
            Text(
                draft.description, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp),
            )
        }
        ValueRow(draft, viewModel, panel, Modifier.padding(top = 14.dp)) { panel = if (panel == it) null else it }
        Panel.entries.forEach { entry ->
            AnimatedVisibility(panel == entry, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                PanelChoices(entry, draft, viewModel, openDialog = { dialog = it }, onChosen = { panel = null })
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canListen) RoundIconButton(Icons.Rounded.Mic, "Speak", listen)
            NudgeButton("More options", onMore, kind = ButtonKind.QUIET)
            Spacer(Modifier.weight(1f))
            NudgeButton("Add", onAdd, icon = Icons.Rounded.Check, enabled = draft.isSavable)
        }
    }

    val formats = LocalFormats.current
    when (dialog) {
        Dialog.DAY -> WhenSheet(
            "Which day?", draft.date, emptyList(), viewModel.now, { date, _ -> viewModel.edit { it.copy(date = Picked(date)) } }, { dialog = null }, withTimes = false,
        )
        Dialog.TIME -> TimeDialog(
            draft.times.firstOrNull() ?: LocalTime.of((viewModel.now.hour + 1).coerceAtMost(23), 0), formats.is24Hour,
            { time -> viewModel.edit { it.copy(times = listOf(time)) } }, { dialog = null },
        )
        Dialog.REPEAT -> RepeatSheet(
            draft.recurrence, draft.date ?: viewModel.now.toLocalDate(), viewModel.now, { rule -> viewModel.edit { it.copy(recurrence = Picked(rule)) } }, { dialog = null },
        )
        null -> Unit
    }
}

private const val PLACEHOLDER = "Remind me to\u2026"

/** The result in one line: what it will be called and when Nudge will speak up. */
@Composable
private fun Preview(draft: TaskDraft, viewModel: CaptureViewModel, modifier: Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val now = viewModel.now
    val first = draft.schedule?.let { TaskLifecycle.initialSlot(it, it.startDate, now) }
    Text(
        buildAnnotatedString {
            when {
                draft.title.isBlank() && first == null -> append("Try \u201CStudy at 7 PM\u201D or \u201CCall Sam every Sunday\u201D")
                else -> {
                    if (draft.title.isNotBlank()) {
                        withStyle(SpanStyle(color = colors.ink)) { append(draft.title) }
                        append("  \u00B7  ")
                    }
                    append(if (first == null) "no reminder yet" else formats.slotInSentence(first, now.toLocalDate()))
                }
            }
        },
        style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

@Composable
private fun ValueRow(draft: TaskDraft, viewModel: CaptureViewModel, open: Panel?, modifier: Modifier, onOpen: (Panel) -> Unit) {
    val formats = LocalFormats.current
    val today = viewModel.now.toLocalDate()
    fun edit(change: (CaptureEdits) -> CaptureEdits): () -> Unit = { viewModel.edit(change) }
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val date = draft.date
        ValueChip(
            date?.let { formats.day(it, today) } ?: "Day", Icons.Rounded.CalendarMonth, { onOpen(Panel.DAY) }, isSet = date != null, isOpen = open == Panel.DAY,
            onClear = if (date != null) edit { it.copy(date = Picked(null), times = null, recurrence = null) } else null,
        )
        ValueChip(
            if (draft.times.isEmpty()) "Time" else formats.times(draft.times), Icons.Rounded.Schedule, { onOpen(Panel.TIME) }, isSet = draft.times.isNotEmpty(), isOpen = open == Panel.TIME,
            onClear = if (draft.times.isNotEmpty()) edit { it.copy(times = emptyList()) } else null,
        )
        val rule = draft.recurrence
        ValueChip(
            if (rule != null && date != null) formats.repeat(rule, date) else "Repeat", Icons.Rounded.Repeat, { onOpen(Panel.REPEAT) }, isSet = rule != null, isOpen = open == Panel.REPEAT,
            onClear = if (rule != null) edit { it.copy(recurrence = Picked(null)) } else null,
        )
        ValueChip(draft.priority.label(), Icons.Rounded.Flag, { onOpen(Panel.PRIORITY) }, isSet = draft.priority != Priority.MEDIUM, isOpen = open == Panel.PRIORITY)
        val category = viewModel.categories.firstOrNull { it.id == draft.categoryId } ?: viewModel.categories.firstOrNull()
        ValueChip(
            category?.name ?: "Category", Icons.Rounded.LocalOffer, { onOpen(Panel.CATEGORY) }, isOpen = open == Panel.CATEGORY,
            dot = category?.let { NudgeTheme.tone(it.color).fill },
        )
    }
}

/** The likely answers for one value, right below its chip, so the keyboard can stay open. */
@Composable
private fun PanelChoices(panel: Panel, draft: TaskDraft, viewModel: CaptureViewModel, openDialog: (Dialog) -> Unit, onChosen: () -> Unit) {
    val formats = LocalFormats.current
    val now = viewModel.now
    val today = now.toLocalDate()
    fun choose(change: (CaptureEdits) -> CaptureEdits): () -> Unit = { viewModel.edit(change); onChosen() }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (panel) {
            Panel.DAY -> {
                listOf(
                    "Today" to today, "Tomorrow" to today.plusDays(1), "Weekend" to today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)),
                    "Next week" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)),
                ).distinctBy { it.second }.forEach { (label, day) -> ChoiceChip(label, draft.date == day, choose { it.copy(date = Picked(day)) }) }
                ChoiceChip("Pick a day", false, { openDialog(Dialog.DAY) })
            }
            Panel.TIME -> {
                TIMES.forEach { time -> ChoiceChip(formats.time(time), draft.times == listOf(time), choose { it.copy(times = listOf(time)) }) }
                ChoiceChip("Pick a time", false, { openDialog(Dialog.TIME) })
            }
            Panel.REPEAT -> {
                val start = draft.date ?: today
                val rules = listOf(Recurrence.daily(), Recurrence.weekly(*Recurrence.WEEKDAYS.toTypedArray()), Recurrence.weekly(start.dayOfWeek), Recurrence.monthly())
                rules.forEach { rule -> ChoiceChip(formats.repeat(rule, start), draft.recurrence == rule, choose { it.copy(recurrence = Picked(rule)) }) }
                ChoiceChip("Custom", false, { openDialog(Dialog.REPEAT) })
            }
            Panel.PRIORITY -> Priority.entries.forEach { priority ->
                ChoiceChip(priority.label(), draft.priority == priority, choose { it.copy(priority = priority) })
            }
            Panel.CATEGORY -> viewModel.categories.forEach { category ->
                ChoiceChip(category.name, draft.categoryId == category.id, choose { it.copy(categoryId = category.id) }, dot = NudgeTheme.tone(category.color).fill)
            }
        }
    }
}

private val TIMES = listOf(9, 12, 15, 18, 20).map { LocalTime.of(it, 0) }

/** Marks the words that were understood while they are being typed. */
private class Understood(private val tokens: List<CaptureToken>, private val style: SpanStyle) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val marked = buildAnnotatedString {
            append(text)
            tokens.forEach { token ->
                val end = token.end.coerceAtMost(text.length)
                if (token.start < end) addStyle(style, token.start, end)
            }
        }
        return TransformedText(marked, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is Understood && other.tokens == tokens && other.style == style
    override fun hashCode() = tokens.hashCode()
}

private fun speechIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en")
    .putExtra(RecognizerIntent.EXTRA_PROMPT, "What should I remind you of?")

fun canUseVoice(context: Context): Boolean = speechIntent().resolveActivity(context.packageManager) != null
