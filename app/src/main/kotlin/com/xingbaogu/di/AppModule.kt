@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.xingbaogu.di

import android.content.Context
import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.datastore.KeystoreSecureStore
import com.xingbaogu.core.datastore.SecureStore
import com.xingbaogu.core.datastore.SettingsDataStore
import com.xingbaogu.core.network.HttpClientProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    @Provides @Singleton
    fun dispatchers() = AppDispatchers()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): SettingsDataStore = SettingsDataStore.getInstance(context)

    @Provides @Singleton
    fun keystore(@ApplicationContext context: Context): KeystoreSecureStore = KeystoreSecureStore(context)

    @Provides @Singleton
    fun httpClient(): OkHttpClient = HttpClientProvider.webDav
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SecureStoreModule {
    @Binds fun secureStore(store: KeystoreSecureStore): SecureStore
}
