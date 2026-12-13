package com.example.screentranslator.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.screentranslator.R
import com.example.screentranslator.service.OverlayService
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider

class MainActivity : AppCompatActivity() {

    private lateinit var startButton: MaterialButton
    private lateinit var statusText: TextView
    private lateinit var opacitySlider: Slider
    private lateinit var fontSlider: Slider

    private val requiredPermissions: Array<String>
        get() {
            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            return permissions.toTypedArray()
        }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.RECORD_AUDIO] == true) {
            checkOverlayAndStartService()
        } else {
            Toast.makeText(this, "يلزم منح إذن الميكروفون لالتقاط صوت اللايف وترجمته!", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        startButton = findViewById(R.id.startButton)
        statusText = findViewById(R.id.statusText)
        opacitySlider = findViewById(R.id.opacitySlider)
        fontSlider = findViewById(R.id.fontSlider)

        startButton.setOnClickListener {
            val missingPermissions = requiredPermissions.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missingPermissions.isEmpty()) {
                checkOverlayAndStartService()
            } else {
                permissionLauncher.launch(missingPermissions.toTypedArray())
            }
        }
    }

    private fun checkOverlayAndStartService() {
        if (Settings.canDrawOverlays(this)) {
            val serviceIntent = Intent(this, OverlayService::class.java).apply {
                putExtra("opacity", opacitySlider.value)
                putExtra("fontSize", fontSlider.value)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            statusText.text = "مترجم صوت اللايف نشط! افتح اللايف الآن."
        } else {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
        }
    }
}
