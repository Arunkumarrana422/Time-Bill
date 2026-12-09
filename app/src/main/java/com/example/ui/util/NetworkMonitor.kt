package com.example.ui.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * Fast and accurate internet reachability probe.
 * When a SIM card has no recharge / active data pack, cellular carriers typically:
 * 1. Drop TCP packets (timeout)
 * 2. Or intercept HTTP requests and redirect (HTTP 302/301) to a recharge portal page.
 *
 * By calling Google's generate_204 endpoint with instanceFollowRedirects = false,
 * an uncharged SIM will return 302 (redirect to recharge portal) or fail/timeout,
 * correctly identifying that there is NO active internet data pack!
 */
suspend fun checkActualInternetAccess(): Boolean = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://connectivitycheck.gstatic.com/generate_204")
        val connection = url.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 2000
        connection.readTimeout = 2000
        connection.requestMethod = "GET"
        connection.useCaches = false
        val responseCode = connection.responseCode
        connection.disconnect()
        // HTTP 204 No Content is only returned when real, open internet with active data is accessible
        if (responseCode == 204) {
            return@withContext true
        }
    } catch (e: Exception) {
        // Fallback to secondary probe
    }

    try {
        // Secondary backup check using raw socket to Google DNS (8.8.8.8:53)
        Socket().use { socket ->
            socket.connect(InetSocketAddress("8.8.8.8", 53), 1800)
            true
        }
    } catch (e: Exception) {
        false
    }
}

/**
 * Check initial network status based on Android OS capabilities.
 * NET_CAPABILITY_VALIDATED is false when a SIM has no data balance / recharge.
 */
fun isInitialNetworkConnected(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    return hasInternet && isValidated
}

/**
 * Checks if real active internet data is working (handles uncharged SIMs, captive portals).
 */
suspend fun isRealInternetWithDataWorking(context: Context): Boolean {
    if (!isInitialNetworkConnected(context)) return false
    return checkActualInternetAccess()
}

/**
 * Observes network connectivity with real-time active data verification.
 * In addition to listening to OS NetworkCallbacks, it probes actual internet data
 * access (to detect zero balance / uncharged SIMs / captive recharge portals).
 */
fun observeNetworkConnectivity(context: Context): Flow<Boolean> = callbackFlow {
    val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun hasBasicCapabilities(network: Network? = connectivityManager.activeNetwork): Boolean {
        if (network == null) return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return hasInternet && isValidated
    }

    var lastReportedRealInternet: Boolean? = null

    // Launch probe worker to verify actual data pack
    fun scheduleVerification() {
        launch(Dispatchers.IO) {
            val hasBasic = hasBasicCapabilities()
            if (!hasBasic) {
                if (lastReportedRealInternet != false) {
                    lastReportedRealInternet = false
                    trySend(false)
                }
                return@launch
            }
            // Basic capability is present, now verify real data
            val hasActualData = checkActualInternetAccess()
            if (lastReportedRealInternet != hasActualData) {
                lastReportedRealInternet = hasActualData
                trySend(hasActualData)
            }
        }
    }

    // Initial check
    val initialBasic = hasBasicCapabilities()
    trySend(initialBasic)
    scheduleVerification()

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scheduleVerification()
        }

        override fun onLost(network: Network) {
            lastReportedRealInternet = false
            trySend(false)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (!hasInternet || !isValidated) {
                lastReportedRealInternet = false
                trySend(false)
            } else {
                scheduleVerification()
            }
        }
    }

    val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()

    try {
        connectivityManager.registerNetworkCallback(request, callback)
    } catch (e: Exception) {
        // Fallback if permission or system issue
    }

    // Periodic heartbeat probe every 12 seconds to instantly detect when data pack expires
    val heartbeatJob = launch(Dispatchers.IO) {
        while (isActive) {
            delay(12000L)
            scheduleVerification()
        }
    }

    awaitClose {
        heartbeatJob.cancel()
        try {
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (e: Exception) {
            // ignore
        }
    }
}.distinctUntilChanged()
