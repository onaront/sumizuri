package com.sumizuri.app.feature.player.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_timing_hint
import com.sumizuri.app.shared.resources.player_timing_less
import com.sumizuri.app.shared.resources.player_timing_more
import com.sumizuri.app.shared.resources.player_timing_reset
import com.sumizuri.app.shared.resources.player_timing_value
import com.sumizuri.app.ui.kit.card.CardPlace
import com.sumizuri.app.ui.kit.card.cardRow
import com.sumizuri.app.ui.language.stringResource
import kotlin.math.abs

// How far one press moves the subtitles or the sound.
private const val StepMs = 100L

// A time in milliseconds as seconds with its sign, such as +0.3 or -1.2.
internal fun delayText(ms: Long): String {
    val tenths = abs(ms) % 1000 / 10
    val sign = if (ms > 0) {
        "+"
    } else if (ms < 0) {
        "-"
    } else {
        ""
    }
    return "$sign${abs(ms) / 1000}." + tenths.toString().padStart(2, '0')
}

// The row that moves the subtitles or the sound earlier or later, a tenth of a second at a press, with a way back to zero.
@Composable
internal fun DelayRow(title: String, ms: Long, onSet: (Long) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().cardRow(CardPlace(0, 1)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(Res.string.player_timing_hint),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.outline,
            )
        }
        if (ms != 0L) {
            IconButton({ onSet(0) }) {
                Icon(Icons.Outlined.RestartAlt, stringResource(Res.string.player_timing_reset))
            }
        }
        IconButton(
            { onSet(ms - StepMs) },
        ) { Icon(Icons.Outlined.Remove, stringResource(Res.string.player_timing_less)) }
        Text(
            stringResource(Res.string.player_timing_value, delayText(ms)),
            Modifier.widthIn(min = 64.dp),
            fontWeight = FontWeight.SemiBold,
            color = if (ms == 0L) scheme.onSurfaceVariant else scheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        IconButton({ onSet(ms + StepMs) }) { Icon(Icons.Outlined.Add, stringResource(Res.string.player_timing_more)) }
    }
}
