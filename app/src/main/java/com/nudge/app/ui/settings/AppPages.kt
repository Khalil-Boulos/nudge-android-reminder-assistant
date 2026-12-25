package com.nudge.app.ui.settings

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon as SystemIcon
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nudge.app.BuildConfig
import com.nudge.app.R
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.settings.ThemeMode
import com.nudge.app.domain.settings.WeekStart
import com.nudge.app.ui.capture.CaptureTileService
import com.nudge.app.ui.components.BoxedField
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ColorChoice
import com.nudge.app.ui.components.ConfirmDialog
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.IconCatalog
import com.nudge.app.ui.components.IconChoice
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.SettingRow
import com.nudge.app.ui.components.SheetRow
import com.nudge.app.ui.components.SwitchRow
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.ToneIcon
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium

@Composable
fun AppearancePage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(settings.userName) }
    DetailScaffold(onBack, title = "Appearance", spacing = 16.dp) {
        item {
            Group("Theme") {
                SegmentedChoice(
                    listOf(ThemeMode.SYSTEM to "Automatic", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), settings.theme,
                    { mode -> viewModel.change { it.copy(theme = mode) } }, Modifier.padding(14.dp),
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Hairline(inset = 18.dp)
                    SwitchRow("Colors from my wallpaper", settings.useWallpaperColors, { isOn -> viewModel.change { it.copy(useWallpaperColors = isOn) } }, text = "Instead of Nudge\u2019s own look")
                }
            }
        }
        item {
            Group("Weeks start on") {
                SegmentedChoice(
                    listOf(WeekStart.SYSTEM to "Automatic", WeekStart.MONDAY to "Mon", WeekStart.SUNDAY to "Sun", WeekStart.SATURDAY to "Sat"), settings.weekStart,
                    { day -> viewModel.change { it.copy(weekStart = day) } }, Modifier.padding(14.dp),
                )
            }
        }
        item {
            Group("Your name", note = "For the greeting on your dashboard. Leave it empty if you prefer.") {
                BoxedField(name, { text -> name = text; viewModel.change { it.copy(userName = text.trim()) } }, "Your name", Modifier.padding(14.dp), maxLength = 40)
            }
        }
    }
}

@Composable
fun CategoriesPage(categories: List<Category>, viewModel: SettingsViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<Category?>(null) }
    DetailScaffold(onBack, title = "Categories", spacing = 14.dp) {
        item {
            NudgeCard(Modifier.fillMaxWidth()) {
                categories.forEachIndexed { index, category ->
                    if (index > 0) Hairline(inset = 70.dp)
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Edit") { editing = category }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToneIcon(IconCatalog.vector(category.icon), NudgeTheme.tone(category.color), size = 38.dp)
                        Text(category.name, style = MaterialTheme.typography.bodyLarge.medium(), color = NudgeTheme.colors.ink)
                    }
                }
            }
        }
        item {
            NudgeButton(
                "New category", { editing = Category(name = "", color = unusedColor(categories), icon = "label") }, Modifier.fillMaxWidth(),
                kind = ButtonKind.SECONDARY, icon = Icons.Rounded.Add,
            )
        }
    }
    editing?.let { category -> CategorySheet(category, canDelete = category.id != 0L && categories.size > 1, viewModel) { editing = null } }
}

private fun unusedColor(categories: List<Category>): CategoryColor =
    CategoryColor.entries.firstOrNull { color -> categories.none { it.color == color } } ?: CategoryColor.BLUE

@Composable
private fun CategorySheet(category: Category, canDelete: Boolean, viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(category) }
    var isTaken by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    NudgeSheet(onDismiss, title = if (category.id == 0L) "New category" else "Edit category") { sheet ->
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BoxedField(draft.name, { draft = draft.copy(name = it); isTaken = false }, "Name", maxLength = 24)
            if (isTaken) Text("There already is a category with this name.", style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.signalText)
            ColorChoice(draft.color, { draft = draft.copy(color = it) })
            IconChoice(IconCatalog.categories, draft.icon, draft.color, { draft = draft.copy(icon = it) })
        }
        SheetRow(Modifier.padding(top = 18.dp)) {
            if (canDelete) NudgeButton("Delete", { isDeleting = true }, Modifier.weight(1f), kind = ButtonKind.SECONDARY)
            NudgeButton("Save", { viewModel.saveCategory(draft) { isSaved -> if (isSaved) sheet.close(onDismiss) else isTaken = true } }, Modifier.weight(1f), enabled = draft.name.isNotBlank())
        }
        if (isDeleting) {
            ConfirmDialog(
                "Delete \u201C${category.name}\u201D?", "Its tasks are kept and move to another category.", "Delete",
                onConfirm = { sheet.close { onDismiss(); viewModel.deleteCategory(category) } }, onDismiss = { isDeleting = false },
            )
        }
    }
}

