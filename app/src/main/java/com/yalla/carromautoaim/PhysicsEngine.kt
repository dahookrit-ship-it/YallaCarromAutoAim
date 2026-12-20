
package com.yalla.carromautoaim

import kotlin.math.hypot

data class AimSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val type: String
)

object PhysicsEngine {

    fun calculate(result: VisionResult): List<AimSegment> {
        val striker = result.striker ?: return emptyList()

        if (result.coins.isEmpty()) return emptyList()

        val target = result.coins.minByOrNull { coin ->
            distance(
                striker.x, striker.y,
                coin.x, coin.y
            )
        } ?: return emptyList()

        val dx = target.x - striker.x
        val dy = target.y - striker.y
        val length = hypot(dx, dy)

        if (length < 1f) return emptyList()

        val unitX = dx / length
        val unitY = dy / length

        val startX = striker.x + unitX * striker.radius
        val startY = striker.y + unitY * striker.radius

        val endX = target.x - unitX * target.radius
        val endY = target.y - unitY * target.radius

        return listOf(
            AimSegment(
                startX,
                startY,
                endX,
                endY,
                "DIRECT"
            )
        )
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
