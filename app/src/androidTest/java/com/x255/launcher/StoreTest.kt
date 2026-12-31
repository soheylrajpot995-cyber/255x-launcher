package com.x255.launcher

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class StoreTest {
    @Test fun migratesAndPersists() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("test", Context.MODE_PRIVATE)
        prefs.edit().clear().putStringSet("fav", setOf("a/x")).commit()
        assertEquals(listOf("a/x"), Store(prefs).favorites)
        Store(prefs).favorites = listOf("b/y", "a/x")
        assertEquals(listOf("b/y", "a/x"), Store(prefs).favorites)
    }
}
