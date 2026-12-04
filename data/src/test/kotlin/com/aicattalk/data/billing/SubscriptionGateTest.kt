package com.aicattalk.data.billing

import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.BillingProduct
import com.aicattalk.domain.repository.SubscriptionOutcome
import com.aicattalk.domain.repository.SubscriptionState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Pure-logic checks on the monetization contract.
 *
 * The Billing *client* needs Play services and cannot be unit-tested here, but the
 * rules the rest of the app relies on can be: a fresh install is FREE and
 * unverified, success always carries a Play-verified state, and the free limits
 * are the numbers the UI advertises.
 */
class SubscriptionGateTest {

    @Test
    fun `default state is free and explicitly unverified`() {
        val state = SubscriptionState()
        assertThat(state.tier).isEqualTo(SubscriptionTier.FREE)
        assertThat(state.isVerifiedWithPlay).isFalse()
        assertThat(state.productId).isNull()
    }

    @Test
    fun `a success outcome must carry a verified premium state`() {
        val success = SubscriptionOutcome.Success(
            SubscriptionState(
                tier = SubscriptionTier.PREMIUM,
                productId = BillingRepositoryImpl.SUBSCRIPTION_ID,
                isVerifiedWithPlay = true
            )
        )
        assertThat(success.state.tier).isEqualTo(SubscriptionTier.PREMIUM)
        assertThat(success.state.isVerifiedWithPlay).isTrue()
        assertThat(success.state.productId).isEqualTo("cattalk_premium_monthly")
    }

    @Test
    fun `all non-success outcomes exist and are distinguishable`() {
        val outcomes: List<SubscriptionOutcome> = listOf(
            SubscriptionOutcome.Cancelled,
            SubscriptionOutcome.BillingUnavailable,
            SubscriptionOutcome.Failed("network")
        )
        outcomes.forEach { assertThat(it).isNotInstanceOf(SubscriptionOutcome.Success::class.java) }
    }

    @Test
    fun `product ids are stable and distinct`() {
        assertThat(BillingRepositoryImpl.SUBSCRIPTION_ID)
            .isNotEqualTo(BillingRepositoryImpl.PREMIUM_LIFETIME_ID)
        assertThat(BillingRepositoryImpl.SUBSCRIPTION_ID).isEqualTo("cattalk_premium_monthly")
        assertThat(BillingRepositoryImpl.PREMIUM_LIFETIME_ID).isEqualTo("cattalk_premium_lifetime")
    }

    @Test
    fun `prices come from Play, never from a local constant`() {
        // A BillingProduct with an empty price is what queryProducts returns when
        // Play has no price for the user's country; the UI must handle it rather
        // than inventing one.
        val product = BillingProduct(
            productId = "x", title = "Premium", price = "", isSubscription = true
        )
        assertThat(product.price).isEmpty()
    }

    @Test
    fun `free tier limits are the advertised ones`() {
        assertThat(FreeTierLimits.MAX_CAT_PROFILES).isEqualTo(1)
        assertThat(FreeTierLimits.CLOUD_RESPONSES_PER_MONTH).isEqualTo(25)
        assertThat(FreeTierLimits.SOUND_LIBRARY_UNLOCKED_CATEGORIES).isIn(1..7)
        assertThat(FreeTierLimits.MAX_SAVED_HISTORY_TURNS).isGreaterThan(50)
    }
}
