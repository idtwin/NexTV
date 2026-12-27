package com.nextv.core.crypto

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

private const val KEYSET_NAME = "nextv_vault_keyset"
private const val KEYSET_PREFS_NAME = "nextv_vault_keyset_prefs"
private const val STREAMING_KEYSET_NAME = "nextv_m3u_streaming_keyset"
private const val STREAMING_KEYSET_PREFS_NAME = "nextv_m3u_streaming_keyset_prefs"
private const val MASTER_KEY_URI = "android-keystore://nextv_vault_master_key"
private const val VAULT_FILE_NAME = "nextv_vault.enc"
private const val PLAYBACK_PREFS_FILE_NAME = "nextv_playback_prefs.json"

@Module
@InstallIn(SingletonComponent::class)
object VaultDataStoreModule {
    @Provides
    @Singleton
    fun provideVaultAead(
        @ApplicationContext context: Context,
    ): Aead {
        AeadConfig.register()
        val keysetHandle = try {
            buildKeysetManager(context).keysetHandle
        } catch (_: GeneralSecurityException) {
            resetKeysetAndRebuild(context).keysetHandle
        } catch (_: IOException) {
            resetKeysetAndRebuild(context).keysetHandle
        }
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Provides
    @Singleton
    fun provideStreamingAead(
        @ApplicationContext context: Context,
    ): StreamingAead {
        StreamingAeadConfig.register()
        val keysetHandle = try {
            buildStreamingKeysetManager(context).keysetHandle
        } catch (_: GeneralSecurityException) {
            resetStreamingKeysetAndRebuild(context).keysetHandle
        } catch (_: IOException) {
            resetStreamingKeysetAndRebuild(context).keysetHandle
        }
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
    }

    @Provides
    @Singleton
    @Named("vaultSecrets")
    fun provideVaultSecretsDataStore(
        @ApplicationContext context: Context,
        aeadProvider: Provider<Aead>,
    ): DataStore<VaultSecrets> =
        DataStoreFactory.create(
            serializer = createLazyEncryptedVaultSerializer { aeadProvider.get() },
            corruptionHandler = ReplaceFileCorruptionHandler { VaultSecrets() },
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { context.dataStoreFile(VAULT_FILE_NAME) },
        )

    @Provides
    @Singleton
    @Named("playbackPrefs")
    fun providePlaybackPrefsDataStore(
        @ApplicationContext context: Context,
    ): DataStore<PlaybackPrefs> =
        DataStoreFactory.create(
            serializer = PlaybackPrefsSerializer,
            corruptionHandler = ReplaceFileCorruptionHandler { PlaybackPrefs() },
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { context.dataStoreFile(PLAYBACK_PREFS_FILE_NAME) },
        )

    private fun buildKeysetManager(context: Context): AndroidKeysetManager =
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()

    private fun resetKeysetAndRebuild(context: Context): AndroidKeysetManager {
        context.getSharedPreferences(KEYSET_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        return buildKeysetManager(context)
    }

    private fun buildStreamingKeysetManager(context: Context): AndroidKeysetManager =
        AndroidKeysetManager.Builder()
            .withSharedPref(context, STREAMING_KEYSET_NAME, STREAMING_KEYSET_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()

    private fun resetStreamingKeysetAndRebuild(context: Context): AndroidKeysetManager {
        context.getSharedPreferences(STREAMING_KEYSET_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        return buildStreamingKeysetManager(context)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class VaultBindingsModule {
    @Binds
    @Singleton
    abstract fun bindVaultRepository(impl: VaultRepositoryImpl): VaultRepository
}
