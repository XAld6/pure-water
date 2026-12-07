package com.water.pure.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 凭证与账号命名空间。
 *
 * - 凭证用 Android Keystore 的 AES-GCM 密钥加密后存 SharedPreferences；
 * - 账号命名空间（scope）用于隔离不同手机号的数据（订单/别名/扫码设备）。
 *
 * 【scope 为什么加盐】
 * 早期版本直接用 `sha256(手机号)`，任何拿到本机数据的人都能用手机号枚举出 scope，
 * 并且换机/重装后 scope 完全一致（等于一个稳定的伪 ID）。现在混入每台设备随机生成的盐：
 *  - 同一台设备同一手机号 → scope 稳定（历史不会丢）；
 *  - 不同设备 → scope 不同（无法跨设备关联）。
 * 为了不丢老用户的历史，若检测到已存的 scope 正好等于无盐哈希，则继续沿用。
 */
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var tokenLoaded: Boolean = false

    fun readToken(): String? {
        if (tokenLoaded) return cachedToken
        return synchronized(this) {
            if (tokenLoaded) return cachedToken
            val resolved = try {
                val encrypted = prefs.getString(KEY_TOKEN, null)
                val iv = prefs.getString(KEY_IV, null)
                if (encrypted != null && iv != null) {
                    decrypt(
                        android.util.Base64.decode(encrypted, android.util.Base64.DEFAULT),
                        android.util.Base64.decode(iv, android.util.Base64.DEFAULT),
                    ).takeIf { it.isNotBlank() }
                } else {
                    prefs.getString(KEY_TOKEN_PLAIN, null)?.takeIf { it.isNotBlank() }?.also {
                        try {
                            saveToken(it, scope)
                        } catch (e: Exception) {
                            prefs.edit().remove(KEY_TOKEN_PLAIN).commit()
                            throw e
                        }
                    }
                }
            } catch (e: Exception) {
                null
            }
            cachedToken = resolved
            tokenLoaded = true
            resolved
        }
    }

    /** 当前账号命名空间；未登录时为 "legacy" */
    val scope: String get() = prefs.getString(KEY_SCOPE, null) ?: LEGACY_SCOPE

    /** 计算某个手机号对应的命名空间（登录时使用） */
    @Synchronized
    fun scopeFor(phone: String): String {
        val normalized = phone.trim()
        val unsalted = sha256(normalized)
        // 兼容老版本：已存的 scope 若等于无盐哈希则沿用，保住已有历史
        val stored = prefs.getString(KEY_SCOPE, null)
        if (stored != null && stored == unsalted) return unsalted
        return sha256("${salt()}|${normalized}")
    }

    @Synchronized
    fun saveToken(token: String, scope: String) {
        require(token.isNotBlank()) { "服务未返回有效凭证" }
        try {
            val (encrypted, iv) = encryptWithRecovery(token.toByteArray(Charsets.UTF_8))
            check(
                prefs.edit()
                    .putString(KEY_TOKEN, android.util.Base64.encodeToString(encrypted, android.util.Base64.NO_WRAP))
                    .putString(KEY_IV, android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP))
                    .putString(KEY_SCOPE, scope)
                    .remove(KEY_TOKEN_PLAIN).commit(),
            )
            cachedToken = token
            tokenLoaded = true
        } catch (e: Exception) {
            throw AppError.Business("系统未能安全保存凭证，请解锁手机后重新登录")
        }
    }

    /**
     * 退出登录：只清凭证，**保留 scope 与盐**。
     *
     * 【为什么保留】scope 决定订单/别名存在哪个命名空间；清掉的话重新登录同一账号
     * 会被算成新账号，历史与别名就「消失」了。
     */
    @Synchronized
    fun clear() {
        val editor = prefs.edit().remove(KEY_TOKEN).remove(KEY_IV).remove(KEY_TOKEN_PLAIN)
        check(editor.commit()) { "清除凭证失败，请重试" }
        cachedToken = null
        tokenLoaded = true
    }

    fun hasToken(): Boolean = readToken() != null

    /** 每台设备一个随机盐，随登录长期保留 */
    private fun salt(): String {
        prefs.getString(KEY_SALT, null)?.let { return it }
        val generated = java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString(KEY_SALT, generated).commit()) { "保存设备隔离标识失败，请重试" }
        return generated
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    /** Keystore 密钥损坏或永久失效时删旧重建一次，避免用户永久无法重新登录 */
    private fun encryptWithRecovery(plain: ByteArray): Pair<ByteArray, ByteArray> = try {
        encryptOnce(plain)
    } catch (e: GeneralSecurityException) {
        deleteKeyEntry()
        encryptOnce(plain)
    }

    private fun encryptOnce(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = createCipher(Cipher.ENCRYPT_MODE)
        return cipher.doFinal(plain) to cipher.iv
    }

    private fun deleteKeyEntry() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        keyGen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return keyGen.generateKey()
    }

    private fun createCipher(mode: Int, iv: ByteArray? = null): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        if (iv == null) {
            cipher.init(mode, getOrCreateKey())
        } else {
            cipher.init(mode, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH, iv))
        }
        return cipher
    }

    private fun decrypt(encrypted: ByteArray, iv: ByteArray): String {
        val cipher = createCipher(Cipher.DECRYPT_MODE, iv)
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    companion object {
        const val FILE_NAME = "secure_credentials"
        const val KEY_TOKEN = "token_v2"
        const val KEY_IV = "iv_v2"
        const val KEY_TOKEN_PLAIN = "token_plain"
        const val KEY_SCOPE = "account_scope"
        const val KEY_SALT = "scope_salt"
        const val KEY_ALIAS = "purewater_token_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH = 128
        const val LEGACY_SCOPE = "legacy"
    }
}
