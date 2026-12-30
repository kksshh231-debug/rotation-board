package io.github.rotationboard.alarm

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** 이어폰 장치 감지. 알람 재생과 설정 화면의 상태 표시가 같이 쓴다. */
object AudioOutputs {
    // 앞에 있을수록 먼저 고른다. 통화용(SCO)은 음악이 나가지 않을 수 있어 마지막이다.
    private val HEADSET_TYPES: List<Int> = buildList {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        if (Build.VERSION.SDK_INT >= 31) {
            add(AudioDeviceInfo.TYPE_BLE_HEADSET)
            add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
        add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        add(AudioDeviceInfo.TYPE_USB_HEADSET)
        add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
    }

    private fun outputs(context: Context) =
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)

    fun headset(context: Context): AudioDeviceInfo? =
        outputs(context).filter { it.type in HEADSET_TYPES }.minByOrNull { HEADSET_TYPES.indexOf(it.type) }

    fun builtinSpeaker(context: Context): AudioDeviceInfo? =
        outputs(context).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    /** 연결 방식만 알려 준다. 기기 이름은 읽지 않는다. */
    fun headsetKind(device: AudioDeviceInfo): String = when (device.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth 통화용"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "유선"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
        else -> "Bluetooth"
    }

    fun volumePercent(context: Context, stream: Int): Int {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(stream)
        return if (max > 0) audio.getStreamVolume(stream) * 100 / max else 0
    }
}
