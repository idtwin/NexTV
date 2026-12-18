package com.nextv.core.crypto

import android.app.Application
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VaultEncryptionTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun aeadSerializer_encryptsAtRestAndRoundTripsSecrets() = runTest {
        AeadConfig.register()
        val aead = KeysetHandle
            .generateNew(PredefinedAeadParameters.AES256_GCM)
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)

        val vaultFile = File(tempDir.root, "nextv_vault.enc")
        val dataStore = DataStoreFactory.create(
            serializer = createEncryptedVaultSerializer(aead),
            corruptionHandler = ReplaceFileCorruptionHandler { VaultSecrets() },
            scope = backgroundScope,
            produceFile = { vaultFile },
        )

        val expected = VaultSecrets(
            serverUrl = "https://portal.example.invalid:8080",
            username = "mock_user",
            password = "super_secret_xtream_password_99",
            m3uUrl = "https://portal.example.invalid/get.php?pass=secret_m3u_key",
            xmltvUrl = "https://portal.example.invalid/xmltv.php",
            activeIptvMode = IptvMode.XTREAM,
            realDebridToken = "RD_TOKEN_PLAINTEXT_1234567890",
            tmdbApiKey = "TMDB_KEY_PLAINTEXT_ABCDEF",
            addonManifestUrls = listOf("https://addon.example.invalid/manifest.json"),
        )

        dataStore.updateData { expected }
        val decrypted = dataStore.data.first()
        assertEquals(expected, decrypted)

        val rawBytes = vaultFile.readBytes()
        val rawLatin1 = rawBytes.toString(Charsets.ISO_8859_1)
        val rawUtf8 = rawBytes.toString(Charsets.UTF_8)
        listOf(
            expected.password,
            expected.realDebridToken,
            expected.tmdbApiKey,
            expected.m3uUrl,
        ).forEach { sensitive ->
            assertFalse("Plaintext leaked into ISO-8859-1 bytes", rawLatin1.contains(sensitive))
            assertFalse("Plaintext leaked into UTF-8 bytes", rawUtf8.contains(sensitive))
        }
    }

    @Test
    fun secretMasker_masksTokensSanitizesUrlsAndNormalizesStremioLinks() {
        assertEquals("Not configured", SecretMasker.maskSecret(""))
        assertEquals("••••", SecretMasker.maskSecret("abcd"))
        assertEquals("••••7890", SecretMasker.maskSecret("RD_TOKEN_7890"))
        assertEquals(
            "https://portal.example.invalid:8443",
            SecretMasker.maskUrlForDisplay("https://user:pass@portal.example.invalid:8443/get.php?token=secret#frag"),
        )
        assertEquals(
            "https://addon.example.invalid/manifest.json",
            SecretMasker.normalizeAddonUrl("stremio://addon.example.invalid/manifest.json"),
        )
    }

    @Test
    fun addonUrlParser_preservesCommasPipesUnwrapsWebShareAndParsesJson() {
        val commaPipeUrl = "stremio://addon.example.invalid/qualityfilter=480p,scr|sort=quality/manifest.json"
        assertEquals(
            "https://addon.example.invalid/qualityfilter=480p,scr|sort=quality/manifest.json",
            SecretMasker.normalizeAddonUrl(commaPipeUrl),
        )
        assertEquals(
            "https://addon.example.invalid",
            SecretMasker.maskUrlForDisplay("https://addon.example.invalid/qualityfilter=480p,scr|sort=quality/manifest.json"),
        )
        assertEquals(
            "https://addon.example.invalid/cfg/manifest.json",
            SecretMasker.normalizeAddonUrl("https://addon.example.invalid/cfg"),
        )
        assertEquals(
            "https://sub.example.invalid/cfg/manifest.json",
            SecretMasker.normalizeAddonUrl(
                "https://web.stremio.com/#/addons?addon=https%3A%2F%2Fsub.example.invalid%2Fcfg",
            ),
        )
        assertEquals("", SecretMasker.normalizeAddonUrl("ftp://bad.example.invalid/manifest.json"))
        assertEquals("", SecretMasker.normalizeAddonUrl("not a url"))

        val multiBlock = """
            # comment line
            $commaPipeUrl
            https://web.stremio.com/#/addons?addon=https%3A%2F%2Fsub.example.invalid%2Fcfg%2Fmanifest.json
            invalid-entry
        """.trimIndent()
        assertEquals(
            listOf(
                "https://addon.example.invalid/qualityfilter=480p,scr|sort=quality/manifest.json",
                "https://sub.example.invalid/cfg/manifest.json",
            ),
            SecretMasker.parseAddonUrls(multiBlock),
        )

        val jsonExport = """
            [
              {"transportUrl": "stremio:\/\/one.example.invalid\/cfg,1\/manifest.json"},
              {"transportUrl": "https://two.example.invalid/cfg"}
            ]
        """.trimIndent()
        assertEquals(
            listOf(
                "https://one.example.invalid/cfg,1/manifest.json",
                "https://two.example.invalid/cfg/manifest.json",
            ),
            SecretMasker.parseAddonUrls(jsonExport),
        )
    }

    @Test
    fun lazyEncryptedVaultSerializer_defersAeadInitUntilFirstIoAndEncryptsAtRest() = runTest {
        var initCount = 0
        val vaultFile = File(tempDir.root, "nextv_lazy_vault.enc")
        val dataStore = DataStoreFactory.create(
            serializer = createLazyEncryptedVaultSerializer {
                initCount++
                AeadConfig.register()
                KeysetHandle
                    .generateNew(PredefinedAeadParameters.AES256_GCM)
                    .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            },
            corruptionHandler = ReplaceFileCorruptionHandler { VaultSecrets() },
            scope = backgroundScope,
            produceFile = { vaultFile },
        )

        assertEquals(0, initCount)

        val expected = VaultSecrets(
            realDebridToken = "LAZY_RD_SECRET_TOKEN_9876",
            tmdbApiKey = "LAZY_TMDB_KEY_5432",
        )
        dataStore.updateData { expected }
        assertEquals(expected, dataStore.data.first())
        assertEquals(1, initCount)

        val rawUtf8 = vaultFile.readBytes().toString(Charsets.UTF_8)
        assertFalse(rawUtf8.contains(expected.realDebridToken))
        assertFalse(rawUtf8.contains(expected.tmdbApiKey))
    }
}
