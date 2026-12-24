package chat.simplex.app.unlock

import android.app.Activity
import android.app.ActivityOptions
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import chat.simplex.app.MainActivity
import chat.simplex.app.setup.FirstEntry
import chat.simplex.app.setup.SetupActivity
import chat.simplex.app.setup.SetupCode
import chat.simplex.app.setup.SetupCommit
import chat.simplex.app.setup.SetupSession
import chat.simplex.app.setup.SetupSession.CalculatorStep
import chat.simplex.app.vault.Vault
import chat.simplex.common.model.ChatModel
import chat.simplex.app.TAG
import chat.simplex.common.platform.AudioPlayer
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.SimpleGoDatabaseKey
import chat.simplex.common.simplego.SimpleGoLockReset
import chat.simplex.common.views.helpers.DBMigrationResult
import chat.simplex.common.views.helpers.DatabaseUtils
import chat.simplex.common.model.SimpleGoServerCheck
import chat.simplex.common.model.SimpleGoCodeChange
import chat.simplex.common.model.SimpleGoSecurityCentre
import chat.simplex.common.platform.ForResultLaunch
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.common.simplego.dock.DockAssignment
import chat.simplex.common.simplego.dock.QuickFunctions
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.text.SgTextStep
import com.android.calculator2.Calculator
import com.android.calculator2.FormulaHook
import java.io.File
import java.lang.ref.WeakReference

/**
 * B34: what a lock is asked to be. [AUTO] (leaving the app, the screen turning off, "Lock now") follows
 * the automatic lock of the open root (B36, [AutoLock]; Settings > Lock): Standby or Deactivated.
 * [STANDBY], [STANDBY_NO_HINT] and [DEACTIVATED] come from the Dock. In hard mode every lock is
 * Deactivated, as before.
 */
enum class LockKind { AUTO, STANDBY, STANDBY_NO_HINT, DEACTIVATED }

/**
 * The app opens as the calculator, the root of the app task. The messenger ([MainActivity])
 * is started on top of it in the same task only after the unlock code was entered and "="
 * was pressed, or once by the setup assistant right after it stored the unlock code. It is locked again as soon as the app goes to the background or the screen
 * turns off.
 */
object Unlock {
  private const val URI_GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or
      Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
      Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

  const val UNLOCK_CODE_FILE = "unlock_code.bin"

  lateinit var store: SlotCodeRecord
    private set

  lateinit var slots: KeySlots
    private set

  lateinit var chip: KeystoreChip
    private set

  private lateinit var appContext: Context

  private val ready = java.util.concurrent.CountDownLatch(1)

  /** Waits (at most 10 s) until [install] is done, for callers on a binder thread of a process that has just started. */
  fun awaitReady() {
    ready.await(10, java.util.concurrent.TimeUnit.SECONDS)
  }

  private lateinit var hook: UnlockHook

  private val main = Handler(Looper.getMainLooper())

