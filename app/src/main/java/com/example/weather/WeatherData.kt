package com.example.weather

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query as ApiQuery
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class Place(val name: String, val latitude: Double, val longitude: Double) {
    companion object { val Madrid = Place("Madrid", 40.4168, -3.7038) }
}

data class Day(val date: String, val code: Int, val high: Double, val low: Double, val precipitation: Int?)
data class Forecast(val place: Place, val temperature: Double, val code: Int, val days: List<Day>)

enum class Failure(val message: Int) {
    OFFLINE(R.string.offline), TIMEOUT(R.string.timeout), SERVER(R.string.server),
    INVALID(R.string.invalid_response), STORAGE(R.string.storage)
}

class WeatherFailure(val reason: Failure) : IOException()

interface OpenMeteo {
    @GET("v1/search")
    suspend fun cities(@ApiQuery("name") name: String, @ApiQuery("language") language: String,
        @ApiQuery("count") count: Int = 1): JsonObject

    @GET("v1/forecast")
    suspend fun forecast(
        @ApiQuery("latitude") latitude: Double,
        @ApiQuery("longitude") longitude: Double,
        @ApiQuery("timezone") timezone: String = "auto",
        @ApiQuery("current") current: String = "temperature_2m,weather_code",
        @ApiQuery("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        @ApiQuery("forecast_days") days: Int = 7
    ): JsonObject
}

@Entity
data class CachedForecast(@PrimaryKey val id: Int = 0, val json: String)

@Dao
interface WeatherDao {
    @Query("SELECT * FROM CachedForecast WHERE id = 0")
    suspend fun read(): CachedForecast?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(forecast: CachedForecast)
}

@Database(entities = [CachedForecast::class], version = 1, exportSchema = false)
abstract class WeatherDatabase : RoomDatabase() {
    abstract fun weather(): WeatherDao
}

private val Context.settings by preferencesDataStore("weather_settings")

class WeatherRepository private constructor(private val context: Context) {
    private val dao = Room.databaseBuilder(context, WeatherDatabase::class.java, "weather.db").build().weather()
    private val gson = Gson()
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) addInterceptor { chain ->
                chain.proceed(chain.request()).also { response ->
                    Log.d("WeatherNetwork", "Weather request returned HTTP ${response.code}")
                }
            }
        }.build()
    private val forecasts = api("https://api.open-meteo.com/")
    private val geocoding = api("https://geocoding-api.open-meteo.com/")
    private val city = stringPreferencesKey("city")
    private val fahrenheit = booleanPreferencesKey("fahrenheit")
    private val alerts = booleanPreferencesKey("alerts")
    private val lastAlert = stringPreferencesKey("last_alert")

    private fun api(url: String): OpenMeteo = Retrofit.Builder().baseUrl(url).client(client)
        .addConverterFactory(GsonConverterFactory.create(gson)).build().create(OpenMeteo::class.java)

    suspend fun findCity(query: String, language: String): Place? = request {
        val hits = geocoding.cities(query, language).getAsJsonArray("results")
        if (hits == null || hits.size() == 0) return@request null
        val match = hits[0].asJsonObject
        val name = match.get("name").asString
        val country = match.get("country")?.asString
        Place(listOfNotNull(name, country).distinct().joinToString(", "),
            match.get("latitude").asDouble, match.get("longitude").asDouble)
    }

    suspend fun load(place: Place): Forecast = request {
        val result = forecasts.forecast(place.latitude, place.longitude)
        val current = result.getAsJsonObject("current")
        val daily = result.getAsJsonObject("daily")
        val dates = daily.getAsJsonArray("time")
        require(dates.size() >= 2)
        val days = dates.mapIndexed { index, date ->
            Day(LocalDate.parse(date.asString).toString(), daily.getAsJsonArray("weather_code")[index].asInt,
                daily.getAsJsonArray("temperature_2m_max")[index].asDouble,
                daily.getAsJsonArray("temperature_2m_min")[index].asDouble,
                daily.getAsJsonArray("precipitation_probability_max")[index].takeUnless { it.isJsonNull }?.asInt)
        }
        Forecast(place, current.get("temperature_2m").asDouble, current.get("weather_code").asInt, days)
    }

    suspend fun cached(): Forecast? = dao.read()?.let { gson.fromJson(it.json, Forecast::class.java) }
    suspend fun save(forecast: Forecast) = dao.write(CachedForecast(json = gson.toJson(forecast)))
    suspend fun rememberCity(query: String) { context.settings.edit { it[city] = query } }
    suspend fun lastCity(): String = context.settings.data.first()[city].orEmpty()
    suspend fun fahrenheit(): Boolean = context.settings.data.first()[fahrenheit] ?: false
    suspend fun setFahrenheit(value: Boolean) { context.settings.edit { it[fahrenheit] = value } }
    suspend fun alerts(): Boolean = context.settings.data.first()[alerts] ?: false
    suspend fun setAlerts(value: Boolean) { context.settings.edit { it[alerts] = value } }
    suspend fun lastAlert(): String? = context.settings.data.first()[lastAlert]
    suspend fun recordAlert(date: String) { context.settings.edit { it[lastAlert] = date } }

    private suspend fun <T> request(block: suspend () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: InterruptedIOException) {
        throw WeatherFailure(Failure.TIMEOUT)
    } catch (_: HttpException) {
        throw WeatherFailure(Failure.SERVER)
    } catch (_: JsonParseException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: EOFException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: com.google.gson.stream.MalformedJsonException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: IOException) {
        throw WeatherFailure(Failure.OFFLINE)
    } catch (_: NullPointerException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: IllegalStateException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: IllegalArgumentException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: IndexOutOfBoundsException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: java.time.format.DateTimeParseException) {
        throw WeatherFailure(Failure.INVALID)
    } catch (_: UnsupportedOperationException) {
        throw WeatherFailure(Failure.INVALID)
    }

    companion object {
        @Volatile private var instance: WeatherRepository? = null
        fun get(context: Context): WeatherRepository = instance ?: synchronized(this) {
            instance ?: WeatherRepository(context.applicationContext).also { instance = it }
        }
    }
}
