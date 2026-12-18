package com.nextv.core.pairing

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultSecrets

/**
 * Generates dark mobile-friendly HTML5 pages for the temporary local-network pairing flow.
 * Never echoes stored passwords, tokens, API keys, or credentialed URLs back in HTML.
 */
object PairingHtmlPage {
    fun renderForm(
        pin: String,
        currentSecrets: VaultSecrets,
    ): String {
        val safePin = escapeHtml(pin)
        val safeServer = if (currentSecrets.serverUrl.isNotBlank()) {
            escapeHtml(SecretMasker.maskUrlForDisplay(currentSecrets.serverUrl))
        } else {
            ""
        }
        val safeUsername = escapeHtml(currentSecrets.username)
        val xtreamChecked = if (currentSecrets.activeIptvMode == IptvMode.XTREAM) "checked" else ""
        val m3uChecked = if (currentSecrets.activeIptvMode == IptvMode.M3U) "checked" else ""
        val keepModeChecked = if (currentSecrets.activeIptvMode == IptvMode.NONE) "checked" else ""

        val passwordHint = if (currentSecrets.password.isNotBlank()) {
            "Saved (leave blank to keep)"
        } else {
            "Xtream password"
        }
        val m3uHint = if (currentSecrets.m3uUrl.isNotBlank()) {
            "Saved (leave blank to keep)"
        } else {
            "https://provider.example/playlist.m3u"
        }
        val xmltvHint = if (currentSecrets.xmltvUrl.isNotBlank()) {
            "Saved (leave blank to keep)"
        } else {
            "https://provider.example/epg.xml"
        }
        val rdHint = if (currentSecrets.hasRealDebridToken) {
            "Saved (${SecretMasker.maskSecret(currentSecrets.realDebridToken)}) — leave blank to keep"
        } else {
            "Paste Real-Debrid private API token"
        }
        val tmdbHint = if (currentSecrets.hasTmdbApiKey) {
            "Saved (${SecretMasker.maskSecret(currentSecrets.tmdbApiKey)}) — leave blank to keep"
        } else {
            "Paste TMDB v3 API key or v4 token"
        }
        val addonsHint = if (currentSecrets.addonManifestUrls.isNotEmpty()) {
            "${currentSecrets.addonManifestUrls.size} add-on(s) saved — paste additional URLs (one per line)"
        } else {
            "https:// or stremio:// add-on manifest URLs (one per line)"
        }

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>NexTV — Pair Device</title>
              <style>
                :root { color-scheme: dark; }
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 16px;
                  background: #0F141D; color: #FFFFFF;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .wrap { max-width: 540px; margin: 0 auto; }
                .card {
                  background: #1A2230; border: 1px solid #2B3548;
                  border-radius: 12px; padding: 16px; margin-bottom: 14px;
                }
                h1 { font-size: 20px; margin: 0 0 6px; }
                h2 { font-size: 15px; margin: 0 0 12px; color: #F59E0B; }
                p { font-size: 13px; color: #94A3B8; margin: 0 0 12px; line-height: 1.45; }
                label { display: block; font-size: 12px; color: #94A3B8; margin: 10px 0 5px; }
                input[type="text"], input[type="url"], input[type="password"], textarea {
                  width: 100%; padding: 11px 12px; border-radius: 8px;
                  border: 1px solid #2B3548; background: #0F141D; color: #FFFFFF;
                  font-size: 16px;
                }
                textarea { min-height: 76px; resize: vertical; }
                .modes { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 6px; }
                .mode-opt {
                  display: flex; align-items: center; gap: 6px;
                  background: #0F141D; border: 1px solid #2B3548;
                  padding: 8px 12px; border-radius: 8px; font-size: 13px; color: #FFFFFF;
                }
                .note {
                  background: rgba(245,158,11,0.12); border: 1px solid rgba(245,158,11,0.45);
                  border-radius: 8px; padding: 10px; font-size: 12px; color: #FCD34D;
                  margin-top: 10px; line-height: 1.4;
                }
                button {
                  width: 100%; padding: 14px; border: 0; border-radius: 10px;
                  background: #F59E0B; color: #0F141D;
                  font-size: 16px; font-weight: 700; cursor: pointer;
                }
              </style>
            </head>
            <body>
              <div class="wrap">
                <div class="card">
                  <h1>NexTV Quick Setup</h1>
                  <p>Send your sources directly to your TV over your local Wi-Fi/LAN. Leave any saved secret field blank to keep its existing value.</p>
                </div>
                <form method="POST" action="/save">
                  <input type="hidden" name="token" value="$safePin" />

                  <div class="card">
                    <h2>Live IPTV Source</h2>
                    <label>IPTV Mode</label>
                    <div class="modes">
                      <label class="mode-opt"><input type="radio" name="iptvMode" value="XTREAM" $xtreamChecked /> Xtream</label>
                      <label class="mode-opt"><input type="radio" name="iptvMode" value="M3U" $m3uChecked /> M3U</label>
                      <label class="mode-opt"><input type="radio" name="iptvMode" value="KEEP" $keepModeChecked /> Auto / Keep</label>
                    </div>

                    <label for="serverUrl">Xtream Server URL</label>
                    <input id="serverUrl" name="serverUrl" type="url" value="$safeServer" placeholder="http://portal.example:8080" />

                    <label for="username">Xtream Username</label>
                    <input id="username" name="username" type="text" value="$safeUsername" placeholder="Username" autocomplete="off" />

                    <label for="password">Xtream Password</label>
                    <input id="password" name="password" type="password" placeholder="$passwordHint" autocomplete="off" />

                    <label for="m3uUrl">M3U Playlist URL</label>
                    <input id="m3uUrl" name="m3uUrl" type="url" placeholder="$m3uHint" />

                    <label for="xmltvUrl">XMLTV EPG URL (Optional)</label>
                    <input id="xmltvUrl" name="xmltvUrl" type="url" placeholder="$xmltvHint" />
                  </div>

                  <div class="card">
                    <h2>Real-Debrid &amp; Metadata</h2>
                    <label for="realDebridToken">Real-Debrid API Token</label>
                    <input id="realDebridToken" name="realDebridToken" type="password" placeholder="$rdHint" autocomplete="off" />
                    <div class="note">Reminder: Real-Debrid strictly enforces a <strong>one IP address at a time</strong> rule. Avoid concurrent streaming across different networks.</div>

                    <label for="tmdbApiKey">TMDB API Key</label>
                    <input id="tmdbApiKey" name="tmdbApiKey" type="password" placeholder="$tmdbHint" autocomplete="off" />
                  </div>

                  <div class="card">
                    <h2>BYO Stremio Add-ons</h2>
                    <label for="addonManifestUrls">Add-on Manifest URLs</label>
                    <textarea id="addonManifestUrls" name="addonManifestUrls" placeholder="$addonsHint"></textarea>
                  </div>

                  <button type="submit">Save to TV</button>
                </form>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun renderSavedConfirmation(): String =
        """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>NexTV — Saved</title>
              <style>
                body {
                  margin: 0; padding: 24px; background: #0F141D; color: #FFFFFF;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .card {
                  max-width: 460px; margin: 40px auto; padding: 24px;
                  background: #1A2230; border: 1px solid #22C55E; border-radius: 14px;
                }
                h1 { font-size: 20px; margin: 0 0 8px; color: #22C55E; }
                p { font-size: 14px; color: #94A3B8; margin: 0; line-height: 1.5; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Settings Sent to NexTV</h1>
                <p>Your encrypted vault has been updated on the TV and this pairing session is now closed. You may close this browser tab.</p>
              </div>
            </body>
            </html>
        """.trimIndent()

    fun renderUnauthorized(): String =
        """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>NexTV — Unauthorized</title>
              <style>
                body {
                  margin: 0; padding: 24px; background: #0F141D; color: #FFFFFF;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .card {
                  max-width: 460px; margin: 40px auto; padding: 24px;
                  background: #1A2230; border: 1px solid #E53935; border-radius: 14px;
                }
                h1 { font-size: 20px; margin: 0 0 8px; color: #E53935; }
                p { font-size: 14px; color: #94A3B8; margin: 0; line-height: 1.5; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Invalid or Expired Pairing PIN</h1>
                <p>Re-scan the QR code shown on your TV or verify the one-time token in the URL.</p>
              </div>
            </body>
            </html>
        """.trimIndent()

    private fun escapeHtml(value: String): String =
        buildString(value.length) {
            value.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
}
