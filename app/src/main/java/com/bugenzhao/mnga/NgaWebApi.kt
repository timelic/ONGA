package com.bugenzhao.mnga

import com.bugenzhao.mnga.auth.NgaSession
import org.json.JSONException
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import javax.xml.parsers.DocumentBuilderFactory

/** Direct access to NGA's web endpoints, using the same signed-in session as the app endpoints. */
internal class NgaWebApi {
    fun request(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        session: NgaSession? = null,
        form: Map<String, String>? = null,
        allowEmptyResult: Boolean = true,
    ): JSONObject {
        val (status, body) = fetch(path, mapOf("__output" to "8") + parameters, session, form)
        val json = try {
            JSONObject(normalizeJson(body))
        } catch (_: JSONException) {
            checkStatus(status, session)
            throw parseError("JSON Parse")
        }
        val error = json.optJSONObject("error")
        if (error != null) {
            val message = error.optString("0").ifBlank { error.optString("message") }.ifBlank { error.optString("info") }
            if (!allowEmptyResult || !isEmptyResult(message)) webFailure(message, status, session)
            if (!json.has("data")) json.put("data", JSONObject())
        } else if (json.has("code") && json.optInt("code", -1) != 0) {
            val message = json.optString("msg")
            if (!allowEmptyResult || !isEmptyResult(message)) webFailure(message, status, session)
        }
        checkStatus(status, session)
        if (!json.has("data") && !json.has("result")) throw parseError("JSON Parse")
        return json
    }

    fun requestXml(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        session: NgaSession? = null,
        form: Map<String, String>? = null,
    ): Element {
        val format = if ("__output" in parameters) parameters else mapOf("lite" to "xml") + parameters
        val (status, body) = fetch(path, format, session, form)
        if (body.contains("<!DOCTYPE", ignoreCase = true)) throw parseError("XML Parse")
        val root = try {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
                setErrorHandler(DefaultHandler())
            }.parse(InputSource(StringReader(body))).documentElement
        } catch (_: SAXException) {
            checkStatus(status, session)
            throw parseError("XML Parse")
        } catch (_: IOException) {
            throw parseError("XML Parse")
        }
        if (root.tagName != "root") {
            checkStatus(status, session)
            throw parseError("XML Parse")
        }
        val frontend = root.webChild("__MESSAGE")
        val backend = root.webChild("error")
        val code = root.webChild("error_code")
        if (frontend != null || backend != null || code != null) {
            val message = frontend?.webChild("item", 1)?.textContent.orEmpty().ifBlank {
                backend?.webChild("item")?.textContent ?: backend?.textContent.orEmpty()
            }.trim()
            if (WebSuccess.none { it in message } && !isEmptyResult(message)) webFailure(message, status, session)
        }
        checkStatus(status, session)
        return root
    }

    fun requestHtml(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        session: NgaSession? = null,
        form: Map<String, String>? = null,
    ): String {
        val (status, body) = fetch(path, parameters, session, form)
        val error = HtmlMessage.find(body)?.groupValues?.get(1).orEmpty()
        if (error.isNotBlank()) webFailure(error, status, session)
        checkStatus(status, session)
        return body
    }

    fun locatePost(postId: String, session: NgaSession?): NgaLink.Thread? {
        require(postId.matches(WebUserId))
        val query = encode(mapOf("pid" to postId, "to" to "1"))
        var url = URL("$Origin/read.php?$query")
        repeat(3) {
            val location = requestAt(url, session, null) { connection, status ->
                if (status in 300..399) connection.getHeaderField("Location")
                else {
                    checkStatus(status, session)
                    null
                }
            } ?: return null
            val next = runCatching { URL(url, location) }.getOrNull() ?: return null
            if (next.protocol != "https" || next.host.lowercase() !in ReaderRedirectHosts ||
                next.userInfo != null || next.port !in setOf(-1, 443) || next.path != "/read.php") return null
            val target = ngaLink(next.toString()) as? NgaLink.Thread
            if (target?.topicId != null) return target
            url = next
        }
        return null
    }

    private fun fetch(
        path: String,
        parameters: Map<String, String>,
        session: NgaSession?,
        form: Map<String, String>?,
    ): Pair<Int, String> {
        require(path in WebPaths)
        val query = encode(mapOf("__inchst" to "UTF8") + parameters)
        return requestAt(URL("$Origin$path?$query"), session, form) { connection, status ->
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (output.size() + size > MaxResponseBytes) throw parseError("Response Size")
                    output.write(buffer, 0, size)
                }
                output.toByteArray()
            } ?: ByteArray(0)
            status to decode(bytes)
        }
    }

    private fun <T> requestAt(
        url: URL,
        session: NgaSession?,
        form: Map<String, String>?,
        read: (HttpURLConnection, Int) -> T,
    ): T {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            connection.useCaches = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            connection.setRequestProperty("Referer", "$Origin${url.path}")
            val userAgent = if (url.path == "/read.php") "NGA_WP_JW/(;WINDOWS)" else "Nga_Official/80024(Android12)"
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("X-User-Agent", userAgent)
            val fields = form.orEmpty().toMutableMap()
            if (session != null) {
                require(session.uid.matches(WebUserId) && session.token.isNotBlank())
                fields["access_uid"] = session.uid
                fields["access_token"] = session.token
            }
            val payload = encode(fields).toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            return read(connection, connection.responseCode)
        } catch (_: IOException) {
            throw NgaError("Network Connection", false, "暂时无法连接 NGA，请检查网络后重试。")
        } finally {
            connection.disconnect()
        }
    }

    private fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        bytes.toString(charset("GB18030"))
    }

    private fun encode(values: Map<String, String>): String = values.entries.joinToString("&") { (name, value) ->
        "${URLEncoder.encode(name, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
    }
}

