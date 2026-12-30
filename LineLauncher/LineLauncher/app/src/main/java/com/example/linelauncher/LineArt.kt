package com.example.linelauncher

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Turns a square ARGB (non-premultiplied) raster into single-weight line art.
 * Pure Kotlin with no Android types, so it can be tested on any JVM.
 *
 * Pipeline: strip a baked-in background plate, find edges (Canny), drop specks,
 * trace thin strokes down their centre (not down both sides), then redraw every
 * line with the same round, anti-aliased pen.
 */
object LineArt {
    private const val HIGH_THRESHOLD = 150f
    private const val LOW_THRESHOLD = 60f
    private const val MIN_CHAIN = 12
    private const val THIN_RADIUS = 8
    private const val MIN_STROKE_AREA = 150

    /** Returns one coverage value (0..255) per pixel. */
    fun trace(argb: IntArray, size: Int, strokeRadius: Float): IntArray {
        require(argb.size == size * size)
        val source = stripPlate(argb, size)
        val edges = canny(source, size)
        removeSpecks(edges, size, MIN_CHAIN)
        centreThinStrokes(source, edges, size)
        return stroke(edges, size, strokeRadius)
    }

    private fun alpha(c: Int) = c ushr 24

    private fun distance(a: Int, b: Int): Int = maxOf(
        abs((a shr 16 and 255) - (b shr 16 and 255)),
        abs((a shr 8 and 255) - (b shr 8 and 255)),
        abs((a and 255) - (b and 255)),
    )

    /**
     * Many icons draw their glyph on a filled circle or squircle. Outlining that would put
     * a border around the icon, so flood the plate away from its rim inwards.
     * Returns the input untouched when there is no plate or nothing would be left.
     */
    fun stripPlate(argb: IntArray, size: Int): IntArray {
        var left = size; var top = size; var right = -1; var bottom = -1; var solid = 0
        for (y in 0 until size) for (x in 0 until size) {
            if (alpha(argb[y * size + x]) > 200) {
                solid++
                left = min(left, x); right = max(right, x)
                top = min(top, y); bottom = max(bottom, y)
            }
        }
        if (solid == 0) return argb
        val boxArea = (right - left + 1) * (bottom - top + 1)
        // A circle covers ~0.785 of its box, squircles and squares more.
        if (solid < boxArea * 0.72f || boxArea < size * size * 0.3f) return argb

        // Shrink the opaque mask a few pixels to skip anti-aliasing and thin rims.
        val rim = max(2, size / 48)
        fun inner(x: Int, y: Int): Boolean {
            if (x < rim || y < rim || x >= size - rim || y >= size - rim) return false
            return alpha(argb[y * size + x]) > 200 &&
                alpha(argb[y * size + x - rim]) > 200 && alpha(argb[y * size + x + rim]) > 200 &&
                alpha(argb[(y - rim) * size + x]) > 200 && alpha(argb[(y + rim) * size + x]) > 200
        }
        val mask = BooleanArray(size * size)
        for (y in 0 until size) for (x in 0 until size) mask[y * size + x] = inner(x, y)

        val seeds = ArrayList<Int>()
        for (y in 1 until size - 1) for (x in 1 until size - 1) {
            val i = y * size + x
            if (mask[i] && (!mask[i - 1] || !mask[i + 1] || !mask[i - size] || !mask[i + size])) seeds.add(i)
        }
        if (seeds.isEmpty()) return argb

        // The rim must be mostly smooth, otherwise this is artwork rather than a plate.
        var smooth = 0
        for (i in seeds.indices) {
            val next = seeds[(i + 1) % seeds.size]
            if (distance(argb[seeds[i]], argb[next]) < 24) smooth++
        }
        if (smooth < seeds.size * 0.6f) return argb

        val plate = BooleanArray(size * size)
        val queue = IntArray(size * size)
        var head = 0
        var tail = 0
        for (i in seeds) { plate[i] = true; queue[tail++] = i }
        val steps = intArrayOf(-1, 1, -size, size)
        while (head < tail) {
            val i = queue[head++]
            for (d in steps) {
                val n = i + d
                // Small step-to-step tolerance follows gradients but stops at glyph edges.
                if (mask[n] && !plate[n] && distance(argb[i], argb[n]) < 14) {
                    plate[n] = true
                    queue[tail++] = n
                }
            }
        }

        // Plate colour can also be enclosed by the glyph (inside a ring, say) where the flood
        // cannot reach. Carry the nearest plate colour inwards and remove whatever matches it.
        val reference = IntArray(size * size)
        val visited = plate.copyOf()
        for (i in 0 until tail) reference[queue[i]] = argb[queue[i]]
        head = 0
        while (head < tail) {
            val i = queue[head++]
            for (d in steps) {
                val n = i + d
                if (mask[n] && !visited[n]) {
                    visited[n] = true
                    reference[n] = reference[i]
                    if (distance(argb[n], reference[i]) < 45) plate[n] = true
                    queue[tail++] = n
                }
            }
        }

        val out = IntArray(size * size)
        var kept = 0
        for (i in out.indices) if (mask[i] && !plate[i]) { out[i] = argb[i]; kept++ }
        return if (kept < size * size * 0.015f) argb else out
    }

