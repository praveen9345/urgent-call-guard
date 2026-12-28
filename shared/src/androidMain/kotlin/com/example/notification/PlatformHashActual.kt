package com.example.notification

import java.security.MessageDigest

actual fun sha256HexPrefix(rawKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(rawKey.toByteArray(Charsets.UTF_8))
    return digest.take(16).joinToString("") { byte -> "%02x".format(byte) }
}
