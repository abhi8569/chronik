package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Type

class JsonFileStore<T>(
    context: Context,
    fileName: String,
    private val type: Type,
    private val defaultValue: () -> T
) {
    private val file = File(context.filesDir, fileName)
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    @Synchronized
    fun read(): T {
        if (!file.exists()) return defaultValue()
        return try {
            gson.fromJson(file.readText(Charsets.UTF_8), type) ?: defaultValue()
        } catch (_: Exception) {
            defaultValue()
        }
    }

    @Synchronized
    fun write(value: T) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        val bytes = gson.toJson(value).toByteArray(Charsets.UTF_8)
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }
}
