package com.stanelie.qcfuel

import android.location.Location

data class GasStation(
    val id: String,
    val name: String,
    val brand: String? = null,
    val address: String,
    val region: String?,
    val latitude: Double,
    val longitude: Double,
    val regularPrice: Double?,
    val superPrice: Double?,
    val dieselPrice: Double?,
    val distanceKm: Double? = null, // Calculated distance from user
    val combinedScore: Double? = null // For ranking
) {
    // Most Costco names start with "Costco", but not all ("Station d'essence
    // Costco" in Montréal), so the brand field is checked too.
    val isCostco: Boolean
        get() = name.trim().startsWith("Costco", ignoreCase = true) ||
            brand?.trim().equals("Costco", ignoreCase = true)

    // Helper to get price by fuel type
    fun getPrice(fuelType: String): Double? {
        return when (fuelType) {
            "Ordinaire" -> regularPrice
            "Super" -> superPrice
            "Diesel" -> dieselPrice
            else -> null
        }
    }
}
