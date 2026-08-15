package com.example.sportapp.data.weather

/** Current weather reading from the Hong Kong Observatory open data API. */
data class WeatherInfo(
    val temperature: Double,
    val humidity: Int,
    val rainfallMm: Double,
    val iconCode: String,
    val updateTime: String
) {
    val isRaining: Boolean get() = rainfallMm > 0.0
}
