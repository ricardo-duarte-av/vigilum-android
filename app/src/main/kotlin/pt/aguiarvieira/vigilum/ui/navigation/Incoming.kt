package pt.aguiarvieira.vigilum.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow

/** Requests from outside the app that the navigation takes up when it can. */
object Incoming {
    /** An address shared to Vigilum, to subscribe to. */
    val addFeed = MutableStateFlow<String?>(null)
}
