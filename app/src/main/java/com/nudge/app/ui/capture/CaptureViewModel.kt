package com.nudge.app.ui.capture

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.capture.Capture
import com.nudge.app.domain.capture.CategorySuggester
import com.nudge.app.domain.capture.QuickCaptureParser
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.ui.tasks.confirmation
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** One capture from the first letter to "Add". Parsing happens as the user types, so what they see is what they get. */
class CaptureViewModel(private val container: AppContainer, private val dayFirst: Boolean, private val saved: SavedStateHandle) : ViewModel() {

    private var parser = QuickCaptureParser(dayFirst = dayFirst)
    private var settings = Settings()

    var categories by mutableStateOf(emptyList<Category>())
        private set
    var text by mutableStateOf(saved.get<String>(TEXT).orEmpty().let { TextFieldValue(it, TextRange(it.length)) })
        private set
    var capture by mutableStateOf(Capture(""))
        private set
    var edits by mutableStateOf(CaptureEdits())
        private set

    val now: LocalDateTime get() = container.clock.local()
    val draft: TaskDraft get() = edits.applyTo(TaskDraft.of(capture, settings), now)
    val alertPolicy get() = settings.alertPolicy

    init {
        refresh()
    }

    /** In the app this model outlives a single capture, and categories and defaults may have changed since the last one. */
    private fun refresh() {
        viewModelScope.launch {
            val known = container.categories.all()
            settings = container.settings.current()
            parser = QuickCaptureParser(known, CategorySuggester(known, container.tasks.filedTitles()), dayFirst)
            categories = known
            parse()
        }
    }

    /** Begins a new capture, optionally with something already written or a day already chosen. */
    fun start(text: String = "", date: LocalDate? = null, description: String = "") {
        this.text = TextFieldValue(text, TextRange(text.length))
        edits = CaptureEdits(assumedDate = date, description = description)
        parse()
        refresh()
    }

    /** Begins with text from another app. Its first line becomes the task, the rest goes into the details. */
    fun startWithShared(shared: String, subject: String?) {
        val lines = shared.trim().lines()
        val title = subject?.trim()?.ifEmpty { null } ?: lines.first().trim()
        val rest = if (title == lines.first().trim()) lines.drop(1).joinToString("\n").trim() else shared.trim()
        if (title.length <= MAX_SHARED_TITLE) start(title, description = rest) else start(title.take(MAX_SHARED_TITLE).substringBeforeLast(' ').trim() + "\u2026", description = shared.trim())
    }

    fun type(value: TextFieldValue) {
        val changed = value.text != text.text
        text = if (value.text.length <= MAX_LENGTH) value else value.copy(text = value.text.take(MAX_LENGTH))
        if (changed) parse()
    }

    /** Adds what was spoken to what is already there. */
    fun dictate(spoken: String) {
        val joined = listOf(text.text.trim(), spoken.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        type(TextFieldValue(joined, TextRange(joined.length)))
    }

    fun edit(change: (CaptureEdits) -> CaptureEdits) {
        edits = change(edits)
    }

    /** Saves in the app's scope and hands the confirmation to [onAdded]. */
    fun add(onAdded: (id: Long, confirmation: String) -> Unit) {
        val draft = draft
        if (!draft.isSavable) return
        container.scope.launch {
            val id = container.taskActions.create(draft, TaskDraft.fallbackCategory(container.categories.all()))
            onAdded(id, container.confirmation(id))
        }
    }

    private fun parse() {
        saved[TEXT] = text.text
        capture = parser.parse(text.text, now)
    }

    private companion object {
        const val TEXT = "text"
        const val MAX_LENGTH = 1_000
        const val MAX_SHARED_TITLE = 120
    }
}
