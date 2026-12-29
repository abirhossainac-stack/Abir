package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.QPaperWebScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.parseColor("#14213D")),
      navigationBarStyle = SystemBarStyle.light(
        Color.parseColor("#F7F4EC"),
        Color.parseColor("#14213D"),
      ),
    )
    setContent {
      MyApplicationTheme {
        QPaperWebScreen()
      }
    }
  }
}
