package hu.gluko.teszt

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle

/** Shown when a widget is placed: whose values it should show. Skipped when there is only one choice. */
class WidgetConfig : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.get(this)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val people = Follow.people(this)
        val choices = ArrayList<Pair<String?, String>>()
        if (Settings.get(this).usesSensor) choices += null to I18n.x.ownSensor
        people.forEach { choices += it.channel to it.name }
        if (choices.size <= 1) { done(id, choices.firstOrNull()?.first); return }

        AlertDialog.Builder(this)
            .setTitle(I18n.x.widgetWhose)
            .setItems(choices.map { it.second }.toTypedArray()) { _, i -> done(id, choices[i].first) }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun done(id: Int, channel: String?) {
        GlukoWidget.setPerson(this, id, channel)
        GlukoWidget.update(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        finish()
    }
}