    private fun canny(argb: IntArray, size: Int): BooleanArray {
        val n = size * size
        // Premultiplied channels plus alpha, so both colour and silhouette edges are found.
        val channels = Array(4) { FloatArray(n) }
        for (i in 0 until n) {
            val c = argb[i]
            val a = alpha(c)
            val f = a / 255f
            channels[0][i] = (c shr 16 and 255) * f
            channels[1][i] = (c shr 8 and 255) * f
            channels[2][i] = (c and 255) * f
            channels[3][i] = a.toFloat()
        }
        for (k in 0 until 4) channels[k] = blur(channels[k], size)

        val mag = FloatArray(n)
        val dirX = FloatArray(n)
        val dirY = FloatArray(n)
        for (y in 1 until size - 1) for (x in 1 until size - 1) {
            val i = y * size + x
            for (p in channels) {
                val gx = (p[i - size + 1] + 2 * p[i + 1] + p[i + size + 1]) -
                    (p[i - size - 1] + 2 * p[i - 1] + p[i + size - 1])
                val gy = (p[i + size - 1] + 2 * p[i + size] + p[i + size + 1]) -
                    (p[i - size - 1] + 2 * p[i - size] + p[i - size + 1])
                val m = sqrt(gx * gx + gy * gy)
                if (m > mag[i]) { mag[i] = m; dirX[i] = gx; dirY[i] = gy }
            }
        }

        // Non-maximum suppression: keep only the ridge of each gradient.
        val thin = FloatArray(n)
        for (y in 1 until size - 1) for (x in 1 until size - 1) {
            val i = y * size + x
            if (mag[i] < LOW_THRESHOLD) continue
            val ax = abs(dirX[i])
            val ay = abs(dirY[i])
            val offset = when {
                ay <= ax * 0.414f -> 1
                ax <= ay * 0.414f -> size
                dirX[i] * dirY[i] > 0 -> size + 1
                else -> size - 1
            }
            if (mag[i] >= mag[i - offset] && mag[i] > mag[i + offset]) thin[i] = mag[i]
        }

        // Hysteresis: weak edges survive only when joined to strong ones.
        val out = BooleanArray(n)
        val stack = IntArray(n)
        var top = 0
        for (i in 0 until n) if (thin[i] >= HIGH_THRESHOLD) { out[i] = true; stack[top++] = i }
        while (top > 0) {
            val i = stack[--top]
            for (dy in -1..1) for (dx in -1..1) {
                val j = i + dy * size + dx
                if (j in 0 until n && !out[j] && thin[j] >= LOW_THRESHOLD) { out[j] = true; stack[top++] = j }
            }
        }
        return out
    }

