package com.example.wifianalyzer.adapters

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.wifianalyzer.data.WifiDataPoint
import com.example.wifianalyzer.databinding.ItemWifiHistoryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


 // adapter dla RecyclerView ktory wyswietla liste historycznych pomiarow Wi-Fi
 // dziedziczy po `ListAdapter`
 // automatycznie obsluguje aktualizacje listy za pomoca `DiffUtil`.

class WifiHistoryAdapter : ListAdapter<WifiDataPoint, WifiHistoryAdapter.WifiHistoryViewHolder>(DiffCallback()) {

    // tworzy nowy ViewHolder dla pojedynczego elementu listy
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WifiHistoryViewHolder {
        val binding = ItemWifiHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return WifiHistoryViewHolder(binding)
    }

    // przypisuje dane do konkretnego elementu listy
    override fun onBindViewHolder(holder: WifiHistoryViewHolder, position: Int) {
        val item = getItem(position)
        holder.bind(item)
    }


    // ViewHolder dla pojedynczego elementu listy, ktory zawiera referencje do widokow
    inner class WifiHistoryViewHolder(private val binding: ItemWifiHistoryBinding) : RecyclerView.ViewHolder(binding.root) { // referencja do klasy zewnetrznej
        private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        @SuppressLint("SetTextI18n") // zeby schowac ze lacze staly tekst z dynamiczna wartoscia
        fun bind(wifiDataPoint: WifiDataPoint) {
            binding.tvHistoryTimestamp.text = dateFormat.format(Date(wifiDataPoint.timestamp))
            val distanceText = wifiDataPoint.estimatedDistance?.let { "%.1f m".format(it) } ?: "N/A"
            binding.tvHistoryDetails.text =
                "SSID: ${wifiDataPoint.ssid ?: "N/A"}, RSSI: ${wifiDataPoint.rssi}dBm, Dist: $distanceText, Link: ${wifiDataPoint.linkSpeed}Mbps, Freq: ${wifiDataPoint.frequency}MHz"
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<WifiDataPoint>() {
        override fun areItemsTheSame(oldItem: WifiDataPoint, newItem: WifiDataPoint): Boolean {
            return oldItem.timestamp == newItem.timestamp
        }

        override fun areContentsTheSame(oldItem: WifiDataPoint, newItem: WifiDataPoint): Boolean {
            return oldItem == newItem
        }
    }
}