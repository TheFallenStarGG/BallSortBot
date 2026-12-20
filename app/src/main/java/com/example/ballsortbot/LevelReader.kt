package com.example.ballsortbot

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object LevelReader {
    class Result(val level: Int?, val raw: String)

    private class Piece(val text: String, val cx: Float, val cy: Float, val h: Float)

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val withWord = Regex("(?i)(?:level|lvl|lev)\\W{0,3}(\\d{1,5})")
    private val onlyNum = Regex("^\\W*(\\d{1,5})\\W*$")
    private val wordOnly = Regex("(?i)^\\W*(?:level|lvl|lev)\\W*$")

    fun read(bmp: Bitmap): Result {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return Result(null, "")
        val seen = StringBuilder()
        for (frac in doubleArrayOf(0.30, 0.55)) {
            val ph = (h * frac).toInt().coerceAtLeast(1)
            val crop = Bitmap.createBitmap(bmp, 0, 0, w, ph)
            val img = if (w < 1000) Bitmap.createScaledBitmap(crop, 1000, (ph * 1000 / w).coerceAtLeast(1), true) else crop
            val iw = img.width
            val pieces: List<Piece>? = try {
                recognize(img)
            } finally {
                if (img !== crop) img.recycle()
                crop.recycle()
            }
            if (pieces == null) continue
            if (seen.isNotEmpty()) seen.append(" || ")
            seen.append(pieces.joinToString(" | ") { it.text.replace('\n', ' ') })
            val v = parse(pieces, iw)
            if (v != null) return Result(v, seen.toString())
        }
        return Result(null, seen.toString())
    }

    private fun recognize(bm: Bitmap): List<Piece>? {
        val latch = CountDownLatch(1)
        var out: List<Piece>? = null
        val task = recognizer.process(InputImage.fromBitmap(bm, 0))
        task.addOnSuccessListener { t ->
            val list = ArrayList<Piece>()
            for (b in t.textBlocks) {
                for (l in b.lines) {
                    val r = l.boundingBox ?: continue
                    list.add(Piece(l.text, r.exactCenterX(), r.exactCenterY(), r.height().toFloat()))
                }
            }
            out = list
            latch.countDown()
        }
        task.addOnFailureListener { latch.countDown() }
        latch.await(12, TimeUnit.SECONDS)
        return out
    }

    private fun number(text: String): Int? {
        val v = onlyNum.find(text)?.groupValues?.get(1)?.toIntOrNull()
        return if (v != null && v > 0) v else null
    }

    private fun parse(p: List<Piece>, width: Int): Int? {
        for (x in p) {
            val m = withWord.find(x.text) ?: continue
            val v = m.groupValues[1].toIntOrNull()
            if (v != null && v > 0) return v
        }
        val words = p.filter { wordOnly.matches(it.text) }
        val nums = p.filter { onlyNum.matches(it.text) }
        for (wd in words) {
            var best: Piece? = null
            var bestDx = Float.MAX_VALUE
            for (n in nums) {
                if (abs(n.cy - wd.cy) > maxOf(n.h, wd.h)) continue
                val dx = n.cx - wd.cx
                if (dx > 0f && dx < bestDx) {
                    bestDx = dx
                    best = n
                }
            }
            val b = best
            if (b != null) {
                val v = number(b.text)
                if (v != null) return v
            }
        }
        var pick: Piece? = null
        for (n in nums) {
            if (abs(n.cx - width / 2f) > width * 0.22f) continue
            val cur = pick
            if (cur == null || n.h > cur.h) pick = n
        }
        val c = pick ?: return null
        return number(c.text)
    }
}
