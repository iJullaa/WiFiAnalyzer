package com.example.wifianalyzer.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.wifianalyzer.data.WifiDataPoint


// Data Access Object
// definiuje metody za pomocą których aplikacja komunikuje się z tabela `wifi_measurements`,
// wstawianie, pobieranie i usuwanie
@Dao
interface WifiMeasurementDao {
    //wstawianie nowego pomiaru
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeasurement(measurement: WifiDataPoint)

    //pobieranie wszystkich pomiarów
    @Query("SELECT * FROM wifi_measurements ORDER BY timestamp DESC")
    fun getAllMeasurements(): LiveData<List<WifiDataPoint>>

    //usuwanie wszystkich pomiarów
    @Query("DELETE FROM wifi_measurements")
    suspend fun clearAllMeasurements()
}