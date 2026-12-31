package io.github.rotationboard

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import io.github.rotationboard.alarm.AlarmScheduler
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.ImportApply
import io.github.rotationboard.core.ImportSelection
import io.github.rotationboard.core.OcrLine
import io.github.rotationboard.core.TextImport
import io.github.rotationboard.core.V3Codec
import java.time.LocalDate
import java.util.UUID
import io.github.rotationboard.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = app.appStore

    /** null = 불러오는 중 */
    val data = MutableStateFlow<AppData?>(null)

    /** 미리보기 중인 인식 원문. null 이면 시트를 닫는다. */
    val importText = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    init {
        viewModelScope.launch {
            val loaded = store.data.first()
            data.value = if (loaded.dayRot.baseDate.isEmpty()) {
                // 첫 실행일을 일자 이동의 기준일로 저장한다.
                loaded.copy(dayRot = loaded.dayRot.copy(baseDate = LocalDate.now().toString()))
                    .also { first -> store.updateData { first } }
            } else loaded
            // 앱 시작과 데이터·설정 변경 때 알람을 다시 예약한다.
            data.filterNotNull().collectLatest {
                delay(300)
                AlarmScheduler.reschedule(getApplication(), it, keepOverdue = true)
                WidgetUpdater.update(getApplication(), it)
            }
        }
    }

    /** 시스템 설정에서 권한을 바꾸고 돌아온 경우 */
    fun rescheduleAlarm() {
        data.value?.let {
            AlarmScheduler.reschedule(getApplication(), it, keepOverdue = true)
            WidgetUpdater.update(getApplication(), it)
        }
    }

    fun update(transform: (AppData) -> AppData) {
        if (data.value == null) return
        data.update { it?.let(transform) }
        viewModelScope.launch { store.updateData { data.value ?: it } }
    }

    fun toast(message: String) {
        messages.tryEmit(message)
    }

    fun openText(text: String) {
        importText.value = text
    }

    fun closeImport() {
        importText.value = null
    }

    fun recognize(uri: Uri) {
        viewModelScope.launch {
            busy.value = true
            try {
                val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(getApplication(), uri) }
                val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val lines = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                            line.boundingBox?.let { OcrLine(line.text, it.left, it.top, it.bottom) }
                        }
                        openText(TextImport.joinOcrLines(lines))
                    }
                    .addOnFailureListener { toast("글자를 인식하지 못했어요") }
                    .addOnCompleteListener {
                        busy.value = false
                        recognizer.close()
                    }
            } catch (e: Exception) {
                busy.value = false
                toast("이미지를 열 수 없어요")
            }
        }
    }

    /** 외부 앱의 공유(ACTION_SEND) */
    fun handleShare(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        if (intent.type?.startsWith("image/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
            uri?.let(::recognize)
        } else {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { openText(it.toString()) }
        }
    }

    fun applyImport(selection: ImportSelection) {
        val current = data.value ?: return
        val result = ImportApply.apply(current, selection) { "r" + UUID.randomUUID() }
        update { result.data }
        closeImport()
        val skipped = if (result.skipped > 0) " · ${result.skipped}개는 형식·범위 오류로 제외" else ""
        toast("${result.applied}개 항목을 적용했어요$skipped")
    }

    fun exportTo(uri: Uri) {
        val current = data.value ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use {
                        it.write(V3Codec.export(current).encodeToByteArray())
                    }
                }.isSuccess
            }
            toast(if (ok) "백업을 내보냈어요" else "내보내기에 실패했어요")
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)!!.use {
                        it.readBytes().decodeToString()
                    }
                }.getOrNull()
            }
            val current = data.value ?: return@launch
            val restored = text?.let { runCatching { V3Codec.import(it, current) }.getOrNull() }
            if (restored == null) toast("지원하지 않는 JSON 형식이에요")
            else {
                update { restored }
                toast("백업을 가져왔어요")
            }
        }
    }
}
