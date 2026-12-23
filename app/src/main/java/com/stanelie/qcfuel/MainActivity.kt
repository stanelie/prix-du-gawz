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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.stanelie.qcfuel.ui.theme.QcfuelTheme
import kotlinx.coroutines.launch
import kotlin.math.cos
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

    var selectedFuelType by remember { mutableStateOf(prefs.getString("selectedFuelType", "Ordinaire") ?: "Ordinaire") }
    var selectedRegion by remember { mutableStateOf(prefs.getString("selectedRegion", "Capitale-Nationale") ?: "Capitale-Nationale") }
    var filterMode by remember {
        val saved = prefs.getString("filterMode", MODE_REGION) ?: MODE_REGION
        // "Rayon" is hidden for now; anyone who had it lands on the circle mode.
        mutableStateOf(if (saved == MODE_RADIUS) MODE_POSITION else saved)
    }
    // A long-press on the map drops a pin that replaces the user's position as the search centre.
    // Costco needs a membership, so let people hide it.
    var excludeCostco by remember { mutableStateOf(prefs.getBoolean("excludeCostco", false)) }
    var pinLocation by remember { mutableStateOf<LatLng?>(null) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var forceNextRefresh by remember { mutableStateOf(false) }
    var selectedRadiusKm by remember { mutableStateOf(prefs.getFloat("selectedRadiusKm", 10f).toDouble()) }
    var maxStationsToShow by remember { mutableIntStateOf(5) }

    var showPreferences by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var stationsMenuExpanded by remember { mutableStateOf(false) }
    var radiusMenuExpanded by remember { mutableStateOf(false) }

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

    // Where distances are measured from: the dropped pin, else the user.
    val searchCenter: LatLng? = pinLocation ?: userLocation?.let { LatLng(it.latitude, it.longitude) }
    // In circle mode the radius is however far the Nth-closest station is.
    val circleRadiusKm: Double? = when {
        filterMode != MODE_POSITION -> null
        CIRCLE_BY_STATION_COUNT -> gasStations.mapNotNull { it.distanceKm }.maxOrNull()
        else -> selectedRadiusKm
    }

    val fetchAndFit: suspend (Location?, String, Int) -> Unit = { loc, fuelType, numStations ->
        isLoading = true
        try {
            val center = pinLocation?.let { pin ->
                Location("pin").apply { latitude = pin.latitude; longitude = pin.longitude }
            } ?: loc
            val regionFilter = if (filterMode == MODE_REGION) selectedRegion else null
            val byRadius = filterMode == MODE_POSITION && !CIRCLE_BY_STATION_COUNT
            val radiusFilter = if (byRadius) selectedRadiusKm else null
            val force = forceNextRefresh
            forceNextRefresh = false
            val fetchedStations = gasStationRepository.getGasStations(
                center, fuelType, if (byRadius) CIRCLE_MAX_STATIONS else numStations,
                radiusKm = radiusFilter,
                region = regionFilter,
                nearestOnly = filterMode == MODE_POSITION && CIRCLE_BY_STATION_COUNT,
                forceRefresh = force,
                excludeCostco = excludeCostco
            )
            gasStations.clear()
            gasStations.addAll(fetchedStations)

            // In radius mode fit the circle even when it holds no station.
            if (fetchedStations.isNotEmpty() || (byRadius && center != null)) {
                val boundsBuilder = LatLngBounds.builder()
                center?.let { c ->
                    boundsBuilder.include(LatLng(c.latitude, c.longitude))
                    // Fit the whole circle, not just the stations inside it.
                    val r = if (byRadius) selectedRadiusKm else fetchedStations.mapNotNull { it.distanceKm }.maxOrNull()
                    if (filterMode == MODE_POSITION && r != null) {
                        val dLat = r / 111.32
                        val dLon = r / (111.32 * cos(Math.toRadians(c.latitude)))
                        boundsBuilder.include(LatLng(c.latitude + dLat, c.longitude + dLon))
                        boundsBuilder.include(LatLng(c.latitude - dLat, c.longitude - dLon))
                    }
                }
                fetchedStations.forEach { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
                try {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120)
                    )
                } catch (e: Exception) {
                    Log.e("GasStationApp", "Camera fit failed", e)
                }
            }
        } finally {
            isLoading = false
        }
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

    LaunchedEffect(selectedFuelType, maxStationsToShow, selectedRegion, filterMode, selectedRadiusKm, pinLocation, refreshTrigger, excludeCostco) {
        if (userLocation != null || gasStations.isNotEmpty()) {
            fetchAndFit(userLocation, selectedFuelType, maxStationsToShow)
        }
    }

    LaunchedEffect(filterMode, selectedRegion, selectedRadiusKm, selectedFuelType, excludeCostco) {
        prefs.edit()
            .putBoolean("excludeCostco", excludeCostco)
            .putString("filterMode", filterMode)
            .putString("selectedFuelType", selectedFuelType)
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
                uiSettings = MapUiSettings(zoomControlsEnabled = true, zoomGesturesEnabled = true),
                onMapLongClick = { pinLocation = it }
            ) {
                if (searchCenter != null && circleRadiusKm != null) {
                    Circle(
                        center = searchCenter,
                        radius = circleRadiusKm * 1000.0,
                        strokeColor = Color(0xCC1565C0),
                        strokeWidth = 4f,
                        fillColor = Color(0x221565C0)
                    )
                }
                pinLocation?.let {
                    Marker(
                        state = rememberUpdatedMarkerState(position = it),
                        title = "Centre de recherche",
                        snippet = "Appuie sur ⌖ pour revenir à ta position",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
                    )
                }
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
                // Row 1: Radius (or station count) | (spacer) | Preferences
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Hidden for now, kept for CIRCLE_BY_STATION_COUNT.
                    if (CIRCLE_BY_STATION_COUNT) Box(modifier = Modifier.shadow(4.dp, RoundedCornerShape(8.dp))) {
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
                    // The radius only means something around a position, not for a region.
                    if (!CIRCLE_BY_STATION_COUNT && filterMode == MODE_POSITION) Box(modifier = Modifier.shadow(4.dp, RoundedCornerShape(8.dp))) {
                        Button(
                            onClick = { radiusMenuExpanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xE8F5F5F5), contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF888888)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("${selectedRadiusKm.toInt()} km")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(
                            expanded = radiusMenuExpanded,
                            onDismissRequest = { radiusMenuExpanded = false },
                            modifier = Modifier.background(Color(0xE8F5F5F5)).border(1.dp, Color(0xFF888888), RoundedCornerShape(8.dp))
                        ) {
                            RADIUS_OPTIONS_KM.forEach { km ->
                                DropdownMenuItem(text = { Text("$km km", color = Color.Black) }, onClick = { selectedRadiusKm = km.toDouble(); radiusMenuExpanded = false })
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
                // "My location": drop the pin, re-centre on the user, fetch fresh prices.
                IconButton(onClick = {
                    if (!isLoading) scope.launch {
                        refreshLocation()
                        pinLocation = null
                        forceNextRefresh = true
                        refreshTrigger++
                    }
                }) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF444444), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.MyLocation, contentDescription = "Ma position", tint = Color.Black)
                    }
                }
            }

            if (showPreferences) {
                PreferencesDialog(
                    fuelType = selectedFuelType,
                    onFuelTypeChange = { selectedFuelType = it },
                    excludeCostco = excludeCostco,
                    onExcludeCostcoChange = { excludeCostco = it },
                    filterMode = filterMode,
                    onFilterModeChange = { filterMode = it },
                    selectedRegion = selectedRegion,
                    onRegionChange = { selectedRegion = it },
                    onDismiss = { showPreferences = false }
                )
            }
        }
    }
}

