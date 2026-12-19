package com.bluelink.voice.pro

import android.app.Application
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.chat.ChatRepository
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.OnboardingPreferences
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository
import com.bluelink.voice.permissions.PermissionManager

/**
 * BlueLink Pro (`com.bluelink.voice.pro`) standalone paid application entry point.
 * Reuses all shared offline core modules plus Pro-only Global Track, multi-peer groups,
 * advanced Find, security vault, and premium themes.
 */
class BlueLinkProApp : Application(), BlueLinkAppProvider {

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

    override val appEdition: AppEdition = AppEdition.PRO

    override var proServices: ProServicesContainer? = null
        private set

    override val launchActivityClass: Class<*> = ProMainActivity::class.java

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

        val entitlement = ProEntitlementVerifier.evaluate(this, appEdition)
        if (entitlement.isProEntitled) {
            proServices = ProServicesContainer(
                context = this,
                entitlementReport = entitlement,
                bluetoothController = bluetoothController,
                callManager = callManager,
                findRepository = findRepository
            )
        }

        if (bluetoothController.isBluetoothEnabled.value && PermissionManager.hasBluetoothPermissions(this)) {
            bluetoothController.startServer()
        }
    }

    override fun onTerminate() {
        proServices?.cleanup()
        chatRepository.cleanup()
        findRepository.cleanup()
        callManager.cleanup()
        bluetoothController.cleanup()
        super.onTerminate()
    }
}
