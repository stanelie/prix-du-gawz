package com.stanelie.qcfuel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GeoJsonFeatureCollection(
    val type: String,
    val features: List<GeoJsonFeature>
)

@Serializable
data class GeoJsonFeature(
    val type: String,
    val properties: Properties,
    val geometry: Geometry
)

@Serializable
data class Properties(
    @SerialName("Name") val name: String? = null,
    @SerialName("brand") val brand: String? = null,
    @SerialName("Address") val address: String? = null,
    @SerialName("Region") val region: String? = null,
    @SerialName("PostalCode") val postalCode: String? = null,
    @SerialName("Status") val status: String? = null,
    @SerialName("Prices") val prices: List<PriceInfo>? = null
)

@Serializable
data class PriceInfo(
    @SerialName("GasType") val gasType: String,
    @SerialName("Price") val price: String? = null,
    @SerialName("IsAvailable") val isAvailable: Boolean
)

@Serializable
data class Geometry(
    val type: String,
    val coordinates: List<Double> // [longitude, latitude]
)
