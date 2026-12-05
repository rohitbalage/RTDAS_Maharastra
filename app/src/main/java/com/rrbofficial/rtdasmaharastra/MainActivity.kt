package com.rrbofficial.rtdasmaharastra

import androidx.appcompat.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.rrbofficial.rtdasmaharastra.databinding.ActivityMainBinding
import com.rrbofficial.rtdasmaharastra.model.SelectionOption
import com.rrbofficial.rtdasmaharastra.utils.*
import com.rrbofficial.rtdasmaharastra.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val vm: StationViewModel by viewModels()
    private var exporting = false
    private var picking = false
    private var projects = emptyList<SelectionOption>()
    private var types = emptyList<SelectionOption>()
    private val pdfPicker = registerForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.PDF.mime)) { onPicked(it, ReportFormat.PDF) }
    private val excelPicker = registerForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.EXCEL.mime)) { onPicked(it, ReportFormat.EXCEL) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        picking = savedInstanceState?.getBoolean("picking") ?: false
        WindowCompat.getInsetsController(window,binding.root).apply { isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()); v.setPadding(bars.left,bars.top,bars.right,bars.bottom); insets
        }
        binding.dropdownProject.setOnItemClickListener { parent,_,position,_ ->
            (parent.getItemAtPosition(position) as? SelectionOption)?.let(vm::selectProject)
        }
        binding.dropdownStationType.setOnItemClickListener { parent,_,position,_ ->
            (parent.getItemAtPosition(position) as? SelectionOption)?.let(vm::selectType)
        }
        binding.btnFetchData.setOnClickListener { vm.fetch() }
        binding.btnSelectDistricts.setOnClickListener {
            val s = vm.uiState.value
            showMultiSelect("Select districts", s.districts, s.selectedDistricts, vm::selectDistricts)
        }
        binding.btnSelectLocations.setOnClickListener {
            val s = vm.uiState.value
            showMultiSelect("Select remote stations", s.locations, s.selectedLocations, vm::selectLocations)
        }
        binding.btnExportPdf.setOnClickListener { save(ReportFormat.PDF) }
        binding.btnExportExcel.setOnClickListener { save(ReportFormat.EXCEL) }
        binding.btnSharePdf.setOnClickListener { share(ReportFormat.PDF) }
        binding.btnShareExcel.setOnClickListener { share(ReportFormat.EXCEL) }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.uiState.collect { render(it) } } }
        render(vm.uiState.value)
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("picking",picking); super.onSaveInstanceState(outState) }
    private fun ready(s: StationUiState = vm.uiState.value) = !s.busy && !exporting && !picking && s.stations.isNotEmpty()
    private fun render(s: StationUiState) {
        if (projects != s.projects) {
            projects = s.projects
            binding.dropdownProject.setAdapter(ArrayAdapter(this,android.R.layout.simple_dropdown_item_1line,projects))
        }
        if (types != s.types) {
            types = s.types
            binding.dropdownStationType.setAdapter(ArrayAdapter(this,android.R.layout.simple_dropdown_item_1line,types))
        }
        binding.dropdownProject.setText(s.project?.name.orEmpty(),false)
        binding.dropdownStationType.setText(s.type?.name.orEmpty(),false)
        val idle = !s.busy && !exporting && !picking
        binding.projectInputLayout.isEnabled = idle && projects.isNotEmpty()
        binding.stationTypeInputLayout.isEnabled = idle && types.isNotEmpty()
        binding.btnSelectDistricts.isEnabled = idle && s.districts.isNotEmpty()
        binding.btnSelectLocations.isEnabled = idle && s.locations.isNotEmpty()
        binding.btnSelectDistricts.text = "Districts: ${s.selectedDistricts.size} / ${s.districts.size} selected"
        binding.btnSelectLocations.text = "Remote stations: ${s.selectedLocations.size} / ${s.locations.size} selected"
        binding.tvStationCount.text = s.stations.size.toString()
        binding.tvDistrictCount.text = s.districtCount.toString()
        binding.progressBar.isVisible = s.busy || exporting
        val retry = projects.isEmpty() || (s.project != null && types.isEmpty())
        binding.btnFetchData.isEnabled = idle && (retry || s.type != null)
        binding.btnFetchData.text = when { s.busy -> s.message; projects.isEmpty() -> "Retry loading projects"; retry -> "Retry loading station types"; s.type != null -> if (s.fetchedAt == null) "Fetch ${s.type.name} Data" else "Refresh ${s.type.name} Data"; else -> "Fetch Station Data" }
        listOf(binding.btnExportPdf,binding.btnExportExcel,binding.btnSharePdf,binding.btnShareExcel).forEach { it.isEnabled = ready(s); it.alpha = if (ready(s)) 1f else .45f }
        binding.tvStatus.text = when {
            exporting -> "Generating report..."
            picking -> "Choose where to save the file."
            s.busy -> s.message
            s.error != null -> "Error: ${s.error}" + if (s.stations.isNotEmpty()) "\nPrevious snapshot is still available." else ""
            s.stations.isNotEmpty() -> "${s.stations.size} records across ${s.districtCount} districts." + if (s.stations.any { it.districtName.startsWith("District ID:") }) "\nSome district names are unavailable." else ""
            s.project == null -> "Select a project."
            s.type == null -> "Select a station type."
            s.allStations.isNotEmpty() -> "Select at least one district and remote station to export."
            else -> "Tap Fetch to load measurements."
        }
        binding.tvLastUpdated.text = s.fetchedAt?.let { "Fetched: " + SimpleDateFormat("dd MMM yyyy HH:mm:ss z",Locale.getDefault()).format(Date(it)) } ?: "Data not fetched yet"
        binding.tvPreview.text = if (s.stations.isEmpty()) "No station data available." else s.stations.take(5).joinToString("\n\n--------------------\n\n") { st ->
            buildString { appendLine(st.stationName); appendLine("District: ${st.districtName}"); appendLine("Project: ${st.projectName} | ${st.stationTypeName}"); st.measurements.forEach { (k,v) -> appendLine("$k: $v") }; append("Updated On: ${st.updatedOn}") }
        } + "\n\nShowing ${minOf(5,s.stations.size)} of ${s.stations.size} records. Reports include only selected station records."
    }
    private fun showMultiSelect(title: String, options: List<SelectionOption>, selected: Set<String>, apply: (Set<String>) -> Unit) {
        if (options.isEmpty()) return
        val checked = BooleanArray(options.size) { options[it].id in selected }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(options.map { it.name }.toTypedArray(), checked) { _, index, value -> checked[index] = value }
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Select all", null)
            .setPositiveButton("Apply") { _, _ -> apply(options.indices.filter { checked[it] }.map { options[it].id }.toSet()) }
            .create()
        dialog.setOnShowListener {
            val toggle = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            fun updateLabel() { toggle.text = if (checked.all { it }) "Clear all" else "Select all" }
            updateLabel()
            toggle.setOnClickListener {
                val value = !checked.all { it }
                checked.indices.forEach { i -> checked[i] = value; dialog.listView.setItemChecked(i, value) }
                updateLabel()
            }
            dialog.listView.setOnItemClickListener { _, _, position, _ ->
                checked[position] = dialog.listView.isItemChecked(position)
                updateLabel()
            }
        }
        dialog.show()
    }
    private fun save(format: ReportFormat) {
        if (!ready()) return
        val name = ReportFiles.name(vm.uiState.value.stations,format)
        picking = true; render(vm.uiState.value)
        try { if (format == ReportFormat.PDF) pdfPicker.launch(name) else excelPicker.launch(name) }
        catch (e: Exception) { picking = false; render(vm.uiState.value); toast(e.message ?: "File picker unavailable") }
    }
    private fun onPicked(uri: Uri?, format: ReportFormat) {
        picking = false
        if (uri == null) { render(vm.uiState.value); return }
        generate { s ->
            withContext(Dispatchers.IO) {
                val out = contentResolver.openOutputStream(uri,"wt") ?: throw IOException("Cannot open destination")
                out.use { ReportFiles.write(s.stations,s.fetchedAt ?: System.currentTimeMillis(),format,it) }
            }
            toast("Report saved successfully")
        }
    }
    private fun share(format: ReportFormat) = generate { s ->
        val file = withContext(Dispatchers.IO) { ReportFiles.createShareFile(applicationContext,s.stations,s.fetchedAt ?: System.currentTimeMillis(),format) }
        val uri = FileProvider.getUriForFile(this,"$packageName.fileprovider",file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mime
            putExtra(Intent.EXTRA_STREAM,uri)
            putExtra(Intent.EXTRA_SUBJECT,file.nameWithoutExtension)
            clipData = ClipData.newRawUri(file.name,uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent,"Share ${format.name} report"))
    }
    private fun generate(action: suspend (StationUiState) -> Unit) {
        val snapshot = vm.uiState.value
        if (!ready(snapshot)) { render(snapshot); toast("Fetch station data first"); return }
        exporting = true; render(snapshot)
        lifecycleScope.launch {
            try { action(snapshot) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { toast("Report failed: ${e.message}") }
            finally { exporting = false; render(vm.uiState.value) }
        }
    }
    private fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_LONG).show()
}
