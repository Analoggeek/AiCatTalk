package com.aicattalk.data.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.aicattalk.core.model.CloudUsage
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.BillingProduct
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.repository.SubscriptionOutcome
import com.aicattalk.domain.repository.SubscriptionRepository
import com.aicattalk.domain.repository.SubscriptionState
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Real Google Play Billing integration (v7).
 *
 *  · Queries subscription + in-app products, shows *actual Play prices*.
 *  · Verifies purchases against Play (the authoritative source) via
 *    queryPurchasesAsync; a purchase is only treated as Premium when Play
 *    reports it as PURCHASED and acknowledged.
 *  · Never fabricates success: if Billing is unavailable the outcome is
 *    [SubscriptionOutcome.BillingUnavailable] and the UI says so.
 *
 * NOTE for production: add server-side purchase verification with the Google
 * Play Developer API and Pub/Sub (see docs/MONETIZATION.md). Client-side
 * verification alone is sufficient to unlock UI but not to resist tampering.
 */
@Singleton
class BillingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : SubscriptionRepository, PurchasesUpdatedListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(SubscriptionState())
    override fun observeState() = _state.asStateFlow()

    private var client: BillingClient? = null
    @Volatile private var connected = false
    @Volatile private var pendingPurchase: ((SubscriptionOutcome) -> Unit)? = null
    private val productDetailsCache = mutableMapOf<String, ProductDetails>()

    private suspend fun ensureClient(): BillingClient? {
        if (connected) return client
        val existing = client
        if (existing != null) return if (waitForConnection(existing)) existing else null

        val billing = BillingClient.newBuilder(context)
            .setListener(this)
            // Billing 7 requires explicit opt-in for pending purchases; one-time
            // products must be listed separately or the builder throws.
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()
        client = billing
        return if (waitForConnection(billing)) billing else null
    }

    private suspend fun waitForConnection(billing: BillingClient): Boolean =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                billing.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        connected = result.responseCode == BillingClient.BillingResponseCode.OK
                        if (connected) scope.launch { refreshFromPlay() }
                        if (cont.isActive) cont.resume(connected)
                    }

                    override fun onBillingServiceDisconnected() {
                        connected = false
                        if (cont.isActive) cont.resume(false)
                    }
                })
            }
        }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val callback = pendingPurchase
        pendingPurchase = null
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases.isNullOrEmpty()) {
                    callback?.invoke(SubscriptionOutcome.Failed("No purchase returned"))
                } else {
                    scope.launch {
                        var premium = false
                        for (purchase in purchases) {
                            if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                                if (acknowledge(purchase)) premium = true
                            }
                        }
                        if (premium) {
                            val state = SubscriptionState(
                                tier = SubscriptionTier.PREMIUM,
                                productId = purchases.firstOrNull()?.products?.firstOrNull(),
                                expiryMillis = null,
                                isVerifiedWithPlay = true
                            )
                            _state.value = state
                            persistTier(SubscriptionTier.PREMIUM)
                            callback?.invoke(SubscriptionOutcome.Success(state))
                        } else {
                            callback?.invoke(SubscriptionOutcome.Failed("Purchase is pending"))
                        }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED ->
                callback?.invoke(SubscriptionOutcome.Cancelled)
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
                callback?.invoke(SubscriptionOutcome.BillingUnavailable)
            else -> callback?.invoke(SubscriptionOutcome.Failed(describe(result)))
        }
    }

    override suspend fun currentState(): SubscriptionState = _state.value

    /** True only after Play answered a product query; the UI uses this to explain. */
    val productsLoaded: Boolean get() = productDetailsCache.isNotEmpty()

    override suspend fun queryProducts(): List<BillingProduct> {
        val billing = ensureClient() ?: return emptyList()
        val result = ArrayList<BillingProduct>()

        suspendCancellableCoroutine { cont ->
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    listOf(
                        product(SUBSCRIPTION_ID, BillingClient.ProductType.SUBS),
                        product(PREMIUM_LIFETIME_ID, BillingClient.ProductType.INAPP)
                    )
                ).build()
            billing.queryProductDetailsAsync(params) { billingResult, detailsList ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    detailsList.forEach { details ->
                        details.productId.let { productDetailsCache[it] = details }
                        val price = if (details.productType == BillingClient.ProductType.SUBS) {
                            details.subscriptionOfferDetails?.firstOrNull()?.pricingPhases
                                ?.pricingPhaseList?.firstOrNull()?.formattedPrice ?: ""
                        } else {
                            details.oneTimePurchaseOfferDetails?.formattedPrice ?: ""
                        }
                        result.add(
                            BillingProduct(
                                productId = details.productId,
                                title = details.name,
                                price = price,
                                isSubscription = details.productType == BillingClient.ProductType.SUBS
                            )
                        )
                    }
                }
                if (cont.isActive) cont.resume(Unit)
            }
        }
        return result
    }

    private fun product(id: String, type: String) =
        QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build()

    /** Launches the Play purchase sheet. [activity] must be the host Activity. */
    fun launchPurchase(activity: Activity, productId: String, onResult: (SubscriptionOutcome) -> Unit) {
        val billing = client
        val details = productDetailsCache[productId]
        if (billing == null || !connected || details == null) {
            onResult(SubscriptionOutcome.BillingUnavailable)
            return
        }
        pendingPurchase = onResult
        val paramsBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .apply {
                            val offer = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
                            if (offer != null) setOfferToken(offer)
                        }
                        .build()
                )
            )
        val result = billing.launchBillingFlow(activity, paramsBuilder.build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            pendingPurchase = null
            onResult(
                if (result.responseCode == BillingClient.BillingResponseCode.BILLING_UNAVAILABLE)
                    SubscriptionOutcome.BillingUnavailable
                else SubscriptionOutcome.Failed(describe(result))
            )
        }
    }

    override suspend fun purchase(productId: String): SubscriptionOutcome {
        val activity = com.aicattalk.core.common.ActivityProvider.get()
            ?: return SubscriptionOutcome.Failed("Open the app again to continue the purchase")
        return suspendCancellableCoroutine { cont ->
            launchPurchase(activity, productId) { outcome ->
                if (cont.isActive) cont.resume(outcome)
            }
        }
    }

    override suspend fun restorePurchases(): List<SubscriptionState> {
        ensureClient() ?: return emptyList()
        refreshFromPlay()
        return listOf(_state.value)
    }

    override suspend fun acknowledgeIfNeeded() {
        val billing = ensureClient() ?: return
        queryPurchases(billing, BillingClient.ProductType.SUBS).forEach { acknowledge(it) }
        queryPurchases(billing, BillingClient.ProductType.INAPP).forEach { acknowledge(it) }
    }

    private suspend fun queryPurchases(billing: BillingClient, type: String): List<Purchase> =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                billing.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder().setProductType(type).build()
                ) { result, purchases ->
                    if (cont.isActive) {
                        cont.resume(if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases else emptyList())
                    }
                }
            }
        }

    private suspend fun refreshFromPlay() {
        val billing = client ?: return
        val subs = queryPurchases(billing, BillingClient.ProductType.SUBS)
        val inapps = queryPurchases(billing, BillingClient.ProductType.INAPP)
        val active = (subs + inapps).filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                (it.isAcknowledged || runCatching { acknowledge(it) }.isSuccess)
        }
        val premium = active.isNotEmpty()
        _state.value = SubscriptionState(
            tier = if (premium) SubscriptionTier.PREMIUM else SubscriptionTier.FREE,
            productId = active.firstOrNull()?.products?.firstOrNull(),
            isVerifiedWithPlay = premium
        )
        persistTier(if (premium) SubscriptionTier.PREMIUM else SubscriptionTier.FREE)
    }

    private suspend fun acknowledge(purchase: Purchase): Boolean {
        if (purchase.isAcknowledged) return true
        val billing = client ?: return false
        return suspendCancellableCoroutine { cont ->
            billing.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            ) { result ->
                if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
            }
        }
    }

    private suspend fun persistTier(tier: SubscriptionTier) {
        settingsRepository.update { it.copy(subscriptionTier = tier) }
    }

    override suspend fun consumeMonthlyUsage() {
        // One definition of the 30-day window lives in core:model (CloudUsage), so the
        // screenshot in the paywall and the actual reset can never disagree.
        val now = System.currentTimeMillis()
        val next = CloudUsage.recordUsage(settingsRepository.current(), now)
        settingsRepository.update { s ->
            s.copy(
                usagePeriodStart = next.usagePeriodStart,
                responsesUsedThisMonth = next.responsesUsedThisMonth
            )
        }
    }

    private fun describe(result: BillingResult): String =
        "${result.responseCode}: ${result.debugMessage.take(120)}"

    companion object {
        private const val TAG = "BillingRepository"
        const val SUBSCRIPTION_ID = "cattalk_premium_monthly"
        const val PREMIUM_LIFETIME_ID = "cattalk_premium_lifetime"
    }
}
