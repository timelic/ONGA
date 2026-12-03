package com.bugenzhao.mnga.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.bugenzhao.mnga.protos.datamodel.DataModel.AuthInfo
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Compatible with the original native login prototype's v1 encrypted session. */
class SessionStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "nga-session.v1"))

    fun restore(): AuthInfo {
        if (!file.baseFile.exists()) return AuthInfo.getDefaultInstance()
        val stored = file.readFully()
        if (stored.size <= IV_LENGTH + 16) throw IOException("Invalid encrypted session")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, stored.copyOfRange(0, IV_LENGTH)))
        return AuthInfo.parseFrom(cipher.doFinal(stored.copyOfRange(IV_LENGTH, stored.size)))
    }

    fun save(session: AuthInfo) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        val iv = cipher.iv
        if (iv.size != IV_LENGTH) throw GeneralSecurityException("Invalid session IV")
        val ciphertext = cipher.doFinal(session.toByteArray())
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
