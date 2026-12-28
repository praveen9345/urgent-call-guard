package com.example.domain

interface TimeProvider {
    fun nowMillis(): Long
}

class SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = currentTimeMillis()
}

/** Platform clock; Android actual is System.currentTimeMillis() (exact original). */
expect fun currentTimeMillis(): Long
