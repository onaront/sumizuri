package com.sumizuri.app.feature.tv.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.player.AudioPreference
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.QualityMode
import com.sumizuri.app.data.profile.LocalProfiles
import com.sumizuri.app.feature.player.overlay.speedText
import com.sumizuri.app.feature.profile.ProfileAvatar
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.display_percent
import com.sumizuri.app.shared.resources.onboarding_next
import com.sumizuri.app.shared.resources.player_audio_any
import com.sumizuri.app.shared.resources.player_audio_dub
import com.sumizuri.app.shared.resources.player_audio_sub
import com.sumizuri.app.shared.resources.player_hide_never
import com.sumizuri.app.shared.resources.player_quality_highest
import com.sumizuri.app.shared.resources.player_quality_lowest
import com.sumizuri.app.shared.resources.player_quality_middle
import com.sumizuri.app.shared.resources.player_quality_remember
import com.sumizuri.app.shared.resources.player_set_ambient
import com.sumizuri.app.shared.resources.player_set_audio_pref
import com.sumizuri.app.shared.resources.player_set_hide
import com.sumizuri.app.shared.resources.player_set_skip
import com.sumizuri.app.shared.resources.player_set_speed
import com.sumizuri.app.shared.resources.player_set_sub_size
import com.sumizuri.app.shared.resources.player_set_watched
import com.sumizuri.app.shared.resources.player_size_large
import com.sumizuri.app.shared.resources.player_size_medium
import com.sumizuri.app.shared.resources.player_size_small
import com.sumizuri.app.shared.resources.player_speed_value
import com.sumizuri.app.shared.resources.player_unit_seconds
import com.sumizuri.app.shared.resources.profile_name
import com.sumizuri.app.shared.resources.tv_autoplay
import com.sumizuri.app.shared.resources.tv_done_button
import com.sumizuri.app.shared.resources.tv_done_text
import com.sumizuri.app.shared.resources.tv_done_title
import com.sumizuri.app.shared.resources.tv_library_fresh
import com.sumizuri.app.shared.resources.tv_library_fresh_hint
import com.sumizuri.app.shared.resources.tv_library_phone
import com.sumizuri.app.shared.resources.tv_library_phone_hint
import com.sumizuri.app.shared.resources.tv_library_sync
import com.sumizuri.app.shared.resources.tv_library_sync_hint
import com.sumizuri.app.shared.resources.tv_library_text
import com.sumizuri.app.shared.resources.tv_library_title
import com.sumizuri.app.shared.resources.tv_off
import com.sumizuri.app.shared.resources.tv_on
import com.sumizuri.app.shared.resources.tv_profile_text
import com.sumizuri.app.shared.resources.tv_profile_title
import com.sumizuri.app.shared.resources.tv_quality
import com.sumizuri.app.shared.resources.tv_resume
import com.sumizuri.app.shared.resources.tv_start
import com.sumizuri.app.shared.resources.tv_subtitles
import com.sumizuri.app.shared.resources.tv_watching_text
import com.sumizuri.app.shared.resources.tv_watching_title
import com.sumizuri.app.shared.resources.tv_welcome_text
import com.sumizuri.app.shared.resources.tv_welcome_title
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.languageName
import com.sumizuri.app.ui.tv.TvButton
import com.sumizuri.app.ui.tv.TvChoiceRow
import com.sumizuri.app.ui.tv.TvRow
import com.sumizuri.app.ui.tv.takeFocusSoon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Duration.Companion.milliseconds

// A focus for the first thing of a step, given once the step has come in, so the remote starts there.
@Composable
internal fun firstFocus(): FocusRequester {
    val first = remember { FocusRequester() }
    // It is asked until it takes it, for up to three seconds, since the step may still be coming in on a slow TV.
    LaunchedEffect(Unit) {
        first.takeFocusSoon(tries = 20, pause = 150.milliseconds)
    }
    return first
}

@Composable
internal fun WelcomeStep(onStart: () -> Unit) {
    val first = firstFocus()
    EndFrame(stringResource(Res.string.tv_welcome_title), stringResource(Res.string.tv_welcome_text)) {
        TvButton(stringResource(Res.string.tv_start), onStart, Modifier.focusRequester(first))
    }
}

// The name of the profile that is open, kept once typing pauses, beside its picture.
@Composable
internal fun ProfileStep(step: TvStep, onNext: () -> Unit) {
    val first = firstFocus()
    StepFrame(step, stringResource(Res.string.tv_profile_title), stringResource(Res.string.tv_profile_text)) {
        ProfileNameRow()
        TvButton(
            stringResource(Res.string.onboarding_next),
            onNext,
            Modifier.padding(top = 12.dp).focusRequester(first),
        )
    }
}

// The picture of the profile that is open beside a field for its name, which is kept once typing pauses.
@Composable
internal fun ProfileNameRow(modifier: Modifier = Modifier) {
    val profiles = LocalProfiles.current
    val registry by profiles.state.collectAsStateWithLifecycle()
    val profile = registry.active
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    LaunchedEffect(name) {
        delay(400.milliseconds)
        val trimmed = name.trim()
        if (trimmed.isNotEmpty() && trimmed != profile.name) profiles.rename(profile.id, trimmed)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        ProfileAvatar(name, profile.avatar, 96.dp)
        AppTextField(
            name,
            { name = it },
            Modifier.weight(1f),
            singleLine = true,
            label = { Text(stringResource(Res.string.profile_name)) },
        )
    }
}

// Where the library of this TV comes from: sync with an account, or nothing yet.
@Composable
internal fun LibraryStep(step: TvStep, signedIn: Boolean, onSync: () -> Unit, onPhone: () -> Unit, onNext: () -> Unit) {
    val first = firstFocus()
    StepFrame(step, stringResource(Res.string.tv_library_title), stringResource(Res.string.tv_library_text)) {
        ChoiceCard(
            if (signedIn) Icons.Outlined.CheckCircle else Icons.Outlined.Sync,
            stringResource(Res.string.tv_library_sync),
            stringResource(Res.string.tv_library_sync_hint),
            onSync,
            Modifier.focusRequester(first),
        )
        ChoiceCard(
            Icons.Outlined.PhoneAndroid,
            stringResource(Res.string.tv_library_phone),
            stringResource(Res.string.tv_library_phone_hint),
            onPhone,
        )
        ChoiceCard(
            Icons.Outlined.AutoAwesome,
            stringResource(Res.string.tv_library_fresh),
            stringResource(Res.string.tv_library_fresh_hint),
            onNext,
        )
    }
}

@Composable
private fun ChoiceCard(
    icon: ImageVector,
    title: String,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvRow(onClick, modifier) {
        Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// What every video starts with: the quality, sub or dub, the subtitles and their size, the next episode by itself, and going on where it was left.
@Composable
internal fun WatchingStep(step: TvStep, onNext: () -> Unit) {
    val first = firstFocus()
    StepFrame(step, stringResource(Res.string.tv_watching_title), stringResource(Res.string.tv_watching_text)) {
        WatchingRows(first) {
            TvButton(stringResource(Res.string.onboarding_next), onNext, Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
internal fun DoneStep(onFinish: () -> Unit) {
    val first = firstFocus()
    EndFrame(stringResource(Res.string.tv_done_title), stringResource(Res.string.tv_done_text)) {
        TvButton(stringResource(Res.string.tv_done_button), onFinish, Modifier.focusRequester(first))
    }
}
