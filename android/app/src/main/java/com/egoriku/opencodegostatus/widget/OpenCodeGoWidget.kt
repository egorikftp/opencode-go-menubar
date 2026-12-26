package com.egoriku.opencodegostatus.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity as startActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity as startIntentActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as dayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.egoriku.opencodego.domain.UsageLevel
import com.egoriku.opencodego.domain.UsageWindow
import com.egoriku.opencodegostatus.R
import com.egoriku.opencodegostatus.data.AppLanguage
import com.egoriku.opencodegostatus.data.AppStrings
import com.egoriku.opencodegostatus.data.Localization
import com.egoriku.opencodegostatus.data.RefreshFeedback
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StoredErrorKind
import com.egoriku.opencodegostatus.data.WidgetFormat
import com.egoriku.opencodegostatus.data.WidgetState
import com.egoriku.opencodegostatus.ui.MainActivity

class OpenCodeGoWidget : GlanceAppWidget() {
    // Single size mode always reports the minimum widget size via LocalSize, so the
    // layout could never react to resizing. Responsive lets the launcher pick a
    // pre-composed bucket and gives each bucket its real height.
    override val sizeMode: SizeMode = SizeMode.Responsive(WIDGET_SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        val store = SettingsStore(appContext)
        val language = store.language
        val strings = AppStrings(Localization.localizedContext(appContext, language))
        val state = store.loadWidgetState()
        val format = store.widgetFormat
        provideContent {
            WidgetContent(state = state, strings = strings, language = language, format = format)
        }
    }

    private companion object {
        val WIDGET_SIZES = setOf(
            DpSize(220.dp, 110.dp),
            DpSize(220.dp, 160.dp),
            DpSize(220.dp, 210.dp),
            DpSize(220.dp, 260.dp),
            DpSize(220.dp, 320.dp),
        )
    }
}

private object WidgetColors {
    private fun color(day: Long, night: Long): ColorProvider =
        dayNightColorProvider(day = Color(day), night = Color(night))

    val background = color(0xFFF5F6F2, 0xFF171915)
    val primaryText = color(0xFF1B1D19, 0xFFF1F3EC)
    val secondaryText = color(0xFF5D6359, 0xFFA6AD9E)
    val tertiaryText = color(0xFF7F8678, 0xFF7B8374)
    val track = color(0xFFDDE1D6, 0xFF2F342B)
    val normal = color(0xFF2F6B4F, 0xFF74C69A)
    val warning = color(0xFF9A6B24, 0xFFD4A857)
    val critical = color(0xFFB04848, 0xFFE07878)
    val icon = color(0xFF5D6359, 0xFFA6AD9E)
    val buttonBackground = color(0xFFE7EBE2, 0xFF252921)
    val badgeBackground = color(0xFFF4DEDE, 0xFF3A2525)
    val onAccent = color(0xFFFFFFFF, 0xFF0F1A13)
}

