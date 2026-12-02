package com.example.malayalamtranslator

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class ScreenTranslateService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: TranslationOverlayView
    private lateinit var floatingBtn: Button
    private var isTranslated = false

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.MALAYALAM)
            .build()
    )

    override fun onServiceConnected() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView = TranslationOverlayView(this).apply { visibility = View.INVISIBLE }

        val overlayParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(overlayView, overlayParams)

        floatingBtn = Button(this).apply {
            text = "മലയാളം"
            setBackgroundColor(Color.parseColor("#6200EE"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (isTranslated) {
                    overlayView.visibility = View.INVISIBLE
                    isTranslated = false
                    text = "മലയാളം"
                } else {
                    translateCurrentScreen()
                }
            }
        }

        val btnParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 300
        }
        windowManager.addView(floatingBtn, btnParams)
    }

    private fun translateCurrentScreen() {
        overlayView.visibility = View.INVISIBLE
        floatingBtn.visibility = View.INVISIBLE

        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                floatingBtn.visibility = View.VISIBLE
                val bitmap = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                    ?.copy(Bitmap.Config.ARGB_8888, false) ?: return
                screenshot.hardwareBuffer.close()

                val image = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(image).addOnSuccessListener { visionText ->
                    val translatedBoxes = mutableListOf<Pair<Rect, String>>()
                    val blocks = visionText.textBlocks.filter { it.boundingBox != null && it.text.isNotBlank() }
                    if (blocks.isEmpty()) return@addOnSuccessListener

                    var pending = blocks.size
                    for (block in blocks) {
                        val box = block.boundingBox!!
                        translator.translate(block.text).addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                translatedBoxes.add(Pair(box, task.result))
                            }
                            pending--
                            if (pending == 0) {
                                overlayView.updateTranslations(translatedBoxes)
                                overlayView.visibility = View.VISIBLE
                                isTranslated = true
                                floatingBtn.text = "Close"
                            }
                        }
                    }
                }
            }

            override fun onFailure(errorCode: Int) {
                floatingBtn.visibility = View.VISIBLE
            }
        })
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (::windowManager.isInitialized) {
            windowManager.removeView(overlayView)
            windowManager.removeView(floatingBtn)
        }
    }
}

class TranslationOverlayView(context: Context) : View(context) {
    private var items: List<Pair<Rect, String>> = emptyList()
    private val bgPaint = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val textPaint = TextPaint().apply { color = Color.BLACK; textSize = 36f; isAntiAlias = true }

    fun updateTranslations(newItems: List<Pair<Rect, String>>) {
        items = newItems
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for ((rect, malayalamText) in items) {
            canvas.drawRect(rect, bgPaint)
            canvas.save()
            canvas.translate(rect.left.toFloat(), rect.top.toFloat())
            val layout = StaticLayout.Builder.obtain(
                malayalamText, 0, malayalamText.length, textPaint, rect.width().coerceAtLeast(50)
            ).build()
            layout.draw(canvas)
            canvas.restore()
        }
    }
}
