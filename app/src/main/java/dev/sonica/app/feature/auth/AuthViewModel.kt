package dev.sonica.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sonica.app.AppContainer
import dev.sonica.app.core.plex.model.MusicSection
import dev.sonica.app.core.plex.model.PlexResource
import dev.sonica.app.core.plex.model.PlexServerConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface AuthStep {
    data object Welcome : AuthStep
    data class WaitingForBrowser(val pinCode: String, val authUrl: String) : AuthStep
    data class PlexPassRequired(val username: String) : AuthStep
    data class SelectServer(
        val servers: List<PlexResource>,
        val isConnecting: Boolean = false
    ) : AuthStep
    data class SelectMusicLibrary(
        val serverConfig: PlexServerConfig,
        val sections: List<MusicSection>
    ) : AuthStep
    data object Ready : AuthStep
}

data class AuthUiState(
    val step: AuthStep = AuthStep.Welcome,
    val isLoading: Boolean = false,
    val error: String? = null
)

class AuthViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var pollJob: Job? = null

    init {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            when {
                session.authToken.isNullOrBlank() -> _uiState.value = AuthUiState(AuthStep.Welcome)
                !session.hasPlexPass -> _uiState.value = AuthUiState(
                    AuthStep.PlexPassRequired(session.username.orEmpty())
                )
                session.server == null || session.server.sectionId.isBlank() -> loadServers(session.authToken)
                else -> _uiState.value = AuthUiState(AuthStep.Ready)
            }
        }
    }

    fun startPlexLogin(onOpenBrowser: (String) -> Unit) {
        pollJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val clientId = container.sessionStore.getOrCreateClientId()
                val pin = container.plexAuthClient.createPin(clientId)
                val authUrl = container.plexAuthClient.buildAuthUrl(clientId, pin.code)
                _uiState.value = AuthUiState(
                    step = AuthStep.WaitingForBrowser(pin.code, authUrl),
                    isLoading = false
                )
                onOpenBrowser(authUrl)
                pollForToken(clientId, pin.id)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to start Plex login") }
            }
        }
    }

    private fun pollForToken(clientId: String, pinId: Long) {
        pollJob = viewModelScope.launch {
            repeat(120) {
                if (!isActive) return@launch
                delay(2_000L)
                val pinResult = runCatching {
                    container.plexAuthClient.pollPin(clientId, pinId)
                }.getOrNull() ?: return@repeat

                val token = pinResult.authToken
                if (!token.isNullOrBlank()) {
                    verifyAccountAndContinue(clientId, token)
                    return@launch
                }
            }
            _uiState.update {
                it.copy(step = AuthStep.Welcome, error = "Login timed out. Please try again.")
            }
        }
    }

    fun recheckPlexPass() {
        viewModelScope.launch {
            val session = container.sessionStore.sessionFlow.first()
            val token = session.authToken ?: return@launch
            val clientId = container.sessionStore.getOrCreateClientId()
            verifyAccountAndContinue(clientId, token)
        }
    }

    private suspend fun verifyAccountAndContinue(clientId: String, token: String) {
        _uiState.update { it.copy(isLoading = true, error = null) }
        runCatching {
            val user = container.plexAuthClient.fetchUser(clientId, token)
            val displayName = user.title.ifBlank { user.username }
            container.sessionStore.saveAuth(
                token = token,
                username = displayName,
                userThumb = user.thumb,
                hasPlexPass = user.hasActivePlexPass
            )
            if (!user.hasActivePlexPass) {
                _uiState.value = AuthUiState(
                    step = AuthStep.PlexPassRequired(displayName),
                    isLoading = false
                )
            } else {
                loadServers(token)
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, error = err.message ?: "Account verification failed") }
        }
    }

    private suspend fun loadServers(token: String) {
        _uiState.update { it.copy(isLoading = true, error = null) }
        runCatching {
            val clientId = container.sessionStore.getOrCreateClientId()
            val servers = container.plexAuthClient.fetchServers(clientId, token)
            if (servers.isEmpty()) {
                _uiState.update { it.copy(isLoading = false, error = "No Plex Media Servers found on your account.") }
            } else {
                _uiState.value = AuthUiState(step = AuthStep.SelectServer(servers), isLoading = false)
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load Plex servers") }
        }
    }

    fun selectServer(resource: PlexResource) {
        viewModelScope.launch {
            val currentStep = _uiState.value.step as? AuthStep.SelectServer ?: return@launch
            _uiState.value = AuthUiState(step = currentStep.copy(isConnecting = true))

            runCatching {
                val session = container.sessionStore.sessionFlow.first()
                val clientId = container.sessionStore.getOrCreateClientId()
                val fallbackToken = session.authToken.orEmpty()
                val bestUri = container.plexAuthClient.selectBestConnection(resource, clientId, fallbackToken)
                    ?: throw IllegalStateException("Could not reach ${resource.name}")

                val serverConfig = PlexServerConfig(
                    name = resource.name,
                    machineIdentifier = resource.clientIdentifier,
                    baseUrl = bestUri,
                    accessToken = resource.accessToken ?: fallbackToken
                )
                val musicSections = container.plexMediaClient.getMusicSections(serverConfig, clientId)
                if (musicSections.isEmpty()) {
                    throw IllegalStateException("No music libraries found on ${resource.name}")
                }
                if (musicSections.size == 1) {
                    val only = musicSections.first()
                    container.sessionStore.saveServer(
                        serverConfig.copy(sectionId = only.id, sectionTitle = only.title)
                    )
                    _uiState.value = AuthUiState(step = AuthStep.Ready)
                } else {
                    _uiState.value = AuthUiState(
                        step = AuthStep.SelectMusicLibrary(serverConfig, musicSections)
                    )
                }
            }.onFailure { err ->
                _uiState.value = AuthUiState(
                    step = currentStep.copy(isConnecting = false),
                    error = err.message ?: "Connection failed"
                )
            }
        }
    }

    fun selectMusicSection(serverConfig: PlexServerConfig, section: MusicSection) {
        viewModelScope.launch {
            container.sessionStore.saveServer(
                serverConfig.copy(sectionId = section.id, sectionTitle = section.title)
            )
            _uiState.value = AuthUiState(step = AuthStep.Ready)
        }
    }

    fun signOut() {
        pollJob?.cancel()
        viewModelScope.launch {
            container.sessionStore.signOut()
            _uiState.value = AuthUiState(step = AuthStep.Welcome)
        }
    }

    override fun onCleared() {
        pollJob?.cancel()
        super.onCleared()
    }
}
