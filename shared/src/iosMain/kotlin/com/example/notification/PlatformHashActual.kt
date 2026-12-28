package com.example.notification

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toUInt
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256

@OptIn(ExperimentalForeignApi::class)
actual fun sha256HexPrefix(rawKey: String): String {
    val bytes = rawKey.encodeToByteArray()
    val digest = ByteArray(32)
    bytes.usePinned { input ->
        digest.usePinned { output ->
            CC_SHA256(
                input.addressOf(0),
                bytes.size.toUInt(),
                output.addressOf(0).reinterpret()
            )
        }
    }
    return digest.take(16).joinToString("") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }
}
