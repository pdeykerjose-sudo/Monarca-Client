
package com.monarca.launcher

import android.content.Context
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

class ResourceInstaller(context: Context) {

    private val root = File(
        context.filesDir,
        "monarca"
    )

    private val resources = File(root, "resources")
    private val temporary = File(root, "resources.tmp")
    private val archive = File(root, "resources.zip")
    private val marker = File(resources, ".installed")

    data class Progress(
        val status: String,
        val percent: Int,
        val downloaded: Long,
        val total: Long,
        val speed: Double
    )

    fun isInstalled(version: String): Boolean {
        return marker.isFile &&
            marker.readText() == version
    }

    fun resourceDirectory(): File {
        return resources
    }

    suspend fun install(
        downloadUrl: String,
        expectedSha256: String,
        version: String,
        compressedSize: Long,
        extractedSize: Long,
        onProgress: (Progress) -> Unit
    ): File = withContext(Dispatchers.IO) {

        require(downloadUrl.startsWith("https://")) {
            "La descarga debe utilizar HTTPS."
        }

        require(
            expectedSha256.matches(
                Regex("[a-fA-F0-9]{64}")
            )
        ) {
            "SHA-256 no válido."
        }

        require(
            compressedSize > 0 &&
            extractedSize > 0 &&
            compressedSize <= 10L * 1024 * 1024 * 1024 &&
            extractedSize <= 20L * 1024 * 1024 * 1024
        ) {
            "Tamaño de recursos no válido."
        }

        root.mkdirs()

        val available = StatFs(
            root.absolutePath
        ).availableBytes

        val required = compressedSize +
            extractedSize +
            100L * 1024 * 1024

        check(available >= required) {
            "No tienes suficiente espacio disponible."
        }

        temporary.deleteRecursively()
        archive.delete()

        suspend fun report(
            status: String,
            percent: Int,
            downloaded: Long = 0,
            total: Long = 0,
            speed: Double = 0.0
        ) {
            withContext(Dispatchers.Main) {
                onProgress(
                    Progress(
                        status,
                        percent,
                        downloaded,
                        total,
                        speed
                    )
                )
            }
        }

        try {

            report("Conectando con el servidor...", 0)

            val connection = URL(
                downloadUrl
            ).openConnection() as HttpsURLConnection

            connection.connectTimeout = 30000
            connection.readTimeout = 30000
            connection.instanceFollowRedirects = false

            val digest = MessageDigest.getInstance(
                "SHA-256"
            )

            var downloaded = 0L
            val start = SystemClock.elapsedRealtime()
            var lastUpdate = 0L

            try {

                connection.connect()

                check(connection.responseCode == 200) {
                    "Error HTTP: ${connection.responseCode}"
                }

                connection.inputStream.use { input ->

                    archive.outputStream().use { output ->

                        val buffer = ByteArray(65536)

                        while (true) {

                            coroutineContext.ensureActive()

                            val count = input.read(buffer)

                            if (count == -1) break

                            downloaded += count

                            check(downloaded <= compressedSize) {
                                "La descarga supera el tamaño esperado."
                            }

                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)

                            val now =
                                SystemClock.elapsedRealtime()

                            val seconds =
                                ((now - start) / 1000.0)
                                    .coerceAtLeast(0.001)

                            val speed =
                                downloaded / seconds

                            val percent =
                                (downloaded * 100 /
                                    compressedSize)
                                    .toInt()
                                    .coerceIn(0, 100)

                            if (now - lastUpdate >= 250) {

                                report(
                                    "Descargando recursos...",
                                    percent,
                                    downloaded,
                                    compressedSize,
                                    speed
                                )

                                lastUpdate = now
                            }
                        }
                    }
                }

            } finally {
                connection.disconnect()
            }

            check(downloaded == compressedSize) {
                "Descarga incompleta."
            }

            report(
                "Verificando integridad...",
                100,
                downloaded,
                compressedSize
            )

            val actualHash = digest.digest()
                .joinToString("") {
                    "%02x".format(it.toInt() and 0xff)
                }

            check(
                actualHash.equals(
                    expectedSha256,
                    ignoreCase = true
                )
            ) {
                "Los recursos están dañados o no coinciden."
            }

            temporary.mkdirs()

            val base = temporary.canonicalPath +
                File.separator

            var extracted = 0L
            var files = 0
            var entries = 0

            report("Instalando recursos...", 0)

            ZipInputStream(
                archive.inputStream().buffered()
            ).use { zip ->

                while (true) {

                    coroutineContext.ensureActive()

                    val entry = zip.nextEntry ?: break

                    entries++

                    check(entries <= 50000) {
                        "Demasiados elementos en el ZIP."
                    }

                    val destination = File(
                        temporary,
                        entry.name
                    )

                    check(
                        destination.canonicalPath
                            .startsWith(base)
                    ) {
                        "Ruta de archivo no permitida."
                    }

                    if (entry.isDirectory) {

                        destination.mkdirs()

                    } else {

                        destination.parentFile?.mkdirs()

                        destination.outputStream().use { output ->

                            val buffer = ByteArray(65536)

                            while (true) {

                                coroutineContext.ensureActive()

                                val count = zip.read(buffer)

                                if (count == -1) break

                                extracted += count

                                check(extracted <= extractedSize) {
                                    "Tamaño descomprimido excedido."
                                }

                                output.write(buffer, 0, count)
                            }
                        }

                        files++
                    }

                    zip.closeEntry()

                    report(
                        "Instalando recursos...",
                        (extracted * 100 / extractedSize)
                            .toInt()
                            .coerceIn(0, 100),
                        extracted,
                        extractedSize
                    )
                }
            }

            check(files > 0) {
                "El archivo ZIP está vacío."
            }

            check(extracted == extractedSize) {
                "Tamaño instalado incorrecto."
            }

            File(
                temporary,
                ".installed"
            ).writeText(version)

            val backup = File(root, "resources.backup")

            if (backup.exists() && !resources.exists()) {
                check(backup.renameTo(resources)) {
                    "No se pudo recuperar la instalación."
                }
            }

            backup.deleteRecursively()

            if (resources.exists()) {

                check(resources.renameTo(backup)) {
                    "No se pudo respaldar la instalación."
                }
            }

            if (!temporary.renameTo(resources)) {

                if (backup.exists()) {
                    backup.renameTo(resources)
                }

                error("No se pudieron instalar los recursos.")
            }

            backup.deleteRecursively()
            archive.delete()

            report(
                "Recursos instalados correctamente",
                100,
                extracted,
                extractedSize
            )

            resources

        } finally {

            archive.delete()
            temporary.deleteRecursively()
        }
    }
}
