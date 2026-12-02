package com.example.rag

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.nio.charset.Charset

data class WebPageFetchResult(
    val title: String,
    val content: String,
    val normalizedUrl: String,
    val host: String,
    val byteCount: Long
)

/**
 * Fetches and extracts clean plain-text content from public HTTP/HTTPS web pages for RAG indexing.
 * Enforces scheme validation, private/local IP blocking across redirects, bounded downloads,
 * and script/markup stripping.
 */
object WebPageFetcher {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_BODY_BYTES = 1_500_000
    private const val MAX_CONTENT_CHARS = 120_000

    private val SCRIPT_STYLE_REGEX = Regex(
        pattern = "<(script|style|noscript|svg|iframe|canvas|template|head)\\b[^>]*>[\\s\\S]*?</\\1>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val CHROME_BLOCK_REGEX = Regex(
        pattern = "<(nav|footer|aside)\\b[^>]*>[\\s\\S]*?</\\1>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val HTML_COMMENT_REGEX = Regex("<!--[\\s\\S]*?-->")
    private val TITLE_TAG_REGEX = Regex("<title\\b[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
    private val OG_TITLE_REGEX = Regex(
        "<meta\\b[^>]*property\\s*=\\s*[\"']og:title[\"'][^>]*content\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val H1_TAG_REGEX = Regex("<h1\\b[^>]*>([\\s\\S]*?)</h1>", RegexOption.IGNORE_CASE)
    private val BLOCK_BREAK_REGEX = Regex(
        "</?(p|div|section|article|main|br|li|ul|ol|h[1-6]|tr|blockquote|pre|hr)\\b[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val ALL_TAGS_REGEX = Regex("<[^>]+>")
    private val NUMERIC_HEX_ENTITY_REGEX = Regex("&#x([0-9a-fA-F]{1,6});")
    private val NUMERIC_DEC_ENTITY_REGEX = Regex("&#([0-9]{1,7});")
    private val MULTI_SPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
    private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

    fun normalizeAndValidateUrl(rawInput: String): URI {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Lütfen geçerli bir web adresi girin." }
        require(!trimmed.any { it.isWhitespace() }) { "Web adresi boşluk içeremez." }

        val candidate = if (trimmed.contains("://")) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            URI(candidate).normalize()
        } catch (_: Exception) {
            throw IllegalArgumentException("Geçersiz web adresi biçimi. Örn: https://tr.wikipedia.org/wiki/Yapay_zeka")
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        require(scheme == "http" || scheme == "https") {
            "Yalnızca http:// veya https:// web adresleri desteklenir."
        }
        require(uri.userInfo == null) {
            "Kimlik bilgisi içeren web adresleri desteklenmez."
        }
        val port = uri.port
        require(port == -1 || port == 80 || port == 443) {
            "Yalnızca standart HTTP/HTTPS (80/443) bağlantıları desteklenir."
        }
        val host = uri.host?.lowercase()?.trim().orEmpty()
        require(host.isNotEmpty() && host.contains('.')) {
            "Geçerli bir alan adı girin (ör. ornek.com)."
        }
        require(host != "localhost" && !host.endsWith(".local") && !host.endsWith(".internal")) {
            "Yerel veya dahili ağ adreslerine erişim güvenlik nedeniyle engellendi."
        }
        return uri
    }

    suspend fun fetchWebPage(rawUrl: String): WebPageFetchResult = withContext(Dispatchers.IO) {
        var currentUri = normalizeAndValidateUrl(rawUrl)

        for (attempt in 0..MAX_REDIRECTS) {
            verifyPublicHost(currentUri.host!!)

            val connection = (URL(currentUri.toASCIIString()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) TeacherRAG/1.0"
                )
                setRequestProperty("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5")
                setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
            }

            try {
                val status = connection.responseCode
                if (status in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("Web sayfası eksik yönlendirme döndürdü.")
                    if (attempt >= MAX_REDIRECTS) {
                        throw IllegalStateException("Çok fazla yönlendirme nedeniyle sayfa açılamadı.")
                    }
                    val resolved = currentUri.resolve(location.trim())
                    currentUri = normalizeAndValidateUrl(resolved.toASCIIString())
                    continue
                }

                if (status !in 200..299) {
                    throw IllegalStateException("Web sayfasına erişilemedi (HTTP $status).")
                }

                val contentType = connection.contentType.orEmpty().lowercase()
                val isSupportedContent = contentType.isBlank() ||
                    contentType.contains("text/") ||
                    contentType.contains("html") ||
                    contentType.contains("xml") ||
                    contentType.contains("json")
                if (!isSupportedContent) {
                    throw IllegalStateException("Bu bağlantı metin veya web sayfası içermiyor ($contentType).")
                }

                val rawBytes = readBoundedBytes(connection)
                val charset = parseCharset(contentType)
                val rawBody = String(rawBytes, charset)

                val finalUrl = currentUri.toASCIIString()
                val host = currentUri.host.orEmpty().lowercase()

                val (extractedTitle, extractedBody) = if (
                    contentType.contains("text/plain") ||
                    contentType.contains("application/json")
                ) {
                    val cleanPlain = normalizeWhitespace(rawBody)
                    val fallbackTitle = currentUri.path
                        ?.trim('/')
                        ?.substringAfterLast('/')
                        ?.ifBlank { host }
                        ?: host
                    fallbackTitle to cleanPlain
                } else {
                    extractFromHtml(rawBody, host)
                }

                if (extractedBody.length < 40) {
                    throw IllegalStateException(
                        "Bu web sayfasında okunabilir metin bulunamadı (sayfa yalnızca JavaScript ile yükleniyor olabilir)."
                    )
                }

                val headerLine = "Kaynak Web Adresi: $finalUrl"
                val finalContent = "$headerLine\n\n$extractedBody".take(MAX_CONTENT_CHARS)

                return@withContext WebPageFetchResult(
                    title = extractedTitle.take(180).ifBlank { host },
                    content = finalContent,
                    normalizedUrl = finalUrl,
                    host = host,
                    byteCount = rawBytes.size.toLong()
                )
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("Çok fazla yönlendirme nedeniyle web sayfası okunamadı.")
    }

    private fun verifyPublicHost(host: String) {
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (_: Exception) {
            throw IllegalStateException("Alan adı çözümlenemedi: $host")
        }
        if (addresses.isEmpty()) {
            throw IllegalStateException("Alan adı için geçerli IP bulunamadı.")
        }
        for (addr in addresses) {
            if (isBlockedAddress(addr)) {
                throw IllegalArgumentException(
                    "Özel veya yerel ağ adreslerine güvenlik nedeniyle erişilemez."
                )
            }
        }
    }

    private fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        if (addr is Inet4Address) {
            return isBlockedIpv4Bytes(addr.address)
        }
        if (addr is Inet6Address) {
            val bytes = addr.address
            val firstByte = bytes[0].toInt() and 0xFF
            // Block IPv6 Unique Local Addresses fc00::/7
            if ((firstByte and 0xFE) == 0xFC) return true
            // Check IPv4-mapped IPv6 addresses (::ffff:a.b.c.d)
            val isIpv4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isIpv4Mapped) {
                val ipv4 = byteArrayOf(bytes[12], bytes[13], bytes[14], bytes[15])
                if (isBlockedIpv4Bytes(ipv4)) return true
            }
        }
        return false
    }

    private fun isBlockedIpv4Bytes(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        // Block 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10, 127.0.0.0/8, 169.254.0.0/16, 172.16.0.0/12, 192.0.0.0/24, 192.168.0.0/16
        if (b0 == 0 || b0 == 10 || b0 == 127) return true
        if (b0 == 100 && b1 in 64..127) return true
        if (b0 == 169 && b1 == 254) return true
        if (b0 == 172 && b1 in 16..31) return true
        if (b0 == 192 && b1 == 168) return true
        if (b0 == 192 && b1 == 0 && b2 == 0) return true
        return false
    }

    private fun readBoundedBytes(connection: HttpURLConnection): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                val allowed = minOf(read, MAX_BODY_BYTES - total)
                if (allowed > 0) {
                    out.write(buffer, 0, allowed)
                    total += allowed
                }
                if (total >= MAX_BODY_BYTES) break
            }
        }
        return out.toByteArray()
    }

