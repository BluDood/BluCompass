package com.bludood.blucompass

import android.app.Application
import android.content.Context
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bludood.blucompass.location.DeclinationProvider
import com.bludood.blucompass.sensor.CompassSensorManager
import com.bludood.blucompass.sensor.HeadingFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CompassUiState(
    val hasCompass: Boolean = true,
    /** Continuous (unwrapped) heading in degrees, already offset when true north is active. */
    val headingContinuous: Float? = null,
    val accuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
    val trueNorthEnabled: Boolean = true,
    /** Local declination in degrees (east positive), null until a location is known. */
    val declination: Float? = null,
    val locationGranted: Boolean = false,
) {
    val headingDegrees: Float? get() = headingContinuous?.let { HeadingFilter.normalize(it) }
    val usingTrueNorth: Boolean get() = trueNorthEnabled && declination != null
    val needsCalibration: Boolean get() = accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM

    val accuracyLabel: String
        get() = when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High"
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low"
            else -> "Uncalibrated"
        }
}

class CompassViewModel(application: Application) : AndroidViewModel(application) {

    val sensors = CompassSensorManager(application)
    private val declinationProvider = DeclinationProvider(application)
    private val prefs = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val trueNorthEnabled = MutableStateFlow(prefs.getBoolean(KEY_TRUE_NORTH, true))
    private val declination = MutableStateFlow<Float?>(null)
    private val locationGranted = MutableStateFlow(declinationProvider.hasPermission())

    private var declinationJob: Job? = null

    val uiState: StateFlow<CompassUiState> = combine(
        sensors.heading, sensors.accuracy, trueNorthEnabled, declination, locationGranted,
    ) { heading, accuracy, trueNorth, declination, granted ->
        val offset = if (trueNorth && declination != null) declination else 0f
        CompassUiState(
            hasCompass = sensors.hasCompass,
            headingContinuous = heading?.plus(offset),
            accuracy = accuracy,
            trueNorthEnabled = trueNorth,
            declination = declination,
            locationGranted = granted,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        CompassUiState(hasCompass = sensors.hasCompass, locationGranted = declinationProvider.hasPermission()),
    )

    fun startSensors() = sensors.start()

    fun stopSensors() = sensors.stop()

    fun setTrueNorthEnabled(enabled: Boolean) {
        trueNorthEnabled.value = enabled
        prefs.edit().putBoolean(KEY_TRUE_NORTH, enabled).apply()
    }

    /** Re-checks permission and recomputes declination; safe to call on every resume. */
    fun refreshDeclination() {
        locationGranted.value = declinationProvider.hasPermission()
        if (!locationGranted.value || declinationJob?.isActive == true) return
        declinationJob = viewModelScope.launch {
            declinationProvider.currentDeclination()?.let { declination.value = it }
        }
    }

    private companion object {
        const val KEY_TRUE_NORTH = "true_north_enabled"
    }
}
