package com.screenonoff.doubletap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

class DoubleTapOverlayService : Service(), SensorEventListener {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var sensorManager: SensorManager
    private var proximitySensor: Sensor? = null
    private lateinit var powerManager: PowerManager

    private var proximityWakeEnabled = false
    private var lastNearTime = 0L

    companion object {
        const val CHANNEL_ID = "double_tap_service_channel"
        const val ACTION_UPDATE_WAKE = "com.screenonoff.doubletap.UPDATE_WAKE"
        const val EXTRA_WAKE_ENABLED = "wake_enabled"
        var isRunning = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        powerManager = getSystemService(POWER_SERVICE) as PowerManager

        createNotificationChannel()
        startForeground(101, buildNotification())
        setupFloatingOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        proximityWakeEnabled = intent?.getBooleanExtra(
            EXTRA_WAKE_ENABLED,
            prefs.getBoolean("proximity_wake", false)
        ) ?: prefs.getBoolean("proximity_wake", false)

        updateSensorRegistration()
        return START_STICKY
    }

    private fun updateSensorRegistration() {
        sensorManager.unregisterListener(this)
        if (proximityWakeEnabled && proximitySensor != null) {
            sensorManager.registerListener(
                this,
                proximitySensor,
                SensorManager.SENSOR_DELAY_NORMAL
            )
        }
    }

    private fun setupFloatingOverlay() {
        val tv = TextView(this).apply {
            text = "2x"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(140, 56, 189, 248))
                setStroke(2, Color.argb(200, 255, 255, 255))
            }
        }

        val sizePx = (52 * resources.displayMetrics.density).toInt()
        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 300
        }

        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val locked = LockAccessibilityService.instance?.lockScreenNow() ?: false
                if (!locked) {
                    Toast.makeText(
                        this@DoubleTapOverlayService,
                        "Enable Accessibility Service to lock screen",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return true
            }
        })

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        tv.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(tv, params)
                    true
                }
                else -> false
            }
        }

        overlayView = tv
        windowManager.addView(tv, params)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!proximityWakeEnabled || event == null) return
        if (event.sensor.type == Sensor.TYPE_PROXIMITY) {
            val maxRange = proximitySensor?.maximumRange ?: 5f
            val isNear = event.values[0] < maxRange
            val now = System.currentTimeMillis()
            if (isNear) {
                lastNearTime = now
            } else {
                // Hand waved away within 1.2s -> wake screen if currently off
                if (now - lastNearTime in 50..1200 && !powerManager.isInteractive) {
                    @Suppress("DEPRECATION")
                    val wakeLock = powerManager.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "DoubleTap:ProximityWake"
                    )
                    wakeLock.acquire(3000L)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        sensorManager.unregisterListener(this)
        overlayView?.let { windowManager.removeView(it) }
        overlayView = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Double Tap Screen Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Double Tap Screen On/Off")
            .setContentText("Floating double-tap lock is active")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
    }
}
