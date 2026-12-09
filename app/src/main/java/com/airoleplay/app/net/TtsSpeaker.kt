package com.airoleplay.app.net

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.airoleplay.app.domain.ReadAloud
import java.util.Locale

/**
 * 系统语音朗读。
 *
 * 不接云端 TTS：不用密钥、不挑网络，代价是音色由手机决定。对「听自己写的故事」
 * 这个场景够用，也不会因为网关挂了连朗读一起挂。
 *
 * 引擎是懒初始化的：App 启动时不碰 TTS，第一次点朗读才创建。部分 ROM 上
 * 语音包缺失会让初始化直接失败，这里只记一条错误，不抛、不阻塞界面。
 */
class TtsSpeaker(context: Context) {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var engine: TextToSpeech? = null
    private var pending: Pair<String, String>? = null
    private var rate: Float = 1.0f

    /** 引擎可用（有中文语音）。false 时界面给提示，不显示成「能点但没反应」。 */
    var ready by mutableStateOf(false)
        private set

    /** 正在朗读的消息 id；null 表示没在读。 */
    var speakingId by mutableStateOf<String?>(null)
        private set

    /** 出错原因，一句话，给 banner 用。 */
    var error by mutableStateOf<String?>(null)

    fun speak(id: String, text: String, rate: Float = 1.0f) {
        val body = ReadAloud.speakable(text)
        if (body.isEmpty()) return
        this.rate = rate.coerceIn(0.7f, 1.5f)
        val tts = engine
        if (tts == null) {
            pending = id to body
            start()
            return
        }
        if (ready) {
            utter(tts, id, body)
        } else {
            error = "系统里没有可用的中文语音包，朗读需要先在系统设置里下载中文 TTS 语音"
        }
    }

    fun stop() {
        pending = null
        engine?.stop()
        speakingId = null
    }

    fun shutdown() {
        pending = null
        speakingId = null
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun start() {
        if (engine != null) return
        try {
            lateinit var created: TextToSpeech
            created = TextToSpeech(appContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    main.post {
                        ready = false
                        error = "这台手机的语音引擎没有启动成功，可以先在系统设置里装一个语音包"
                        pending = null
                    }
                    return@TextToSpeech
                }
                val lang = runCatching { created.setLanguage(Locale.SIMPLIFIED_CHINESE) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                val ok = lang != TextToSpeech.LANG_MISSING_DATA && lang != TextToSpeech.LANG_NOT_SUPPORTED
                created.setSpeechRate(this.rate)
                created.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = clear(utteranceId)
                    @Deprecated("旧接口，仍需实现")
                    override fun onError(utteranceId: String?) = clear(utteranceId)
                    override fun onError(utteranceId: String?, errorCode: Int) = clear(utteranceId)
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = clear(utteranceId)
                })
                main.post {
                    ready = ok
                    if (!ok) {
                        error = "系统里没有中文语音包，朗读需要先在系统设置里下载中文 TTS 语音"
                        pending = null
                    } else {
                        error = null
                        pending?.let { (id, body) ->
                            pending = null
                            utter(created, id, body)
                        }
                    }
                }
            }
            engine = created
        } catch (t: Throwable) {
            engine = null
            ready = false
            error = "语音引擎初始化失败：${t.message ?: "未知原因"}"
            pending = null
        }
    }

    private fun utter(tts: TextToSpeech, id: String, body: String) {
        tts.setSpeechRate(rate)
        val mode = TextToSpeech.QUEUE_FLUSH
        val r = tts.speak(body, mode, null, id)
        if (r == TextToSpeech.SUCCESS) {
            speakingId = id
        } else {
            speakingId = null
            error = "这段没能读出来，可能是语音引擎忙不过来"
        }
    }

    private fun clear(utteranceId: String?) {
        main.post {
            if (utteranceId == null || speakingId == utteranceId) speakingId = null
        }
    }
}
