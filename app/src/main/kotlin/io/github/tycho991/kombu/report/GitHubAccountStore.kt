package io.github.tycho991.kombu.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tycho991.kombu.data.account.SecretKeySource
import io.github.tycho991.kombu.githubclient.GitHubToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** Name of the DataStore file that holds the GitHub sign-in; it is excluded from backups (design D3). */
const val GITHUB_ACCOUNT_DATASTORE_NAME = "github_account"

/** The Keystore alias of the key that encrypts the GitHub tokens, apart from the Nextcloud credentials' key. */
const val GITHUB_KEY_ALIAS = "kombu_github"

/**
 * A GitHub sign-in for reports.
 *
 * @property token the tokens and their expiry times.
 * @property login the GitHub login, read once after signing in; `null` until it is known.
 */
data class GitHubAccount(val token: GitHubToken, val login: String? = null)

/**
 * Stores the GitHub sign-in for reports (spec bug-reporting, "The GitHub sign-in stays", design D3 of
 * in-app-bug-reporter). Both tokens are encrypted with AES-GCM under a key from [keySource]; the expiry times and the
 * login are stored as they are. Data that cannot be read or decrypted is deleted and reported as signed out. Signing
 * out of Nextcloud does not touch this store.
 */
class GitHubAccountStore(private val dataStore: DataStore<Preferences>, private val keySource: SecretKeySource) {
    /** The stored sign-in, or `null` when signed out. */
    val account: Flow<GitHubAccount?> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { preferences -> decode(preferences) }
            .distinctUntilChanged()

    /** The stored sign-in now, or `null`. */
    suspend fun current(): GitHubAccount? = account.first()

    /** Replaces the stored sign-in with [account]. */
    suspend fun save(account: GitHubAccount) {
        val access = encrypt(account.token.accessToken)
        val refresh = account.token.refreshToken?.let(::encrypt)
        dataStore.edit { preferences ->
            preferences.clear()
            preferences[ACCESS_IV] = access.first
            preferences[ACCESS_CIPHERTEXT] = access.second
            account.token.expiresAt?.let { preferences[ACCESS_EXPIRES] = it }
            refresh?.let {
                preferences[REFRESH_IV] = it.first
                preferences[REFRESH_CIPHERTEXT] = it.second
            }
            account.token.refreshExpiresAt?.let { preferences[REFRESH_EXPIRES] = it }
            account.login?.let { preferences[LOGIN] = it }
        }
    }

    /** Deletes the stored sign-in: signing out of GitHub. */
    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun decode(preferences: Preferences): GitHubAccount? {
        if (preferences.asMap().isEmpty()) return null
        val account = decodeOrNull(preferences)
        if (account == null) clear()
        return account
    }

    private fun decodeOrNull(preferences: Preferences): GitHubAccount? {
        val access = decrypt(preferences[ACCESS_IV], preferences[ACCESS_CIPHERTEXT]) ?: return null
        val storedRefresh = preferences[REFRESH_CIPHERTEXT] != null
        val refresh = decrypt(preferences[REFRESH_IV], preferences[REFRESH_CIPHERTEXT])
        return if (storedRefresh && refresh == null) {
            null
        } else {
            GitHubAccount(
                GitHubToken(access, preferences[ACCESS_EXPIRES], refresh, preferences[REFRESH_EXPIRES]),
                preferences[LOGIN],
            )
        }
    }

    /** [plain] encrypted: the IV and the ciphertext, each in Base64. */
    private fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, keySource.getOrCreateKey()) }
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return encoder.encodeToString(cipher.iv) to encoder.encodeToString(ciphertext)
    }

    private fun decrypt(iv: String?, ciphertext: String?): String? = try {
        if (iv == null || ciphertext == null) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keySource.getOrCreateKey(), GCMParameterSpec(TAG_BITS, decoder.decode(iv)))
            String(cipher.doFinal(decoder.decode(ciphertext)), Charsets.UTF_8)
        }
    } catch (ignored: GeneralSecurityException) {
        // Wrong or lost key, or tampered data: treated as signed out.
        null
    } catch (ignored: IllegalArgumentException) {
        // Stored values that are not valid Base64; handled like a decryption failure.
        null
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        val ACCESS_IV = stringPreferencesKey("access_token_iv")
        val ACCESS_CIPHERTEXT = stringPreferencesKey("access_token_ciphertext")
        val ACCESS_EXPIRES = longPreferencesKey("access_token_expires_at")
        val REFRESH_IV = stringPreferencesKey("refresh_token_iv")
        val REFRESH_CIPHERTEXT = stringPreferencesKey("refresh_token_ciphertext")
        val REFRESH_EXPIRES = longPreferencesKey("refresh_token_expires_at")
        val LOGIN = stringPreferencesKey("login")
        val encoder: Base64.Encoder = Base64.getEncoder()
        val decoder: Base64.Decoder = Base64.getDecoder()
    }
}
