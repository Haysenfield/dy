package dev.twonest.app.engine

import android.util.Base64
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * 账号密码登录，原生实现，不走 WebView。
 *
 * 流程就是网页登录那一套：取 RSA 公钥 → 加密密码 → 提交表单。
 * 成功后服务端通过 Set-Cookie 下发 sessionid，这里写回 CookieManager，
 * 隐藏 WebView 与原生接口共用同一份登录态。
 *
 * 现实：passport 的路由风控很硬（实测 sso 域名 `路由已封禁`，www 域名回 `非法应用`）。
 * 所以这里不假装成功：服务端说什么就显示什么。
 */
object Passport {

    data class Result(val ok: Boolean, val message: String)

    private const val UA =
        "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"

    private const val RSA_URL =
        "https://www.douyin.com/passport/web/get_rsa_key/?aid=6383&device_platform=webapp&account_sdk_source=web"

    private const val LOGIN_URL = "https://www.douyin.com/passport/web/login/"

    suspend fun login(username: String, password: String): Result = withContext(Dispatchers.IO) {
        val key = runCatching { get(RSA_URL).second }.getOrNull()?.let { parseRsaKey(it) }
        if (key.isNullOrBlank()) {
            return@withContext Result(false, "没拿到公钥：站点把登录接口拦了（风控）")
        }
        val encrypted = runCatching { encrypt(password, key) }.getOrNull()
            ?: return@withContext Result(false, "密码加密失败")

        val form = linkedMapOf(
            "username" to username,
            "password" to encrypted,
            "mix_mode" to "1",
            "fixed_mix_mode" to "1",
            "aid" to "6383",
            "account_sdk_source" to "web",
            "service" to "https://www.douyin.com",
        )
        val (code, body) = post(LOGIN_URL, form)
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return@withContext Result(false, "服务端返回看不懂：HTTP $code")
        val data = json.optJSONObject("data")
        val message = json.optString("message").ifBlank { json.optString("description") }
        val errorCode = data?.optInt("error_code", -1) ?: -1
        val desc = data?.optString("description").orEmpty()

        if (message.equals("success", true) || json.optInt("status_code", -1) == 0) {
            return@withContext if (savedCookies()) Result(true, "登录成功")
            else Result(false, "服务端说成功，但没有下发登录 Cookie")
        }
        val detail = listOf(message, desc)
            .filter { it.isNotBlank() && it != "null" }
            .distinct()
            .joinToString("：")
        Result(false, if (detail.isBlank()) "登录失败（HTTP $code，error $errorCode）" else detail)
    }

    /** 已经在别处登录过：CookieManager 里有 sessionid */
    fun isLoggedIn(): Boolean {
        val c = CookieManager.getInstance().getCookie("https://www.douyin.com").orEmpty()
        return c.split("; ").any { it.startsWith("sessionid=") || it.startsWith("sid_tt=") }
    }

    private fun savedCookies(): Boolean {
        CookieManager.getInstance().flush()
        return isLoggedIn()
    }

    private fun parseRsaKey(body: String): String? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val data = json.optJSONObject("data") ?: return null
        return data.optString("public_key").takeIf { it.isNotBlank() && it != "null" }
    }

    private fun encrypt(plain: String, publicKey: String): String? {
        val bytes = Base64.decode(publicKey, Base64.DEFAULT)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return Base64.encodeToString(cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun get(url: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Referer", "https://www.douyin.com/")
        }
        return try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun post(url: String, form: Map<String, String>): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Referer", "https://www.douyin.com/")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        return try {
            val body = form.entries.joinToString("&") { (k, v) ->
                "$k=" + java.net.URLEncoder.encode(v, "UTF-8")
            }
            conn.outputStream.use { out: OutputStream -> out.write(body.toByteArray()) }

            // 先把 Set-Cookie 落进 CookieManager，再读正文
            conn.headerFields["Set-Cookie"]?.forEach { raw ->
                val pair = raw.substringBefore(";")
                if (pair.contains("=")) {
                    CookieManager.getInstance().setCookie("https://www.douyin.com", pair)
                }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }
}
