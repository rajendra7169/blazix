package com.blazify.video

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Google's own sign-in page for YouTube. The person types their password into
 * Google's page; once it sends them on to YouTube signed in, the cookies it
 * left are handed back, and the page is closed. Blazix never sees the password.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInPage(onSignedIn: (cookies: String) -> Unit) {
    val handedBack = remember { booleanArrayOf(false) }
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                CookieManager.getInstance().setAcceptCookie(true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        if (handedBack[0] || url == null) return
                        if (Uri.parse(url).host.orEmpty().endsWith("youtube.com")) {
                            val cookies = CookieManager.getInstance().getCookie(YOUTUBE).orEmpty()
                            if ("SAPISID=" in cookies) {
                                handedBack[0] = true
                                CookieManager.getInstance().flush()
                                onSignedIn(cookies)
                            }
                        }
                    }
                }
                loadUrl(SIGN_IN)
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Forgets the sign-in page's cookies, so the next sign-in starts fresh. */
fun forgetSignInPage() {
    CookieManager.getInstance().removeAllCookies(null)
    CookieManager.getInstance().flush()
}

private const val YOUTUBE = "https://www.youtube.com"

/** Google's sign-in, continuing to YouTube once done. */
private const val SIGN_IN = "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&hl=en" +
    "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26hl%3Den%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F"
