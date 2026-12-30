package com.sumizuri.app.feature.player.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.player.EpisodeKind
import com.sumizuri.app.feature.player.UpNext
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_filler
import com.sumizuri.app.shared.resources.player_next_in
import com.sumizuri.app.shared.resources.player_next_now
import com.sumizuri.app.shared.resources.player_next_stay
import com.sumizuri.app.shared.resources.player_recap
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkTonalButton
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.numberedName

// The word for an episode that is no part of the story.
@Composable
internal fun kindWord(kind: EpisodeKind): String =
    stringResource(if (kind == EpisodeKind.Filler) Res.string.player_filler else Res.string.player_recap)

// The card that says which episode starts next and in how many seconds, with a way to start it at once or to stay.
@Composable
internal fun UpNextCard(
    next: UpNext,
    kind: EpisodeKind?,
    onGo: () -> Unit,
    onStay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .widthIn(max = 340.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.82f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(Res.string.player_next_in, next.left),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.7f),
        )
        Text(
            listOfNotNull(numberedName(Kind.Anime, next.episode.number, next.episode.name), kind?.let { kindWord(it) })
                .joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InkButton(onGo, Modifier.weight(1f)) { Text(stringResource(Res.string.player_next_now), maxLines = 1) }
            InkTonalButton(
                onStay,
                Modifier.weight(1f),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ),
            ) { Text(stringResource(Res.string.player_next_stay), maxLines = 1) }
        }
    }
}
