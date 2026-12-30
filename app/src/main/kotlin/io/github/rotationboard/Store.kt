package io.github.rotationboard

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.V3Codec
import java.io.InputStream
import java.io.OutputStream

private object AppDataSerializer : Serializer<AppData> {
    override val defaultValue = AppData()

    override suspend fun readFrom(input: InputStream): AppData = try {
        V3Codec.decodeState(input.readBytes().decodeToString())
    } catch (e: Exception) {
        throw CorruptionException("저장 데이터를 읽을 수 없습니다", e)
    }

    override suspend fun writeTo(t: AppData, output: OutputStream) {
        output.write(V3Codec.encodeState(t).encodeToByteArray())
    }
}

val Context.appStore: DataStore<AppData> by dataStore(
    fileName = "rotation.json",
    serializer = AppDataSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { AppData() },
)
