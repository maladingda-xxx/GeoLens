package com.example.geolens.feature.timeline

import java.io.OutputStream

/** Streaming GIF89a writer for opaque full frames, with a palette tuned to the section. */
internal class SectionGif(private val out: OutputStream, private val width: Int, private val height: Int) {
    private fun word(value: Int) { out.write(value); out.write(value ushr 8) }
    private fun bytes(vararg values: Int) { for (value in values) out.write(value) }
    private val palette = IntArray(256)
    private val lookup = IntArray(32768) { -1 }
    private val dictionary = IntArray(8192)
    private val block = ByteArray(255)
    private var used = 0
    private var bits = 0
    private var buffer = 0

    init {
        out.write("GIF89a".toByteArray())
        word(width); word(height)
        bytes(0xf7,0,0)
        val stops = intArrayOf(0x102f27,0x174b57,0x90b6a6,0xffdc99,0xffe6ad,0x91a997,0x588781,
            0x285b5d,0x143f42,0x43c5b6,0x8bdec0,0xffffff,0x102f27,0x311b18,0x633729,0x984d35,
            0xb56642,0xf4bb78,0xa44831,0xd8854d,0xe3a965,0xa45738,0xe6a761,0xffd28b,0xfff1c0)
        for (i in palette.indices) {
            val p = i * stops.lastIndex / 256f
            val a = stops[p.toInt()]
            val b = stops[p.toInt()+1]
            fun channel(shift: Int): Int {
                val x = (a shr shift) and 255
                val y = (b shr shift) and 255
                return (x + (p-p.toInt())*(y-x)).toInt()
            }
            val r = channel(16)
            val g = channel(8)
            val blue = channel(0)
            palette[i] = (r shl 16) or (g shl 8) or blue
            bytes(r,g,blue)
        }
        bytes(0x21,0xff,11)
        out.write("NETSCAPE2.0".toByteArray())
        bytes(3,1,0,0,0)
    }

    private fun color(rgb: Int): Int {
        val r = (rgb ushr 16) and 255
        val g = (rgb ushr 8) and 255
        val b = rgb and 255
        val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
        if (lookup[key] >= 0) return lookup[key]
        var best = Int.MAX_VALUE
        var index = 0
        for (i in palette.indices) {
            val c = palette[i]
            val x = r - (c shr 16)
            val y = g - ((c shr 8) and 255)
            val z = b - (c and 255)
            val distance = x*x + y*y + z*z
            if (distance < best) { best = distance; index = i }
        }
        lookup[key] = index
        return index
    }

    private fun flushBlock() {
        if (used == 0) return
        out.write(used)
        out.write(block, 0, used)
        used = 0
    }

    private fun code(value: Int, size: Int) {
        buffer = buffer or (value shl bits)
        bits += size
        while (bits >= 8) {
            block[used++] = buffer.toByte()
            if (used == block.size) flushBlock()
            buffer = buffer ushr 8
            bits -= 8
        }
    }

    fun frame(pixels: IntArray, delayCentiseconds: Int) {
        require(pixels.size == width * height)
        bytes(0x21,0xf9,4,4)
        word(delayCentiseconds)
        bytes(0,0,0x2c,0,0,0,0)
        word(width); word(height)
        bytes(0,8)
        dictionary.fill(0)
        var next = 258
        var size = 9
        code(256, size)
        var prefix = color(pixels[0])
        for (i in 1 until pixels.size) {
            val symbol = color(pixels[i])
            val key = (prefix shl 8) or symbol
            var slot = (key * -1640531527) ushr 19
            while (dictionary[slot] != 0 && (dictionary[slot] ushr 12) != key) {
                slot = (slot + 1) and 8191
            }
            if (dictionary[slot] != 0) {
                prefix = dictionary[slot] and 4095
            } else {
                code(prefix, size)
                // The decoder learns each new entry one emitted code later.
                if (next == (1 shl size) && size < 12) size++
                if (next < 4096) dictionary[slot] = (key shl 12) or next++
                else {
                    code(256, size)
                    dictionary.fill(0)
                    next = 258
                    size = 9
                }
                prefix = symbol
            }
        }
        code(prefix, size)
        if (next == (1 shl size) && size < 12) size++
        code(257, size)
        if (bits != 0) code(0, 8-bits)
        flushBlock()
        out.write(0)
    }
}
