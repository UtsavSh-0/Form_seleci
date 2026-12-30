package com.formswift

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Bundle
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*

/** Floating button: tap fills matched empty fields; long-press picks a value for the focused field. */
class FillService : AccessibilityService() {
    private val browsers = setOf("com.android.chrome", "org.mozilla.firefox", "com.microsoft.emmx", "com.brave.browser")
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var button: Button? = null
    private var picker: View? = null

    override fun onServiceConnected() {
        button = Button(this).apply {
            text = "Fill"
            setOnClickListener { fill() }
            setOnLongClickListener { pick(); true }
        }
        wm.addView(button, params(Gravity.END or Gravity.CENTER_VERTICAL))
    }

    private fun params(g: Int) = WindowManager.LayoutParams(-2, -2,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = g }

    private fun profile() = Store(this).let { it.load()[it.active] }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun set(node: AccessibilityNodeInfo, value: String) = node.performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })

    private fun fill() {
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() !in browsers) return toast("Open the form in a supported browser")
        val data = profile() ?: return toast("Select a profile in FormSwift first")
        var last = ""
        val filled = mutableListOf<String>()
        val missed = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo) {
            if (n.isEditable) {
                // The address bar is editable too; web fields have no Android view ID from the browser package.
                if (n.viewIdResourceName?.contains(":id/") == true || !n.isVisibleToUser) return
                val labels = listOfNotNull(n.hintText?.toString(), n.contentDescription?.toString(), last)
                val key = labels.firstNotNullOfOrNull { Fields.match(it, data.keys)?.first }
                val empty = n.text.isNullOrBlank() || n.isShowingHintText || n.text.toString() == "Your answer"
                val value = key?.let { data[it] }
                if (empty && value != null && set(n, value)) filled += key
                else if (empty) missed += last
                last = ""
                return
            }
            val t = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && t != "*" && t != "Your answer" && !t.startsWith("Required")) last = t
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        toast("Filled: ${filled.joinToString().ifEmpty { "nothing" }}\nNot filled: ${missed.joinToString().ifEmpty { "none" }}\nReview before submitting.")
    }

    private fun pick() {
        closePicker()
        val target = rootInActiveWindow?.takeIf { it.packageName?.toString() in browsers }
            ?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return toast("Tap a form field first")
        val data = profile() ?: return toast("Select a profile in FormSwift first")
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        data.forEach { (k, v) -> list.addView(Button(this).apply { text = k; setOnClickListener { set(target, v); closePicker() } }) }
        list.addView(Button(this).apply { text = "Cancel"; setOnClickListener { closePicker() } })
        picker = ScrollView(this).apply { addView(list) }
        wm.addView(picker, params(Gravity.CENTER))
    }

    private fun closePicker() { picker?.let { wm.removeView(it) }; picker = null }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { closePicker() }
    override fun onInterrupt() {}
    override fun onDestroy() { closePicker(); button?.let { wm.removeView(it) }; super.onDestroy() }
}
