package com.singstudio.app.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Controller handle to issue play/pause/seek commands to the official YouTube IFrame Player.
 */
class YouTubePlayerHandle {
    internal var webView: WebView? = null

    fun play() {
        webView?.evaluateJavascript("if (window.player && player.playVideo) player.playVideo();", null)
    }

    fun pause() {
        webView?.evaluateJavascript("if (window.player && player.pauseVideo) player.pauseVideo();", null)
    }

    fun seekToSeconds(seconds: Double) {
        webView?.evaluateJavascript("if (window.player && player.seekTo) player.seekTo($seconds, true);", null)
    }

    fun setVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        webView?.evaluateJavascript("if (window.player && player.setVolume) player.setVolume($clamped);", null)
    }

    fun setPlaybackRate(rate: Float) {
        webView?.evaluateJavascript("if (window.player && player.setPlaybackRate) player.setPlaybackRate($rate);", null)
    }
}

/**
 * Officially permitted YouTube IFrame Player API integration inside an Android WebView.
 *
 * COMPLIANCE:
 * - Loads ONLY the official YouTube IFrame Player API (`https://www.youtube.com/iframe_api`).
 * - Does NOT download videos, extract audio streams, or bypass YouTube restrictions.
 * - Exposes title, current time, duration, play state, and playback errors via a read-only bridge.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeIFramePlayer(
    videoId: String,
    handle: YouTubePlayerHandle,
    modifier: Modifier = Modifier,
    onStateChanged: (isPlaying: Boolean) -> Unit = {},
    onTimeUpdate: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onTitleLoaded: (String) -> Unit = {},
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
        }
    }

    DisposableEffect(webView) {
        handle.webView = webView
        webView.addJavascriptInterface(
            object {
                @JavascriptInterface
                fun onPlayerState(state: Int) {
                    // YouTube IFrame API: 1 = PLAYING
                    onStateChanged(state == 1)
                }

                @JavascriptInterface
                fun onProgress(currentSec: Double, durationSec: Double) {
                    onTimeUpdate(
                        (currentSec * 1000.0).toLong().coerceAtLeast(0L),
                        (durationSec * 1000.0).toLong().coerceAtLeast(0L)
                    )
                }

                @JavascriptInterface
                fun onVideoTitle(title: String) {
                    if (title.isNotBlank()) onTitleLoaded(title)
                }

                @JavascriptInterface
                fun onPlayerError(code: Int) {
                    val message = when (code) {
                        101, 150 -> "The video owner disabled embedded playback on YouTube."
                        100 -> "This YouTube video was not found or is private."
                        2 -> "Invalid YouTube video ID."
                        else -> "YouTube playback error (code $code)."
                    }
                    onError(message)
                }
            },
            "SingStudioBridge"
        )
        onDispose {
            handle.webView = null
            webView.removeJavascriptInterface("SingStudioBridge")
            webView.destroy()
        }
    }

    LaunchedEffect(videoId) {
        val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
              <style>
                html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
                #player { width: 100%; height: 100%; }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script src="https://www.youtube.com/iframe_api"></script>
              <script>
                var player;
                var progressTimer;
                function onYouTubeIframeAPIReady() {
                  player = new YT.Player('player', {
                    videoId: '$safeId',
                    playerVars: {
                      playsinline: 1,
                      rel: 0,
                      modestbranding: 1,
                      enablejsapi: 1,
                      fs: 1
                    },
                    events: {
                      'onReady': function() {
                        try {
                          var data = player.getVideoData();
                          if (data && data.title) {
                            SingStudioBridge.onVideoTitle(data.title);
                          }
                        } catch (e) {}
                        if (progressTimer) clearInterval(progressTimer);
                        progressTimer = setInterval(function() {
                          try {
                            if (player && player.getCurrentTime && player.getDuration) {
                              SingStudioBridge.onProgress(player.getCurrentTime(), player.getDuration());
                            }
                          } catch (e) {}
                        }, 300);
                      },
                      'onStateChange': function(e) {
                        SingStudioBridge.onPlayerState(e.data);
                      },
                      'onError': function(e) {
                        SingStudioBridge.onPlayerError(e.data);
                      }
                    }
                  });
                }
              </script>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL(
            "https://www.youtube.com",
            html,
            "text/html",
            "UTF-8",
            null
        )
    }

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize()
        )
    }
}
