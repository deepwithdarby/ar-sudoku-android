package com.arsudoku.app.ar

class GrayImage(
    val bytes: ByteArray,
    val width: Int,
    val height: Int
) {
    fun get(x: Int, y: Int): Int = bytes[y * width + x].toInt() and 0xFF

    fun set(x: Int, y: Int, value: Int) {
        bytes[y * width + x] = value.coerceIn(0, 255).toByte()
    }

    fun clone(): GrayImage = GrayImage(bytes.copyOf(), width, height)

    fun subImage(minX: Int, minY: Int, maxX: Int, maxY: Int): GrayImage {
        val w = (maxX - minX).coerceAtLeast(1)
        val h = (maxY - minY).coerceAtLeast(1)
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val srcOffset = (minY + y) * width + minX
            val dstOffset = y * w
            System.arraycopy(bytes, srcOffset, out, dstOffset, w)
        }
        return GrayImage(out, w, h)
    }

    companion object {
        fun withSize(width: Int, height: Int): GrayImage =
            GrayImage(ByteArray(width * height), width, height)
    }
}
