package dev.x47dash

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import kotlin.math.roundToInt

/** Home screen widget with the estimated battery % and range. Refreshed after every ride and battery log. */
class BatteryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = manager.getAppWidgetIds(ComponentName(context, BatteryWidget::class.java))
            if (widgetIds.isEmpty()) return
            val estimate = runCatching { BatteryTracker.estimate(context, RideStore.loadAll(context)) }.getOrNull()
            val units = Units.of(context)
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val views = RemoteViews(context.packageName, R.layout.widget_battery).apply {
                setTextViewText(R.id.widget_bike, Bikes.current(context)?.name ?: APP_NAME)
                if (estimate == null) {
                    setTextViewText(R.id.widget_percent, "N/A")
                    setTextViewText(R.id.widget_range, "")
                    setTextViewText(R.id.widget_updated, "Log your battery % to start")
                } else {
                    setTextViewText(R.id.widget_percent, "~${estimate.percentNow.roundToInt()}%")
                    setTextViewText(R.id.widget_range, "~${units.distanceValue(estimate.rangeKm.toDouble()).roundToInt()} ${units.distanceUnit}")
                    setTextViewText(R.id.widget_updated, "Logged ${estimate.lastReading.percent}% on ${formatTime("d MMM", estimate.lastReading.atMillis)}")
                }
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            manager.updateAppWidget(widgetIds, views)
        }
    }
}
