package com.rrbofficial.rtdasmaharastra.utils

import android.content.Context
import com.rrbofficial.rtdasmaharastra.model.StationData
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ReportFormat(val extension: String, val mime: String) {
    PDF("pdf", "application/pdf"), EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
}
object ReportFiles {
    fun name(records: List<StationData>, format: ReportFormat): String {
        val first = records.first()
        val prefix = "${first.projectName}_${first.stationTypeName}".replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return "${prefix}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.${format.extension}"
    }
    fun write(records: List<StationData>, fetchedAt: Long, format: ReportFormat, out: OutputStream) {
        when (format) { ReportFormat.PDF -> PdfExporter.export(records,out,fetchedAt); ReportFormat.EXCEL -> ExcelExporter.export(records,out) }
    }
    fun createShareFile(context: Context, records: List<StationData>, fetchedAt: Long, format: ReportFormat): File {
        val root = File(context.cacheDir,"reports"); root.mkdirs()
        root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.deleteRecursively() }
        val dir = File(root,UUID.randomUUID().toString()); check(dir.mkdirs()) { "Cannot create report directory" }
        val file = File(dir,name(records,format))
        try { file.outputStream().use { write(records,fetchedAt,format,it) }; return file }
        catch (e: Exception) { dir.deleteRecursively(); throw e }
    }
}
