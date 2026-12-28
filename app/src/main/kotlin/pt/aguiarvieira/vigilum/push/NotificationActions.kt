package pt.aguiarvieira.vigilum.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.data.ReaderRepository
import pt.aguiarvieira.vigilum.data.sync.SyncScheduler
import pt.aguiarvieira.vigilum.di.ApplicationScope
import javax.inject.Inject

/** "Mark read" and "Star" on a notification: changed locally, sent by a sync. */
@AndroidEntryPoint
class NotificationActions : BroadcastReceiver() {
    @Inject lateinit var session: Session
    @Inject lateinit var repository: ReaderRepository
    @Inject lateinit var scheduler: SyncScheduler
    @Inject lateinit var notifications: ArticleNotifications
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ArticleNotifications.EXTRA_ENTRY, 0).takeIf { it > 0 } ?: return
        notifications.cancel(id)
        val pending = goAsync()
        scope.launch {
            try {
                // The app may have just started for this: wait for the account.
                val signedIn = withTimeoutOrNull(5_000) { session.state.first { it !is SessionState.Loading } } is SessionState.SignedIn
                if (signedIn) {
                    when (intent.action) {
                        READ -> repository.setRead(listOf(id), true)
                        STAR -> repository.setStarred(id, true)
                    }
                    scheduler.scheduleNow()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val READ = "pt.aguiarvieira.vigilum.MARK_READ"
        const val STAR = "pt.aguiarvieira.vigilum.STAR"
    }
}
