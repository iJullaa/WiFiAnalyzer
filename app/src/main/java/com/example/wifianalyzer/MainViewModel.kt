package com.example.wifianalyzer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.wifianalyzer.data.WifiDataPoint
import com.example.wifianalyzer.db.AppDatabase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.LinkedList
import kotlin.math.pow
import kotlin.math.roundToInt


// ViewModel dla MainActivity zarzada logika pobierania i przetwarzania danych WiFi
// odpowiedzialny za interakcje z systemowymi serwisami WiFi i Connectivity
// estymacje odległosci zarzadzanie historia pomiarow oraz aktualizacje LiveData dla UI
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application // przechowanie referencji do obiektu aplikacji

    private val wifiManager =
        application.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager // prosba do systemu o uzyskanie dostepu do wifi, rzutuje na WifiManager, ktory ma wszystkie metody, a zapisuje to jako wifiManager
    private val connectivityManager =
        application.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager // prosba do systemu o uzyskanie dostepu do connectivity, rzutowanie na connectivityManager i zapis jako lokalna zmienna connectivityManager

    private val database =
        AppDatabase.getDatabase(application.applicationContext) // wywolanie metody bazy danych i przekazanie kontekstu aplikacji, zapisanie jako lokalna zmienna database
    private val wifiDao =
        database.wifiMeasurementDao() // z obiektu database wywolanie metody wifiMeasurementDao i zapisanie jako lokalna zmienna wifiDao

    private val _currentWifiData =
        MutableLiveData<WifiDataPoint?>() // ViewModel może tu wpisywać dane
    val currentWifiData: LiveData<WifiDataPoint?> = _currentWifiData // tylko do odczytu

    private val _minRssi = MutableLiveData<Int?>(null) // LiveData przechowujace min RSSI
    val minRssi: LiveData<Int?> = _minRssi // tylko do odczytu

    private val _maxRssi = MutableLiveData<Int?>(null)
    val maxRssi: LiveData<Int?> = _maxRssi

    private val _avgRssi = MutableLiveData<Double?>(null)
    val avgRssi: LiveData<Double?> = _avgRssi

    private var currentSsidForStats: String? = null // Przechowuje SSID aktualnie śledzonej sieci
    private val rssiHistoryForAvg = LinkedList<Int>() // historia RSSI do obliczania sredniej
    private val avgRssiWindowSize = 5 // ilosc pomiarow w oknie sredniej kroczacej

    val wifiHistory: LiveData<List<WifiDataPoint>> =
        wifiDao.getAllMeasurements() // LiveData przechowujace pelna historie wszystkich odczytow WiFi z bazy danych

    // lista wszystkich sieci WiFi wykrytych w otoczeniu wraz z ich danymi
    private val _scannedNetworks = MutableLiveData<List<ScanResultWrapper>>() // modyfikowalna
    val scannedNetworks: LiveData<List<ScanResultWrapper>> = _scannedNetworks // tylko do odczytu

    private val scannedNetworksRssiHistory =
        mutableMapOf<String, LinkedList<Int>>() // historia RSSI dla średniej kroczącej skanowanych sieci
    private val movingAvgWindowSize =
        3 // liczba pomiarow w oknie sredniej kroczacej dla skanowanych sieci

    private var activeConnectionRefreshJob: Job? =
        null // Job dla cyklicznego odświeżania aktywnego polazenia
    private var continuousScanAllJob: Job? =
        null  // Job dla cyklicznego skanowania wszystkich sieci
    private val refreshIntervalMs =
        10000L // interwal automatycznego odswiezania i skanowania w milisekundach

    // parametry modelu One-Slope
    // Moc nadawcza punktu dostępowego
    private val transmitPowerDbm = 20.0

    // L0 - Tłumienie odniesienia w odległości 1m dla pasma 2.4GHz
    private val l0At1Meter24GHz = 44.0

    // gamma - Indeks odległościowego zaniku mocy dla pasma 2.4GHz
    private val gamma24GHz = 2.8

    // L0 - Tłumienie odniesienia w odległości 1m dla pasma 5GHz
    private val l0At1Meter5GHz = 50.0

    // gamma - Indeks odległościowego zaniku mocy dla pasma 5GHz
    private val gamma5GHz = 3.5


    // klasa danych przechowujaca przetworzone informacje o zeskanowanej sieci WiFi
    // zawiera BSSID, SSID, RSSI, czestotliwosc, mozliwosci, estymowana odleglosc oraz srednia kroczaca RSSI
    data class ScanResultWrapper(
        val bssid: String,
        var ssid: String,
        val rssi: Int,
        val frequency: Int,
        val capabilities: String,
        val estimatedDistance: Double?,
        var movingAverageRssi: Double? = null
    )

    private var currentActiveNetwork: Network? =
        null // zmienna stanu, ktora pozwla ViewModel "pamietac" z czym jest polaczony

    private val networkCallback = object :
        ConnectivityManager.NetworkCallback() { // nasłuchuje nowe połączenie i jeśli się połączy z czymś nowym to odswieza dane
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            Log.d("NetworkCallback", "Wykryto nową dostępną sieć: $network")
            val networkCapabilities =
                connectivityManager.getNetworkCapabilities(network) // pobieranie informacji o połączeniu
            if (networkCapabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) { // jesli jest to WiFi
                Log.d(
                    "NetworkCallback",
                    "To jest Wi-Fi! Zapisuję sieć $network i od razu sprawdzam jej dane."
                )
                currentActiveNetwork = network
                refreshAndLogActiveConnectionData()
            }
        }

        override fun onLost(network: Network) {
            super.onLost(network) // super powoduje wywolanie metody z klasy nadrzędnej
            Log.d("NetworkCallback", "Sieć utracona: $network")
            if (network == currentActiveNetwork) {
                Log.d(
                    "NetworkCallback",
                    "onLost: Utracona sieć to nasza aktywna sieć. Wywołuję reset i czyszczenie LiveData."
                )
                currentActiveNetwork = null
                _currentWifiData.postValue(null)
                resetActiveConnectionStats()
            }
        }

        // ta funkcja odpowiada za utrzymanie aktualnych danych naszego polaczenia
        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            super.onCapabilitiesChanged(network, networkCapabilities)
            if (network == currentActiveNetwork && networkCapabilities.hasTransport(
                    NetworkCapabilities.TRANSPORT_WIFI
                )
            ) { // sprawdzamy czy to ta nasza siec i czy na pewno WIFI
                Log.d(
                    "NetworkCallback",
                    "Możliwości zmienione dla aktywnej sieci WiFi: $network. Uruchamiam odświeżanie."
                )
                refreshAndLogActiveConnectionData() // jesli tak to odswiez dane
            }
        }
    }

    // funkcja odbiorcza dla wynikow skanowania WiFi
    private val wifiScanReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission") // tlumienie dla ACCESS_FINE_LOCATION
        override fun onReceive(context: Context, intent: Intent) {
            Log.d(
                "WifiScanReceiver",
                "Otrzymano SCAN_RESULTS_AVAILABLE_ACTION. Akcja: ${intent.action}"
            )
            processScanResults()
        }
    }

    init {
        // dzieki temu monitorujemy stan polaczenia
        val networkRequest = NetworkRequest.Builder() // konstruktor NetworkRequest
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI) // interesuje sie tylko WiFi
            .build() // tworzenie obiektu NetworkRequest
        try { // wywolanie metody do zarejestrowania odbiorcy
            connectivityManager.registerNetworkCallback(networkRequest, networkCallback)
            Log.d("WifiViewModel", "NetworkCallback został zarejestrowany.")
        } catch (se: SecurityException) { // obsluga wyjatku
            Log.e(
                "WifiViewModel",
                "Błąd uprawnień (SecurityException) podczas rejestracji NetworkCallback: ${se.message}",
                se
            )
        }

        // odbiorca dla wynikow skanowania WiFi
        val intentFilter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        //try/catch chroni aplikacje przed awarja
        try {  // wywolanie metody do zarejestrowania odbiorcy
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // jesli API >= 33
                application.registerReceiver(
                    wifiScanReceiver,
                    intentFilter,
                    Context.RECEIVER_NOT_EXPORTED
                )
                // wywolanie metody do zarejestrowania odbiorcy, ale dla tych nowszych wersji jest dodatkowy parametr ten context.Rereceiver_not_exported
            } else {
                application.registerReceiver(
                    wifiScanReceiver,
                    intentFilter
                ) // wywolanie metody do zarejestrowania odbiorcy
            }
            Log.d("WifiViewModel", "Odbiornik skanowania WiFi został zarejestrowany.")
        } catch (e: Exception) {
            Log.e(
                "WifiViewModel",
                "Błąd podczas rejestracji odbiornika skanowania WiFi: ${e.message}"
            )
        }
    }


    // Wywoływana z Activity gdy uprawnienia lokalizacji zostaly przyznane i usluga lokalizacji jest wlaczona
    // uruchamia automatyczne odswiezanie danych aktywnego polaczenia oraz automatyczne skanowanie wszystkich sieci
    fun onPermissionsAndServiceGranted() {
        Log.d(
            "WifiViewModel",
            "Uprawnienia i usługa lokalizacji przyznane. Uruchamiam/odświeżam automatyczne aktualizacje."
        )
        val activeNetwork = connectivityManager.activeNetwork // Wymaga API 23+
        if (activeNetwork != null) {
            val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                currentActiveNetwork = activeNetwork
            }
        }
        refreshAndLogActiveConnectionData()
        startAutomaticActiveConnectionUpdates()
        startAutomaticContinuousScanning()
    }

    @SuppressLint("MissingPermission") // tlumienie dla ACCESS_FINE_LOCATION
    @Suppress("DEPRECATION")
    fun refreshAndLogActiveConnectionData() {

        // Najpierw sprawdzam, czy użytkownik dał nam pozwolenie na dostęp do lokalizacji.
        // Na nowszych Androidach (9+) bez tego nie dostaniemy info o Wi-Fi.
        val hasPermission = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val isNewerAndroid = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

        if (!hasPermission && isNewerAndroid) { //jesli nie ma pozwolenia czyscimy ekran
            _currentWifiData.postValue(null)
            resetActiveConnectionStats()
            Log.w(
                "WifiViewModel",
                "Brak uprawnień do lokalizacji na nowszym Androidzie. Przerywam."
            )
            return
        }

        var finalSsid: String = app.getString(R.string.unknown_ssid)
        var finalRssi: Int? = null
        var finalLinkSpeed: Int? = null
        var finalFrequency: Int? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && currentActiveNetwork != null) {
            Log.d("WifiViewModel", "Próbuję pobrać dane nową metodą (NetworkCapabilities)...")
            try {
                // Pytam system o "możliwości" naszej aktywnej sieci.
                val capabilities =
                    connectivityManager.getNetworkCapabilities(currentActiveNetwork!!)
                if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                    // jesli tue4 to wyciagamy dane
                    val wifiInfo = capabilities.transportInfo as? WifiInfo

                    // Sposób na zdobycie RSSI zmieniał się w czasie, więc musimy obsłużyć różne wersje.
                    val rssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        capabilities.signalStrength // Najnowszy, najlepszy sposób (Android 12+)
                    } else {
                        @Suppress("DEPRECATION")
                        wifiInfo?.rssi // Starszy sposób dla Androida 10 i 11
                    }

                    if (wifiInfo != null) {
                        @Suppress("DEPRECATION")
                        finalSsid =
                            wifiInfo.ssid?.takeIf { it != WifiManager.UNKNOWN_SSID && it.isNotBlank() }
                                ?.replace("\"", "") ?: app.getString(R.string.unknown_ssid)
                        @Suppress("DEPRECATION")
                        finalLinkSpeed = wifiInfo.linkSpeed
                        @Suppress("DEPRECATION")
                        finalFrequency = wifiInfo.frequency

                        // Czasem RSSI jest w `wifiInfo`, a nie w `capabilities`, więc sprawdzamy oba.
                        if (rssi != null) {
                            finalRssi = rssi
                        } else {
                            @Suppress("DEPRECATION")
                            finalRssi = wifiInfo.rssi
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("WifiViewModel", "Wystąpił błąd podczas używania nowego API: ${e.message}")
            }
        }

        if (finalRssi == null || finalSsid == app.getString(R.string.unknown_ssid)) {
            Log.d(
                "WifiViewModel",
                "Czegoś brakuje. Próbuję uzupełnić dane starą metodą (connectionInfo)..."
            )
            @Suppress("DEPRECATION")
            val legacyWifiInfo = wifiManager.connectionInfo

            // sprawdzam czy na pewno jestesmy polaczeni z siecia
            if (legacyWifiInfo != null && legacyWifiInfo.networkId != -1) {
                // Uzupełniam tylko te "pudełka", które wciąż są puste.
                // Operator `?:` "jeśli jest puste, to wstaw to".
                if (finalSsid == app.getString(R.string.unknown_ssid) || finalSsid.isEmpty()) {
                    @Suppress("DEPRECATION")
                    finalSsid =
                        legacyWifiInfo.ssid?.takeIf { it != WifiManager.UNKNOWN_SSID && it.isNotBlank() }
                            ?.replace("\"", "") ?: app.getString(R.string.unknown_ssid)
                }
                finalRssi = finalRssi ?: legacyWifiInfo.rssi
                finalLinkSpeed = finalLinkSpeed ?: legacyWifiInfo.linkSpeed
                finalFrequency = finalFrequency ?: legacyWifiInfo.frequency
            }
        }

        if (finalRssi != null && finalFrequency != null) {
            Log.d(
                "WifiViewModel",
                "Sukces! Zebrano wystarczająco danych. Przetwarzam i aktualizuję ekran."
            )
            updateActiveConnectionStats(finalSsid, finalRssi)

            // uśrednione RSSI, żeby odległość nie skakała jak szalona.
            val rssiForDistance = _avgRssi.value ?: finalRssi.toDouble()
            val estimatedDistance = estimateDistanceOneSlope(rssiForDistance, finalFrequency)

            // Tworzę finalny, czysty obiekt z danymi.
            val dataPoint = WifiDataPoint(
                ssid = finalSsid,
                rssi = finalRssi,
                linkSpeed = finalLinkSpeed ?: 0,
                frequency = finalFrequency,
                estimatedDistance = estimatedDistance
            )

            // gotowa LiveData, żeby interfejs je zobaczył.
            _currentWifiData.postValue(dataPoint)
            // kopia dla historii
            saveDataPointToHistory(dataPoint.copy(), "ActiveConnRefresh")
        } else {
            // Jeśli po wszystkich próbach nadal nic nie mam, to trudno.
            Log.w(
                "WifiViewModel",
                "Porażka. Nie udało się zebrać kluczowych danych. Czyszczę ekran."
            )
            // Informuję interfejs, żeby wyczyścił dane.
            _currentWifiData.postValue(null)
            resetActiveConnectionStats()
        }
    }

     // aktualizuje statystyki (Min, Max, Avg RSSI) dla aktualnie polaczonej sieci
     // newSsid SSID nowo odczytanej lub aktualnie polaczonej sieci
     // newRssi Aktualna wartosc RSSI tej sieci
    private fun updateActiveConnectionStats(newSsid: String?, newRssi: Int) {
        if (newSsid == null) {
            resetActiveConnectionStats(); return
        }
        if (currentSsidForStats != newSsid) { // Jesli zmienila się siec resetuj statystyki
            currentSsidForStats = newSsid
            _minRssi.postValue(newRssi)
            _maxRssi.postValue(newRssi)
            rssiHistoryForAvg.clear()
        } else { // ta sama siec aktualizuj Min i Max
            _minRssi.value?.let { currentMin -> if (newRssi < currentMin) _minRssi.postValue(newRssi) }
                ?: _minRssi.postValue(newRssi)
            _maxRssi.value?.let { currentMax -> if (newRssi > currentMax) _maxRssi.postValue(newRssi) }
                ?: _maxRssi.postValue(newRssi)
        }
        // dodaj do historii dla sredniej i oblicz nową srednia
        if (rssiHistoryForAvg.size >= avgRssiWindowSize) rssiHistoryForAvg.pollFirst()
        rssiHistoryForAvg.offerLast(newRssi)
        _avgRssi.postValue(if (rssiHistoryForAvg.isNotEmpty()) rssiHistoryForAvg.average() else null)
    }

    // resetuje statystyki Min, Max, Avg RSSI dla aktywnego polaczenia
    private fun resetActiveConnectionStats() {
        currentSsidForStats = null
        _minRssi.postValue(null)
        _maxRssi.postValue(null)
        _avgRssi.postValue(null)
        rssiHistoryForAvg.clear()
        Log.d("WifiViewModel", "Liczniki dla aktywnego połączenia wyzerowane.")
    }

    // dodaje od razu historie jak klikniemy odswiez
    fun addCurrentMeasurementToHistoryManually() {
        _currentWifiData.value?.let { currentData ->
            saveDataPointToHistory(currentData.copy(), "ManualRefresh")
        }
        refreshAndLogActiveConnectionData()
    }

    // dodaje do historii odczytany WifiDataPoint
    private fun saveDataPointToHistory(dataPoint: WifiDataPoint, source: String) {
        viewModelScope.launch {
            wifiDao.insertMeasurement(dataPoint)
            Log.d(
                "WifiViewModel",
                "Measurement from $source saved to DB: SSID=${dataPoint.ssid}, RSSI=${dataPoint.rssi}"
            )
        }
    }

    // funkcja do estymowania dystansu
    private fun estimateDistanceOneSlope(receivedRssi: Double, frequencyMHz: Int): Double? {
        if (receivedRssi == 0.0) return null

        val (l0, gamma) = when (frequencyMHz) {
            in 2400..2500 -> l0At1Meter24GHz to gamma24GHz // Pasmo 2.4 GHz
            in 5000..5900 -> l0At1Meter5GHz to gamma5GHz   // Pasmo 5 GHz
            else -> {
                Log.w(
                    "WifiViewModel",
                    "Niewspierana częstotliwość ($frequencyMHz MHz) do estymacji odległości. Używam domyślnych parametrów dla 2.4GHz."
                )
                l0At1Meter24GHz to gamma24GHz // Fallback na parametry 2.4GHz
            }
        }

        if (gamma == 0.0) { // zabezpieczenie przed dzieleniem przez zero
            Log.e(
                "WifiViewModel",
                "Współczynnik gamma (zaniku sygnału) jest równy zero dla częstotliwości $frequencyMHz, nie można oszacować odległości."
            )
            return null
        }

        // Wzor modelu One-Slope przeksztalcony do obliczenia odleglosci 'd':
        // d = 10 ^ ((P_tx - L0 - RSSI_rx) / (10 * gamma))
        // Gdzie P_tx to moc nadawcza, L0 to tlumienie na 1m, RSSI_rx to odebrana sila sygnalu
        val numerator = transmitPowerDbm - l0 - receivedRssi
        val exponent = numerator / (10 * gamma)
        val distance = 10.0.pow(exponent)

        return (distance * 10).roundToInt() / 10.0
    }

    // uruchamia cykliczne automatyczne aktualizowanie danych aktywnego polaczenia WiFi
    private fun startAutomaticActiveConnectionUpdates() {
        activeConnectionRefreshJob?.cancel() // sprawdzamy czy wczesniejsza petla nie jest wlaczona, jesli jest to ja wylaczamy
        activeConnectionRefreshJob = viewModelScope.launch {
            Log.d("WifiViewModel", "Start kurtyny")
            while (true) {
                refreshAndLogActiveConnectionData()
                delay(refreshIntervalMs)
            }
        }
        Log.d(
            "WifiViewModel",
            "Zaplanowano automatyczne aktualizacje aktywnego połączenia co $refreshIntervalMs ms."
        )
    }

    // zatrzymuje cykliczne automatyczne aktualizowanie danych aktywnego polaczenia WiFi
    private fun stopAutomaticActiveConnectionUpdates() {
        activeConnectionRefreshJob?.cancel()
        activeConnectionRefreshJob = null
    }

    //uruchamia cykliczne automatyczne skanowanie wszystkich sieci WiFi w poblizu
    private fun startAutomaticContinuousScanning() {
        continuousScanAllJob?.cancel()
        continuousScanAllJob = viewModelScope.launch {
            Log.d("WifiViewModel", "Start kurtyny")
            while (true) {
                if (ContextCompat.checkSelfPermission(
                        app,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(
                        app,
                        Manifest.permission.CHANGE_WIFI_STATE
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    if (wifiManager.isWifiEnabled) {
                        // Komentarz: WifiManager.startScan() jest deprecated od API 28.
                        // sluzy do cyklicznego inicjowania skanowania sieci
                        @Suppress("DEPRECATION")
                        val scanStarted = wifiManager.startScan()
                        if (!scanStarted) {
                            Log.w(
                                "WifiScan",
                                "Wywołanie startScan() zwróciło false. Skanowanie mogło zostać ograniczone przez system."
                            )
                        } else {
                            Log.w(
                                "WifiScan",
                                "Wi-Fi jest wyłączone, przerywam cykliczne skanowanie."
                            )
                        }
                    } else {
                        Log.w("WifiScan", "Brak uprawnień do cyklicznego skanowania sieci.")
                        _scannedNetworks.postValue(emptyList())
                    }
                } else {
                    Log.w("WifiScan", "Permissions missing for automatic continuous scanning.")
                }
                delay(refreshIntervalMs)
            }
        }
        Log.d("WifiViewModel", "Zaplanowano cykliczne skanowanie sieci co $refreshIntervalMs ms.")
    }

    // zatrzymuje cykliczne automatyczne skanowanie wszystkich sieci WiFi
    private fun stopAutomaticContinuousScanning() {
        continuousScanAllJob?.cancel(); continuousScanAllJob = null
    }

    @SuppressLint("MissingPermission")
    // funkcja do skanowania wszystkich sieci WiFi w poblizu
    private fun processScanResults() {
        if (!hasLocationPermission()) {
            _scannedNetworks.postValue(emptyList())
            return
        }

        try {
            // Pobieram surowe wyniki skanowania od menedżera Wi-Fi.
            @Suppress("DEPRECATION")
            val rawScanResults = wifiManager.scanResults
            Log.d("ProcessScan", "Odebrano ${rawScanResults.size} surowych wyników skanowania.")

            // Przetwarzam surowe wyniki na naszą własną, bardziej użyteczną formę.
            val processedNetworks = processAndWrapScanResults(rawScanResults)
            Log.d("ProcessScan", "Przetworzono na ${processedNetworks.size} użytecznych sieci.")

            // zeby interfejs ja zobaczyl
            _scannedNetworks.postValue(processedNetworks)

            saveScanResultsToHistory(processedNetworks)

        } catch (e: SecurityException) {
            // To się może zdarzyć, jeśli użytkownik odebrał uprawnienia w trakcie działania aplikacji.
            Log.e("ProcessScan", "Błąd uprawnień podczas przetwarzania wyników skanowania.", e)
            _scannedNetworks.postValue(emptyList())
        } catch (e: Exception) {
            // Łapie wszystkie inne, nieprzewidziane błędy, żeby aplikacja się nie zawiesiła.
            Log.e("ProcessScan", "Wystąpił nieoczekiwany błąd podczas przetwarzania wyników skanowania.", e)
            _scannedNetworks.postValue(emptyList())
        }
    }

    // funkcja pomocnicza, czy mamy uprawnienia do lokalizacji
    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    // funkcja pomocnicza do przetwarzania wyników skanowania
    private fun processAndWrapScanResults(results: List<android.net.wifi.ScanResult>): List<ScanResultWrapper> {
        return results.mapNotNull { scanResult ->
            // Ignorujemy wyniki bez adresu BSSID, bo są bezużyteczne.
            val bssid = scanResult.BSSID
            if (bssid.isNullOrEmpty()) return@mapNotNull null

            // Wyciągamy nazwę sieci (SSID), obsługując różne wersje Androida.
            val ssid = getSsidFromScanResult(scanResult)

            // Obliczamy średnią kroczącą RSSI, żeby sygnał był bardziej stabilny.
            val movingAvgRssi = calculateMovingAverageRssi(bssid, scanResult.level)

            // Estymujemy odległość na podstawie uśrednionego sygnału.
            val rssiForDistance = movingAvgRssi ?: scanResult.level.toDouble()
            val distance = estimateDistanceOneSlope(rssiForDistance, scanResult.frequency)

            // Tworzymy nasz finalny, "opakowany" obiekt.
            ScanResultWrapper(
                bssid = bssid,
                ssid = ssid,
                rssi = scanResult.level,
                frequency = scanResult.frequency,
                capabilities = scanResult.capabilities,
                estimatedDistance = distance,
                movingAverageRssi = movingAvgRssi
            )
        }
    }

   // funkcja pomocnicza do pobierania SSID z wyniku skanowania
    private fun getSsidFromScanResult(scanResult: android.net.wifi.ScanResult): String {
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            scanResult.wifiSsid?.toString() ?: app.getString(R.string.unknown_ssid)
        } else {
            scanResult.SSID ?: app.getString(R.string.unknown_ssid)
        }.ifEmpty { app.getString(R.string.hidden_ssid) }
    }

   // funkcja pomocnicza do obliczania uśrednionej RSSI
    private fun calculateMovingAverageRssi(bssid: String, newRssi: Int): Double? {
        val history = scannedNetworksRssiHistory.getOrPut(bssid) { LinkedList() }
        if (history.size >= movingAvgWindowSize) {
            history.pollFirst() // Usuń najstarszy pomiar
        }
        history.offerLast(newRssi) // Dodaj najnowszy pomiar
        return if (history.isNotEmpty()) history.average() else null
    }

    // funkcja pomocnicza do zapisywania wyników skanowania do historii
    private fun saveScanResultsToHistory(wrappedResults: List<ScanResultWrapper>) {
        viewModelScope.launch {
            wrappedResults.forEach { wrapper ->
                val dataPoint = WifiDataPoint(
                    ssid = wrapper.ssid,
                    rssi = wrapper.rssi,
                    linkSpeed = 0, // Skanowane sieci nie mają informacji o prędkości połączenia
                    frequency = wrapper.frequency,
                    estimatedDistance = wrapper.estimatedDistance
                )
                saveDataPointToHistory(dataPoint, "ScannedNetwork")
            }
        }
    }

    // usuwa wszystkie dane z bazy danych
    fun clearHistory() {
        viewModelScope.launch {
            wifiDao.clearAllMeasurements()
        }
    }

    // wywolywane, gdy ViewModel jest niszczony zatrzymuje kurtyny i wyrejestrowuje odbiorniki
    override fun onCleared() {
        super.onCleared() // wywolanie metody z nadklasy

        // zatrzymanie
        stopAutomaticActiveConnectionUpdates()
        stopAutomaticContinuousScanning()

        // czyszczenie dancyh historii
        scannedNetworksRssiHistory.clear()

        // Wyrejestruj słuchaczy, aby zapobiec wyciekom pamięci.
        connectivityManager.unregisterNetworkCallback(networkCallback)
        app.unregisterReceiver(wifiScanReceiver)
    }
}