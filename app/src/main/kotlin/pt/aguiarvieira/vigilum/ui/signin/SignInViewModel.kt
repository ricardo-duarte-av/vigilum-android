package pt.aguiarvieira.vigilum.ui.signin

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.aguiarvieira.vigilum.auth.SignInManager
import pt.aguiarvieira.vigilum.auth.SignInProgress
import pt.aguiarvieira.vigilum.net.DiscoveryException
import pt.aguiarvieira.vigilum.net.ServerInfo
import javax.inject.Inject

enum class AddressError { Invalid, Unreachable, NotVigilum, AppsNotSupported, Misconfigured }

data class SignInUiState(
    val address: String = "",
    val checking: Boolean = false,
    val addressError: AddressError? = null,
    val errorDetail: String = "",
    val server: ServerInfo? = null,
    /** The "not secure" confirmation is showing. */
    val confirmInsecure: Boolean = false,
)

@HiltViewModel
class SignInViewModel @Inject constructor(private val signIn: SignInManager) : ViewModel() {
    private val _state = MutableStateFlow(SignInUiState())
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    val progress: StateFlow<SignInProgress> = signIn.progress

    private val _openBrowser = Channel<Uri>(Channel.BUFFERED)
    /** Authorization URLs to open in a Custom Tab. */
    val openBrowser = _openBrowser.receiveAsFlow()

    fun onAddressChange(value: String) = _state.update { it.copy(address = value, addressError = null) }

    fun check() {
        val address = _state.value.address
        if (address.isBlank() || _state.value.checking) return
        _state.update { it.copy(checking = true, addressError = null) }
        viewModelScope.launch {
            try {
                val info = signIn.discover(address)
                _state.update { it.copy(checking = false, server = info) }
            } catch (e: DiscoveryException) {
                val error = when (e) {
                    is DiscoveryException.InvalidAddress -> AddressError.Invalid
                    is DiscoveryException.Unreachable -> AddressError.Unreachable
                    is DiscoveryException.NotVigilum -> AddressError.NotVigilum
                    is DiscoveryException.AppsNotSupported -> AddressError.AppsNotSupported
                    is DiscoveryException.Misconfigured -> AddressError.Misconfigured
                }
                _state.update {
                    it.copy(checking = false, addressError = error, errorDetail = (e.cause?.message ?: e.message).orEmpty())
                }
            }
        }
    }

    fun changeServer() = _state.update { it.copy(server = null, confirmInsecure = false) }

    /** Opens the browser; for http servers only after the user confirmed. */
    fun startSignIn(insecureConfirmed: Boolean = false) {
        val server = _state.value.server ?: return
        if (server.insecure && !insecureConfirmed) {
            _state.update { it.copy(confirmInsecure = true) }
            return
        }
        _state.update { it.copy(confirmInsecure = false) }
        signIn.clearError()
        viewModelScope.launch { _openBrowser.send(signIn.authorizationUri(server)) }
    }

    fun dismissInsecure() = _state.update { it.copy(confirmInsecure = false) }

    fun clearError() = signIn.clearError()
}
