package com.sumizuri.app.data.settings

import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.setting.SettingEntity
import com.sumizuri.app.data.model.player.PlayerPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val Prefix = "player."

// How the player is set, kept as a setting row for each choice. A choice that was never made has its usual value.
class PlayerPrefsRepository(private val db: AppDatabase) {
    val prefs: Flow<PlayerPrefs> = db.settings().observeWithPrefix(Prefix).distinctUntilChanged().map { rows ->
        read(SavedChoices(rows.associate { it.name.removePrefix(Prefix) to it.value }))
    }

    // Applies a change to the choices as they are now, and saves what it made different.
    suspend fun update(change: (PlayerPrefs) -> PlayerPrefs) {
        val before = write(prefs.first())
        val after = write(change(prefs.first()))
        for ((name, value) in after) if (before[name] != value) db.settings().put(SettingEntity(Prefix + name, value))
    }

    private fun read(saved: SavedChoices): PlayerPrefs {
        val usual = PlayerPrefs()

        // An older version kept the place in the list instead of the value.
        fun <T> old(name: String, values: List<T>): T? = saved[name]?.toIntOrNull()?.let(values::getOrNull)
        return PlayerPrefs(
            qualityMode = saved.choice("qualityMode", usual.qualityMode),
            audioPreference = saved.choice("audioPreference", usual.audioPreference),
            preferredQuality = saved["preferredQuality"].orEmpty(),
            speed = saved.fraction("speed", usual.speed, 0.25f..4f),
            subtitleLanguage = saved["subtitleLanguage"].orEmpty(),
            showSubtitles = saved.flag("showSubtitles", usual.showSubtitles),
            subtitleSize = saved.whole(
                "subtitleSp",
                old("subtitleSize", PlayerPrefs.SubtitleSizes) ?: usual.subtitleSize,
                PlayerPrefs.SubtitleRange,
            ),
            subtitleColor = saved["subtitleArgb"]?.toLongOrNull()
                ?: old("subtitleColor", PlayerPrefs.SubtitleColors) ?: usual.subtitleColor,
            subtitleBackground = saved.choice("subtitleBackground", usual.subtitleBackground),
            subtitleBold = saved.flag("subtitleBold", usual.subtitleBold),
            subtitleRaise = saved.whole(
                "subtitleRoom",
                old("subtitleRaise", PlayerPrefs.SubtitleRooms) ?: usual.subtitleRaise,
                PlayerPrefs.SubtitleRoom,
            ),
            subtitleFont = saved["subtitleFont"].orEmpty(),
            styledSubtitles = saved.flag("styledSubtitles", usual.styledSubtitles),
            doubleTapSeconds = saved.whole("doubleTapSeconds", usual.doubleTapSeconds, 1..120),
            skipSeconds = saved.whole("skipSeconds", usual.skipSeconds, 1..600),
            hideControlsSeconds = saved.whole("hideControlsSeconds", usual.hideControlsSeconds, 0..30),
            swipeGestures = saved.flag("swipeGestures", usual.swipeGestures),
            doubleTapSeek = saved.flag("doubleTapSeek", usual.doubleTapSeek),
            holdSpeed = saved.fraction("holdSpeed", usual.holdSpeed, 1f..4f),
            showLog = saved.flag("showLog", usual.showLog),
            autoNext = saved.flag("autoNext", usual.autoNext),
            autoNextServer = saved.flag("autoNextServer", usual.autoNextServer),
            watchedAt = saved.whole("watchedAt", usual.watchedAt, 50..100),
            resume = saved.flag("resume", usual.resume),
            aspect = saved.choice("aspect", usual.aspect),
            ambient = saved.flag("ambient", usual.ambient),
            keepPlaying = saved.flag("keepPlaying", usual.keepPlaying),
            skipTimes = saved.flag("skipTimes", usual.skipTimes),
            autoSkip = saved.flag("autoSkip", usual.autoSkip),
            skipRecaps = saved.flag("skipRecaps", usual.skipRecaps),
            soundLanguages = saved["soundLanguages"].orEmpty().split(',').filter { it.isNotBlank() },
            perShow = saved.flag("perShow", usual.perShow),
            prepareNext = saved.flag("prepareNext", usual.prepareNext),
            nextCountdown = saved.whole("nextCountdown", usual.nextCountdown, 0..60),
            fillerMarks = saved.flag("fillerMarks", usual.fillerMarks),
            passFillers = saved.flag("passFillers", usual.passFillers),
            brightnessSwipe = saved.flag("brightnessSwipe", usual.brightnessSwipe),
            seekPictures = saved.flag("seekPictures", usual.seekPictures),
            bufferSeconds = saved.whole("bufferSeconds", usual.bufferSeconds, 0..3600),
            dataSaver = saved.choice("dataSaver", usual.dataSaver),
            loudest = saved.whole("loudest", usual.loudest, 100..300),
            evenSound = saved.flag("evenSound", usual.evenSound),
            sharpness = saved.choice("sharpness", usual.sharpness),
            widestPicture = saved.whole("widestPicture", usual.widestPicture, 0..7680),
        )
    }

    private fun write(p: PlayerPrefs): Map<String, String> = mapOf(
        "qualityMode" to p.qualityMode.name,
        "audioPreference" to p.audioPreference.name,
        "preferredQuality" to p.preferredQuality,
        "speed" to p.speed.toString(),
        "subtitleLanguage" to p.subtitleLanguage,
        "showSubtitles" to p.showSubtitles.toString(),
        "subtitleSp" to p.subtitleSize.toString(),
        "subtitleArgb" to p.subtitleColor.toString(),
        "subtitleBackground" to p.subtitleBackground.name,
        "subtitleBold" to p.subtitleBold.toString(),
        "subtitleRoom" to p.subtitleRaise.toString(),
        "subtitleFont" to p.subtitleFont,
        "styledSubtitles" to p.styledSubtitles.toString(),
        "doubleTapSeconds" to p.doubleTapSeconds.toString(),
        "skipSeconds" to p.skipSeconds.toString(),
        "hideControlsSeconds" to p.hideControlsSeconds.toString(),
        "swipeGestures" to p.swipeGestures.toString(),
        "doubleTapSeek" to p.doubleTapSeek.toString(),
        "holdSpeed" to p.holdSpeed.toString(),
        "showLog" to p.showLog.toString(),
        "autoNext" to p.autoNext.toString(),
        "autoNextServer" to p.autoNextServer.toString(),
        "watchedAt" to p.watchedAt.toString(),
        "resume" to p.resume.toString(),
        "aspect" to p.aspect.name,
        "ambient" to p.ambient.toString(),
        "keepPlaying" to p.keepPlaying.toString(),
        "skipTimes" to p.skipTimes.toString(),
        "autoSkip" to p.autoSkip.toString(),
        "skipRecaps" to p.skipRecaps.toString(),
        "soundLanguages" to p.soundLanguages.joinToString(","),
        "perShow" to p.perShow.toString(),
        "prepareNext" to p.prepareNext.toString(),
        "nextCountdown" to p.nextCountdown.toString(),
        "fillerMarks" to p.fillerMarks.toString(),
        "passFillers" to p.passFillers.toString(),
        "brightnessSwipe" to p.brightnessSwipe.toString(),
        "seekPictures" to p.seekPictures.toString(),
        "bufferSeconds" to p.bufferSeconds.toString(),
        "dataSaver" to p.dataSaver.name,
        "loudest" to p.loudest.toString(),
        "evenSound" to p.evenSound.toString(),
        "sharpness" to p.sharpness.name,
        "widestPicture" to p.widestPicture.toString(),
    )
}
