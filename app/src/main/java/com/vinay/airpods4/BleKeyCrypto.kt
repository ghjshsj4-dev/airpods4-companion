package com.vinay.airpods4

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class DecryptedBattery(val level: Int, val isCharging: Boolean)

object BleKeyCrypto {

    fun parseHexKey(raw: String?): ByteArray? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.replace(Regex("[^0-9A-Fa-f]"), "")
        if (clean.length != 32) return null
        return ByteArray(16) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    fun decryptPrivatePayload(data: ByteArray, encKey: ByteArray): ByteArray? {
        if (data.size < 16 || encKey.size != 16) return null
        return try {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(encKey, "AES"))
            cipher.doFinal(data.copyOfRange(data.size - 16, data.size))
        } catch (_: Exception) {
            null
        }
    }

    fun readBattery(decrypted: ByteArray, pos: Int): DecryptedBattery? {
        if (pos !in decrypted.indices) return null
        val raw = decrypted[pos].toInt() and 0xFF
        val level = raw and 0x7F
        if (level > 100) return null
        val charging = (raw and 0x80) != 0
        return DecryptedBattery(level, charging)
    }

    fun matchesIrk(address: String?, irk: ByteArray): Boolean {
        if (address.isNullOrBlank() || irk.size != 16) return false
        val octets = parseMac(address) ?: return false
        return try {
            if (matchesHash(octets, irk)) return true
            val rev = octets.reversedArray()
            ((rev[0].toInt() and 0xC0) == 0x40) && matchesHash(rev, irk)
        } catch (_: Exception) {
            false
        }
    }

    private fun parseMac(address: String): ByteArray? {
        val parts = address.split(":")
        if (parts.size != 6) return null
        return ByteArray(6) { i ->
            val v = parts[i].toIntOrNull(16) ?: return null
            if (v !in 0..255) return null
            v.toByte()
        }
    }

    private fun matchesHash(octets: ByteArray, irk: ByteArray): Boolean {
        val rpa = octets.reversedArray()
        val prand = rpa.copyOfRange(3, 6)
        val hash = rpa.copyOfRange(0, 3)
        val rPadded = ByteArray(16).apply { prand.copyInto(this, 0, 0, 3) }
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(irk.reversedArray(), "AES"))
        val ah = cipher.doFinal(rPadded.reversedArray()).reversedArray().copyOfRange(0, 3)
        return hash.contentEquals(ah)
    }
}
