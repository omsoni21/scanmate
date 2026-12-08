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
            val targetW = 240
            val targetH = max(
                160,
                (bitmap.height * (targetW.toFloat() / max(1, bitmap.width)))
                    .toInt()
                    .coerceAtMost(360)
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

            val gridW = 160
            val gridH = 200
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
                            sx = ((1f - ny) * (srcH - 1)).toInt()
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

        // Sobel edge gradient computation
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

        val threshold = max(35, (meanGradient * 1.3f).toInt())

        if (maxGradient < threshold) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val centerX = width / 2f
        val centerY = height / 2f

        val topEdgePoints = mutableListOf<Pair<Float, Float>>()
        val bottomEdgePoints = mutableListOf<Pair<Float, Float>>()
        val leftEdgePoints = mutableListOf<Pair<Float, Float>>()
        val rightEdgePoints = mutableListOf<Pair<Float, Float>>()

        // Directional edge scans from boundaries inward
        for (y in 2 until height - 2 step 2) {
            // Left scan
            for (x in 2 until centerX.toInt()) {
                if (gradients[y * width + x] >= threshold) {
                    leftEdgePoints.add(x.toFloat() to y.toFloat())
                    break
                }
            }
            // Right scan
            for (x in width - 3 downTo centerX.toInt()) {
                if (gradients[y * width + x] >= threshold) {
                    rightEdgePoints.add(x.toFloat() to y.toFloat())
                    break
                }
            }
        }

        for (x in 2 until width - 2 step 2) {
            // Top scan
            for (y in 2 until centerY.toInt()) {
                if (gradients[y * width + x] >= threshold) {
                    topEdgePoints.add(x.toFloat() to y.toFloat())
                    break
                }
            }
            // Bottom scan
            for (y in height - 3 downTo centerY.toInt()) {
                if (gradients[y * width + x] >= threshold) {
                    bottomEdgePoints.add(x.toFloat() to y.toFloat())
                    break
                }
            }
        }

        if (
            topEdgePoints.size < 3 ||
            bottomEdgePoints.size < 3 ||
            leftEdgePoints.size < 3 ||
            rightEdgePoints.size < 3
        ) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val topLine = fitLineY(topEdgePoints)
        val bottomLine = fitLineY(bottomEdgePoints)
        val leftLine = fitLineX(leftEdgePoints)
        val rightLine = fitLineX(rightEdgePoints)

        if (topLine == null || bottomLine == null || leftLine == null || rightLine == null) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val tl = intersectYAndX(topLine, leftLine)
        val tr = intersectYAndX(topLine, rightLine)
        val br = intersectYAndX(bottomLine, rightLine)
        val bl = intersectYAndX(bottomLine, leftLine)

        if (tl == null || tr == null || br == null || bl == null) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val normTL = NormalizedPoint(
            (tl.first / (width - 1)).coerceIn(0f, 1f),
            (tl.second / (height - 1)).coerceIn(0f, 1f)
        )
        val normTR = NormalizedPoint(
            (tr.first / (width - 1)).coerceIn(0f, 1f),
            (tr.second / (height - 1)).coerceIn(0f, 1f)
        )
        val normBR = NormalizedPoint(
            (br.first / (width - 1)).coerceIn(0f, 1f),
            (br.second / (height - 1)).coerceIn(0f, 1f)
        )
        val normBL = NormalizedPoint(
            (bl.first / (width - 1)).coerceIn(0f, 1f),
            (bl.second / (height - 1)).coerceIn(0f, 1f)
        )

        val quad = QuadPoints(
            topLeft = normTL,
            topRight = normTR,
            bottomRight = normBR,
            bottomLeft = normBL
        )

        val area = polygonArea(quad)

        if (area < 0.08f || area > 0.98f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val topW = distance(tl, tr)
        val botW = distance(bl, br)
        val leftH = distance(tl, bl)
        val rightH = distance(tr, br)

        val wRatio = min(topW, botW) / max(1f, max(topW, botW))
        val hRatio = min(leftH, rightH) / max(1f, max(leftH, rightH))
        val consistency = wRatio * hRatio

        if (consistency < 0.35f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val confidence = (0.60f + consistency * 0.35f).coerceIn(0f, 0.95f)

        return EdgeDetectionResult(
            quad = quad,
            confidence = confidence,
            isAutoDetected = true
        )
    }

    private fun fitLineY(points: List<Pair<Float, Float>>): Pair<Float, Float>? {
        val n = points.size
        if (n < 2) return null
        val sumX = points.sumOf { it.first.toDouble() }
        val sumY = points.sumOf { it.second.toDouble() }
        val sumXY = points.sumOf { (it.first * it.second).toDouble() }
        val sumX2 = points.sumOf { (it.first * it.first).toDouble() }
        val denom = n * sumX2 - sumX * sumX
        if (abs(denom) < 1e-5) return null
        val m = ((n * sumXY - sumX * sumY) / denom).toFloat()
        val c = ((sumY - m * sumX) / n).toFloat()
        return m to c
    }

    private fun fitLineX(points: List<Pair<Float, Float>>): Pair<Float, Float>? {
        val n = points.size
        if (n < 2) return null
        val sumY = points.sumOf { it.second.toDouble() }
        val sumX = points.sumOf { it.first.toDouble() }
        val sumXY = points.sumOf { (it.first * it.second).toDouble() }
        val sumY2 = points.sumOf { (it.second * it.second).toDouble() }
        val denom = n * sumY2 - sumY * sumY
        if (abs(denom) < 1e-5) return null
        val m = ((n * sumXY - sumY * sumX) / denom).toFloat()
        val c = ((sumX - m * sumY) / n).toFloat()
        return m to c
    }

    private fun intersectYAndX(
        lineY: Pair<Float, Float>,
        lineX: Pair<Float, Float>
    ): Pair<Float, Float>? {
        val my = lineY.first
        val cy = lineY.second
        val mx = lineX.first
        val cx = lineX.second
        val denom = 1f - my * mx
        if (abs(denom) < 1e-5f) return null
        val y = (cy + my * cx) / denom
        val x = mx * y + cx
        return x to y
    }

    private fun distance(
        first: Pair<Float, Float>,
        second: Pair<Float, Float>
    ): Float {
        val dx = first.first - second.first
        val dy = first.second - second.second

        return sqrt(dx * dx + dy * dy)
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
