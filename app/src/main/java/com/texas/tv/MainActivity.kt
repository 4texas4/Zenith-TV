package com.texas.tv

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

// Entry point — immediately hands off to HomeActivity
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
