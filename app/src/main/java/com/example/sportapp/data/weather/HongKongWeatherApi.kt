package com.example.sportapp.data.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches current weather (temperature, humidity, rainfall) from the Hong Kong
 * Observatory open data API. Free to use, no API key required.
 */
class HongKongWeatherApi {

    suspend fun fetchCurrentWeather(): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val url = URL("https://data.weather.gov.hk/weatherAPI/opendata/weather.php?dataType=rhrread&lang=tc")
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            Result.success(parse(body))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parse(body: String): WeatherInfo {
        val root = JSONObject(body)

        val temperature = root.getJSONObject("temperature")
            .getJSONArray("data")
            .getJSONObject(0)
            .getDouble("value")

        val humidity = root.getJSONObject("humidity")
            .getJSONArray("data")
            .getJSONObject(0)
            .getInt("value")

        // Highest rainfall reading across stations (mm).
        val rainData = root.getJSONObject("rainfall").getJSONArray("data")
        var maxRainfall = 0.0
        for (i in 0 until rainData.length()) {
            maxRainfall = maxOf(maxRainfall, rainData.getJSONObject(i).optDouble("main", 0.0))
        }

        val iconCode = root.getJSONArray("icon").optString(0, "")
        val updateTime = root.optString("updateTime", "")

        return WeatherInfo(
            temperature = temperature,
            humidity = humidity,
            rainfallMm = maxRainfall,
            iconCode = iconCode,
            updateTime = updateTime
        )
    }
}
