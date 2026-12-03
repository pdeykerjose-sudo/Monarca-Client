package com.monarca.launcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ServerQuery {

    private const val HOST = "51.83.49.125"
    private const val PORT = 24894

    data class ServerInfo(
        val online: Boolean = false,
        val name: String = "Monarca Roleplay",
        val players: Int = 0,
        val maxPlayers: Int = 0,
        val ping: Long = -1,
        val gameMode: String = "",
        val language: String = ""
    )

    suspend fun getStatus(): ServerInfo =
        withContext(Dispatchers.IO) {
            try {
                val address = InetAddress.getByName(HOST)

                val request = ByteBuffer.allocate(11)
                    .order(ByteOrder.LITTLE_ENDIAN)

                request.put("SAMP".toByteArray())
                request.put(address.address)
                request.putShort(PORT.toShort())
                request.put('i'.code.toByte())

                DatagramSocket().use { socket ->
                    socket.soTimeout = 4000
                    socket.connect(address, PORT)

                    val packet = DatagramPacket(
                        request.array(),
                        request.array().size,
                        address,
                        PORT
                    )

                    val start = System.nanoTime()
                    socket.send(packet)

                    val response = DatagramPacket(
                        ByteArray(4096), 4096
                    )

                    socket.receive(response)

                    val ping = (System.nanoTime() - start) /
                        1_000_000

                    val buffer = ByteBuffer.wrap(
                        response.data, 0, response.length
                    ).order(ByteOrder.LITTLE_ENDIAN)

                    require(response.length >= 16)

                    val header = ByteArray(11)
                    buffer.get(header)

                    require(header.contentEquals(request.array()))

                    buffer.get()

                    val players =
                        buffer.short.toInt() and 0xFFFF

                    val maxPlayers =
                        buffer.short.toInt() and 0xFFFF

                    fun readText(): String {
                        val length = buffer.int
                        require(length in 0..buffer.remaining())
                        val bytes = ByteArray(length)
                        buffer.get(bytes)
                        return String(
                            bytes,
                            charset("windows-1252")
                        )
                    }

                    ServerInfo(
                        online = true,
                        name = readText(),
                        players = players,
                        maxPlayers = maxPlayers,
                        ping = ping,
                        gameMode = readText(),
                        language = readText()
                    )
                }
            } catch (e: Exception) {
                ServerInfo()
            }
        }
}

// FIN DEL CODIGO SERVER QUERY
