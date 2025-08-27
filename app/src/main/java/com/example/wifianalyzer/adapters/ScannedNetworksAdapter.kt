package com.example.wifianalyzer.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.wifianalyzer.MainViewModel
import com.example.wifianalyzer.R
import com.example.wifianalyzer.databinding.ItemScannedNetworkBinding


//Adapter dla RecyclerView ktory wyswietla liste zeskanowanych sieci Wi-Fi
class ScannedNetworksAdapter : ListAdapter<MainViewModel.ScanResultWrapper, ScannedNetworksAdapter.ScannedNetworkViewHolder>(ScanDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ScannedNetworkViewHolder {
        val binding = ItemScannedNetworkBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ScannedNetworkViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ScannedNetworkViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ScannedNetworkViewHolder(private val binding: ItemScannedNetworkBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: MainViewModel.ScanResultWrapper) {
            binding.tvScannedSsid.text = item.ssid

            val context = binding.root.context

            val distanceText = item.estimatedDistance?.let {
                context.getString(R.string.scanned_network_distance, String.format(java.util.Locale.US, "%.1f", it))
            } ?: context.getString(R.string.scanned_network_distance_na)

            val currentRssiText = context.getString(R.string.scanned_network_rssi, item.rssi)

            val movingAvgRssiText = item.movingAverageRssi?.let {
                context.getString(R.string.scanned_network_avg_rssi, String.format(java.util.Locale.US, "%.1f", it))
            } ?: ""

            binding.tvScannedDetails.text = context.getString(
                R.string.scanned_network_details_format,
                currentRssiText,
                movingAvgRssiText,
                item.frequency.toString(),
                distanceText
            ).trim().replace("  ", " ")

            itemView.contentDescription = context.getString(R.string.scanned_network_content_description, item.ssid, binding.tvScannedDetails.text)
        }
    }

    class ScanDiffCallback : DiffUtil.ItemCallback<MainViewModel.ScanResultWrapper>() {
        override fun areItemsTheSame(oldItem: MainViewModel.ScanResultWrapper, newItem: MainViewModel.ScanResultWrapper): Boolean {
            return oldItem.bssid == newItem.bssid
        }

        override fun areContentsTheSame(oldItem: MainViewModel.ScanResultWrapper, newItem: MainViewModel.ScanResultWrapper): Boolean {
            return oldItem == newItem
        }
    }
}