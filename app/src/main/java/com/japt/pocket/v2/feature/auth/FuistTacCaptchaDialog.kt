package com.japt.pocket.v2.feature.auth

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.designsystem.AppRadii

/**
 * 内嵌学校官方 Tianai Captcha (`tac.min.js`) 滑块验证弹窗。
 *
 * - 仅允许加载 `portal.fzfu.edu.cn`，禁用文件与内容访问；
 * - 由用户亲手拖动滑块完成验证，官方 `validSuccess` 回调仅回传 `res.data.id`（`randCode`）；
 * - 不做任何自动识别、计算轨迹或绕过。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FuistTacCaptchaDialog(
    onSuccess: (randCode: String) -> Unit,
    onDismiss: () -> Unit,
    onError: (String) -> Unit,
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef: WebView? = remember { null }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.apply {
                    stopLoading()
                    removeJavascriptInterface(BRIDGE_NAME)
                    destroy()
                }
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(AppRadii.Modal),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "安全验证",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                }
                Text(
                    text = "请拖动下方滑块完成拼图验证，验证通过后将自动发送短信验证码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp),
                    factory = { context ->
                        WebView(context).apply {
                            webViewRef = this
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(Color.TRANSPARENT)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                cacheMode = WebSettings.LOAD_NO_CACHE
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    return !isTrustedFuistTacUrl(request?.url?.toString())
                                }
                            }
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onVerified(id: String) {
                                        val clean = id.trim()
                                        if (clean.isNotEmpty()) {
                                            mainHandler.post { onSuccess(clean) }
                                        } else {
                                            mainHandler.post { onError("滑块验证未返回有效凭证，请重试") }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onFailed(msg: String) {
                                        mainHandler.post { onError(msg.ifBlank { "滑块验证失败，请重试" }) }
                                    }
                                },
                                BRIDGE_NAME,
                            )
                            loadDataWithBaseURL(
                                "${SchoolConfig.CAS_BASE.trimEnd('/')}/",
                                TAC_HTML,
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                    },
                )
            }
        }
    }
}

private const val BRIDGE_NAME = "FuistTacBridge"

internal fun isTrustedFuistTacUrl(raw: String?): Boolean {
    val url = raw?.let { runCatching { java.net.URI(it) }.getOrNull() } ?: return false
    return url.scheme.equals("https", ignoreCase = true) && url.host.equals(SchoolConfig.CAS_HOST, ignoreCase = true) &&
        (url.port == -1 || url.port == 443) && url.rawUserInfo == null
}

private val TAC_HTML = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no" />
  <link rel="stylesheet" href="css/tac.css" />
  <style>
    html, body {
      margin: 0;
      padding: 0;
      background: transparent;
      display: flex;
      justify-content: center;
      align-items: center;
      min-height: 290px;
      overflow: hidden;
    }
    #captcha-box {
      transform: scale(0.95);
      transform-origin: center center;
    }
  </style>
  <script src="js/login/tac.min.js"></script>
</head>
<body>
  <div id="captcha-box"></div>
  <script>
    (function () {
      try {
        var config = {
          requestCaptchaDataUrl: "v1/imageCaptcha",
          validCaptchaUrl: "v1/validCaptcha",
          bindEl: "#captcha-box",
          validSuccess: function (res, c, tac) {
            try { tac.destroyWindow(); } catch (e) {}
            var id = (res && res.data && res.data.id) ? String(res.data.id) : "";
            window.FuistTacBridge.onVerified(id);
          }
        };
        var style = { logoUrl: "assets/images/yzm.png" };
        if (typeof TAC === "function") {
          new TAC(config, style).init();
        } else {
          window.FuistTacBridge.onFailed("滑块组件加载失败，请检查网络后重试");
        }
      } catch (err) {
        window.FuistTacBridge.onFailed("初始化滑块失败：" + (err && err.message ? err.message : err));
      }
    })();
  </script>
</body>
</html>
""".trimIndent()
