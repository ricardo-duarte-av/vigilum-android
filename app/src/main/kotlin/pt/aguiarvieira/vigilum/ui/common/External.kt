package pt.aguiarvieira.vigilum.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri

/**
 * Opens a page on another site, only ever because the user asked. An app
 * that claims the link (a site's own app) gets it first; otherwise it opens
 * in a Custom Tab when [inApp] and a browser supports it, else in the
 * default browser or any app that can.
 */
fun openExternal(context: Context, url: String, inApp: Boolean = true) {
    val uri = url.toUri()
    val web = uri.scheme == "http" || uri.scheme == "https"
    val view = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (web) {
        try {
            context.startActivity(Intent(view).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER))
            return
        } catch (_: ActivityNotFoundException) {
            // No app claims it: a browser then.
        }
    }
    try {
        if (web && inApp) {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
        } else {
            context.startActivity(view)
        }
    } catch (_: ActivityNotFoundException) {
        // Nothing can open it; ignore.
    }
}

/** The system share sheet for an article. */
fun shareLink(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
