package com.smartgauge.link

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** Same packets as index.html (packPos / packInstr / packClear) and the firmware's handlePacket(). */
object Protocol {
    val ICON_TXT = arrayOf("Straight", "Turn left", "Turn right", "Bear left", "Bear right", "U-turn", "Arrive", "Roundabout")

    private fun buf(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)

    fun pos(lat: Double, lon: Double, kmh: Float?, hdg: Float?, acc: Float?): ByteArray {
        val b = buf(14)
        b.put(0x01)
        b.putInt(Math.round(lat * 1e6).toInt())
        b.putInt(Math.round(lon * 1e6).toInt())
        val sp = if (kmh == null || kmh.isNaN()) 0xFFFF else min(0xFFFE, Math.round(kmh * 10))
        val hd = if (hdg == null || hdg.isNaN()) 0xFFFF else Math.round((((hdg % 360f) + 360f) % 360f) * 10) % 3600
        b.putShort(sp.toShort())
        b.putShort(hd.toShort())
        b.put((if (acc == null || acc.isNaN()) 255 else min(254, Math.round(acc))).toByte())
        return b.array()
    }

    fun ascii(s: String, max: Int): String {
        val o = StringBuilder()
        for (ch in s) if (ch.code in 32..126) o.append(ch)
        return o.toString().trim().take(max)
    }

    fun instr(icon: Int, lat: Double, lon: Double, text: String): ByteArray {
        val t = ascii(text, 27)
        val b = buf(11 + t.length)
        b.put(0x04)
        b.put(icon.toByte())
        b.putInt(Math.round(lat * 1e6).toInt())
        b.putInt(Math.round(lon * 1e6).toInt())
        b.put(t.length.toByte())
        for (c in t) b.put(c.code.toByte())
        return b.array()
    }

    fun clear() = byteArrayOf(0x05)


    data class Telemetry(
        val rpm: Int?, val ecuSpeed: Float?, val gpsSpeed: Float?,
        val ect: Float?, val iat: Float?, val volts: Float?, val tps: Float?,
        val afr: Float?, val ecuOnline: Boolean, val demo: Boolean, val gpsOnline: Boolean
    )

    /** Decode CYD32 notification 0x10 (18 bytes, little-endian). */
    fun telemetry(data: ByteArray): Telemetry? {
        if (data.size < 18 || data[0] != 0x10.toByte()) return null
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        b.get()
        fun u16(): Int = b.short.toInt() and 0xFFFF
        fun scaled(scale: Float): Float? { val v = u16(); return if (v == 0xFFFF) null else v / scale }
        val rpmRaw = u16()
        val rpm = if (rpmRaw == 0xFFFF) null else rpmRaw
        val ecuSpeed = scaled(10f)
        val gpsSpeed = scaled(10f)
        fun signedScaled(scale: Float): Float? { val v = b.short.toInt(); return if (v == Short.MIN_VALUE.toInt()) null else v / scale }
        val ect = signedScaled(10f)
        val iat = signedScaled(10f)
        val volts = scaled(100f)
        val tps = scaled(10f)
        val afr = scaled(10f)
        val flags = b.get().toInt() and 0xFF
        return Telemetry(rpm, ecuSpeed, gpsSpeed, ect, iat, volts, tps, afr,
            flags and 1 != 0, flags and 2 != 0, flags and 4 != 0)
    }

    // phone screen mirror (JPEG split in chunks)
    fun imgStart(size: Int): ByteArray { val b = buf(5); b.put(0x06); b.putInt(size); return b.array() }
    fun imgChunk(offset: Int, src: ByteArray, from: Int, len: Int): ByteArray {
        val b = buf(3 + len); b.put(0x07); b.putShort(offset.toShort()); b.put(src, from, len); return b.array()
    }
    fun imgEnd() = byteArrayOf(0x08)
}
