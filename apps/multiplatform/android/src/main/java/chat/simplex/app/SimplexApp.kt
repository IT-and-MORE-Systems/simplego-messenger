package chat.simplex.app

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import chat.simplex.common.platform.Log
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.*
import android.view.View
import androidx.compose.animation.core.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.ViewCompat
import androidx.lifecycle.*
import androidx.work.*
import chat.simplex.app.MainActivity.Companion.OLD_ANDROID_UI_FLAGS
import chat.simplex.app.model.NtfManager
import chat.simplex.app.notifications.CalculatorNotification
import chat.simplex.app.security.DeviceAttestation
import chat.simplex.app.servers.BuiltInServers
import chat.simplex.app.servers.FailServerCheck
import chat.simplex.app.servers.NetworkMode
import chat.simplex.app.servers.NetworkModeApply
import chat.simplex.app.servers.NetworkModeStore
import chat.simplex.app.support.SupportContact
import chat.simplex.app.setup.SetupCommit
import chat.simplex.app.unlock.ConnectionStatusSetting
import chat.simplex.app.unlock.LockKind
import chat.simplex.app.unlock.LockMode
import chat.simplex.app.unlock.StandbyHints
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.simplego.settings.SgStorage
import chat.simplex.common.simplego.settings.SgTextSizeSetting
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.app.unlock.OpenRoot
import chat.simplex.app.unlock.Roots
import chat.simplex.app.unlock.Unlock
import chat.simplex.app.unlock.UnlockState
import chat.simplex.app.vault.Vault
import chat.simplex.app.vault.VaultBackend
import chat.simplex.common.helpers.*
import chat.simplex.common.model.*
import chat.simplex.common.simplego.SimpleGoCoreEvents
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVault
import chat.simplex.common.simplego.SimpleGoVaultSetting
import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.database.deleteOldChatArchive
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.onboarding.OnboardingStage
import chat.simplex.common.views.usersettings.SimpleGoNotificationsSetting
import com.jakewharton.processphoenix.ProcessPhoenix
import chat.simplex.app.unlock.HardLock
import chat.simplex.app.unlock.LockLog
import kotlinx.coroutines.*
import java.io.*
import java.util.*
import java.util.concurrent.TimeUnit

const val TAG = "SIMPLEX"

class SimplexApp: Application(), LifecycleEventObserver {
  val chatModel: ChatModel
    get() = chatController.chatModel

  val chatController: ChatController = ChatController

  override fun onCreate() {
    super.onCreate()
    AppContextProvider.initialize(this)
    if (ProcessPhoenix.isPhoenixProcess(this)) {
      return
    } else {
      registerGlobalErrorHandler()
      Handler(Looper.getMainLooper()).post {
        while (true) {
          try {
            Looper.loop()
          } catch (e: Throwable) {
            if (e is UnsatisfiedLinkError || e.message?.startsWith("Unable to start activity") == true) {
              Process.killProcess(Process.myPid())
              break
            } else {
              // Send it to our exception handled because it will not get the exception otherwise
              Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Looper.getMainLooper().thread, e)
            }
          }
        }
      }
    }
    context = this
    // An erase of the messenger interrupted after its first step is completed before anything reads the data
    chat.simplex.app.unlock.MessengerErase.resumeIfPending(this)
    Unlock.install(this)
    initHaskell(packageName)
    initMultiplatform()
    // Before the chat starts: an interrupted setup commit is completed
    SetupCommit.completeIfCommitted(this)
    reconfigureBroadcastReceivers()
    runMigrations()
    tmpDir.deleteRecursively()
    tmpDir.mkdir()
    deleteOldChatArchive()

