package com.sumizuri.app.data.settings

import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.setting.SettingEntity
import com.sumizuri.app.data.model.player.ShowChoices

private const val Prefix = "show.choices."

// What was picked while watching a show, kept with the settings of this device by the id of its title.
class ShowChoicesRepository(private val db: AppDatabase) {
    suspend fun of(titleId: Long): ShowChoices = ShowChoices.read(db.settings().get(Prefix + titleId))

    suspend fun set(titleId: Long, choices: ShowChoices) = if (choices.isEmpty) {
        db.settings().delete(Prefix + titleId)
    } else {
        db.settings().put(SettingEntity(Prefix + titleId, choices.write()))
    }

    // Gives the choices of a title to the one that takes its place, unless that one has some already.
    suspend fun carryOver(from: Long, to: Long, forget: Boolean) {
        val mine = of(from)
        if (!mine.isEmpty && of(to).isEmpty) set(to, mine)
        if (forget) set(from, ShowChoices.None)
    }
}
