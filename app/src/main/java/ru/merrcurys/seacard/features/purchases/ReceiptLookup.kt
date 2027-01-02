package ru.merrcurys.seacard.features.purchases

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.format.DateTimeFormatter

/** Optional, user-authorized lookup. Only fiscal QR references are sent; no card data. */
internal object ReceiptLookup {
    private const val endpoint = "https://proverkacheka.com/api/v1/check/get"
    private val format = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss")
    fun raw(fiscal: FiscalReceipt): String = "t=${fiscal.time.format(format)}&s=${java.math.BigDecimal.valueOf(fiscal.kopecks,2).toPlainString()}&fn=${fiscal.fn}&i=${fiscal.fd}&fp=${fiscal.fp}&n=${fiscal.operation}"
    fun decode(response: String, expected: FiscalReceipt): DetailedReceipt {
        require(response.length <= 2_000_000)
        val root = JSONObject(response)
        if (root.optInt("code") != 1) throw IllegalStateException("Чек пока не получен или исчерпан лимит сервиса")
        val receipt = root.optJSONObject("data")?.optJSONObject("json") ?: throw IllegalStateException("Сервис не вернул состав чека")
        val detail = ReceiptImport.read(receipt.toString()).singleOrNull() ?: throw IllegalStateException("Не удалось прочитать позиции чека")
        require(detail.fiscal.key == expected.key && detail.fiscal.operation == expected.operation && detail.fiscal.kopecks == expected.kopecks && detail.fiscal.time.withSecond(0).withNano(0) == expected.time.withSecond(0).withNano(0)) { "Ответ не совпадает с QR чека" }
        return detail
    }
    fun fetch(fiscal: FiscalReceipt, token: String): DetailedReceipt {
        require(token.isNotBlank() && token.length <= 512)
        val body = mapOf("qrraw" to raw(fiscal), "token" to token).entries.joinToString("&") { (k,v) -> "$k=${URLEncoder.encode(v,"UTF-8")}" }.toByteArray(Charsets.UTF_8)
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            if (connection.responseCode !in 200..299) throw IllegalStateException("Сервис чеков недоступен (${connection.responseCode})")
            val response = connection.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream(); val bytes = ByteArray(8192)
                while (true) { val n = stream.read(bytes); if(n < 0) break; require(out.size()+n <= 2_000_000); out.write(bytes,0,n) }
                out.toString("UTF-8")
            }
            return decode(response, fiscal)
        } finally { connection.disconnect() }
    }
}
