package com.meriawaaz.assistant.ui

import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.meriawaaz.assistant.MeriAwaazApp
import com.meriawaaz.assistant.R
import com.meriawaaz.assistant.ui.fragments.CommandsFragment
import com.meriawaaz.assistant.ui.fragments.HomeFragment
import com.meriawaaz.assistant.ui.fragments.PluginsFragment
import com.meriawaaz.assistant.ui.fragments.SettingsFragment
import com.meriawaaz.assistant.ui.fragments.VoiceLockFragment
import com.meriawaaz.assistant.util.PermissionHelper

class MainActivity : AppCompatActivity() {

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val current = supportFragmentManager.findFragmentById(R.id.fragment_container)
        if (current is SettingsFragment) current.refreshPermissions()
        if (current is HomeFragment) current.refreshBadges()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Enable crisp Urdu RTL layout direction
        window.decorView.layoutDirection =
            if (MeriAwaazApp.instance.settings.uiLanguage == "ur") View.LAYOUT_DIRECTION_RTL
            else View.LAYOUT_DIRECTION_LTR

        setContentView(R.layout.activity_main)

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_nav)
        if (savedInstanceState == null) {
            showFragment(HomeFragment())
        }

        bottomNav.setOnItemSelectedListener { item ->
            val fragment: Fragment = when (item.itemId) {
                R.id.nav_home -> HomeFragment()
                R.id.nav_commands -> CommandsFragment()
                R.id.nav_plugins -> PluginsFragment()
                R.id.nav_voicelock -> VoiceLockFragment()
                R.id.nav_settings -> SettingsFragment()
                else -> HomeFragment()
            }
            showFragment(fragment)
            true
        }
    }

    fun showFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .commit()
    }

    fun requestAllRuntimePermissions() {
        permLauncher.launch(PermissionHelper.getRequiredRuntimePermissions())
    }

    fun navigateToHomeAndRun(commandText: String) {
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_nav)
        bottomNav.selectedItemId = R.id.nav_home
        val frag = HomeFragment().apply {
            arguments = Bundle().apply { putString(HomeFragment.ARG_RUN_COMMAND, commandText) }
        }
        showFragment(frag)
    }
}
