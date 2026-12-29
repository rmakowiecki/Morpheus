@file:Suppress("MagicNumber")

package com.rossomak.morpheus

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathIterator
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathSegment
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Enough that a curve's measured extent is well within one mask value of its true one. */
private const val STEPS_PER_CURVE = 64

/** Half, because two opaque fills that meet inside a pixel leave it about three quarters opaque or more. */
private const val OPAQUE_VECTOR_ALPHA = 0x80

/**
 * Converts this path into a mask for [ShapePrimitive.Mask]: dense inside, empty outside, filled by its own
 * [fill rule][Path.fillType], so holes stay holes. The mask's frame is the path's bounding box, whatever its units.
 * It draws the path, so call it once and keep the result, for example with `remember` or in a top-level `by lazy`
 * value: in the browser it can only draw once Compose has loaded Skia, which a plain top-level value may come before.
 */
public fun Path.toMorpheusGraphMask(): MorpheusGraphMask {
    val frame = drawnBounds()
    require(frame != null && frame.canBeMask()) { "An empty path, or one without a width or a height, or with an endless one, can't make a mask" }
    val mask = maskOfDrawing(frame, MorpheusGraphMaskSource.Alpha) { drawPath(this@toMorpheusGraphMask, Color.Black) }
    require(!mask.isEmpty()) { "A path that encloses no area can't make a mask: it is filled, not stroked" }
    return mask
}

/**
 * Converts this vector into a mask for [ShapePrimitive.Mask]. It is drawn once, in its own colours and tint, then
 * converted as an image is, with [source] choosing what becomes the density. The mask's frame is the viewport, so
 * margins count; a default size of other proportions, to which Compose would stretch the vector, is ignored. It is
 * never mirrored for right-to-left layouts.
 *
 * Call it once and keep the result, for example with `remember` or in a top-level `by lazy` value: in the browser it can
 * only draw once Compose has loaded Skia, which a plain top-level value may come before.
 */
public fun ImageVector.toMorpheusGraphMask(source: MorpheusGraphMaskSource = MorpheusGraphMaskSource.Auto): MorpheusGraphMask {
    val viewport = Rect(0f, 0f, viewportWidth, viewportHeight)
    require(viewport.canBeMask()) { "A vector with a viewport of $viewportWidth by $viewportHeight can't make a mask" }
    val tint = if (tintColor.isSpecified) ColorFilter.tint(tintColor, tintBlendMode) else null
    return maskOfDrawing(viewport, source) {
        if (tint == null) {
            drawGroup(root)
        } else {
            // Over the whole picture, as Compose tints one: some blend modes depend on what is already drawn.
            drawContext.canvas.saveLayer(viewport, Paint().apply { colorFilter = tint })
            drawGroup(root)
            drawContext.canvas.restore()
        }
    }
}

private fun Rect.canBeMask() = width > 0f && height > 0f && width.isFinite() && height.isFinite()

private fun DrawScope.drawGroup(group: VectorGroup) {
    withTransform(
        {
            translate(group.translationX + group.pivotX, group.translationY + group.pivotY)
            rotate(group.rotation, pivot = Offset.Zero)
            scale(group.scaleX, group.scaleY, pivot = Offset.Zero)
            translate(-group.pivotX, -group.pivotY)
            if (group.clipPathData.isNotEmpty()) clipPath(group.clipPathData.toPath())
        },
    ) {
        for (node in group) {
            when (node) {
                is VectorGroup -> drawGroup(node)
                is VectorPath -> drawVectorPath(node)
            }
        }
    }
}

private fun DrawScope.drawVectorPath(vectorPath: VectorPath) {
    val outline = vectorPath.trimmedOutline().apply { fillType = vectorPath.pathFillType }
    vectorPath.fill?.let { drawPath(outline, it, alpha = vectorPath.fillAlpha) }
    vectorPath.stroke?.let { stroke ->
        val style = Stroke(vectorPath.strokeLineWidth, vectorPath.strokeLineMiter, vectorPath.strokeLineCap, vectorPath.strokeLineJoin)
        drawPath(outline, stroke, alpha = vectorPath.strokeAlpha, style = style)
    }
}

