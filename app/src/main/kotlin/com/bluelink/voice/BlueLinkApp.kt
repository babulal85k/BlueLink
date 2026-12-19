package com.bluelink.voice

import android.app.Application
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.chat.ChatRepository
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.OnboardingPreferences
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.pro.AppEdition

/**
 * BlueLink Free (`com.bluelink.voice`) Application entry point.
 * 100% offline peer-to-peer Bluetooth application with zero Firebase or cloud dependencies.
 */
class BlueLinkApp : Application(), BlueLinkAppProvider {

    override lateinit var bluetoothController: BluetoothController
        private set

    override lateinit var callManager: CallManager
        private set

    override lateinit var findRepository: FindRepository
        private set

    override lateinit var chatRepository: ChatRepository
        private set

    override lateinit var onboardingPreferences: OnboardingPreferences
        private set

    override val appEdition: AppEdition = AppEdition.FREE

    override val launchActivityClass: Class<*> = MainActivity::class.java

    override fun onCreate() {
        super.onCreate()
        onboardingPreferences = OnboardingPreferences(this)
        bluetoothController = BluetoothController(this)
        callManager = CallManager(this, bluetoothController)
        findRepository = FindRepository(this, bluetoothController, callManager)
        chatRepository = ChatRepository(
            context = this,
            bluetoothController = bluetoothController,
            callManager = callManager,
            locationExchange = findRepository.locationExchange
        )

        if (bluetoothController.isBluetoothEnabled.value && PermissionManager.hasBluetoothPermissions(this)) {
            bluetoothController.startServer()
        }
    }

    override fun onTerminate() {
        chatRepository.cleanup()
        findRepository.cleanup()
        callManager.cleanup()
        bluetoothController.cleanup()
        super.onTerminate()
    }
}
