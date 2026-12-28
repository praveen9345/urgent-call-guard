package com.example.notification

/**
 * First 16 bytes of SHA-256(rawKey UTF-8) as 32 lowercase hex chars.
 * Android actual is the exact original MessageDigest code from v1.0.29.
 */
expect fun sha256HexPrefix(rawKey: String): String
