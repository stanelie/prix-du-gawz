package com.stanelie.qcfuel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.stanelie.qcfuel.ui.theme.QcfuelTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            Log.d("MainActivity", "Location permission granted")
        } else {
            Log.e("MainActivity", "Location permission denied")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        if (!checkLocationPermissions()) {
            requestLocationPermissions()
        }

        setContent {
            QcfuelTheme {
                GasStationApp(fusedLocationClient = fusedLocationClient)
            }
        }
    }

    private fun checkLocationPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermissions() {
        requestPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GasStationApp(fusedLocationClient: FusedLocationProviderClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var userLocation by remember { mutableStateOf<Location?>(null) }
    val gasStations = remember { mutableStateListOf<GasStation>() }

    val prefs = remember { context.getSharedPreferences("qcfuel_prefs", Context.MODE_PRIVATE) }

    var selectedFuelType by remember { mutableStateOf("Ordinaire") }
    var selectedRegion by remember { mutableStateOf(prefs.getString("selectedRegion", "Capitale-Nationale") ?: "Capitale-Nationale") }
    var filterMode by remember { mutableStateOf(prefs.getString("filterMode", "Région") ?: "Région") }
    var selectedRadiusKm by remember { mutableStateOf(prefs.getFloat("selectedRadiusKm", 25f).toDouble()) }
    var maxStationsToShow by remember { mutableIntStateOf(5) }

    var showPreferences by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var fuelMenuExpanded by remember { mutableStateOf(false) }
    var stationsMenuExpanded by remember { mutableStateOf(false) }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(0.0, 0.0), 10f)
    }

    val gasStationRepository = remember { GasStationRepository() }

    val refreshLocation: suspend () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            try {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .build()
                val location = fusedLocationClient.getCurrentLocation(request, null).await()
                location?.let { userLocation = it }
            } catch (e: Exception) {
                Log.e("GasStationApp", "Failed to refresh location", e)
            }
        }
    }

    val fetchAndFit: suspend (Location?, String, Int) -> Unit = { loc, fuelType, numStations ->
        isLoading = true
        val regionFilter = if (filterMode == "Région") selectedRegion else null
        val radiusFilter = if (filterMode == "Rayon") selectedRadiusKm else null
        val fetchedStations = gasStationRepository.getGasStations(loc, fuelType, numStations, radiusKm = radiusFilter, region = regionFilter)
        gasStations.clear()
        gasStations.addAll(fetchedStations)

        if (fetchedStations.isNotEmpty()) {
            val boundsBuilder = LatLngBounds.builder()
            loc?.let { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
            fetchedStations.forEach { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
            try {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120)
                )
            } catch (e: Exception) {
                Log.e("GasStationApp", "Camera fit failed", e)
            }
        }
        isLoading = false
    }

    LaunchedEffect(Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            try {
                var location: Location? = fusedLocationClient.lastLocation.await()
                if (location == null) {
                    val request = CurrentLocationRequest.Builder()
                        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                        .build()
                    location = fusedLocationClient.getCurrentLocation(request, null).await()
                }
                location?.let { userLocation = it }
            } catch (e: Exception) {
                Log.e("GasStationApp", "Failed to get location", e)
            }
        }
        fetchAndFit(userLocation, selectedFuelType, maxStationsToShow)
    }

    LaunchedEffect(selectedFuelType, maxStationsToShow, selectedRegion, filterMode, selectedRadiusKm) {
        if (userLocation != null || gasStations.isNotEmpty()) {
            fetchAndFit(userLocation, selectedFuelType, maxStationsToShow)
        }
    }

    LaunchedEffect(filterMode, selectedRegion, selectedRadiusKm) {
        prefs.edit()
            .putString("filterMode", filterMode)
            .putString("selectedRegion", selectedRegion)
            .putFloat("selectedRadiusKm", selectedRadiusKm.toFloat())
            .apply()
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                uiSettings = MapUiSettings(zoomControlsEnabled = true, zoomGesturesEnabled = true)
            ) {
                val prices = gasStations.mapNotNull { station ->
                    when (selectedFuelType) {
                        "Ordinaire" -> station.regularPrice
                        "Super" -> station.superPrice
                        "Diesel" -> station.dieselPrice
                        else -> null
                    }
                }
                val minPrice = prices.minOrNull() ?: 0.0
                val maxPrice = prices.maxOrNull() ?: 0.0
                val priceRange = maxPrice - minPrice
                val greenColor = Color(0xFF2E7D32)
                val redColor = Color(0xFFC62828)

                gasStations.forEach { station ->
                    val markerState = rememberUpdatedMarkerState(position = LatLng(station.latitude, station.longitude))
                    val price = when (selectedFuelType) {
                        "Ordinaire" -> station.regularPrice
                        "Super" -> station.superPrice
                        "Diesel" -> station.dieselPrice
                        else -> null
                    }
                    val priceText = price?.let { "%.1f¢".format(it) } ?: "N/A"
                    val t = if (price == null || priceRange == 0.0) 0f
                            else ((price - minPrice) / priceRange).toFloat()
                    val pillColor = lerp(greenColor, redColor, t)
                    MarkerComposable(
                        keys = arrayOf(station.id, priceText, t),
                        state = markerState,
                        title = station.name,
                        snippet = station.address,
                        onClick = {
                            val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${station.latitude},${station.longitude}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, uri)
                            mapIntent.setPackage("com.google.android.apps.maps")
                            if (mapIntent.resolveActivity(context.packageManager) != null) {
                                context.startActivity(mapIntent)
                            } else {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }
                            true
                        }
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .background(pillColor, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = priceText,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = station.name,
                                color = Color(0xFF1A1A1A),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .background(Color(0xCCFFFFFF), RoundedCornerShape(3.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                userLocation?.let {
                    Marker(
                        state = rememberUpdatedMarkerState(position = LatLng(it.latitude, it.longitude)),
                        title = "You are here"
                    )
                }
            }

            // Top controls
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Row 1: Fuel | Stations | (spacer) | Preferences
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.shadow(4.dp, RoundedCornerShape(8.dp))) {
                        Button(
                            onClick = { fuelMenuExpanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xE8F5F5F5), contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF888888)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(selectedFuelType)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(
                            expanded = fuelMenuExpanded,
                            onDismissRequest = { fuelMenuExpanded = false },
                            modifier = Modifier.background(Color(0xE8F5F5F5)).border(1.dp, Color(0xFF888888), RoundedCornerShape(8.dp))
                        ) {
                            listOf("Ordinaire", "Super", "Diesel").forEach { option ->
                                DropdownMenuItem(text = { Text(option, color = Color.Black) }, onClick = { selectedFuelType = option; fuelMenuExpanded = false })
                            }
                        }
                    }
                    Box(modifier = Modifier.shadow(4.dp, RoundedCornerShape(8.dp))) {
                        Button(
                            onClick = { stationsMenuExpanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xE8F5F5F5), contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF888888)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("$maxStationsToShow stations")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(
                            expanded = stationsMenuExpanded,
                            onDismissRequest = { stationsMenuExpanded = false },
                            modifier = Modifier.background(Color(0xE8F5F5F5)).border(1.dp, Color(0xFF888888), RoundedCornerShape(8.dp))
                        ) {
                            listOf(1, 3, 5, 10, 15, 20, 30).forEach { n ->
                                DropdownMenuItem(text = { Text("$n stations", color = Color.Black) }, onClick = { maxStationsToShow = n; stationsMenuExpanded = false })
                            }
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .shadow(4.dp, RoundedCornerShape(50))
                            .background(Color(0xE8F5F5F5), RoundedCornerShape(50))
                            .border(1.dp, Color(0xFF888888), RoundedCornerShape(50))
                    ) {
                        IconButton(onClick = { showPreferences = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Préférences", tint = Color.Black)
                        }
                    }
                }

            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .shadow(4.dp, RoundedCornerShape(50))
                    .background(Color(0xE8F5F5F5), RoundedCornerShape(50))
                    .border(1.dp, Color(0xFF888888), RoundedCornerShape(50))
            ) {
                IconButton(onClick = { if (!isLoading) scope.launch { refreshLocation(); fetchAndFit(userLocation, selectedFuelType, maxStationsToShow) } }) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF444444), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.Black)
                    }
                }
            }

            if (showPreferences) {
                PreferencesDialog(
                    filterMode = filterMode,
                    onFilterModeChange = { filterMode = it },
                    selectedRegion = selectedRegion,
                    onRegionChange = { selectedRegion = it },
                    selectedRadiusKm = selectedRadiusKm,
                    onRadiusChange = { selectedRadiusKm = it },
                    onDismiss = { showPreferences = false }
                )
            }
        }
    }
}

