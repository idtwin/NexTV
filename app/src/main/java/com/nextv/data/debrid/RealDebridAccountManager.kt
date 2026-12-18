package com.nextv.data.debrid

import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface RealDebridAccountState {
    data object NotConfigured : RealDebridAccountState

    data object Checking : RealDebridAccountState

    data class Premium(
        val username: String,
        val expirationEpochMillis: Long?,
        val premiumSecondsRemaining: Long,
    ) : RealDebridAccountState

    data class Free(
        val username: String,
    ) : RealDebridAccountState

    data class Error(
        val message: String,
        val isAuthError: Boolean = false,
    ) : RealDebridAccountState
}

/**
 * Coordinates live Real-Debrid `/user` status checks and exposes reactive account state
 * to the top status bar and Settings UI.
 */
@Singleton
class RealDebridAccountManager @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val apiClient: RealDebridApiClient,
) : DebridRepositoryContract {

    private val refreshMutex = Mutex()
    private val _accountState = MutableStateFlow<RealDebridAccountState>(RealDebridAccountState.NotConfigured)
    val accountState: StateFlow<RealDebridAccountState> = _accountState.asStateFlow()

    override suspend fun isAuthorized(): Boolean {
        val current = _accountState.value
        if (current is RealDebridAccountState.Premium || current is RealDebridAccountState.Free) {
            return true
        }
        val refreshed = refreshStatus()
        return refreshed is RealDebridAccountState.Premium || refreshed is RealDebridAccountState.Free
    }

    fun markNotConfigured() {
        _accountState.value = RealDebridAccountState.NotConfigured
    }

    suspend fun refreshStatus(): RealDebridAccountState = refreshMutex.withLock {
        val token = vaultRepository.currentSecrets().realDebridToken.trim()
        if (token.isEmpty()) {
            _accountState.value = RealDebridAccountState.NotConfigured
            return@withLock RealDebridAccountState.NotConfigured
        }

        _accountState.value = RealDebridAccountState.Checking
        val nextState = try {
            val user = apiClient.getUser(token = token, bypassCache = true)
            if (user.isPremium) {
                RealDebridAccountState.Premium(
                    username = user.username.ifBlank { "Member" },
                    expirationEpochMillis = user.expirationEpochMillis(),
                    premiumSecondsRemaining = user.premium,
                )
            } else {
                RealDebridAccountState.Free(
                    username = user.username.ifBlank { "Free Account" },
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (auth: RealDebridError.Unauthorized) {
            RealDebridAccountState.Error(
                message = auth.detail.ifBlank { "Invalid or expired Real-Debrid token." },
                isAuthError = true,
            )
        } catch (error: RealDebridError) {
            RealDebridAccountState.Error(
                message = error.message ?: "Real-Debrid connection check failed.",
                isAuthError = false,
            )
        } catch (t: Throwable) {
            RealDebridAccountState.Error(
                message = SafeNetworkError.summarize(t),
                isAuthError = false,
            )
        }
        _accountState.value = nextState
        nextState
    }
}
