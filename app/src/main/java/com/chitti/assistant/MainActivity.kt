package com.chitti.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("chitti_prefs", Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
            setBackgroundColor(Color.parseColor("#0B132B"))
        }

        val title = TextView(this).apply {
            text = "🤖 CHITTI AI ASSISTANT"
            textSize = 24f
            setTextColor(Color.parseColor("#00F5D4"))
        }

        val keyInput = EditText(this).apply {
            hint = "Paste Gemini API Key here"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("api_key", ""))
        }

        val saveKeyBtn = Button(this).apply {
            text = "1. Save Gemini API Key"
            setOnClickListener {
                prefs.edit().putString("api_key", keyInput.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity, "API Key Saved!", Toast.LENGTH_SHORT).show()
            }
        }

        val micBtn = Button(this).apply {
            text = "2. Allow Microphone (Voice)"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                } else {
                    Toast.makeText(this@MainActivity, "Mic already enabled!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val overlayBtn = Button(this).apply {
            text = "3. Allow Floating Bubble Overlay"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    Toast.makeText(this@MainActivity, "Overlay already enabled!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val accBtn = Button(this).apply {
            text = "4. Turn On Chitti in Accessibility"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val launchBubbleBtn = Button(this).apply {
            text = "🚀 Launch Floating Chitti Bubble"
            setOnClickListener {
                val svc = ChittiService.instance
                if (svc == null) {
                    Toast.makeText(this@MainActivity, "Enable Chitti in Accessibility first (Step 4)!", Toast.LENGTH_LONG).show()
                } else if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Enable Overlay permission first (Step 3)!", Toast.LENGTH_LONG).show()
                } else {
                    svc.showFloatingBubble()
                    Toast.makeText(this@MainActivity, "Chitti bubble active! Tap it anytime.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        listOf(title, keyInput, saveKeyBtn, micBtn, overlayBtn, accBtn, launchBubbleBtn).forEach {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 28 }
            layout.addView(it, lp)
        }

        setContentView(ScrollView(this).apply { addView(layout) })
    }
}