private const val Origin = "https://bbs.nga.cn"
private val ReaderRedirectHosts = setOf("bbs.nga.cn", "nga.cn", "nga.178.com", "bbs.ngabbs.com", "ngabbs.com", "ngacn.cc")
private const val MaxResponseBytes = 4 * 1024 * 1024
private val WebUserId = Regex("[1-9][0-9]*")
private val WebPaths = setOf("/nuke.php", "/forum.php", "/thread.php", "/read.php", "/post.php")
private val HtmlMessage = Regex("""<!--\s*(?:msg|error)\s*[:=]\s*([^<]*?)\s*-->""", RegexOption.IGNORE_CASE)

private fun isEmptyResult(message: String): Boolean =
    listOf("没找到", "没有符合条件的结果").any { it in message }

private fun checkStatus(status: Int, session: NgaSession?) {
    if (status !in 200..299) webFailure("", status, session)
}

private fun webFailure(message: String, status: Int, session: NgaSession?): Nothing {
    val signedOut = session != null && (status == 401 || WebSignedOut.any(message::startsWith))
    throw when {
        signedOut -> NgaError("NGA", true, "NGA 登录已失效，请重新登录。")
        status >= 500 || status == 429 || (status !in 200..299 && message.isBlank()) -> NgaError("Error Response", false, "NGA 暂时无法响应，请稍后重试。")
        else -> NgaError("NGA", false, "NGA 无法处理此请求，可能需要相应的版面权限。")
    }
}

private val WebSuccess = listOf("完毕", "回帖成功", "回复成功", "发帖成功")
private val WebSignedOut = listOf("未登录", "未登入", "请先登录", "你必须先登录", "登录已失效")

private fun parseError(category: String) = NgaError(category, false, "暂时无法解析 NGA 返回的内容。")

private fun Element.webChild(name: String, index: Int = 0): Element? {
    var matches = 0
    for (i in 0 until childNodes.length) {
        val element = childNodes.item(i) as? Element ?: continue
        if (element.tagName == name && matches++ == index) return element
    }
    return null
}

/** A few legacy endpoints emit unquoted numeric object keys and literal controls in strings. */
private fun normalizeJson(body: String): String = buildString(body.length) {
    var quoted = false
    var escaped = false
    var index = 0
    while (index < body.length) {
        val char = body[index]
        if (quoted) {
            when {
                escaped -> { append(char); escaped = false }
                char == '\\' -> { append(char); escaped = true }
                char == '"' -> { append(char); quoted = false }
                char < ' ' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> append(char)
            }
        } else if (char == '"') {
            quoted = true
            append(char)
        } else if (char in '0'..'9') {
            val start = index
            while (index + 1 < body.length && body[index + 1] in '0'..'9') index++
            val next = (index + 1 until body.length).firstOrNull { !body[it].isWhitespace() }
            if (next != null && body[next] == ':') append('"')
            append(body, start, index + 1)
            if (next != null && body[next] == ':') append('"')
        } else {
            append(char)
        }
        index++
    }
}
