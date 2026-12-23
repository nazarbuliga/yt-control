package com.example.ytgeminicontrol.di

import com.example.ytgeminicontrol.billing.BillingRepository
import com.example.ytgeminicontrol.billing.MockBillingRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BillingModule {

    @Binds
    @Singleton
    abstract fun bindBillingRepository(
        impl: MockBillingRepository
    ): BillingRepository
}
