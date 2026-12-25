package com.nudge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme

/** The large title every tab except Home starts with. */
@Composable
fun TabTitle(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineLarge, color = NudgeTheme.colors.ink, modifier = Modifier.weight(1f).semantics { heading() })
        actions()
    }
}

/** The scrolling body of a tab: centred on wide screens, clear of the status bar and the bottom bar. */
@Composable
fun TabList(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    spacing: Dp = 10.dp,
    /** Room for a floating button, so it never covers the last row. */
    bottomRoom: Dp = 88.dp,
    content: LazyListScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = MaxContentWidth).fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = ScreenPadding, end = ScreenPadding,
                top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + bottomRoom,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** A screen on top of the tabs: a slim bar with a way back, scrolling content, and optionally a fixed footer. */
@Composable
fun DetailScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    navigation: @Composable () -> Unit = { BackButton(onBack) },
    actions: @Composable RowScope.() -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    spacing: Dp = 12.dp,
    content: LazyListScope.() -> Unit,
) {
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Column(modifier.fillMaxSize().background(NudgeTheme.colors.background).windowInsetsPadding(sides)) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigation()
            Text(
                title, style = MaterialTheme.typography.titleLarge, color = NudgeTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { if (title.isNotEmpty()) heading() },
            )
            actions()
        }
        val bottom = WindowInsets.navigationBars.union(WindowInsets.ime)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = MaxContentWidth).fillMaxSize(),
                state = state,
                contentPadding = PaddingValues(
                    start = ScreenPadding, end = ScreenPadding, top = 4.dp,
                    bottom = 24.dp + if (footer == null) bottom.asPaddingValues().calculateBottomPadding() else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = content,
            )
        }
        if (footer != null) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(bottom.only(WindowInsetsSides.Bottom)), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp)) { footer() }
            }
        }
    }
}
