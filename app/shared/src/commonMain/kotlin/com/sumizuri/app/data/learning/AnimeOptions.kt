package com.sumizuri.app.data.learning

import kotlinx.serialization.Serializable

@Serializable
data class AnimeOptions(
    val autoJimaku: Boolean = false,
    val jimaku: String = "",
    val jiten: String = "",
    val colorJiten: Boolean = false,
    val iPlusOne: Boolean = false,
    val primarySize: Int = 23,
    val secondarySize: Int = 17,
    val secondaryTop: Boolean = true,
    val connect: String = "",
    val deck: String = "Default",
    val screenshot: Boolean = true,
    val clip: Boolean = false,
)
