package com.example.weather

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    private val weather by lazy { ViewModelProvider(this)[WeatherModel::class.java] }
    private var locationRequest: CancellationTokenSource? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) WeatherDarkColors else WeatherLightColors) {
                WeatherScreen(weather, ::locate, ::locationSettings, ::hasLocation)
            }
        }
    }

    private fun hasLocation() = ContextCompat.checkSelfPermission(this,
        Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locate() {
        if (!hasLocation()) return
        locationRequest?.cancel()
        val request = CancellationTokenSource()
        locationRequest = request
        try {
            LocationServices.getFusedLocationProviderClient(this)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, request.token)
                .addOnSuccessListener(this) { location ->
                    if (request.token.isCancellationRequested) return@addOnSuccessListener
                    if (location == null) toast(R.string.location_unavailable)
                    else weather.nearby(Place("", location.latitude, location.longitude))
                }
                .addOnFailureListener(this) { toast(R.string.location_unavailable) }
        } catch (_: SecurityException) {
            toast(R.string.location_unavailable)
        }
    }

    private fun locationSettings() = openOrExplain(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    )

    override fun onStop() {
        locationRequest?.cancel()
        super.onStop()
    }
}

@Composable
private fun WeatherScreen(model: WeatherModel, locate: () -> Unit, settings: () -> Unit, hasLocation: () -> Boolean) {
    val state by model.screen.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as MainActivity
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var locationDialog by rememberSaveable { mutableStateOf(false) }
    var enableLocationDialog by rememberSaveable { mutableStateOf(false) }
    val locationManager = remember { context.getSystemService(LocationManager::class.java) }
    val requestLocation = {
        if (LocationManagerCompat.isLocationEnabled(locationManager)) locate()
        else enableLocationDialog = true
    }
    val deviceLocationSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (hasLocation() && LocationManagerCompat.isLocationEnabled(locationManager)) locate()
    }
    val permissionHistory = remember { context.getSharedPreferences("permission_history", Context.MODE_PRIVATE) }
    var blocked by remember {
        mutableStateOf(!hasLocation() && permissionHistory.getBoolean("location_requested", false) &&
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        blocked = !granted && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (granted) requestLocation() else context.toast(R.string.location_denied)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) model.setAlerts(true) else context.toast(R.string.notifications_denied)
    }
    val language = context.resources.configuration.locales[0].language
    val canShake = ObserveShake(context, model::refresh)
    val forecast = state.forecast

    if (locationDialog) {
        AlertDialog(onDismissRequest = { locationDialog = false },
            title = { Text(stringResource(R.string.use_location)) },
            text = { Text(stringResource(R.string.location_explanation)) },
            confirmButton = {
                TextButton(onClick = {
                    locationDialog = false
                    permissionHistory.edit().putBoolean("location_requested", true).apply()
                    locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }) { Text(stringResource(R.string.continue_label)) }
            },
            dismissButton = {
                TextButton(onClick = { locationDialog = false }) { Text(stringResource(R.string.cancel)) }
            })
    }

    if (enableLocationDialog) {
        AlertDialog(
            onDismissRequest = { enableLocationDialog = false },
            title = { Text(stringResource(R.string.enable_device_location)) },
            text = { Text(stringResource(R.string.enable_device_location_message)) },
            confirmButton = {
                TextButton(onClick = {
                    enableLocationDialog = false
                    try {
                        deviceLocationSettings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        context.toast(R.string.no_handler)
                    }
                }) { Text(stringResource(R.string.open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { enableLocationDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    val focus = LocalFocusManager.current
    val city = query ?: state.city
    val search = {
        focus.clearFocus()
        model.search(city, language)
    }
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 620.dp).fillMaxSize().imePadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            city, { query = it }, Modifier.weight(1f), singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            label = { Text(stringResource(R.string.city)) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() })
                        )
                        Button(onClick = search) { Text(stringResource(R.string.search)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            focus.clearFocus()
                            when {
                                hasLocation() -> { blocked = false; requestLocation() }
                                blocked -> settings()
                                else -> locationDialog = true
                            }
                        }) {
                            Text(stringResource(if (blocked && !hasLocation()) R.string.settings else R.string.use_location))
                        }
                        TextButton(onClick = model::refresh, enabled = !state.loading) {
                            Text(stringResource(R.string.refresh))
                        }
                    }
                }
                if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.message?.let { message ->
                    item {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(stringResource(message), color = MaterialTheme.colorScheme.onErrorContainer)
                                if (state.retry) TextButton(onClick = model::refresh) { Text(stringResource(R.string.retry)) }
                            }
                        }
                    }
                }
                if (forecast != null) {
                    item { CurrentWeather(forecast, state.fahrenheit, state.cached) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                                val name = forecast.place.name.ifEmpty { context.getString(R.string.nearby) }
                                val summary = context.getString(R.string.share_text, name,
                                    formatTemperature(context, forecast.temperature, state.fahrenheit),
                                    context.getString(conditionLabel(forecast.code)))
                                val share = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, summary)
                                context.openOrExplain(Intent.createChooser(share, null))
                            }) { Text(stringResource(R.string.share)) }
                            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                                val place = forecast.place
                                val target = Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}")
                                context.openOrExplain(Intent(Intent.ACTION_VIEW, target))
                            }) { Text(stringResource(R.string.map)) }
                        }
                    }
                    item { ForecastCard(forecast.days, state.fahrenheit) }
                }
                item {
                    WeatherPanel(R.string.preferences) {
                        PreferenceRow(R.string.fahrenheit, state.fahrenheit, model::setUnits)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreferenceRow(R.string.alerts, state.alerts) { enable ->
                            if (enable && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else model.setAlerts(enable)
                        }
                    }
                }
                item {
                    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
                    if (canShake) Text(stringResource(R.string.shake), color = secondary,
                        style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.source), color = secondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ObserveShake(context: Context, refresh: () -> Unit): Boolean {
    val manager = remember { context.getSystemService(SensorManager::class.java) }
    val sensor = remember(manager) { manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val refreshForecast by rememberUpdatedState(refresh)
    LifecycleResumeEffect(sensor) {
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                val magnitude = sqrt(x * x + y * y + z * z)
                val now = SystemClock.elapsedRealtime()
                if (magnitude > 2.5f * SensorManager.GRAVITY_EARTH && now - last >= 2500) {
                    last = now
                    context.toast(R.string.shake_detected)
                    refreshForecast()
                }
            }
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { manager.unregisterListener(listener) }
    }
    return sensor != null
}

private fun Context.toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

private fun Context.openOrExplain(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        toast(R.string.no_handler)
    }
}
