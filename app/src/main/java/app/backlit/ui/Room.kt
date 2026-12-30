package app.backlit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** The app's own window in dp, which on a tablet or an unfolded phone can be split with another app. */
internal val window: DpSize
    @Composable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) } }

/** Wide enough for the tabs to stand at the side: tablets, unfolded phones, and phones on their side. */
internal val railed: Boolean @Composable get() = window.width >= 600.dp

/** Wide enough for two things next to each other. */
internal val twoPanes: Boolean @Composable get() = window.width >= 840.dp
