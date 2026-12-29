package com.example

import android.content.Context
import com.example.data.DataStorePreferencesRepository
import com.example.data.DataStoreProvider
import com.example.data.HistoryRepository
import com.example.data.RoomHistoryRepository
import com.example.database.AppDatabase
import com.example.domain.AndroidPermissionStatusChecker
import com.example.domain.AndroidRestorationScheduler
import com.example.domain.AndroidRingerController
import com.example.domain.EscalationEngine
import com.example.domain.PermissionStatusChecker
import com.example.domain.RestorationScheduler
import com.example.domain.RingerController
import com.example.domain.SystemTimeProvider
import com.example.domain.AndroidTestSoundPlayer
import com.example.domain.TestProtectionRunner
import com.example.domain.TimeProvider
import com.example.notification.AndroidDialerCandidateDetector
import com.example.notification.AndroidEmergencyNotifier
import com.example.notification.DialerDetector
import com.example.notification.EmergencyNotifier
import com.example.worker.AndroidProtectionServiceControl
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    private val _environmentChangedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val environmentChangedFlow: SharedFlow<Unit> = _environmentChangedFlow.asSharedFlow()

    val timeProvider: TimeProvider = SystemTimeProvider()
    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val preferencesRepository: DataStorePreferencesRepository =
        DataStorePreferencesRepository(DataStoreProvider.get(appContext))
    val historyRepository: HistoryRepository = RoomHistoryRepository(database.historyDao())

    val dialerDetector: DialerDetector = AndroidDialerCandidateDetector(appContext)
    val ringerController: RingerController = AndroidRingerController(appContext)
    val permissionStatusChecker: PermissionStatusChecker =
        AndroidPermissionStatusChecker(appContext, dialerDetector)
    val restorationScheduler: RestorationScheduler = AndroidRestorationScheduler(appContext)
    val emergencyNotifier: EmergencyNotifier = AndroidEmergencyNotifier(appContext)

    val escalationEngine: EscalationEngine = EscalationEngine(
        settingsRepository = preferencesRepository,
        appStateRepository = preferencesRepository,
        historyRepository = historyRepository,
        ringerController = ringerController,
        permissionStatusChecker = permissionStatusChecker,
        dialerDetector = dialerDetector,
        restorationScheduler = restorationScheduler,
        emergencyNotifier = emergencyNotifier,
        timeProvider = timeProvider,
        protectionService = AndroidProtectionServiceControl(appContext)
    )

    val testProtectionRunner: TestProtectionRunner = TestProtectionRunner(
        ringerController = ringerController,
        escalationEngine = escalationEngine,
        soundPlayer = AndroidTestSoundPlayer(appContext)
    )

    fun setListenerConnected(connected: Boolean) {
        escalationEngine.setListenerConnected(connected)
        notifyEnvironmentChanged()
    }

    fun notifyEnvironmentChanged() {
        _environmentChangedFlow.tryEmit(Unit)
    }
}
