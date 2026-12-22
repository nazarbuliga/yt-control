package com.example.ytgeminicontrol.data.export

import com.example.ytgeminicontrol.data.local.VideoCacheEntity

object VideoCacheCsvExporter {
    const val HEADER = "title,channel,allow,category"
    private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun toCsv(rows: List<VideoCacheEntity>): String {
        val sb = StringBuilder()
        sb.append(HEADER)
        for (row in rows) {
            sb.append('\n')
            sb.append(escapeField(row.title))
            sb.append(',')
            sb.append(escapeField(row.channel))
            sb.append(',')
            sb.append(row.allow)
            sb.append(',')
            sb.append(escapeField(row.category))
        }
        return sb.toString()
    }

    internal fun escapeField(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw[0] in FORMULA_PREFIXES) {
            "'$raw"
        } else {
            raw
        }
        val needsQuoting = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }
}
