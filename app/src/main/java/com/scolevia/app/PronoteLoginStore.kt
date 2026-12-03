package com.scolevia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class PronoteLogin(
    val role: Role,
    val url: String,
    val username: String,
    val secret: String,
    val browserId: String?,
    val deviceId: String = "",
) {
    val mobile get() = deviceId.isNotBlank()
}

internal class RememberedPronoteLogin(val accountKey: String, val demo: Boolean, val login: PronoteLogin)

internal class PronoteLoginStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "pronote-login-v1"))

    fun read(): RememberedPronoteLogin? = runCatching {
        val saved = JSONObject(file.readFully().decodeToString())
        val key = keyStore().getKey(KeyAlias, null) as? SecretKey ?: return null
        val decoder = Base64.getDecoder()
        val cipher = Cipher.getInstance(Transformation)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decoder.decode(saved.getString("iv"))))
        val plaintext = cipher.doFinal(decoder.decode(saved.getString("data")))
        val data = try {
            JSONObject(plaintext.decodeToString())
        } finally {
            plaintext.fill(0)
        }
        RememberedPronoteLogin(data.getString("account"), data.getBoolean("demo"), PronoteLogin(
            Role.valueOf(data.getString("role")), data.getString("url"), data.getString("username"),
            data.getString("secret"), data.optString("browser").takeIf(String::isNotBlank), data.optString("device"),
        ))
    }.getOrNull()

    fun write(saved: RememberedPronoteLogin) {
        val login = saved.login
        val data = obj("account" to saved.accountKey, "demo" to saved.demo, "role" to login.role.name,
            "url" to login.url, "username" to login.username, "secret" to login.secret, "device" to login.deviceId)
            .put("browser", login.browserId)
        val store = keyStore()
        val key = (store.getKey(KeyAlias, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, Provider)
            .apply {
                init(KeyGenParameterSpec.Builder(KeyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build())
            }.generateKey()
        val cipher = Cipher.getInstance(Transformation)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val plaintext = data.toString().encodeToByteArray()
        val encrypted = try { cipher.doFinal(plaintext) } finally { plaintext.fill(0) }
        val encoder = Base64.getEncoder()
        val output = obj("iv" to encoder.encodeToString(cipher.iv), "data" to encoder.encodeToString(encrypted))
        val stream = file.startWrite()
        try {
            stream.write(output.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    fun clear() {
        file.delete()
        keyStore().deleteEntry(KeyAlias)
    }

    private fun keyStore() = KeyStore.getInstance(Provider).apply { load(null) }

    private companion object {
        const val Provider = "AndroidKeyStore"
        const val KeyAlias = "scolevia.pronote.reconnect.v1"
        const val Transformation = "AES/GCM/NoPadding"
    }
}
