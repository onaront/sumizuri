package com.sumizuri.app.playback.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

actual val castInside: Boolean = false

actual fun findCastDevices(): Flow<List<CastDevice>> = flowOf(emptyList())

actual suspend fun connectCast(device: CastDevice): CastLink = error("An iPhone plays on a TV through its own button")
