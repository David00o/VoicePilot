package com.voicepilot

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.voicepilot.BrainAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class MainActivity : AppCompatActivity(), VoiceListenerCallback {

    private val coroutineScope = CoroutineScope(Dispatchers.Main + Job())

    private lateinit var prefs: SharedPreferences
    private lateinit var voiceListener: VoiceListener
    private lateinit var fastRouter: FastCommandRouter
    private lateinit var brainClient: BrainClient

    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var micButton: Button
    private var isListening = false

    private var selectedProvider = "NVIDIA NIM"
    private var apiKey = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        // Force dark theme before super.onCreate
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        )
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("voicepilot_prefs", MODE_PRIVATE)
        selectedProvider = prefs.getString("provider", "NVIDIA NIM") ?: "NVIDIA NIM"
        apiKey = prefs.getString("api_key", "") ?: ""

        val service = PilotAccessibilityService.instance
        fastRouter = FastCommandRouter(this, service)

        val okHttp = OkHttpClient()
        brainClient = buildBrainClient(okHttp, service)

        voiceListener = VoiceListener(this, this)
        voiceListener.init()

        buildUI()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1001)
        }

        if (service == null) {
            statusText.text = "Accessibility service not enabled. Open Accessibility Settings and turn on VoicePilot."
        } else {
            statusText.text = "Ready. Speak a command or tap the mic."
        }
    }

    private fun buildBrainClient(okHttp: OkHttpClient, service: com.voicepilot.PilotAccessibilityService?): BrainClient {
        val baseUrl = if (selectedProvider == "OpenRouter") "https://openrouter.ai/api/v1" else "https://integrate.api.nvidia.com/v1"
        val model = if (selectedProvider == "OpenRouter") "openrouter/auto" else "nvidia/nemotron-4-340b-instruct"
        return BrainClient(
            okHttpClient = okHttp,
            apiKey = apiKey,
            model = model,
            baseUrl = baseUrl,
            accessibilityService = service // service may be null until AccessibilityService connects
        )
    }

    private fun rebuildBrainClient() {
        val service = PilotAccessibilityService.instance
        brainClient = buildBrainClient(OkHttpClient(), service)
    }

    private fun buildUI() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF121212.toInt()) // dark gray
        }

        // Title
        val title = TextView(this).apply {
            text = "VoicePilot"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }
        root.addView(title)

        // Provider selector
        val providerLabel = TextView(this).apply {
            text = "LLM Provider"
            textSize = 16f
            setTextColor(0xFFBBBBBB.toInt())
            setPadding(0, 0, 0, 8)
        }
        root.addView(providerLabel)

        val providerGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val rbNvidia = RadioButton(this).apply {
            text = "NVIDIA NIM"
            isChecked = selectedProvider == "NVIDIA NIM"
            setTextColor(0xFFFFFFFF.toInt())
        }
        val rbOpenRouter = RadioButton(this).apply {
            text = "OpenRouter"
            isChecked = selectedProvider == "OpenRouter"
            setTextColor(0xFFFFFFFF.toInt())
        }
        rbNvidia.setOnClickListener { selectedProvider = "NVIDIA NIM" }
        rbOpenRouter.setOnClickListener { selectedProvider = "OpenRouter" }
        providerGroup.addView(rbNvidia)
        providerGroup.addView(rbOpenRouter)
        root.addView(providerGroup)

        // API key
        val keyLabel = TextView(this).apply {
            text = "API Key"
            textSize = 16f
            setTextColor(0xFFBBBBBB.toInt())
            setPadding(0, 16, 0, 8)
        }
        root.addView(keyLabel)

        val apiKeyEdit = EditText(this).apply {
            hint = "Enter your API key"
            setText(apiKey)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF888888.toInt())
            setBackgroundColor(0xFF1E1E1E.toInt())
            setPadding(12, 12, 12, 12)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(apiKeyEdit)

        val saveKeyButton = Button(this).apply {
            text = "Save API Key"
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF3700B3.toInt())
            setPadding(12, 12, 12, 12)
        }
        saveKeyButton.setOnClickListener {
            val key = apiKeyEdit.text.toString().trim()
            if (key.isNotEmpty()) {
                apiKey = key
                prefs.edit()
                    .putString("api_key", key)
                    .putString("provider", selectedProvider)
                    .apply()
                rebuildBrainClient()
                statusText.text = "API key saved ($selectedProvider)"
            }
        }
        root.addView(saveKeyButton)

        // Accessibility settings button
        val accessibilityButton = Button(this).apply {
            text = "Open Accessibility Settings"
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF03DAC6.toInt())
            setPadding(12, 12, 12, 12)
        }
        accessibilityButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        root.addView(accessibilityButton)

        // Status text
        statusText = TextView(this).apply {
            text = "Initializing..."
            textSize = 16f
            setTextColor(0xFF03DAC6.toInt())
            setPadding(0, 24, 0, 16)
        }
        root.addView(statusText)

        // Mic button (big toggle)
        micButton = Button(this).apply {
            text = "🎤 Hold/Tap Mic"
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFFCF6679.toInt())
            setPadding(24, 32, 24, 32)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        micButton.setOnClickListener {
            toggleMic()
        }
        root.addView(micButton)

        setContentView(root)
    }

    private fun toggleMic() {
        if (!isListening) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1001)
                return
            }
            voiceListener.startListening()
            isListening = true
            micButton.text = "🛑 Stop Listening"
            micButton.setBackgroundColor(0xFF3700B3.toInt())
            statusText.text = "Listening..."
        } else {
            voiceListener.stopListening()
            isListening = false
            micButton.text = "🎤 Hold/Tap Mic"
            micButton.setBackgroundColor(0xFFCF6679.toInt())
            statusText.text = "Stopped"
        }
    }

    // VoiceListenerCallback
    override fun onResult(text: String) {
        isListening = false
        micButton.text = "🎤 Hold/Tap Mic"
        micButton.setBackgroundColor(0xFFCF6679.toInt())
        statusText.text = "Heard: $text"
        runGoalLoop(text)
    }

    override fun onError(error: String) {
        isListening = false
        micButton.text = "🎤 Hold/Tap Mic"
        micButton.setBackgroundColor(0xFFCF6679.toInt())
        statusText.text = "Speech error: $error"
    }

    /**
     * Execution loop:
     * 1. Try FastCommandRouter.route(command)
     * 2. If not handled, run BrainClient.sendGoal(command) up to 8 steps
     * 3. Execute returned actions on PilotAccessibilityService until DONE
     */
    private fun runGoalLoop(command: String) {
        coroutineScope.launch {
            statusText.text = "Processing: $command"

            // Step 1: offline fast commands
            if (fastRouter.route(command)) {
                statusText.text = "Handled by fast router"
                return@launch
            }

            // Step 2: LLM-driven loop, max 8 steps
            var step = 0
            while (step < 8) {
                step++
                val service = PilotAccessibilityService.instance ?: run {
                    statusText.text = "Accessibility service not connected"
                    return@launch
                }

                // Refresh node list before asking the brain
                service.refreshNodes()

                val response = brainClient.sendGoal(command)
                when (response.action) {
                    BrainAction.TAP_NODE -> {
                        service.tapNode(response.index)
                        statusText.text = "Step $step: tap node ${response.index}"
                    }
                    BrainAction.TYPE_TEXT -> {
                        service.typeText(response.index, response.text ?: "")
                        statusText.text = "Step $step: type text at ${response.index}"
                    }
                    BrainAction.SWIPE -> {
                        service.swipeScreen(response.direction ?: "down")
                        statusText.text = "Step $step: swipe ${response.direction}"
                    }
                    BrainAction.BACK -> {
                        service.pressBack()
                        statusText.text = "Step $step: back"
                    }
                    BrainAction.DONE -> {
                        statusText.text = "Done after $step steps"
                        return@launch
                    }
                    BrainAction.UNKNOWN -> {
                        statusText.text = "Unknown action from brain, stopping"
                        return@launch
                    }
                }

                // Small delay so the accessibility tree can update before the next step
                kotlinx.coroutines.delay(1000)
            }
            statusText.text = "Loop finished after $step steps"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            statusText.text = "Microphone permission granted"
        } else if (requestCode == 1001) {
            statusText.text = "Microphone permission denied"
        }
    }

    override fun onDestroy() {
        voiceListener.destroy()
        coroutineScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }
}