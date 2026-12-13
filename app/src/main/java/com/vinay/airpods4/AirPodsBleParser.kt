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
    val rawHex: String
)

object AirPodsBleParser {
    const val APPLE_COMPANY_ID = 0x004C
    const val MESSAGE_LENGTH = 27

    fun parse(data: ByteArray, rssi: Int): AirPodsState? {
        if (data.size < MESSAGE_LENGTH) return null
        if (data[0] != 0x07.toByte() || data[1] != 25.toByte()) return null
        if (data[2] != 0x01.toByte()) return null

        val modelHex = "%02X%02X".format(data[3], data[4])
        val modelName = when (modelHex) {
            "1920" -> "AirPods 4"
            "1B20" -> "AirPods 4 (ANC)"
            "1320" -> "AirPods 3"
            "1420", "2420" -> "AirPods Pro 2"
            "0E20" -> "AirPods Pro"
            "0F20" -> "AirPods 2"
            "0220" -> "AirPods 1"
            else -> "AirPods ($modelHex)"
        }

        val statusByte = data[5].toInt() and 0xFF
        val batteryByte = data[6].toInt() and 0xFF
        val chargeCaseByte = data[7].toInt() and 0xFF

        val isFlipped = (statusByte and 0x20) != 0

        val primaryBatRaw = (batteryByte shr 4) and 0x0F
        val secondaryBatRaw = batteryByte and 0x0F
        val caseBatRaw = chargeCaseByte and 0x0F

        val chargeFlags = (chargeCaseByte shr 4) and 0x0F
        val primaryCharging = (chargeFlags and 0x01) != 0
        val secondaryCharging = (chargeFlags and 0x02) != 0
        val caseCharging = (chargeFlags and 0x04) != 0

        val primaryInEar = (statusByte and 0x02) != 0
        val secondaryInEar = (statusByte and 0x08) != 0

        val leftRaw = if (isFlipped) secondaryBatRaw else primaryBatRaw
        val rightRaw = if (isFlipped) primaryBatRaw else secondaryBatRaw

        val leftChg = if (isFlipped) secondaryCharging else primaryCharging
        val rightChg = if (isFlipped) primaryCharging else secondaryCharging

        val leftEar = if (isFlipped) secondaryInEar else primaryInEar
        val rightEar = if (isFlipped) primaryInEar else secondaryInEar

        return AirPodsState(
            modelName = modelName,
            modelHex = modelHex,
            leftBattery = decodeBattery(leftRaw),
            rightBattery = decodeBattery(rightRaw),
            caseBattery = decodeBattery(caseBatRaw),
            leftCharging = leftChg,
            rightCharging = rightChg,
            caseCharging = caseCharging,
            leftInEar = leftEar,
            rightInEar = rightEar,
            leftIsMic = !isFlipped,
            rssi = rssi,
            rawHex = data.joinToString(" ") { "%02X".format(it) }
        )
    }

    private fun decodeBattery(raw: Int): Int = when {
        raw == 15 -> -1
        raw >= 10 -> 100
        else -> raw * 10
    }
}