    private fun blur(src: FloatArray, size: Int): FloatArray {
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            tmp[i] = (src[if (x > 0) i - 1 else i] + 2 * src[i] + src[if (x < size - 1) i + 1 else i]) / 4
        }
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            out[i] = (tmp[if (y > 0) i - size else i] + 2 * tmp[i] + tmp[if (y < size - 1) i + size else i]) / 4
        }
        return out
    }

    private fun removeSpecks(edges: BooleanArray, size: Int, minimum: Int) {
        val seen = BooleanArray(edges.size)
        val chain = IntArray(edges.size)
        for (start in edges.indices) {
            if (!edges[start] || seen[start]) continue
            var head = 0
            var tail = 0
            chain[tail++] = start
            seen[start] = true
            while (head < tail) {
                val i = chain[head++]
                for (dy in -1..1) for (dx in -1..1) {
                    val j = i + dy * size + dx
                    if (j in edges.indices && edges[j] && !seen[j]) { seen[j] = true; chain[tail++] = j }
                }
            }
            if (tail < minimum) for (k in 0 until tail) edges[chain[k]] = false
        }
    }

    /**
     * Outlining a stroke gives two parallel lines. Find ink narrower than about twice
     * [THIN_RADIUS] and replace its two edges with its centre line. Only ink is affected,
     * so narrow gaps between separate shapes are never merged.
     */
    private fun centreThinStrokes(argb: IntArray, edges: BooleanArray, size: Int) {
        val solid = BooleanArray(argb.size) { alpha(argb[it]) > 128 }
        // Whatever survives shrinking and regrowing is thick.
        val thick = morph(morph(solid, size, THIN_RADIUS, set = false), size, THIN_RADIUS, set = true)
        val strokes = BooleanArray(argb.size) { solid[it] && !thick[it] }
        removeSpecks(strokes, size, MIN_STROKE_AREA) // ignores the tips of sharp corners
        val near = morph(strokes, size, 3, set = true)
        for (i in edges.indices) if (near[i]) edges[i] = false
        thin(strokes, size)
        for (i in edges.indices) if (strokes[i]) edges[i] = true
    }

    /** Dilates when [set] is true, erodes when false, using a round brush. */
    private fun morph(src: BooleanArray, size: Int, r: Int, set: Boolean): BooleanArray {
        val out = src.copyOf()
        for (i in src.indices) {
            if (src[i] != set) continue
            val cx = i % size
            val cy = i / size
            for (dy in -r..r) for (dx in -r..r) {
                val x = cx + dx
                val y = cy + dy
                if (dx * dx + dy * dy <= r * r && x in 0 until size && y in 0 until size) out[y * size + x] = set
            }
        }
        return out
    }

    /** Zhang-Suen thinning: peel a shape down to a one-pixel skeleton. */
    private fun thin(px: BooleanArray, size: Int) {
        // Neighbours clockwise from north.
        val around = intArrayOf(-size, -size + 1, 1, size + 1, size, size - 1, -1, -size - 1)
        val doomed = IntArray(px.size)
        var changed = true
        while (changed) {
            changed = false
            for (pass in 0..1) {
                var count = 0
                for (y in 1 until size - 1) for (x in 1 until size - 1) {
                    val i = y * size + x
                    if (!px[i]) continue
                    var bits = 0
                    for (k in 0 until 8) if (px[i + around[k]]) bits = bits or (1 shl k)
                    val neighbours = Integer.bitCount(bits)
                    if (neighbours < 2 || neighbours > 6) continue
                    // Exactly one off-to-on step around the ring keeps the line connected.
                    val rotated = (bits shr 1) or ((bits and 1) shl 7)
                    if (Integer.bitCount(bits.inv() and rotated and 255) != 1) continue
                    val north = bits and 1 != 0
                    val east = bits and 4 != 0
                    val south = bits and 16 != 0
                    val west = bits and 64 != 0
                    val keep = if (pass == 0) (north && east && south) || (east && south && west)
                    else (north && east && west) || (north && south && west)
                    if (!keep) doomed[count++] = i
                }
                for (k in 0 until count) px[doomed[k]] = false
                if (count > 0) changed = true
            }
        }
    }

    private fun stroke(edges: BooleanArray, size: Int, radius: Float): IntArray {
        val reach = (radius + 1).toInt()
        val side = 2 * reach + 1
        val pen = IntArray(side * side) { k ->
            val dx = (k % side - reach).toFloat()
            val dy = (k / side - reach).toFloat()
            ((radius + 0.5f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f) * 255).toInt()
        }
        val out = IntArray(size * size)
        for (i in edges.indices) {
            if (!edges[i]) continue
            val cx = i % size
            val cy = i / size
            for (dy in -reach..reach) for (dx in -reach..reach) {
                val x = cx + dx
                val y = cy + dy
                if (x < 0 || y < 0 || x >= size || y >= size) continue
                val v = pen[(dy + reach) * side + dx + reach]
                if (v > out[y * size + x]) out[y * size + x] = v
            }
        }
        return out
    }
}
