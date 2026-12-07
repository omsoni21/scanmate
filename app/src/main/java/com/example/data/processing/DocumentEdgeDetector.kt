
package com.example.data.processing

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.QuadPoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class EdgeDetectionResult(
    val quad: QuadPoints,
    val confidence: Float,
    val isAutoDetected: Boolean
)

object DocumentEdgeDetector {

    /**
     * Bitmap-based offline document edge detection.
     * Kept for compatibility with existing project calls.
     */
    suspend fun detectWithMlKit(bitmap: Bitmap): EdgeDetectionResult {
        return withContext(Dispatchers.Default) {
            detectFromBitmap(bitmap)
        }
    }

    fun detectFromBitmap(bitmap: Bitmap): EdgeDetectionResult {
        return runCatching {
            val targetW = 120
            val targetH = max(
                80,
                (bitmap.height * (targetW.toFloat() / max(1, bitmap.width)))
                    .toInt()
                    .coerceAtMost(200)
            )

            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                targetW,
                targetH,
                true
            )

            val pixels = IntArray(targetW * targetH)
            scaled.getPixels(
                pixels, 0, targetW,
                0, 0, targetW, targetH
            )

            if (scaled !== bitmap) scaled.recycle()

            val luma = IntArray(pixels.size)

            for (i in pixels.indices) {
                val pixel = pixels[i]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF

                luma[i] = (r * 77 + g * 150 + b * 29) shr 8
            }

            detectFromLumaGrid(luma, targetW, targetH)
        }.getOrElse {
            EdgeDetectionResult(
                QuadPoints.DEFAULT_INSET,
                0f,
                false
            )
        }
    }

    /**
     * Live CameraX frame detection.
     * Reads only the Y plane, so no Bitmap conversion is required.
     */
    fun detectFromImageProxy(
        imageProxy: ImageProxy
    ): EdgeDetectionResult {

        return runCatching {
            val plane = imageProxy.planes.firstOrNull()
                ?: return EdgeDetectionResult(
                    QuadPoints.DEFAULT_INSET,
                    0f,
                    false
                )

            val buffer = plane.buffer.duplicate()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            val srcW = imageProxy.width
            val srcH = imageProxy.height
            val rotation = imageProxy.imageInfo.rotationDegrees

            val gridW = 120
            val gridH = 160
            val luma = IntArray(gridW * gridH)

            for (gy in 0 until gridH) {
                for (gx in 0 until gridW) {

                    val nx = gx.toFloat() / (gridW - 1)
                    val ny = gy.toFloat() / (gridH - 1)

                    val sx: Int
                    val sy: Int

                    when (rotation) {
                        90 -> {
                            sx = (ny * (srcW - 1)).toInt()
                            sy = ((1f - nx) * (srcH - 1)).toInt()
                        }

                        180 -> {
                            sx = ((1f - nx) * (srcW - 1)).toInt()
                            sy = ((1f - ny) * (srcH - 1)).toInt()
                        }

                        270 -> {
                            sx = ((1f - ny) * (srcW - 1)).toInt()
                            sy = (nx * (srcH - 1)).toInt()
                        }

                        else -> {
                            sx = (nx * (srcW - 1)).toInt()
                            sy = (ny * (srcH - 1)).toInt()
                        }
                    }

                    val x = sx.coerceIn(0, srcW - 1)
                    val y = sy.coerceIn(0, srcH - 1)

                    val index = y * rowStride + x * pixelStride

                    luma[gy * gridW + gx] =
                        if (index >= 0 && index < buffer.limit()) {
                            buffer.get(index).toInt() and 0xFF
                        } else {
                            128
                        }
                }
            }

            detectFromLumaGrid(luma, gridW, gridH)

        }.getOrElse {
            EdgeDetectionResult(
                QuadPoints.DEFAULT_INSET,
                0f,
                false
            )
        }
    }

    private fun detectFromLumaGrid(
        luma: IntArray,
        width: Int,
        height: Int
    ): EdgeDetectionResult {

        if (luma.size < width * height || width < 10 || height < 10) {
            return EdgeDetectionResult(
                QuadPoints.DEFAULT_INSET,
                0f,
                false
            )
        }

        val gradients = IntArray(width * height)
        var totalGradient = 0L
        var maxGradient = 0

        // Sobel edge detection
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {

                val tl = luma[(y - 1) * width + x - 1]
                val tc = luma[(y - 1) * width + x]
                val tr = luma[(y - 1) * width + x + 1]

                val ml = luma[y * width + x - 1]
                val mr = luma[y * width + x + 1]

                val bl = luma[(y + 1) * width + x - 1]
                val bc = luma[(y + 1) * width + x]
                val br = luma[(y + 1) * width + x + 1]

                val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                val gy = -tl - 2 * tc - tr + bl + 2 * bc + br

                val magnitude = abs(gx) + abs(gy)

                gradients[y * width + x] = magnitude
                totalGradient += magnitude
                maxGradient = max(maxGradient, magnitude)
            }
        }

        val meanGradient = (
                totalGradient.toFloat() /
                        ((width - 2) * (height - 2))
                ).toInt()

        val threshold = max(45, (meanGradient * 1.5f).toInt())

        if (maxGradient < threshold) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val centerX = width / 2
        val centerY = height / 2

        val tlCandidates = mutableListOf<Pair<Int, Int>>()
        val trCandidates = mutableListOf<Pair<Int, Int>>()
        val brCandidates = mutableListOf<Pair<Int, Int>>()
        val blCandidates = mutableListOf<Pair<Int, Int>>()

        // Scan horizontal lines from left and right.
        for (y in 3 until height - 3 step 2) {

            var leftBestX = -1
            var leftBestValue = threshold

            for (x in 3 until centerX) {
                val value = gradients[y * width + x]

                if (value > leftBestValue) {
                    leftBestValue = value
                    leftBestX = x
                }
            }

            if (leftBestX >= 0) {
                if (y < centerY) {
                    tlCandidates.add(leftBestX to y)
                } else {
                    blCandidates.add(leftBestX to y)
                }
            }

            var rightBestX = -1
            var rightBestValue = threshold

            for (x in centerX until width - 3) {
                val value = gradients[y * width + x]

                if (value > rightBestValue) {
                    rightBestValue = value
                    rightBestX = x
                }
            }

            if (rightBestX >= 0) {
                if (y < centerY) {
                    trCandidates.add(rightBestX to y)
                } else {
                    brCandidates.add(rightBestX to y)
                }
            }
        }

        // Scan vertical lines from top and bottom.
        for (x in 3 until width - 3 step 2) {

            var topBestY = -1
            var topBestValue = threshold

            for (y in 3 until centerY) {
                val value = gradients[y * width + x]

                if (value > topBestValue) {
                    topBestValue = value
                    topBestY = y
                }
            }

            if (topBestY >= 0) {
                if (x < centerX) {
                    tlCandidates.add(x to topBestY)
                } else {
                    trCandidates.add(x to topBestY)
                }
            }

            var bottomBestY = -1
            var bottomBestValue = threshold

            for (y in centerY until height - 3) {
                val value = gradients[y * width + x]

                if (value > bottomBestValue) {
                    bottomBestValue = value
                    bottomBestY = y
                }
            }

            if (bottomBestY >= 0) {
                if (x < centerX) {
                    blCandidates.add(x to bottomBestY)
                } else {
                    brCandidates.add(x to bottomBestY)
                }
            }
        }

        if (
            tlCandidates.size < 3 ||
            trCandidates.size < 3 ||
            brCandidates.size < 3 ||
            blCandidates.size < 3
        ) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val tl = pickCorner(tlCandidates, 0, 0)
        val tr = pickCorner(trCandidates, width - 1, 0)
        val br = pickCorner(brCandidates, width - 1, height - 1)
        val bl = pickCorner(blCandidates, 0, height - 1)

        val quad = QuadPoints(
            topLeft = NormalizedPoint(
                (tl.first.toFloat() / (width - 1)).coerceIn(0f, 1f),
                (tl.second.toFloat() / (height - 1)).coerceIn(0f, 1f)
            ),
            topRight = NormalizedPoint(
                (tr.first.toFloat() / (width - 1)).coerceIn(0f, 1f),
                (tr.second.toFloat() / (height - 1)).coerceIn(0f, 1f)
            ),
            bottomRight = NormalizedPoint(
                (br.first.toFloat() / (width - 1)).coerceIn(0f, 1f),
                (br.second.toFloat() / (height - 1)).coerceIn(0f, 1f)
            ),
            bottomLeft = NormalizedPoint(
                (bl.first.toFloat() / (width - 1)).coerceIn(0f, 1f),
                (bl.second.toFloat() / (height - 1)).coerceIn(0f, 1f)
            )
        )

        val area = polygonArea(quad)

        if (area < 0.08f || area > 0.98f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val topWidth = distance(tl, tr)
        val bottomWidth = distance(bl, br)
        val leftHeight = distance(tl, bl)
        val rightHeight = distance(tr, br)

        val widthConsistency =
            min(topWidth, bottomWidth) / max(1f, max(topWidth, bottomWidth))

        val heightConsistency =
            min(leftHeight, rightHeight) / max(1f, max(leftHeight, rightHeight))

        val consistency = widthConsistency * heightConsistency

        if (consistency < 0.35f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val confidence = (
                0.55f + consistency * 0.35f
                ).coerceIn(0f, 0.90f)

        return EdgeDetectionResult(
            quad = quad,
            confidence = confidence,
            isAutoDetected = true
        )
    }

    private fun fallbackContrastBoundingBox(
        luma: IntArray,
        width: Int,
        height: Int
    ): EdgeDetectionResult {

        val cornerAverage = (
                luma[0] +
                        luma[width - 1] +
                        luma[(height - 1) * width] +
                        luma[height * width - 1]
                ) / 4

        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1
        var count = 0

        for (y in 0 until height) {
            for (x in 0 until width) {

                val value = luma[y * width + x]

                if (abs(value - cornerAverage) > 25) {
                    minX = min(minX, x)
                    maxX = max(maxX, x)
                    minY = min(minY, y)
                    maxY = max(maxY, y)
                    count++
                }
            }
        }

        if (
            count < width * height * 0.05f ||
            maxX <= minX ||
            maxY <= minY
        ) {
            return EdgeDetectionResult(
                QuadPoints.DEFAULT_INSET,
                0f,
                false
            )
        }

        val padX = max(1, ((maxX - minX) * 0.03f).toInt())
        val padY = max(1, ((maxY - minY) * 0.03f).toInt())

        val left = ((minX - padX).coerceAtLeast(0).toFloat() / (width - 1))
            .coerceIn(0f, 1f)

        val right = ((maxX + padX).coerceAtMost(width - 1).toFloat() / (width - 1))
            .coerceIn(0f, 1f)

        val top = ((minY - padY).coerceAtLeast(0).toFloat() / (height - 1))
            .coerceIn(0f, 1f)

        val bottom = ((maxY + padY).coerceAtMost(height - 1).toFloat() / (height - 1))
            .coerceIn(0f, 1f)

        val quad = QuadPoints(
            topLeft = NormalizedPoint(left, top),
            topRight = NormalizedPoint(right, top),
            bottomRight = NormalizedPoint(right, bottom),
            bottomLeft = NormalizedPoint(left, bottom)
        )

        return EdgeDetectionResult(
            quad = quad,
            confidence = 0.30f,
            isAutoDetected = false
        )
    }

    private fun pickCorner(
        points: List<Pair<Int, Int>>,
        targetX: Int,
        targetY: Int
    ): Pair<Int, Int> {

        val sorted = points.sortedBy { (x, y) ->
            val dx = x - targetX
            val dy = y - targetY
            dx * dx + dy * dy
        }

        val selected = sorted.take(min(5, sorted.size))

        val averageX = selected.sumOf { it.first } / selected.size
        val averageY = selected.sumOf { it.second } / selected.size

        return averageX to averageY
    }

    private fun distance(
        first: Pair<Int, Int>,
        second: Pair<Int, Int>
    ): Float {
        val dx = (first.first - second.first).toFloat()
        val dy = (first.second - second.second).toFloat()

        return sqrt(dx * dx + dy * dy)
    }

    private fun polygonArea(quad: QuadPoints): Float {
        val points = quad.toList()
        var sum = 0f

        for (i in points.indices) {
            val next = (i + 1) % points.size

            sum += points[i].x * points[next].y -
                    points[next].x * points[i].y
        }

        return abs(sum) * 0.5f
    }

    fun isStable(
        first: QuadPoints,
        second: QuadPoints,
        tolerance: Float = 0.035f
    ): Boolean {

        val firstPoints = first.toList()
        val secondPoints = second.toList()

        return firstPoints.zip(secondPoints).all { (a, b) ->
            val dx = a.x - b.x
            val dy = a.y - b.y

            sqrt(dx * dx + dy * dy) <= tolerance
        }
    }
}
