package com.example.screentranslator.data

import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.Translator

/**
 * دالة مساعدة لإدارة وتحميل حزم اللغات من ML Kit وترجمة النصوص المسموعة محلياً
 */
class Translator(sourceLang: String?, targetLang: String) {
    private val options = TranslatorOptions.Builder()
        .setSourceLanguage(sourceLang ?: TranslateLanguage.ENGLISH)
        .setTargetLanguage(targetLang)
        .build()

    private val delegate: Translator = Translation.getClient(options)
    private val modelManager = RemoteModelManager.getInstance()

    init {
        // بدء تنزيل نموذج اللغة تلقائياً في الخلفية فور تشغيل الخدمة الصامتة
        delegate.downloadModelIfNeeded()
    }

    fun translate(text: String, callback: (String?, Throwable?) -> Unit) {
        delegate.translate(text)
        
            .addOnSuccessListener { translatedText ->
                callback(translatedText, null)
            }
            .addOnFailureListener { exception ->
                callback(null, exception)
            }
    }

    fun close() {
        delegate.close()
    }
}
