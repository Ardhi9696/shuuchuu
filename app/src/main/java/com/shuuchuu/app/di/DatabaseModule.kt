package com.shuuchuu.app.di

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideSqlDriver(@ApplicationContext context: Context): SqlDriver =
        AndroidSqliteDriver(
            schema = ShuuchuuDatabase.Schema,
            context = context,
            name = "shuuchuu.db",
        )

    @Provides
    @Singleton
    fun provideDatabase(driver: SqlDriver): ShuuchuuDatabase =
        ShuuchuuDatabase(driver)
}
