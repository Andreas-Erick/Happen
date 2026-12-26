package com.happen.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.widget.RemoteViews
import com.happen.app.data.today
import com.happen.app.domain.Nutrient
import com.happen.app.ui.Accent
import com.happen.app.ui.formatNumber
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Calories left today, the bite bar and a button to add Food. */
class HappenWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        (context.applicationContext as HappenApp).scope.launch { try { refresh(context) } finally { pending.finish() } }
    }

    companion object {
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HappenWidget::class.java))
            if (ids.isEmpty()) return
            val repo = (context.applicationContext as HappenApp).repository
            val entries = repo.dao.entries(today()).first().mapNotNull { it.nutrients[Nutrient.KCAL] }
            val target = repo.dao.target(today()).first()?.kcal
            val accent = Accent.of(repo.store.settings.first().accent)
            val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val color = (if (dark) accent.dark else accent.light).toInt()
            val eaten = entries.sum()
            val left = (target ?: 0) - eaten
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(R.id.number, formatNumber(if (target == null) eaten else abs(left), context.resources.configuration.locales[0], 0))
            views.setTextViewText(R.id.label, context.getString(if (target == null) R.string.kcal_eaten else if (left >= 0) R.string.kcal_left else R.string.kcal_over))
            views.setImageViewBitmap(R.id.bar, bar(entries, target?.toFloat() ?: 0f, color, context.getColor(R.color.widget_well), context.getColor(R.color.widget_ink)))
            views.setInt(R.id.add, "setColorFilter", color)
            views.setOnClickPendingIntent(R.id.root, open(context, null))
            views.setOnClickPendingIntent(R.id.add, open(context, MainActivity.ACTION_ADD))
            manager.updateAppWidget(ids, views)
        }

        private fun open(context: Context, action: String?) = PendingIntent.getActivity(
            context, if (action == null) 0 else 1,
            Intent(context, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun bar(entries: List<Float>, target: Float, color: Int, well: Int, ink: Int): Bitmap {
            val w = 800f; val h = 110f
            val bitmap = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val eaten = entries.sum()
            val scale = maxOf(eaten, target).takeIf { it > 0 } ?: return bitmap
            var x = 0f
            paint.color = well
            entries.forEach { e -> val s = w * e / scale; if (s > 5) canvas.drawRoundRect(x, 0f, x + s - 5, h, 16f, 16f, paint); x += s }
            if (eaten < target) {
                val path = Path().apply { addRoundRect(x, 0f, w, h, 30f, 30f, Path.Direction.CW) }
                val r = h / 6
                if (eaten > 0) path.op(Path().apply { repeat(3) { addCircle(x, r + it * 2 * r, r * 1.12f, Path.Direction.CW) } }, Path.Op.DIFFERENCE)
                paint.color = color
                canvas.drawPath(path, paint)
            }
            if (eaten > target && target > 0) {
                paint.color = ink
                val mark = w * target / eaten
                canvas.drawRoundRect(mark - 4, 0f, mark + 4, h, 4f, 4f, paint)
            }
            return bitmap
        }
    }
}
