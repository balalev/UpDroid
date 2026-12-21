package com.balalev.updroid.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.balalev.updroid.MainActivity
import com.balalev.updroid.R
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.worker.UpdateCheckWorker
import java.text.DateFormat
import java.util.Date

class UpDroidWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                WidgetContent()
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        val fallback = RemoteViews(context.packageName, R.layout.widget_error_fallback)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    @Composable
    private fun WidgetContent() {
        val context = LocalContext.current
        val size = LocalSize.current
        val prefs = currentState<Preferences>()
        val updateCount = prefs[KEY_UPDATE_COUNT] ?: 0
        val topItemsRaw = prefs[KEY_TOP_ITEMS].orEmpty()
        val lastCheckedMillis = prefs[KEY_LAST_CHECKED] ?: 0L
        val isRefreshing = prefs[KEY_IS_REFRESHING] ?: false

        val topItems = topItemsRaw
            .split("\n")
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.split("|")
                WidgetUpdateRow(
                    name = parts.getOrElse(0) { line },
                    versionTransition = parts.getOrElse(1) { "" }
                )
            }

        val countLabel = when {
            isRefreshing -> context.getString(R.string.updates_checking)
            updateCount == 0 -> context.getString(R.string.updates_all_up_to_date)
            updateCount == 1 -> context.getString(R.string.updates_available_single)
            else -> context.getString(R.string.updates_available_count, updateCount)
        }

        val isCompactPill = size.height < 100.dp
        val isLargeList = size.height >= 180.dp && size.width >= 200.dp

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(24.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .clickable(actionStartActivity<MainActivity>())
                .padding(if (isCompactPill) 10.dp else 14.dp)
        ) {
            when {
                isCompactPill -> CompactPillLayout(
                    countLabel = countLabel,
                    updateCount = updateCount,
                    isRefreshing = isRefreshing,
                    showTitle = size.width >= 165.dp
                )
                isLargeList -> LargeListLayout(
                    countLabel = countLabel,
                    updateCount = updateCount,
                    topItems = topItems,
                    lastCheckedMillis = lastCheckedMillis,
                    isRefreshing = isRefreshing
                )
                else -> MediumCardLayout(
                    countLabel = countLabel,
                    updateCount = updateCount,
                    topItems = topItems,
                    lastCheckedMillis = lastCheckedMillis,
                    isRefreshing = isRefreshing,
                    isWide = size.width >= 200.dp
                )
            }
        }
    }

    @Composable
    private fun CompactPillLayout(
        countLabel: String,
        updateCount: Int,
        isRefreshing: Boolean,
        showTitle: Boolean
    ) {
        val context = LocalContext.current
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_updroid),
                contentDescription = context.getString(R.string.app_name),
                modifier = GlanceModifier.size(28.dp)
            )
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                if (showTitle) {
                    Text(
                        text = context.getString(R.string.app_name),
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                Text(
                    text = if (!showTitle && updateCount > 0) "$updateCount" else countLabel,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(6.dp))
            RefreshIconButton(isRefreshing = isRefreshing, compact = true)
        }
    }

    @Composable
    private fun MediumCardLayout(
        countLabel: String,
        updateCount: Int,
        topItems: List<WidgetUpdateRow>,
        lastCheckedMillis: Long,
        isRefreshing: Boolean,
        isWide: Boolean
    ) {
        val context = LocalContext.current
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_updroid),
                    contentDescription = context.getString(R.string.app_name),
                    modifier = GlanceModifier.size(26.dp)
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = context.getString(R.string.app_name),
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                RefreshIconButton(isRefreshing = isRefreshing, compact = false)
            }

            Spacer(GlanceModifier.height(8.dp))

            Text(
                text = countLabel,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )

            if (isWide && updateCount > 0 && topItems.isNotEmpty()) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = topItems.take(3).joinToString(" • ") { it.name },
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp
                    ),
                    maxLines = 1
                )
            }

            if (lastCheckedMillis > 0L) {
                Spacer(GlanceModifier.height(4.dp))
                val formatted = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(lastCheckedMillis))
                Text(
                    text = context.getString(R.string.widget_last_checked, formatted),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun LargeListLayout(
        countLabel: String,
        updateCount: Int,
        topItems: List<WidgetUpdateRow>,
        lastCheckedMillis: Long,
        isRefreshing: Boolean
    ) {
        val context = LocalContext.current
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_updroid),
                    contentDescription = context.getString(R.string.app_name),
                    modifier = GlanceModifier.size(28.dp)
                )
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = context.getString(R.string.app_name),
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = countLabel,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                RefreshIconButton(isRefreshing = isRefreshing, compact = false)
            }

            Spacer(GlanceModifier.height(10.dp))

            if (updateCount > 0 && topItems.isNotEmpty()) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .cornerRadius(16.dp)
                        .background(GlanceTheme.colors.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    topItems.take(4).forEachIndexed { idx, row ->
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.Vertical.CenterVertically
                        ) {
                            Text(
                                text = row.name,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSecondaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = GlanceModifier.defaultWeight(),
                                maxLines = 1
                            )
                            if (row.versionTransition.isNotBlank()) {
                                Spacer(GlanceModifier.width(6.dp))
                                Text(
                                    text = row.versionTransition,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                        if (idx < topItems.take(4).lastIndex) {
                            Spacer(GlanceModifier.height(2.dp))
                        }
                    }
                }
            } else {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .cornerRadius(16.dp)
                        .background(GlanceTheme.colors.secondaryContainer)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = context.getString(R.string.updates_empty_title),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSecondaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }

            if (lastCheckedMillis > 0L) {
                Spacer(GlanceModifier.height(6.dp))
                val formatted = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(lastCheckedMillis))
                Text(
                    text = context.getString(R.string.widget_last_checked, formatted),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun RefreshIconButton(
        isRefreshing: Boolean,
        compact: Boolean
    ) {
        val context = LocalContext.current
        Box(
            modifier = GlanceModifier
                .size(if (compact) 32.dp else 36.dp)
                .cornerRadius(18.dp)
                .background(GlanceTheme.colors.primaryContainer)
                .clickable(actionRunCallback<RefreshWidgetAction>()),
            contentAlignment = Alignment.Center
        ) {
            if (isRefreshing) {
                Text(
                    text = "…",
                    style = TextStyle(
                        color = GlanceTheme.colors.onPrimaryContainer,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            } else {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = context.getString(R.string.updates_refresh),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                    modifier = GlanceModifier.size(if (compact) 18.dp else 20.dp)
                )
            }
        }
    }

    private data class WidgetUpdateRow(
        val name: String,
        val versionTransition: String
    )

    companion object {
        val KEY_UPDATE_COUNT = intPreferencesKey("widget_update_count")
        val KEY_TOP_ITEMS = stringPreferencesKey("widget_top_items")
        val KEY_LAST_CHECKED = longPreferencesKey("widget_last_checked")
        val KEY_IS_REFRESHING = booleanPreferencesKey("widget_is_refreshing")
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[UpDroidWidget.KEY_IS_REFRESHING] = true
        }
        UpDroidWidget().update(context, glanceId)

        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "updroid_widget_manual_refresh",
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}

object UpDroidWidgetUpdater {
    /** Ends the refreshing state without touching the last known result. */
    suspend fun stopRefreshing(context: Context) {
        runCatching {
            for (glanceId in GlanceAppWidgetManager(context).getGlanceIds(UpDroidWidget::class.java)) {
                updateAppWidgetState(context, glanceId) { it[UpDroidWidget.KEY_IS_REFRESHING] = false }
                UpDroidWidget().update(context, glanceId)
            }
        }
    }

    suspend fun pushUpdates(context: Context, updates: List<AppUpdate>) {
        val manager = GlanceAppWidgetManager(context)
        val glanceIds = runCatching {
            manager.getGlanceIds(UpDroidWidget::class.java)
        }.getOrDefault(emptyList())
        if (glanceIds.isEmpty()) return

        val serializedItems = updates.take(5).joinToString("\n") { update ->
            "${update.appName}|${update.newVersionName}"
        }
        val now = System.currentTimeMillis()
        val widget = UpDroidWidget()

        for (glanceId in glanceIds) {
            updateAppWidgetState(context, glanceId) { prefs ->
                prefs[UpDroidWidget.KEY_UPDATE_COUNT] = updates.size
                prefs[UpDroidWidget.KEY_TOP_ITEMS] = serializedItems
                prefs[UpDroidWidget.KEY_LAST_CHECKED] = now
                prefs[UpDroidWidget.KEY_IS_REFRESHING] = false
            }
            widget.update(context, glanceId)
        }
    }
}
