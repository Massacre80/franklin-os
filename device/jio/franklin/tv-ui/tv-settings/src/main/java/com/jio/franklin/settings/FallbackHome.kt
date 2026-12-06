package com.jio.franklin.settings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.UserManager

/**
 * Direct-boot-safe FallbackHome replacement (replaces legacy TvSettings FallbackHome
 * when FranklinTvSettings overrides TvSettings).
 */
class FallbackHome : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val um = getSystemService(UserManager::class.java)
        if (um?.isUserUnlocked == true) {
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            runCatching { startActivity(home) }
            finish()
        }
    }
}
