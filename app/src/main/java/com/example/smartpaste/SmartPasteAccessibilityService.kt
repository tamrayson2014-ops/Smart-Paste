package com.example.smartpaste

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button

class SmartPasteAccessibilityService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private var floatingButton: Button? = null
    private var targetInputNode: AccessibilityNodeInfo? = null
    private var storedEditedText: String = ""

    private val autoHideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { removeFloatingPopup() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val sourceNode = event?.source ?: return

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED && sourceNode.isEditable) {
            targetInputNode = sourceNode

            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val firstItem = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()

            if (!firstItem.isNullOrEmpty()) {
                storedEditedText = processClipboardText(firstItem)
                showFloatingPastePopup(sourceNode)
            }
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            removeFloatingPopup()
        }
    }

    private fun processClipboardText(rawText: String): String {
    val lines = rawText.lines()
    val resultLines = mutableListOf<String>()
    var isFirstLine = true

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue

        if (isFirstLine) {
            // 1. Copy the first line as-is, then add a blank row
            resultLines.add(trimmed)
            resultLines.add("")
            isFirstLine = false
        } else {
            // 2. Take characters until symbols, skip symbols, and take what's left behind
            // This regex grabs the starting text/word, skips all symbols/punctuation, and grabs the final value/number.
            val match = Regex("^([\\p{L}\\p{N}]+).*?([\\p{L}\\p{N}]+)$").find(trimmed)
            
            if (match != null) {
                val key = match.groupValues[1].trim()
                val value = match.groupValues[2].trim()
                resultLines.add("$key = $value")
            } else {
                resultLines.add(trimmed)
            }
        }
    }

    return resultLines.joinToString("\n")
    }

    private fun showFloatingPastePopup(node: AccessibilityNodeInfo) {
        removeFloatingPopup()

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val button = Button(this).apply {
            text = "Paste Edited Text"
            setTextColor(Color.WHITE)
            textSize = 13f
            isAllCaps = false
            setPadding(36, 18, 36, 18)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 48f
                setStroke(2, Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                pasteStoredDataIntoNode(targetInputNode, storedEditedText)
                removeFloatingPopup()
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = rect.left.coerceAtLeast(24)
            y = (rect.top - 130).coerceAtLeast(80)
        }

        floatingButton = button
        windowManager.addView(button, params)

        autoHideHandler.removeCallbacks(hideRunnable)
        autoHideHandler.postDelayed(hideRunnable, 6000)
    }

    private fun pasteStoredDataIntoNode(node: AccessibilityNodeInfo?, textToPaste: String) {
        if (node == null || textToPaste.isEmpty()) return
        node.refresh()

        val currentText = node.text?.toString() ?: ""
        val selStart = node.textSelectionStart.coerceAtLeast(0)
        val selEnd = node.textSelectionEnd.coerceAtLeast(0)

        val newText = if (selStart <= currentText.length && selEnd <= currentText.length) {
            currentText.substring(0, selStart) + textToPaste + currentText.substring(selEnd)
        } else {
            currentText + textToPaste
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }

        val success = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!success) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Edited Text", textToPaste))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun removeFloatingPopup() {
        autoHideHandler.removeCallbacks(hideRunnable)
        floatingButton?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) { }
            floatingButton = null
        }
    }

    override fun onInterrupt() {
        removeFloatingPopup()
    }
}
