package ru.tamada.app.storage

import java.io.File
import java.io.IOException

/** Replaces the file in one step: a crash or a dead battery mid-write leaves the previous version intact. */
internal fun File.writeAtomically(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text, Charsets.UTF_8)
    if (!tmp.renameTo(this)) {
        tmp.delete()
        throw IOException("Не удалось сохранить $name")
    }
}
