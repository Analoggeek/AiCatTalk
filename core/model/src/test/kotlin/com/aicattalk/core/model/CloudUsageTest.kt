package com.aicattalk.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The 25-cloud-readings-per-month free cap. This was previously advertised in the
 * paywall but never enforced and never incremented, so the counter always read 0.
 * The window arithmetic lives here so it can be checked without Play Billing.
 */
class CloudUsageTest {

    private val t0 = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000
    private val period = FreeTierLimits.USAGE_PERIOD_MS

    @Test
    fun `period is thirty days`() {
        assertThat(period).isEqualTo(30 * day)
    }

    @Test
    fun `a never-used account is inside its window`() {
        val settings = UserSettings(usagePeriodStart = 0L, responsesUsedThisMonth = 0)
        assertThat(CloudUsage.isWindowExpired(settings, t0)).isTrue()
        assertThat(CloudUsage.usedInCurrentWindow(settings, t0)).isEqualTo(0)
        assertThat(CloudUsage.isExhausted(settings, isPremium = false, now = t0)).isFalse()
    }

    @Test
    fun `the first call starts a window and counts once`() {
        val after = CloudUsage.recordUsage(
            UserSettings(usagePeriodStart = 0L, responsesUsedThisMonth = 0), t0
        )
        assertThat(after.usagePeriodStart).isEqualTo(t0)
        assertThat(after.responsesUsedThisMonth).isEqualTo(1)
        assertThat(CloudUsage.isWindowExpired(after, t0)).isFalse()
    }

    @Test
    fun `calls accumulate inside one window`() {
        var settings = UserSettings(usagePeriodStart = t0, responsesUsedThisMonth = 0)
        repeat(7) { settings = CloudUsage.recordUsage(settings, t0 + it * day) }
        assertThat(settings.responsesUsedThisMonth).isEqualTo(7)
        assertThat(settings.usagePeriodStart).isEqualTo(t0)
    }

    @Test
    fun `the cap blocks free accounts and not premium`() {
        val atCap = UserSettings(
            usagePeriodStart = t0,
            responsesUsedThisMonth = FreeTierLimits.CLOUD_RESPONSES_PER_MONTH
        )
        assertThat(CloudUsage.isExhausted(atCap, isPremium = false, now = t0)).isTrue()
        assertThat(CloudUsage.isExhausted(atCap, isPremium = true, now = t0)).isFalse()
        val oneUnder = atCap.copy(
            responsesUsedThisMonth = FreeTierLimits.CLOUD_RESPONSES_PER_MONTH - 1
        )
        assertThat(CloudUsage.isExhausted(oneUnder, isPremium = false, now = t0)).isFalse()
    }

    @Test
    fun `an expired window frees the quota again`() {
        val usedUp = UserSettings(usagePeriodStart = t0, responsesUsedThisMonth = 25)
        // One day short of the window: still counted.
        assertThat(CloudUsage.usedInCurrentWindow(usedUp, t0 + 29 * day)).isEqualTo(25)
        assertThat(CloudUsage.isExhausted(usedUp, false, t0 + 29 * day)).isTrue()
        // Past the window: the count rolls to zero without any scheduled job.
        assertThat(CloudUsage.isWindowExpired(usedUp, t0 + period + 1)).isTrue()
        assertThat(CloudUsage.usedInCurrentWindow(usedUp, t0 + period + 1)).isEqualTo(0)
        assertThat(CloudUsage.isExhausted(usedUp, false, t0 + period + 1)).isFalse()
    }

    @Test
    fun `using the quota again after expiry starts a fresh window`() {
        val usedUp = UserSettings(usagePeriodStart = t0, responsesUsedThisMonth = 25)
        val reset = CloudUsage.recordUsage(usedUp, t0 + period + 1)
        assertThat(reset.usagePeriodStart).isEqualTo(t0 + period + 1)
        assertThat(reset.responsesUsedThisMonth).isEqualTo(1)
    }

    @Test
    fun `the window boundary is exclusive`() {
        val settings = UserSettings(usagePeriodStart = t0, responsesUsedThisMonth = 25)
        assertThat(CloudUsage.isWindowExpired(settings, t0 + period)).isFalse()
        assertThat(CloudUsage.isWindowExpired(settings, t0 + period + 1)).isTrue()
    }

    @Test
    fun `recording usage leaves other settings untouched`() {
        val base = UserSettings(
            usagePeriodStart = t0,
            responsesUsedThisMonth = 4,
            appLanguage = SupportedLanguage.JAPANESE,
            saveRecordings = true,
            subscriptionTier = SubscriptionTier.PREMIUM
        )
        val after = CloudUsage.recordUsage(base, t0 + day)
        assertThat(after.appLanguage).isEqualTo(SupportedLanguage.JAPANESE)
        assertThat(after.saveRecordings).isTrue()
        assertThat(after.subscriptionTier).isEqualTo(SubscriptionTier.PREMIUM)
        assertThat(after.responsesUsedThisMonth).isEqualTo(5)
    }
}
