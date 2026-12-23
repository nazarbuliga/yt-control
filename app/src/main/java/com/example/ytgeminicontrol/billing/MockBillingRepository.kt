package com.example.ytgeminicontrol.billing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default stub implementation of [BillingRepository] returning [SubscriptionTier.FREE].
 *
 * Replace the DI binding in `BillingModule` once a billing SDK (Google Play Billing,
 * RevenueCat, or web checkout verification) is integrated.
 */
@Singleton
class MockBillingRepository @Inject constructor() : BillingRepository {

    private val _subscriptionState = MutableStateFlow(SubscriptionState())
    override val subscriptionState: StateFlow<SubscriptionState> = _subscriptionState.asStateFlow()

    override suspend fun refreshStatus(): SubscriptionState {
        return _subscriptionState.value
    }

    override suspend fun launchPurchase(productId: String): Result<SubscriptionState> {
        return Result.failure(UnsupportedOperationException("Billing SDK not integrated yet"))
    }

    override suspend fun restorePurchases(): Result<SubscriptionState> {
        return Result.success(_subscriptionState.value)
    }
}
