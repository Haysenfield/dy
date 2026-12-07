package dev.twonest.app

import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.twonest.app.ui.ShellApp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ShellApp() }
    }

    override fun onPause() {
        super.onPause()
        // 登录态全靠 Cookie，切后台必须写盘，否则被杀进程就掉登录
        CookieManager.getInstance().flush()
    }
}
