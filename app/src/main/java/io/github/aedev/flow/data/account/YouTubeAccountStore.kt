package io.github.aedev.flow.data.account

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.profile.ProfileFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** The signed-in Google account: the YouTube session cookie and what the account menu said about it. */
data class YouTubeAccount(
    val cookie: String,
    val dataSyncId: String?,
    val name: String?,
    val email: String?,
    val channelHandle: String?,
    val thumbnailUrl: String?,
    val personalize: Boolean = true,
    /** Watch history goes to the account's YouTube history and comes back from it. */
    val syncHistory: Boolean = true,
)

/**
 * Where the YouTube session lives across restarts.
 *
 * The cookie is a full Google session, so it is sealed with an AES-GCM key held in the Android
 * Keystore and never leaves the device: the file is in its own preferences file, which neither
 * backup_rules.xml nor data_extraction_rules.xml includes, and a restored copy could not be opened
 * on another device anyway because the key does not travel. Each profile has its own account.
 */
@Singleton
class YouTubeAccountStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val prefs: SharedPreferences by lazy {
            context.getSharedPreferences(ProfileFiles.sharedPreferencesName(context, PREFS_NAME), Context.MODE_PRIVATE)
        }

        private val _account = MutableStateFlow<YouTubeAccount?>(null)
        val account: StateFlow<YouTubeAccount?> = _account.asStateFlow()

        /** Reads the stored account, or null when there is none or it can no longer be decrypted. */
        fun load(): YouTubeAccount? {
            val cookie = prefs.getString(KEY_COOKIE, null)?.let(::open)
            if (cookie.isNullOrBlank()) {
                _account.value = null
                return null
            }
            val account =
                YouTubeAccount(
                    cookie = cookie,
                    dataSyncId = prefs.getString(KEY_DATA_SYNC_ID, null)?.let(::open),
                    name = prefs.getString(KEY_NAME, null),
                    email = prefs.getString(KEY_EMAIL, null)?.let(::open),
                    channelHandle = prefs.getString(KEY_HANDLE, null),
                    thumbnailUrl = prefs.getString(KEY_THUMBNAIL, null),
                    personalize = prefs.getBoolean(KEY_PERSONALIZE, true),
                    syncHistory = prefs.getBoolean(KEY_SYNC_HISTORY, true),
                )
            _account.value = account
            return account
        }

        fun save(account: YouTubeAccount) {
            prefs
                .edit()
                .putString(KEY_COOKIE, seal(account.cookie))
                .putString(KEY_DATA_SYNC_ID, account.dataSyncId?.let(::seal))
                .putString(KEY_NAME, account.name)
                .putString(KEY_EMAIL, account.email?.let(::seal))
                .putString(KEY_HANDLE, account.channelHandle)
                .putString(KEY_THUMBNAIL, account.thumbnailUrl)
                .putBoolean(KEY_PERSONALIZE, account.personalize)
                .putBoolean(KEY_SYNC_HISTORY, account.syncHistory)
                .commit()
            _account.value = account
        }

        fun clear() {
            prefs.edit().clear().commit()
            _account.value = null
        }

        fun historySyncedAt(): Long = prefs.getLong(KEY_HISTORY_SYNCED_AT, 0L)

        fun markHistorySynced(at: Long) {
            prefs.edit().putLong(KEY_HISTORY_SYNCED_AT, at).apply()
        }

        fun subscriptionsSyncedAt(): Long = prefs.getLong(KEY_SUBS_SYNCED_AT, 0L)

        fun markSubscriptionsSynced(at: Long) {
            prefs.edit().putLong(KEY_SUBS_SYNCED_AT, at).apply()
        }

        private fun key(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec
                    .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }

        private fun seal(plain: String): String {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(sealed, Base64.NO_WRAP)
        }

        private fun open(stored: String): String? =
            runCatching {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, bytes, 0, GCM_IV_BYTES))
                String(cipher.doFinal(bytes, GCM_IV_BYTES, bytes.size - GCM_IV_BYTES), Charsets.UTF_8)
            }.onFailure { Log.w(TAG, "Stored YouTube account could not be decrypted", it) }
                .getOrNull()

        private companion object {
            const val TAG = "YouTubeAccountStore"
            const val PREFS_NAME = "youtube_account"
            const val ANDROID_KEYSTORE = "AndroidKeyStore"
            const val KEY_ALIAS = "flow_youtube_account"
            const val TRANSFORMATION = "AES/GCM/NoPadding"
            const val GCM_IV_BYTES = 12
            const val GCM_TAG_BITS = 128
            const val KEY_COOKIE = "cookie"
            const val KEY_DATA_SYNC_ID = "data_sync_id"
            const val KEY_NAME = "name"
            const val KEY_EMAIL = "email"
            const val KEY_HANDLE = "handle"
            const val KEY_THUMBNAIL = "thumbnail"
            const val KEY_PERSONALIZE = "personalize"
            const val KEY_SUBS_SYNCED_AT = "subscriptions_synced_at"
            const val KEY_SYNC_HISTORY = "sync_history"
            const val KEY_HISTORY_SYNCED_AT = "history_synced_at"
        }
    }
