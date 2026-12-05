package com.rrbofficial.rtdasmaharastra.model

data class StationData(
    val recordIndex: String, val locationId: String, val stationName: String,
    val projectId: String, val projectName: String, val stationTypeId: String,
    val stationTypeName: String, val districtId: String, val districtName: String,
    val updatedOn: String, val measurements: Map<String, String>, val rawData: String
)
