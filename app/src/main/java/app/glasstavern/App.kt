package app.glasstavern

import android.app.Application

/**
 * VM живёт в Application, а не в Activity: генерация ответа продолжается,
 * даже если окно закрыто или смахнуто из недавних (пока работает foreground-сервис).
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Fonts.init(filesDir)
    }

    val vm: VM by lazy { VM(this) }
    @Volatile var foreground = false
}
