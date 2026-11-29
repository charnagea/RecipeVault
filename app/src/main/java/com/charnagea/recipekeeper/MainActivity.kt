package com.charnagea.recipekeeper

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.charnagea.recipekeeper.ui.RecipeApp
import com.charnagea.recipekeeper.ui.RecipeTheme
import com.charnagea.recipekeeper.ui.RecipeViewModel

class MainActivity : ComponentActivity() {
    private val vm: RecipeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        addOnNewIntentListener { handleShare(it) }
        setContent { RecipeTheme { RecipeApp(vm) } }
    }

    /** "Share → Recipe Keeper" from the browser or any app. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        vm.importFromShare(text)
    }
}