val quebecRegions = listOf(
    "Abitibi-Témiscamingue",
    "Bas-Saint-Laurent",
    "Capitale-Nationale",
    "Centre-du-Québec",
    "Chaudière-Appalaches",
    "Côte-Nord",
    "Estrie",
    "Gaspésie–Îles-de-la-Madeleine",
    "Lanaudière",
    "Laurentides",
    "Laval",
    "Mauricie",
    "Montérégie",
    "Montréal",
    "Nord-du-Québec",
    "Outaouais",
    "Saguenay–Lac-Saint-Jean"
)

@Composable
fun PreferencesDialog(
    filterMode: String,
    onFilterModeChange: (String) -> Unit,
    selectedRegion: String,
    onRegionChange: (String) -> Unit,
    selectedRadiusKm: Double,
    onRadiusChange: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var regionMenuExpanded by remember { mutableStateOf(false) }
    var radiusMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Préférences") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Mode de filtre", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("Région", "Rayon").forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .selectable(selected = filterMode == mode, onClick = { onFilterModeChange(mode) })
                                .padding(end = 16.dp)
                        ) {
                            RadioButton(selected = filterMode == mode, onClick = { onFilterModeChange(mode) })
                            Text(mode, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }

                Text(if (filterMode == "Région") "Région" else "Rayon", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Box {
                    Button(
                        onClick = { if (filterMode == "Région") regionMenuExpanded = true else radiusMenuExpanded = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF0F0F0), contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF888888)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(
                            if (filterMode == "Région") selectedRegion else "${selectedRadiusKm.toInt()} km",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    if (filterMode == "Région") {
                        DropdownMenu(
                            expanded = regionMenuExpanded,
                            onDismissRequest = { regionMenuExpanded = false }
                        ) {
                            quebecRegions.forEach { r ->
                                DropdownMenuItem(text = { Text(r) }, onClick = { onRegionChange(r); regionMenuExpanded = false })
                            }
                        }
                    } else {
                        DropdownMenu(
                            expanded = radiusMenuExpanded,
                            onDismissRequest = { radiusMenuExpanded = false }
                        ) {
                            listOf(5, 10, 25, 50, 100, 200).forEach { km ->
                                DropdownMenuItem(text = { Text("$km km") }, onClick = { onRadiusChange(km.toDouble()); radiusMenuExpanded = false })
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                Text("Crédits", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Original Python script by Tobie Horswill", fontSize = 13.sp)
                Text("Claude.ai prompting by Stanislas Elie", fontSize = 13.sp)
                Text(
                    text = "Nozzle icons created by Handicon - Flaticon",
                    fontSize = 13.sp,
                    color = Color(0xFF1565C0),
                    modifier = Modifier.selectable(selected = false, onClick = {
                        uriHandler.openUri("https://www.flaticon.com/free-icons/nozzle")
                    })
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}
