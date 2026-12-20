
package com.yalla.carromautoaim

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.PI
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
        val maxWidth = 640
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
        val queue = IntArray(pixels.size)
        val blobs = mutableListOf<Blob>()

        val hsv = FloatArray(3)

        fun classify(pixel: Int): String? {
            Color.colorToHSV(pixel, hsv)

            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]

            if (h in 70f..170f &&
                s > 0.38f &&
                v > 0.30f
            ) return "STRIKER"

            if ((h < 15f || h > 345f) &&
                s > 0.40f &&
                v > 0.30f
            ) return "QUEEN"

            if (v < 0.22f) return "BLACK"

            if (v > 0.75f && s < 0.22f) return "WHITE"

            return null
        }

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

                if (x > 0) {
                    val n = index - 1
                    if (!visited[n] && classify(pixels[n]) == type) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }

                if (x < width - 1) {
                    val n = index + 1
                    if (!visited[n] && classify(pixels[n]) == type) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }

                if (y > 0) {
                    val n = index - width
                    if (!visited[n] && classify(pixels[n]) == type) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }

                if (y < height - 1) {
                    val n = index + width
                    if (!visited[n] && classify(pixels[n]) == type) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            if (area < 20) continue

            val cx = sumX.toFloat() / area
            val cy = sumY.toFloat() / area

            val radius = sqrt(area / PI).toFloat()

            if (radius < 3f || radius > 45f) continue

            blobs.add(
                Blob(cx, cy, radius, type, area)
            )
        }

        bitmap.recycle()

        val striker = blobs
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
            striker = striker?.let {
                AimCircle(
                    it.x / scale,
                    it.y / scale,
                    it.radius / scale,
                    "STRIKER"
                )
            },
            coins = coins,
            queen = queen?.let {
                AimCircle(
                    it.x / scale,
                    it.y / scale,
                    it.radius / scale,
                    "QUEEN"
                )
            }
        )
    }
}