  // End of a picker exemption while the app is in the background: lock if it is still there
  private val exemptionEnded = Runnable {
    if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) lock()
  }

  // Every activity of the app that is not part of the calculator, finished on lock
  private val messengerActivities = LinkedHashSet<Activity>()

  // The calculator while it is in front, for the cancel action of the setup banner
  private var resumedCalculator: WeakReference<Activity>? = null

  // The messenger activity while it is in front, for the code change of the settings
  private var resumedMessenger: WeakReference<Activity>? = null

  // The lock on leaving the app (activity callbacks and the process lifecycle) and on screen off
  @Volatile
  private var onLeaveInstalled = false
  @Volatile
  private var onScreenOffInstalled = false

  /** Both parts of the lock are registered; read by the security centre. */
  val installed: Boolean get() = onLeaveInstalled && onScreenOffInstalled

  fun install(app: Application) {
    appContext = app.applicationContext
    Roots.install(app)
    chip = KeystoreChip(app)
    slots = KeySlots(File(app.noBackupFilesDir, KeySlots.FILE_NAME), chip, timing = LockLog.timing)
    val legacyCipher = KeystoreRecordCipher(app)
    store = SlotCodeRecord(
      slots,
      UnlockCodeStore(File(app.noBackupFilesDir, UNLOCK_CODE_FILE), legacyCipher),
      legacyCleanup = { legacyCipher.deleteKey() },
      databaseKey = { DatabaseUtils.ksDatabasePassword.get() },
      log = { LockLog.i(it) },
      timing = LockLog.timing
    )
    SimpleGoDatabaseKey.changed = ::databaseKeyChanged
    hook = UnlockHook(app, store, Activation.store(app), ::openMessenger, ::startSetup, ::setupCodeEntered, ::returnToSetup, ::startFileSetup)
    FormulaHook.Registry.set(hook)
    app.registerActivityLifecycleCallbacks(object : ActivityCallbacks() {
      override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is CodeChangeCalculator) CodeChange.calculatorCreated(activity)
        else if (!isCalculator(activity)) messengerActivities.add(activity)
      }

      override fun onActivityResumed(activity: Activity) {
        if (isCalculator(activity)) resumedCalculator = WeakReference(activity) else resumedMessenger = WeakReference(activity)
      }

      override fun onActivityPaused(activity: Activity) {
        if (resumedCalculator?.get() === activity) resumedCalculator = null
        if (resumedMessenger?.get() === activity) resumedMessenger = null
      }

      override fun onActivityDestroyed(activity: Activity) {
        messengerActivities.remove(activity)
        CodeChange.calculatorDestroyed(activity)
      }
    })
    // The app went to the background: dispatched by ProcessLifecycleOwner when its last activity stopped.
    // While a picker or camera started for a result is in front, the lock waits until the result
    // arrives (the app comes back, ON_START cancels the timer) or the exemption ends after 60 s.
    ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_STOP -> {
          val left = ForResultLaunch.exemptionLeftMs()
          if (left > 0) main.postDelayed(exemptionEnded, left) else lock()
        }
        Lifecycle.Event.ON_START -> main.removeCallbacks(exemptionEnded)
        else -> {}
      }
    })
    onLeaveInstalled = true
    // Screen off locks without exception
    ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_SCREEN_OFF) lock()
      }
    }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    onScreenOffInstalled = true
    ready.countDown()
  }

  /**
   * Locks and finishes every messenger activity at once, so that the calculator, the task root,
   * is the next view. Nothing is started from the background.
   */
  fun lock(hardIfHardMode: Boolean = true, kind: LockKind = LockKind.AUTO) {
    main.removeCallbacks(exemptionEnded)
    ForResultLaunch.finished()
    // The calculator's history is cleared at every lock (B29)
    if (::appContext.isInitialized) CalculatorHistory.clear(appContext)
    if (::hook.isInitialized) hook.clear()
    if (::store.isInitialized) store.discard()
    // A setup in progress is dropped; it starts again from the activation code
    SetupSession.clear()
    // The results of the security centre are for this unlock only
    SimpleGoSecurityCentre.clear()
    // A code change in progress ends with nothing changed
    CodeChange.clear()
    val wasUnlocked = UnlockState.isUnlocked
    // B34: the open root's Dock (hint, Mute), read while its session is still open
    val dock = if (wasUnlocked) dockOfSession() else null
    // B36: what the automatic lock of the open root does, read while its session is still open
    val autoDeactivates = wasUnlocked && kind == LockKind.AUTO && autoDeactivates(dock?.first?.doubleTap)
    UnlockState.lock()
    messengerActivities.toList().forEach { if (!it.isFinishing) it.finish() }
    if (wasUnlocked) clearMessengerUi()
    if (::store.isInitialized) {
      val deactivate = kind == LockKind.DEACTIVATED || autoDeactivates
      if (wasUnlocked) LockLog.i("lock: ${kind.name.lowercase()}, ${if (deactivate) "deactivated" else "standby"}")
      // Deactivated, or in hard mode every lock; both check the session key, so that goes after them
      if (deactivate) HardLock.request(appContext) else if (hardIfHardMode) HardLock.requestIfHardMode(appContext)
      // The calculator's hint in Standby (B34); none after Deactivated
      if (wasUnlocked) {
        val hard = deactivate || HardLock.flags(appContext).mode == LockMode.HARD
        val hint = if (kind == LockKind.STANDBY_NO_HINT) null else dock?.first?.hint
        StandbyHints.locked(hint ?: chat.simplex.common.simplego.dock.CalcHint.NONE, dock?.second ?: false, hard)
      }
      store.endSession()
    }
    // After an erase of the messenger the process ends as soon as the app is no longer in front
    MessengerErase.onBackground()
  }

  /** The open root with its key, or null while locked. */
  fun openRoot(): OpenRoot? {
    if (!UnlockState.isUnlocked || !::store.isInitialized) return null
    val root = store.sessionRoot()
    val key = store.sessionKey()
    return if (root != null && key != null) OpenRoot(root, key) else null
  }

  /** The text size chosen in the open root (B35b), or null if there is none. */
  fun chosenTextStep(): SgTextStep? = try {
    TextStepSetting(Roots.layout, ::openRoot).chosen()
  } catch (e: Exception) {
    LockLog.i("unlock: the text size was not read: ${e.javaClass.simpleName}")
    null
  }

  /**
   * Puts the text size [chosen] (null: none) in force in the messenger at once, on the page that is shown; no
   * activity is made anew (B36).
   */
  fun applyTextStep(chosen: SgTextStep?) {
    main.post { messengerActivities.toList().forEach { if (!it.isFinishing) MessengerTextSize.apply(it, chosen) } }
  }

  /** The open root's Dock assignment and Mute, or null without a session. */
  private fun dockOfSession(): Pair<DockAssignment, Boolean>? = try {
    val root = store.sessionRoot()
    val key = store.sessionKey()
    if (root == null || key == null) null else DockSettings.assignmentOf(Roots.layout, root, key) to DockSettings.mutedOf(Roots.layout, root, key)
  } catch (e: Exception) {
    LockLog.i("lock: the Dock of the session was not read: ${e.javaClass.simpleName}")
    null
  }

  /**
   * Whether the automatic lock of the open session is Deactivated (B36). It reads the root's record only and
   * never waits or throws; what cannot be read is Standby.
   */
  private fun autoDeactivates(doubleTap: String?): Boolean {
    val code = AutoLockSetting(Roots.layout, ::sessionOfStore).code()
    return AutoLock.deactivates(code, doubleTap)
  }

  private fun sessionOfStore(): OpenRoot? {
    val root = store.sessionRoot()
    val key = store.sessionKey()
    return if (root != null && key != null) OpenRoot(root, key) else null
  }

  /** At an unlock: the choice that GO's double tap made for the automatic lock is carried over once (B36). */
  private fun takeOverAutoLock() {
    try {
      // Without the Dock nothing is taken over; a lock then still follows it, until the next unlock
      val dock = dockOfSession() ?: return
      AutoLockSetting(Roots.layout, ::openRoot).takeOver(dock.first.doubleTap)
    } catch (e: Exception) {
      LockLog.i("auto lock: not taken over: ${e.javaClass.simpleName}")
    }
  }

  // In-memory UI state that would otherwise be shown again after the next unlock.
  // The messenger opens on its start page and the Vault at its home (B32): no open conversation,
  // page or sheet survives a lock. A draft stays with its chat.
  private fun clearMessengerUi() {
    SimpleGoLockReset.apply {
      AudioPlayer.stop()
      chatModel.chatId.value = null
    }
    ModalManager.closeAllModalsEverywhere()
    AlertManager.shared.hideAllAlerts()
    // The failed server check message was among them: the next tap must show it again
    SimpleGoServerCheck.messageCleared()
    AlertManager.privacySensitive.hideAllAlerts()
    ChatModel.fullscreenGalleryVisible.value = false
    ChatModel.sharedContent.value = null
  }

  private fun isCalculator(activity: Activity): Boolean =
    activity.javaClass.name.startsWith("com.android.calculator2.") || activity is CodeChangeCalculator

  /** The activation code and "=" were typed in the calculator: the setup assistant starts. */
  private fun startSetup(activity: Activity) {
    if (restartAfterErase(activity)) return
    SetupSession.start()
    activity.startActivity(Intent(activity, SetupActivity::class.java))
  }

  /**
   * The activation code and "=" on an app that is not activated yet: the setup assistant starts
   * in file mode and keeps [code] in memory only (self-installation).
   */
  private fun startFileSetup(activity: Activity, code: String) {
    if (restartAfterErase(activity)) return
    SetupSession.startFile(code)
    activity.startActivity(Intent(activity, SetupActivity::class.java))
  }

  /**
   * After an erase of the messenger in this process nothing of the old core is left to set up with: a
   * new setup starts in a new process (the calculator comes back; the activation code is typed again).
   */
  private fun restartAfterErase(activity: Activity): Boolean {
    if (!MessengerErase.restartPending) return false
    com.jakewharton.processphoenix.ProcessPhoenix.triggerRebirth(activity.applicationContext)
    return true
  }

  /**
   * "=" in setup mode: the assistant gets [code] through memory, never through the intent. A
   * first entry that is not weak stays in the calculator, which asks for the confirmation at once.
   */
  private fun setupCodeEntered(activity: Activity, code: String) {
    if (SetupSession.calculatorStep == CalculatorStep.SET && SetupCode.checkFirst(code) { false } == FirstEntry.OK) {
      SetupSession.acceptFirstCode(activity.applicationContext, code, ::showSetup)
      return
    }
    SetupSession.codeEntered(code)
    activity.startActivity(Intent(activity, SetupActivity::class.java))
  }

  /** The cancel action of the setup banner: back to the assistant without a code. */
  private fun returnToSetup() {
    SetupSession.cancelCalculator()
    showSetup()
  }

  // The assistant on top of the calculator in front
  private fun showSetup() {
    val calculator = resumedCalculator?.get() ?: return
    if (SetupSession.active) calculator.startActivity(Intent(calculator, SetupActivity::class.java))
  }

  /**
   * The code change of the settings: a calculator of its own ([CodeChangeCalculator]) on top of the messenger in front,
   * in the code change mode, without a transition (the settings drew the circle). The calculator
   * root of the task stays where it is.
   */
  fun startCodeChange() {
    val messenger = resumedMessenger?.get()
    if (messenger == null || !UnlockState.isUnlocked) {
      SimpleGoCodeChange.returned(false)
      return
    }
    CodeChange.begin(store, Activation.store(messenger.applicationContext))
    val options = ActivityOptions.makeCustomAnimation(messenger, 0, 0).toBundle()
    messenger.startActivity(Intent(messenger, CodeChangeCalculator::class.java), options)
  }

  /** Unlocks and starts the messenger on top of [activity], with the intent that was held back while locked. */
  fun openMessenger(activity: Activity) {
    // The upstream onboarding never shows once the setup is done
    SetupCommit.completeIfCommitted(activity.applicationContext)
    if (!completeKeys(activity.applicationContext)) return
    UnlockState.unlock()
    takeOverAutoLock()
    // The favourites bar of the open root, before its list is drawn (B35c)
    SgFavourites.load()
    // The calculator's hint and its count go when the messenger is opened (B34)
    StandbyHints.unlocked()
    // Right after the unlock the history is cleared, so the unlock calculation never stays in it (B29)
    CalculatorHistory.clear(activity)
    val pending = UnlockState.takeIntent()
    val intent = if (pending != null) {
      Intent(pending).setClass(activity, MainActivity::class.java).also { it.flags = pending.flags and URI_GRANT_FLAGS }
    } else {
      Intent(activity, MainActivity::class.java)
    }
    activity.startActivity(intent)
  }

  /**
   * The key side of an unlock. The slot that opened decides the root (slot X opens root X).
   *
   * - The core runs on that root and the Keystore copy is there: the key in use is compared with the
   *   one in the slot (as before).
   * - Hard locked, or the core runs on the other root: [Roots.open] removes the Keystore copy of the
   *   other key, and the core stops and starts on the slot's root with the slot's key; in soft mode the
   *   Keystore copy is then that key, in hard mode there is none.
   * - The slot's flag is `erase`: before anything else the other slot gets random bytes and the
   *   Keystore copy goes ([Roots.eraseOtherFirst]); the other root is erased in the background.
   *
   * False if the core needs the key and there is none.
   */
  private fun completeKeys(context: Context): Boolean {
    val flags = HardLock.flags(context)
    val needsKey = HardLock.locked(context)
    val running = chatModel.chatDbStatus.value == DBMigrationResult.OK
    val target = store.candidateRoot()
    val sameRoot = target == null || target == Roots.current
    val inUse = if (!needsKey && running && sameRoot) DatabaseUtils.ksDatabasePassword.get() else null
    val opened = store.completeUnlock(inUse)
    LockLog.i("unlock: mode=${flags.mode.value} needsKey=$needsKey coreRunning=$running keyOpened=${opened != null} sameRoot=$sameRoot gone=${flags.keystoreCopyGone}")
    if (opened == null) return !needsKey && !(!running && flags.keystoreCopyGone)
    for (step in UnlockPlan.steps(opened.index, opened.flag, Roots.current, needsKey)) {
      when (step) {
        UnlockPlan.Step.ERASE_OTHER_FIRST -> try {
          Roots.eraseOtherFirst(opened, flags)
        } catch (e: Exception) {
          LockLog.i("unlock: the first erase step failed: ${e.javaClass.simpleName}")
        }
        UnlockPlan.Step.KEEP_RUNNING -> return !(!running && flags.keystoreCopyGone)
        UnlockPlan.Step.OPEN_ROOT -> Roots.open(opened.index, opened.databaseKey, flags)
      }
    }
    return true
  }

  /**
   * A database key of the running messenger changed: the open slot follows, the open root's record is
   * sealed with the new key, and in hard mode no Keystore copy stays (in soft mode it gets its tag).
   */
  private fun databaseKeyChanged(newKey: String) {
    val oldKey = store.sessionKey()
    val root = Roots.current
    val state = oldKey?.let { Roots.layout.readState(root, it) }
    val favourites = oldKey?.let { Roots.layout.readFavourites(root, it) }
    store.databaseKeyChanged(newKey)
    // The Vault's index follows the new key (its key is derived from the database key)
    Vault.databaseKeyChanged(newKey)
    if (state != null) {
      try {
        Roots.layout.writeState(root, newKey, state)
      } catch (e: Exception) {
        LockLog.i("roots: the record could not follow the new key: ${e.javaClass.simpleName}")
      }
    }
    if (favourites != null) {
      try {
        Roots.layout.writeFavourites(root, newKey, favourites)
      } catch (e: Exception) {
        LockLog.i("roots: the bar could not follow the new key: ${e.javaClass.simpleName}")
      } finally {
        favourites.fill(0)
      }
    }
    val flags = HardLock.flags(appContext)
    if (flags.mode == LockMode.HARD) {
      flags.keystoreCopyGone = true
      Roots.removeKeystoreCopy()
    } else {
      CopyTag.write(appContext, root)
    }
  }

  /**
   * Called by the messenger while locked: keeps [intent] in memory for the time after the
   * unlock, shows the calculator and finishes [activity] before it draws anything.
   */
  fun showCalculator(activity: Activity, intent: Intent?) {
    val calculator = Intent(activity, Calculator::class.java)
    if (intent != null && isForwardable(intent)) {
      UnlockState.rememberIntent(Intent(intent))
      // Shared content: the calculator holds the URI grants until the messenger receives the intent
      val clip: ClipData? = intent.clipData
      if (clip != null) {
        calculator.clipData = clip
        calculator.addFlags(intent.flags and URI_GRANT_FLAGS)
      }
    }
    activity.startActivity(calculator)
    activity.finish()
    @Suppress("DEPRECATION")
    activity.overridePendingTransition(0, 0)
  }

  private fun isForwardable(intent: Intent): Boolean =
    intent.action != null && intent.action != Intent.ACTION_MAIN &&
        (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0

  abstract class ActivityCallbacks : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
  }
}
