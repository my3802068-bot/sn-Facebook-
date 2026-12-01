package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CountryFlagHelper
import com.example.data.EliteFirebaseRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("E lite", appName)
    }

    @Test
    fun `device key is generated and persisted per user`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyA1 = EliteFirebaseRepository.getOrCreateLocalDeviceKey(context, "user_alpha_1")
        val keyA2 = EliteFirebaseRepository.getOrCreateLocalDeviceKey(context, "user_alpha_1")
        val keyB = EliteFirebaseRepository.getOrCreateLocalDeviceKey(context, "user_beta_2")

        assertTrue(keyA1.startsWith("ELITE-"))
        assertEquals(keyA1, keyA2)
        assertNotEquals(keyA1, keyB)
    }

    @Test
    fun `country flag helper resolves country and dial codes`() {
        assertEquals("🇧🇩", CountryFlagHelper.flagFor("Bangladesh", "88017XXX"))
        assertEquals("🇨🇮", CountryFlagHelper.flagFor("Ivory Coast", "22501XXX"))
        assertEquals("🇹🇬", CountryFlagHelper.flagFor("", "22890XXX"))
    }
}
