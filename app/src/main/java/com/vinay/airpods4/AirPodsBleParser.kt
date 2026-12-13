package com.vinay.airpods4

data class AirPodsState(
    val modelName: String,
    val modelHex: String,
    val leftBattery: Int,
    val rightBattery: Int,
    val caseBattery: Int,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftInEar: Boolean,
    val rightInEar: Boolean,
    val leftIsMic: Boolean,
    val rssi: Int,
    val rawHex: String,
    val caseLidOpen: Boolean = false,
    val caseLidClosed: Boolean = false,
    val isDecrypted: Boolean = false,
    val isIrkMatched: Boolean = false
) {
    val inEarCount: Int
        get() = (if (leftInEar) 1 else 0) + (if (rightInEar) 1 else 0)
    val bothInEar: Boolean
        get() = leftInEar && rightInEar
}

object AirPodsBleParser {
    const val APPLE_COMPANY_ID = 0x004C
    const val MESSAGE_LENGTH = 27

    private fun Int.isBitSet(bit: Int): Boolean = ((this shr bit) and 1) == 1

    fun parse(data: ByteArray, rssi: Int, encKey: ByteArray? = null, irkMatched: Boolean = false): AirPodsState? {
        if (data.size < MESSAGE_LENGTH) return null
        if (data[0] != 0x07.toByte() || data[1] != 25.toByte()) return null
        if (data[2] != 0x01.toByte()) return null

        val modelHex = "%02X%02X".format(data[3], data[4])
        val modelName = when (modelHex) {
            "1920" -> "AirPods 4"
            "1B20" -> "AirPods 4 (ANC)"
            "1320" -> "AirPods 3"
            "1420", "2420" -> "AirPods Pro 2"
            else -> "AirPods ($modelHex)"
        }

        val status = data[5].toInt() and 0xFF
        val battery = data[6].toInt() and 0xFF
        val chargeCase = data[7].toInt() and 0xFF
        val lidByte = data[8].toInt() and 0xFF

        val areValuesFlipped = !status.isBitSet(5)
        val isThisPodInCase = status.isBitSet(6)
        val isOnePodInCase = status.isBitSet(4)
        val areBothPodsInCase = status.isBitSet(2)

        val lowerBat = battery and 0x0F
        val upperBat = (battery shr 4) and 0x0F
        val leftBatRaw = if (areValuesFlipped) upperBat else lowerBat
        val rightBatRaw = if (areValuesFlipped) lowerBat else upperBat
        val caseBatRaw = chargeCase and 0x0F

        val flags = (chargeCase shr 4) and 0x0F
        val leftCharging = if (areValuesFlipped) flags.isBitSet(1) else flags.isBitSet(0)
        val rightCharging = if (areValuesFlipped) flags.isBitSet(0) else flags.isBitSet(1)
        val caseCharging = flags.isBitSet(2)

        val inEarFlipped = areValuesFlipped xor isThisPodInCase
        val leftInEar = if (inEarFlipped) status.isBitSet(3) else status.isBitSet(1)
        val rightInEar = if (inEarFlipped) status.isBitSet(1) else status.isBitSet(3)
        val leftIsMic = status.isBitSet(5) xor isThisPodInCase

        val hasCaseContext = isThisPodInCase || isOnePodInCase || areBothPodsInCase
        val lidReliable = isThisPodInCase || areBothPodsInCase
        val caseLidOpen = hasCaseContext && lidReliable && !lidByte.isBitSet(3)
        val caseLidClosed = hasCaseContext && lidReliable && lidByte.isBitSet(3)

        val dec = encKey?.let { BleKeyCrypto.decryptPrivatePayload(data, it) }
        val lp = dec?.let { BleKeyCrypto.readBattery(it, if (areValuesFlipped) 2 else 1) }
        val rp = dec?.let { BleKeyCrypto.readBattery(it, if (areValuesFlipped) 1 else 2) }
        val cp = dec?.let { BleKeyCrypto.readBattery(it, 3) }
        val isDec = lp != null || rp != null || cp != null
        return AirPodsState(
            modelName = modelName,
            modelHex = modelHex,
            leftBattery = lp?.level ?: decodeBattery(leftBatRaw),
            rightBattery = rp?.level ?: decodeBattery(rightBatRaw),
            caseBattery = cp?.level ?: decodeBattery(caseBatRaw),
            leftCharging = lp?.isCharging ?: leftCharging,
            rightCharging = rp?.isCharging ?: rightCharging,
            caseCharging = cp?.isCharging ?: caseCharging,
            leftInEar = leftInEar,
            rightInEar = rightInEar,
            leftIsMic = leftIsMic,
            rssi = rssi,
            rawHex = data.joinToString(" ") { "%02X".format(it) },
            caseLidOpen = caseLidOpen,
            caseLidClosed = caseLidClosed,
            isDecrypted = isDec,
            isIrkMatched = irkMatched
        )
    }

    private fun decodeBattery(raw: Int): Int = when {
        raw == 15 -> -1
        raw >= 10 -> 100
        else -> raw * 10
    }
}
