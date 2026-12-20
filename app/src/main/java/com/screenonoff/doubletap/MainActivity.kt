package com.screenonoff.doubletap

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var switchFloatingLock: SwitchMaterial
    private lateinit var switchProximityWake: SwitchMaterial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        switchFloatingLock = findViewById(R.id.switchFloatingLock)
        switchProximityWake = findViewById(R.id.switchProximityWake)

        findViewById<MaterialButton>(R.id.btnOverlayPerm).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<MaterialButton>(R.id.btnAccessibilityPerm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        switchProximityWake.isChecked = prefs.getBoolean("proximity_wake", false)

        switchFloatingLock.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (!Settings.canDrawOverlays(this)) {
                    switchFloatingLock.isChecked = false
                    Toast.makeText(this, "Grant Overlay Permission first", Toast.LENGTH_SHORT).show()
                    return@setOnCheckedChangeListener
                }
                val serviceIntent = Intent(this, DoubleTapOverlayService::class.java).apply {
                    putExtra(DoubleTapOverlayService.EXTRA_WAKE_ENABLED, switchProximityWake.isChecked)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } else {
                stopService(Intent(this, DoubleTapOverlayService::class.java))
            }
        }

        switchProximityWake.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("proximity_wake", isChecked).apply()
            if (DoubleTapOverlayService.isRunning) {
                val serviceIntent = Intent(this, DoubleTapOverlayService::class.java).apply {
                    action = DoubleTapOverlayService.ACTION_UPDATE_WAKE
                    putExtra(DoubleTapOverlayService.EXTRA_WAKE_ENABLED, isChecked)
                }
                startService(serviceIntent)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val hasOverlay = Settings.canDrawOverlays(this)
        tvOverlayStatus.text = if (hasOverlay) {
            "Overlay Permission: Granted"
        } else {
            "Overlay Permission: Not Granted"
        }

        val hasAccessibility = LockAccessibilityService.instance != null
        tvAccessibilityStatus.text = if (hasAccessibility) {
            "Accessibility Service: Enabled"
        } else {
            "Accessibility Service: Disabled"
        }

        switchFloatingLock.isChecked = DoubleTapOverlayService.isRunning
    }
}
