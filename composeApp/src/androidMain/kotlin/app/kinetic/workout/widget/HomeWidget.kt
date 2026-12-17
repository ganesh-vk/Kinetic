package app.kinetic.workout.widget

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.kinetic.workout.MainActivity
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.di.initKoin
import app.kinetic.workout.di.presentationModule
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.widget.HomeWidgetSummary
import app.kinetic.workout.presentation.widget.observeHomeWidgetSummary
import app.kinetic.workout.ui.theme.materialColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import java.util.concurrent.atomic.AtomicBoolean

private data class HomeWidgetState(val summary: HomeWidgetSummary, val theme: PaletteTheme)

private fun observeHomeWidgetState(context: Context): Flow<HomeWidgetState> {
    // The widget can start the process before MainActivity; keep the same module set.
    initKoin(context.applicationContext, extraModules = listOf(presentationModule))
    val koin = GlobalContext.get()
    val userUseCases = koin.get<UserUseCases>()
    val summaries = observeHomeWidgetSummary(
        planUseCases = koin.get<PlanUseCases>(),
        templateUseCases = koin.get<TemplateUseCases>(),
        userUseCases = userUseCases,
        sessionUseCases = koin.get<SessionUseCases>(),
    )
    val themes = userUseCases.observeUser().map { (it?.preferences?.ui?.theme ?: ThemePreferences()).resolve() }
    return combine(summaries, themes, ::HomeWidgetState)
}

class HomeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = withContext(Dispatchers.IO) { observeHomeWidgetState(context).first() }
        val colors = state.theme.materialColorScheme()
        provideContent { HomeWidgetContent(state.summary, colors) }
    }
}

class HomeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HomeWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        HomeWidgetUpdates.start(context)
    }
}

/** Re-renders placed widgets whenever their content changes while the app process is alive. */
object HomeWidgetUpdates {
    private val started = AtomicBoolean(false)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val hasWidgets = runCatching {
                GlanceAppWidgetManager(appContext).getGlanceIds(HomeWidget::class.java).isNotEmpty()
            }.getOrDefault(false)
            if (!hasWidgets) {
                started.set(false)
                return@launch
            }
            observeHomeWidgetState(appContext)
                .distinctUntilChanged()
                .catch { /* Refresh is best-effort; never affect the app. */ }
                .collect {
                    runCatching {
                        if (GlanceAppWidgetManager(appContext).getGlanceIds(HomeWidget::class.java).isNotEmpty()) {
                            HomeWidget().updateAll(appContext)
                        }
                    }
                }
        }
    }
}

@Composable
private fun HomeWidgetContent(summary: HomeWidgetSummary, colors: ColorScheme) {
    val secondary = TextStyle(color = ColorProvider(colors.onSurfaceVariant), fontSize = 12.sp)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(16.dp)
            .background(colors.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(summary.heading, style = secondary, modifier = GlanceModifier.defaultWeight())
            summary.dateLabel?.let { Text(it, style = secondary) }
        }
        Text(
            text = summary.title,
            style = TextStyle(
                color = ColorProvider(colors.onSurface),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(
                progress = summary.progress,
                modifier = GlanceModifier.defaultWeight().height(4.dp),
                color = ColorProvider(colors.primary),
                backgroundColor = ColorProvider(colors.surfaceContainerHighest),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(summary.progressLabel, style = secondary)
        }
    }
}
