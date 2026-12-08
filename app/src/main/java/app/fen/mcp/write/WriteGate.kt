package app.fen.mcp.write

class WriteGate(private val clock: () -> Long) {

    fun isEnabled(writeUntil: Long?): Boolean = writeUntil != null && writeUntil > clock()
}
