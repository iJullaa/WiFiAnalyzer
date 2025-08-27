package com.example.wifianalyzer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wifi_measurements") // tabela w bazie danych
data class WifiDataPoint(
    @PrimaryKey(autoGenerate = true) // klucz glowny generowany automatycznie
    val id: Long = 0, // identyfikator pomiaru
    val timestamp: Long = System.currentTimeMillis(), // czas pomiaru
    val ssid: String?, // nazwa punktu dostepu sieciowego
    val rssi: Int, // sila sygnalu
    val linkSpeed: Int, // predkosc lacza
    val frequency: Int, // czestotliwosc
    val estimatedDistance: Double? // wyestymowana odleglosc
)