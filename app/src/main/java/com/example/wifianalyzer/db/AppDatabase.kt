package com.example.wifianalyzer.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.wifianalyzer.data.WifiDataPoint

 // Glowna klasa bazy danych
 // entities lista wszystkich encji (klas danych mapowanych na tabele)
 // version Numer wersji schematu bazy danych
 // exportSchema Określa, czy schemat bazy danych ma być eksportowany do pliku JSON

@Database(entities = [WifiDataPoint::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wifiMeasurementDao(): WifiMeasurementDao

    companion object {

         // Przechowuje jedyną instancję bazy danych.
         // Adnotacja @Volatile zapewnia ze zapisy do tej zmiennej sa natychmiast
         // widoczne dla wszystkich innych wątków co jest kluczowe dla bezpieczeństwa wątkowego yes yes

        @Volatile
        private var INSTANCE: AppDatabase? = null

        //Metoda do pobierania instancji bazy danych.
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "wifi_analyzer_db"
                )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}