package com.sumizuri.app.ui.kit.setting

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DataSaverOn
import androidx.compose.material.icons.outlined.Deblur
import androidx.compose.material.icons.outlined.DoubleArrow
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined._4k
import androidx.compose.ui.graphics.vector.ImageVector
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_every_sound
import com.sumizuri.app.shared.resources.elsewhere_group_hint
import com.sumizuri.app.shared.resources.player_aspect
import com.sumizuri.app.shared.resources.player_set_audio_pref
import com.sumizuri.app.shared.resources.player_set_auto_next
import com.sumizuri.app.shared.resources.player_set_auto_server
import com.sumizuri.app.shared.resources.player_set_auto_skip
import com.sumizuri.app.shared.resources.player_set_brightness
import com.sumizuri.app.shared.resources.player_set_buffer
import com.sumizuri.app.shared.resources.player_set_countdown
import com.sumizuri.app.shared.resources.player_set_data_saver
import com.sumizuri.app.shared.resources.player_set_double_tap
import com.sumizuri.app.shared.resources.player_set_even_sound
import com.sumizuri.app.shared.resources.player_set_fillers
import com.sumizuri.app.shared.resources.player_set_font
import com.sumizuri.app.shared.resources.player_set_hide
import com.sumizuri.app.shared.resources.player_set_hold_speed
import com.sumizuri.app.shared.resources.player_set_keep_playing
import com.sumizuri.app.shared.resources.player_set_language
import com.sumizuri.app.shared.resources.player_set_loudest
import com.sumizuri.app.shared.resources.player_set_pass_fillers
import com.sumizuri.app.shared.resources.player_set_per_show
import com.sumizuri.app.shared.resources.player_set_prepare_next
import com.sumizuri.app.shared.resources.player_set_quality
import com.sumizuri.app.shared.resources.player_set_resume
import com.sumizuri.app.shared.resources.player_set_seek
import com.sumizuri.app.shared.resources.player_set_seek_pictures
import com.sumizuri.app.shared.resources.player_set_sharpness
import com.sumizuri.app.shared.resources.player_set_show_log
import com.sumizuri.app.shared.resources.player_set_show_subtitles
import com.sumizuri.app.shared.resources.player_set_skip
import com.sumizuri.app.shared.resources.player_set_skip_recaps
import com.sumizuri.app.shared.resources.player_set_skip_times
import com.sumizuri.app.shared.resources.player_set_sound_languages
import com.sumizuri.app.shared.resources.player_set_speed
import com.sumizuri.app.shared.resources.player_set_styled
import com.sumizuri.app.shared.resources.player_set_sub_background
import com.sumizuri.app.shared.resources.player_set_sub_bold
import com.sumizuri.app.shared.resources.player_set_sub_color
import com.sumizuri.app.shared.resources.player_set_sub_position
import com.sumizuri.app.shared.resources.player_set_sub_size
import com.sumizuri.app.shared.resources.player_set_swipe
import com.sumizuri.app.shared.resources.player_set_watched
import com.sumizuri.app.shared.resources.player_set_widest
import com.sumizuri.app.shared.resources.update_air_dates
import com.sumizuri.app.shared.resources.update_air_notify
import org.jetbrains.compose.resources.StringResource

// The icons of the player settings, which join the others in settingIconOf.
internal fun playerSettingIconOf(title: StringResource): ImageVector? = when (title) {
    // Player
    Res.string.player_set_speed -> Icons.Outlined.Speed

    Res.string.player_set_quality -> Icons.Outlined.HighQuality

    Res.string.player_set_audio_pref -> Icons.Outlined.Audiotrack

    Res.string.player_set_resume -> Icons.Outlined.History

    Res.string.player_set_auto_next -> Icons.Outlined.SkipNext

    Res.string.player_set_keep_playing -> Icons.Outlined.ScreenLockPortrait

    Res.string.player_set_skip_times -> Icons.Outlined.TravelExplore

    Res.string.player_set_auto_skip -> Icons.Outlined.DoubleArrow

    Res.string.elsewhere_group_hint -> Icons.AutoMirrored.Outlined.AltRoute

    Res.string.player_set_auto_server -> Icons.Outlined.SwapHoriz

    Res.string.player_set_watched -> Icons.Outlined.TaskAlt

    Res.string.player_set_seek -> Icons.Outlined.Forward10

    Res.string.player_set_skip -> Icons.Outlined.FastForward

    Res.string.player_set_double_tap -> Icons.Outlined.TouchApp

    Res.string.player_set_hide -> Icons.Outlined.VisibilityOff

    Res.string.player_set_swipe -> Icons.Outlined.Swipe

    Res.string.player_set_hold_speed -> Icons.Outlined.SlowMotionVideo

    Res.string.player_set_show_log -> Icons.Outlined.Terminal

    Res.string.player_aspect -> Icons.Outlined.AspectRatio

    Res.string.player_set_sub_size -> Icons.Outlined.FormatSize

    Res.string.player_set_sub_color -> Icons.Outlined.Palette

    Res.string.player_set_sub_background -> Icons.Outlined.FormatColorFill

    Res.string.player_set_sub_bold -> Icons.Outlined.FormatBold

    Res.string.player_set_sub_position -> Icons.Outlined.VerticalAlignBottom

    Res.string.player_set_show_subtitles -> Icons.Outlined.Subtitles

    Res.string.player_set_language -> Icons.Outlined.Language

    Res.string.player_set_per_show -> Icons.Outlined.Bookmarks

    Res.string.player_set_sound_languages -> Icons.Outlined.RecordVoiceOver

    Res.string.player_set_loudest -> Icons.AutoMirrored.Outlined.VolumeUp

    Res.string.player_set_even_sound -> Icons.Outlined.Equalizer

    Res.string.player_set_buffer -> Icons.Outlined.Downloading

    Res.string.player_set_data_saver -> Icons.Outlined.DataSaverOn

    Res.string.player_set_prepare_next -> Icons.Outlined.Bolt

    Res.string.player_set_countdown -> Icons.Outlined.Timer

    Res.string.player_set_fillers -> Icons.Outlined.LocalOffer

    Res.string.player_set_pass_fillers -> Icons.Outlined.SkipNext

    Res.string.player_set_skip_recaps -> Icons.Outlined.Replay

    Res.string.player_set_brightness -> Icons.Outlined.BrightnessMedium

    Res.string.player_set_seek_pictures -> Icons.Outlined.PhotoLibrary

    Res.string.player_set_sharpness -> Icons.Outlined.Deblur

    Res.string.player_set_widest -> Icons.Outlined._4k

    Res.string.player_set_styled -> Icons.Outlined.Style

    Res.string.player_set_font -> Icons.Outlined.FontDownload

    Res.string.update_air_dates -> Icons.Outlined.CalendarMonth

    Res.string.update_air_notify -> Icons.Outlined.NotificationsActive

    Res.string.download_every_sound -> Icons.Outlined.LibraryMusic

    else -> moreSettingIconOf(title)
}
