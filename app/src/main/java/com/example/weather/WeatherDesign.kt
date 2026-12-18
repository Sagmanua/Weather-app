package com.example.weather

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal val WeatherLightColors = lightColorScheme(
    primary = Color(0xFF2456AE), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF), onPrimaryContainer = Color(0xFF102E60),
    background = Color(0xFFF1F5FC), onBackground = Color(0xFF132343),
    surface = Color.White, onSurface = Color(0xFF132343),
    surfaceVariant = Color(0xFFE7EEFA), onSurfaceVariant = Color(0xFF495975),
    outline = Color(0xFF677895), outlineVariant = Color(0xFFD5DFEF)
)

internal val WeatherDarkColors = darkColorScheme(
    primary = Color(0xFFB2CBFF), onPrimary = Color(0xFF0B2C5D),
    primaryContainer = Color(0xFF203C69), onPrimaryContainer = Color(0xFFDCE8FF),
    background = Color(0xFF0C1424), onBackground = Color(0xFFE7EEFF),
    surface = Color(0xFF162238), onSurface = Color(0xFFE7EEFF),
    surfaceVariant = Color(0xFF22314A), onSurfaceVariant = Color(0xFFB4C4E1),
    outline = Color(0xFF8293AF), outlineVariant = Color(0xFF31425E)
)

@Composable
internal fun CurrentWeather(forecast: Forecast, fahrenheit: Boolean, cached: Boolean) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(30.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(
            Brush.linearGradient(listOf(Color(0xFF142D60), Color(0xFF2256AA), Color(0xFF356CC3)))
        ).padding(22.dp)
    ) {
        Text(forecast.place.name.ifEmpty { stringResource(R.string.nearby) },
            color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(formatTemperature(context, forecast.temperature, fahrenheit), color = Color.White,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 57.sp, fontWeight = FontWeight.Medium))
                Text(stringResource(conditionLabel(forecast.code)), color = Color(0xFFE5EFFF),
                    style = MaterialTheme.typography.titleMedium)
            }
            WeatherSymbol(forecast.code, Modifier.size(82.dp), tint = Color(0xFFB7D6FF))
        }
        forecast.days.firstOrNull()?.let { today ->
            Text(stringResource(R.string.high_low, formatTemperature(context, today.high, fahrenheit),
                formatTemperature(context, today.low, fahrenheit)), color = Color.White,
                style = MaterialTheme.typography.bodyMedium)
        }
        val chance = forecast.days.getOrNull(1)?.precipitation
        val notice = when {
            cached -> stringResource(R.string.saved_forecast)
            chance != null && chance > 60 -> stringResource(R.string.tomorrow_precipitation, chance)
            else -> null
        }
        if (notice != null) {
            Text(
                notice,
                modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.13f)).padding(horizontal = 12.dp, vertical = 8.dp),
                color = Color.White, style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
internal fun WeatherPanel(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp))
            content()
        }
    }
}

@Composable
internal fun ForecastCard(days: List<Day>, fahrenheit: Boolean) {
    val context = LocalContext.current
    val formatter = DateTimeFormatter.ofPattern("EEE, d MMM", context.resources.configuration.locales[0])
    WeatherPanel(R.string.forecast_title) {
        days.forEachIndexed { index, day ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WeatherSymbol(day.code, Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(LocalDate.parse(day.date).format(formatter), fontWeight = FontWeight.Medium)
                    val description = stringResource(conditionLabel(day.code))
                    Text(day.precipitation?.let { stringResource(R.string.daily_precipitation, description, it) }
                        ?: description, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatTemperature(context, day.high, fahrenheit), fontWeight = FontWeight.SemiBold)
                    Text(formatTemperature(context, day.low, fahrenheit), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun PreferenceRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun WeatherSymbol(code: Int, modifier: Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier) {
        val unit = size.minDimension / 100f
        val sun = Color(0xFFFFC45B)
        val cloud = Color(0xFFE0EEFF)
        val shadow = Color(0xFF829ED2)
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun circle(color: Color, radius: Float, x: Float, y: Float) =
            drawCircle(color, radius * unit, point(x, y))

        if (code == 0) {
            circle(sun.copy(alpha = 0.25f), 44f, 50f, 50f)
            circle(sun, 32f, 50f, 50f)
        } else {
            if (code in 1..2) circle(sun, 23f, 63f, 35f)
            circle(shadow, 22f, 49f, 48f)
            circle(cloud, 20f, 35f, 52f)
            circle(cloud, 26f, 56f, 48f)
            drawOval(cloud, point(13f, 46f), Size(75f * unit, 27f * unit))
            when (conditionLabel(code)) {
                R.string.rain, R.string.drizzle -> {
                    for (x in listOf(34f, 52f, 70f)) {
                        drawLine(tint, point(x, 78f), point(x - 5f, 91f), 4f * unit, StrokeCap.Round)
                    }
                }
                R.string.snow -> {
                    for (x in listOf(34f, 52f, 70f)) circle(shadow, 4f, x, 84f)
                }
                R.string.storm -> {
                    drawLine(sun, point(54f, 70f), point(48f, 83f), 5f * unit, StrokeCap.Round)
                    drawLine(sun, point(48f, 83f), point(57f, 83f), 5f * unit, StrokeCap.Round)
                    drawLine(sun, point(57f, 83f), point(49f, 95f), 5f * unit, StrokeCap.Round)
                }
                R.string.fog -> drawLine(shadow, point(28f, 82f), point(73f, 82f), 4f * unit, StrokeCap.Round)
            }
        }
    }
}

internal fun formatTemperature(context: Context, celsius: Double, fahrenheit: Boolean): String =
    if (fahrenheit) context.getString(R.string.degrees_f, (celsius * 9 / 5 + 32).roundToInt())
    else context.getString(R.string.degrees_c, celsius.roundToInt())

internal fun conditionLabel(code: Int): Int = when (code) {
    0 -> R.string.clear
    1, 2 -> R.string.partly_cloudy
    3 -> R.string.overcast
    45, 48 -> R.string.fog
    in 51..57 -> R.string.drizzle
    in 61..67, in 80..82 -> R.string.rain
    in 71..77, 85, 86 -> R.string.snow
    in 95..99 -> R.string.storm
    else -> R.string.unknown
}
