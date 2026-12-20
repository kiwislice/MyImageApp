package com.example.myimageapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.myimageapp.ui.AlbumBrowserApp
import com.example.myimageapp.ui.theme.MyImageAppTheme

/**
 * 應用程式主 Activity，掛載 Jetpack Compose 介面並啟用邊到邊（Edge-to-Edge）顯示。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyImageAppTheme {
                AlbumBrowserApp()
            }
        }
    }
}
