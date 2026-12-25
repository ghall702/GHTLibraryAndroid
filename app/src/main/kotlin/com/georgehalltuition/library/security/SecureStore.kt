package com.georgehalltuition.library.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.georgehalltuition.library.core.TokenSet
import com.georgehalltuition.library.core.TokenStore
import com.georgehalltuition.library.core.LibraryJson
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.first

/** Encrypts small secrets. [label] is authenticated, so values can't be swapped around. */
interface Sealer {
    fun seal(plain: ByteArray, label: String): ByteArray
    fun open(sealed: ByteArray, label: String): ByteArray
}

/** AES-256-GCM with a non-exportable Android Keystore key (hardware-backed where available). */
class KeystoreSealer : Sealer {
    private fun key(): SecretKey = synchronized(this) {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                        ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build(),
                )
            }.generateKey()
    }

    override fun seal(plain: ByteArray, label: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(label.toByteArray())
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray, label: String): ByteArray {
        if (sealed.size <= IV) throw GeneralSecurityException("Too short")
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV))
        cipher.updateAAD(label.toByteArray())
        return cipher.doFinal(sealed, IV, sealed.size - IV)
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "ghl_master"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

private val Context.secureData: DataStore<Preferences> by preferencesDataStore("ghl")

/** Named secrets, sealed before they reach disk. */
class SecureStore(private val data: DataStore<Preferences>, private val sealer: Sealer) : TokenStore {
    constructor(context: Context, sealer: Sealer) : this(context.applicationContext.secureData, sealer)

    suspend fun get(name: String): ByteArray? {
        val text = data.data.first()[stringPreferencesKey(name)] ?: return null
        return try {
            sealer.open(Base64.decode(text, Base64.NO_WRAP), name)
        } catch (_: GeneralSecurityException) {
            null // The Keystore key is gone or the value was altered: treat it as absent.
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    suspend fun put(name: String, value: ByteArray?) {
        val sealed = value?.let { Base64.encodeToString(sealer.seal(it, name), Base64.NO_WRAP) }
        data.edit { prefs ->
            val key = stringPreferencesKey(name)
            if (sealed == null) prefs.remove(key) else prefs[key] = sealed
        }
    }

    suspend fun getText(name: String): String? = get(name)?.decodeToString()
    suspend fun putText(name: String, value: String?) = put(name, value?.encodeToByteArray())

    suspend fun clear() {
        data.edit { it.clear() }
    }

    override suspend fun load(): TokenSet? = getText(TOKENS)?.let {
        runCatching { LibraryJson.decodeFromString(TokenSet.serializer(), it) }.getOrNull()
    }

    override suspend fun save(tokens: TokenSet?) =
        putText(TOKENS, tokens?.let { LibraryJson.encodeToString(TokenSet.serializer(), it) })

    companion object {
        private const val TOKENS = "tokens"
        const val PERSON = "person"
        const val OWNER = "owner"
        const val DATABASE_KEY = "database"
        const val SIGN_IN = "sign_in"
    }
}
