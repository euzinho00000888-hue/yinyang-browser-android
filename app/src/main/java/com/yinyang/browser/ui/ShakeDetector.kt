package com.yinyang.browser.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/** Detecta agitar o celular com força, várias vezes seguidas (para o botão de pânico). */
class ShakeDetector(private val onShake: () -> Unit) : SensorEventListener {
    private var count = 0
    private var windowStart = 0L
    private var lastPeak = 0L

    override fun onSensorChanged(event: SensorEvent) {
        val g = sqrt(
            event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2]
        ) / SensorManager.GRAVITY_EARTH
        if (g < 2.8f) return
        val now = System.currentTimeMillis()
        if (now - lastPeak < 150) return
        lastPeak = now
        if (now - windowStart > 1500) { count = 0; windowStart = now }
        count++
        if (count >= 4) { count = 0; onShake() }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
