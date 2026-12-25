package com.massbim.massvoid.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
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
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.suspendRunCatching
import com.massbim.massvoid.shortcuts.MassVoidShortcutAction
import com.massbim.massvoid.shortcuts.MassVoidShortcutRouter

private object WidgetColors {
    val Surface = ColorProvider(
        day = Color(0xFFF8FAFC),
        night = Color(0xFF0F172A),
    )
    val CardSurface = ColorProvider(
        day = Color(0xFFE2E8F0),
        night = Color(0xFF1E293B),
    )
    val Primary = ColorProvider(
        day = Color(0xFF3B5BFD),
        night = Color(0xFF8FA8FF),
    )
    val OnPrimary = ColorProvider(
        day = Color(0xFFFFFFFF),
        night = Color(0xFF0B153D),
    )
    val SecondaryContainer = ColorProvider(
        day = Color(0xFFD1FAE5),
        night = Color(0xFF064E3B),
    )
    val OnSecondaryContainer = ColorProvider(
        day = Color(0xFF065F46),
        night = Color(0xFFA7F3D0),
    )
    val OnSurface = ColorProvider(
        day = Color(0xFF0F172A),
        night = Color(0xFFF8FAFC),
    )
    val OnSurfaceVariant = ColorProvider(
        day = Color(0xFF475569),
        night = Color(0xFF94A3B8),
    )
    val TrackBackground = ColorProvider(
        day = Color(0xFFCBD5E1),
        night = Color(0xFF334155),
    )
}

/**
 * Widget Home Screen Mass Void berbasis Jetpack Glance 1.2.0.
 * Menggunakan tata letak murni vektor dan teks tanpa alokasi bitmap besar
 * agar sepenuhnya patuh terhadap batas memori widget Android 17.
 */
class MassVoidStorageWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            COMPACT_SIZE,
            MEDIUM_SIZE,
            EXPANDED_SIZE,
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetSnapshotLoader.loadSnapshot(context)
        provideContent {
            val _revision = currentState(WIDGET_REVISION_KEY)
            StorageWidgetContent(snapshot = snapshot)
        }
    }

    @Composable
    private fun StorageWidgetContent(snapshot: MassVoidWidgetSnapshot) {
        val context = LocalContext.current
        val widgetSize = LocalSize.current
        val showExtendedDetails = widgetSize.height >= EXPANDED_SIZE.height
        val showDualActions = widgetSize.width >= MEDIUM_SIZE.width

        val auditIntent = MassVoidShortcutRouter.buildInternalActivityIntent(
            context = context,
            destination = MassVoidShortcutAction.OPEN_AUDIT,
        )
        val cacheIntent = MassVoidShortcutRouter.buildInternalActivityIntent(
            context = context,
            destination = MassVoidShortcutAction.OPEN_CACHE_CLEANER,
        )

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetColors.Surface)
                .cornerRadius(20.dp)
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Header + tombol refresh ringan
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .background(WidgetColors.Primary)
                        .cornerRadius(8.dp)
                        .clickable(actionStartActivity(auditIntent)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_notification),
                        contentDescription = context.getString(R.string.app_name),
                        colorFilter = ColorFilter.tint(WidgetColors.OnPrimary),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity(auditIntent)),
                ) {
                    Text(
                        text = context.getString(R.string.app_name),
                        style = TextStyle(
                            color = WidgetColors.OnSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = context.getString(R.string.widget_storage_percent_used, snapshot.usedPercent),
                        style = TextStyle(
                            color = WidgetColors.OnSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }

                Box(
                    modifier = GlanceModifier
                        .size(48.dp)
                        .clickable(actionRunCallback<RefreshStorageWidgetAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(32.dp)
                            .background(WidgetColors.CardSurface)
                            .cornerRadius(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_refresh),
                            contentDescription = context.getString(R.string.widget_refresh_desc),
                            colorFilter = ColorFilter.tint(WidgetColors.OnSurface),
                            modifier = GlanceModifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(10.dp))

            // Metrik kapasitas tersedia (SI desimal)
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity(auditIntent)),
            ) {
                Text(
                    text = context.getString(R.string.widget_storage_free_value, snapshot.freeDisplay),
                    style = TextStyle(
                        color = WidgetColors.OnSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                LinearProgressIndicator(
                    progress = snapshot.usedFraction,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .cornerRadius(3.dp),
                    color = WidgetColors.Primary,
                    backgroundColor = WidgetColors.TrackBackground,
                )
                if (showExtendedDetails) {
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    Text(
                        text = context.getString(
                            R.string.widget_storage_used_total,
                            snapshot.usedDisplay,
                            snapshot.totalDisplay,
                        ),
                        style = TextStyle(
                            color = WidgetColors.OnSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                    val reclaimedText = if (snapshot.reclaimedSessionCount > 0) {
                        context.getString(
                            R.string.widget_storage_reclaimed_total,
                            snapshot.reclaimedTotalDisplay,
                        )
                    } else {
                        context.getString(R.string.widget_storage_no_cleanup_yet)
                    }
                    Text(
                        text = reclaimedText,
                        style = TextStyle(
                            color = WidgetColors.OnSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            // Aksi cepat bawah
            val actionHeight = if (showExtendedDetails) 48.dp else 40.dp
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(actionHeight)
                        .background(WidgetColors.Primary)
                        .cornerRadius(12.dp)
                        .clickable(actionStartActivity(auditIntent)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = context.getString(R.string.widget_action_audit),
                        style = TextStyle(
                            color = WidgetColors.OnPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }

                if (showDualActions) {
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(actionHeight)
                            .background(WidgetColors.SecondaryContainer)
                            .cornerRadius(12.dp)
                            .clickable(actionStartActivity(cacheIntent)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = context.getString(R.string.widget_action_cache),
                            style = TextStyle(
                                color = WidgetColors.OnSecondaryContainer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    companion object {
        val WIDGET_REVISION_KEY = longPreferencesKey("widget_revision_ts")
        private val COMPACT_SIZE = DpSize(180.dp, 110.dp)
        private val MEDIUM_SIZE = DpSize(250.dp, 110.dp)
        private val EXPANDED_SIZE = DpSize(250.dp, 170.dp)
    }
}

class RefreshStorageWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val revision = System.currentTimeMillis()
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[MassVoidStorageWidget.WIDGET_REVISION_KEY] = revision
        }
        MassVoidStorageWidget().update(context, glanceId)
    }
}

class MassVoidStorageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MassVoidStorageWidget()
}

object MassVoidWidgetUpdater {
    suspend fun notifyStorageChanged(context: Context) {
        val _ = suspendRunCatching {
            val appContext = context.applicationContext
            val manager = GlanceAppWidgetManager(appContext)
            val ids = manager.getGlanceIds(MassVoidStorageWidget::class.java)
            if (ids.isEmpty()) return@suspendRunCatching
            val revision = System.currentTimeMillis()
            for (glanceId in ids) {
                updateAppWidgetState(appContext, glanceId) { prefs ->
                    prefs[MassVoidStorageWidget.WIDGET_REVISION_KEY] = revision
                }
            }
            MassVoidStorageWidget().updateAll(appContext)
        }
    }
}
