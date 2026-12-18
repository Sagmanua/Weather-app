package com.example.weather

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class Screen(
    val loading: Boolean = true,
    val forecast: Forecast? = null,
    val cached: Boolean = false,
    val message: Int? = null,
    val retry: Boolean = false,
    val fahrenheit: Boolean = false,
    val alerts: Boolean = false,
    val city: String = ""
)

class WeatherModel(application: Application) : AndroidViewModel(application) {
    private val repository = WeatherRepository.get(application)
    private val mutable = MutableStateFlow(Screen())
    val screen = mutable.asStateFlow()
    private var operation: Job? = null
    private var lastRequest: suspend () -> Forecast? = { repository.load(Place.Madrid) }

    init {
        operation = viewModelScope.launch {
            try {
                val cached = repository.cached()
                val city = repository.lastCity()
                val alerts = repository.alerts()
                RainWorker.schedule(application, alerts)
                mutable.update {
                    it.copy(forecast = cached, cached = cached != null, city = city,
                        fahrenheit = repository.fahrenheit(), alerts = alerts)
                }
                lastRequest = {
                    when {
                        cached != null -> repository.load(cached.place)
                        city.isNotEmpty() -> repository.findCity(city, "en")?.let { repository.load(it) }
                        else -> repository.load(Place.Madrid)
                    }
                }
            } catch (_: IOException) {
                mutable.update { it.copy(message = R.string.storage) }
            } catch (_: SQLiteException) {
                mutable.update { it.copy(message = R.string.storage) }
            }
            perform()
        }
    }

    fun search(query: String, language: String) {
        val name = query.trim()
        if (name.length !in 2..80) {
            mutable.update { it.copy(message = R.string.city_length, retry = false) }
            return
        }
        launchRequest {
            val place = repository.findCity(name, language) ?: return@launchRequest null
            repository.load(place).also {
                repository.rememberCity(name)
                mutable.update { state -> state.copy(city = name) }
            }
        }
    }

    fun nearby(place: Place) = launchRequest { repository.load(place) }

    fun refresh() {
        if (operation?.isActive != true) launchRequest(lastRequest)
    }

    private fun launchRequest(request: suspend () -> Forecast?) {
        operation?.cancel()
        lastRequest = request
        operation = viewModelScope.launch { perform() }
    }

    private suspend fun perform() {
        mutable.update { it.copy(loading = true, message = null, retry = false) }
        try {
            val forecast = lastRequest()
            if (forecast == null) {
                mutable.update { it.copy(loading = false, forecast = null, cached = false, message = R.string.no_city) }
                return
            }
            repository.save(forecast)
            mutable.update { it.copy(loading = false, forecast = forecast, cached = false) }
        } catch (failure: WeatherFailure) {
            failed(failure.reason)
        } catch (_: IOException) {
            failed(Failure.STORAGE)
        } catch (_: SQLiteException) {
            failed(Failure.STORAGE)
        }
    }

    private fun failed(reason: Failure) {
        mutable.update { it.copy(loading = false, cached = it.forecast != null, message = reason.message, retry = true) }
    }

    fun setUnits(value: Boolean) = preference {
        repository.setFahrenheit(value)
        mutable.update { it.copy(fahrenheit = value) }
    }

    fun setAlerts(value: Boolean) = preference {
        repository.setAlerts(value)
        RainWorker.schedule(getApplication(), value)
        mutable.update { it.copy(alerts = value) }
    }

    private fun preference(update: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                update()
            } catch (_: IOException) {
                mutable.update { it.copy(message = R.string.storage, retry = false) }
            }
        }
    }
}
