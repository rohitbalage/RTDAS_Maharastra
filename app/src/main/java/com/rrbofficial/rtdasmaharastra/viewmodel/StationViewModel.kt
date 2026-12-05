package com.rrbofficial.rtdasmaharastra.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rrbofficial.rtdasmaharastra.model.*
import com.rrbofficial.rtdasmaharastra.repository.StationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Group instruments by remote location, not by station name alone.
private fun StationData.districtKey() = districtId.ifBlank { "unknown" }
private fun StationData.locationKey() = districtKey() + "|" + locationId.ifBlank { stationName }

data class StationUiState(
    val projects: List<SelectionOption> = emptyList(),
    val types: List<SelectionOption> = emptyList(),
    val project: SelectionOption? = null,
    val type: SelectionOption? = null,
    val allStations: List<StationData> = emptyList(),
    val selectedDistricts: Set<String> = emptySet(),
    val selectedLocations: Set<String> = emptySet(),
    val fetchedAt: Long? = null,
    val busy: Boolean = false,
    val message: String = "",
    val error: String? = null
) {
    val districts get() = allStations.map { SelectionOption(it.districtKey(), it.districtName) }
        .distinctBy { it.id }.sortedBy { it.name }
    val locations get() = allStations.filter { it.districtKey() in selectedDistricts }
        .map { SelectionOption(it.locationKey(), "${it.stationName} (${it.districtName})") }
        .distinctBy { it.id }.sortedBy { it.name }
    val stations get() = allStations.filter {
        it.districtKey() in selectedDistricts && it.locationKey() in selectedLocations
    }
    val districtCount get() = stations.map { it.districtKey() }.distinct().size
}

class StationViewModel : ViewModel() {
    private val repository = StationRepository()
    private val state = MutableStateFlow(StationUiState())
    val uiState = state.asStateFlow()
    init { loadProjects() }

    private fun run(message: String, action: suspend () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = message, error = null) }
        viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.update { it.copy(error = e.message ?: "Request failed") } }
            finally { state.update { it.copy(busy = false) } }
        }
    }
    fun loadProjects() = run("Loading projects...") {
        val projects = repository.fetchProjects()
        state.value = StationUiState(projects = projects, busy = true)
    }
    fun selectProject(project: SelectionOption) {
        val s = state.value
        if (s.busy || project !in s.projects) return
        state.value = StationUiState(projects = s.projects, project = project)
        run("Loading station types...") {
            val types = repository.fetchStationTypes(project)
            state.update { it.copy(types = types) }
        }
    }
    fun selectType(type: SelectionOption) {
        val s = state.value
        if (s.busy || type !in s.types) return
        state.update { it.copy(type = type, allStations = emptyList(), selectedDistricts = emptySet(),
            selectedLocations = emptySet(), fetchedAt = null, error = null) }
        fetch()
    }
    fun selectDistricts(ids: Set<String>) {
        if (state.value.busy) return
        state.update { s ->
            val valid = ids.intersect(s.districts.map { it.id }.toSet())
            val previousLocations = s.locations.map { it.id }.toSet()
            val next = s.copy(selectedDistricts = valid)
            val available = next.locations.map { it.id }.toSet()
            // Preserve choices in retained districts; select stations in newly added districts.
            next.copy(selectedLocations = (s.selectedLocations.intersect(available)) + (available - previousLocations))
        }
    }
    fun selectLocations(ids: Set<String>) {
        if (state.value.busy) return
        state.update { s -> s.copy(selectedLocations = ids.intersect(s.locations.map { it.id }.toSet())) }
    }
    fun fetch() {
        val s = state.value
        if (s.busy) return
        if (s.projects.isEmpty()) { loadProjects(); return }
        val project = s.project ?: return
        if (s.types.isEmpty()) { selectProject(project); return }
        val type = s.type ?: return
        run("Loading districts and station measurements...") {
            val records = repository.fetchStations(project, type)
            state.update { old ->
                val next = old.copy(allStations = records, fetchedAt = System.currentTimeMillis())
                val districts = next.districts.map { it.id }.toSet()
                val allDistricts = old.fetchedAt == null || old.selectedDistricts == old.districts.map { it.id }.toSet()
                val filtered = next.copy(selectedDistricts = if (allDistricts) districts else old.selectedDistricts.intersect(districts))
                val locations = filtered.locations.map { it.id }.toSet()
                val allLocations = old.fetchedAt == null || old.selectedLocations == old.locations.map { it.id }.toSet()
                filtered.copy(selectedLocations = if (allLocations) locations else old.selectedLocations.intersect(locations))
            }
        }
    }
}