    // Present screen for continue migration if it wasn't finished yet
    if (chatModel.migrationState.value != null) {
      // It's important, otherwise, user may be locked in undefined state
      appPrefs.onboardingStage.set(OnboardingStage.Step1_SimpleXInfo)
    } else if (HardLock.locked(this)) {
      // Hard locked: the core starts only when the calculation gives the database key back
      LockLog.i("locked start, the core stays closed")
    } else if (DatabaseUtils.ksAppPassword.get() == null || DatabaseUtils.ksSelfDestructPassword.get() == null) {
      // The root that the Keystore copy opens (root 0 in a new installation)
      chat.simplex.app.unlock.Roots.startOnLaunch()
    }
    ProcessLifecycleOwner.get().lifecycle.addObserver(this@SimplexApp)
  }

  override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
    Log.d(TAG, "onStateChanged: $event")
    withLongRunningApi {
      when (event) {
        Lifecycle.Event.ON_START -> {
          isAppOnForeground = true
          if (chatModel.chatRunning.value == true) {
            withContext(Dispatchers.Main) {
              kotlin.runCatching {
                val currentUserId = chatModel.currentUser.value?.userId
                val chats = ArrayList(chatController.apiGetChats(chatModel.remoteHostId()))
                /** Active user can be changed in background while [ChatController.apiGetChats] is executing */
                if (chatModel.currentUser.value?.userId == currentUserId) {
                  val currentChatId = chatModel.chatId.value
                  val oldStats = if (currentChatId != null) chatModel.getChat(currentChatId)?.chatStats else null
                  if (oldStats != null) {
                    val indexOfCurrentChat = chats.indexOfFirst { it.id == currentChatId }
                    /** Pass old chatStats because unreadCounter can be changed already while [ChatController.apiGetChats] is executing */
                    if (indexOfCurrentChat >= 0) chats[indexOfCurrentChat] = chats[indexOfCurrentChat].copy(chatStats = oldStats)
                  }
                  chatModel.chatsContext.updateChats(chats)
                }
              }.onFailure { Log.e(TAG, it.stackTraceToString()) }
            }
          }
        }
        Lifecycle.Event.ON_RESUME -> {
          isAppOnForeground = true
          if (chatModel.controller.appPrefs.onboardingStage.get() == OnboardingStage.OnboardingComplete && chatModel.currentUser.value != null) {
            SimplexService.showBackgroundServiceNoticeIfNeeded()
          }
          /**
           * We're starting service here instead of in [Lifecycle.Event.ON_START] because
           * after calling [ChatController.showBackgroundServiceNoticeIfNeeded] notification mode in prefs can be changed.
           * It can happen when app was started and a user enables battery optimization while app in background
           * */
          if (chatModel.chatRunning.value != false &&
            chatModel.controller.appPrefs.onboardingStage.get() == OnboardingStage.OnboardingComplete &&
            appPrefs.notificationsMode.get() == NotificationsMode.SERVICE &&
            // New installation passes all checks above and tries to start the service which is not needed at all
            // because preferred notification type is not yet chosen. So, check that the user has initialized db already
            appPrefs.newDatabaseInitialized.get()
          ) {
            SimplexService.start()
          }
        }
        else -> isAppOnForeground = false
      }
    }
  }

  fun allowToStartServiceAfterAppExit() = with(chatModel.controller) {
    appPrefs.notificationsMode.get() == NotificationsMode.SERVICE &&
        (!NotificationsMode.SERVICE.requiresIgnoringBattery || SimplexService.isBackgroundAllowed())
  }

  private fun allowToStartPeriodically() = with(chatModel.controller) {
    appPrefs.notificationsMode.get() == NotificationsMode.PERIODIC &&
        (!NotificationsMode.PERIODIC.requiresIgnoringBattery || SimplexService.isBackgroundAllowed())
  }

  /*
  * It takes 1-10 milliseconds to process this function. Better to do it in a background thread
  * */
  fun schedulePeriodicServiceRestartWorker() = CoroutineScope(Dispatchers.Default).launch {
    if (!allowToStartServiceAfterAppExit()) {
      getWorkManagerInstance().cancelUniqueWork(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
      return@launch
    }
    val workerVersion = chatController.appPrefs.autoRestartWorkerVersion.get()
    val workPolicy = if (workerVersion == SimplexService.SERVICE_START_WORKER_VERSION) {
      Log.d(TAG, "ServiceStartWorker version matches: choosing KEEP as existing work policy")
      ExistingPeriodicWorkPolicy.KEEP
    } else {
      Log.d(TAG, "ServiceStartWorker version DOES NOT MATCH: choosing REPLACE as existing work policy")
      chatController.appPrefs.autoRestartWorkerVersion.set(SimplexService.SERVICE_START_WORKER_VERSION)
      ExistingPeriodicWorkPolicy.REPLACE
    }
    val work = PeriodicWorkRequestBuilder<SimplexService.ServiceStartWorker>(SimplexService.SERVICE_START_WORKER_INTERVAL_MINUTES, TimeUnit.MINUTES)
      .addTag(SimplexService.TAG)
      .addTag(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
      .build()
    Log.d(TAG, "ServiceStartWorker: Scheduling period work every ${SimplexService.SERVICE_START_WORKER_INTERVAL_MINUTES} minutes")
    getWorkManagerInstance().enqueueUniquePeriodicWork(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC, workPolicy, work)
  }

  fun schedulePeriodicWakeUp() = CoroutineScope(Dispatchers.Default).launch {
    if (!allowToStartPeriodically()) {
      MessagesFetcherWorker.cancelAll(withLog = false)
      return@launch
    }
    MessagesFetcherWorker.scheduleWork()
  }

  companion object {
    lateinit var context: SimplexApp private set
  }

  private fun initMultiplatform() {
    androidAppContext = this
    APPLICATION_ID = BuildConfig.APPLICATION_ID
    ntfManager = object : chat.simplex.common.platform.NtfManager() {
      override fun hasNotificationsForChat(chatId: String): Boolean = NtfManager.hasNotificationsForChat(chatId)
      override fun cancelNotificationsForChat(chatId: String) = NtfManager.cancelNotificationsForChat(chatId)
      override fun cancelNotificationsForUser(userId: Long) = NtfManager.cancelNotificationsForUser(userId)
      override fun displayNotification(user: UserLike, chatId: String, displayName: String, msgText: String, image: String?, actions: List<Pair<NotificationAction, () -> Unit>>) = NtfManager.displayNotification(user, chatId, displayName, msgText, image, actions.map { it.first })
      override fun androidCreateNtfChannelsMaybeShowAlert() = NtfManager.createNtfChannelsMaybeShowAlert()
      override fun cancelAllNotifications() = NtfManager.cancelAllNotifications()
      override fun showMessage(title: String, text: String) = NtfManager.showMessage(title, text)
    }
    // SimpleGo: on every start of the chat, exactly the built-in servers before anything else
    // (the test switch of debug and staging builds fails the check without touching any server),
    // then the stored network mode
    SimpleGoChatStart.serversInUse = { !FailServerCheck.failsNow() && BuiltInServers.ensureApplied() && NetworkModeApply.ensureApplied() }
    // SimpleGo: what the security centre reads from the phone
    SimpleGoSecurityHooks.networkModeApplied = { NetworkModeApply.isApplied() }
    SimpleGoSecurityHooks.lockInstalled = { Unlock.installed }
    SimpleGoSecurityHooks.notifications = {
      when {
        !SimpleGoNotificationsSetting.isOn(context) -> NotificationsCheck.OFF
        CalculatorNotification.probe(context) -> NotificationsCheck.CALCULATOR_ONLY
        else -> NotificationsCheck.FAILED
      }
    }
    SimpleGoSecurityHooks.device = { DeviceAttestation.check(context) }
    // SimpleGo: what the settings read, and the calculator of the code change
    SimpleGoSettingsHooks.torOnly = { NetworkModeStore.get() == NetworkMode.TOR_REQUIRED }
    SimpleGoCodeChange.openCalculator = { Unlock.startCodeChange() }
    // SimpleGo: the double tap on Start locks as leaving the app does
    SimpleGoLock.lockNow = { Unlock.lock() }
    // SimpleGo: the connection status of GO and the status bar (B28), with the setting of the open root
    val connectionStatus = {
      ConnectionStatusSetting(Roots.layout) {
        val root = Unlock.store.sessionRoot()
        val key = Unlock.store.sessionKey()
        if (UnlockState.isUnlocked && root != null && key != null) OpenRoot(root, key) else null
      }
    }
    SimpleGoConnectionStatus.readBarSetting = { connectionStatus().isOn() }
    SimpleGoConnectionStatus.writeBarSetting = { connectionStatus().set(it) }
    SimpleGoConnectionStatus.enabled = true
    // SimpleGo: the Vault of the open root (B29) files every received attachment and has the switch of its root
    SimpleGoCoreEvents.onRcvFileComplete = { Vault.onFileReceived(it) }
    val vaultSetting = {
      Vault.CopySetting(Roots.layout) {
        val root = Unlock.store.sessionRoot()
        val key = Unlock.store.sessionKey()
        if (UnlockState.isUnlocked && root != null && key != null) OpenRoot(root, key) else null
      }
    }
    SimpleGoVaultSetting.read = { vaultSetting().isOn() }
    SimpleGoVaultSetting.write = { vaultSetting().set(it) }
    SimpleGoVaultSetting.enabled = true
    // SimpleGo: the Vault's screens (B30) and the two switches of the open root
    val openRoot = {
      val root = Unlock.store.sessionRoot()
      val key = Unlock.store.sessionKey()
      if (UnlockState.isUnlocked && root != null && key != null) OpenRoot(root, key) else null
    }
    SimpleGoRootSwitches.readMetaClean = { Vault.metaCleanSetting(Roots.layout, openRoot).isOn() }
    SimpleGoRootSwitches.writeMetaClean = { Vault.metaCleanSetting(Roots.layout, openRoot).set(it) }
    SimpleGoRootSwitches.readContactsByName = { Vault.contactsByNameSetting(Roots.layout, openRoot).isOn() }
    SimpleGoRootSwitches.writeContactsByName = { Vault.contactsByNameSetting(Roots.layout, openRoot).set(it) }
    SimpleGoRootSwitches.enabled = true
    // SimpleGo (B32): the question before Share and Save, asked until "Don't ask again" in the open root
    chat.simplex.common.simplego.SimpleGoFileExit.readAsk = { kind ->
      val switch = if (kind == chat.simplex.common.simplego.SimpleGoFileExit.Kind.SHARE) Vault.shareNoAskSetting(Roots.layout, openRoot) else Vault.saveNoAskSetting(Roots.layout, openRoot)
      !switch.isOn()
    }
    chat.simplex.common.simplego.SimpleGoFileExit.writeDontAsk = { kind ->
      val switch = if (kind == chat.simplex.common.simplego.SimpleGoFileExit.Kind.SHARE) Vault.shareNoAskSetting(Roots.layout, openRoot) else Vault.saveNoAskSetting(Roots.layout, openRoot)
      switch.set(true)
    }
    chat.simplex.common.simplego.SimpleGoFileExit.enabled = true
    // SimpleGo (B33): the own keyboard, its vibration switch and Recent emojis of the open root
    val typing = { chat.simplex.app.unlock.TypingSettings(Roots.layout, openRoot) }
    chat.simplex.common.simplego.keyboard.SgTyping.readHaptics = { typing().haptics.isOn() }
    chat.simplex.common.simplego.keyboard.SgTyping.writeHaptics = { typing().haptics.set(it) }
    chat.simplex.common.simplego.keyboard.SgTyping.readRecent = { typing().recent() }
    chat.simplex.common.simplego.keyboard.SgTyping.addRecent = { typing().addRecent(it) }
    chat.simplex.common.simplego.keyboard.SgTyping.openPalette = { focus -> chat.simplex.common.simplego.keyboard.SgKeyboard.openPalette(focus) }
    chat.simplex.common.simplego.keyboard.SgTyping.resetKeyboard = { chat.simplex.common.simplego.keyboard.SgKeyboard.reset() }
    chat.simplex.common.simplego.keyboard.SgTyping.enabled = true
    // SimpleGo (B34): Mute and the Dock of the open root, with the backends of its quick functions
    val dock = { chat.simplex.app.unlock.DockSettings(Roots.layout, openRoot) }
    SimpleGoMute.readForCore = { Roots.coreMuted() }
    SimpleGoMute.write = { dock().setMuted(it) }
    // The offline network while muted, the stored network mode again afterwards
    SimpleGoMute.applyNetwork = { NetworkModeApply.ensureApplied() }
    // Muted: no service, no worker and so no notification; switched off, the start of the chat brings them back
    SimpleGoMute.applied = { on -> if (on) platform.androidChatStopped() }
    SimpleGoMute.enabled = true
    SgDock.readAssignment = { dock().assignment() }
    SgDock.writeAssignment = { dock().setAssignment(it) }
    // SimpleGo (B35): which Apps are on, from the open root; the Dock offers only the functions of those
    val apps = { chat.simplex.app.unlock.AppSettings(Roots.layout, openRoot) }
    chat.simplex.common.simplego.apps.SgApps.read = { apps().record() }
    // B35b: the Vault is more than a state, its removal deletes what it holds
    Vault.clearPrivateNotes = { chat.simplex.app.vault.PrivateNotes.clear(it) }
    chat.simplex.common.simplego.apps.SgApps.write = { id, state ->
      if (id == chat.simplex.common.simplego.apps.SgApps.VAULT) openRoot()?.let { s -> Vault.switchTo(s, state) { apps().set(id, state) } } ?: false
      // Removed, this phone leaves and deletes every group of the open root; it goes on while the core runs
      else openRoot()?.let { s -> apps().set(id, state).also { if (it) chat.simplex.app.unlock.GroupsLeaving.start(s.index, s.databaseKey) } } ?: false
    }
    chat.simplex.common.simplego.apps.SgApps.writeOrder = { apps().setOrder(it) }
    // B35b: what a group announced goes when its App does
    chat.simplex.common.simplego.apps.SgApps.switchedOff = {
      chatModel.chats.value.filter { c -> chat.simplex.common.views.remote.appBehindIsOff(c.chatInfo) }.forEach { c -> ntfManager.cancelNotificationsForChat(c.id) }
    }
    chat.simplex.common.simplego.apps.SgApps.removed = { SgFavourites.appRemoved(it) }
    chat.simplex.common.simplego.apps.SgApps.storage = { apps().storage(it) }
    chat.simplex.common.simplego.apps.SgApps.enabled = true
    // SimpleGo (B35c): the favourites bar of the open root, in its sealed file; read when the messenger is unlocked
    val favourites = { chat.simplex.app.unlock.FavouritesSettings(Roots.layout, openRoot) }
    SgFavourites.read = { favourites().favourites() }
    SgFavourites.write = { favourites().set(it) }
    SgFavourites.enabled = true
    SgDock.appEnabled = { chat.simplex.common.simplego.apps.SgApps.isOn(it) }
    SgDock.registerMute()
    SgDock.registerHints()
    SgDock.registerLocks(
      lockOn = { Unlock.store.hasCode() },
      standby = { Unlock.lock(kind = LockKind.STANDBY) },
      deactivate = { Unlock.lock(kind = LockKind.DEACTIVATED) },
      lock = { Unlock.lock(kind = LockKind.STANDBY_NO_HINT) },
    )
    SgDock.enabled = true
    // SimpleGo (B36): the automatic lock of the open root, chosen in Settings > Lock
    val autoLock = { chat.simplex.app.unlock.AutoLockSetting(Roots.layout, openRoot) }
    SgAutoLock.read = { chat.simplex.app.unlock.AutoLock.deactivates(autoLock().code(), dock().assignment()?.doubleTap, SgAutoLock.hardMode()) }
    SgAutoLock.write = { autoLock().set(it) }
    SgAutoLock.hardMode = { HardLock.flags(context).mode == LockMode.HARD }
    // As the Dock's lock functions: without a calculator lock there is nothing to lock to
    SgAutoLock.lockNow = { if (Unlock.store.hasCode()) Unlock.lock() else SimpleGoConnectionStatus.note(SimpleGoConnStep.LOCK_FIRST) }
    SgAutoLock.enabled = true
    // SimpleGo (B36): the text size of the open root, chosen in Settings > Appearance, and the size of its history
    val textStep = { chat.simplex.app.unlock.TextStepSetting(Roots.layout, openRoot) }
    SgTextSizeSetting.read = { textStep().chosen() }
    SgTextSizeSetting.write = { textStep().set(it) }
    SgTextSizeSetting.apply = { Unlock.applyTextStep(it) }
    SgTextSizeSetting.enabled = true
    SgStorage.historyBytes = { openRoot()?.let { Roots.layout.historyBytes(it.index) } }
    SgStorage.enabled = true
    // The calculator's count in Standby: the fact that a message arrived, nothing of it
    SimpleGoCoreEvents.onMessageReceived = { StandbyHints.messageReceived(locked = !UnlockState.isUnlocked) }
    Vault.onChanged = { SimpleGoVault.changed() }
    Vault.onClosed = {
      SimpleGoVault.closed()
      chat.simplex.common.simplego.SimpleGoCryptoStreams.clear()
    }
    // SimpleGo (B30): the videos of a conversation play from their encrypted files, decrypted by ranges in memory
    chat.simplex.common.simplego.SimpleGoCryptoStreams.enabled = true
    // SimpleGo (B32): the sender is told when a contact may not be able to fetch a file from our onion-only file servers
    chat.simplex.common.simplego.SimpleGoFileReach.enabled = true
    SimpleGoVault.backend = VaultBackend
    platform = object : PlatformInterface {
      override suspend fun androidServiceStart() {
        SimplexService.start()
      }

      override fun androidServiceSafeStop() {
        SimplexService.safeStopService()
      }

      override fun androidNotificationsModeChanged(mode: NotificationsMode) {
        if (mode.requiresIgnoringBattery && !SimplexService.isBackgroundAllowed()) {
          appPrefs.backgroundServiceNoticeShown.set(false)
        }
        SimplexService.StartReceiver.toggleReceiver(mode == NotificationsMode.SERVICE)
        SimplexService.AppUpdateReceiver.toggleReceiver(mode == NotificationsMode.SERVICE)
        CoroutineScope(Dispatchers.Default).launch {
          if (mode == NotificationsMode.SERVICE) {
            SimplexService.start()
            // Sometimes, when we change modes fast from one to another, system destroys the service after start.
            // We can wait a little and restart the service, and it will work in 100% of cases
            delay(2000)
            if (!SimplexService.isServiceStarted && appPrefs.notificationsMode.get() == NotificationsMode.SERVICE) {
              Log.i(TAG, "Service tried to start but destroyed by system, repeating once more")
              SimplexService.start()
            }
          } else {
            SimplexService.safeStopService()
          }
        }
        if (mode != NotificationsMode.SERVICE) {
          getWorkManagerInstance().cancelUniqueWork(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
        }
        if (mode != NotificationsMode.PERIODIC) {
          MessagesFetcherWorker.cancelAll()
        }
        SimplexService.showBackgroundServiceNoticeIfNeeded(showOffAlert = false)
      }

      override fun androidChatStartedAfterBeingOff() {
        SimplexService.cancelPassphraseNotification()
        when (appPrefs.notificationsMode.get()) {
          NotificationsMode.SERVICE -> CoroutineScope(Dispatchers.Default).launch { platform.androidServiceStart() }
          NotificationsMode.PERIODIC -> SimplexApp.context.schedulePeriodicWakeUp()
          NotificationsMode.OFF -> {}
        }
      }

      override fun androidChatStopped() {
        getWorkManagerInstance().cancelUniqueWork(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
        SimplexService.safeStopService()
        MessagesFetcherWorker.cancelAll()
      }

      override fun androidChatInitializedAndStarted() {
        // SimpleGo: the contact request to the support until it was sent once (it checks the
        // built-in servers itself before it connects)
        SupportContact.ensureRequested()
        // Prevents from showing "Enable notifications" alert when onboarding wasn't complete yet
        if (chatModel.controller.appPrefs.onboardingStage.get() == OnboardingStage.OnboardingComplete) {
          SimplexService.showBackgroundServiceNoticeIfNeeded()
          if (appPrefs.notificationsMode.get() == NotificationsMode.SERVICE)
            withBGApi {
              platform.androidServiceStart()
            }
        }
      }

      override fun androidSetNightModeIfSupported() {
        if (Build.VERSION.SDK_INT < 31) return
        val light = if (CurrentColors.value.name == DefaultTheme.SYSTEM_THEME_NAME) {
          null
        } else {
          CurrentColors.value.colors.isLight
        }
        val mode = when (light) {
          null -> UiModeManager.MODE_NIGHT_AUTO
          true -> UiModeManager.MODE_NIGHT_NO
          false -> UiModeManager.MODE_NIGHT_YES
        }
        val uiModeManager = androidAppContext.getSystemService(UI_MODE_SERVICE) as UiModeManager
        uiModeManager.setApplicationNightMode(mode)
      }

      override fun androidSetStatusAndNavigationBarAppearance(isLightStatusBar: Boolean, isLightNavBar: Boolean, blackNavBar: Boolean, themeBackgroundColor: Color) {
        val window = mainActivity.get()?.window ?: return
        @Suppress("DEPRECATION")
        val statusLight = isLightStatusBar
        val navBarLight = isLightNavBar || windowOrientation() == WindowOrientation.LANDSCAPE
        val windowInsetController = ViewCompat.getWindowInsetsController(window.decorView)
        if (windowInsetController?.isAppearanceLightStatusBars != statusLight) {
          windowInsetController?.isAppearanceLightStatusBars = statusLight
        }
        window.navigationBarColor = Color.Transparent.toArgb()
        if (windowInsetController?.isAppearanceLightNavigationBars != navBarLight) {
          windowInsetController?.isAppearanceLightNavigationBars = navBarLight
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
          window.decorView.systemUiVisibility = if (statusLight && navBarLight) {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR or OLD_ANDROID_UI_FLAGS
          } else if (statusLight) {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or OLD_ANDROID_UI_FLAGS
          } else if (navBarLight) {
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR or OLD_ANDROID_UI_FLAGS
          } else {
            OLD_ANDROID_UI_FLAGS
          }
          window.navigationBarColor = if (blackNavBar) Color.Black.toArgb() else themeBackgroundColor.toArgb()
        } else {
          window.navigationBarColor = Color.Transparent.toArgb()
        }
      }

      override fun androidRestartNetworkObserver() {
        NetworkObserver.shared.restartNetworkObserver()
      }

      override fun androidIsXiaomiDevice(): Boolean = setOf("xiaomi", "redmi", "poco").contains(Build.BRAND.lowercase())

      @SuppressLint("SourceLockedOrientationActivity")
      @Composable
      override fun androidLockPortraitOrientation() {
        val context = LocalContext.current
        DisposableEffect(Unit) {
          val activity = context as? Activity ?: return@DisposableEffect onDispose {}
          // Lock orientation to portrait in order to have good experience with calls
          activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
          onDispose {
            // SimpleGo: back to the orientation of the messenger (portrait), not to any orientation
            MessengerOrientation.apply(activity)
          }
        }
      }

      override val androidApiLevel: Int get() = Build.VERSION.SDK_INT

      override val androidIsPlayStoreBuild: Boolean get() = BuildConfig.PLAY_STORE
    }
  }

  // Make sure that receivers enabled state is in actual state (same as in prefs)
  private fun reconfigureBroadcastReceivers() {
    val mode = appPrefs.notificationsMode.get()
    SimplexService.StartReceiver.toggleReceiver(mode == NotificationsMode.SERVICE)
    SimplexService.AppUpdateReceiver.toggleReceiver(mode == NotificationsMode.SERVICE)}
}
