package com.shuuchuu.app.di

import com.shuuchuu.app.core.clock.AndroidClockProvider
import com.shuuchuu.app.core.clock.ClockProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ClockModule {

    @Binds
    @Singleton
    abstract fun bindClockProvider(impl: AndroidClockProvider): ClockProvider
}
