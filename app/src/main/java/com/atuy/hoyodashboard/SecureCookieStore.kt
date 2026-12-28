package com.atuy.hoyodashboard

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.atuy.hoyodashboard.api.Game
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureCookieStore {
    private const val ALIAS = "com.atuy.hoyodashboard.cookie"
    private val lock = Any()
    @Volatile
    private var memoryLoaded = false
    @Volatile
    private var memoryCookie: String? = null
    private val authkeyMemory = mutableMapOf<String, String?>()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("credentials", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }.getOrNull()

    fun isLinked(context: Context): Boolean {
        if (memoryLoaded) return memoryCookie != null
        return prefs(context).contains("cookie")
    }

    fun save(context: Context, cookies: String) {
        synchronized(lock) {
            prefs(context).edit().putString("cookie", encrypt(cookies)).apply()
            memoryCookie = cookies
            memoryLoaded = true
        }
    }

    fun read(context: Context): String? {
        if (memoryLoaded) return memoryCookie
        return synchronized(lock) {
            if (memoryLoaded) return@synchronized memoryCookie
            val value = prefs(context).getString("cookie", null)
            val decrypted = value?.let { decrypt(it) }
            memoryCookie = decrypted
            memoryLoaded = true
            decrypted
        }
    }

    fun saveGachaAuthkey(context: Context, game: Game, uid: String, authkey: String) {
        val keyName = "authkey_${game.name}_$uid"
        synchronized(lock) {
            prefs(context).edit().putString(keyName, encrypt(authkey)).apply()
            authkeyMemory[keyName] = authkey
        }
    }

    fun readGachaAuthkey(context: Context, game: Game, uid: String): String? {
        val keyName = "authkey_${game.name}_$uid"
        synchronized(lock) {
            if (authkeyMemory.containsKey(keyName)) return authkeyMemory[keyName]
            val encoded = prefs(context).getString(keyName, null)
            val decrypted = encoded?.let { decrypt(it) }
            authkeyMemory[keyName] = decrypted
            return decrypted
        }
    }

    fun clearGachaAuthkey(context: Context, game: Game, uid: String) {
        val keyName = "authkey_${game.name}_$uid"
        synchronized(lock) {
            authkeyMemory.remove(keyName)
            prefs(context).edit().remove(keyName).apply()
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            memoryCookie = null
            memoryLoaded = true
            authkeyMemory.clear()
            prefs(context).edit().clear().apply()
            runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
        }
    }
}
