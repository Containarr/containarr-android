package com.containarr

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RegistryAppTest {
    @Test
    fun registryWithHeadlessAppsLoadsEveryEntry() {
        val context = InstrumentationRegistry.getInstrumentation().context
        val json = JSONObject(context.assets.open("registry.json").bufferedReader().use { it.readText() })
        val entries = json.keys().asSequence().map { RegistryEntry(it, RegistryApp.from(json.getJSONObject(it))) }
            .sortedWith(compareBy<RegistryEntry> { it.app.category.lowercase() }.thenBy { it.app.name.lowercase() }).toList()

        assertEquals(listOf("unpackerr", "recyclarr", "sonarr"), entries.map { it.id })
        assertNull(entries[0].app.port)
        assertNull(entries[1].app.port)
        assertEquals(8989, entries[2].app.port)
        assertEquals(listOf("\$REQUIRED:/config"), entries[1].app.dockerVolumes)
        assertEquals(listOf("\$REQUIRED:/config", "\$REQUIRED:/tv", "\$REQUIRED:/downloads"), entries[2].app.dockerVolumes)
    }

    @Test
    fun missingPortRemainsAbsent() {
        val context = InstrumentationRegistry.getInstrumentation().context
        val json = JSONObject(context.assets.open("registry.json").bufferedReader().use { it.readText() })
            .getJSONObject("recyclarr")
        json.remove("port")

        assertNull(RegistryApp.from(json).port)
    }
}
