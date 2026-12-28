package pt.aguiarvieira.vigilum.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(private val session: Session) : ViewModel() {
    val state: StateFlow<SessionState> = session.state

    fun signOut() {
        viewModelScope.launch { session.signOut() }
    }
}
