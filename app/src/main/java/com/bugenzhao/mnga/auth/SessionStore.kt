package com.bugenzhao.mnga.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Compatible with the original native login prototype's v1 encrypted session. */
internal class SessionStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "nga-session.v1"))

    fun restore(): NgaSession {
        if (!file.baseFile.exists()) return NgaSession()
        val stored = file.readFully()
        if (stored.size <= IV_LENGTH + 16) throw IOException("Invalid encrypted session")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, stored.copyOfRange(0, IV_LENGTH)))
        val plaintext = cipher.doFinal(stored.copyOfRange(IV_LENGTH, stored.size))
        if (plaintext.firstOrNull() == '{'.code.toByte()) {
            val json = JSONObject(plaintext.toString(Charsets.UTF_8))
            return NgaSession(json.getString("uid"), json.getString("token"))
        }
        return readOldSession(plaintext)
    }

    fun save(session: NgaSession) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        val iv = cipher.iv
        if (iv.size != IV_LENGTH) throw GeneralSecurityException("Invalid session IV")
        val plaintext = JSONObject().put("uid", session.uid).put("token", session.token)
            .toString().toByteArray(Charsets.UTF_8)
        val ciphertext = cipher.doFinal(plaintext)
        val output = file.startWrite()
        try {
            output.write(iv)
            output.write(ciphertext)
            file.finishWrite(output)
        } catch (failure: IOException) {
            file.failWrite(output)
            throw failure
        }
    }

    fun clear() {
        file.delete()
        if (file.baseFile.exists()) throw IOException("Could not delete encrypted session")
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) throw GeneralSecurityException("Missing session key")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    private companion object {
        const val ALIAS = "nga-session-v1"
        const val IV_LENGTH = 12
    }
}

/** The original encrypted session used two length-prefixed fields in a Protobuf message. */
private fun readOldSession(plaintext: ByteArray): NgaSession {
    val input = ByteArrayInputStream(plaintext)
    var uid = ""
    var token = ""
    while (input.available() > 0) {
        val tag = input.sessionVarint()
        val field = tag ushr 3
        if (field == 0) throw IOException("Invalid encrypted session")
        when (tag and 7) {
            0 -> input.sessionVarint()
            1 -> input.skipSessionBytes(8)
            2 -> {
                val length = input.sessionVarint()
                if (length !in 0..input.available()) throw IOException("Invalid encrypted session")
                when (field) {
                    1 -> uid = ByteArray(length).also(input::read).toString(Charsets.UTF_8)
                    2 -> token = ByteArray(length).also(input::read).toString(Charsets.UTF_8)
                    else -> input.skipSessionBytes(length)
                }
            }
            5 -> input.skipSessionBytes(4)
            else -> throw IOException("Invalid encrypted session")
        }
    }
    return NgaSession(uid, token)
}

private fun ByteArrayInputStream.sessionVarint(): Int {
    var result = 0
    for (shift in 0..63 step 7) {
        val next = read()
        if (next < 0) break
        if (shift < 32) result = result or ((next and 0x7f) shl shift)
        if (next and 0x80 == 0) return result
    }
    throw IOException("Invalid encrypted session")
}

private fun ByteArrayInputStream.skipSessionBytes(length: Int) {
    if (skip(length.toLong()) != length.toLong()) throw IOException("Invalid encrypted session")
}
