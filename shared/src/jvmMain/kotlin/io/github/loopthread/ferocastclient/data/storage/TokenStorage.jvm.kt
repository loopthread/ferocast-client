package io.github.loopthread.ferocastclient.data.storage

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.security.spec.KeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual class TokenStorage : TokenStore {
    private val directory = File(System.getProperty("user.home"), ".ferocast")
    private val file = File(directory, "token.enc")
    private val keyFile = File(directory, "token.key")

    actual override fun getToken(): String? {
        if (!file.exists()) return null
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.copyOfRange(0, 4).decodeToString() == MAGIC) {
                decrypt(bytes.copyOfRange(4, bytes.size), secretKey())
            } else {
                decryptLegacy(bytes).also { setToken(it) }
            }
        }.getOrNull()
    }

    actual override fun setToken(token: String?) {
        runCatching {
            if (token.isNullOrBlank()) {
                file.delete()
                return
            }
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            atomicWrite(file, MAGIC.encodeToByteArray() + iv + encrypted)
        }
    }

    private fun decrypt(bytes: ByteArray, key: SecretKey): String {
        require(bytes.size > 12) { "Invalid encrypted token" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }

    private fun decryptLegacy(bytes: ByteArray): String {
        require(bytes.size >= 28) { "Invalid legacy token" }
        val key = deriveLegacyKey(bytes.copyOfRange(0, 16))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(16, 28)))
        return cipher.doFinal(bytes.copyOfRange(28, bytes.size)).toString(Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        if (!keyFile.exists()) {
            val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
            atomicWrite(keyFile, key)
            runCatching {
                Files.setPosixFilePermissions(keyFile.toPath(), PosixFilePermissions.fromString("rw-------"))
            }
        }
        return SecretKeySpec(keyFile.readBytes(), "AES")
    }

    private fun deriveLegacyKey(salt: ByteArray): SecretKey {
        val passphrase = "ferocast-client:" + System.getProperty("user.name", "ferocast")
        val spec: KeySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, 65_536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        directory.mkdirs()
        val temporary = File(directory, "${target.name}.tmp")
        temporary.writeBytes(bytes)
        runCatching {
            Files.setPosixFilePermissions(temporary.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val MAGIC = "FCK2"
    }
}
