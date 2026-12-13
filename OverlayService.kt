package com.example.screentranslator.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.example.screentranslator.R
import com.example.screentranslator.data.Translator
import kotlin.math.roundToInt

/**
 * خدمة خلفية مستمرة تستمع لصوت اللايف الإنجليزي من خلال الميكروفون
 * وتقوم بتحويله وترجمته إلى نصوص عربية فورية تظهر فوق التطبيقات.
 */
class OverlayService : LifecycleService() {
    private var windowManager: WindowManager? = null
    private var panel: View? = null
    private var translator: Translator? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var speechIntent: Intent? = null
    private var opacity = .92f
    private var fontSize = 20f
    private var isListening = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        
        opacity = intent.getFloatExtra("opacity", .92f)
        fontSize = intent.getFloatExtra("fontSize", 20f)
        
        // إعداد المترجم الصارم لتحويل الإنجليزية المكتشفة إلى لغة عربية فورا
        translator?.close()
        translator = Translator("en", "ar")
        
        ensureForeground()
        if (panel == null && Settings.canDrawOverlays(this)) {
            createOverlay()
        }
        
        startLiveSpeechRecognition()
        return START_NOT_STICKY
    }

    private fun ensureForeground() {
        val channelId = "live_voice_translation"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(channelId, "Live Voice Translation", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("مترجم اللايف الصوتي نشط")
            .setContentText("يتم الآن الاستماع وترجمة الحديث الإنجليزي فوراً...")
            .setOngoing(true).build()
            
        startForeground(8, notification)
    }

    private fun createOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_translation, null)
        panel = view
        view.alpha = opacity
        view.findViewById<TextView>(R.id.translatedText).textSize = fontSize
        
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; x = 0; y = 160 }
        
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startX=params.x; startY=params.y; moved=false; true }
                MotionEvent.ACTION_MOVE -> { 
                    val dx=(event.rawX-downX).roundToInt()
                    val dy=(event.rawY-downY).roundToInt()
                    if (kotlin.math.abs(dx)+kotlin.math.abs(dy)>8) moved=true
                    params.x=startX+dx; params.y=startY+dy
                    runCatching { windowManager?.updateViewLayout(view, params) }
                    true 
                }
                MotionEvent.ACTION_UP -> { 
                    if (!moved) restartListening()
                    true 
                }
                else -> true
            }
        }
        view.setOnLongClickListener { stopSelf(); true }
        runCatching { windowManager?.addView(view, params) }.onFailure { stopSelf() }
    }

    private fun startLiveSpeechRecognition() {
        if (speechRecognizer != null) return
        
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateText("خدمة التعرف على الصوت غير متاحة على هذا الهاتف.")
            return
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US") // استماع مخصص وصارم للغة الإنجليزية بالبث
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                updateText("جاري الاستماع للبث... تحدث بالإنجليزية")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                isListening = false
                // عند حدوث توقف مؤقت أو هدوء في البث، يعيد تشغيل نفسه بعد نصف ثانية لضمان الاستمرارية
                Handler(Looper.getMainLooper()).postDelayed({ restartListening() }, 500)
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    processAndTranslate(matches[0])
                } else {
                    restartListening()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    updateText("جاري التقاط الكلام: ${matches[0]}")
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        speechRecognizer?.startListening(speechIntent)
    }

    private fun processAndTranslate(text: String) {
        translator?.translate(text) { translated, _ ->
            if (translated != null) {
                updateText(translated)
            } else {
                updateText(text) // في حال عدم تحميل الحزمة يعرض النص الإنجليزي الأصلي المسموع
            }
            // معاودة الاستماع المستمر لتأمين ترجمة الجملة التالية بالبث
            Handler(Looper.getMainLooper()).postDelayed({ restartListening() }, 1000)
        }
    }

    private fun restartListening() {
        if (!isListening && speechRecognizer != null) {
            speechRecognizer?.startListening(speechIntent)
        }
    }

    private fun updateText(text: String) { 
        Handler(Looper.getMainLooper()).post { 
            panel?.findViewById<TextView>(R.id.translatedText)?.text = text 
        } 
    }

    override fun onDestroy() {
        runCatching { windowManager?.removeView(panel) }
        panel = null
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        translator?.close()
        translator = null
        super.onDestroy()
    }
}
