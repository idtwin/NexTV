package com.nextv.core.pairing

import java.security.SecureRandom

object PairingPinGenerator {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PIN_LENGTH = 6
    private val random = SecureRandom()

    fun generatePin(): String =
        buildString(PIN_LENGTH) {
            repeat(PIN_LENGTH) {
                append(ALPHABET[random.nextInt(ALPHABET.length)])
            }
        }
}
