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
        initialTab: String? = null,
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
        val defaultTab = if (initialTab.equals("addons", ignoreCase = true)) "addons" else "iptv"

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
            "${currentSecrets.addonManifestUrls.size} add-on(s) saved — paste URLs (https://, stremio://, Stremio Web share, or JSON)"
        } else {
            "Paste https://.../manifest.json, stremio://..., web.stremio.com share links, or JSON (one per line)"
        }

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>NexTV — Phone Companion</title>
              <style>
                :root { color-scheme: dark; }
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 16px;
                  background: radial-gradient(circle at top, #172030 0%, #090D14 68%);
                  color: #F8FAFC;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  min-height: 100vh;
                }
                .wrap { max-width: 580px; margin: 0 auto 28px; }
                .card {
                  background: rgba(255,255,255,0.06);
                  border: 1px solid rgba(255,255,255,0.14);
                  border-radius: 16px;
                  padding: 16px;
                  margin-bottom: 14px;
                  backdrop-filter: blur(18px);
                }
                .header-top { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
                .brand { display: flex; align-items: center; gap: 8px; }
                .dot { width: 10px; height: 10px; border-radius: 50%; background: #22C55E; box-shadow: 0 0 10px #22C55E; }
                .pin-pill {
                  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                  font-size: 12px; font-weight: 700; letter-spacing: 0.08em;
                  background: rgba(255,255,255,0.12); border: 1px solid rgba(255,255,255,0.2);
                  padding: 5px 10px; border-radius: 999px; color: #FDE68A;
                }
                h1 { font-size: 20px; margin: 0; }
                h2 { font-size: 15px; margin: 0 0 10px; color: #F8FAFC; letter-spacing: 0.01em; }
                p { font-size: 13px; color: #94A3B8; margin: 8px 0 0; line-height: 1.45; }
                .tabs { display: flex; gap: 8px; margin-bottom: 14px; flex-wrap: wrap; }
                .tab-btn {
                  flex: 1; min-width: 110px; padding: 10px 12px;
                  border-radius: 999px; border: 1px solid rgba(255,255,255,0.16);
                  background: rgba(255,255,255,0.08); color: #CBD5E1;
                  font-size: 13px; font-weight: 600; cursor: pointer;
                }
                .tab-btn.active {
                  background: #FFFFFF; color: #0B111A; border-color: #FFFFFF;
                }
                .tab-panel { display: none; }
                .tab-panel.active { display: block; }
                label { display: block; font-size: 12px; color: #94A3B8; margin: 10px 0 5px; }
                input[type="text"], input[type="url"], input[type="password"], textarea {
                  width: 100%; padding: 11px 12px; border-radius: 10px;
                  border: 1px solid rgba(255,255,255,0.16);
                  background: rgba(8,12,18,0.72); color: #FFFFFF;
                  font-size: 15px; outline: none;
                }
                input:focus, textarea:focus { border-color: #FFFFFF; }
                textarea { min-height: 86px; resize: vertical; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; }
                .modes { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 6px; }
                .mode-opt {
                  display: flex; align-items: center; gap: 6px;
                  background: rgba(8,12,18,0.65); border: 1px solid rgba(255,255,255,0.16);
                  padding: 8px 12px; border-radius: 999px; font-size: 13px; color: #FFFFFF;
                }
                .note {
                  background: rgba(245,158,11,0.12); border: 1px solid rgba(245,158,11,0.4);
                  border-radius: 10px; padding: 10px; font-size: 12px; color: #FCD34D;
                  margin-top: 10px; line-height: 1.4;
                }
                .btn-row { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 12px; }
                .btn {
                  padding: 11px 14px; border-radius: 999px; font-size: 14px; font-weight: 600;
                  border: 1px solid rgba(255,255,255,0.2); background: rgba(255,255,255,0.12);
                  color: #FFFFFF; cursor: pointer; flex: 1; min-width: 120px; text-align: center;
                }
                .btn-primary {
                  background: #FFFFFF; color: #0B111A; border-color: #FFFFFF;
                }
                .btn-accent {
                  background: #F59E0B; color: #0B111A; border-color: #F59E0B;
                }
                .btn-sm {
                  padding: 6px 10px; font-size: 12px; font-weight: 600; min-width: auto; flex: none;
                }
                .btn-danger {
                  border-color: rgba(239,68,68,0.5); color: #FCA5A5; background: rgba(239,68,68,0.14);
                }
                .status-banner {
                  display: none; margin-top: 12px; padding: 10px 12px; border-radius: 10px;
                  font-size: 13px; line-height: 1.4;
                }
                .status-banner.ok {
                  display: block; background: rgba(34,197,94,0.14); border: 1px solid rgba(34,197,94,0.45); color: #86EFAC;
                }
                .status-banner.err {
                  display: block; background: rgba(239,68,68,0.14); border: 1px solid rgba(239,68,68,0.45); color: #FCA5A5;
                }
                .addon-item {
                  background: rgba(8,12,18,0.62); border: 1px solid rgba(255,255,255,0.14);
                  border-radius: 12px; padding: 12px; margin-top: 10px;
                }
                .addon-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 8px; }
                .addon-title { font-size: 14px; font-weight: 700; color: #FFFFFF; }
                .addon-meta { font-size: 12px; color: #94A3B8; margin-top: 3px; word-break: break-word; }
                .chips { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 8px; }
                .chip {
                  font-size: 11px; padding: 3px 8px; border-radius: 999px;
                  background: rgba(255,255,255,0.1); border: 1px solid rgba(255,255,255,0.16); color: #E2E8F0;
                }
                .chip.ok { background: rgba(34,197,94,0.16); border-color: rgba(34,197,94,0.45); color: #86EFAC; }
                .chip.warn { background: rgba(245,158,11,0.16); border-color: rgba(245,158,11,0.45); color: #FCD34D; }
                .addon-actions { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 10px; }
              </style>
            </head>
            <body>
              <div class="wrap" id="appRoot">
                <div class="card">
                  <div class="header-top">
                    <div class="brand">
                      <span class="dot"></span>
                      <h1>NexTV Quick Setup</h1>
                    </div>
                    <span class="pin-pill">PIN $safePin</span>
                  </div>
                  <p>Changes made here sync straight to your TV over local Wi-Fi/LAN. Stored secrets are never echoed back.</p>
                </div>

                <div class="tabs">
                  <button type="button" class="tab-btn" data-tab="addons" onclick="switchTab('addons')">Stremio Add-ons</button>
                  <button type="button" class="tab-btn" data-tab="iptv" onclick="switchTab('iptv')">IPTV</button>
                  <button type="button" class="tab-btn" data-tab="debrid" onclick="switchTab('debrid')">Debrid &amp; TMDB</button>
                </div>

                <form method="POST" action="/save" id="mainForm">
                  <input type="hidden" name="token" id="pinToken" value="$safePin" />

                  <div class="tab-panel" id="panel-addons">
                    <div class="card">
                      <h2>Add BYO Stremio Add-on</h2>
                      <p>Supports single or multiple URLs (<code>https://</code>, <code>stremio://</code>, configured paths with commas/pipes, Stremio Web share links, or JSON exports).</p>
                      <label for="addonManifestUrls">Add-on URL(s) or Export</label>
                      <textarea id="addonManifestUrls" name="addonManifestUrls" placeholder="$addonsHint"></textarea>
                      <div class="btn-row">
                        <button type="button" class="btn" onclick="testManifest()">Test Manifest</button>
                        <button type="button" class="btn btn-primary" onclick="addAddons()">Add &amp; Sync to TV</button>
                      </div>
                      <div id="addonActionStatus" class="status-banner"></div>
                      <div id="previewBox" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <div class="header-top">
                        <h2>Installed on TV</h2>
                        <button type="button" class="btn btn-sm" onclick="refreshAllAddons()">Refresh All</button>
                      </div>
                      <div id="addonsList">
                        <p>Loading installed add-ons...</p>
                      </div>
                      <div class="btn-row">
                        <button type="button" class="btn btn-accent" onclick="finishPairing()">Done — Close TV Pairing</button>
                      </div>
                    </div>
                  </div>

                  <div class="tab-panel" id="panel-iptv">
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
                    <button type="submit" class="btn btn-accent" style="width:100%">Save All Settings to TV</button>
                  </div>

                  <div class="tab-panel" id="panel-debrid">
                    <div class="card">
                      <h2>Real-Debrid &amp; Metadata</h2>
                      <label for="realDebridToken">Real-Debrid API Token</label>
                      <input id="realDebridToken" name="realDebridToken" type="password" placeholder="$rdHint" autocomplete="off" />
                      <div class="note">Reminder: Real-Debrid strictly enforces a <strong>one IP address at a time</strong> rule. Avoid concurrent streaming across different networks.</div>

                      <label for="tmdbApiKey">TMDB API Key</label>
                      <input id="tmdbApiKey" name="tmdbApiKey" type="password" placeholder="$tmdbHint" autocomplete="off" />
                    </div>
                    <button type="submit" class="btn btn-accent" style="width:100%">Save All Settings to TV</button>
                  </div>
                </form>
              </div>

              <script>
                var TOKEN = document.getElementById('pinToken').value;
                var INITIAL_TAB = '$defaultTab';

                function esc(v) {
                  return String(v || '')
                    .replace(/&/g, '&amp;')
                    .replace(/</g, '&lt;')
                    .replace(/>/g, '&gt;')
                    .replace(/"/g, '&quot;')
                    .replace(/'/g, '&#39;');
                }

                function switchTab(tab) {
                  var btns = document.querySelectorAll('.tab-btn');
                  for (var i = 0; i < btns.length; i++) {
                    btns[i].classList.toggle('active', btns[i].getAttribute('data-tab') === tab);
                  }
                  var panels = document.querySelectorAll('.tab-panel');
                  for (var j = 0; j < panels.length; j++) {
                    panels[j].classList.toggle('active', panels[j].id === 'panel-' + tab);
                  }
                }

                function showBanner(id, isOk, html) {
                  var el = document.getElementById(id);
                  el.className = 'status-banner ' + (isOk ? 'ok' : 'err');
                  el.innerHTML = html;
                }

                function hideBanner(id) {
                  var el = document.getElementById(id);
                  el.className = 'status-banner';
                  el.innerHTML = '';
                }

                function apiPost(path, params) {
                  var body = new URLSearchParams();
                  body.set('token', TOKEN);
                  for (var k in params) {
                    if (Object.prototype.hasOwnProperty.call(params, k)) {
                      body.set(k, params[k]);
                    }
                  }
                  return fetch(path, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
                    body: body.toString()
                  }).then(function(r) { return r.json(); });
                }

                function renderAddons(addons) {
                  var container = document.getElementById('addonsList');
                  if (!addons || addons.length === 0) {
                    container.innerHTML = '<p>No BYO Stremio add-ons installed yet.</p>';
                    return;
                  }
                  var html = '';
                  for (var i = 0; i < addons.length; i++) {
                    var a = addons[i];
                    var chips = '<span class="chip">v' + esc(a.version) + '</span>';
                    if (a.status === 'verified') {
                      chips += '<span class="chip ok">Verified</span>';
                    } else {
                      chips += '<span class="chip warn">Pending</span>';
                    }
                    if (!a.enabled) {
                      chips += '<span class="chip warn">Disabled</span>';
                    }
                    var res = a.resources || [];
                    for (var r = 0; r < res.length; r++) {
                      chips += '<span class="chip">' + esc(res[r]) + '</span>';
                    }
                    var desc = a.description ? '<div class="addon-meta">' + esc(a.description) + '</div>' : '';
                    html += '<div class="addon-item">' +
                      '<div class="addon-head">' +
                        '<div>' +
                          '<div class="addon-title">#' + (i + 1) + ' ' + esc(a.name) + '</div>' +
                          '<div class="addon-meta">' + esc(a.host) + '</div>' +
                          desc +
                        '</div>' +
                      '</div>' +
                      '<div class="chips">' + chips + '</div>' +
                      '<div class="addon-actions">' +
                        (i > 0 ? '<button type="button" class="btn btn-sm" onclick="reorderAddon(\'' + esc(a.id) + '\',\'up\')">&#8593; Up</button>' : '') +
                        (i < addons.length - 1 ? '<button type="button" class="btn btn-sm" onclick="reorderAddon(\'' + esc(a.id) + '\',\'down\')">&#8595; Down</button>' : '') +
                        '<button type="button" class="btn btn-sm" onclick="toggleAddon(\'' + esc(a.id) + '\',' + (!a.enabled) + ')">' + (a.enabled ? 'Disable' : 'Enable') + '</button>' +
                        '<button type="button" class="btn btn-sm" onclick="refreshAddon(\'' + esc(a.id) + '\')">Check</button>' +
                        '<button type="button" class="btn btn-sm btn-danger" onclick="removeAddon(\'' + esc(a.id) + '\')">Remove</button>' +
                      '</div>' +
                    '</div>';
                  }
                  container.innerHTML = html;
                }

                function loadAddons() {
                  return fetch('/api/addons?token=' + encodeURIComponent(TOKEN))
                    .then(function(r) { return r.json(); })
                    .then(function(data) {
                      if (data && data.addons) renderAddons(data.addons);
                    })
                    .catch(function() {});
                }

                function testManifest() {
                  var raw = document.getElementById('addonManifestUrls').value.trim();
                  var firstLine = raw.split(/\r?\n/)[0] || '';
                  hideBanner('addonActionStatus');
                  showBanner('previewBox', true, 'Checking manifest...');
                  apiPost('/api/addons/test', { url: firstLine }).then(function(res) {
                    if (res.ok) {
                      var resText = (res.resources || []).join(', ') || 'none';
                      showBanner('previewBox', true,
                        '<strong>' + esc(res.name) + '</strong> (v' + esc(res.version) + ') • ' + esc(res.host) +
                        '<br/>Resources: ' + esc(resText) + ' • Catalogs: ' + esc(res.catalogCount)
                      );
                    } else {
                      showBanner('previewBox', false, esc(res.error || 'Manifest check failed.'));
                    }
                  }).catch(function() {
                    showBanner('previewBox', false, 'Network error contacting TV.');
                  });
                }

                function addAddons() {
                  var urls = document.getElementById('addonManifestUrls').value.trim();
                  if (!urls) {
                    showBanner('addonActionStatus', false, 'Paste at least one add-on URL first.');
                    return;
                  }
                  hideBanner('previewBox');
                  showBanner('addonActionStatus', true, 'Validating & syncing to TV...');
                  apiPost('/api/addons/add', { urls: urls }).then(function(res) {
                    if (res.ok) {
                      document.getElementById('addonManifestUrls').value = '';
                      var msg = 'Synced ' + esc(res.addedCount) + ' add-on(s) to TV (' + esc(res.updatedCount) + ' verified';
                      if (res.failedCount > 0) msg += ', ' + esc(res.failedCount) + ' could not reach manifest yet';
                      msg += ').';
                      showBanner('addonActionStatus', true, msg);
                      if (res.addons) renderAddons(res.addons);
                    } else {
                      showBanner('addonActionStatus', false, esc(res.error || 'Could not parse add-on URL.'));
                    }
                  }).catch(function() {
                    showBanner('addonActionStatus', false, 'Network error syncing add-on to TV.');
                  });
                }

                function toggleAddon(id, enabled) {
                  apiPost('/api/addons/toggle', { id: id, enabled: String(enabled) }).then(function(res) {
                    if (res.addons) renderAddons(res.addons);
                  });
                }

                function reorderAddon(id, direction) {
                  apiPost('/api/addons/reorder', { id: id, direction: direction }).then(function(res) {
                    if (res.addons) renderAddons(res.addons);
                  });
                }

                function refreshAddon(id) {
                  showBanner('addonActionStatus', true, 'Checking add-on manifest...');
                  apiPost('/api/addons/refresh', { id: id }).then(function(res) {
                    if (res.ok) {
                      showBanner('addonActionStatus', true, 'Add-on manifest verified.');
                    } else {
                      showBanner('addonActionStatus', false, esc(res.error || 'Manifest check failed.'));
                    }
                    if (res.addons) renderAddons(res.addons);
                  });
                }

                function refreshAllAddons() {
                  showBanner('addonActionStatus', true, 'Refreshing all add-on manifests...');
                  apiPost('/api/addons/refresh', {}).then(function(res) {
                    var okMsg = esc(res.updatedCount) + ' verified, ' + esc(res.failedCount) + ' failed.';
                    showBanner('addonActionStatus', res.failedCount === 0, okMsg);
                    if (res.addons) renderAddons(res.addons);
                  });
                }

                function removeAddon(id) {
                  apiPost('/api/addons/remove', { id: id }).then(function(res) {
                    if (res.addons) renderAddons(res.addons);
                  });
                }

                function finishPairing() {
                  apiPost('/api/finish', {}).then(function() {
                    document.getElementById('appRoot').innerHTML =
                      '<div class="card" style="margin-top:32px;border-color:#22C55E">' +
                        '<h1 style="color:#22C55E">Pairing Complete</h1>' +
                        '<p>Your NexTV add-ons and settings are synced on the TV and this pairing session is now closed. You may close this browser tab.</p>' +
                      '</div>';
                  });
                }

                switchTab(INITIAL_TAB);
                loadAddons();
              </script>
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
