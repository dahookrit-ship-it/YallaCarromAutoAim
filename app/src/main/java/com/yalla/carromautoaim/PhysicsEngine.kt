
package com.yalla.carromautoaim

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class AimSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val type: String
)

object PhysicsEngine {

    private const val MIN_DISTANCE = 12f
    private const val MAX_BOUNCES = 1

    fun calculate(result: VisionResult): List<AimSegment> {

        val striker = result.striker ?: return emptyList()

        val targets = result.coins.filter {
            distance(striker.x, striker.y, it.x, it.y) >
                striker.radius + it.radius + MIN_DISTANCE
        }

        if (targets.isEmpty()) return emptyList()

        val target = targets.minByOrNull {
            distance(striker.x, striker.y, it.x, it.y)
        } ?: return emptyList()

        val dx = target.x - striker.x
        val dy = target.y - striker.y
        val length = hypot(dx, dy)

        if (length < 1f) return emptyList()

        val ux = dx / length
        val uy = dy / length

        val startX = striker.x + ux * striker.radius
        val startY = striker.y + uy * striker.radius

        val endX = target.x - ux * target.radius
        val endY = target.y - uy * target.radius

        val segments = mutableListOf<AimSegment>()

        if (distance(startX, startY, endX, endY) > 8f) {
            segments.add(
                AimSegment(
                    startX,
                    startY,
                    endX,
                    endY,
                    "DIRECT"
                )
            )
        }

        return segments
    }

    private fun distance(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {
        return hypot(x2 - x1, y2 - y1)
    }
}
