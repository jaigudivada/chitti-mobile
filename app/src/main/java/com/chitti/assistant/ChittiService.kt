package com.chitti.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.hypot

class ChittiService : AccessibilityService() {

    companion object {
        var instance: ChittiService? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var bubbleView: TextView? = null
    private var isRunningTask = false

    private val blockedApps = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale.US
        }
        if (Settings.canDrawOverlays(this)) showFloatingBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        tts?.shutdown()
        super.onDestroy()
    }

    private fun speak(msg: String) {
        mainHandler.post {
            Toast.makeText(this, "🤖 $msg", Toast.LENGTH_SHORT).show()
            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "chitti_tts")
        }
    }

    fun showFloatingBubble() {
        if (bubbleView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            150, 150,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40; y = 300
        }

        val orb = TextView(this).apply {
            text = "🤖"
            textSize = 26f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC0B132B"))
                setStroke(5, Color.parseColor("#00F5D4"))
            }
        }

        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        orb.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = ev.rawX; touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (ev.rawX - touchX).toInt()
                    params.y = startY + (ev.rawY - touchY).toInt()
                    wm.updateViewLayout(orb, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (hypot((ev.rawX - touchX).toDouble(), (ev.rawY - touchY).toDouble()) < 20.0) {
                        onBubbleTapped()
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(orb, params)
        bubbleView = orb
    }

    private fun onBubbleTapped() {
        if (isRunningTask) {
            isRunningTask = false
            speak("Stopped, boss.")
            return
        }
        val dialogInput = EditText(this).apply { hint = "Or type what Chitti should do..." }
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("🤖 Command Chitti")
            .setView(dialogInput)
            .setPositiveButton("Run Typed") { _, _ ->
                val goal = dialogInput.text.toString().trim()
                if (goal.isNotEmpty()) executeGoal(goal)
            }
            .setNeutralButton("🎙️ Speak") { _, _ -> listenVoiceCommand() }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.show()
    }

    private fun listenVoiceCommand() {
        mainHandler.post {
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Toast.makeText(this@ChittiService, "🎙️ Listening...", Toast.LENGTH_SHORT).show()
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    sr.destroy()
                    if (!spoken.isNullOrBlank()) executeGoal(spoken)
                }
                override fun onError(error: Int) {
                    sr.destroy()
                    speak("Could not hear clearly, try again.")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            sr.startListening(intent)
        }
    }

    private fun executeGoal(goal: String) {
        val apiKey = getSharedPreferences("chitti_prefs", Context.MODE_PRIVATE).getString("api_key", "") ?: ""
        if (apiKey.isBlank()) {
            speak("Please save your Gemini API key in the Chitti app first.")
            return
        }
        isRunningTask = true
        speak("On it: $goal")

        Thread {
            val history = mutableListOf<String>()
            for (step in 1..10) {
                if (!isRunningTask) break
                val activePkg = rootInActiveWindow?.packageName?.toString() ?: ""
                if (activePkg in blockedApps) {
                    speak("Paused for safety on payment app.")
                    isRunningTask = false
                    break
                }

                val uiSnapshot = readScreenElements().take(60).joinToString("\n")
                val cmd = askGemini(apiKey, goal, uiSnapshot, history) ?: break
                val action = cmd.optString("action")

                if (action == "done") {
                    speak(cmd.optString("say", "Done, boss!"))
                    break
                } else if (action == "ask_confirm") {
                    isRunningTask = false
                    askUserConfirmation(cmd.optString("question", "Confirm final tap?"), cmd.optInt("x"), cmd.optInt("y"))
                    break
                }

                when (action) {
                    "open_app" -> openApp(cmd.optString("app"))
                    "tap" -> tap(cmd.optInt("x").toFloat(), cmd.optInt("y").toFloat())
                    "type" -> typeText(cmd.optString("text"))
                    "scroll_down" -> swipe(540f, 1600f, 540f, 500f)
                    "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                    "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                }
                history.add(cmd.toString())
                Thread.sleep(1800)
            }
            isRunningTask = false
        }.start()
    }

    private fun askUserConfirmation(question: String, x: Int, y: Int) {
        speak(question)
        mainHandler.post {
            val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("🛡️ Chitti Safety Check")
                .setMessage(question)
                .setPositiveButton("Approve") { _, _ -> tap(x.toFloat(), y.toFloat()); speak("Confirmed!") }
                .setNegativeButton("Stop") { _, _ -> speak("Cancelled.") }
                .create()
            dlg.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            dlg.show()
        }
    }

    private fun askGemini(apiKey: String, goal: String, uiTree: String, history: List<String>): JSONObject? {
        val sys = listOf(
            "You are Chitti, an Android mobile JARVIS assistant.",
            "Look at the current screen UI elements and return ONLY ONE JSON object for the next single step:",
            "{\"action\":\"open_app\",\"app\":\"WhatsApp\",\"say\":\"Opening WhatsApp\"}",
            "{\"action\":\"tap\",\"x\":540,\"y\":1200,\"say\":\"Tapping search\"}",
            "{\"action\":\"type\",\"text\":\"Hello!\",\"say\":\"Typing message\"}",
            "{\"action\":\"scroll_down\",\"say\":\"Scrolling\"}",
            "{\"action\":\"back\",\"say\":\"Going back\"}",
            "{\"action\":\"ask_confirm\",\"question\":\"Tap Send on this message?\",\"x\":980,\"y\":2100}",
            "{\"action\":\"done\",\"say\":\"Task finished, boss!\"}",
            "SAFETY RULE: Always use ask_confirm before tapping Send, Delete, Pay, or Submit."
        ).joinToString("\n")

        val userPrompt = "Goal: $goal\nPrevious steps: $history\nVisible Screen UI:\n$uiTree"
        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
            put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.1))
        }

        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                outputStream.use { it.write(payload.toString().toByteArray()) }
            }
            val body = conn.inputStream.bufferedReader().readText()
            val text = JSONObject(body)
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                .getString("text")
            JSONObject(text)
        } catch (e: Exception) {
            speak("Network or API key error.")
            null
        }
    }

    private fun openApp(appName: String): Boolean {
        val pm = packageManager
        val match = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().contains(appName, ignoreCase = true)
        } ?: return false
        val intent = pm.getLaunchIntentForPackage(match.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        startActivity(intent)
        return true
    }

    private fun readScreenElements(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val list = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || !n.isVisibleToUser) return
            val txt = n.text ?: n.contentDescription
            if (!txt.isNullOrBlank() || n.isClickable || n.isEditable) {
                val r = Rect(); n.getBoundsInScreen(r)
                list.add("[${n.className?.split('.')?.last()}] '$txt' click=${n.isClickable} edit=${n.isEditable} xy=(${r.centerX()},${r.centerY()})")
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return list
    }

    private fun tap(x: Float, y: Float) {
        val p = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(p, 0L, 80L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val stroke = GestureDescription.StrokeDescription(p, 0L, 350L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        fun findEdit(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            if (n.isEditable) return n
            for (i in 0 until n.childCount) findEdit(n.getChild(i))?.let { return it }
            return null
        }
        val target = findEdit(root) ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
