package com.sumizuri.app.playback.ass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints

// The size a script gives covers the letters from the highest to the lowest, and this much of it is the size fonts are asked for by.
private const val LetterShare = 0.88f

// What of the letters is drawn: the letters, the line around them, or the shadow of either.
private enum class Part { Letters, Border, Shadow, BorderShadow }

// Draws the lines of a styled subtitle into the place of the picture, with the pixels of the script scaled to it.
internal class AssPainter(
    private val scope: DrawScope,
    private val measurer: TextMeasurer,
    private val script: AssScript,
    private val picture: Rect,
    private val lift: Float,
) {
    private val across = picture.width / script.width
    private val down = picture.height / script.height

    // How far the lines with no place of their own have filled the bottom, the middle and the top, so two never cover each other.
    private val filled = FloatArray(3)

    fun draw(event: AssEvent, line: AssLine) {
        val first = line.runs.firstOrNull()?.look ?: return
        val clip = line.clip
        if (clip == null) return drawLine(event, line, first)
        val how = if (clip.outside) ClipOp.Difference else ClipOp.Intersect
        val box = clip.box
        if (box != null) {
            val from = placed(box.topLeft)
            val to = placed(box.bottomRight)
            scope.clipRect(from.x, from.y, to.x, to.y, how) { drawLine(event, line, first) }
        } else if (clip.shape != null) {
            val path = androidx.compose.ui.graphics.Path().apply {
                addPath(clip.shape.path)
                transform(
                    androidx.compose.ui.graphics.Matrix().apply {
                        translate(picture.left, picture.top)
                        scale(across, down)
                    },
                )
            }
            scope.clipPath(path, how) { drawLine(event, line, first) }
        }
    }

    private fun placed(at: Offset) = Offset(picture.left + at.x * across, picture.top + at.y * down)

    private fun drawLine(event: AssEvent, line: AssLine, look: AssLook) {
        val row = (line.align - 1) / 3
        val column = (line.align - 1) % 3
        val anchor = line.place?.let(::placed) ?: anchorOf(event, row, column)
        val pivot = line.turn?.let(::placed) ?: anchor
        val words = line.runs.filter { it.shape == null }
        if (words.any { it.text.isNotEmpty() }) {
            val room = if (line.wrap == 2 || line.place != null) {
                picture.width * 2
            } else {
                (script.width - event.left - event.right) * across
            }
            val sizes = Measured(words, column, (room / look.scaleX.coerceAtLeast(0.01f)).toInt().coerceAtLeast(1))
            val letters = sizes.of(Part.Letters)
            val size = Size(letters.size.width * look.scaleX, letters.size.height * look.scaleY)
            val corner = cornerOf(anchor, size, row, column)
            val y = if (line.place == null) stacked(corner.y, size.height, row) else corner.y
            scope.withTransform({
                rotate(-look.angle, pivot)
                translate(corner.x, y)
                scale(look.scaleX, look.scaleY, Offset.Zero)
            }) { sizes.draw(this, look, line.alpha) }
        }
        for (run in line.runs) {
            val shape = run.shape ?: continue
            val size = Size(shape.width * across * run.look.scaleX, shape.height * down * run.look.scaleY)
            val corner = cornerOf(anchor, size, row, column)
            scope.withTransform({
                rotate(-run.look.angle, pivot)
                translate(corner.x, corner.y)
                scale(across * run.look.scaleX, down * run.look.scaleY, Offset.Zero)
            }) { shape(shape, run.look, line.alpha) }
        }
    }

    private fun DrawScope.shape(shape: AssShape, look: AssLook, alpha: Float) {
        if (look.shadowX != 0f || look.shadowY != 0f) {
            withTransform({ translate(look.shadowX, look.shadowY) }) {
                drawPath(shape.path, Color(look.back), alpha)
            }
        }
        if (look.outline > 0f) {
            drawPath(shape.path, Color(look.border), alpha, Stroke(look.outline * 2, join = StrokeJoin.Round))
        }
        drawPath(shape.path, Color(look.fill), alpha, Fill)
    }

    // Where a line with no place of its own holds on to the picture, by its margins.
    private fun anchorOf(event: AssEvent, row: Int, column: Int): Offset {
        val x = when (column) {
            0 -> event.left.toFloat()
            1 -> (event.left + script.width - event.right) / 2f
            else -> (script.width - event.right).toFloat()
        }
        val y = when (row) {
            0 -> script.height - event.vertical - lift * script.height
            1 -> script.height / 2f
            else -> event.vertical.toFloat()
        }
        return placed(Offset(x, y))
    }

    private fun cornerOf(anchor: Offset, size: Size, row: Int, column: Int): Offset =
        Offset(anchor.x - size.width * column / 2, anchor.y - size.height * (2 - row) / 2)

    private fun stacked(y: Float, height: Float, row: Int): Float {
        val moved = if (row == 0) y - filled[row] else y + filled[row]
        filled[row] += height
        return moved
    }

    // The words of a line, measured once for each part of the letters that is drawn.
    private inner class Measured(private val runs: List<AssRun>, private val column: Int, private val room: Int) {
        private val line = with(scope) { (runs.maxOf { it.look.size } * down).toSp() }

        fun of(part: Part): TextLayoutResult = measurer.measure(
            buildAnnotatedString { for (run in runs) withStyle(spanOf(run.look, part)) { append(run.text) } },
            TextStyle(
                lineHeight = line,
                textAlign = listOf(TextAlign.Left, TextAlign.Center, TextAlign.Right)[column],
                lineBreak = LineBreak.Heading,
            ),
            constraints = Constraints(maxWidth = room),
        )

        private fun spanOf(look: AssLook, part: Part): SpanStyle {
            val color = when (part) {
                Part.Letters -> look.fill
                Part.Border -> look.border
                Part.Shadow, Part.BorderShadow -> look.back
            }
            val bordered = part == Part.Border || part == Part.BorderShadow
            return SpanStyle(
                color = Color(color),
                fontSize = with(scope) { (look.size * down * LetterShare).toSp() },
                fontWeight = if (look.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (look.italic) FontStyle.Italic else FontStyle.Normal,
                letterSpacing = with(scope) { (look.spacing * across).toSp() },
                textDecoration = TextDecoration.combine(
                    listOfNotNull(
                        TextDecoration.Underline.takeIf { look.underline },
                        TextDecoration.LineThrough.takeIf { look.strike },
                    ),
                ),
                drawStyle = if (bordered) Stroke(look.outline * 2 * down, join = StrokeJoin.Round) else Fill,
            )
        }

        fun draw(to: DrawScope, look: AssLook, alpha: Float) = with(to) {
            val bordered = look.outline > 0f
            val letters = of(Part.Letters)
            if (look.boxed) {
                val edge = look.outline * down
                drawRect(
                    Color(look.border),
                    Offset(-edge, -edge),
                    Size(letters.size.width + edge * 2, letters.size.height + edge * 2),
                    alpha,
                )
            } else {
                if (look.shadowX != 0f || look.shadowY != 0f) {
                    val away = Offset(look.shadowX * across, look.shadowY * down)
                    if (bordered) drawText(of(Part.BorderShadow), topLeft = away, alpha = alpha)
                    drawText(of(Part.Shadow), topLeft = away, alpha = alpha)
                }
                if (bordered) drawText(of(Part.Border), alpha = alpha)
            }
            drawText(letters, alpha = alpha)
        }
    }
}
