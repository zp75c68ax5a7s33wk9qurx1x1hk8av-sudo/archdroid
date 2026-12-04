package com.archlinux.arm.apps

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.archlinux.arm.system.DeviceInfoHelper

class WifiManagerAppView(
    context: Context,
    private val onRequestPerms: () -> Unit
) : LinearLayout(context) {

    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val statusCardTv: TextView
    private val scanListContainer: LinearLayout
    private var activeNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var receiverRegistered = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            updateConnectionInfo()
            renderScanResults()
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#11171D"))

        statusCardTv = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            setTextColor(Color.parseColor("#E6EDF3"))
            setBackgroundColor(Color.parseColor("#18222C"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        addView(statusCardTv)

        val btnRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setBackgroundColor(Color.parseColor("#141B22"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        fun makeBtn(label: String, bg: String, onClick: () -> Unit): TextView = TextView(context).apply {
            text = label
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor(bg))
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { onClick() }
        }

        btnRow.addView(makeBtn("Scan Wi-Fi", "#1793D1") { startWifiScan() })
        btnRow.addView(makeBtn("Android Wi-Fi Panel", "#232E39") { openSystemWifiPanel() })
        btnRow.addView(makeBtn("Unpair", "#442326") { disconnectSpecifier() })
        addView(btnRow)

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        scanListContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(10))
        }
        scroll.addView(scanListContainer)
        addView(scroll)

        try {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(scanReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Throwable) {
        }

        updateConnectionInfo()
        startWifiScan()
    }

    fun cleanup() {
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(scanReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        disconnectSpecifier()
    }

    @SuppressLint("MissingPermission")
    private fun updateConnectionInfo() {
        val enabled = try { wifiManager.isWifiEnabled } catch (_: Throwable) { false }
        val info = try { wifiManager.connectionInfo } catch (_: Throwable) { null }
        val ssid = DeviceInfoHelper.getWifiSsid(context)
        val ip = DeviceInfoHelper.getLocalIpAddress()
        val speed = info?.linkSpeed ?: -1
        val freq = info?.frequency ?: -1
        val rssi = info?.rssi ?: -127
        statusCardTv.text = buildString {
            append("NetworkManager (wlan0) — ${if (enabled) "UP" else "DOWN"}\n")
            append("Connected : $ssid\n")
            append("IPv4      : $ip\n")
            append("Signal    : $rssi dBm  |  Speed: ${if (speed > 0) "$speed Mbps" else "--"}  |  ${if (freq > 0) "$freq MHz" else "--"}")
        }
    }

    private fun hasWifiScanPerm(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val nearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else true
        return fine || nearby
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun startWifiScan() {
        updateConnectionInfo()
        if (!hasWifiScanPerm()) {
            scanListContainer.removeAllViews()
            val msg = TextView(context).apply {
                text = "Location / Nearby Wi-Fi permission is required by Android to scan nearby Wi-Fi networks.\nTap here to grant permissions."
                setTextColor(Color.parseColor("#D29922"))
                setPadding(dp(12), dp(14), dp(12), dp(14))
                setBackgroundColor(Color.parseColor("#1B242E"))
                setOnClickListener { onRequestPerms() }
            }
            scanListContainer.addView(msg)
            return
        }
        try {
            wifiManager.startScan()
        } catch (_: Throwable) {
        }
        renderScanResults()
    }

    @SuppressLint("MissingPermission")
    private fun renderScanResults() {
        scanListContainer.removeAllViews()
        val results = try {
            wifiManager.scanResults
                .filter { !it.SSID.isNullOrBlank() }
                .distinctBy { it.SSID }
                .sortedByDescending { it.level }
        } catch (_: Throwable) {
            emptyList<ScanResult>()
        }

        if (results.isEmpty()) {
            val emptyTv = TextView(context).apply {
                text = "No Wi-Fi networks found yet.\nMake sure Wi-Fi & Location are turned ON, then tap 'Scan Wi-Fi' or use 'Android Wi-Fi Panel'."
                setTextColor(Color.parseColor("#8B949E"))
                setPadding(dp(10), dp(14), dp(10), dp(14))
            }
            scanListContainer.addView(emptyTv)
            return
        }

        for (sr in results) {
            val sec = when {
                sr.capabilities.contains("WPA3") -> "WPA3"
                sr.capabilities.contains("WPA2") -> "WPA2"
                sr.capabilities.contains("WPA") -> "WPA"
                sr.capabilities.contains("WEP") -> "WEP"
                else -> "OPEN"
            }
            val bars = WifiManager.calculateSignalLevel(sr.level, 5)
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#161D24"))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(4)
                }
            }
            val col = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            val ssidTv = TextView(context).apply {
                text = sr.SSID
                textSize = 13.5f
                setTextColor(Color.parseColor("#E6EDF3"))
            }
            val subTv = TextView(context).apply {
                text = "$sec  •  ${sr.frequency} MHz  •  ${sr.level} dBm  •  Signal $bars/4"
                textSize = 11f
                setTextColor(Color.parseColor("#8B949E"))
            }
            col.addView(ssidTv)
            col.addView(subTv)

            val pairBtn = TextView(context).apply {
                text = "Pair"
                textSize = 11.5f
                setTextColor(Color.parseColor("#33CCFF"))
                setBackgroundColor(Color.parseColor("#1F2C38"))
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }

            row.addView(col)
            row.addView(pairBtn)
            row.setOnClickListener { promptConnect(sr.SSID, sec) }
            scanListContainer.addView(row)
        }
    }

    private fun promptConnect(ssid: String, sec: String) {
        if (sec == "OPEN") {
            connectToWifi(ssid, null)
            return
        }
        val et = EditText(context).apply {
            hint = "Wi-Fi Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(context)
            .setTitle("Pair with $ssid ($sec)")
            .setView(et)
            .setPositiveButton("Connect") { _, _ ->
                val pass = et.text?.toString().orEmpty()
                connectToWifi(ssid, pass)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun connectToWifi(ssid: String, password: String?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                disconnectSpecifier()
                val specBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
                if (!password.isNullOrEmpty()) {
                    specBuilder.setWpa2Passphrase(password)
                }
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .setNetworkSpecifier(specBuilder.build())
                    .build()

                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        connectivityManager.bindProcessToNetwork(network)
                        post {
                            updateConnectionInfo()
                            Toast.makeText(context, "Paired with $ssid", Toast.LENGTH_SHORT).show()
                        }
                    }

                    override fun onUnavailable() {
                        post {
                            Toast.makeText(context, "Connection cancelled or failed for $ssid", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                activeNetworkCallback = cb
                connectivityManager.requestNetwork(request, cb)

                // Also add suggestion for persistent OS-managed Wi-Fi
                val sugBuilder = WifiNetworkSuggestion.Builder().setSsid(ssid)
                if (!password.isNullOrEmpty()) sugBuilder.setWpa2Passphrase(password)
                wifiManager.addNetworkSuggestions(listOf(sugBuilder.build()))
            } catch (t: Throwable) {
                Toast.makeText(context, "Wi-Fi pair error: ${t.message}", Toast.LENGTH_LONG).show()
            }
        } else {
            try {
                val conf = WifiConfiguration().apply {
                    SSID = "\"$ssid\""
                    if (password.isNullOrEmpty()) {
                        allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                    } else {
                        preSharedKey = "\"$password\""
                    }
                }
                val netId = wifiManager.addNetwork(conf)
                if (netId != -1) {
                    wifiManager.disconnect()
                    wifiManager.enableNetwork(netId, true)
                    wifiManager.reconnect()
                    Toast.makeText(context, "Connecting to $ssid...", Toast.LENGTH_SHORT).show()
                } else {
                    openSystemWifiPanel()
                }
            } catch (_: Throwable) {
                openSystemWifiPanel()
            }
        }
    }

    private fun disconnectSpecifier() {
        activeNetworkCallback?.let {
            try {
                connectivityManager.bindProcessToNetwork(null)
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Throwable) {
            }
            activeNetworkCallback = null
        }
    }

    private fun openSystemWifiPanel() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
