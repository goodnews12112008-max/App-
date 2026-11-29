package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.firebase.configureAppCheck
import com.example.ui.AgencyRootApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must execute BEFORE any Firebase.ai, Firestore, or ViewModel initialization
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            AgencyRootApp()
        }
    }
}
