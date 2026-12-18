package com.nextv.core.crypto

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

private val VaultJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val VaultAssociatedData: ByteArray = "com.nextv.vault.secrets.v1".encodeToByteArray()

object VaultSecretsJsonSerializer : Serializer<VaultSecrets> {
    override val defaultValue: VaultSecrets = VaultSecrets()

    override suspend fun readFrom(input: InputStream): VaultSecrets {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        return try {
            VaultJson.decodeFromString(VaultSecrets.serializer(), bytes.decodeToString())
        } catch (ex: SerializationException) {
            throw CorruptionException("Unable to decode VaultSecrets payload", ex)
        } catch (ex: IllegalArgumentException) {
            throw CorruptionException("Invalid VaultSecrets payload", ex)
        }
    }

    override suspend fun writeTo(t: VaultSecrets, output: OutputStream) {
        val encoded = VaultJson.encodeToString(VaultSecrets.serializer(), t)
        output.write(encoded.encodeToByteArray())
    }
}

object PlaybackPrefsSerializer : Serializer<PlaybackPrefs> {
    override val defaultValue: PlaybackPrefs = PlaybackPrefs()

    override suspend fun readFrom(input: InputStream): PlaybackPrefs {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        return try {
            VaultJson.decodeFromString(PlaybackPrefs.serializer(), bytes.decodeToString())
        } catch (ex: SerializationException) {
            throw CorruptionException("Unable to decode PlaybackPrefs payload", ex)
        } catch (ex: IllegalArgumentException) {
            throw CorruptionException("Invalid PlaybackPrefs payload", ex)
        }
    }

    override suspend fun writeTo(t: PlaybackPrefs, output: OutputStream) {
        val encoded = VaultJson.encodeToString(PlaybackPrefs.serializer(), t)
        output.write(encoded.encodeToByteArray())
    }
}

fun createEncryptedVaultSerializer(aead: Aead): Serializer<VaultSecrets> =
    AeadSerializer(
        aead = aead,
        wrappedSerializer = VaultSecretsJsonSerializer,
        associatedData = VaultAssociatedData,
    )

/**
 * Defers Tink/Android Keystore AEAD creation off the main thread until the first DataStore read/write.
 */
fun createLazyEncryptedVaultSerializer(
    aeadProvider: () -> Aead,
): Serializer<VaultSecrets> = object : Serializer<VaultSecrets> {
    private val initMutex = Mutex()

    @Volatile
    private var delegate: Serializer<VaultSecrets>? = null

    override val defaultValue: VaultSecrets = VaultSecrets()

    override suspend fun readFrom(input: InputStream): VaultSecrets =
        resolveDelegate().readFrom(input)

    override suspend fun writeTo(t: VaultSecrets, output: OutputStream) {
        resolveDelegate().writeTo(t, output)
    }

    private suspend fun resolveDelegate(): Serializer<VaultSecrets> {
        delegate?.let { return it }
        return initMutex.withLock {
            delegate ?: withContext(Dispatchers.IO) {
                createEncryptedVaultSerializer(aeadProvider())
            }.also { resolved ->
                delegate = resolved
            }
        }
    }
}
