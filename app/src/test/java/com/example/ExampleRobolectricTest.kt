package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CountryFlagHelper
import com.example.data.DEFAULT_CUSTOM_PASSWORD
import com.example.data.LocalEliteStore
import com.example.data.SmsHistoryEntry
import com.example.data.VirtualNameGenerator
import org.junit.Assert.assertEquals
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
    fun `local store persists custom password and account history`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalEliteStore(context)
        assertEquals(DEFAULT_CUSTOM_PASSWORD, store.customPassword.value)

        store.saveCustomPassword("MySecretPass#99")
        assertEquals("MySecretPass#99", LocalEliteStore(context).customPassword.value)

        store.saveOrUpdateHistoryEntry(
            SmsHistoryEntry(
                numberId = 101L,
                fullNumber = "+8801700001122",
                range = "88017XXX",
                country = "Bangladesh",
                status = "success",
                otp = "482910",
                virtualName = "Tariq Rahman",
                passwordUsed = "MySecretPass#99"
            )
        )

        val reloaded = LocalEliteStore(context).history.value
        assertEquals(1, reloaded.size)
        assertEquals("Tariq Rahman", reloaded.first().virtualName)
        assertEquals("MySecretPass#99", reloaded.first().passwordUsed)
        assertEquals("482910", reloaded.first().otp)
    }

    @Test
    fun `virtual name generator creates valid adult identity`() {
        val identity = VirtualNameGenerator.generate("Bangladesh")
        assertTrue(identity.firstName.isNotBlank())
        assertTrue(identity.lastName.isNotBlank())
        assertTrue(identity.birthYear in 1995..2003)
        assertTrue(identity.gender == "Female" || identity.gender == "Male")
    }

    @Test
    fun `country flag helper resolves country and dial codes`() {
        assertEquals("🇧🇩", CountryFlagHelper.flagFor("Bangladesh", "88017XXX"))
        assertEquals("🇨🇮", CountryFlagHelper.flagFor("Ivory Coast", "22501XXX"))
        assertEquals("🇹🇬", CountryFlagHelper.flagFor("", "22890XXX"))
    }
}
