package com.example.airtransfer

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val title = TextView(this).apply {
            text = "AirTransfer"
            textSize = 28f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }

        val status = TextView(this).apply {
            text = "Choose a photo to get started"
            textSize = 16f
            gravity = Gravity.CENTER
        }

        val choosePhoto = Button(this).apply {
            text = "Choose photo"
            setOnClickListener {
                status.text = "Photo selection will be added next"
            }
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            addView(title)
            addView(status)
            addView(choosePhoto)
        }

        setContentView(layout)
    }
}
