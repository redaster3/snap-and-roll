package com.mobilecourse.snaproll

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mobilecourse.snaproll.presentation.SnapRollApp
import com.mobilecourse.snaproll.presentation.theme.SnapRollTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SnapRollApplication).container
        setContent {
            SnapRollTheme {
                SnapRollApp(container = container)
            }
        }
    }
}
