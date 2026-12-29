package pt.aguiarvieira.vigilum.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import pt.aguiarvieira.vigilum.MainActivity
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account

/**
 * Notifications for new articles, built from the push payload alone. Images
 * come from the Vigilum server only (the payload gives server paths).
 */
class ArticleNotifications(private val context: Context, private val images: ImageLoader) {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ARTICLES, context.getString(R.string.channel_articles), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_articles_text)
            },
        )
    }

    private fun allowed() = manager.areNotificationsEnabled() &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    suspend fun show(account: Account, payload: PushPayload) {
        if (!allowed() || payload.entries.isEmpty()) return
        ensureChannels()
        for (e in payload.entries) {
            val picture = bitmap(account, e.image, 640)
            val icon = bitmap(account, e.icon, 128)
            val b = base()
                .setContentTitle(e.title.ifBlank { e.feed })
                .setContentText(e.feed)
                .setSubText(e.feed.takeIf { payload.entries.size > 1 })
                .setWhen(e.published.takeIf { it > 0 } ?: System.currentTimeMillis())
                .setShowWhen(true)
                .setLargeIcon(picture ?: icon)
                .setContentIntent(openIntent(OpenRequest(e.id, e.feedId, e.feed)))
                .addAction(0, context.getString(R.string.mark_read), actionIntent(NotificationActions.READ, e.id))
                .addAction(0, context.getString(R.string.star), actionIntent(NotificationActions.STAR, e.id))
            if (picture != null) {
                b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(icon))
            }
            notify(tag(e.id), b.build())
        }
        if (payload.total > 1) {
            val n = payload.total
            val title = context.resources.getQuantityString(R.plurals.new_articles, n, n)
            val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title)
            payload.entries.forEach { inbox.addLine("${it.feed} · ${it.title}") }
            if (n > payload.entries.size) inbox.setSummaryText(context.getString(R.string.and_more, n - payload.entries.size))
            notify(SUMMARY_TAG, base().setContentTitle(title).setStyle(inbox).setGroupSummary(true)
                .setContentIntent(openAppIntent()).build())
        }
    }

    /** [via]: the push method, said in the text. */
    fun showTest(via: String?) {
        if (!allowed()) return
        ensureChannels()
        val text = via?.let { context.getString(R.string.push_test_text_via, it) } ?: context.getString(R.string.push_test_text)
        notify(TEST_TAG, base().setContentTitle(context.getString(R.string.push_test_title))
            .setContentText(text).setContentIntent(openAppIntent()).build())
    }

    fun cancel(entryId: Long) = dismiss(listOf(entryId))

    /**
     * Removes the notifications of articles read (here or elsewhere), and the
     * group summary once no article notification is left.
     */
    fun dismiss(entryIds: Collection<Long>) {
        if (entryIds.isEmpty()) return
        val gone = entryIds.map(::tag).toSet()
        gone.forEach { manager.cancel(it, ID) }
        // (Cancelling is asynchronous: the ones just cancelled may still be listed.)
        val active = context.getSystemService(NotificationManager::class.java).activeNotifications
        if (active.none { it.tag?.startsWith(ENTRY_TAG_PREFIX) == true && it.tag !in gone }) {
            manager.cancel(SUMMARY_TAG, ID)
        }
    }

    private fun notify(tag: String, n: android.app.Notification) {
        try {
            manager.notify(tag, ID, n)
        } catch (_: SecurityException) {
            // Permission revoked meanwhile.
        }
    }

    private fun base() = NotificationCompat.Builder(context, CHANNEL_ARTICLES)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(ContextCompat.getColor(context, R.color.notification_accent))
        .setGroup(GROUP)
        .setAutoCancel(true)
        .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)

    private suspend fun bitmap(account: Account, path: String, size: Int): Bitmap? {
        if (!path.startsWith("/img/")) return null
        val request = ImageRequest.Builder(context).data(account.serverUrl.trimEnd('/') + path).size(size).allowHardware(false).build()
        return (images.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private fun openIntent(open: OpenRequest): PendingIntent = PendingIntent.getActivity(
        context, open.entryId.toInt(),
        Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
            .putExtra(EXTRA_ENTRY, open.entryId).putExtra(EXTRA_FEED, open.feedId).putExtra(EXTRA_FEED_NAME, open.feedName)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun actionIntent(action: String, entryId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, (entryId * 2 + if (action == NotificationActions.STAR) 1 else 0).toInt(),
        Intent(context, NotificationActions::class.java).setAction(action).putExtra(EXTRA_ENTRY, entryId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ARTICLES = "articles"
        const val GROUP = "pt.aguiarvieira.vigilum.ARTICLES"
        const val ACTION_OPEN = "pt.aguiarvieira.vigilum.OPEN_ENTRY"
        const val EXTRA_ENTRY = "entry_id"
        const val EXTRA_FEED = "feed_id"
        const val EXTRA_FEED_NAME = "feed_name"
        private const val ID = 1
        private const val SUMMARY_TAG = "summary"
        private const val TEST_TAG = "test"
        private const val ENTRY_TAG_PREFIX = "entry:"
        private fun tag(entryId: Long) = "$ENTRY_TAG_PREFIX$entryId"

        /** Articles to open, from notification taps; the navigation takes them. */
        val openRequests = MutableStateFlow<OpenRequest?>(null)

        fun openRequest(intent: Intent?): OpenRequest? {
            if (intent?.action != ACTION_OPEN) return null
            val id = intent.getLongExtra(EXTRA_ENTRY, 0).takeIf { it > 0 } ?: return null
            return OpenRequest(id, intent.getLongExtra(EXTRA_FEED, 0), intent.getStringExtra(EXTRA_FEED_NAME).orEmpty())
        }
    }
}
