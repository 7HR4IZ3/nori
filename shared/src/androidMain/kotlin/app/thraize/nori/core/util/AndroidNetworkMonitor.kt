package app.thraize.nori.core.util

import android.content.Context
import android.net.ConnectivityManager

class AndroidNetworkMonitor(private val context: Context) : NetworkMonitor {
    override fun isMetered(): Boolean = try {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        manager.isActiveNetworkMetered
    } catch (e: Exception) {
        true
    }
}
