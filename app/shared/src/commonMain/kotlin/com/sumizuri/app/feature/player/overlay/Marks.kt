package com.sumizuri.app.feature.player.overlay

import com.sumizuri.app.source.model.TimeRange

// The parts of an episode that can be skipped: the recap of what came before, the opening and the ending. Each is null when nobody says where it is.
data class Marks(val intro: TimeRange? = null, val outro: TimeRange? = null, val recap: TimeRange? = null) {
    val any: Boolean get() = intro != null || outro != null || recap != null
}
