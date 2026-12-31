package com.sumizuri.app.feature.title.chapter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.anilist.ShowEpisode
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.player.EpisodeKind
import com.sumizuri.app.feature.player.overlay.kindWord
import com.sumizuri.app.feature.title.ChapterItem
import com.sumizuri.app.feature.title.TitleState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.milliseconds

// A page that is left again this soon asks nothing.
private const val SettleMs = 800L

// The most seasons that are looked up for one list, as each is a question of its own.
private const val MostSeasons = 4

// The episodes with the fillers and recaps among them marked, for an anime of the library while the person wants them marked.
@Composable
internal fun withFillers(state: TitleState, episodes: List<ChapterItem>): List<ChapterItem> {
    val container = LocalAppContainer.current
    val on by remember(container) {
        container.playerPrefs.prefs
            .map { it.fillerMarks }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val title = state.title?.takeIf { on && it.kind == Kind.Anime && it.inLibrary && !state.preview }
    // One episode of each season is enough to find its show, and all of its marks come with it.
    val firsts = remember(episodes, title == null) {
        if (title == null) return@remember emptyList()
        episodes
            .filter { it.number >= 1 && it.number % 1.0 == 0.0 }
            .groupBy { it.season }
            .values
            .map { season -> season.minBy { it.number }.id }
            .take(MostSeasons)
    }
    val marks by produceState(emptyMap<Long, EpisodeKind>(), title?.id, firsts) {
        if (firsts.isEmpty()) return@produceState
        delay(SettleMs.milliseconds)
        val all = episodes.map { ShowEpisode(it.id, it.number, it.season) }
        for (first in firsts) {
            val place = container.library.chapterPlace(first) ?: continue
            value = value + container.fillers.of(place, all)
        }
    }
    return remember(episodes, marks) {
        if (marks.isEmpty()) episodes else episodes.map { one -> marks[one.id]?.let { one.copy(mark = it) } ?: one }
    }
}

// Says that an episode is a filler or a recap, in a small quiet pill beside its name.
@Composable
internal fun FillerPill(kind: EpisodeKind, modifier: Modifier = Modifier, over: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        kindWord(kind),
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (over) Color.Black.copy(alpha = 0.62f) else colors.tertiary.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (over) Color.White else colors.tertiary,
        maxLines = 1,
    )
}
