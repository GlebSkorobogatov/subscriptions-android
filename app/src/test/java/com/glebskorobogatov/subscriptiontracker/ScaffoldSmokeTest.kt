package com.glebskorobogatov.subscriptiontracker

import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** JVM-only check of the launcher contract and its real Russian resources, not an Android UI test. */
class ScaffoldSmokeTest {
    @Test
    fun launcherHasRussianResourcesAndOnlyReminderPermissions() {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
        }
        val classLoader = checkNotNull(javaClass.classLoader)
        fun readResource(path: String) = checkNotNull(classLoader.getResourceAsStream(path)) {
            "Missing scaffold resource: $path"
        }.use { factory.newDocumentBuilder().parse(it) }

        val android = "http://schemas.android.com/apk/res/android"
        val manifest = readResource("AndroidManifest.xml")
        val permissions = manifest.getElementsByTagName("uses-permission")
        assertEquals(2, permissions.length)
        assertEquals(
            setOf("android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED"),
            (0 until permissions.length).map {
                (permissions.item(it) as Element).getAttributeNS(android, "name")
            }.toSet(),
        )
        val receivers = manifest.getElementsByTagName("receiver")
        val reconciliation = (0 until receivers.length).map { receivers.item(it) as Element }
            .single { it.getAttributeNS(android, "name") == ".background.ReminderTimeReceiver" }
        assertEquals("false", reconciliation.getAttributeNS(android, "exported"))
        val triggers = reconciliation.getElementsByTagName("action")
        assertEquals(
            setOf("android.intent.action.TIME_SET", "android.intent.action.TIMEZONE_CHANGED", "android.intent.action.BOOT_COMPLETED"),
            (0 until triggers.length).map { (triggers.item(it) as Element).getAttributeNS(android, "name") }.toSet(),
        )
        val activity = manifest.getElementsByTagName("activity").item(0) as Element
        assertEquals("true", activity.getAttributeNS(android, "exported"))
        val action = activity.getElementsByTagName("action").item(0) as Element
        val category = activity.getElementsByTagName("category").item(0) as Element
        assertEquals("android.intent.action.MAIN", action.getAttributeNS(android, "name"))
        assertEquals("android.intent.category.LAUNCHER", category.getAttributeNS(android, "name"))

        val nodes = readResource("res/values/strings.xml").getElementsByTagName("string")
        val strings = (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as Element
            element.getAttribute("name") to element.textContent
        }
        val application = manifest.getElementsByTagName("application").item(0) as Element
        val label = application.getAttributeNS(android, "label").removePrefix("@string/")
        assertEquals("Подписки", strings[label])
        assertTrue(checkNotNull(strings["welcome_message"]).contains("Добро пожаловать"))
    }
}
