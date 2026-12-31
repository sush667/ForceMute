package de.kalle.silentcore

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

class ForceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ForceWidget::class.java))
            if (ids.isEmpty()) return
            val store = SilentCoreStore(context)
            val active = store.isActive()
            val state = if (active) ("Restore") else ("Mute")
            val intent = Intent(context, MuteGuard::class.java).setAction(MuteGuard.TILE).putExtra("target", !active)
            val action = PendingIntent.getForegroundService(context, 91, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val views = RemoteViews(context.packageName, R.layout.force_widget)
            views.setImageViewResource(R.id.toggle, if (active) R.drawable.sound_off else R.drawable.sound_on)
            views.setContentDescription(R.id.toggle, "ForceMute · $state")
            views.setOnClickPendingIntent(R.id.toggle, action)
            manager.updateAppWidget(ids, views)
        }
    }
}