@Composable
private fun WidgetContent(
    state: WidgetState,
    strings: AppStrings,
    language: AppLanguage,
    format: WidgetFormat,
) {
    val colors = WidgetColors
    val size = LocalSize.current
    val isTall = size.height >= 250.dp
    val showResets = size.height >= 200.dp
    val compact = !showResets

    Column(
        modifier = GlanceModifier.fillMaxSize()
            .appWidgetBackground()
            .background(colors.background)
            .cornerRadius(24.dp)
            .padding(
                horizontal = if (isTall) 18.dp else 16.dp,
                vertical = if (isTall) 16.dp else if (compact) 10.dp else 12.dp,
            ),
    ) {
        Header(state, strings, language, compact = compact)
        Spacer(GlanceModifier.height(if (isTall) 12.dp else if (compact) 4.dp else 7.dp))

        val snapshot = state.snapshot
        if (snapshot == null) {
            EmptyState(state, strings)
        } else {
            // A failed refresh keeps the last successful snapshot: metrics stay on
            // screen and the footer marks them as old data instead of replacing them.
            if (format == WidgetFormat.MONTH) {
                Column(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val month = snapshot.monthWindow ?: snapshot.windows.last()
                    MeterBlock(
                        window = month,
                        strings = strings,
                        language = language,
                        colors = colors,
                        showResets = showResets || isTall,
                        showMoney = showResets || isTall,
                        large = true,
                    )
                }
            } else if (isTall) {
                // Spread the three meters evenly over the whole height instead of
                // leaving a large empty gap between the meters and the footer.
                Column(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                ) {
                    snapshot.windows.forEach { window ->
                        Column(
                            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MeterBlock(
                                window = window,
                                strings = strings,
                                language = language,
                                colors = colors,
                                showResets = true,
                                showMoney = true,
                                large = true,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    snapshot.windows.forEachIndexed { index, window ->
                        if (index > 0) {
                            Spacer(GlanceModifier.height(if (showResets) 10.dp else 5.dp))
                        }
                        MeterBlock(
                            window = window,
                            strings = strings,
                            language = language,
                            colors = colors,
                            showResets = showResets,
                            showMoney = showResets,
                            large = false,
                        )
                    }
                }
            }
            Spacer(GlanceModifier.height(if (isTall) 10.dp else 6.dp))
        }

        Footer(state, strings, language)
    }
}

@Composable
private fun Header(
    state: WidgetState,
    strings: AppStrings,
    language: AppLanguage,
    compact: Boolean,
) {
    val colors = WidgetColors
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = strings.appName,
            style = TextStyle(
                color = colors.primaryText,
                fontSize = if (compact) 13.sp else 14.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        val snapshot = state.snapshot
        val endsAt = snapshot?.endsAtEpochMillis
        if (snapshot?.cancelAtPeriodEnd == true) {
            Text(
                text = strings.cancelled,
                style = TextStyle(
                    color = colors.critical,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                modifier = GlanceModifier.background(colors.badgeBackground)
                    .cornerRadius(8.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        } else if (endsAt != null) {
            Text(
                text = strings.until(
                    Localization.formatSkeleton(endsAt, "MMMdyyyy", language),
                ),
                style = TextStyle(color = colors.tertiaryText, fontSize = 9.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ColumnScope.EmptyState(state: WidgetState, strings: AppStrings) {
    val colors = WidgetColors
    Column(
        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val message = state.errorKind
            ?.takeIf { it != StoredErrorKind.NOT_CONFIGURED }
            ?.let { strings.error(it, state.errorDetail) }
            ?: strings.noKey
        Text(
            text = message,
            style = TextStyle(
                color = colors.secondaryText,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            ),
            maxLines = 3,
            modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
        Spacer(GlanceModifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                text = strings.openSettings,
                onClick = startActivity<MainActivity>(),
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = colors.normal,
                    contentColor = colors.onAccent,
                ),
                modifier = GlanceModifier.cornerRadius(16.dp),
            )
            val canRetry = state.errorKind != null && state.errorKind != StoredErrorKind.NOT_CONFIGURED
            if (canRetry) {
                Spacer(GlanceModifier.width(8.dp))
                WidgetIconButton(
                    icon = R.drawable.ic_refresh,
                    description = strings.refresh,
                    action = actionRunCallback<RefreshAction>(),
                )
            }
        }
    }
}

@Composable
private fun MeterBlock(
    window: UsageWindow,
    strings: AppStrings,
    language: AppLanguage,
    colors: WidgetColors,
    showResets: Boolean,
    showMoney: Boolean,
    large: Boolean,
) {
    val accent = when (window.level) {
        UsageLevel.NORMAL -> colors.normal
        UsageLevel.WARNING -> colors.warning
        UsageLevel.CRITICAL -> colors.critical
    }
    val titleSize = if (large) 14.sp else if (showResets) 12.sp else 11.sp
    val usedSize = if (large) 11.sp else if (showResets) 10.sp else 9.sp
    val percentSize = if (large) 15.sp else if (showResets) 12.sp else 11.sp
    val resetsSize = if (large) 10.sp else 9.sp
    val progressHeight = if (large) 6.dp else 4.dp
    val innerGap = if (large) 4.dp else 3.dp

    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strings.windowTitle(window.id),
                style = TextStyle(
                    color = colors.primaryText,
                    fontSize = titleSize,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            if (showMoney) {
                Text(
                    text = "${window.usedFormatted} / ${window.limitFormatted}",
                    style = TextStyle(color = colors.secondaryText, fontSize = usedSize),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(end = 6.dp),
                )
            }
            Text(
                text = "${window.percent}%",
                style = TextStyle(
                    color = accent,
                    fontSize = percentSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                ),
                maxLines = 1,
                modifier = GlanceModifier.width(42.dp),
            )
        }
        Spacer(GlanceModifier.height(innerGap))
        LinearProgressIndicator(
            progress = window.progress.toFloat(),
            modifier = GlanceModifier.fillMaxWidth().height(progressHeight),
            color = accent,
            backgroundColor = colors.track,
        )
        if (showResets) {
            Spacer(GlanceModifier.height(innerGap))
            Text(
                text = strings.resets(
                    Localization.formatSkeleton(window.resetsAtEpochMillis, "MMMdjmm", language),
                ),
                style = TextStyle(color = colors.tertiaryText, fontSize = resetsSize),
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 1.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.Footer(state: WidgetState, strings: AppStrings, language: AppLanguage) {
    val colors = WidgetColors
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hasSnapshot = state.snapshot != null
        val stale = hasSnapshot && state.errorKind != null
        val updatedAt = state.updatedAtMillis
        val feedback = state.refreshFeedback
        val updated = when {
            feedback == RefreshFeedback.UPDATED -> strings.widgetRefreshed
            feedback == RefreshFeedback.FAILED -> strings.widgetUpdateFailed
            !hasSnapshot -> ""
            stale -> updatedAt
                ?.let { strings.staleUpdated(Localization.formatSkeleton(it, "jmm", language)) }
                ?: strings.stale
            else -> updatedAt
                ?.let { strings.updated(Localization.formatSkeleton(it, "jmm", language)) }
                ?: ""
        }
        Text(
            text = updated,
            style = TextStyle(
                color = when {
                    feedback == RefreshFeedback.UPDATED -> colors.normal
                    feedback == RefreshFeedback.FAILED -> colors.critical
                    stale -> colors.warning
                    else -> colors.tertiaryText
                },
                fontSize = 9.sp,
                fontWeight = if (stale || feedback != RefreshFeedback.NONE) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        WidgetIconButton(
            icon = R.drawable.ic_refresh,
            description = strings.refresh,
            action = actionRunCallback<RefreshAction>(),
        )
        Spacer(GlanceModifier.width(5.dp))
        WidgetIconButton(
            icon = R.drawable.ic_console,
            description = strings.console,
            action = startIntentActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CONSOLE_URL))),
        )
        Spacer(GlanceModifier.width(5.dp))
        WidgetIconButton(
            icon = R.drawable.ic_settings,
            description = strings.settings,
            action = startActivity<MainActivity>(),
        )
    }
}

@Composable
private fun WidgetIconButton(
    @DrawableRes icon: Int,
    description: String,
    action: Action,
) {
    val colors = WidgetColors
    Image(
        provider = ImageProvider(icon),
        contentDescription = description,
        modifier = GlanceModifier.size(28.dp)
            .clickable(action)
            .background(colors.buttonBackground)
            .cornerRadius(14.dp)
            .padding(6.dp),
        colorFilter = ColorFilter.tint(colors.icon),
    )
}

private const val CONSOLE_URL = "https://opencode.ai/console"
