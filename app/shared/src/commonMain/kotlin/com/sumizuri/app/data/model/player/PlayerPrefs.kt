package com.sumizuri.app.data.model.player

import com.sumizuri.app.playback.AspectMode

// Which video of an episode is taken when it has several: the one that was picked last, the sharpest, the one in the middle, or the lightest.
enum class QualityMode { Remember, Best, Middle, Lowest }

// Whether the subtitled or the dubbed version is taken when the source gives both.
enum class AudioPreference { Any, Sub, Dub }

// When less data is used for videos: never, on a connection that is paid by its use, or at any time.
enum class DataSaver { Off, Metered, Always }

// How much sharper the picture is made as it is drawn, on a computer.
enum class Sharpness { Off, Light, Medium, Strong }

// How the letters of a subtitle stand out from the picture.
enum class SubtitleBackground { None, Outline, Box }

// How the player is set, as the person chose.
data class PlayerPrefs(
    val qualityMode: QualityMode = QualityMode.Remember,
    val audioPreference: AudioPreference = AudioPreference.Any,
    // The quality that was picked last, kept for the mode that remembers it.
    val preferredQuality: String = "",
    val speed: Float = 1f,
    // The subtitle language to turn on when a video has it, as a code such as en, or nothing for no choice.
    val subtitleLanguage: String = "",
    val showSubtitles: Boolean = true,
    // The size in sp, the color with its clearness first, and how far the letters stand over the bottom edge in dp.
    val subtitleSize: Int = 24,
    val subtitleColor: Long = 0xFFFFFFFFL,
    val subtitleBackground: SubtitleBackground = SubtitleBackground.Outline,
    val subtitleBold: Boolean = false,
    val subtitleRaise: Int = 28,
    // The letters of a font file the person added, by its name in the folder of fonts, or nothing for the usual ones.
    val subtitleFont: String = "",
    // Subtitles that bring colors, places and signs of their own are drawn the way they were made.
    val styledSubtitles: Boolean = true,
    // How far a double tap and the jump buttons go, and how far the skip button goes, in seconds.
    val doubleTapSeconds: Int = 5,
    val skipSeconds: Int = 30,
    // How long the controls stay after the last touch, in seconds, with 0 for never hiding.
    val hideControlsSeconds: Int = 3,
    // A drag along the screen jumps and a drag up and down on the right side sets the volume.
    val swipeGestures: Boolean = true,
    // A double tap on the sides jumps, and one in the middle pauses.
    val doubleTapSeek: Boolean = true,
    // The speed while the screen is held down, with 1 for off.
    val holdSpeed: Float = 2f,
    val showLog: Boolean = false,
    // The next episode starts by itself when one ends.
    val autoNext: Boolean = true,
    // When a video does not start, the next server is tried by itself instead of asking, until one plays or none is left.
    val autoNextServer: Boolean = false,
    // How much of an episode must be played, in percent, for it to count as watched.
    val watchedAt: Int = 90,
    // An episode starts where it was left.
    val resume: Boolean = true,
    val aspect: AspectMode = AspectMode.Fit,
    // A soft light in the colors of the edges of the picture fills the bars around a video.
    val ambient: Boolean = true,
    // The sound goes on when the screen is turned off or the app is left, with controls on the lock screen.
    val keepPlaying: Boolean = true,
    // Where the opening and the ending are is looked up when the source does not say, and both can be skipped with no tap.
    val skipTimes: Boolean = true,
    val autoSkip: Boolean = false,
    // A recap at the start of an episode is skipped with no tap too.
    val skipRecaps: Boolean = false,
    // The languages the sound is wanted in, the most wanted first, for the sounds inside a video.
    val soundLanguages: List<String> = emptyList(),
    // What is picked while watching is kept for that show alone, instead of for every show.
    val perShow: Boolean = true,
    // The videos of the next episode are asked for before this one ends.
    val prepareNext: Boolean = true,
    // How many seconds the card for the next episode counts down, with 0 for going on at once.
    val nextCountdown: Int = 5,
    // Which episodes are fillers and recaps is looked up, and fillers are passed over when the next one starts by itself.
    val fillerMarks: Boolean = true,
    val passFillers: Boolean = false,
    // A drag up and down on the left side sets the brightness of the screen.
    val brightnessSwipe: Boolean = true,
    // The line of time shows small pictures of the video.
    val seekPictures: Boolean = true,
    // How many seconds of a video are loaded ahead, with 0 for the usual, and when to use less data.
    val bufferSeconds: Int = 0,
    val dataSaver: DataSaver = DataSaver.Off,
    // The loudest the sound can be set, in percent, and whether loud and quiet parts are brought together.
    val loudest: Int = 100,
    val evenSound: Boolean = false,
    val sharpness: Sharpness = Sharpness.Off,
    // The widest picture a computer draws, in pixels, with 0 for as wide as the window needs.
    val widestPicture: Int = 0,
) {
    companion object {
        val DoubleTapSteps = listOf(5, 10, 15, 20, 30, 60)
        val SkipSteps = listOf(30, 60, 75, 85, 90, 120)
        val HideSteps = listOf(0, 2, 3, 5, 8, 15)
        val Speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
        val HoldSpeeds = listOf(1f, 1.5f, 2f, 3f)
        val WatchedAt = listOf(70, 80, 90, 95, 100)

        val Countdowns = listOf(0, 3, 5, 10, 15, 20)
        val Buffers = listOf(0, 30, 60, 120, 300, 600)
        val Loudest = listOf(100, 150, 200, 300)
        val Widest = listOf(0, 1280, 1920, 2560, 3840)

        // The sizes the subtitles can be in sp, and how high they can stand in dp.
        val SubtitleRange = 12..64
        val SubtitleRoom = 0..200

        // The usual sizes, colors and heights, which are also what older versions kept by their places in the list.
        val SubtitleRooms = listOf(10, 28, 64)
        val SubtitleSizes = listOf(18, 24, 32)
        val SubtitleColors = listOf(0xFFFFFFFFL, 0xFFFFEB3BL, 0xFF80DEEAL, 0xFFA5D6A7L)
    }
}
