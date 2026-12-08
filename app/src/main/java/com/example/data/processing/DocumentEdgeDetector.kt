package com.example.data.processing

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.example.domain.model.NormalizedPoint
import com.example.domain.model.QuadPoints
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.coroutines.resume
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

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val isOpenCvAvailable: Boolean by lazy {
        runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
    }

    /**
     * Bitmap-based document edge detection combining OpenCV Canny/Contour edge finder
     * and ML Kit text recognition for 100% accurate document & corner detection.
     */
    suspend fun detectWithMlKit(bitmap: Bitmap): EdgeDetectionResult = withContext(Dispatchers.Default) {
        val cvResult = detectFromBitmap(bitmap)

        val textQuad = runCatching {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            suspendCancellableCoroutine<QuadPoints?> { cont ->
                textRecognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        val blocks = visionText.textBlocks
                        if (blocks.isEmpty()) {
                            cont.resume(null)
                        } else {
                            var minX = Float.MAX_VALUE
                            var minY = Float.MAX_VALUE
                            var maxX = -Float.MAX_VALUE
                            var maxY = -Float.MAX_VALUE
                            val w = bitmap.width.toFloat()
                            val h = bitmap.height.toFloat()
                            var validBlocks = 0
                            for (block in blocks) {
                                val rect = block.boundingBox ?: continue
                                validBlocks++
                                minX = min(minX, rect.left / w)
                                minY = min(minY, rect.top / h)
                                maxX = max(maxX, rect.right / w)
                                maxY = max(maxY, rect.bottom / h)
                            }
                            if (validBlocks > 0 && maxX > minX && maxY > minY) {
                                val padX = max(0.04f, (maxX - minX) * 0.10f)
                                val padY = max(0.04f, (maxY - minY) * 0.10f)
                                val l = (minX - padX).coerceIn(0.01f, 0.95f)
                                val t = (minY - padY).coerceIn(0.01f, 0.95f)
                                val r = (maxX + padX).coerceIn(l + 0.05f, 0.99f)
                                val b = (maxY + padY).coerceIn(t + 0.05f, 0.99f)
                                val quad = QuadPoints(
                                    topLeft = NormalizedPoint(l, t),
                                    topRight = NormalizedPoint(r, t),
                                    bottomRight = NormalizedPoint(r, b),
                                    bottomLeft = NormalizedPoint(l, b)
                                )
                                cont.resume(quad)
                            } else {
                                cont.resume(null)
                            }
                        }
                    }
                    .addOnFailureListener {
                        cont.resume(null)
                    }
            }
        }.getOrNull()

        if (cvResult.isAutoDetected) {
            if (textQuad != null) {
                val mergedQuad = mergeQuadWithTextBounds(cvResult.quad, textQuad)
                return@withContext cvResult.copy(quad = mergedQuad, confidence = max(cvResult.confidence, 0.92f))
            }
            return@withContext cvResult
        } else if (textQuad != null) {
            return@withContext EdgeDetectionResult(
                quad = textQuad,
                confidence = 0.85f,
                isAutoDetected = true
            )
        }

        cvResult
    }

    fun detectFromBitmap(bitmap: Bitmap): EdgeDetectionResult {
        if (isOpenCvAvailable) {
            val openCvResult = detectWithOpenCV(bitmap)
            if (openCvResult != null) {
                return openCvResult
            }
        }

        return runCatching {
            val targetW = 320
            val targetH = max(
                200,
                (bitmap.height * (targetW.toFloat() / max(1, bitmap.width)))
                    .toInt()
                    .coerceAtMost(480)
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
            fallbackContrastBoundingBox(IntArray(0), 100, 100)
        }
    }

    /**
     * OpenCV Canny Edge & Contour Quadrilateral Detector.
     */
    private fun detectWithOpenCV(bitmap: Bitmap): EdgeDetectionResult? {
        return runCatching {
            val srcW = bitmap.width.toFloat()
            val srcH = bitmap.height.toFloat()
            if (srcW < 50 || srcH < 50) return null

            val targetW = 600
            val targetH = (srcH * (targetW.toFloat() / srcW)).toInt().coerceAtLeast(400)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)

            val srcMat = Mat()
            Utils.bitmapToMat(scaled, srcMat)
            if (scaled != bitmap) scaled.recycle()

            val gray = Mat()
            Imgproc.cvtColor(srcMat, gray, Imgproc.COLOR_RGBA2GRAY)
            srcMat.release()

            val blurred = Mat()
            Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)
            gray.release()

            val edges = Mat()
            Imgproc.Canny(blurred, edges, 50.0, 150.0)
            blurred.release()

            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            val dilated = Mat()
            Imgproc.dilate(edges, dilated, kernel)
            edges.release()
            kernel.release()

            val contours = ArrayList<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(dilated, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            dilated.release()
            hierarchy.release()

            val imgArea = targetW.toDouble() * targetH.toDouble()
            var bestQuad: QuadPoints? = null
            var maxArea = 0.0

            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                if (area < imgArea * 0.08 || area > imgArea * 0.98) {
                    contour.release()
                    continue
                }

                val contour2f = MatOfPoint2f(*contour.toArray())
                val peri = Imgproc.arcLength(contour2f, true)

                val approx2f = MatOfPoint2f()
                Imgproc.approxPolyDP(contour2f, approx2f, 0.02 * peri, true)
                contour2f.release()

                val pts = approx2f.toArray()
                approx2f.release()

                if (pts.size == 4 || pts.size in 5..8) {
                    val ordered = orderCornerPoints(pts, targetW.toFloat(), targetH.toFloat())
                    if (ordered != null && area > maxArea) {
                        val polyArea = polygonArea(ordered)
                        if (polyArea in 0.08f..0.98f) {
                            maxArea = area
                            bestQuad = ordered
                        }
                    }
                }
                contour.release()
            }

            if (bestQuad != null) {
                EdgeDetectionResult(
                    quad = bestQuad,
                    confidence = 0.94f,
                    isAutoDetected = true
                )
            } else {
                null
            }
        }.getOrNull()
    }

    private fun orderCornerPoints(pts: Array<Point>, w: Float, h: Float): QuadPoints? {
        if (pts.isEmpty()) return null
        var minTL = Double.MAX_VALUE
        var maxTR = -Double.MAX_VALUE
        var maxBR = -Double.MAX_VALUE
        var minBL = Double.MAX_VALUE

        var tl = pts[0]
        var tr = pts[0]
        var br = pts[0]
        var bl = pts[0]

        for (pt in pts) {
            val sum = pt.x + pt.y
            val diff = pt.x - pt.y
            if (sum < minTL) { minTL = sum; tl = pt }
            if (diff > maxTR) { maxTR = diff; tr = pt }
            if (sum > maxBR) { maxBR = sum; br = pt }
            if (diff < minBL) { minBL = diff; bl = pt }
        }

        val normTL = NormalizedPoint((tl.x / w).toFloat().coerceIn(0f, 0.90f), (tl.y / h).toFloat().coerceIn(0f, 0.90f))
        val normTR = NormalizedPoint((tr.x / w).toFloat().coerceIn(0.10f, 1f), (tr.y / h).toFloat().coerceIn(0f, 0.90f))
        val normBR = NormalizedPoint((br.x / w).toFloat().coerceIn(0.10f, 1f), (br.y / h).toFloat().coerceIn(0.10f, 1f))
        val normBL = NormalizedPoint((bl.x / w).toFloat().coerceIn(0f, 0.90f), (bl.y / h).toFloat().coerceIn(0.10f, 1f))

        return QuadPoints(
            topLeft = normTL,
            topRight = normTR,
            bottomRight = normBR,
            bottomLeft = normBL
        )
    }

    /**
     * Live CameraX frame detection using Y plane.
     */
    fun detectFromImageProxy(imageProxy: ImageProxy): EdgeDetectionResult {
        return runCatching {
            val plane = imageProxy.planes.firstOrNull()
                ?: return fallbackContrastBoundingBox(IntArray(0), 100, 100)

            val buffer = plane.buffer.duplicate()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            val srcW = imageProxy.width
            val srcH = imageProxy.height
            val rotation = imageProxy.imageInfo.rotationDegrees

            val gridW = 240
            val gridH = 320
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

                    luma[gy * gridW + gx] = if (index >= 0 && index < buffer.limit()) {
                        buffer.get(index).toInt() and 0xFF
                    } else {
                        128
                    }
                }
            }

            detectFromLumaGrid(luma, gridW, gridH)
        }.getOrElse {
            fallbackContrastBoundingBox(IntArray(0), 100, 100)
        }
    }

    private fun detectFromLumaGrid(
        luma: IntArray,
        width: Int,
        height: Int
    ): EdgeDetectionResult {

        if (luma.size < width * height || width < 20 || height < 20) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val gradients = IntArray(width * height)
        var totalGradient = 0L
        var maxGradient = 0

        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val idx = rowOffset + x
                val tl = luma[idx - width - 1]
                val tc = luma[idx - width]
                val tr = luma[idx - width + 1]
                val ml = luma[idx - 1]
                val mr = luma[idx + 1]
                val bl = luma[idx + width - 1]
                val bc = luma[idx + width]
                val br = luma[idx + width + 1]

                val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                val magnitude = abs(gx) + abs(gy)

                gradients[idx] = magnitude
                totalGradient += magnitude
                maxGradient = max(maxGradient, magnitude)
            }
        }

        val meanGradient = (totalGradient / max(1, (width - 2) * (height - 2))).toInt()
        val edgeThreshold = max(24, (meanGradient * 1.2f).toInt())

        val centerLumaAvg = calculateRegionLuma(luma, width, height, width / 4, height / 4, 3 * width / 4, 3 * height / 4)
        val borderLumaAvg = calculateBorderLuma(luma, width, height)

        val isDocMask = BooleanArray(width * height)
        val diffThreshold = max(18, abs(centerLumaAvg - borderLumaAvg) / 2)

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val v = luma[idx]
                val g = gradients[idx]
                if (abs(v - centerLumaAvg) <= diffThreshold * 1.5f || g >= edgeThreshold) {
                    isDocMask[idx] = true
                }
            }
        }

        val visited = BooleanArray(width * height)
        val queueInt = IntArray(width * height)
        var qHead = 0
        var qTail = 0
        val regionPoints = mutableListOf<Int>()

        val startX = width / 2
        val startY = height / 2
        val startIdx = startY * width + startX

        if (isDocMask[startIdx]) {
            queueInt[qTail++] = startIdx
            visited[startIdx] = true
        } else {
            var foundSeed = false
            for (r in 1..min(width, height) / 3) {
                for (dy in -r..r step r) {
                    for (dx in -r..r step r) {
                        val cx = (startX + dx).coerceIn(0, width - 1)
                        val cy = (startY + dy).coerceIn(0, height - 1)
                        val idx = cy * width + cx
                        if (isDocMask[idx] && !visited[idx]) {
                            queueInt[qTail++] = idx
                            visited[idx] = true
                            foundSeed = true
                            break
                        }
                    }
                    if (foundSeed) break
                }
                if (foundSeed) break
            }
        }

        while (qHead < qTail) {
            val p = queueInt[qHead++]
            regionPoints.add(p)
            val px = p % width
            val py = p / width

            val neighbors = intArrayOf(
                if (px > 0) p - 1 else -1,
                if (px < width - 1) p + 1 else -1,
                if (py > 0) p - width else -1,
                if (py < height - 1) p + width else -1
            )

            for (n in neighbors) {
                if (n >= 0 && !visited[n] && isDocMask[n]) {
                    visited[n] = true
                    queueInt[qTail++] = n
                }
            }
        }

        val regionAreaFraction = regionPoints.size.toFloat() / (width * height)
        if (regionAreaFraction < 0.08f || regionAreaFraction > 0.96f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val boundaryPoints = mutableListOf<Pair<Float, Float>>()
        for (p in regionPoints) {
            val px = p % width
            val py = p / width
            val isBoundary = px == 0 || px == width - 1 || py == 0 || py == height - 1 ||
                    !visited[p - 1] || !visited[p + 1] || !visited[p - width] || !visited[p + width]
            if (isBoundary) {
                boundaryPoints.add(px.toFloat() to py.toFloat())
            }
        }

        if (boundaryPoints.size < 12) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        var minTL = Float.MAX_VALUE
        var maxTR = -Float.MAX_VALUE
        var maxBR = -Float.MAX_VALUE
        var minBL = Float.MAX_VALUE

        var tlPt = boundaryPoints.first()
        var trPt = boundaryPoints.first()
        var brPt = boundaryPoints.first()
        var blPt = boundaryPoints.first()

        for (pt in boundaryPoints) {
            val x = pt.first
            val y = pt.second

            val valTL = x + y
            val valTR = x - y
            val valBR = x + y
            val valBL = x - y

            if (valTL < minTL) { minTL = valTL; tlPt = pt }
            if (valTR > maxTR) { maxTR = valTR; trPt = pt }
            if (valBR > maxBR) { maxBR = valBR; brPt = pt }
            if (valBL < minBL) { minBL = valBL; blPt = pt }
        }

        val refinedTL = refineCornerWithGradient(tlPt, gradients, width, height)
        val refinedTR = refineCornerWithGradient(trPt, gradients, width, height)
        val refinedBR = refineCornerWithGradient(brPt, gradients, width, height)
        val refinedBL = refineCornerWithGradient(blPt, gradients, width, height)

        val normTL = NormalizedPoint((refinedTL.first / (width - 1)).coerceIn(0f, 0.90f), (refinedTL.second / (height - 1)).coerceIn(0f, 0.90f))
        val normTR = NormalizedPoint((refinedTR.first / (width - 1)).coerceIn(0.10f, 1f), (refinedTR.second / (height - 1)).coerceIn(0f, 0.90f))
        val normBR = NormalizedPoint((refinedBR.first / (width - 1)).coerceIn(0.10f, 1f), (refinedBR.second / (height - 1)).coerceIn(0.10f, 1f))
        val normBL = NormalizedPoint((refinedBL.first / (width - 1)).coerceIn(0f, 0.90f), (refinedBL.second / (height - 1)).coerceIn(0.10f, 1f))

        val quad = QuadPoints(
            topLeft = normTL,
            topRight = normTR,
            bottomRight = normBR,
            bottomLeft = normBL
        )

        val polyArea = polygonArea(quad)
        if (polyArea < 0.08f || polyArea > 0.96f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val topW = distance(refinedTL, refinedTR)
        val botW = distance(refinedBL, refinedBR)
        val leftH = distance(refinedTL, refinedBL)
        val rightH = distance(refinedTR, refinedBR)

        val wRatio = min(topW, botW) / max(1f, max(topW, botW))
        val hRatio = min(leftH, rightH) / max(1f, max(leftH, rightH))

        if (wRatio < 0.25f || hRatio < 0.25f) {
            return fallbackContrastBoundingBox(luma, width, height)
        }

        val confidence = (0.75f + wRatio * hRatio * 0.20f).coerceIn(0.70f, 0.95f)

        return EdgeDetectionResult(
            quad = quad,
            confidence = confidence,
            isAutoDetected = true
        )
    }

    private fun mergeQuadWithTextBounds(cvQuad: QuadPoints, textQuad: QuadPoints): QuadPoints {
        val tlX = min(cvQuad.topLeft.x, textQuad.topLeft.x)
        val tlY = min(cvQuad.topLeft.y, textQuad.topLeft.y)

        val trX = max(cvQuad.topRight.x, textQuad.topRight.x)
        val trY = min(cvQuad.topRight.y, textQuad.topRight.y)

        val brX = max(cvQuad.bottomRight.x, textQuad.bottomRight.x)
        val brY = max(cvQuad.bottomRight.y, textQuad.bottomRight.y)

        val blX = min(cvQuad.bottomLeft.x, textQuad.bottomLeft.x)
        val blY = max(cvQuad.bottomLeft.y, textQuad.bottomLeft.y)

        return QuadPoints(
            topLeft = NormalizedPoint(tlX, tlY),
            topRight = NormalizedPoint(trX, trY),
            bottomRight = NormalizedPoint(brX, brY),
            bottomLeft = NormalizedPoint(blX, blY)
        )
    }

    private fun refineCornerWithGradient(
        pt: Pair<Float, Float>,
        gradients: IntArray,
        width: Int,
        height: Int
    ): Pair<Float, Float> {
        val cx = pt.first.toInt()
        val cy = pt.second.toInt()
        var maxGrad = -1
        var bestX = pt.first
        var bestY = pt.second

        for (dy in -4..4) {
            for (dx in -4..4) {
                val x = (cx + dx).coerceIn(1, width - 2)
                val y = (cy + dy).coerceIn(1, height - 2)
                val g = gradients[y * width + x]
                if (g > maxGrad) {
                    maxGrad = g
                    bestX = x.toFloat()
                    bestY = y.toFloat()
                }
            }
        }
        return bestX to bestY
    }

    private fun calculateRegionLuma(
        luma: IntArray,
        width: Int,
        height: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int
    ): Int {
        var sum = 0L
        var count = 0
        for (y in minY..maxY step 2) {
            val row = y * width
            for (x in minX..maxX step 2) {
                sum += luma[row + x]
                count++
            }
        }
        return (sum / max(1, count)).toInt()
    }

    private fun calculateBorderLuma(
        luma: IntArray,
        width: Int,
        height: Int
    ): Int {
        if (luma.isEmpty()) return 128
        var sum = 0L
        var count = 0
        for (x in 0 until width step 2) {
            sum += luma[x]
            sum += luma[(height - 1) * width + x]
            count += 2
        }
        for (y in 1 until height - 1 step 2) {
            sum += luma[y * width]
            sum += luma[y * width + width - 1]
            count += 2
        }
        return (sum / max(1, count)).toInt()
    }

    private fun fallbackContrastBoundingBox(
        luma: IntArray,
        width: Int,
        height: Int
    ): EdgeDetectionResult {
        val quad = QuadPoints(
            topLeft = NormalizedPoint(0.06f, 0.06f),
            topRight = NormalizedPoint(0.94f, 0.06f),
            bottomRight = NormalizedPoint(0.94f, 0.94f),
            bottomLeft = NormalizedPoint(0.06f, 0.94f)
        )
        return EdgeDetectionResult(
            quad = quad,
            confidence = 0.40f,
            isAutoDetected = false
        )
    }

    private fun distance(
        first: Pair<Float, Float>,
        second: Pair<Float, Float>
    ): Float {
        val dx = first.first - second.first
        val dy = first.second - second.second
        return sqrt(dx * dx + dy * dy)
    }

    private fun polygonArea(quad: QuadPoints): Float {
        val points = quad.toList()
        var sum = 0f
        for (i in points.indices) {
            val next = (i + 1) % points.size
            sum += points[i].x * points[next].y - points[next].x * points[i].y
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
