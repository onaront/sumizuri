package com.sumizuri.app.feature.player

import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.ShowChoices
import com.sumizuri.app.data.settings.PlayerPrefsRepository
import com.sumizuri.app.data.settings.ShowChoicesRepository

// What was picked while watching the show that plays. Each pick is kept for the show, or for every show when the person does not want one each.
internal class ShowMemory(private val shows: ShowChoicesRepository, private val everywhere: PlayerPrefsRepository) {
    private var titleId = 0L
    private var hidden = false

    var choices = ShowChoices.None
        private set

    // Takes up the choices of a title. One watched in private uses them and keeps nothing new.
    suspend fun open(title: Long, incognito: Boolean, perShow: Boolean) {
        hidden = incognito
        if (title == titleId) return
        titleId = title
        choices = if (perShow) shows.of(title) else ShowChoices.None
    }

    // Keeps a pick. The change for every show is left out for what only ever counts for one, such as a delay.
    suspend fun keep(
        perShow: Boolean,
        everyShow: ((PlayerPrefs) -> PlayerPrefs)? = null,
        change: (ShowChoices) -> ShowChoices,
    ) {
        if (perShow || everyShow == null) choices = change(choices)
        when {
            hidden || titleId == 0L -> Unit
            perShow -> shows.set(titleId, choices)
            everyShow != null -> everywhere.update(everyShow)
        }
    }

    suspend fun forget() {
        choices = ShowChoices.None
        if (titleId != 0L) shows.set(titleId, choices)
    }
}
