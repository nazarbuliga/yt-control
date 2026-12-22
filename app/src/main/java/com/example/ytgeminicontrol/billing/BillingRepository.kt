package com.example.ytgeminicontrol.billing

import kotlinx.coroutines.flow.StateFlow

enum class SubscriptionTier {
    FREE,
    CLOUD_PRO
}

data class SubscriptionState(
    val tier: SubscriptionTier = SubscriptionTier.FREE,
    val isActive: Boolean = false,
    val expiresAtMs: Long? = null,
    val productId: String? = null,
    val isLoading: Boolean = false
)

/**
 * Abstraction for subscription billing so the app can run without heavy billing SDKs
 * until a distribution channel and payment provider are finalized.
 */
interface BillingRepository {
    val subscriptionState: StateFlow<SubscriptionState>

    suspend fun refreshStatus(): SubscriptionState

    suspend fun launchPurchase(
        productId: String = PRODUCT_CLOUD_PRO_MONTHLY
    ): Result<SubscriptionState>

    suspend fun restorePurchases(): Result<SubscriptionState>

    companion object {
        const val PRODUCT_CLOUD_PRO_MONTHLY = "cloud_pro_monthly"
    }
}
