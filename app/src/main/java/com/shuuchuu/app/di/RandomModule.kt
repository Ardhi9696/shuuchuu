package com.shuuchuu.app.di

import com.shuuchuu.app.domain.engine.RandomSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RandomModule {

    /** Sumber acak kriptografis untuk kode Emergency Exit (BR-16). */
    @Provides
    @Singleton
    fun provideRandomSource(): RandomSource {
        val secureRandom = SecureRandom()
        return RandomSource { bound -> secureRandom.nextInt(bound) }
    }
}
