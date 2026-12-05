package com.iiui.expiryguard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.iiui.expiryguard.R
import com.iiui.expiryguard.model.MonthlyCount

/**
 * Custom Canvas View rendering the 4-month consumption bar chart on the Statistics screen.
 * No third-party chart library is used; all bars, month labels, counts, and empty hints
 * scale dynamically to the view's measured bounds.
 */
class MonthlyBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_primary)
        style = Paint.Style.FILL
    }

    private val zeroTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_surface_variant)
        style = Paint.Style.FILL
    }

    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_divider)
        strokeWidth = 1.5f * density
    }

    private val valueTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_text_primary)
        textSize = 12f * scaledDensity
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private val monthTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_text_secondary)
        textSize = 12f * scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.eg_text_secondary)
        textSize = 13f * scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private val barPath = Path()
    private val barRect = RectF()
    private var entries: List<MonthlyCount> = emptyList()

    fun setData(monthlyCounts: List<MonthlyCount>) {
        entries = monthlyCounts
        val hasAny = monthlyCounts.any { it.count > 0 }
        contentDescription = if (!hasAny) {
            context.getString(R.string.cd_stats_chart_empty)
        } else {
            val summary = monthlyCounts.joinToString(", ") { "${it.label}: ${it.count}" }
            context.getString(R.string.cd_stats_chart_summary, summary)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (entries.isEmpty()) return

        val availLeft = paddingLeft.toFloat()
        val availRight = (width - paddingRight).toFloat()
        val availTop = paddingTop.toFloat()
        val availBottom = (height - paddingBottom).toFloat()
        val availWidth = (availRight - availLeft).coerceAtLeast(1f)
        val availHeight = (availBottom - availTop).coerceAtLeast(1f)

        val monthTextHeight = monthTextPaint.fontMetrics.let { it.descent - it.ascent }
        val valueTextHeight = valueTextPaint.fontMetrics.let { it.descent - it.ascent }
        val bottomLabelSpace = monthTextHeight + 10f * density
        val topValueSpace = valueTextHeight + 8f * density

        val baselineY = (availBottom - bottomLabelSpace).coerceAtLeast(availTop + topValueSpace + 12f * density)
        val maxBarHeight = (baselineY - availTop - topValueSpace).coerceAtLeast(16f * density)

        // Horizontal baseline beneath all 4 bars
        canvas.drawLine(availLeft, baselineY, availRight, baselineY, baselinePaint)

        val count = entries.size
        val slotWidth = availWidth / count
        val maxBarWidth = 46f * density
        val barWidth = (slotWidth * 0.56f).coerceAtMost(maxBarWidth)
        val topCornerRadius = 8f * density
        val radii = floatArrayOf(
            topCornerRadius, topCornerRadius,
            topCornerRadius, topCornerRadius,
            0f, 0f,
            0f, 0f
        )

        val maxValue = entries.maxOfOrNull { it.count } ?: 0
        val monthBaseline = baselineY + 6f * density - monthTextPaint.ascent()

        entries.forEachIndexed { index, entry ->
            val centerX = availLeft + slotWidth * (index + 0.5f)
            val left = centerX - barWidth / 2f
            val right = centerX + barWidth / 2f

            // Always draw real calendar month label beneath baseline
            canvas.drawText(entry.label, centerX, monthBaseline, monthTextPaint)

            if (entry.count > 0 && maxValue > 0) {
                val fraction = entry.count.toFloat() / maxValue.toFloat()
                val barHeight = (maxBarHeight * fraction).coerceAtLeast(10f * density)
                val top = baselineY - barHeight

                barRect.set(left, top, right, baselineY)
                barPath.reset()
                barPath.addRoundRect(barRect, radii, Path.Direction.CW)
                canvas.drawPath(barPath, barPaint)

                val valueBaseline = top - 5f * density - valueTextPaint.descent()
                canvas.drawText(entry.count.toString(), centerX, valueBaseline, valueTextPaint)
            } else {
                // Subtle zero-height pill marker on the baseline
                val zeroTop = baselineY - 4f * density
                barRect.set(left, zeroTop, right, baselineY)
                barPath.reset()
                barPath.addRoundRect(barRect, radii, Path.Direction.CW)
                canvas.drawPath(barPath, zeroTrackPaint)
            }
        }

        if (maxValue == 0) {
            val emptyY = availTop + (baselineY - availTop) * 0.45f
            canvas.drawText(
                context.getString(R.string.stats_chart_empty),
                (availLeft + availRight) / 2f,
                emptyY,
                emptyTextPaint
            )
        }
    }
}
