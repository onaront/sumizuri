package com.sumizuri.app.playback.cast

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// The button of the system that picks where to play, for an iPhone. The others here draw nothing.
@Composable
expect fun SystemCastButton(modifier: Modifier)
