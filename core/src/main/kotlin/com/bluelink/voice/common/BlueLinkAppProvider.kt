package com.bluelink.voice.common

import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.chat.ChatRepository
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository

interface BlueLinkAppProvider {
    val bluetoothController: BluetoothController
    val callManager: CallManager
    val findRepository: FindRepository
    val chatRepository: ChatRepository
    val onboardingPreferences: OnboardingPreferences
    val launchActivityClass: Class<*>
}
