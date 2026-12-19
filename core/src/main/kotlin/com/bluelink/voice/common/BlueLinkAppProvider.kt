package com.bluelink.voice.common

import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.chat.ChatRepository
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository
import com.bluelink.voice.pro.AppEdition
import com.bluelink.voice.pro.ProServicesContainer

interface BlueLinkAppProvider {
    val bluetoothController: BluetoothController
    val callManager: CallManager
    val findRepository: FindRepository
    val chatRepository: ChatRepository
    val onboardingPreferences: OnboardingPreferences
    val launchActivityClass: Class<*>
    val appEdition: AppEdition
        get() = AppEdition.FREE
    val proServices: ProServicesContainer?
        get() = null
}
