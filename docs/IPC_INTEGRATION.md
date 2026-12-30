# Подключение Skaz и Раи к Тамаде (Android AIDL IPC)

Модуль `:ipc-contract` спроектирован без сторонних библиотек — его можно подключить в проекты **Skaz** и **Рая** как Gradle-модуль (или скопировать папку `ipc-contract` / собрать `.aar`).

---

## 1. Подключение модуля `:ipc-contract`

В `settings.gradle.kts` проекта **Skaz** или **Рая**:

```kotlin
include(":ipc-contract")
project(":ipc-contract").projectDir = file("../Tamada/ipc-contract")
```

В `app/build.gradle.kts`:

```kotlin
dependencies {
    implementation(project(":ipc-contract"))
}
```

---

## 2. Интеграция в читалку **Skaz** (TTS + SFX)

### 2.1. Реализация `Service` в Skaz

```kotlin
package ru.skaz.ipc

import android.app.Service
import android.content.Intent
import android.os.IBinder
import ru.tamada.ipc.ISkazCallback
import ru.tamada.ipc.ISkazService
import ru.tamada.ipc.IpcConstants
import ru.tamada.ipc.SkazSpeakRequest

class SkazIpcService : Service() {

    private val binder = object : ISkazService.Stub() {
        override fun speak(requestJson: String, callback: ISkazCallback?) {
            val req = SkazSpeakRequest.fromJson(requestJson)
            // 1. Если req.preSfxId != null -> проиграть звук (fanfare / glass_clink / drumroll / magic_chime)
            // 2. Выбрать голос по req.voiceId (tamada / ded_moroz / storyteller)
            // 3. Озвучить req.text через ваш движок Skaz
            callback?.onSpeechStarted(req.requestId)
            // По завершении озвучки:
            // callback?.onSpeechFinished(req.requestId)
        }

        override fun playSfx(sfxId: String, volume: Float) {
            // Проиграть одиночный звуковой эффект из базы Skaz (glass_clink, applause, laughter, drumroll...)
        }

        override fun playSfxByQuery(query: String, volume: Float) {
            // Найти и проиграть звук из бесплатной медиатеки Skaz по запросу
            // (напр. "clinking wine glasses cheers applause laughter")
        }

        override fun playBackgroundMusic(moodQuery: String, volume: Float) {
            // Включить фоновую музыку из бесплатной медиатеки Skaz по настроению
            // (напр. "cozy festive jazz", "energetic dance party")
        }

        override fun setBackgroundMusicVolume(volume: Float) {
            // Audio ducking: Тамада приглушает музыку до 0.10–0.14f, пока говорит гость или Тамада,
            // и возвращает 0.55f после завершения тоста
        }

        override fun stopBackgroundMusic() {
            // Остановить фоновую музыку
        }

        override fun stop() {
            // Остановить текущую озвучку
        }

        override fun listVoicesJson(): String = """["tamada","ded_moroz","storyteller"]"""

        override fun listSfxJson(): String =
            """["fanfare","glass_clink","drumroll","bell","magic_chime","timer_tick","applause"]"""

        override fun isSpeaking(): Boolean = false // вернуть реальное состояние плеера Skaz

        override fun getProtocolVersion(): Int = IpcConstants.PROTOCOL_VERSION
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
```

### 2.2. Регистрация в `AndroidManifest.xml` проекта **Skaz**

```xml
<service
    android:name="ru.skaz.ipc.SkazIpcService"
    android:exported="true">
    <intent-filter>
        <action android:name="ru.tamada.ipc.ACTION_SKAZ_SERVICE" />
    </intent-filter>
</service>
```

---

## 3. Интеграция в голосового ассистента **Рая** (Mic + VAD + STT + Speaker ID + LLM)

### 3.1. Реализация `Service` в Рае

```kotlin
package ru.raya.ipc

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.RemoteCallbackList
import ru.tamada.ipc.IRayaCallback
import ru.tamada.ipc.IRayaService
import ru.tamada.ipc.IpcConstants
import ru.tamada.ipc.RayaListenConfig
import ru.tamada.ipc.RayaLlmRequest

class RayaIpcService : Service() {

    private val callbacks = RemoteCallbackList<IRayaCallback>()

    private val binder = object : IRayaService.Stub() {
        override fun registerCallback(callback: IRayaCallback?) {
            if (callback != null) callbacks.register(callback)
        }

        override fun unregisterCallback(callback: IRayaCallback?) {
            if (callback != null) callbacks.unregister(callback)
        }

        override fun startListening(configJson: String) {
            val config = RayaListenConfig.fromJson(configJson)
            // Запустить VAD + STT + SpeakerID в Рае.
            // При распознавании фразы рассылать callbacks.broadcast -> onTranscript(event.toJson())
            // Каждые config.ambientReportIntervalMs мс слать -> onAmbientStats(stats.toJson())
        }

        override fun stopListening() {
            // Приостановить микрофон (Тамада вызывает это, пока говорит Skaz, чтобы не ловить эхо)
        }

        override fun enrollSpeaker(guestId: String, guestName: String, audioUriOrPath: String) {
            // Открыть audioUriOrPath через contentResolver.openInputStream(Uri.parse(audioUriOrPath))
            // Посчитать голосовой эмбеддинг (WeSpeaker / sherpa-onnx) и сохранить за guestId
        }

        override fun clearEnrolledSpeakers() {
            // Очистить временные голосовые слепки прошлой вечеринки
        }

        override fun generateReply(requestJson: String) {
            val req = RayaLlmRequest.fromJson(requestJson)
            // Передать req.systemPrompt + req.userPrompt в локальную LLM Раи
            // Вернуть ответ через onLlmResponse(req.requestId, text, true, "")
        }

        override fun getStatusJson(): String = """{"ready":true}"""

        override fun getProtocolVersion(): Int = IpcConstants.PROTOCOL_VERSION
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
```

### 3.2. Регистрация в `AndroidManifest.xml` проекта **Рая**

```xml
<service
    android:name="ru.raya.ipc.RayaIpcService"
    android:exported="true">
    <intent-filter>
        <action android:name="ru.tamada.ipc.ACTION_RAYA_SERVICE" />
    </intent-filter>
</service>
```

---

## 4. Защита сервисов (рекомендуется для релиза)

Если **Тамада**, **Skaz** и **Рая** подписываются одним вашим keystore, добавьте в манифесты `Skaz` и `Раи`:

```xml
<permission
    android:name="ru.tamada.permission.IPC_ACCESS"
    android:protectionLevel="signature" />
```

и атрибут `android:permission="ru.tamada.permission.IPC_ACCESS"` на оба `<service>`. Тогда чужие приложения на телефоне не смогут подключиться к вашим сервисам.