const val MODE_REGION = "Région"
const val MODE_POSITION = "Position"
const val MODE_RADIUS = "Rayon"

// Circle mode is sized by a radius picked from the top-bar button.
// Flip to true to go back to the "N stations" button, where the circle
// grows to reach the Nth-nearest station instead.
const val CIRCLE_BY_STATION_COUNT = false

val RADIUS_OPTIONS_KM = listOf(2, 5, 10, 25, 50, 100)

// Most stations drawn inside the radius (cheapest first, by price/distance
// score); a big radius in Montréal would otherwise put hundreds of pins up.
const val CIRCLE_MAX_STATIONS = 40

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
    fuelType: String,
    onFuelTypeChange: (String) -> Unit,
    excludeCostco: Boolean,
    onExcludeCostcoChange: (Boolean) -> Unit,
    filterMode: String,
    onFilterModeChange: (String) -> Unit,
    selectedRegion: String,
    onRegionChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var regionMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Préférences") },
        text = {
            // Scrolls: the settings outgrew a phone screen once the Costco toggle arrived.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Carburant", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                // Stacked: three options side by side don't fit a phone-width dialog.
                Column {
                    listOf("Ordinaire", "Super", "Diesel").forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = fuelType == option, onClick = { onFuelTypeChange(option) })
                        ) {
                            RadioButton(selected = fuelType == option, onClick = { onFuelTypeChange(option) })
                            Text(option, fontSize = 14.sp)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cacher les Costco", modifier = Modifier.weight(1f))
                    Switch(checked = excludeCostco, onCheckedChange = onExcludeCostcoChange)
                }

                Text("Chercher autour de", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Région", modifier = Modifier.padding(end = 8.dp))
                    Switch(
                        checked = filterMode != MODE_REGION,
                        onCheckedChange = { onFilterModeChange(if (it) MODE_POSITION else MODE_REGION) }
                    )
                    Text("Ma position", modifier = Modifier.padding(start = 8.dp))
                }
                if (filterMode != MODE_REGION) {
                    Text(
                        "Le cercle part de ta position, ou d'une épingle (appui long sur la carte). " +
                            if (CIRCLE_BY_STATION_COUNT) "Plus tu demandes de stations, plus il s'élargit."
                            else "Choisis son rayon avec le bouton en haut à gauche.",
                        fontSize = 12.sp,
                        color = Color(0xFF555555)
                    )
                }

                if (filterMode == MODE_REGION) Box {
                    Button(
                        onClick = { regionMenuExpanded = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF0F0F0), contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF888888)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(
                            selectedRegion,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(
                        expanded = regionMenuExpanded,
                        onDismissRequest = { regionMenuExpanded = false }
                    ) {
                        quebecRegions.forEach { r ->
                            DropdownMenuItem(text = { Text(r) }, onClick = { onRegionChange(r); regionMenuExpanded = false })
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
