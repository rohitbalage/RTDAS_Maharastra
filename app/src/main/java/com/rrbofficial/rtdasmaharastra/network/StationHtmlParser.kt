package com.rrbofficial.rtdasmaharastra.network

import com.rrbofficial.rtdasmaharastra.model.*
import org.jsoup.Jsoup

object StationHtmlParser {
    fun parseProjects(html: String): List<SelectionOption> {
        val select = Jsoup.parse(html).select("select").firstOrNull { s ->
            s.select("option").any { it.text().trim().equals("Godavari Lower", true) }
        } ?: error("Project dropdown not found")
        return select.select("option").mapNotNull {
            val id = it.attr("value").trim(); val name = it.text().trim()
            if (id.isBlank() || id == "0" || name.isBlank() || name.startsWith("Select", true)) null
            else SelectionOption(id, name)
        }.distinctBy { it.id }
    }

    fun parse(html: String, project: SelectionOption, type: SelectionOption,
              districts: Map<String, String>): List<StationData> {
        val doc = Jsoup.parse(html)
        val fields = doc.select("input[type=hidden][id]").associate { it.id() to it.attr("value").trim() }
        return doc.select("input[id^=contentString_][name=contentString]").mapNotNull { popup ->
            val index = popup.id().removePrefix("contentString_")
            fun field(name: String) = fields["${name}_$index"].orEmpty()
            if (field("project_id") != project.id || field("mst_station_type_id") != type.id) return@mapNotNull null
            val raw = popup.attr("value")
            val lines = raw.split(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE))
                .map { Jsoup.parseBodyFragment(it).text().trim() }.filter { it.isNotBlank() }
            val name = field("location_name").ifBlank { Jsoup.parseBodyFragment(raw).selectFirst("b")?.text() ?: "Unknown station $index" }
            val measurements = linkedMapOf<String, String>()
            var updated = field("lastUpdateList").ifBlank { "NA" }
            for (line in lines) {
                val sep = line.indexOf(':')
                if (sep < 0) continue
                val key = line.substring(0, sep).trim()
                val value = line.substring(sep + 1).trim().ifBlank { "NA" }
                if (key.equals("Updated On", true)) updated = value
                else if (key.isNotBlank()) {
                    var unique = key; var n = 2
                    while (measurements.containsKey(unique)) { unique = "$key ($n)"; n++ }
                    measurements[unique] = value
                }
            }
            val district = field("district_id")
            StationData(index, field("location_id"), name, project.id, project.name,
                type.id, type.name, district, districts[district] ?: "District ID: ${district.ifBlank { "NA" }}",
                updated, measurements, lines.joinToString("\n"))
        }.sortedWith(compareBy<StationData> { it.districtName }.thenBy { it.stationName })
    }
}
