package pt.aguiarvieira.vigilum.push

import android.content.Context
import android.util.Base64
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** FCM through Firebase; absent when the build had no Firebase config. */
class FirebaseBridge(private val context: Context) : FcmBridge {
    override val projectId: String?
        get() = FirebaseApp.getApps(context).firstOrNull()?.options?.projectId

    override suspend fun token(): String? {
        if (projectId == null) return null
        return suspendCancellableCoroutine { c ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                c.resume(if (t.isSuccessful) t.result else null)
            }
        }
    }
}

/** Data messages from the server: {"v": "1", "p": <encrypted body, base64url>}. */
@AndroidEntryPoint
class FcmService : FirebaseMessagingService() {
    @Inject lateinit var push: PushManager

    override fun onNewToken(token: String) = push.onNewFcmToken()

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["v"] != "1") return
        val p = message.data["p"] ?: return
        val body = runCatching { Base64.decode(p, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }.getOrNull() ?: return
        // Runs on FCM's worker thread, which has about 10 seconds.
        runBlocking { withTimeoutOrNull(9_000) { push.onFcmMessage(body) } }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object FcmModule {
    @Provides @Singleton
    fun fcm(@ApplicationContext context: Context): FcmBridge = FirebaseBridge(context)
}
