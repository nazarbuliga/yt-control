package com.example.ytgeminicontrol.billing

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MockBillingRepositoryTest {

    private lateinit var repository: MockBillingRepository

    @Before
    fun setUp() {
        repository = MockBillingRepository()
    }

    @Test
    fun `default subscription state is inactive FREE`() {
        val state = repository.subscriptionState.value
        assertEquals(SubscriptionTier.FREE, state.tier)
        assertFalse(state.isActive)
        assertNull(state.expiresAtMs)
        assertNull(state.productId)
        assertFalse(state.isLoading)
    }

    @Test
    fun `refreshStatus returns current FREE state`() = runTest {
        val refreshed = repository.refreshStatus()
        assertEquals(SubscriptionTier.FREE, refreshed.tier)
        assertFalse(refreshed.isActive)
        assertEquals(repository.subscriptionState.value, refreshed)
    }

    @Test
    fun `launchPurchase fails cleanly when billing SDK is not integrated`() = runTest {
        val result = repository.launchPurchase(BillingRepository.PRODUCT_CLOUD_PRO_MONTHLY)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun `restorePurchases returns current FREE state without mutating tier`() = runTest {
        val result = repository.restorePurchases()
        assertTrue(result.isSuccess)
        assertEquals(SubscriptionState(), result.getOrNull())
        assertEquals(SubscriptionTier.FREE, repository.subscriptionState.value.tier)
    }
}
