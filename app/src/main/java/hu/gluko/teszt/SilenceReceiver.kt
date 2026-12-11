package hu.gluko.teszt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** "Silence" button of an alarm notification, also called when the notification is swiped away. */
class SilenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val minutes = intent.getIntExtra(Alerts.EXTRA_SNOOZE, 0)
        if (minutes > 0) Alerts.snooze(context, minutes) else Alerts.silence()
        Alerts.ackSensorEnd(context)
    }
}
