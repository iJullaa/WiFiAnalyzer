package com.example.wifianalyzer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.wifianalyzer.adapters.ScannedNetworksAdapter
import com.example.wifianalyzer.adapters.WifiHistoryAdapter
import com.example.wifianalyzer.data.WifiDataPoint
import com.example.wifianalyzer.databinding.ActivityMainBinding
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel
    private lateinit var historyAdapter: WifiHistoryAdapter
    private lateinit var scannedNetworksAdapter: ScannedNetworksAdapter

    private val requestPermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
            if (fineLocationGranted) {
                Log.d("MainActivity", "ACCESS_FINE_LOCATION permission granted by user (callback).")
                checkLocationServiceAndProceed()
            } else {
                if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    Log.w("MainActivity", "Permission permanently denied. Showing 'go to settings' dialog.")
                    showGoToSettingsDialog()
                } else {
                    Log.w("MainActivity", "Permission denied, but not permanently.")
                    Toast.makeText(this, "Skanowanie Wi-Fi wymaga uprawnień do lokalizacji.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val locationSettingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            Log.d("MainActivity", "Returned from location settings. Re-checking service.")
            checkLocationServiceAndProceed()
        }

    private val appSettingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            Log.d("MainActivity", "Returned from app settings. Re-checking permissions.")
            checkPermissionsAndLocationService()
        }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        setupRecyclerView()
        setupChart()
        setupObservers()
        setupClickListeners()

        // Sprawdzamy uprawnienia tylko raz, przy tworzeniu aktywności.
        checkPermissionsAndLocationService()
        Log.d("MainActivity", "onCreate completed.")
    }

    // ustawienie recycler view i adaptera dla historii pomiarow oraz skanowanych sieci
    private fun setupRecyclerView() {
        historyAdapter = WifiHistoryAdapter()
        binding.rvHistory.apply {
            adapter = this@MainActivity.historyAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
        }
        scannedNetworksAdapter = ScannedNetworksAdapter()
        binding.rvScannedNetworks.apply {
            adapter = this@MainActivity.scannedNetworksAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
        }
        binding.rvHistory.visibility = View.GONE
        binding.tvEmptyHistoryMessage.visibility = View.VISIBLE
        binding.rvScannedNetworks.visibility = View.GONE
        binding.tvEmptyScannedMessage.visibility = View.VISIBLE
        Log.d("MainActivity", "RecyclerViews setup.")
    }

    // ustawienie wykresu RSSI
    private fun setupChart() {
        binding.lineChartRssi.apply {
            description.isEnabled = false
            setTouchEnabled(true)
            isDragEnabled = true
            setScaleEnabled(true)
            setPinchZoom(true)
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            xAxis.granularity = 1f
            xAxis.setDrawGridLines(false)
            axisLeft.setDrawGridLines(true)
            axisRight.isEnabled = false
            legend.isEnabled = true
            data = LineData()
            invalidate()
        }
    }

    // ustawienie obserwatorow LiveData
    private fun setupObservers() {
        viewModel.currentWifiData.observe(this) { dataPoint ->
            if (dataPoint != null) {
                binding.tvSsid.text = getString(R.string.current_connection_ssid, dataPoint.ssid ?: "Brak połączenia")
                binding.tvRssi.text = getString(R.string.current_connection_rssi, dataPoint.rssi)
                binding.tvLinkSpeed.text = getString(R.string.current_connection_link_speed, dataPoint.linkSpeed)
                binding.tvFrequency.text = getString(R.string.current_connection_frequency, dataPoint.frequency)
                binding.tvDistance.text = dataPoint.estimatedDistance?.let { getString(R.string.current_connection_distance, String.format(Locale.US, "%.1f", it)) }
                    ?: getString(R.string.current_connection_distance_na)
            } else {
                binding.tvSsid.text = getString(R.string.label_ssid_default)
                binding.tvRssi.text = getString(R.string.label_rssi_default)
                binding.tvLinkSpeed.text = getString(R.string.label_link_speed_default)
                binding.tvFrequency.text = getString(R.string.label_frequency_default)
                binding.tvDistance.text = getString(R.string.current_connection_distance_na)
            }
            viewModel.wifiHistory.value?.let { updateChart(it) }
        }
        viewModel.minRssi.observe(this) { min ->
            binding.tvMinRssi.text = min?.let { getString(R.string.current_connection_min_rssi, it) }
                ?: getString(R.string.current_connection_min_rssi_na)
        }
        viewModel.maxRssi.observe(this) { max ->
            binding.tvMaxRssi.text = max?.let { getString(R.string.current_connection_max_rssi, it) }
                ?: getString(R.string.current_connection_max_rssi_na)
        }
        viewModel.avgRssi.observe(this) { avg ->
            binding.tvAvgRssi.text = avg?.let { getString(R.string.current_connection_avg_rssi, it) }
                ?: getString(R.string.current_connection_avg_rssi_na)
        }
        viewModel.wifiHistory.observe(this) { historyList ->
            historyAdapter.submitList(historyList.reversed())
            val isHistoryEmpty = historyList.isNullOrEmpty()
            binding.rvHistory.visibility = if (isHistoryEmpty) View.GONE else View.VISIBLE
            binding.tvEmptyHistoryMessage.visibility = if (isHistoryEmpty) View.VISIBLE else View.GONE
            updateChart(historyList)
        }
        viewModel.scannedNetworks.observe(this) { scannedList ->
            scannedNetworksAdapter.submitList(scannedList)
            val isScannedListEmpty = scannedList.isNullOrEmpty()
            binding.rvScannedNetworks.visibility = if (isScannedListEmpty) View.GONE else View.VISIBLE
            binding.tvEmptyScannedMessage.visibility = if (isScannedListEmpty) View.VISIBLE else View.GONE
        }
    }

    // aktualizacja wykresu RSSI
    private fun updateChart(history: List<WifiDataPoint>) {
        if (!::viewModel.isInitialized) return
        val currentSsidConnected = viewModel.currentWifiData.value?.ssid
        val dataForChart = if (currentSsidConnected != null) {
            history.filter { it.ssid == currentSsidConnected }
        } else { emptyList() }

        if (dataForChart.isEmpty()) {
            binding.lineChartRssi.clear()
            binding.lineChartRssi.invalidate()
            return
        }
        val entries = ArrayList<Entry>()
        val relevantHistory = dataForChart.takeLast(50)
        relevantHistory.forEachIndexed { index, dataPoint ->
            entries.add(Entry(index.toFloat(), dataPoint.rssi.toFloat()))
        }
        if (entries.isEmpty()) {
            binding.lineChartRssi.clear()
            binding.lineChartRssi.invalidate()
            return
        }
        val dataSetLabel = currentSsidConnected?.let { getString(R.string.chart_rssi_label, it) } ?: getString(R.string.chart_rssi_label_na)
        val dataSet = LineDataSet(entries, dataSetLabel)
        dataSet.color = Color.MAGENTA
        dataSet.valueTextColor = Color.DKGRAY
        dataSet.setCircleColor(Color.MAGENTA)
        dataSet.circleRadius = 2f
        dataSet.setDrawCircleHole(false)
        dataSet.lineWidth = 1.5f
        dataSet.setDrawValues(false)
        val dataSets = ArrayList<ILineDataSet>()
        dataSets.add(dataSet)
        binding.lineChartRssi.data = LineData(dataSets)
        binding.lineChartRssi.notifyDataSetChanged()
        binding.lineChartRssi.invalidate()
    }

    // ustawienie listenerow dla przyciskow
    private fun setupClickListeners() {
        // przycisk sprawdza uprawmoemoa
        binding.btnRefresh.setOnClickListener {
            Log.d("MainActivity", "Refresh button clicked.")
            // Sprawdź, czy mamy uprawnienia, zanim wykonasz akcję
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                // Jeśli tak, wykonaj normalną operację
                viewModel.addCurrentMeasurementToHistoryManually()
            } else {
                // jesli nie wywolujemy znowu okno
                Log.i("MainActivity", "Permisja nie nadana. Kliknij button.")
                checkPermissionsAndLocationService()
            }
        }
        binding.btnClearHistory.setOnClickListener {
            viewModel.clearHistory()
            Toast.makeText(this, getString(R.string.history_cleared), Toast.LENGTH_SHORT).show()
        }
        Log.d("MainActivity", "Click listeners setup.")
    }

    // sprawdzanie czy lokalizacja jest wlaczona
    private fun isLocationServiceEnabled(): Boolean {
        val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    // jesli lokalizacja wylaczona to wyswietlamy dialog
    private fun showEnableLocationDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.enable_location_service_title))
            .setMessage(getString(R.string.enable_location_service_message))
            .setPositiveButton(getString(R.string.settings_button)) { _, _ ->
                val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                locationSettingsLauncher.launch(intent)
            }
            .setNegativeButton(getString(R.string.cancel_button)) { dialog, _ ->
                Toast.makeText(this, getString(R.string.location_service_disabled_message), Toast.LENGTH_LONG).show()
                dialog.dismiss()
            }
            .setCancelable(false)
            .show()
    }

    // jesli nie mamy uprawnien to wyswietlamy dialog
    private fun showGoToSettingsDialog() {
        AlertDialog.Builder(this)
            .setTitle("Wymagane uprawnienie do lokalizacji")
            .setMessage("Aplikacja potrzebuje dostępu do lokalizacji, aby skanować sieci Wi-Fi. Funkcja ta jest niezbędna do działania aplikacji. Proszę przyznać uprawnienie w ustawieniach.")
            .setPositiveButton("Ustawienia") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                val uri = Uri.fromParts("package", packageName, null)
                intent.data = uri
                appSettingsLauncher.launch(intent)
            }
            .setNegativeButton("Anuluj") { dialog, _ ->
                dialog.dismiss()
                Toast.makeText(this, "Skanowanie Wi-Fi wymaga uprawnień do lokalizacji.", Toast.LENGTH_LONG).show()
            }
            .setCancelable(false)
            .show()
    }

    // sprawdzanie czy mamy uprawnienia do lokalizacji
    private fun checkPermissionsAndLocationService() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Log.d("MainActivity", "ACCESS_FINE_LOCATION nadana")
            checkLocationServiceAndProceed()
        } else {
            Log.i("MainActivity", "Prosba o permisje ACCESS_FINE_LOCATION")
            requestPermissionsLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    // jesli mamy uprawnienia to sprawdzamy czy lokalizacja jest wlaczona
    private fun checkLocationServiceAndProceed() {
        if (isLocationServiceEnabled()) {
            Log.d("MainActivity", "Lokalizacja jest włączona.")
            viewModel.onPermissionsAndServiceGranted()
        } else {
            Log.w("MainActivity", "Lokalizacja jest wyłączona, ale permisja nadana.")
            showEnableLocationDialog()
        }
    }

    // metody okreslone przez interfejs zyciowy
    override fun onResume() {
        super.onResume()
        Log.d("MainActivity", "onResume.")
    }

    override fun onPause() {
        super.onPause()
        Log.d("MainActivity", "onPause.")
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("MainActivity", "onDestroy.")
    }
}