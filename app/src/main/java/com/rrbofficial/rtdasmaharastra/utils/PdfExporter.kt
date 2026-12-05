package com.rrbofficial.rtdasmaharastra.utils

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import com.rrbofficial.rtdasmaharastra.model.StationData
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExporter {
    fun export(stations: List<StationData>, outputStream: OutputStream, fetchedAt: Long) {
        require(stations.isNotEmpty())
        val doc = PdfDocument()
        val blue = Color.rgb(18,76,128)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val date = SimpleDateFormat("dd MMM yyyy HH:mm:ss z", Locale.getDefault()).format(Date(fetchedAt))
        var number = 0
        val title = "${stations.first().projectName} - ${stations.first().stationTypeName}"
        fun start(): PdfDocument.Page {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595,842,++number).create())
            val c = page.canvas
            paint.color = blue; c.drawRect(0f,0f,595f,100f,paint)
            paint.color = Color.WHITE; paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = 20f
            c.drawText("RTDAS Maharashtra",30f,29f,paint)
            paint.textSize = 14f; c.drawText(title,30f,50f,paint)
            paint.typeface = Typeface.DEFAULT; paint.textSize = 10f
            c.drawText("Records: ${stations.size} | Fetched: $date",30f,75f,paint)
            paint.color = Color.GRAY; paint.textSize = 9f
            c.drawText("Source: Maharashtra RTDAS | NA = Not available | Page $number",30f,822f,paint)
            return page
        }
        var page = start(); var y = 120f
        fun next() { doc.finishPage(page); page = start(); y = 120f }
        fun line(text: String, bold: Boolean = false, continuation: String? = null) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = if (bold) blue else Color.DKGRAY; textSize = if (bold) 14f else 11f; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            val layout = StaticLayout.Builder.obtain(text,0,text.length,tp,535).setIncludePad(false).build()
            // Render individual wrapped lines to avoid clipping even very long values.
            for (i in 0 until layout.lineCount) {
                val height = (layout.getLineBottom(i) - layout.getLineTop(i)).toFloat()
                if (y + height > 795f) {
                    next()
                    if (continuation != null) {
                        paint.color = blue; paint.textSize = 11f; paint.typeface = Typeface.DEFAULT_BOLD
                        page.canvas.drawText("$continuation (continued)",30f,y + 12f,paint); y += 22f
                    }
                }
                page.canvas.save(); page.canvas.clipRect(30f,y,565f,y+height)
                page.canvas.translate(30f,y-layout.getLineTop(i)); layout.draw(page.canvas); page.canvas.restore(); y += height
            }
            y += 5f
        }
        try {
            stations.forEachIndexed { i, s ->
                if (y + 120 > 795f) next()
                line("${i+1}. ${s.stationName}", true)
                line("District: ${s.districtName} | Location ID: ${s.locationId}", continuation = s.stationName)
                if (s.measurements.isEmpty()) line("No measurements available", continuation = s.stationName)
                s.measurements.forEach { (k,v) -> line("$k: $v", continuation = s.stationName) }
                line("Updated On: ${s.updatedOn}", continuation = s.stationName)
                y += 10f
            }
            doc.finishPage(page); doc.writeTo(outputStream)
        } finally { doc.close() }
    }
}
