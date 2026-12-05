package com.rrbofficial.rtdasmaharastra.repository

import com.rrbofficial.rtdasmaharastra.model.*
import com.rrbofficial.rtdasmaharastra.network.StationHtmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class StationRepository {
    private val base = "http://115.242.142.174:8080/NHPMH/public/"
    private val client = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
    private fun get(endpoint: String = "", params: Map<String, String> = emptyMap()): String {
        val url = (base + endpoint).toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val request = Request.Builder().url(url).apply {
            if (endpoint.isEmpty()) header("Accept", "text/html") else {
                header("Accept", "application/json"); header("X-Requested-With", "XMLHttpRequest")
            }
        }.build()
        return client.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            it.body?.string() ?: throw IOException("Empty response")
        }
    }
    private fun options(endpoint: String, params: Map<String, String>): List<SelectionOption> {
        val json = JSONObject(get(endpoint, params))
        val names = json.getJSONArray("step1"); val ids = json.getJSONArray("step2")
        require(names.length() == ids.length()) { "Invalid option response" }
        return (0 until ids.length()).mapNotNull { i ->
            val id = ids.optString(i).trim(); val name = names.optString(i).trim()
            if (id.isBlank() || name.isBlank() || id == "null" || id == "0" || name.startsWith("Select", true)) null else SelectionOption(id, name)
        }.distinctBy { it.id }
    }
    suspend fun fetchProjects() = withContext(Dispatchers.IO) {
        StationHtmlParser.parseProjects(get()).also { require(it.isNotEmpty()) { "No projects found" } }
    }
    suspend fun fetchStationTypes(project: SelectionOption) = withContext(Dispatchers.IO) {
        options("getStationType", mapOf("typeId" to project.id)).also { require(it.isNotEmpty()) { "No station types found" } }
    }
    suspend fun fetchStations(project: SelectionOption, type: SelectionOption) = withContext(Dispatchers.IO) {
        val districts = try {
            options("getDistrict", mapOf("proId" to project.id, "stationId" to type.id)).associate { it.id to it.name }
        } catch (e: IOException) { emptyMap() } catch (e: org.json.JSONException) { emptyMap() } catch (e: IllegalArgumentException) { emptyMap() }
        StationHtmlParser.parse(get(), project, type, districts).also { require(it.isNotEmpty()) { "No matching station records found" } }
    }
}
