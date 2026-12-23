package com.stanelie.qcfuel

import android.location.Location
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GasStationRepository {

    private val DATA_URL = "https://regieessencequebec.ca/stations.geojson.gz"
    private val BASE_URL = "https://regieessencequebec.ca/"

    private val client = OkHttpClient.Builder()
        .connectTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    // The whole province is one download; keep it briefly so moving the pin
    // or changing a setting doesn't fetch it again.
    private var cachedStations: List<GasStation>? = null
    private var cachedAtMs = 0L
    private val CACHE_TTL_MS = 5 * 60 * 1000L

    /**
     * @param center where distances are measured from (user position or dropped pin)
     * @param nearestOnly keep the [maxStations] closest to [center] (the circle mode);
     *        otherwise rank by a price/distance score
     * @param forceRefresh ignore the cache and download fresh prices
     */
    suspend fun getGasStations(
        center: Location?,
        fuelType: String,
        maxStations: Int,
        radiusKm: Double? = null,
        region: String? = "Capitale-Nationale",
        nearestOnly: Boolean = false,
        forceRefresh: Boolean = false,
        excludeCostco: Boolean = false
    ): List<GasStation> {
        return withContext(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                val rawStations = cachedStations?.takeIf { !forceRefresh && now - cachedAtMs < CACHE_TTL_MS }
                    ?: geojsonToGasStationList(loadGeoJsonFromBytes(fetchGeoJsonBytes())).also {
                        cachedStations = it
                        cachedAtMs = now
                    }
                // Drop Costco before ranking, so the other stations fill the slots.
                val stations = if (excludeCostco) rawStations.filterNot { it.isCostco }
                    else rawStations
                processStations(stations, center, fuelType, maxStations, radiusKm, region, nearestOnly)
            } catch (e: Exception) {
                Log.e("GasStationRepository", "Error fetching or processing gas stations: ", e)
                emptyList()
            }
        }
    }

    private fun priceToFloat(value: Any?): Double? {
        if (value == null) return null
        val s = value.toString().trim()
        if (s.isEmpty() || s.equals("N/D", ignoreCase = true) || s.equals("NONE", ignoreCase = true) || s.equals("NULL", ignoreCase = true) || s == "—" || s == "-") {
            return null
        }
        // Remove currency symbols and replace comma with dot
        val cleanS = s.replace("¢", "").replace(",", ".").replace(Regex("[^\\d.]"), "")
        return try {
            cleanS.toDouble()
        } catch (e: NumberFormatException) {
            Log.e("GasStationRepository", "Error parsing price: $value", e)
            null
        }
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Earth radius in kilometers
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    private suspend fun fetchGeoJsonBytes(): ByteArray {
        // Establish same-origin session first (as in Python script)
        val homeRequest = Request.Builder()
            .url(BASE_URL)
            .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36")
            .addHeader("Accept-Language", "en-CA,en;q=0.6")
            .build()
        client.newCall(homeRequest).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Unexpected code $response")
        }

        val dataRequest = Request.Builder()
            .url(DATA_URL)
            .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36")
            .addHeader("Accept", "*/*")
            .addHeader("Accept-Language", "en-CA,en;q=0.6")
            .addHeader("Referer", BASE_URL)
            .addHeader("Origin", BASE_URL.removeSuffix("/"))
            .addHeader("Sec-Fetch-Dest", "empty")
            .addHeader("Sec-Fetch-Mode", "cors")
            .addHeader("Sec-Fetch-Site", "same-origin")
            .build()

        client.newCall(dataRequest).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Failed to download GeoJSON: $response")
            return response.body?.bytes() ?: throw IOException("No data received")
        }
    }

    private fun loadGeoJsonFromBytes(data: ByteArray): GeoJsonFeatureCollection {
        return try {
            // Attempt to decompress if it's GZIP
            val decompressedData = GZIPInputStream(ByteArrayInputStream(data)).readBytes().decodeToString()
            json.decodeFromString(GeoJsonFeatureCollection.serializer(), decompressedData)
        } catch (e: IOException) {
            // If not GZIP, try direct JSON decoding
            Log.w("GasStationRepository", "Failed to decompress GZIP, trying direct JSON decode.")
            json.decodeFromString(GeoJsonFeatureCollection.serializer(), data.decodeToString())
        }
    }

    private fun geojsonToGasStationList(geojson: GeoJsonFeatureCollection): List<GasStation> {
        val stations = mutableListOf<GasStation>()
        for (feature in geojson.features) {
            val props = feature.properties
            val coords = feature.geometry.coordinates

            val lon = coords.getOrNull(0)
            val lat = coords.getOrNull(1)

            if (lon != null && lat != null) {
                var regularPrice: Double? = null
                var superPrice: Double? = null
                var dieselPrice: Double? = null

                props.prices?.forEach { priceInfo ->
                    Log.d("GasStationRepository", "GasType='${priceInfo.gasType}' Price='${priceInfo.price}' Available=${priceInfo.isAvailable}")
                    if (priceInfo.isAvailable) {
                        when {
                            priceInfo.gasType.contains("ordinaire", ignoreCase = true) ||
                            priceInfo.gasType.contains("régulier", ignoreCase = true) ||
                            priceInfo.gasType.contains("regulier", ignoreCase = true) ||
                            priceInfo.gasType.contains("regular", ignoreCase = true) -> regularPrice = priceToFloat(priceInfo.price)
                            priceInfo.gasType.contains("super", ignoreCase = true) -> superPrice = priceToFloat(priceInfo.price)
                            priceInfo.gasType.contains("diesel", ignoreCase = true) -> dieselPrice = priceToFloat(priceInfo.price)
                            else -> Log.w("GasStationRepository", "Unknown gas type: '${priceInfo.gasType}'")
                        }
                    }
                }

                stations.add(
                    GasStation(
                        id = feature.properties.name ?: feature.properties.brand ?: "Unknown",
                        name = feature.properties.name ?: feature.properties.brand ?: "Unknown",
                        brand = feature.properties.brand,
                        address = feature.properties.address ?: "",
                        region = feature.properties.region,
                        latitude = lat,
                        longitude = lon,
                        regularPrice = regularPrice,
                        superPrice = superPrice,
                        dieselPrice = dieselPrice
                    )
                )
            }
        }
        val result = stations.filter { it.regularPrice != null || it.superPrice != null || it.dieselPrice != null }
        Log.d("GasStationRepository", "Parsed ${stations.size} stations total, ${result.size} with prices")
        return result
    }

    private fun processStations(
        rawStations: List<GasStation>,
        userLocation: Location?,
        fuelType: String,
        maxStations: Int,
        radiusKm: Double?,
        region: String? = null,
        nearestOnly: Boolean = false
    ): List<GasStation> {
        var filteredStations = rawStations.filter { it.getPrice(fuelType) != null }

        if (region != null) {
            filteredStations = filteredStations.filter {
                it.region?.contains(region, ignoreCase = true) == true
            }
            Log.d("GasStationRepository", "${filteredStations.size} stations in region '$region'")
        }

        if (userLocation != null) {
            val userLat = userLocation.latitude
            val userLon = userLocation.longitude

            filteredStations = filteredStations.map { station ->
                val distance = haversineKm(userLat, userLon, station.latitude, station.longitude)
                station.copy(distanceKm = distance)
            }

            if (radiusKm != null) {
                filteredStations = filteredStations.filter { it.distanceKm != null && it.distanceKm <= radiusKm }
            }

            if (nearestOnly) {
                // Circle mode: the N closest stations; the circle grows to reach the Nth.
                return filteredStations.sortedBy { it.distanceKm }.take(maxStations)
            }

            // Normalize prices and distances for ranking
            val prices = filteredStations.mapNotNull { it.getPrice(fuelType) }
            val distances = filteredStations.mapNotNull { it.distanceKm }

            val minPrice = prices.minOrNull() ?: 0.0
            val maxPrice = prices.maxOrNull() ?: 0.0
            val minDistance = distances.minOrNull() ?: 0.0
            val maxDistance = distances.maxOrNull() ?: 0.0

            val PRICE_WEIGHT = 0.7
            val DISTANCE_WEIGHT = 0.3

            filteredStations = filteredStations.map { station ->
                val priceScore = if (maxPrice == minPrice) 0.0 else
                    ((station.getPrice(fuelType) ?: Double.MAX_VALUE) - minPrice) / (maxPrice - minPrice)
                val distanceScore = if (maxDistance == minDistance) 0.0 else
                    ((station.distanceKm ?: Double.MAX_VALUE) - minDistance) / (maxDistance - minDistance)

                val combinedScore = (PRICE_WEIGHT * priceScore) + (DISTANCE_WEIGHT * distanceScore)
                station.copy(combinedScore = combinedScore)
            }.sortedBy { it.combinedScore }

        } else {
            // If no user location, just sort by price
            filteredStations = filteredStations.sortedBy { it.getPrice(fuelType) }
        }

        return filteredStations.take(maxStations)
    }
}
