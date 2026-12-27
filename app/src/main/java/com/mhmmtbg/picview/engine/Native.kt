package com.mhmmtbg.picview.engine

import android.graphics.Bitmap
import java.nio.ByteBuffer

object Native {
    init { System.loadLibrary("picview") }
    external fun create(): Long
    external fun destroy(h: Long)
    external fun exec(h: Long, cmd: ByteArray): ByteArray
    external fun stroke(h: Long, pts: FloatArray, n: Int)
    external fun stash(h: Long, bmp: Bitmap): Boolean
    external fun stashMask(h: Long, buf: ByteBuffer, w: Int, hh: Int): Boolean
    external fun view(h: Long, bmp: Bitmap, m: FloatArray, bg: Int, phase: Int, overlay: Int): Boolean
    external fun flat(h: Long, bmp: Bitmap): Boolean
    external fun thumb(h: Long, bmp: Bitmap, id: Int, mode: Int): Boolean
    external fun sprite(h: Long, bmp: Bitmap, which: Int): Boolean
    external fun under(h: Long, bmp: Bitmap, m: FloatArray, bg: Int): Boolean
    external fun size(h: Long): IntArray
}

/** Tek iş parçacığından kullanılan motor sarmalayıcısı. */
class Eng {
    private val h = Native.create()
    fun x(cmd: String): String = String(Native.exec(h, cmd.toByteArray()))
    fun stroke(p: FloatArray, n: Int) = Native.stroke(h, p, n)
    fun stash(b: Bitmap): Boolean {
        val s = if (b.config != Bitmap.Config.ARGB_8888) b.copy(Bitmap.Config.ARGB_8888, false) else b
        return Native.stash(h, s)
    }
    fun stashMask(b: ByteBuffer, w: Int, hh: Int) = Native.stashMask(h, b, w, hh)
    fun view(b: Bitmap, m: FloatArray, bg: Int, phase: Int, ov: Int) = Native.view(h, b, m, bg, phase, ov)
    fun flat(b: Bitmap) = Native.flat(h, b)
    fun thumb(b: Bitmap, id: Int, mode: Int) = Native.thumb(h, b, id, mode)
    fun sprite(b: Bitmap, which: Int) = Native.sprite(h, b, which)
    fun under(b: Bitmap, m: FloatArray, bg: Int) = Native.under(h, b, m, bg)
    fun size(): IntArray = Native.size(h)
    fun close() = Native.destroy(h)
}

/** Komut değerini boşluk ve özel karakterlere karşı kodlar. */
fun enc(s: String): String = buildString {
    for (c in s) if (c <= ' ' || c == '%' || c == '=' || c == ';' || c == '|' || c == '"' || c == '\\') append("%%%02X".format(c.code)) else append(c)
}
