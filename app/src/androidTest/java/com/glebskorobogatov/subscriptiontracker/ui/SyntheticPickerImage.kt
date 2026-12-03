package com.glebskorobogatov.subscriptiontracker.ui

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import java.io.OutputStream
import java.util.UUID
import kotlin.math.abs

internal class SyntheticPickerImage {
    val displayName = "r5a-${UUID.randomUUID()}.png"
    private val colors = listOf(
        Color.rgb(220, 31, 44), Color.rgb(20, 151, 53), Color.rgb(26, 77, 200),
        Color.rgb(244, 204, 24), Color.rgb(15, 192, 214), Color.rgb(211, 41, 172),
        Color.rgb(245, 115, 20), Color.rgb(96, 33, 148), Color.rgb(30, 55, 67),
    ).shuffled()

    fun writeTo(output: OutputStream) {
        val size = 120
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            val pixels = IntArray(size * size) { index ->
                val column = index % size * 3 / size
                val row = index / size * 3 / size
                colors[row * 3 + column]
            }
            bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            bitmap.recycle()
        }
    }

    fun matches(bitmap: Bitmap, bounds: Rect = Rect(0, 0, bitmap.width, bitmap.height)): Boolean {
        if (bounds.width() < 24 || bounds.height() < 24 ||
            !Rect(0, 0, bitmap.width, bitmap.height).contains(bounds)
        ) return false
        return colors.indices.all { index ->
            val x = bounds.left + bounds.width() * (2 * (index % 3) + 1) / 6
            val y = bounds.top + bounds.height() * (2 * (index / 3) + 1) / 6
            val sample = bitmap.getPixel(x, y)
            val expected = colors[index]
            abs(Color.red(sample) - Color.red(expected)) <= 30 &&
                abs(Color.green(sample) - Color.green(expected)) <= 30 &&
                abs(Color.blue(sample) - Color.blue(expected)) <= 30
        }
    }

    fun pick(device: UiDevice, automation: UiAutomation, pickerPackage: String, record: (String) -> Unit) {
        if (isDocumentsUi(pickerPackage)) {
            // DocumentsUI's grid may show only thumbnails. Its list view exposes the exact file name.
            device.findObjects(By.res(pickerPackage, "sub_menu_list")).singleOrNull()
                ?.takeIf { it.isEnabled }?.click()
        }
        val deadline = SystemClock.uptimeMillis() + 8_000
        var previous: PickerMatch? = null
        var matches = emptyList<PickerMatch>()
        while (SystemClock.uptimeMillis() < deadline && device.currentPackageName == pickerPackage) {
            matches = visibleMatches(device, automation, pickerPackage)
            val target = matches.singleOrNull()
            if (target != null && target == previous && device.currentPackageName == pickerPackage) {
                record("identifiedBy=${if (target.named) "unique filename" else "thumbnail pattern"} bounds=${target.area}")
                check(device.click(target.area.centerX(), target.area.centerY())) { "Could not tap the verified image" }
                return
            }
            previous = target
            SystemClock.sleep(200)
        }
        record("selection=not attempted. lastMatchCount=${matches.size}")
        throw AssertionError("Could not uniquely identify the synthetic image in $pickerPackage")
    }

    private fun visibleMatches(device: UiDevice, automation: UiAutomation, pickerPackage: String): List<PickerMatch> {
        val screenshot = automation.takeScreenshot() ?: return emptyList()
        try {
            return device.findObjects(By.pkg(pickerPackage)).mapNotNull { node ->
                match(node, screenshot, pickerPackage)
            }.sortedByDescending { it.named }.distinctBy { it.item }
        } catch (_: StaleObjectException) {
            return emptyList()
        } finally {
            screenshot.recycle()
        }
    }

    private fun match(node: UiObject2, screenshot: Bitmap, pickerPackage: String): PickerMatch? {
        val bounds = node.visibleBounds
        if (bounds.isEmpty) return null
        val description = node.contentDescription
        val named = node.text == displayName || description == displayName ||
            description?.startsWith("$displayName,") == true
        val area = when {
            named || matches(screenshot, bounds) -> bounds
            // A grid item can include a filename below its square image.
            bounds.height() > bounds.width() ->
                Rect(bounds.left, bounds.top, bounds.right, bounds.top + bounds.width())
                    .takeIf { matches(screenshot, it) }
            else -> null
        } ?: return null
        val ancestors = generateSequence(node) { it.parent }.takeWhile { it.applicationPackage == pickerPackage }
        val item = ancestors.firstOrNull { it.isEnabled && it.isClickable }
            ?: node.takeIf {
                // DocumentsUI handles taps at the directory level without exposing a clickable row.
                named && isDocumentsUi(pickerPackage) && it.isEnabled &&
                    ancestors.any { parent -> parent.resourceName == "$pickerPackage:id/dir_list" }
            }
            ?: return null
        val itemBounds = item.visibleBounds
        if (!itemBounds.contains(area.centerX(), area.centerY())) return null
        return PickerMatch(itemBounds, area, named)
    }

    private fun isDocumentsUi(packageName: String): Boolean =
        packageName == "com.google.android.documentsui" || packageName == "com.android.documentsui"

    private data class PickerMatch(val item: Rect, val area: Rect, val named: Boolean)
}
