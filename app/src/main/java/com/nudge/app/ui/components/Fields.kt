package com.nudge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme

/** Text input without any box of its own; whatever surrounds it provides the frame. */
@Composable
fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    singleLine: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    maxLength: Int = 4_000,
) {
    val colors = NudgeTheme.colors
    val editing = remember { Editing(value) }
    editing.receive(value)
    BasicTextField(
        value = editing.field,
        onValueChange = { new -> editing.type(new, maxLength)?.let(onValueChange) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        textStyle = style.copy(color = colors.ink),
        singleLine = singleLine,
        cursorBrush = SolidColor(colors.signal),
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
        keyboardActions = KeyboardActions { onImeAction?.invoke() ?: defaultKeyboardAction(imeAction) },
        decorationBox = { field ->
            Box {
                if (editing.field.text.isEmpty()) Text(placeholder, style = style, color = colors.inkSecondary)
                field()
            }
        },
    )
}

/**
 * What is in a text field right now. The text it belongs to often lives in a view model and comes back a moment
 * after it was typed; taking such an echo at face value would swallow whatever was typed since.
 */
private class Editing(private var received: String) {
    var field by mutableStateOf(TextFieldValue(received, TextRange(received.length)))
        private set
    private val sent = ArrayDeque<String>()

    /** Returns the new text, or `null` if only the cursor moved. */
    fun type(new: TextFieldValue, maxLength: Int): String? {
        val before = field.text
        field = if (new.text.length <= maxLength) new else new.text.take(maxLength).let { TextFieldValue(it, TextRange(minOf(new.selection.end, it.length))) }
        return field.text.takeIf { it != before }?.also(sent::addLast)
    }

    fun receive(value: String) {
        if (value == received) return
        received = value
        val echo = sent.indexOf(value)
        if (echo >= 0) {
            repeat(echo + 1) { sent.removeFirst() }
        } else if (value != field.text) {
            sent.clear()
            field = TextFieldValue(value, TextRange(value.length))
        }
    }
}

/** [PlainField] in a filled, rounded frame. */
@Composable
fun BoxedField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    maxLength: Int = 200,
) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(NudgeTheme.colors.inset).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        PlainField(value, onValueChange, placeholder, singleLine = singleLine, imeAction = imeAction, onImeAction = onImeAction, maxLength = maxLength)
    }
}

/** A number with minus and plus; tap the number to type it. */
@Composable
fun NumberField(value: Int, onValueChange: (Int) -> Unit, range: IntRange, modifier: Modifier = Modifier, label: String = "Amount") {
    val colors = NudgeTheme.colors
    var text by remember { mutableStateOf(TextFieldValue(value.toString())) }
    var isFocused by remember { mutableStateOf(false) }
    LaunchedEffect(value, isFocused) { if (!isFocused && text.text != value.toString()) text = TextFieldValue(value.toString()) }
    fun step(by: Int) {
        val next = (value + by).coerceIn(range)
        text = TextFieldValue(next.toString(), TextRange(next.toString().length))
        onValueChange(next)
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.Rounded.Remove, "Less", { step(-1) }, background = colors.inset, enabled = value > range.first)
        BasicTextField(
            value = text,
            onValueChange = { new ->
                val digits = new.text.filter(Char::isDigit).take(4)
                text = if (digits == new.text) new else TextFieldValue(digits, TextRange(digits.length))
                digits.toIntOrNull()?.coerceIn(range)?.let(onValueChange)
            },
            modifier = Modifier.width(76.dp).semantics { contentDescription = label }.onFocusChanged { focus ->
                if (focus.isFocused && !isFocused) text = text.copy(selection = TextRange(0, text.text.length))
                isFocused = focus.isFocused
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.headlineMedium.copy(color = colors.ink, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(colors.signal),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            interactionSource = remember { MutableInteractionSource() },
        )
        RoundIconButton(Icons.Rounded.Add, "More", { step(1) }, background = colors.inset, enabled = value < range.last)
    }
}
