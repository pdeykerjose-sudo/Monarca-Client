package com.monarca.launcher
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.util.zip.ZipInputStream
import android.content.Context
import com.samp.mobile.R
import java.io.File
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale

private val Purple = Color(0xFF912CE5)
private val Panel = Color(0xE6191026)
private val Gold = Color(0xFFFFD580)
private val Green = Color(0xFF78DB92)
private val Red = Color(0xFFFF5252)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation =
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Purple,
                    background = Color.Black,
                    surface = Panel,
                    onSurface = Color.White
                )
            ) {
                MonarcaLauncher()
            }
        }
    }
}

@Composable
fun MonarcaLauncher() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installer = remember {
        ResourceInstaller(context.applicationContext)
    }
    val prefs = remember {
        context.getSharedPreferences("monarca_settings", 0)
    }
    val nativeStatus = "Cliente SA-MP: pendiente de prueba"

    var playerName by remember {
        mutableStateOf(prefs.getString("player_name", "") ?: "")
    }
    val selectedServer = "LATAM 01"
    var serverMenu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var percent by remember { mutableStateOf(0) }
    var speed by remember { mutableStateOf(0.0) }
    var downloaded by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    var serverInfo by remember {
        mutableStateOf(ServerQuery.ServerInfo())
    }
    var checkingServer by remember { mutableStateOf(true) }
    var serverChecked by remember { mutableStateOf(false) }
    var refreshRequest by remember { mutableStateOf(0) }

    LaunchedEffect(refreshRequest, loading) {
        prefs.edit().putString("server", selectedServer).apply()
        if (!loading) {
            while (isActive) {
                checkingServer = true
                try {
                    val result = ServerQuery.getStatus()
                    ensureActive()
                    serverInfo = result
                    serverChecked = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    serverInfo = ServerQuery.ServerInfo()
                    serverChecked = true
                } finally {
                    checkingServer = false
                }
                delay(30000L)
            }
        }
    }

    val serverStatus = when {
        checkingServer && !serverChecked -> "CONSULTANDO..."
        serverInfo.online -> "EN LINEA"
        else -> "SIN RESPUESTA"
    }

    val serverColor = when {
        checkingServer && !serverChecked -> Gold
        serverInfo.online -> Green
        else -> Red
    }

    val exportTrace = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            // Complete this small local copy before the activity can be recreated.
            message = try {
                val report = File(context.filesDir, "motor-traza.bin")
                check(report.isFile && report.length() > 0) {
                    "Primero pulsa COMPROBAR MOTOR."
                }
                val size = report.length()
                val written = requireNotNull(context.contentResolver.openOutputStream(uri, "w")) {
                    "No se pudo abrir el destino."
                }.use { out ->
                    val n = report.inputStream().use { it.copyTo(out) }
                    out.flush()
                    n
                }
                check(written == size) { "Exportacion incompleta" }
                val verified = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    val buffer = ByteArray(8192)
                    var count = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                    }
                    count
                }
                check(verified == size) { "Destino incompleto: $verified de $size bytes" }
                "Traza exportada y verificada: $verified bytes."
            } catch (e: Exception) {
                "Error al exportar: ${e.message}"
            }
        }
    }

    val importZip = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !installing) {
            loading = true
            installing = true
            percent = 0
            speed = 0.0
            downloaded = 0L
            total = 0L
            detail = ""
            status = "Importando recursos..."
            downloadJob = scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        importLocalResources(context, uri)
                    }
                    percent = 100
                    status = "Importacion terminada"
                    detail = "Pulsa VOLVER y luego JUGAR para verificar los archivos."
                } catch (e: CancellationException) {
                    status = "Importacion cancelada"
                    throw e
                } catch (e: Exception) {
                    status = "Error de importacion"
                    detail = e.message ?: "ZIP no valido"
                } finally {
                    installing = false
                }
            }
        }
    }

    fun startInstallation(force: Boolean, playAfter: Boolean) {
        if (installing) return
        loading = true
        installing = true
        percent = 0
        speed = 0.0
        downloaded = 0L
        total = 0L
        detail = ""
        status = "Comprobando recursos..."

        downloadJob = scope.launch {
            try {
                val localReady = withContext(Dispatchers.IO) {
                    context.getExternalFilesDir(null)?.let { missingResources(it).isEmpty() } == true
                }
                if (!(playAfter && localReady && !force)) {
                val config = withContext(Dispatchers.IO) {
                    context.assets.open("resources.json")
                        .bufferedReader()
                        .use { JSONObject(it.readText()) }
                }

                check(config.getBoolean("enabled")) {
                    "Sistema de recursos desactivado."
                }

                val version = config.getString("version")
                val url = config.getString("url")
                val sha256 = config.getString("sha256")
                val compressedSize = config.getLong("compressedSize")
                val extractedSize = config.getLong("extractedSize")

                val installed = withContext(Dispatchers.IO) {
                    installer.isInstalled(version)
                }

                if (force || !installed) {
                    installer.install(
                        downloadUrl = url,
                        expectedSha256 = sha256,
                        version = version,
                        compressedSize = compressedSize,
                        extractedSize = extractedSize,
                        onProgress = { progress ->
                            status = progress.status
                            percent = progress.percent
                            downloaded = progress.downloaded
                            total = progress.total
                            speed = progress.speed
                        }
                    )
                }

                percent = 100
                speed = 0.0

                status = if (installed && !force)
                    "Recursos ya instalados"
                else "Recursos instalados correctamente"

                detail = "Version de recursos: $version"

                } else {
                    percent = 100
                    status = "Recursos locales encontrados"
                }

                if (playAfter) {
                    delay(500L)
                    status = "Comprobando archivos del juego..."
                    withContext(Dispatchers.IO) {
                        val root = requireNotNull(context.getExternalFilesDir(null))
                        val source = installer.resourceDirectory()
                        check(playerName.matches(Regex("[A-Za-z0-9_]{3,24}"))) { "Nombre invalido: usa 3 a 24 letras, numeros o guion bajo" }
                        if (!localReady) {
                            source.listFiles()?.filter { it.name != ".installed" && it.name != "SAMP" }?.forEach { it.copyRecursively(File(root, it.name), overwrite = false, onError = { _, _ -> OnErrorAction.SKIP }) }
                            File(source, "SAMP").listFiles()?.filter { it.name != "settings.ini" }?.forEach { it.copyRecursively(File(root, "SAMP/${it.name}"), overwrite = false, onError = { _, _ -> OnErrorAction.SKIP }) }
                        }
                        val missing = missingResources(root)
                        check(missing.isEmpty()) { "Faltan recursos: " + missing.joinToString() }
                        val config = File(root, "SAMP/settings.ini")
                        config.parentFile?.mkdirs()
                        val template = context.assets.open("settings.ini").bufferedReader().use { it.readText() }
                        config.writeText(template.replace(Regex("(?m)^name\\s*=.*$"), "name = $playerName"))
                    }
                    status = "Iniciando cliente SA-MP..."
                    context.startActivity(Intent().setClassName(context, "com.samp.mobile.game.SAMP"))
                    loading = false
                }

            } catch (e: CancellationException) {
                status = "Instalacion cancelada"
                detail = "Puedes volver a intentarlo."
                speed = 0.0
                throw e

            } catch (e: Exception) {
                status = "Error al preparar el cliente"
                detail = e.message ?: "Comprueba los recursos y tu conexion."
                speed = 0.0

            } finally {
                installing = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Image(
            painter = painterResource(
                if (loading) R.drawable.loading
                else R.drawable.background
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
        )

        if (loading) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Panel)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "MONARCA ROLEPLAY",
                    color = Gold,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(8.dp))
                Text(status, color = Color.White)
                Spacer(Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = percent.coerceIn(0, 100) / 100f,
                    modifier = Modifier.fillMaxWidth(0.85f).height(8.dp),
                    color = Purple
                )

                Text(
                    "$percent%",
                    color = Gold,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )

                if (total > 0) {
                    Text(
                        "$downloaded / $total bytes",
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                }

                if (speed > 0) {
                    Text(
                        String.format(
                            Locale.US,
                            "%.2f KB/s",
                            speed / 1024.0
                        ),
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                }

                if (detail.isNotEmpty()) {
                    Text(
                        detail,
                        color = Color.LightGray,
                        fontSize = 13.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Button(onClick = {
                    if (installing) {
                        status = "Cancelando..."
                        downloadJob?.cancel()
                    } else {
                        loading = false
                    }
                }) {
                    Text(if (installing) "CANCELAR" else "VOLVER")
                }
            }

        } else {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_icon),
                        contentDescription = "Monarca",
                        modifier = Modifier.size(48.dp)
                    )

                    Spacer(Modifier.width(10.dp))

                    Text(
                        "MONARCA ROLEPLAY",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.weight(1f))

                    TextButton(onClick = { settings = true }) {
                        Text("AJUSTES")
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .background(Panel, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text("MI PERSONAJE", color = Gold,
                            fontWeight = FontWeight.Bold, fontSize = 17.sp)

                        Spacer(Modifier.height(8.dp))

                        Text("Sin iniciar sesion", color = Color.LightGray)

                        PlayerInfo("Nivel", "—")
                        PlayerInfo("Efectivo", "—")
                        PlayerInfo("Banco", "—")
                        PlayerInfo("Bienes raices", "—")
                        PlayerInfo("Vehiculos", "—")

                        OutlinedButton(
                            onClick = {
                                message = "Sistema de cuentas pendiente de conectar con la API."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("INICIAR SESION")
                        }
                    }

                    Spacer(Modifier.weight(0.8f))

                    Column(
                        Modifier.weight(1.2f).fillMaxHeight()
                            .background(Panel, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Column(
                            Modifier.weight(1f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text("SERVIDORES", color = Gold,
                                fontWeight = FontWeight.Bold, fontSize = 17.sp)

                            Box {
                                OutlinedButton(
                                    onClick = { serverMenu = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("$selectedServer ▼")
                                }

                                DropdownMenu(
                                    expanded = serverMenu,
                                    onDismissRequest = { serverMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("LATAM 01") },
                                        onClick = { serverMenu = false }
                                    )
                                }
                            }

                            Text("MONARCA ROLEPLAY", color = Gold,
                                fontSize = 16.sp, fontWeight = FontWeight.Bold)

                            Text("● $serverStatus", color = serverColor,
                                fontSize = 13.sp, fontWeight = FontWeight.Bold)

                            PlayerInfo(
                                "Jugadores",
                                if (serverInfo.online)
                                    "${serverInfo.players}/${serverInfo.maxPlayers}"
                                else "—"
                            )

                            PlayerInfo(
                                "Ping",
                                if (serverInfo.online)
                                    "${serverInfo.ping} ms"
                                else "—"
                            )

                            Text(
                                if (checkingServer) "Actualizando servidor..."
                                else "Actualizacion cada 30 segundos",
                                color = Color.LightGray,
                                fontSize = 10.sp
                            )

                            TextButton(
                                onClick = { refreshRequest++ },
                                enabled = !checkingServer
                            ) {
                                Text("ACTUALIZAR", fontSize = 11.sp)
                            }

                            Text(
                                nativeStatus,
                                color = Gold,
                                fontSize = 11.sp
                            )

                            OutlinedTextField(
                                value = playerName,
                                onValueChange = {
                                    playerName = it.take(24)
                                    prefs.edit()
                                        .putString("player_name", playerName)
                                        .apply()
                                },
                                label = { Text("Nombre del jugador") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        Button(
                            onClick = {
                                if (playerName.isBlank()) {
                                    message = "Escribe tu nombre de jugador."
                                } else if (!serverChecked) {
                                    message = "Estamos consultando el servidor."
                                } else {
                                    startInstallation(false, true)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Purple,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("▶ JUGAR", fontSize = 19.sp,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("V1.6.0 BETA", color = Color.White, fontSize = 11.sp)

                    Spacer(Modifier.weight(1f))

                    TextButton(onClick = { importZip.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }) {
                        Text("IMPORTAR ZIP")
                    }

                    TextButton(onClick = {
                        startInstallation(false, false)
                    }) {
                        Text("RECURSOS")
                    }

                            TextButton(onClick = {
                        startInstallation(true, false)
                    }) {
                        Text("REPARAR")
                    }

                    TextButton(onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://discord.gg/cYMuV9uXh")
                                )
                            )
                        } catch (e: Exception) {
                            message = "No se pudo abrir Discord."
                        }
                    }) {
                        Text("DISCORD")
                    }
                }
            }
        }

        if (settings) {
            AlertDialog(
                onDismissRequest = { settings = false },
                title = { Text("Configuracion") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Monarca Launcher V1.6.0")
                        Text("Cliente SA-MP integrado")
                        Text("Orientacion: horizontal")
                        Text("Servidor: $selectedServer")
                        Text("Estado: $serverStatus", color = serverColor)
                        Text(nativeStatus)
                        Text("Modo: cliente SA-MP")
                        Text("Multijugador: pendiente de prueba")

                        OutlinedButton(onClick = {
                            refreshRequest++
                            settings = false
                        }) {
                            Text("ACTUALIZAR SERVIDOR")
                        }

                        OutlinedButton(onClick = {
                            settings = false
                            scope.launch {
                                message = withContext(Dispatchers.IO) {
                                    runCatching { readMotorTrace(context) }
                                        .getOrElse { it.message ?: "Sin diagnostico" }
                                }
                            }
                        }) {
                            Text("COMPROBAR MOTOR")
                        }

                        OutlinedButton(onClick = {
                            settings = false
                            if (File(context.filesDir, "motor-traza.bin").length() > 0L) {
                                exportTrace.launch("motor-traza.bin")
                            } else {
                                message = "Primero pulsa COMPROBAR MOTOR para recuperar la traza."
                            }
                        }) {
                            Text("EXPORTAR TRAZA")
                        }

                        OutlinedButton(onClick = {
                            playerName = ""
                            prefs.edit().remove("player_name").apply()
                            settings = false
                        }) {
                            Text("BORRAR NOMBRE GUARDADO")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { settings = false }) {
                        Text("CERRAR")
                    }
                }
            )
        }

        if (message.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { message = "" },
                title = { Text("Monarca Launcher") },
                text = { Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) { Text(message) } },
                confirmButton = {
                    TextButton(onClick = { message = "" }) {
                        Text("ACEPTAR")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Monarca", message))
                    }) { Text("COPIAR") }
                }
            )
        }
    }
}

@Composable
fun PlayerInfo(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Text(value, color = Gold,
            fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

// FIN DEL CODIGO MONARCA V1.6.0

private val requiredFiles = listOf("main.scm", "script.img", "peds.ide",
    "vehicles.ide", "gta.dat", "handling.cfg", "weapon.dat")


private fun missingResources(root: File): List<String> {
    val missing = mutableListOf<String>()

    fun valid(path: String): Boolean {
        val file = File(root, path)
        return file.isFile && file.length() > 0L
    }

    for (name in requiredFiles) {
        if (!valid("SAMP/$name")) {
            missing.add("SAMP/$name")
        }
    }

    if (!valid("TEXT/AMERICAN.GXT")) {
        missing.add("TEXT/AMERICAN.GXT")
    }

    val databases = listOf(
        "gta3", "gta_int", "menu",
        "mobile", "player", "samp", "txd"
    )

    val formats = listOf("dxt", "etc", "pvr")
    val extensions = listOf("dat", "tmb", "toc")

    for (db in databases) {
        val complete = formats.any { format ->
            extensions.all { ext ->
                valid("texdb/$db/$db.$format.$ext")
            }
        }

        if (!complete) {
            
val folderName = when (folder) {
    "samp" -> "SAMP"
    "text" -> "TEXT"
    else -> folder
}

val remaining = parts.drop(index + 1).map {
    if (folder == "text")
        it.uppercase(Locale.ROOT)
    else it
}

(listOf(folderName) + remaining).joinToString("/")

        }

        if (!valid("texdb/$db/$db.txt")) {
            missing.add("texdb/$db/$db.txt")
        }
    }

    return missing
}


private suspend fun importLocalResources(context: Context, uri: Uri) {
    val root = requireNotNull(context.getExternalFilesDir(null))
    val stage = java.nio.file.Files.createTempDirectory(root.toPath(), ".import-").toFile()
    val limit = 4L * 1024 * 1024 * 1024
    var bytes = 0L
    var count = 0
    val allowedRoots = setOf("samp", "texdb", "audio", "anim", "data", "models", "movies", "text")
    try {
        val input = requireNotNull(context.contentResolver.openInputStream(uri))
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zip.nextEntry ?: break
                check(++count <= 20000) { "Demasiadas entradas ZIP" }
                val name = entry.name.replace('\\', '/')
                val parts = name.trimEnd('/').split('/')
                check(!name.startsWith("/") && parts.none { it == ".." || it == "." || it.isEmpty() || ':' in it }) { "Ruta ZIP no valida" }
                if (entry.isDirectory) continue
                val leaf = parts.last()
                val lower = leaf.lowercase(Locale.ROOT)
                val index = parts.indexOfFirst { it.lowercase(Locale.ROOT) in allowedRoots }
                val relative = if (lower in requiredFiles && (index < 0 || parts[index].equals("samp", true))) {
                    "SAMP/$lower"
                } else if (index >= 0) {
                    val folder = parts[index].lowercase(Locale.ROOT)
                    (listOf(if (folder == "samp") "SAMP" else folder) + parts.drop(index + 1)).joinToString("/")
                } else null
                val blocked = lower == "settings.ini" || lower.startsWith(".") ||
                    lower.substringAfterLast('.', "") in setOf("so","apk","dex","jar","exe","dll","sh","lua","luac","js","bat","py")
                val target = if (relative != null && !blocked) File(stage, relative) else null
                val out = target?.let {
                    check(it.canonicalPath.startsWith(stage.canonicalPath + File.separator))
                    check(!it.exists()) { "Archivo duplicado: $relative" }
                    it.parentFile?.mkdirs()
                    it.outputStream()
                }
                try {
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = zip.read(buffer)
                        if (n < 0) break
                        bytes += n
                        check(bytes <= limit) { "ZIP demasiado grande" }
                        out?.write(buffer, 0, n)
                    }
                } finally { out?.close() }
                zip.closeEntry()
            }
        }
        check(stage.walkTopDown().any { it.isFile }) { "No se encontraron recursos compatibles" }
        // Commit only after extraction finishes. Preserve existing resources.
        stage.walkTopDown().filter { it.isFile }.forEach { file ->
            val dest = File(root, file.relativeTo(stage).path)
            check(dest.canonicalPath.startsWith(root.canonicalPath + File.separator))
            if (!dest.exists() || dest.length() == 0L) {
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
        }
    } finally { stage.deleteRecursively() }
}


private fun readMotorTrace(context: Context): String {
    val stage = File(context.filesDir, "motor-diagnostico.txt")
    val last = if (stage.isFile) stage.readText() else "Sin registro"
    if (android.os.Build.VERSION.SDK_INT < 30) return last + "\nAndroid no admite este informe"
    val am = context.getSystemService(android.app.ActivityManager::class.java)
    val exit = am.getHistoricalProcessExitReasons(context.packageName, 0, 20)
        .firstOrNull { it.processName == context.packageName + ":game" }
        ?: return last + "\nSin salida registrada"
    val header = "$last\nSalida: ${exit.reason}, estado: ${exit.status}\n${exit.description ?: ""}\nFecha: ${java.util.Date(exit.timestamp)}"
    val trace = exit.traceInputStream ?: return header + "\nAndroid no entrego traza nativa."
    val report = File(context.filesDir, "motor-traza.bin")
    val temp = File.createTempFile("motor-traza-", ".tmp", context.filesDir)
    try {
        trace.use { input -> temp.outputStream().use { input.copyTo(it) } }
        check(temp.length() > 0) { "Traza vacia" }
        check(temp.renameTo(report)) { "No se pudo guardar la traza" }
    } finally { temp.delete() }
    val bytes = report.inputStream().use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < 4 * 1024 * 1024) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        out.toByteArray()
    }
    // Native tombstones on Android 12+ are protobuf, not plain text.
    val strings = Regex("[ -~]{5,}").findAll(String(bytes, Charsets.ISO_8859_1))
        .map { it.value }.filter { it.contains(".so") || it.contains("SIGSEGV") || it.contains("backtrace", true) || it.contains("fault", true) || it.contains("abort", true) }.distinct().take(100).joinToString("\n")
    return header + "\nTraza: ${report.length()} bytes\n" +
        (strings.ifBlank { "Sin cadenas legibles en la traza binaria" }) +
        "\nExtracto de cadenas, no backtrace simbolizado."
}
