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
 * 登录通道：账号密码 / 短信验证码 / 扫码，全部原生实现，不经过 WebView。
 *
 * 三个通道共用同一个现实：抖音的 passport 接口对没有应用签名的客户端一律拒绝
 * （实测 `该应用无权限`、`非法应用`、`路由已封禁`）。所以这里不假装成功，
 * 服务端说什么就显示什么，界面据此引导。
 */
object Passport {

    data class Result(val ok: Boolean, val message: String)

    private const val UA =
        "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"

    private const val RSA_URL =
        "https://www.douyin.com/passport/web/get_rsa_key/?aid=6383&device_platform=webapp&account_sdk_source=web"

    private const val LOGIN_URL = "https://www.douyin.com/passport/web/login/"
    private const val SMS_URL = "https://www.douyin.com/passport/web/send_sms_code/"
    private const val QR_URL = "https://www.douyin.com/passport/web/get_qrcode/"
    private const val QR_CHECK_URL = "https://www.douyin.com/passport/web/check_qrconnect/"

    private val baseForm: Map<String, String>
        get() = linkedMapOf(
            "aid" to "6383",
            "device_platform" to "webapp",
            "account_sdk_source" to "web",
            "service" to "https://www.douyin.com",
        )

    // ---------------------------------------------------------------- 账号密码

    suspend fun login(username: String, password: String): Result = withContext(Dispatchers.IO) {
        val key = runCatching { get(RSA_URL).second }.getOrNull()?.let { parseRsaKey(it) }
        if (key.isNullOrBlank()) {
            return@withContext Result(false, "没拿到公钥：站点把登录接口拦了（风控）")
        }
        val encrypted = runCatching { encrypt(password, key) }.getOrNull()
            ?: return@withContext Result(false, "密码加密失败")

        val form = baseForm.toMutableMap().apply {
            put("username", username)
            put("password", encrypted)
            put("mix_mode", "1")
            put("fixed_mix_mode", "1")
        }
        finish(post(LOGIN_URL, form))
    }

    // ---------------------------------------------------------------- 短信

    /** 发验证码。服务端不认客户端时会直接回错误文案 */
    suspend fun sendSms(mobile: String): Result = withContext(Dispatchers.IO) {
        val form = baseForm.toMutableMap().apply {
            put("mobile", mobile)
            put("type", "24")
            put("is6Digits", "1")
        }
        val (code, body) = post(SMS_URL, form)
        val json = runCatching { JSONObject(body) }.getOrNull()
        val msg = json?.optString("message").orEmpty()
        val data = json?.optJSONObject("data")
        val desc = data?.optString("description").orEmpty()
        val err = data?.optInt("error_code", -1) ?: -1
        if (msg == "success" && err == 0) return@withContext Result(true, "验证码已发送")
        Result(false, describe(msg, desc, err, code))
    }

    /** 用手机号 + 验证码登录 */
    suspend fun loginWithSms(mobile: String, code: String): Result = withContext(Dispatchers.IO) {
        val form = baseForm.toMutableMap().apply {
            put("mobile", mobile)
            put("code", code)
            put("type", "24")
            put("mix_mode", "1")
        }
        finish(post(LOGIN_URL, form))
    }

    // ---------------------------------------------------------------- 扫码

    data class Qr(val ok: Boolean, val message: String, val token: String = "", val imageUrl: String = "")

    /** 生成登录二维码。返回图片地址（由界面自己加载）与轮询 token */
    suspend fun createQr(): Qr = withContext(Dispatchers.IO) {
        val (code, body) = get(QR_URL + "?aid=6383&device_platform=webapp&account_sdk_source=web")
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return@withContext Qr(false, "服务端返回看不懂：HTTP $code")
        val data = json.optJSONObject("data")
            ?: return@withContext Qr(false, json.optString("message").ifBlank { "没有二维码" })
        val err = data.optInt("error_code", -1)
        val img = data.optString("qrcode_url")
            .ifBlank { data.optString("qrcode_index_url") }
        val token = data.optString("token")
        if (err == 0 && img.isNotBlank()) Qr(true, "已生成", token, img)
        else Qr(false, describe(json.optString("message"), data.optString("description"), err, code))
    }

    /** 轮询扫码状态：0 待扫，1 成功，其它给文案 */
    suspend fun checkQr(token: String): Result = withContext(Dispatchers.IO) {
        val (code, body) = get(
            QR_CHECK_URL + "?aid=6383&device_platform=webapp&token=" + java.net.URLEncoder.encode(token, "UTF-8"),
        )
        val json = runCatching { JSONObject(body) }.getOrNull()
        val data = json?.optJSONObject("data")
        val err = data?.optInt("error_code", -1) ?: -1
        val status = data?.optString("status").orEmpty()
        when {
            err == 0 && (status == "2" || status == "4") && savedCookies() -> Result(true, "登录成功")
            err == 0 -> Result(false, "等待扫码确认")
            else -> Result(false, describe(json?.optString("message").orEmpty(), data?.optString("description").orEmpty(), err, code))
        }
    }

    // ---------------------------------------------------------------- 公共

    fun isLoggedIn(): Boolean {
        val c = CookieManager.getInstance().getCookie("https://www.douyin.com").orEmpty()
        return c.split("; ").any { it.startsWith("sessionid=") || it.startsWith("sid_tt=") }
    }

    private fun finish(response: Pair<Int, String>): Result {
        val (code, body) = response
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return Result(false, "服务端返回看不懂：HTTP $code")
        val data = json.optJSONObject("data")
        val message = json.optString("message").ifBlank { json.optString("description") }
        val errorCode = data?.optInt("error_code", -1) ?: -1
        return if (message.equals("success", true) || json.optInt("status_code", -1) == 0) {
            if (savedCookies()) Result(true, "登录成功")
            else Result(false, "服务端说成功，但没有下发登录 Cookie")
        } else {
            Result(false, describe(message, data?.optString("description").orEmpty(), errorCode, code))
        }
    }

    private fun describe(message: String, desc: String, errorCode: Int, http: Int): String {
        val detail = listOf(message, desc)
            .filter { it.isNotBlank() && it != "null" }
            .distinct()
            .joinToString("：")
        return detail.ifBlank { "登录失败（HTTP $http，error $errorCode）" }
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