/** The ways into Nudge that skip opening it, and what the quick field understands. */
@Composable
fun QuickCapturePage(onBack: () -> Unit) {
    val context = LocalContext.current
    DetailScaffold(onBack, title = "Quick capture", spacing = 16.dp) {
        item {
            Group("From anywhere") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SettingRow("Quick Settings", text = "Swipe down and tap \u201CNew reminder\u201D", icon = Icons.Rounded.SpaceDashboard) {
                        TextAction("Add", { addTile(context) }, color = NudgeTheme.colors.signalText)
                    }
                } else {
                    SettingRow("Quick Settings", text = "Edit the tiles at the top of your screen and add \u201CNew reminder\u201D", icon = Icons.Rounded.SpaceDashboard)
                }
                Hairline(inset = 56.dp)
                SettingRow("App icon", text = "Touch and hold it, then choose \u201CNew reminder\u201D", icon = Icons.Rounded.AppShortcut)
                Hairline(inset = 56.dp)
                SettingRow("Share", text = "Share a link or text from any app with Nudge", icon = Icons.Rounded.IosShare)
                Hairline(inset = 56.dp)
                SettingRow("Selected text", text = "Select words, then \u201CRemind me\u201D", icon = Icons.Rounded.SelectAll)
            }
        }
        item {
            Group("What you can write or say", note = "Whatever Nudge understands lights up while you type. If it got something wrong, tap the value below the text to change it.") {
                EXAMPLES.forEachIndexed { index, (text, meaning) ->
                    if (index > 0) Hairline(inset = 18.dp)
                    SettingRow("\u201C$text\u201D", text = meaning)
                }
            }
        }
    }
}

private val EXAMPLES = listOf(
    "Remind me to study at 7 PM" to "Today, or tomorrow if it is already past seven",
    "Pay the internet bill tomorrow" to "A task for the whole day",
    "Call Sam every Sunday" to "Comes back every week",
    "Take pills daily at 8am and 8pm" to "Several times a day",
    "Water the plants every 3 days" to "Any rhythm you like",
    "Check my application next week" to "Starts on Monday",
    "Submit the report on Friday at 5, urgent" to "With a priority",
    "Stretch in 20 minutes" to "Counting from now",
)

@Composable
fun AboutPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = NudgeTheme.colors
    var showsLicence by remember { mutableStateOf(false) }
    DetailScaffold(onBack, title = "About", spacing = 16.dp) {
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_notification), contentDescription = null, tint = colors.signal, modifier = Modifier.size(64.dp))
                Text("Nudge", style = MaterialTheme.typography.headlineLarge, color = colors.ink, modifier = Modifier.padding(top = 12.dp))
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
            }
        }
        item {
            Group(note = "Built with Android Jetpack, Kotlin and Material components, which are available under the Apache License 2.0.") {
                SettingRow("No account, no ads, no tracking", text = "Nudge works completely offline and has no access to the internet.")
                Hairline(inset = 18.dp)
                NavigationRow("Typeface: Onest", { showsLicence = true }, text = "SIL Open Font License 1.1")
            }
        }
    }
    if (showsLicence) {
        var licence by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { licence = context.assets.open("licenses/onest.txt").bufferedReader().use { it.readText() } }
        NudgeSheet({ showsLicence = false }, title = "Onest") {
            Text(licence, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(horizontal = 24.dp))
        }
    }
}

private fun addTile(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    context.getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(context, CaptureTileService::class.java), context.getString(R.string.tile_label), SystemIcon.createWithResource(context, R.drawable.ic_notification), context.mainExecutor,
    ) { }
}
