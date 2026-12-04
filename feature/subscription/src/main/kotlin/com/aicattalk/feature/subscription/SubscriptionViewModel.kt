package com.aicattalk.feature.subscription

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.BillingProduct
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.repository.SubscriptionOutcome
import com.aicattalk.domain.repository.SubscriptionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SubscriptionUiState(
    val products: List<BillingProduct> = emptyList(),
    val tier: SubscriptionTier = SubscriptionTier.FREE,
    val purchaseInProgress: Boolean = false,
    val message: String? = null,
    val billingAvailable: Boolean = true,
    val isRestoring: Boolean = false,
    val monthlyUsage: Int = 0
)

@HiltViewModel
class SubscriptionViewModel @Inject constructor(
    private val repository: SubscriptionRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _ui = MutableStateFlow(SubscriptionUiState())
    val state: StateFlow<SubscriptionUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeState().collect { s -> _ui.update { it.copy(tier = s.tier) } }
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { s ->
                _ui.update { it.copy(monthlyUsage = s.responsesUsedThisMonth) }
            }
        }
        loadProducts()
    }

    fun loadProducts() {
        viewModelScope.launch {
            val products = runCatching { repository.queryProducts() }.getOrDefault(emptyList())
            _ui.update { it.copy(products = products, billingAvailable = products.isNotEmpty()) }
        }
    }

    fun purchase(productId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(purchaseInProgress = true, message = null) }
            val outcome = repository.purchase(productId)
            _ui.update {
                it.copy(
                    purchaseInProgress = false,
                    message = when (outcome) {
                        is SubscriptionOutcome.Success -> "Premium unlocked. Thank you!"
                        SubscriptionOutcome.Cancelled -> null
                        SubscriptionOutcome.BillingUnavailable ->
                            "Google Play Billing isn't available on this device."
                        is SubscriptionOutcome.Failed -> outcome.message
                    }
                )
            }
        }
    }

    fun restore() {
        viewModelScope.launch {
            _ui.update { it.copy(isRestoring = true) }
            val restored = runCatching { repository.restorePurchases() }.getOrDefault(emptyList())
            runCatching { repository.acknowledgeIfNeeded() }
            _ui.update {
                it.copy(
                    isRestoring = false,
                    message = if (restored.any { s -> s.tier == SubscriptionTier.PREMIUM })
                        "Premium restored" else "No previous purchase found"
                )
            }
        }
    }

    fun dismissMessage() = _ui.update { it.copy(message = null) }
}
