package dev.twonest.app.web

import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient

/**
 * `<input type="file">` 的桥。WebView 在 onShowFileChooser 里要一个 Intent，
 * Compose 这边用 rememberLauncherForActivityResult 去起 Activity，两边靠这个对象对接。
 */
class FileChooserBridge {

    private var pending: ValueCallback<Array<Uri>>? = null

    var launch: ((Intent) -> Unit)? = null

    fun open(
        params: WebChromeClient.FileChooserParams,
        callback: ValueCallback<Array<Uri>>?,
    ): Boolean {
        val starter = launch ?: return false
        pending?.onReceiveValue(null)
        pending = callback
        val intent = params.createIntent().apply {
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }
        return try {
            starter(intent)
            true
        } catch (t: Throwable) {
            pending = null
            false
        }
    }

    fun deliver(resultCode: Int, data: Intent?) {
        val callback = pending ?: return
        pending = null
        callback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
    }

    fun cancel() {
        pending?.onReceiveValue(null)
        pending = null
    }
}
