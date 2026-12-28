package pt.aguiarvieira.vigilum.push

import dagger.hilt.android.AndroidEntryPoint
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage
import javax.inject.Inject

/** Receives from the UnifiedPush distributor; the connector decrypts messages with its keys. */
@AndroidEntryPoint
class UnifiedPushService : PushService() {
    @Inject lateinit var push: PushManager

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) = push.onUnifiedPushEndpoint(endpoint)

    override fun onMessage(message: PushMessage, instance: String) {
        // Only encrypted messages, as the server always sends; anything else is ignored.
        if (message.decrypted) push.onPlainMessage(message.content)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) = push.onUnifiedPushGone()

    override fun onUnregistered(instance: String) = push.onUnifiedPushGone()
}
