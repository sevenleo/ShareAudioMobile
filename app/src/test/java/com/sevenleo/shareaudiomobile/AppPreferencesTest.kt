package com.sevenleo.shareaudiomobile

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val preferences = AppPreferences.settings(context)

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
    }

    @Test
    fun darkThemeDefaultsToLightWhenUnset() {
        assertFalse(AppPreferences.readDarkTheme(preferences))
    }

    @Test
    fun darkThemePersistsExplicitUserChoice() {
        AppPreferences.writeDarkTheme(preferences, true)
        assertTrue(AppPreferences.readDarkTheme(preferences))

        AppPreferences.writeDarkTheme(preferences, false)
        assertFalse(AppPreferences.readDarkTheme(preferences))
    }

    @Test
    fun audioModePersistsStoredValidMode() {
        AudioMode.write(preferences, AudioMode.FAST)

        assertEquals(AudioMode.FAST, AudioMode.readStoredOrDefault(preferences))
        assertEquals(AudioMode.FAST.publicValue, preferences.getString(AudioMode.PREF_KEY, null))
    }

    @Test
    fun audioModeResetsMissingOrInvalidValueToEfficient() {
        assertEquals(AudioMode.EFFICIENT, AudioMode.readStoredOrDefault(preferences))
        assertEquals(AudioMode.EFFICIENT.publicValue, preferences.getString(AudioMode.PREF_KEY, null))

        preferences.edit().putString(AudioMode.PREF_KEY, "invalid").commit()

        assertEquals(AudioMode.EFFICIENT, AudioMode.readStoredOrDefault(preferences))
        assertEquals(AudioMode.EFFICIENT.publicValue, preferences.getString(AudioMode.PREF_KEY, null))
    }
}