    private fun parseCharset(contentType: String): Charset {
        val charsetPart = contentType.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("charset=", ignoreCase = true) }
            ?.substringAfter("=")
            ?.trim('"', '\'', ' ')
        return try {
            if (!charsetPart.isNullOrBlank()) Charset.forName(charsetPart) else Charsets.UTF_8
        } catch (_: Exception) {
            Charsets.UTF_8
        }
    }

    private fun extractFromHtml(html: String, fallbackHost: String): Pair<String, String> {
        val rawTitle = OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: H1_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: fallbackHost

        val cleanTitle = decodeHtmlEntities(
            ALL_TAGS_REGEX.replace(rawTitle, " ")
        ).replace(MULTI_SPACE_REGEX, " ").trim().ifBlank { fallbackHost }

        var cleaned = HTML_COMMENT_REGEX.replace(html, " ")
        cleaned = SCRIPT_STYLE_REGEX.replace(cleaned, " ")
        cleaned = CHROME_BLOCK_REGEX.replace(cleaned, "\n")
        cleaned = BLOCK_BREAK_REGEX.replace(cleaned, "\n")
        cleaned = ALL_TAGS_REGEX.replace(cleaned, " ")
        cleaned = decodeHtmlEntities(cleaned)
        cleaned = normalizeWhitespace(cleaned)

        return cleanTitle to cleaned
    }

    private fun normalizeWhitespace(text: String): String {
        val lines = text.replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { MULTI_SPACE_REGEX.replace(it, " ").trim() }
        val joined = lines.joinToString("\n")
        return MULTI_NEWLINE_REGEX.replace(joined, "\n\n").trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        var result = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")

        result = NUMERIC_HEX_ENTITY_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else " "
        }
        result = NUMERIC_DEC_ENTITY_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull(10)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else " "
        }
        return result
    }
}
