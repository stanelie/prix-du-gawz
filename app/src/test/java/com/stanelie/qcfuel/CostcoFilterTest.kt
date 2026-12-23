package com.stanelie.qcfuel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CostcoFilterTest {
    private fun station(name: String, brand: String?) =
        GasStation(id = name, name = name, brand = brand, address = "", region = null,
            latitude = 0.0, longitude = 0.0, regularPrice = 1.0, superPrice = null, dieselPrice = null)

    @Test fun nameStartingWithCostco() = assertTrue(station("Costco Sainte-Foy", "Costco").isCostco)

    // Real entry in the Régie data (Montréal): the name doesn't start with Costco.
    @Test fun costcoBrandWithOtherName() = assertTrue(station("Station d'essence Costco", "Costco").isCostco)

    @Test fun nameOnlyNoBrand() = assertTrue(station("Costco Québec", null).isCostco)

    @Test fun otherStation() = assertFalse(station("Couche-Tard #502", "Couche-Tard").isCostco)
}
