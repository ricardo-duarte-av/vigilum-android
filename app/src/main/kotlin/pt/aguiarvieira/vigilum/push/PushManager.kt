package pt.aguiarvieira.vigilum.push

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.data.PushChoice
import pt.aguiarvieira.vigilum.data.SettingsRepository
import pt.aguiarvieira.vigilum.data.sync.SyncScheduler
import pt.aguiarvieira.vigilum.net.Discovery
import pt.aguiarvieira.vigilum.net.VigilumApi

/** How this install hears about new articles. */
enum class PushMode { None, Fcm, UnifiedPush }

/** FCM, where the build has it (play flavor with a Firebase config). */
interface FcmBridge {
    /** The app's Firebase project; null without FCM. */
    val projectId: String?
    suspend fun token(): String?
}

/**
 * Registers this install for push with the signed-in server and handles
 * what arrives. FCM when the server pushes through the app's own Firebase
 * project, else UnifiedPush when a distributor is installed, else none
 * (the periodic sync remains). Payloads are always end-to-end encrypted.
 */
class PushManager(
    private val context: Context,
    private val session: Session,
    private val discovery: Discovery,
    private val api: VigilumApi,
    private val keys: PushKeys,
    private val fcm: FcmBridge,
    private val notifications: ArticleNotifications,
    private val scheduler: SyncScheduler,
    private val json: Json,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val _mode = MutableStateFlow(PushMode.None)
    val mode: StateFlow<PushMode> = _mode

    fun start() {
        notifications.ensureChannels()
        scope.launch {
            combine(session.state, settings.settings.map { it.push }.distinctUntilChanged(), ::Pair).collectLatest { (s, choice) ->
                when (s) {
                    is SessionState.SignedIn -> if (choice == PushChoice.Off) turnOff(s.account) else register(s.account, choice)
                    is SessionState.SignedOut -> {
                        _mode.value = PushMode.None
                        unregisterUnifiedPush()
                    }
                    SessionState.Loading -> Unit
                }
            }
        }
    }

    /** Whether this build can use FCM at all. */
    val fcmAvailable: Boolean get() = fcm.projectId != null

    /** Whether a UnifiedPush distributor is installed. */
    fun unifiedPushAvailable(): Boolean = UnifiedPush.getDistributors(context).isNotEmpty()

    private suspend fun unregisterUnifiedPush() = withContext(Dispatchers.Main) { runCatching { UnifiedPush.unregister(context) } }

    private suspend fun turnOff(account: Account) {
        _mode.value = PushMode.None
        unregisterUnifiedPush()
        withContext(Dispatchers.IO) { runCatching { api.unregisterPush(account.apiBase) } }
    }

    private suspend fun register(account: Account, choice: PushChoice? = null): Unit = withContext(Dispatchers.IO) {
        val choice = choice ?: currentChoice()
        if (choice == PushChoice.Off) return@withContext
        val info = runCatching { discovery.discover(account.serverUrl) }.getOrNull() ?: return@withContext
        val project = fcm.projectId
        if (choice == PushChoice.Automatic && project != null && info.fcmProjectId == project) {
            val token = runCatching { fcm.token() }.getOrNull()
            if (token != null && runCatching { api.registerPush(account.apiBase, KIND_FCM, token, keys.publicKey(), keys.authSecret()) }.isSuccess) {
                _mode.value = PushMode.Fcm
                unregisterUnifiedPush()
                return@withContext
            }
        }
        val vapid = info.unifiedPushVapid
        if (vapid != null && UnifiedPush.getDistributors(context).isNotEmpty()) {
            // The endpoint arrives in UnifiedPushService.onNewEndpoint.
            withContext(Dispatchers.Main) {
                UnifiedPush.tryUseCurrentOrDefaultDistributor(context) { ok ->
                    if (ok) UnifiedPush.register(context, INSTANCE, context.getString(R.string.app_name), vapid)
                }
            }
            return@withContext
        }
        _mode.value = PushMode.None
    }

    /** FCM gave a new token: register it. */
    fun onNewFcmToken() {
        scope.launch { account()?.let { register(it) } }
    }

    fun onUnifiedPushEndpoint(endpoint: PushEndpoint) {
        scope.launch(Dispatchers.IO) {
            val acc = account() ?: return@launch
            val k = endpoint.pubKeySet ?: return@launch // the server only sends encrypted pushes
            if (runCatching { api.registerPush(acc.apiBase, KIND_UNIFIEDPUSH, endpoint.url, k.pubKey, k.auth) }.isSuccess) {
                _mode.value = PushMode.UnifiedPush
            }
        }
    }

    fun onUnifiedPushGone() {
        if (_mode.value == PushMode.UnifiedPush) _mode.value = PushMode.None
    }

    /** An encrypted FCM body (decrypted with our Keystore key). */
    suspend fun onFcmMessage(body: ByteArray) {
        val plain = withContext(Dispatchers.IO) { runCatching { keys.decrypt(body) }.getOrNull() } ?: return
        handle(plain)
    }

    /** A payload already decrypted (UnifiedPush connector). */
    fun onPlainMessage(plain: ByteArray) {
        scope.launch { handle(plain) }
    }

    private suspend fun handle(plain: ByteArray) {
        val payload = runCatching { json.decodeFromString(PushPayload.serializer(), plain.decodeToString()) }.getOrNull() ?: return
        val acc = account() ?: return
        when (payload.type) {
            PushPayload.ENTRIES -> {
                scheduler.scheduleNow()
                notifications.show(acc, payload)
            }
            PushPayload.DISMISS -> {
                notifications.dismiss(payload.ids)
                scheduler.scheduleNow()
            }
            PushPayload.SYNC -> scheduler.scheduleNow()
            PushPayload.TEST -> notifications.showTest(
                when (_mode.value) {
                    PushMode.Fcm -> context.getString(R.string.push_mode_fcm)
                    PushMode.UnifiedPush -> context.getString(R.string.push_mode_unifiedpush)
                    PushMode.None -> null
                },
            )
        }
    }

    /** Asks the server for a test push; the error text if it could not. */
    suspend fun test(): Result<PushMode> = withContext(Dispatchers.IO) {
        val acc = account() ?: return@withContext Result.failure(IllegalStateException("signed out"))
        if (currentChoice() == PushChoice.Off) return@withContext Result.success(PushMode.None)
        if (_mode.value == PushMode.None) register(acc)
        if (_mode.value == PushMode.None) return@withContext Result.success(PushMode.None)
        runCatching { api.testPush(acc.apiBase) }.map { _mode.value }
    }

    private suspend fun currentChoice(): PushChoice = settings.settings.first().push

    /** The account, once the session has loaded (the app may have just started for a push). */
    private suspend fun account(): Account? =
        (withTimeoutOrNull(5_000) { session.state.first { it !is SessionState.Loading } } as? SessionState.SignedIn)?.account

    companion object {
        const val INSTANCE = "default"
        const val KIND_FCM = "fcm"
        const val KIND_UNIFIEDPUSH = "unifiedpush"
    }
}
