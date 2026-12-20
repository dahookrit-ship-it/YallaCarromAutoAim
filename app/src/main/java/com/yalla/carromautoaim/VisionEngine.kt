
package com.yalla.carromautoaim

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.sqrt

data class AimCircle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val type: String
)

data class VisionResult(
    val striker: AimCircle?,
    val coins: List<AimCircle>,
    val queen: AimCircle?
)

object VisionEngine {

    private data class Blob(
        val x: Float,
        val y: Float,
        val radius: Float,
        val type: String,
        val area: Int
    )

    fun detect(source: Bitmap): VisionResult {
        val maxWidth = 480
        val scale = minOf(
            1f,
            maxWidth.toFloat() / source.width
        )

        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createScaledBitmap(
            source, width, height, true
        )

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val visited = BooleanArray(pixels.size)
        val blobs = mutableListOf<Blob>()

        val queue = IntArray(pixels.size)

        for (start in pixels.indices) {
            if (visited[start]) continue

            val type = classify(pixels[start])
            if (type == null) {
                visited[start] = true
                continue
            }

            var head = 0
            var tail = 0

            queue[tail++] = start
            visited[start] = true

            var sumX = 0L
            var sumY = 0L
            var area = 0

            while (head < tail) {
                val index = queue[head++]
                val x = index % width
                val y = index / width

                sumX += x
                sumY += y
                area++

                val neighbors = intArrayOf(
                    if (x > 0) index - 1 else -1,
                    if (x < width - 1) index + 1 else -1,
                    if (y > 0) index - width else -1,
                    if (y < height - 1) index + width else -1
                )

                for (next in neighbors) {
                    if (next < 0 || visited[next]) continue

                    if (classify(pixels[next]) == type) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }

            if (area !in 12..1800) continue

            val cx = sumX.toFloat() / area
            val cy = sumY.toFloat() / area
            val radius = sqrt(area / Math.PI).toFloat()

            if (radius < 2.5f || radius > 25f) continue

            blobs.add(
                Blob(cx, cy, radius, type, area)
            )
        }

        bitmap.recycle()

        val green = blobs
            .filter { it.type == "STRIKER" }
            .maxByOrNull { it.area }

        val queen = blobs
            .filter { it.type == "QUEEN" }
            .maxByOrNull { it.area }

        val coins = blobs
            .filter {
                it.type == "WHITE" || it.type == "BLACK"
            }
            .map {
                AimCircle(
                    it.x / scale,
                    it.y / scale,
                    it.radius / scale,
                    it.type
                )
            }

        return VisionResult(
            striker = green?.let {
                AimCircle(
                    it.x / scale,
                    it.y / scale,
                    it.radius / scale,
                    it.type
                )
            },
            coins = coins,
            queen = queen?.let {
                AimCircle(
                    it.x / scale,
                    it.y / scale,
                    it.radius / scale,
                    it.type
                )
            }
        )
    }

    private fun classify(pixel: Int): String? {
        val hsv = FloatArray(3)
        Color.colorToHSV(pixel, hsv)

        val hue = hsv[0]
        val saturation = hsv[1]
        val value = hsv[2]

        if (hue in 75f..165f &&
            saturation > 0.35f &&
            value > 0.25f
        ) {
            return "STRIKER"
        }

        if ((hue < 12f || hue > 345f) &&
            saturation > 0.45f &&
            value > 0.35f
        ) {
            return "QUEEN"
        }

        if (value < 0.20f) {
            return "BLACK"
        }

        if (value > 0.78f && saturation < 0.18f) {
            return "WHITE"
        }

        return null
    }
}
