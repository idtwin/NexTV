package com.nextv.core.pairing

import com.nextv.core.crypto.VaultSecrets

/**
 * Generates dark HTML5 pages for the temporary local-network Computer & Phone pairing flow.
 * Never echoes stored passwords, tokens, API keys, or credentialed URLs back in HTML.
 */
object PairingHtmlPage {
    fun renderPinLogin(errorMessage: String? = null): String {
        val safeErr = errorMessage?.trim()?.takeIf { it.isNotEmpty() }?.let { escapeHtml(it) }.orEmpty()
        val errClass = if (safeErr.isNotEmpty()) "err show" else "err"
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>NexTV — Enter TV PIN</title>
              <style>
                :root { color-scheme: dark; }
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 24px; min-height: 100vh;
                  display: flex; align-items: center; justify-content: center;
                  background: radial-gradient(circle at top, #172338 0%, #090D14 68%);
                  color: #F8FAFC;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .card {
                  width: 100%; max-width: 440px; padding: 30px;
                  background: rgba(15, 22, 34, 0.9);
                  border: 1px solid rgba(255, 255, 255, 0.16);
                  border-radius: 20px;
                  box-shadow: 0 24px 60px rgba(0, 0, 0, 0.55);
                  backdrop-filter: blur(20px);
                }
                .brand { display: flex; align-items: center; gap: 10px; margin-bottom: 18px; }
                .dot { width: 11px; height: 11px; border-radius: 50%; background: #F59E0B; box-shadow: 0 0 12px #F59E0B; }
                .badge { font-size: 11px; font-weight: 700; letter-spacing: 0.12em; text-transform: uppercase; color: #FDE68A; }
                h1 { font-size: 22px; margin: 0 0 8px; }
                p { font-size: 14px; color: #94A3B8; margin: 0 0 20px; line-height: 1.5; }
                label { display: block; font-size: 12px; color: #CBD5E1; margin-bottom: 8px; font-weight: 600; }
                input[type="text"] {
                  width: 100%; padding: 15px 16px; border-radius: 12px;
                  border: 1px solid rgba(255, 255, 255, 0.22);
                  background: rgba(7, 11, 17, 0.9); color: #FDE68A;
                  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                  font-size: 28px; font-weight: 700; letter-spacing: 0.28em;
                  text-align: center; text-transform: uppercase; outline: none;
                }
                input[type="text"]:focus { border-color: #F59E0B; box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.22); }
                button {
                  width: 100%; margin-top: 16px; padding: 13px 16px; border-radius: 999px;
                  border: none; background: #F59E0B; color: #090D14;
                  font-size: 15px; font-weight: 700; cursor: pointer;
                }
                button:hover { background: #FBBF24; }
                button:disabled { opacity: 0.6; cursor: not-allowed; }
                .err {
                  display: none; margin-top: 14px; padding: 10px 12px; border-radius: 10px;
                  background: rgba(239, 68, 68, 0.14); border: 1px solid rgba(239, 68, 68, 0.45);
                  color: #FCA5A5; font-size: 13px; text-align: center;
                }
                .err.show { display: block; }
                .hint { margin-top: 18px; font-size: 12px; color: #64748B; text-align: center; line-height: 1.45; }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="brand">
                  <span class="dot"></span>
                  <span class="badge">NexTV LAN Companion</span>
                </div>
                <h1>Enter the 6-character PIN shown on your TV</h1>
                <p>Pair your laptop or phone over local Wi-Fi to manage accounts, Stremio add-ons, Live TV profiles, and EPG channel edits.</p>
                <form id="loginForm" onsubmit="return submitPin(event)">
                  <label for="pinInput">TV Pairing PIN</label>
                  <input id="pinInput" name="pin" type="text" maxlength="6" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="••••••" autofocus required />
                  <button type="submit" id="unlockBtn">Unlock Companion Dashboard</button>
                </form>
                <div id="errBox" class="$errClass">$safeErr</div>
                <div class="hint">Stored credentials are encrypted on your TV and never sent back to this browser.</div>
              </div>
              <script>
                var pinInput = document.getElementById('pinInput');
                pinInput.addEventListener('input', function() {
                  pinInput.value = pinInput.value.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 6);
                });
                function submitPin(ev) {
                  ev.preventDefault();
                  var pin = pinInput.value.trim().toUpperCase();
                  var errBox = document.getElementById('errBox');
                  var btn = document.getElementById('unlockBtn');
                  errBox.className = 'err';
                  errBox.textContent = '';
                  if (pin.length < 4) {
                    errBox.textContent = 'Enter the 6-character PIN shown on your TV.';
                    errBox.className = 'err show';
                    return false;
                  }
                  btn.disabled = true;
                  btn.textContent = 'Verifying...';
                  fetch('/api/auth/login', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ pin: pin })
                  }).then(function(r) {
                    return r.json().then(function(data) { return { ok: r.ok, data: data }; });
                  }).then(function(res) {
                    if (res.ok && res.data && res.data.ok) {
                      window.location.replace('/');
                    } else {
                      errBox.textContent = (res.data && res.data.error) || 'Invalid or expired PIN.';
                      errBox.className = 'err show';
                      btn.disabled = false;
                      btn.textContent = 'Unlock Companion Dashboard';
                      pinInput.select();
                    }
                  }).catch(function() {
                    errBox.textContent = 'Unable to reach your TV. Check Wi-Fi connection.';
                    errBox.className = 'err show';
                    btn.disabled = false;
                    btn.textContent = 'Unlock Companion Dashboard';
                  });
                  return false;
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    fun renderForm(
        pin: String,
        currentSecrets: VaultSecrets,
        initialTab: String? = null,
    ): String = PairingDashboardHtml.render(
        pinLabel = escapeHtml(pin),
        currentSecrets = currentSecrets,
        initialTab = initialTab,
    )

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
                  margin: 0; padding: 24px; background: #090D14; color: #FFFFFF;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .card {
                  max-width: 460px; margin: 48px auto; padding: 26px;
                  background: #111827; border: 1px solid #22C55E; border-radius: 16px;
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
                  margin: 0; padding: 24px; background: #090D14; color: #FFFFFF;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .card {
                  max-width: 460px; margin: 48px auto; padding: 26px;
                  background: #111827; border: 1px solid #E53935; border-radius: 16px;
                }
                h1 { font-size: 20px; margin: 0 0 8px; color: #F87171; }
                p { font-size: 14px; color: #94A3B8; margin: 0 0 16px; line-height: 1.5; }
                a { color: #FBBF24; text-decoration: none; font-weight: 600; font-size: 14px; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Invalid or Expired Pairing PIN</h1>
                <p>Re-scan the QR code shown on your TV or enter the current 6-character PIN manually.</p>
                <a href="/">&larr; Go to PIN Login</a>
              </div>
            </body>
            </html>
        """.trimIndent()

    internal fun escapeHtml(value: String): String =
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
