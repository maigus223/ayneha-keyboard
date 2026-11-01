// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 MAIGUS

package com.ayneha.keyboard

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat

class MainActivity : AppCompatActivity() {

    /** Mise à jour depuis ayneha.org : tirer l'écran vers le bas (voir MiseAJourUi.kt). */
    private lateinit var maj: MiseAJourUi

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<android.widget.Button>(R.id.btnEnable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<android.widget.Button>(R.id.btnTest).setOnClickListener {
            startActivity(Intent(this, TestActivity::class.java))
        }
        findViewById<android.widget.Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<android.widget.ImageButton>(R.id.btnInfo).setOnClickListener {
            startActivity(Intent(this, PrivacyActivity::class.java))
        }

        findViewById<android.widget.TextView>(R.id.fontSupportWarning).visibility =
            if (DeviceFontSupport.isNativelySupported()) android.view.View.GONE else android.view.View.VISIBLE

        maj = MiseAJourUi(
            this,
            accent = ContextCompat.getColor(this, R.color.accent_color),
            fond = ContextCompat.getColor(this, R.color.composition_bg),
            encre = ContextCompat.getColor(this, R.color.text_primary),
            police = ResourcesCompat.getFont(this, R.font.ayneha_pro)
        )
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        maj.surToucher(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        if (::maj.isInitialized) maj.surReprise()
    }
}