/** The part of the outline its trim keeps, which wraps past the outline's end when the offset pushes it there. */
private fun VectorPath.trimmedOutline(): Path {
    val outline = pathData.toPath()
    if (trimPathStart == 0f && trimPathEnd == 1f) return outline
    val measure = PathMeasure().apply { setPath(outline, forceClosed = false) }
    val start = (trimPathStart + trimPathOffset) % 1f * measure.length
    val end = (trimPathEnd + trimPathOffset) % 1f * measure.length
    val trimmed = Path()
    if (start > end) {
        measure.getSegment(start, measure.length, trimmed, startWithMoveTo = true)
        measure.getSegment(0f, end, trimmed, startWithMoveTo = true)
    } else {
        measure.getSegment(start, end, trimmed, startWithMoveTo = true)
    }
    return trimmed
}

/** Draws [content], in the units of [frame], to a bitmap at the most values a mask holds, then converts it like any other image. */
private fun maskOfDrawing(frame: Rect, source: MorpheusGraphMaskSource, content: DrawScope.() -> Unit): MorpheusGraphMask {
    val valuesPerUnit = MAX_MASK_VALUES_PER_SIDE / max(frame.width, frame.height)
    val columns = (frame.width * valuesPerUnit).roundToInt().coerceAtLeast(1)
    val rows = (frame.height * valuesPerUnit).roundToInt().coerceAtLeast(1)
    val bitmap = ImageBitmap(columns, rows)
    val canvas = Canvas(bitmap).apply {
        // Each side on its own, so the frame reaches the border of the rounded bitmap.
        scale(columns / frame.width, rows / frame.height)
        translate(-frame.left, -frame.top)
    }
    // The scope is as large as the frame, not the bitmap, because a gradient without coordinates spans the scope.
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, frame.size, content)
    return bitmap.convertToMask(source, proportions = frame.width / frame.height, opaqueAlpha = OPAQUE_VECTOR_ALPHA)
}

/** What the outline itself covers, or null without one: [Path.getBounds] also counts a curve's control points, which would pad the frame. */
private fun Path.drawnBounds(): Rect? {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    // Conics stay conics: turning them into quadratics has a tolerance in pixels, too coarse for a path in small units.
    for (segment in iterator(PathIterator.ConicEvaluation.AsConic)) {
        val steps = when (segment.type) {
            PathSegment.Type.Line -> 1
            PathSegment.Type.Quadratic, PathSegment.Type.Conic, PathSegment.Type.Cubic -> STEPS_PER_CURVE
            else -> continue
        }
        for (step in 0..steps) {
            val progress = step / steps.toFloat()
            val point = segment.pointAt(progress)
            left = min(left, point.x)
            top = min(top, point.y)
            right = max(right, point.x)
            bottom = max(bottom, point.y)
        }
    }
    return if (left <= right && top <= bottom) Rect(left, top, right, bottom) else null
}

private fun PathSegment.pointAt(progress: Float): Offset {
    val remaining = 1f - progress
    fun point(index: Int) = Offset(points[index * 2], points[index * 2 + 1])
    return when (type) {
        PathSegment.Type.Line -> point(0) * remaining + point(1) * progress

        PathSegment.Type.Cubic ->
            (point(0) * remaining + point(1) * (3f * progress)) * (remaining * remaining) +
                (point(2) * (3f * remaining) + point(3) * progress) * (progress * progress)

        // A quadratic is a conic of weight 1. Skia's iterator types conics as quadratics, so only the weight, 0 on a real one, tells them apart.
        else -> {
            val controlWeight = 2f * remaining * progress * if (weight > 0f) weight else 1f
            val weighted = point(0) * (remaining * remaining) + point(1) * controlWeight + point(2) * (progress * progress)
            weighted / (remaining * remaining + controlWeight + progress * progress)
        }
    }
}
