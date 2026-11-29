package hu.gluko.teszt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the live connection after the phone restarts or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Settings.get(context) // applies the chosen language
        val store = SensorStore.get(context)
        try { FollowService.start(context) } catch (e: Exception) { AppLog.e("követés újraindítás után", e) }
        if (Settings.get(context).usesSensor && store.liveWanted && store.streamingEnabled) {
            AppLog.init(context)
            AppLog.i("Újraindítás után: élő kapcsolat indítása (${intent.action})")
            try {
                BleService.start(context)
            } catch (e: Exception) {
                AppLog.e("indítás újraindítás után", e)
            }
        }
    }
}
