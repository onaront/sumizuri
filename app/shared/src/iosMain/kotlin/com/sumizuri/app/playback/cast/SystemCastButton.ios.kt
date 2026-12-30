package com.sumizuri.app.playback.cast

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import platform.AVKit.AVRoutePickerView
import platform.UIKit.UIColor

@Composable
actual fun SystemCastButton(modifier: Modifier) = UIKitView(
    factory = {
        AVRoutePickerView().apply {
            prioritizesVideoDevices = true
            backgroundColor = UIColor.clearColor
        }
    },
    modifier = modifier,
)
