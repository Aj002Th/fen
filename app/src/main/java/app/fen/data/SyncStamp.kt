package app.fen.data

/** 一条记录最后一次被写入的时间和设备，云端合并时用。 */
data class SyncStamp(
    val updatedAt: Long,
    val updatedBy: String,
)
