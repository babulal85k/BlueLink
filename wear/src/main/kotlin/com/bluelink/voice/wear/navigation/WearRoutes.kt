package com.bluelink.voice.wear.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object WearHomeRoute : NavKey

@Serializable
data object WearNearbyDevicesRoute : NavKey

@Serializable
data object WearPairedDevicesRoute : NavKey

@Serializable
data object WearFindRoute : NavKey

@Serializable
data object WearChatRoute : NavKey

@Serializable
data object WearSecurityRoute : NavKey

@Serializable
data object WearSettingsRoute : NavKey
