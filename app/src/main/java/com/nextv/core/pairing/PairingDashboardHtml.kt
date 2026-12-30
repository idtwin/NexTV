package com.nextv.core.pairing

import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultSecrets

/**
 * Responsive dark 5-tab Web Companion Dashboard rendered for authenticated laptop and phone browsers.
 * Never embeds stored passwords, API keys, tokens, or raw credentialed URLs.
 */
internal object PairingDashboardHtml {
    fun render(
        pinLabel: String,
        currentSecrets: VaultSecrets,
        initialTab: String?,
        sessionToken: String = "",
    ): String {
        val defaultTab = when (initialTab?.trim()?.lowercase()) {
            "addons" -> "addons"
            "iptv", "profiles" -> "iptv"
            "editor", "epg" -> "editor"
            "playback" -> "playback"
            "backup", "restore" -> "backup"
            "accounts", "debrid" -> "accounts"
            else -> "accounts"
        }
        val rdPlaceholder = if (currentSecrets.hasRealDebridToken) {
            "Saved (${SecretMasker.maskSecret(currentSecrets.realDebridToken)}) — paste to replace"
        } else {
            "Paste Real-Debrid private API token"
        }
        val tmdbPlaceholder = if (currentSecrets.hasTmdbApiKey) {
            "Saved (${SecretMasker.maskSecret(currentSecrets.tmdbApiKey)}) — paste to replace"
        } else {
            "Paste TMDB v3 API key or v4 token"
        }
        val addonsPlaceholder = "Paste https://.../manifest.json, stremio://..., web.stremio.com share links, or JSON (one per line)"
        val safeUser = PairingHtmlPage.escapeHtml(currentSecrets.username)

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Vigil Quick Setup — Companion Dashboard</title>
              <link rel="icon" type="image/png" href="/brand/vigil-emblem.png" />
              <style>
                :root { color-scheme: dark; }
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 18px; min-height: 100vh;
                  background: #08090C;
                  color: #F2F4F7;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                }
                .wrap { max-width: 1120px; margin: 0 auto 36px; }
                .topbar {
                  display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 12px;
                  padding: 16px 20px; margin-bottom: 16px;
                  background: rgba(18, 20, 24, 0.90);
                  border: 1px solid rgba(255, 255, 255, 0.12);
                  border-radius: 16px;
                  backdrop-filter: blur(16px);
                }
                .brand { display: flex; align-items: center; gap: 10px; }
                .brand-icon { width: 26px; height: 26px; object-fit: contain; display: block; }
                .dot { width: 10px; height: 10px; border-radius: 50%; background: #22C55E; box-shadow: 0 0 10px #22C55E; }
                .topbar h1 { font-size: 20px; margin: 0; }
                .topbar .sub { font-size: 12px; color: #B4B9C3; margin-top: 2px; }
                .topbar-right { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
                .pin-pill {
                  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                  font-size: 12px; font-weight: 700; letter-spacing: 0.1em;
                  background: rgba(245, 158, 11, 0.14); border: 1px solid rgba(245, 158, 11, 0.45);
                  padding: 6px 12px; border-radius: 999px; color: #FDE68A;
                }
                .tabs {
                  display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 16px;
                  padding: 6px; border-radius: 14px;
                  background: rgba(16, 18, 22, 0.85); border: 1px solid rgba(255, 255, 255, 0.10);
                }
                .tab-btn {
                  flex: 1 1 140px; padding: 10px 14px; border-radius: 10px;
                  border: 1px solid transparent; background: transparent; color: #B4B9C3;
                  font-size: 13px; font-weight: 600; cursor: pointer; transition: all 0.15s ease;
                }
                .tab-btn:hover { color: #F2F4F7; background: rgba(255, 255, 255, 0.06); }
                .tab-btn.active { background: #FFFFFF; color: #08090C; }
                .tab-panel { display: none; }
                .tab-panel.active { display: block; }
                .grid-2 { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
                .editor-grid { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 16px; }
                @media (max-width: 860px) {
                  .grid-2, .editor-grid { grid-template-columns: 1fr; }
                }
                .card {
                  background: rgba(18, 20, 24, 0.90);
                  border: 1px solid rgba(255, 255, 255, 0.12);
                  border-radius: 16px; padding: 18px;
                  margin-bottom: 14px;
                }
                .card-head { display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 10px; }
                h2 { font-size: 16px; margin: 0 0 6px; color: #F8FAFC; }
                h3 { font-size: 14px; margin: 0 0 6px; color: #E2E8F0; }
                p { font-size: 13px; color: #94A3B8; margin: 0 0 10px; line-height: 1.45; }
                label { display: block; font-size: 12px; color: #CBD5E1; margin: 10px 0 5px; font-weight: 600; }
                input[type="text"], input[type="url"], input[type="password"], input[type="number"], input[type="email"], input[type="search"], input[type="file"], select, textarea {
                  width: 100%; padding: 10px 12px; border-radius: 10px;
                  border: 1px solid rgba(255, 255, 255, 0.14);
                  background: #08090C; color: #F2F4F7;
                  font-size: 14px; outline: none;
                }
                .check-row {
                  display: flex; align-items: center; gap: 10px;
                  margin-top: 12px; font-size: 13px; color: #E2E8F0; cursor: pointer;
                }
                .check-row input[type="checkbox"] {
                  width: 16px; height: 16px; accent-color: #E5A93C; cursor: pointer;
                }
                input:focus, select:focus, textarea:focus { border-color: #F59E0B; box-shadow: 0 0 0 2px rgba(245, 158, 11, 0.18); }
                textarea { min-height: 82px; resize: vertical; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }
                .row { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
                .row > * { flex: 1 1 160px; }
                .btn-row { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 12px; align-items: center; }
                .btn {
                  padding: 9px 15px; border-radius: 999px; font-size: 13px; font-weight: 600;
                  border: 1px solid rgba(255, 255, 255, 0.2); background: rgba(255, 255, 255, 0.1);
                  color: #F8FAFC; cursor: pointer; white-space: nowrap;
                }
                .btn:hover { background: rgba(255, 255, 255, 0.18); }
                .btn:disabled { opacity: 0.55; cursor: not-allowed; }
                .btn-primary { background: #FFFFFF; color: #08090C; border-color: #FFFFFF; }
                .btn-primary:hover { background: #E4E7EC; }
                .btn-accent { background: #F59E0B; color: #08090C; border-color: #F59E0B; }
                .btn-accent:hover { background: #FBBF24; }
                .btn-danger { border-color: rgba(239, 68, 68, 0.5); color: #FCA5A5; background: rgba(239, 68, 68, 0.12); }
                .btn-sm { padding: 5px 10px; font-size: 12px; }
                .btn-chip.selected { background: rgba(245, 158, 11, 0.22); border-color: #F59E0B; color: #FDE68A; }
                .note {
                  background: rgba(245, 158, 11, 0.12); border: 1px solid rgba(245, 158, 11, 0.4);
                  border-radius: 10px; padding: 10px 12px; font-size: 12px; color: #FCD34D;
                  margin-top: 10px; line-height: 1.4;
                }
                .status-banner {
                  display: none; margin-top: 10px; padding: 9px 12px; border-radius: 10px;
                  font-size: 13px; line-height: 1.4;
                }
                .status-banner.ok { display: block; background: rgba(34, 197, 94, 0.14); border: 1px solid rgba(34, 197, 94, 0.45); color: #86EFAC; }
                .status-banner.err { display: block; background: rgba(239, 68, 68, 0.14); border: 1px solid rgba(239, 68, 68, 0.45); color: #FCA5A5; }
                .item-card {
                  background: #0E1014; border: 1px solid rgba(255, 255, 255, 0.10);
                  border-radius: 12px; padding: 13px; margin-top: 10px;
                }
                .item-card.active-border { border-color: rgba(34, 197, 94, 0.6); }
                .item-title { font-size: 14px; font-weight: 700; color: #F8FAFC; }
                .item-meta { font-size: 12px; color: #94A3B8; margin-top: 3px; word-break: break-word; }
                .chips { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 8px; }
                .chip {
                  font-size: 11px; padding: 3px 8px; border-radius: 999px;
                  background: rgba(255, 255, 255, 0.08); border: 1px solid rgba(255, 255, 255, 0.14); color: #E2E8F0;
                }
                .chip.ok { background: rgba(34, 197, 94, 0.16); border-color: rgba(34, 197, 94, 0.45); color: #86EFAC; }
                .chip.warn { background: rgba(245, 158, 11, 0.16); border-color: rgba(245, 158, 11, 0.45); color: #FCD34D; }
                .chip.muted { opacity: 0.65; }
                .cat-list { max-height: 460px; overflow-y: auto; display: flex; flex-direction: column; gap: 6px; }
                .cat-item {
                  display: flex; align-items: center; justify-content: space-between; gap: 8px;
                  padding: 8px 10px; border-radius: 10px;
                  background: #0E1014; border: 1px solid rgba(255, 255, 255, 0.10);
                  cursor: pointer;
                }
                .cat-item.selected { border-color: #FFFFFF; background: rgba(255, 255, 255, 0.10); }
                .cat-item.hidden-item { opacity: 0.55; }
                .cat-name { font-size: 13px; color: #F2F4F7; flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
                .table-wrap { overflow-x: auto; max-height: 520px; overflow-y: auto; }
                table { width: 100%; border-collapse: collapse; font-size: 13px; }
                th, td { text-align: left; padding: 8px; border-bottom: 1px solid rgba(255, 255, 255, 0.08); vertical-align: middle; }
                th { font-size: 11px; text-transform: uppercase; letter-spacing: 0.06em; color: #B4B9C3; position: sticky; top: 0; background: #101216; }
                td input[type="text"], td input[type="number"] { padding: 6px 8px; font-size: 12px; }
                .hidden-row { opacity: 0.5; }
              </style>
            </head>
            <body>
              <div class="wrap" id="appRoot">
                <div class="topbar">
                  <div>
                    <div class="brand">
                      <img src="/brand/vigil-emblem.png" alt="Vigil" class="brand-icon" />
                      <span class="dot"></span>
                      <h1>Vigil Companion Dashboard</h1>
                    </div>
                    <div class="sub">Local Wi-Fi session &bull; Stored passwords, keys, and stream URLs are never echoed back.</div>
                  </div>
                  <div class="topbar-right">
                    <span class="pin-pill">PIN $pinLabel</span>
                    <button type="button" class="btn btn-accent btn-sm" onclick="finishPairing()">Done — Close TV Pairing</button>
                  </div>
                </div>

                <div class="tabs">
                  <button type="button" class="tab-btn" data-tab="accounts" onclick="switchTab('accounts')">1. Accounts &amp; Keys</button>
                  <button type="button" class="tab-btn" data-tab="addons" onclick="switchTab('addons')">2. Stremio &amp; Add-ons</button>
                  <button type="button" class="tab-btn" data-tab="iptv" onclick="switchTab('iptv')">3. Live TV Profiles</button>
                  <button type="button" class="tab-btn" data-tab="editor" onclick="switchTab('editor')">4. EPG &amp; Channel Editor</button>
                  <button type="button" class="tab-btn" data-tab="playback" onclick="switchTab('playback')">5. Playback Settings</button>
                  <button type="button" class="tab-btn" data-tab="backup" onclick="switchTab('backup')">6. Backup &amp; Restore</button>
                </div>

                <!-- TAB 1: ACCOUNTS & KEYS -->
                <div class="tab-panel" id="panel-accounts">
                  <div class="grid-2">
                    <div class="card">
                      <h2>Real-Debrid Account</h2>
                      <p>Status: <strong id="rdStatusText">Checking...</strong></p>
                      <label for="realDebridToken">Private API Token</label>
                      <input id="realDebridToken" type="password" placeholder="$rdPlaceholder" autocomplete="off" />
                      <div class="note">One IP address at a time: avoid streaming Real-Debrid simultaneously across different networks or VPNs.</div>
                      <div class="btn-row">
                        <button type="button" class="btn btn-primary" onclick="saveRealDebrid(false)">Save Token</button>
                        <button type="button" class="btn btn-accent" onclick="saveRealDebrid(true)">Save &amp; Test</button>
                        <button type="button" class="btn btn-danger btn-sm" onclick="clearRealDebrid()">Clear</button>
                      </div>
                      <div id="rdBanner" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <h2>TMDB Metadata Key</h2>
                      <p>Status: <strong id="tmdbStatusText">Checking...</strong></p>
                      <label for="tmdbApiKey">API Key (v3) or Read Access Token (v4)</label>
                      <input id="tmdbApiKey" type="password" placeholder="$tmdbPlaceholder" autocomplete="off" />
                      <p>Used for movie and series artwork, genres, ratings, and discovery shelves.</p>
                      <div class="btn-row">
                        <button type="button" class="btn btn-primary" onclick="saveTmdb(false)">Save Key</button>
                        <button type="button" class="btn btn-accent" onclick="saveTmdb(true)">Save &amp; Verify</button>
                        <button type="button" class="btn btn-danger btn-sm" onclick="clearTmdb()">Clear</button>
                      </div>
                      <div id="tmdbBanner" class="status-banner"></div>
                    </div>
                  </div>
                </div>

                <!-- TAB 2: STREMIO & ADD-ONS -->
                <div class="tab-panel" id="panel-addons">
                  <div class="grid-2">
                    <div class="card">
                      <h2>Add BYO Stremio Add-on</h2>
                      <p>Supports single or multiple URLs (<code>https://</code>, <code>stremio://</code>, configured paths, Stremio Web share links, or JSON exports).</p>
                      <label for="addonManifestUrls">Add-on URL(s) or JSON Export</label>
                      <textarea id="addonManifestUrls" placeholder="$addonsPlaceholder"></textarea>
                      <div class="btn-row">
                        <button type="button" class="btn" onclick="testManifest()">Test Manifest</button>
                        <button type="button" class="btn btn-primary" onclick="addAddons()">Add &amp; Sync to TV</button>
                      </div>
                      <div id="addonActionStatus" class="status-banner"></div>
                      <div id="previewBox" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <h2>One-Click Stremio Account Import</h2>
                      <p>Credentials are used strictly in memory for a single request and are <strong>never</strong> persisted or logged.</p>
                      <label for="stremioEmail">Stremio Email</label>
                      <input id="stremioEmail" type="email" placeholder="you@example.com" autocomplete="off" />
                      <label for="stremioPassword">Stremio Password</label>
                      <input id="stremioPassword" type="password" placeholder="Password (cleared after import)" autocomplete="off" />
                      <label for="stremioAuthKey">Or paste Stremio AuthKey directly</label>
                      <input id="stremioAuthKey" type="password" placeholder="Optional authKey" autocomplete="off" />
                      <div class="btn-row">
                        <button type="button" class="btn btn-accent" onclick="importStremioAccount()">Import Add-ons from Account</button>
                      </div>
                      <div id="stremioImportBanner" class="status-banner"></div>
                    </div>
                  </div>

                  <div class="card">
                    <div class="card-head">
                      <h2>Installed on TV</h2>
                      <button type="button" class="btn btn-sm" onclick="refreshAllAddons()">Refresh All Manifests</button>
                    </div>
                    <div id="addonsList"><p>Loading installed add-ons...</p></div>
                  </div>
                </div>

                <!-- TAB 3: LIVE TV PROFILES -->
                <div class="tab-panel" id="panel-iptv">
                  <div class="grid-2">
                    <div class="card">
                      <h2 id="profileFormTitle">Add Live TV Profile</h2>
                      <input type="hidden" id="profId" value="" />
                      <label for="profName">Profile Name</label>
                      <input id="profName" type="text" placeholder="e.g., Main Xtream or Backup M3U" />

                      <div class="row">
                        <div>
                          <label for="profMode">Source Mode</label>
                          <select id="profMode" onchange="toggleProfileModeFields()">
                            <option value="XTREAM">Xtream Codes</option>
                            <option value="M3U">M3U Playlist</option>
                          </select>
                        </div>
                        <div>
                          <label for="profOffsetHours">EPG Time-Shift Offset (hours)</label>
                          <input id="profOffsetHours" type="number" step="0.5" min="-12" max="12" value="0" />
                        </div>
                      </div>

                      <div id="xtreamFields">
                        <label for="profServerUrl">Xtream Server URL</label>
                        <input id="profServerUrl" type="url" placeholder="http://portal.example:8080" />
                        <div class="row">
                          <div>
                            <label for="profUsername">Username</label>
                            <input id="profUsername" type="text" value="$safeUser" placeholder="Username" autocomplete="off" />
                          </div>
                          <div>
                            <label for="profPassword">Password</label>
                            <input id="profPassword" type="password" placeholder="Leave blank when editing to keep" autocomplete="off" />
                          </div>
                        </div>
                      </div>

                      <div id="m3uFields" style="display:none">
                        <label for="profM3uSourceType">M3U Source</label>
                        <select id="profM3uSourceType" onchange="toggleProfileModeFields()">
                          <option value="URL">Remote M3U URL</option>
                          <option value="FILE">Upload Local File (.m3u / .m3u8 / .gz)</option>
                        </select>
                        <div id="m3uUrlBox">
                          <label for="profM3uUrl">M3U Playlist URL</label>
                          <input id="profM3uUrl" type="url" placeholder="https://provider.example/playlist.m3u" autocomplete="off" />
                        </div>
                        <div id="m3uFileBox" style="display:none">
                          <label for="profM3uFile">M3U Playlist File</label>
                          <input id="profM3uFile" type="file" accept=".m3u,.m3u8,.gz,audio/x-mpegurl,application/vnd.apple.mpegurl,application/gzip,text/plain" onchange="onM3uFileSelected()" />
                          <p id="profM3uFileHint" style="font-size:12px;color:#94A3B8;margin:6px 0 0">Supports .m3u, .m3u8, and .m3u.gz up to 50 MB. Encrypted on TV; favorites &amp; custom channel edits are preserved on re-upload.</p>
                        </div>
                      </div>

                      <label for="profXmltvUrl">Primary XMLTV EPG URL (optional)</label>
                      <input id="profXmltvUrl" type="url" placeholder="https://provider.example/epg.xml" autocomplete="off" />

                      <label for="profExtraXmltv">Extra XMLTV EPG URLs (optional, one per line)</label>
                      <textarea id="profExtraXmltv" placeholder="https://epg.example/extra1.xml&#10;https://epg.example/extra2.xml.gz"></textarea>

                      <div class="btn-row">
                        <button type="button" id="saveProfileBtn" class="btn btn-accent" onclick="saveProfile()">Save Profile</button>
                        <button type="button" class="btn" onclick="resetProfileForm()">Clear Form</button>
                      </div>
                      <div id="profileBanner" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <div class="card-head">
                        <h2>Saved Live TV Profiles</h2>
                        <div class="row" style="flex:none">
                          <button type="button" class="btn btn-sm" onclick="setActiveProfile('')">Use All Enabled</button>
                          <button type="button" class="btn btn-primary btn-sm" onclick="syncProfile('')">Sync All Enabled</button>
                        </div>
                      </div>
                      <p>Active view: <strong id="activeProfileSummary">All Enabled Profiles</strong></p>
                      <div id="profilesList"><p>Loading profiles...</p></div>
                    </div>
                  </div>

                  <div class="grid-2">
                    <div class="card">
                      <h2>Auto-EPG &amp; Backup Feeds</h2>
                      <p>Automatically match channels against compact regional XMLTV feeds when a provider guide is missing or incomplete.</p>
                      <label class="check-row" for="autoEpgFallbackToggle">
                        <input type="checkbox" id="autoEpgFallbackToggle" checked />
                        <span>Enable regional Auto-EPG fallback (top 3 detected regions)</span>
                      </label>
                      <label for="customBackupEpgUrls">Custom Backup XMLTV URLs (one per line, optional)</label>
                      <textarea id="customBackupEpgUrls" placeholder="https://epg.example/backup1.xml.gz&#10;https://epg.example/backup2.xml"></textarea>
                      <div class="btn-row">
                        <button type="button" class="btn btn-accent" onclick="saveEpgSettings()">Save EPG Settings</button>
                      </div>
                      <div id="epgSettingsBanner" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <div class="card-head">
                        <h2>Hidden Channels <span id="hiddenChannelCount" style="color:#94A3B8;font-weight:400"></span></h2>
                        <button type="button" class="btn btn-sm btn-primary" onclick="restoreAllHiddenChannels()">Restore All</button>
                      </div>
                      <p>Channels removed while browsing Live TV or TV Guide stay hidden across re-syncs until restored.</p>
                      <div id="hiddenChannelsList"><p>No hidden channels.</p></div>
                      <div id="hiddenChannelsBanner" class="status-banner"></div>
                    </div>
                  </div>
                </div>

                <!-- TAB 4: EPG & CHANNEL EDITOR -->
                <div class="tab-panel" id="panel-editor">
                  <div class="card">
                    <div class="row">
                      <div>
                        <label for="edProfileSelect">Profile</label>
                        <select id="edProfileSelect" onchange="onEditorProfileChange()"></select>
                      </div>
                      <div>
                        <label for="edSearchInput">Search Channels</label>
                        <input id="edSearchInput" type="search" placeholder="Filter by channel name or EPG ID..." oninput="scheduleChannelReload()" />
                      </div>
                      <div>
                        <label for="edOffsetHours">EPG Offset (hours)</label>
                        <div class="row" style="gap:6px">
                          <input id="edOffsetHours" type="number" step="0.5" min="-12" max="12" value="0" />
                          <button type="button" class="btn btn-accent btn-sm" style="flex:none" onclick="saveEditorOffset()">Apply</button>
                        </div>
                      </div>
                    </div>
                    <div class="btn-row" style="justify-content:space-between;margin-top:10px">
                      <span style="font-size:12px;color:#94A3B8">Back up or clone your hidden/pinned groups, custom order, personal groups, and favorites.</span>
                      <div style="display:flex;gap:6px;flex-wrap:wrap;align-items:center">
                        <input type="file" id="lineupImportFile" accept=".json,application/json" style="display:none" onchange="importLineupJson()" />
                        <button type="button" class="btn btn-sm" onclick="exportLineupJson()">Export Lineup JSON</button>
                        <button type="button" class="btn btn-sm btn-accent" onclick="document.getElementById('lineupImportFile').click()">Import Lineup JSON</button>
                      </div>
                    </div>
                    <div id="editorBanner" class="status-banner"></div>
                  </div>

                  <div class="card">
                    <div class="card-head">
                      <h3>Custom Personal Groups</h3>
                      <div style="display:flex;gap:6px;flex-wrap:wrap;align-items:center">
                        <input id="newCustomGroupName" type="text" placeholder="e.g., My Sports" style="width:180px;padding:6px 10px;font-size:12px" />
                        <button type="button" class="btn btn-sm btn-primary" onclick="createCustomGroup()">+ Create Group</button>
                      </div>
                    </div>
                    <div id="customGroupsList" class="chips" style="margin-bottom:8px"><span class="chip muted">No custom groups yet.</span></div>
                    <div id="activeCustomGroupDetail" style="display:none;border-top:1px solid rgba(255,255,255,0.08);padding-top:10px">
                      <div class="card-head" style="margin-bottom:6px">
                        <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap">
                          <input id="renameCustomGroupInput" type="text" style="width:190px;padding:6px 10px;font-size:12px" />
                          <button type="button" class="btn btn-sm" onclick="renameSelectedCustomGroup()">Rename</button>
                          <button type="button" class="btn btn-sm btn-danger" onclick="deleteSelectedCustomGroup()">Delete</button>
                        </div>
                        <span id="activeCustomGroupMeta" style="font-size:12px;color:#94A3B8"></span>
                      </div>
                      <div id="activeCustomGroupChannels" class="chips"></div>
                    </div>
                  </div>

                  <div class="editor-grid">
                    <div class="card">
                      <div class="card-head">
                        <h3>Categories</h3>
                        <div style="display:flex;flex-wrap:wrap;gap:4px">
                          <button type="button" class="btn btn-sm" onclick="bulkMatchingCategories(false)">Show Matching</button>
                          <button type="button" class="btn btn-sm btn-danger" onclick="bulkMatchingCategories(true)">Hide Matching</button>
                          <button type="button" class="btn btn-sm" onclick="bulkCategoryVisibility(false)">Show All</button>
                          <button type="button" class="btn btn-sm btn-danger" onclick="bulkCategoryVisibility(true)">Hide All</button>
                        </div>
                      </div>
                      <div id="editorPrefixChips" class="chips" style="margin-bottom:8px"></div>
                      <input type="text" id="edCategorySearch" placeholder="Filter groups..." oninput="renderEditorCategories()" style="margin-bottom:8px;width:100%" />
                      <div id="editorCategories" class="cat-list"><p>Select a synced profile.</p></div>
                    </div>

                    <div class="card">
                      <div class="card-head">
                        <h3>Channels <span id="editorChannelCount" style="color:#94A3B8;font-weight:400"></span></h3>
                        <div class="row" style="flex:none;gap:6px">
                          <button type="button" class="btn btn-sm" onclick="bulkVisibleChannels(false)">Show Listed</button>
                          <button type="button" class="btn btn-sm btn-danger" onclick="bulkVisibleChannels(true)">Hide Listed</button>
                        </div>
                      </div>
                      <div class="table-wrap">
                        <table>
                          <thead>
                            <tr>
                              <th style="width:68px">#</th>
                              <th>Display Name</th>
                              <th style="width:170px">Custom tvg-id (EPG)</th>
                              <th style="width:106px">Group</th>
                              <th style="width:64px">Visible</th>
                              <th style="width:70px">Action</th>
                            </tr>
                          </thead>
                          <tbody id="editorChannelsBody">
                            <tr><td colspan="6" style="color:#94A3B8">Select a profile to load channels.</td></tr>
                          </tbody>
                        </table>
                      </div>
                      <div class="btn-row" id="editorPager"></div>
                    </div>
                  </div>
                </div>

                <!-- TAB 5: PLAYBACK SETTINGS -->
                <div class="tab-panel" id="panel-playback">
                  <div class="card" style="max-width:680px">
                    <h2>Playback Preferences</h2>
                    <label>Live IPTV Stream Format</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-fmt="TS" onclick="savePlayback({liveStreamFormat:'TS'})">MPEG-TS</button>
                      <button type="button" class="btn btn-chip" data-fmt="HLS" onclick="savePlayback({liveStreamFormat:'HLS'})">HLS</button>
                    </div>

                    <label style="margin-top:16px">Auto-Reconnect Live Streams</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-rec="true" onclick="savePlayback({autoReconnectLive:true})">On</button>
                      <button type="button" class="btn btn-chip" data-rec="false" onclick="savePlayback({autoReconnectLive:false})">Off</button>
                    </div>

                    <label style="margin-top:16px">Subtitle Size</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-sub="SMALL" onclick="savePlayback({subtitleScale:'SMALL'})">Small</button>
                      <button type="button" class="btn btn-chip" data-sub="MEDIUM" onclick="savePlayback({subtitleScale:'MEDIUM'})">Medium</button>
                      <button type="button" class="btn btn-chip" data-sub="LARGE" onclick="savePlayback({subtitleScale:'LARGE'})">Large</button>
                      <button type="button" class="btn btn-chip" data-sub="EXTRA_LARGE" onclick="savePlayback({subtitleScale:'EXTRA_LARGE'})">XL</button>
                    </div>

                    <label style="margin-top:16px">Skip Intro / Recap</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-skip="BUTTON" onclick="savePlayback({skipIntroMode:'BUTTON'})">Skip Button</button>
                      <button type="button" class="btn btn-chip" data-skip="AUTO_SKIP" onclick="savePlayback({skipIntroMode:'AUTO_SKIP'})">Auto-Skip</button>
                      <button type="button" class="btn btn-chip" data-skip="OFF" onclick="savePlayback({skipIntroMode:'OFF'})">Off</button>
                    </div>

                    <label style="margin-top:16px">Auto-Play Next Episode</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-next="AUTO_COUNTDOWN" onclick="savePlayback({autoPlayNextMode:'AUTO_COUNTDOWN'})">Auto Countdown</button>
                      <button type="button" class="btn btn-chip" data-next="POPUP_ONLY" onclick="savePlayback({autoPlayNextMode:'POPUP_ONLY'})">Popup Only</button>
                      <button type="button" class="btn btn-chip" data-next="OFF" onclick="savePlayback({autoPlayNextMode:'OFF'})">Off</button>
                    </div>

                    <label style="margin-top:16px">Smart 1-Click Play</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-smart="true" onclick="savePlayback({smartPlayEnabled:true})">On</button>
                      <button type="button" class="btn btn-chip" data-smart="false" onclick="savePlayback({smartPlayEnabled:false})">Off</button>
                    </div>

                    <label style="margin-top:16px">Preferred Stream Quality</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-qual="UHD_4K_HDR" onclick="savePlayback({preferredQuality:'UHD_4K_HDR'})">4K / HDR</button>
                      <button type="button" class="btn btn-chip" data-qual="FHD_1080P" onclick="savePlayback({preferredQuality:'FHD_1080P'})">1080p</button>
                    </div>

                    <label style="margin-top:16px">Max File Size Cap</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-cap="15" onclick="savePlayback({maxFileSizeGb:15})">15 GB</button>
                      <button type="button" class="btn btn-chip" data-cap="25" onclick="savePlayback({maxFileSizeGb:25})">25 GB</button>
                      <button type="button" class="btn btn-chip" data-cap="50" onclick="savePlayback({maxFileSizeGb:50})">50 GB</button>
                      <button type="button" class="btn btn-chip" data-cap="0" onclick="savePlayback({maxFileSizeGb:0})">Unlimited</button>
                    </div>

                    <label style="margin-top:16px">Exclude CAM / TS Rips</label>
                    <div class="btn-row">
                      <button type="button" class="btn btn-chip" data-cam="true" onclick="savePlayback({excludeCamRips:true})">On</button>
                      <button type="button" class="btn btn-chip" data-cam="false" onclick="savePlayback({excludeCamRips:false})">Off</button>
                    </div>
                    <div id="playbackBanner" class="status-banner"></div>
                  </div>
                </div>

                <!-- TAB 6: BACKUP & RESTORE -->
                <div class="tab-panel" id="panel-backup">
                  <div class="grid-2">
                    <div class="card">
                      <h2>Export Backup</h2>
                      <p>Download a versioned JSON snapshot of your playback preferences, IPTV profiles, Stremio add-ons, favorites, watched history, and channel customizations.</p>
                      <label class="check-row" for="backupIncludeSecrets">
                        <input type="checkbox" id="backupIncludeSecrets" />
                        <span>Include API keys &amp; passwords</span>
                      </label>
                      <div class="note">When unchecked, Real-Debrid/TMDB tokens, Xtream passwords, and raw stream URLs are stripped for safe sharing. Check this only for full device migration.</div>
                      <div class="btn-row">
                        <button type="button" class="btn btn-primary" onclick="downloadBackup()">Download Backup (.json)</button>
                      </div>
                      <div id="backupExportBanner" class="status-banner"></div>
                    </div>

                    <div class="card">
                      <h2>Restore from Backup</h2>
                      <p>Select a previously exported <code>vigil-backup-*.json</code> file. Existing saved secrets are kept when restoring a redacted backup.</p>
                      <label for="backupFileInput">Backup JSON File</label>
                      <input id="backupFileInput" type="file" accept=".json,application/json" />
                      <div class="btn-row">
                        <button type="button" class="btn btn-accent" onclick="restoreBackup()">Restore from Backup (.json)</button>
                      </div>
                      <div id="backupImportBanner" class="status-banner"></div>
                    </div>
                  </div>
                </div>
              </div>

              <script>
                var INITIAL_TAB = '$defaultTab';
                var SESSION_TOKEN = '$sessionToken';
                var profilesCache = [];
                var activeProfileId = '';
                var selectedEditorCategoryId = '';
                var editorPage = 0;
                var editorSearchTimer = null;
                var loadedChannelIds = [];

                function esc(v) {
                  return String(v == null ? '' : v)
                    .replace(/&/g, '&amp;')
                    .replace(/</g, '&lt;')
                    .replace(/>/g, '&gt;')
                    .replace(/"/g, '&quot;')
                    .replace(/'/g, '&#39;');
                }

                function showBanner(id, ok, html) {
                  var el = document.getElementById(id);
                  if (!el) return;
                  el.className = 'status-banner ' + (ok ? 'ok' : 'err');
                  el.innerHTML = html;
                }

                function hideBanner(id) {
                  var el = document.getElementById(id);
                  if (!el) return;
                  el.className = 'status-banner';
                  el.innerHTML = '';
                }

                function apiGet(path) {
                  return fetch(path, { credentials: 'same-origin' }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    return r.json();
                  });
                }

                function apiPostJson(path, payload) {
                  return fetch(path, {
                    method: 'POST',
                    credentials: 'same-origin',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify(payload || {})
                  }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    return r.json();
                  });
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
                  if (tab === 'accounts') loadAccounts();
                  if (tab === 'addons') loadAddons();
                  if (tab === 'iptv') loadProfiles();
                  if (tab === 'editor') loadProfiles(true);
                  if (tab === 'playback') loadPlayback();
                }

                // ---- TAB 1: ACCOUNTS ----
                function loadAccounts() {
                  apiGet('/api/accounts').then(function(d) {
                    if (!d || !d.ok) return;
                    document.getElementById('rdStatusText').textContent = d.rdConfigured ? ('Configured (' + d.rdMasked + ')') : 'Not configured';
                    document.getElementById('tmdbStatusText').textContent = d.tmdbConfigured ? ('Configured (' + d.tmdbMasked + ')') : 'Not configured';
                  }).catch(function() {});
                }

                function saveRealDebrid(testAfter) {
                  var token = document.getElementById('realDebridToken').value.trim();
                  if (!token && !testAfter) {
                    showBanner('rdBanner', false, 'Paste a Real-Debrid token first.');
                    return;
                  }
                  showBanner('rdBanner', true, testAfter ? 'Saving & testing Real-Debrid...' : 'Saving Real-Debrid token...');
                  apiPostJson('/api/accounts/real-debrid', { token: token, test: testAfter }).then(function(res) {
                    if (res.ok) {
                      document.getElementById('realDebridToken').value = '';
                      showBanner('rdBanner', true, esc(res.message || 'Saved.'));
                      loadAccounts();
                    } else {
                      showBanner('rdBanner', false, esc(res.error || 'Failed to update token.'));
                    }
                  });
                }

                function clearRealDebrid() {
                  apiPostJson('/api/accounts/real-debrid', { clear: true }).then(function(res) {
                    showBanner('rdBanner', res.ok, esc(res.message || 'Cleared.'));
                    loadAccounts();
                  });
                }

                function saveTmdb(verifyAfter) {
                  var key = document.getElementById('tmdbApiKey').value.trim();
                  if (!key && !verifyAfter) {
                    showBanner('tmdbBanner', false, 'Paste a TMDB API key first.');
                    return;
                  }
                  showBanner('tmdbBanner', true, verifyAfter ? 'Saving & verifying TMDB key...' : 'Saving TMDB key...');
                  apiPostJson('/api/accounts/tmdb', { apiKey: key, verify: verifyAfter }).then(function(res) {
                    if (res.ok) {
                      document.getElementById('tmdbApiKey').value = '';
                      showBanner('tmdbBanner', true, esc(res.message || 'Saved.'));
                      loadAccounts();
                    } else {
                      showBanner('tmdbBanner', false, esc(res.error || 'TMDB verification failed.'));
                    }
                  });
                }

                function clearTmdb() {
                  apiPostJson('/api/accounts/tmdb', { clear: true }).then(function(res) {
                    showBanner('tmdbBanner', res.ok, esc(res.message || 'Cleared.'));
                    loadAccounts();
                  });
                }

                // ---- TAB 2: ADD-ONS ----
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
                    chips += a.status === 'verified' ? '<span class="chip ok">Verified</span>' : '<span class="chip warn">Pending</span>';
                    if (!a.enabled) chips += '<span class="chip warn">Disabled</span>';
                    var res = a.resources || [];
                    for (var r = 0; r < res.length; r++) chips += '<span class="chip">' + esc(res[r]) + '</span>';
                    if (a.catalogCount > 0) chips += '<span class="chip">' + esc(a.catalogCount) + ' catalog(s)</span>';
                    html += '<div class="item-card">' +
                      '<div class="item-title">#' + (i + 1) + ' ' + esc(a.name) + '</div>' +
                      '<div class="item-meta">' + esc(a.host) + '</div>' +
                      (a.description ? '<div class="item-meta">' + esc(a.description) + '</div>' : '') +
                      '<div class="chips">' + chips + '</div>' +
                      '<div class="btn-row">' +
                        (i > 0 ? '<button type="button" class="btn btn-sm" onclick="reorderAddon(\'' + esc(a.id) + '\',\'up\')">&#8593; Up</button>' : '') +
                        (i < addons.length - 1 ? '<button type="button" class="btn btn-sm" onclick="reorderAddon(\'' + esc(a.id) + '\',\'down\')">&#8595; Down</button>' : '') +
                        '<button type="button" class="btn btn-sm" onclick="toggleAddon(\'' + esc(a.id) + '\',' + (!a.enabled) + ')">' + (a.enabled ? 'Disable' : 'Enable') + '</button>' +
                        '<button type="button" class="btn btn-sm" onclick="refreshAddon(\'' + esc(a.id) + '\')">Check</button>' +
                        '<button type="button" class="btn btn-sm btn-danger" onclick="removeAddon(\'' + esc(a.id) + '\')">Remove</button>' +
                      '</div></div>';
                  }
                  container.innerHTML = html;
                }

                function loadAddons() {
                  apiGet('/api/addons').then(function(d) {
                    if (d && d.addons) renderAddons(d.addons);
                  }).catch(function() {});
                }

                function testManifest() {
                  var raw = document.getElementById('addonManifestUrls').value.trim();
                  var firstLine = raw.split(/\r?\n/)[0] || '';
                  hideBanner('addonActionStatus');
                  showBanner('previewBox', true, 'Checking manifest...');
                  apiPostJson('/api/addons/test', { url: firstLine }).then(function(res) {
                    if (res.ok) {
                      showBanner('previewBox', true, '<strong>' + esc(res.name) + '</strong> (v' + esc(res.version) + ') &bull; ' + esc(res.host) + ' &bull; Catalogs: ' + esc(res.catalogCount));
                    } else {
                      showBanner('previewBox', false, esc(res.error || 'Manifest check failed.'));
                    }
                  });
                }

                function addAddons() {
                  var urls = document.getElementById('addonManifestUrls').value.trim();
                  if (!urls) { showBanner('addonActionStatus', false, 'Paste at least one add-on URL first.'); return; }
                  hideBanner('previewBox');
                  showBanner('addonActionStatus', true, 'Validating & syncing to TV...');
                  apiPostJson('/api/addons/add', { urls: urls }).then(function(res) {
                    if (res.ok) {
                      document.getElementById('addonManifestUrls').value = '';
                      showBanner('addonActionStatus', true, 'Synced ' + esc(res.addedCount) + ' add-on(s) (' + esc(res.updatedCount) + ' verified).');
                      if (res.addons) renderAddons(res.addons);
                    } else {
                      showBanner('addonActionStatus', false, esc(res.error || 'Could not parse URL.'));
                    }
                  });
                }

                function importStremioAccount() {
                  var email = document.getElementById('stremioEmail').value.trim();
                  var password = document.getElementById('stremioPassword').value;
                  var authKey = document.getElementById('stremioAuthKey').value.trim();
                  showBanner('stremioImportBanner', true, 'Contacting Stremio API (credentials stay ephemeral)...');
                  apiPostJson('/api/addons/import-stremio', { email: email, password: password, authKey: authKey }).then(function(res) {
                    document.getElementById('stremioPassword').value = '';
                    document.getElementById('stremioAuthKey').value = '';
                    if (res.ok) {
                      showBanner('stremioImportBanner', true, 'Imported ' + esc(res.importedCount) + ' add-on(s) (' + esc(res.updatedCount) + ' verified).');
                      if (res.addons) renderAddons(res.addons);
                    } else {
                      showBanner('stremioImportBanner', false, esc(res.error || 'Import failed.'));
                    }
                  }).catch(function() {
                    document.getElementById('stremioPassword').value = '';
                    document.getElementById('stremioAuthKey').value = '';
                    showBanner('stremioImportBanner', false, 'Network error contacting TV.');
                  });
                }

                function toggleAddon(id, enabled) {
                  apiPostJson('/api/addons/toggle', { id: id, enabled: String(enabled) }).then(function(r) { if (r.addons) renderAddons(r.addons); });
                }
                function reorderAddon(id, dir) {
                  apiPostJson('/api/addons/reorder', { id: id, direction: dir }).then(function(r) { if (r.addons) renderAddons(r.addons); });
                }
                function refreshAddon(id) {
                  apiPostJson('/api/addons/refresh', { id: id }).then(function(r) {
                    showBanner('addonActionStatus', r.ok, r.ok ? 'Manifest verified.' : esc(r.error || 'Refresh failed.'));
                    if (r.addons) renderAddons(r.addons);
                  });
                }
                function refreshAllAddons() {
                  apiPostJson('/api/addons/refresh', {}).then(function(r) {
                    showBanner('addonActionStatus', r.failedCount === 0, esc(r.updatedCount) + ' verified, ' + esc(r.failedCount) + ' failed.');
                    if (r.addons) renderAddons(r.addons);
                  });
                }
                function removeAddon(id) {
                  apiPostJson('/api/addons/remove', { id: id }).then(function(r) { if (r.addons) renderAddons(r.addons); });
                }

                // ---- TAB 3: LIVE TV PROFILES ----
                var editingProfileHasLocalM3u = false;
                var DEFAULT_M3U_FILE_HINT = 'Supports .m3u, .m3u8, and .m3u.gz up to 50 MB. Encrypted on TV; favorites & custom channel edits are preserved on re-upload.';
                var MAX_M3U_UPLOAD_BYTES = 50 * 1024 * 1024;

                function formatBytes(bytes) {
                  var n = Number(bytes) || 0;
                  if (n < 1024) return n + ' B';
                  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB';
                  return (n / (1024 * 1024)).toFixed(2) + ' MB';
                }

                function onM3uFileSelected() {
                  var input = document.getElementById('profM3uFile');
                  var hint = document.getElementById('profM3uFileHint');
                  var file = input && input.files && input.files[0];
                  if (!file) {
                    hint.textContent = DEFAULT_M3U_FILE_HINT;
                    return;
                  }
                  hint.textContent = 'Selected: ' + file.name + ' (' + formatBytes(file.size) + ')';
                  var nameInput = document.getElementById('profName');
                  if (nameInput && !nameInput.value.trim()) {
                    nameInput.value = file.name.replace(/\.gz$/i, '').replace(/\.(m3u8?|txt)$/i, '').trim();
                  }
                }

                function toggleProfileModeFields() {
                  var mode = document.getElementById('profMode').value;
                  document.getElementById('xtreamFields').style.display = mode === 'XTREAM' ? 'block' : 'none';
                  document.getElementById('m3uFields').style.display = mode === 'M3U' ? 'block' : 'none';
                  if (mode === 'M3U') {
                    var srcType = document.getElementById('profM3uSourceType').value;
                    document.getElementById('m3uUrlBox').style.display = srcType === 'FILE' ? 'none' : 'block';
                    document.getElementById('m3uFileBox').style.display = srcType === 'FILE' ? 'block' : 'none';
                  }
                }

                function resetProfileForm() {
                  document.getElementById('profileFormTitle').textContent = 'Add Live TV Profile';
                  document.getElementById('profId').value = '';
                  document.getElementById('profName').value = '';
                  document.getElementById('profMode').value = 'XTREAM';
                  document.getElementById('profM3uSourceType').value = 'URL';
                  document.getElementById('profServerUrl').value = '';
                  document.getElementById('profUsername').value = '';
                  document.getElementById('profPassword').value = '';
                  document.getElementById('profM3uUrl').value = '';
                  document.getElementById('profM3uFile').value = '';
                  document.getElementById('profM3uFileHint').textContent = DEFAULT_M3U_FILE_HINT;
                  editingProfileHasLocalM3u = false;
                  document.getElementById('profXmltvUrl').value = '';
                  document.getElementById('profExtraXmltv').value = '';
                  document.getElementById('profOffsetHours').value = '0';
                  toggleProfileModeFields();
                }

                function loadProfiles(alsoRefreshEditor) {
                  apiGet('/api/iptv/profiles').then(function(d) {
                    if (!d || !d.ok) return;
                    profilesCache = d.profiles || [];
                    activeProfileId = d.activeProfileId || '';
                    renderProfiles();
                    if (d.epgSettings) renderEpgSettings(d.epgSettings);
                    renderHiddenChannels(d.hiddenChannels || []);
                    if (alsoRefreshEditor) populateEditorProfiles();
                  }).catch(function() {});
                }

                function renderEpgSettings(s) {
                  var cb = document.getElementById('autoEpgFallbackToggle');
                  if (cb) cb.checked = s.autoEpgFallbackEnabled !== false;
                  var ta = document.getElementById('customBackupEpgUrls');
                  if (ta) ta.value = (s.customBackupEpgUrls || []).join('\n');
                }

                function saveEpgSettings() {
                  var cb = document.getElementById('autoEpgFallbackToggle');
                  var ta = document.getElementById('customBackupEpgUrls');
                  var payload = {
                    autoEpgFallbackEnabled: !!(cb && cb.checked),
                    customBackupEpgUrls: ta ? ta.value : ''
                  };
                  apiPostJson('/api/iptv/epg-settings', payload).then(function(res) {
                    if (res && res.ok) {
                      if (res.epgSettings) renderEpgSettings(res.epgSettings);
                      showBanner('epgSettingsBanner', true, 'Auto-EPG settings saved. Re-sync to apply.');
                    } else {
                      showBanner('epgSettingsBanner', false, esc((res && res.error) || 'Failed to save EPG settings.'));
                    }
                  });
                }

                function renderHiddenChannels(items) {
                  var countEl = document.getElementById('hiddenChannelCount');
                  if (countEl) countEl.textContent = items.length > 0 ? '(' + items.length + ')' : '';
                  var box = document.getElementById('hiddenChannelsList');
                  if (!box) return;
                  if (!items || items.length === 0) {
                    box.innerHTML = '<p>No hidden channels.</p>';
                    return;
                  }
                  var html = '';
                  for (var i = 0; i < items.length; i++) {
                    var ch = items[i];
                    var meta = (ch.channelNumber != null ? '#' + ch.channelNumber : 'No #') +
                      (ch.profileName ? ' &bull; ' + esc(ch.profileName) : '');
                    html += '<div class="item-card" style="display:flex;align-items:center;justify-content:space-between;gap:10px;padding:10px 12px">' +
                      '<div style="min-width:0;flex:1"><div class="item-title" style="font-size:13px">' + esc(ch.name) + '</div>' +
                      '<div class="item-meta">' + meta + '</div></div>' +
                      '<button type="button" class="btn btn-sm" onclick="restoreHiddenChannel(' + ch.id + ')">Restore</button></div>';
                  }
                  box.innerHTML = html;
                }

                function restoreHiddenChannel(id) {
                  apiPostJson('/api/iptv/hidden-channels/restore', { channelId: id }).then(function(res) {
                    if (res && res.ok) {
                      renderHiddenChannels(res.hiddenChannels || []);
                      if (res.profiles) { profilesCache = res.profiles; renderProfiles(); }
                      showBanner('hiddenChannelsBanner', true, 'Channel restored to Live TV &amp; Guide.');
                    }
                  });
                }

                function restoreAllHiddenChannels() {
                  apiPostJson('/api/iptv/hidden-channels/restore', { restoreAll: true }).then(function(res) {
                    if (res && res.ok) {
                      renderHiddenChannels(res.hiddenChannels || []);
                      if (res.profiles) { profilesCache = res.profiles; renderProfiles(); }
                      showBanner('hiddenChannelsBanner', true, 'All hidden channels restored.');
                    }
                  });
                }

                function renderProfiles() {
                  var summary = 'All Enabled Profiles';
                  for (var s = 0; s < profilesCache.length; s++) {
                    if (profilesCache[s].id === activeProfileId) summary = profilesCache[s].name;
                  }
                  document.getElementById('activeProfileSummary').textContent = summary;

                  var container = document.getElementById('profilesList');
                  if (profilesCache.length === 0) {
                    container.innerHTML = '<p>No Live TV profiles configured yet. Add an Xtream or M3U profile on the left.</p>';
                    return;
                  }
                  var html = '';
                  for (var i = 0; i < profilesCache.length; i++) {
                    var p = profilesCache[i];
                    var isActive = activeProfileId === p.id;
                    var offsetHours = (p.epgTimeOffsetMinutes || 0) / 60;
                    var offsetLabel = (offsetHours >= 0 ? '+' : '') + offsetHours + 'h EPG';
                    var fileChip = '';
                    if (p.m3uSourceType === 'FILE') {
                      if (p.localM3uExists) {
                        fileChip = '<span class="chip ok">Uploaded File' + (p.localM3uSizeBytes > 0 ? ' (' + esc(formatBytes(p.localM3uSizeBytes)) + ')' : '') + '</span>';
                      } else {
                        fileChip = '<span class="chip warn">Needs Re-upload</span>';
                      }
                    }
                    html += '<div class="item-card ' + (isActive ? 'active-border' : '') + '">' +
                      '<div class="item-title">' + esc(p.name) + '</div>' +
                      '<div class="item-meta">' + esc(p.mode) + ' &bull; ' + esc(p.displayHost) + (p.username ? ' &bull; User: ' + esc(p.username) : '') + '</div>' +
                      '<div class="chips">' +
                        (isActive ? '<span class="chip ok">Active</span>' : '') +
                        '<span class="chip ' + (p.enabled ? 'ok' : 'warn') + '">' + (p.enabled ? 'Enabled' : 'Disabled') + '</span>' +
                        fileChip +
                        '<span class="chip">' + esc(p.channelCount || 0) + ' channels</span>' +
                        (p.epgMatchedCount > 0 ? '<span class="chip ok">EPG ' + esc(p.epgMatchedCount) + ' / ' + esc(p.visibleChannelCount || p.channelCount || 0) + '</span>' : '') +
                        (p.manualEpgOverrideCount > 0 ? '<span class="chip">' + esc(p.manualEpgOverrideCount) + ' pinned EPG</span>' : '') +
                        (p.hiddenChannelCount > 0 ? '<span class="chip warn">' + esc(p.hiddenChannelCount) + ' hidden</span>' : '') +
                        '<span class="chip">' + esc(offsetLabel) + '</span>' +
                        (p.extraXmltvCount > 0 ? '<span class="chip">+' + esc(p.extraXmltvCount) + ' extra EPG</span>' : '') +
                        '<span class="chip">' + esc(p.status || 'READY') + '</span>' +
                      '</div>' +
                      '<div class="btn-row">' +
                        '<button type="button" class="btn btn-sm" onclick="editProfile(\'' + esc(p.id) + '\')">Edit</button>' +
                        '<button type="button" class="btn btn-sm" onclick="setActiveProfile(\'' + esc(p.id) + '\')">Set Active</button>' +
                        '<button type="button" class="btn btn-sm btn-accent" onclick="syncProfile(\'' + esc(p.id) + '\')">Sync</button>' +
                        '<button type="button" class="btn btn-sm" onclick="toggleProfile(\'' + esc(p.id) + '\',' + (!p.enabled) + ')">' + (p.enabled ? 'Disable' : 'Enable') + '</button>' +
                        '<button type="button" class="btn btn-sm btn-danger" onclick="deleteProfile(\'' + esc(p.id) + '\')">Delete</button>' +
                      '</div></div>';
                  }
                  container.innerHTML = html;
                }

                function editProfile(id) {
                  for (var i = 0; i < profilesCache.length; i++) {
                    var p = profilesCache[i];
                    if (p.id !== id) continue;
                    document.getElementById('profileFormTitle').textContent = 'Edit Profile: ' + p.name;
                    document.getElementById('profId').value = p.id;
                    document.getElementById('profName').value = p.name;
                    document.getElementById('profMode').value = p.mode;
                    document.getElementById('profServerUrl').value = p.mode === 'XTREAM' ? p.displayHost : '';
                    document.getElementById('profUsername').value = p.username || '';
                    document.getElementById('profPassword').value = '';
                    document.getElementById('profM3uUrl').value = '';
                    document.getElementById('profM3uFile').value = '';
                    var isFileSource = p.mode === 'M3U' && p.m3uSourceType === 'FILE';
                    document.getElementById('profM3uSourceType').value = isFileSource ? 'FILE' : 'URL';
                    editingProfileHasLocalM3u = isFileSource && !!p.localM3uExists;
                    document.getElementById('profM3uFileHint').textContent = isFileSource
                      ? (p.localM3uExists
                          ? ('Stored file: ' + (p.localM3uFilename || 'playlist.m3u') + (p.localM3uSizeBytes > 0 ? ' (' + formatBytes(p.localM3uSizeBytes) + ')' : '') + '. Choose a new file to replace, or leave empty to keep.')
                          : 'Stored file missing on TV. Choose an .m3u, .m3u8, or .m3u.gz file to re-upload.')
                      : DEFAULT_M3U_FILE_HINT;
                    document.getElementById('profXmltvUrl').value = '';
                    document.getElementById('profExtraXmltv').value = '';
                    document.getElementById('profOffsetHours').value = String((p.epgTimeOffsetMinutes || 0) / 60);
                    toggleProfileModeFields();
                    showBanner('profileBanner', true, 'Leave password / M3U / XMLTV blank to keep existing saved values.');
                    break;
                  }
                }

                function saveProfile() {
                  var mode = document.getElementById('profMode').value;
                  var sourceType = document.getElementById('profM3uSourceType').value;
                  var offsetHours = parseFloat(document.getElementById('profOffsetHours').value || '0');
                  var offsetMinutes = Math.round((isNaN(offsetHours) ? 0 : offsetHours) * 60);
                  var extraRaw = document.getElementById('profExtraXmltv').value;
                  var idVal = document.getElementById('profId').value.trim();
                  var nameVal = document.getElementById('profName').value.trim();
                  var xmltvVal = document.getElementById('profXmltvUrl').value.trim();

                  if (mode === 'M3U' && sourceType === 'FILE') {
                    var fileInput = document.getElementById('profM3uFile');
                    var file = fileInput && fileInput.files && fileInput.files[0];
                    if (file) {
                      if (file.size === 0) {
                        showBanner('profileBanner', false, 'Selected M3U file is empty.');
                        return;
                      }
                      if (file.size > MAX_M3U_UPLOAD_BYTES) {
                        showBanner('profileBanner', false, 'Selected M3U file exceeds the 50 MB limit.');
                        return;
                      }
                      var btn = document.getElementById('saveProfileBtn');
                      if (btn) btn.disabled = true;
                      showBanner('profileBanner', true, 'Uploading and syncing ' + esc(file.name) + ' (' + esc(formatBytes(file.size)) + ')...');
                      var qs = new URLSearchParams();
                      if (idVal) qs.set('id', idVal);
                      if (nameVal) qs.set('name', nameVal);
                      qs.set('filename', file.name);
                      if (xmltvVal) qs.set('xmltvUrl', xmltvVal);
                      if (extraRaw.trim()) qs.set('extraXmltvUrls', extraRaw);
                      qs.set('epgTimeOffsetMinutes', String(offsetMinutes));
                      qs.set('syncNow', 'true');

                      fetch('/api/iptv/profiles/upload-m3u?' + qs.toString(), {
                        method: 'POST',
                        credentials: 'same-origin',
                        headers: backupAuthHeaders({ 'Content-Type': 'application/octet-stream' }),
                        body: file
                      }).then(function(r) {
                        if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                        return r.json().then(function(d) { return { ok: r.ok, data: d }; });
                      }).then(function(res) {
                        if (btn) btn.disabled = false;
                        if (res.ok && res.data && res.data.ok) {
                          showBanner('profileBanner', !res.data.syncError, esc(res.data.message || 'M3U playlist uploaded.'));
                          resetProfileForm();
                          loadProfiles(true);
                        } else {
                          showBanner('profileBanner', false, esc((res.data && res.data.error) || 'Upload failed.'));
                        }
                      }).catch(function(err) {
                        if (btn) btn.disabled = false;
                        showBanner('profileBanner', false, esc((err && err.message) || 'Upload failed.'));
                      });
                      return;
                    }
                    if (!editingProfileHasLocalM3u) {
                      showBanner('profileBanner', false, 'Choose an .m3u, .m3u8, or .m3u.gz file to upload.');
                      return;
                    }
                  }

                  var payload = {
                    id: idVal,
                    name: nameVal,
                    mode: mode,
                    serverUrl: document.getElementById('profServerUrl').value.trim(),
                    username: document.getElementById('profUsername').value.trim(),
                    password: document.getElementById('profPassword').value,
                    m3uUrl: (mode === 'M3U' && sourceType === 'URL') ? document.getElementById('profM3uUrl').value.trim() : '',
                    xmltvUrl: xmltvVal,
                    extraXmltvUrls: extraRaw,
                    epgTimeOffsetMinutes: offsetMinutes
                  };
                  apiPostJson('/api/iptv/profiles/save', payload).then(function(res) {
                    if (res.ok) {
                      showBanner('profileBanner', true, 'Profile saved to TV.');
                      resetProfileForm();
                      loadProfiles(true);
                    } else {
                      showBanner('profileBanner', false, esc(res.error || 'Could not save profile.'));
                    }
                  });
                }

                function setActiveProfile(id) {
                  apiPostJson('/api/iptv/profiles/active', { id: id }).then(function(res) {
                    if (res.ok) {
                      activeProfileId = id || '';
                      renderProfiles();
                      showBanner('profileBanner', true, id ? 'Active TV profile updated.' : 'TV set to All Enabled Profiles.');
                    }
                  });
                }

                function toggleProfile(id, enabled) {
                  apiPostJson('/api/iptv/profiles/toggle', { id: id, enabled: String(enabled) }).then(function(res) {
                    if (res.ok) loadProfiles();
                  });
                }

                function deleteProfile(id) {
                  apiPostJson('/api/iptv/profiles/delete', { id: id }).then(function(res) {
                    if (res.ok) { showBanner('profileBanner', true, 'Profile deleted.'); loadProfiles(true); }
                  });
                }

                function syncProfile(id) {
                  showBanner('profileBanner', true, id ? 'Syncing profile on TV...' : 'Syncing all enabled profiles on TV...');
                  apiPostJson('/api/iptv/profiles/sync', { id: id || '' }).then(function(res) {
                    showBanner('profileBanner', !!res.ok, esc(res.message || res.error || 'Sync complete.'));
                    loadProfiles(true);
                  });
                }

                // ---- TAB 4: EPG & CHANNEL EDITOR ----
                function populateEditorProfiles() {
                  var sel = document.getElementById('edProfileSelect');
                  var prev = sel.value;
                  loadCustomGroups();
                  if (profilesCache.length === 0) {
                    sel.innerHTML = '<option value="">No profiles</option>';
                    document.getElementById('editorCategories').innerHTML = '<p>Add a Live TV profile first.</p>';
                    document.getElementById('editorChannelsBody').innerHTML = '<tr><td colspan="6" style="color:#94A3B8">No profiles configured.</td></tr>';
                    return;
                  }
                  var html = '';
                  for (var i = 0; i < profilesCache.length; i++) {
                    var p = profilesCache[i];
                    html += '<option value="' + esc(p.id) + '">' + esc(p.name) + ' (' + esc(p.channelCount || 0) + ' ch)</option>';
                  }
                  sel.innerHTML = html;
                  if (prev && profilesCache.some(function(x) { return x.id === prev; })) sel.value = prev;
                  else if (activeProfileId) sel.value = activeProfileId;
                  onEditorProfileChange();
                }

                function onEditorProfileChange() {
                  var pid = document.getElementById('edProfileSelect').value;
                  selectedEditorCategoryId = '';
                  selectedEditorPrefix = '';
                  editorPage = 0;
                  for (var i = 0; i < profilesCache.length; i++) {
                    if (profilesCache[i].id === pid) {
                      document.getElementById('edOffsetHours').value = String((profilesCache[i].epgTimeOffsetMinutes || 0) / 60);
                    }
                  }
                  if (!pid) return;
                  loadEditorCategories();
                  loadEditorChannels();
                }

                var editorCategoriesCache = [];
                var editorPrefixesCache = [];
                var selectedEditorPrefix = '';
                var customGroupsCache = [];
                var selectedCustomGroupId = '';
                var lastLoadedChannels = [];

                function categoryMatchesPrefixAndQuery(name, prefix, query) {
                  var raw = String(name || '');
                  var qOk = !query || raw.toLowerCase().indexOf(query) !== -1;
                  if (!qOk) return false;
                  if (!prefix) return true;
                  var up = raw.trim().toUpperCase();
                  var p = prefix.toUpperCase();
                  return up === p ||
                    up.indexOf(p + ' ') === 0 ||
                    up.indexOf(p + '|') === 0 ||
                    up.indexOf(p + ':') === 0 ||
                    up.indexOf(p + '-') === 0 ||
                    up.indexOf(p + ' -') === 0 ||
                    up.indexOf(p + '/') === 0 ||
                    up.indexOf('[' + p + ']') === 0 ||
                    up.indexOf('(' + p + ')') === 0 ||
                    up.indexOf('|' + p + '|') === 0;
                }

                function getFilteredEditorCategories() {
                  var qEl = document.getElementById('edCategorySearch');
                  var q = qEl ? (qEl.value || '').trim().toLowerCase() : '';
                  var out = [];
                  for (var i = 0; i < editorCategoriesCache.length; i++) {
                    var c = editorCategoriesCache[i];
                    if (categoryMatchesPrefixAndQuery(c.name, selectedEditorPrefix, q)) out.push(c);
                  }
                  return out;
                }

                function renderEditorPrefixChips() {
                  var box = document.getElementById('editorPrefixChips');
                  if (!box) return;
                  if (!editorPrefixesCache || editorPrefixesCache.length === 0) {
                    box.innerHTML = '';
                    return;
                  }
                  var html = '<button type="button" class="btn btn-sm btn-chip' + (selectedEditorPrefix === '' ? ' selected' : '') + '" onclick="selectEditorPrefix(\'\')">All (' + editorCategoriesCache.length + ')</button>';
                  for (var i = 0; i < editorPrefixesCache.length; i++) {
                    var p = editorPrefixesCache[i];
                    var sel = selectedEditorPrefix === p.prefix;
                    html += '<button type="button" class="btn btn-sm btn-chip' + (sel ? ' selected' : '') + '" onclick="selectEditorPrefix(\'' + esc(p.prefix) + '\')">' + esc(p.prefix) + ' (' + esc(p.groupCount) + ')</button>';
                  }
                  box.innerHTML = html;
                }

                function selectEditorPrefix(prefix) {
                  selectedEditorPrefix = selectedEditorPrefix === prefix ? '' : prefix;
                  renderEditorPrefixChips();
                  renderEditorCategories();
                }

                function renderEditorCategories() {
                  var box = document.getElementById('editorCategories');
                  var filtered = getFilteredEditorCategories();
                  var visibleKeys = [];
                  for (var v = 0; v < editorCategoriesCache.length; v++) {
                    if (!editorCategoriesCache[v].isHidden && editorCategoriesCache[v].groupKey) {
                      visibleKeys.push(editorCategoriesCache[v].groupKey);
                    }
                  }
                  var html = '<div class="cat-item ' + (selectedEditorCategoryId === '' ? 'selected' : '') + '" onclick="selectEditorCategory(\'\')">' +
                    '<span class="cat-name">All Categories (' + filtered.length + ' shown)</span></div>';
                  for (var i = 0; i < filtered.length; i++) {
                    var c = filtered[i];
                    var gk = c.groupKey || ('cat:' + c.id);
                    var cls = 'cat-item' + (String(c.id) === String(selectedEditorCategoryId) ? ' selected' : '') + (c.isHidden ? ' hidden-item' : '');
                    var moveBtns = '';
                    if (!c.isHidden) {
                      moveBtns = '<button type="button" class="btn btn-sm" style="padding:3px 6px" title="Move up" onclick="event.stopPropagation();reorderEditorCategory(\'' + esc(gk) + '\',\'up\')">&uarr;</button>' +
                        '<button type="button" class="btn btn-sm" style="padding:3px 6px" title="Move down" onclick="event.stopPropagation();reorderEditorCategory(\'' + esc(gk) + '\',\'down\')">&darr;</button>';
                    }
                    html += '<div class="' + cls + '" onclick="selectEditorCategory(\'' + esc(c.id) + '\')">' +
                      '<span class="cat-name">' + esc(c.name) + ' (' + esc(c.channelCount) + ')</span>' +
                      '<div style="display:flex;gap:3px;flex:none">' + moveBtns +
                        '<button type="button" class="btn btn-sm" onclick="event.stopPropagation();toggleCategoryHidden(' + c.id + ',' + (!c.isHidden) + ')">' + (c.isHidden ? 'Show' : 'Hide') + '</button>' +
                      '</div></div>';
                  }
                  box.innerHTML = html;
                }

                function loadEditorCategories() {
                  var pid = document.getElementById('edProfileSelect').value;
                  if (!pid) return;
                  apiGet('/api/iptv/editor/categories?profileId=' + encodeURIComponent(pid)).then(function(d) {
                    editorCategoriesCache = (d && d.categories) || [];
                    editorPrefixesCache = (d && d.prefixes) || [];
                    renderEditorPrefixChips();
                    renderEditorCategories();
                  });
                }

                function reorderEditorCategory(groupKey, direction) {
                  var visibleKeys = [];
                  for (var i = 0; i < editorCategoriesCache.length; i++) {
                    if (!editorCategoriesCache[i].isHidden) {
                      visibleKeys.push(editorCategoriesCache[i].groupKey || ('cat:' + editorCategoriesCache[i].id));
                    }
                  }
                  apiPostJson('/api/iptv/editor/categories/reorder', {
                    groupKey: groupKey,
                    direction: direction,
                    visibleGroupKeys: visibleKeys
                  }).then(function() {
                    loadEditorCategories();
                  });
                }

                function bulkMatchingCategories(isHidden) {
                  var matched = getFilteredEditorCategories();
                  if (matched.length === 0) return;
                  var ids = matched.map(function(c) { return c.id; });
                  apiPostJson('/api/iptv/editor/categories/visibility', { categoryIds: ids, isHidden: isHidden }).then(function() {
                    loadEditorCategories();
                    showBanner('editorBanner', true, (isHidden ? 'Hid ' : 'Shown ') + ids.length + ' matching group(s).');
                  });
                }

                function selectEditorCategory(catId) {
                  selectedEditorCategoryId = catId;
                  editorPage = 0;
                  renderEditorCategories();
                  loadEditorChannels();
                }

                function toggleCategoryHidden(catId, isHidden) {
                  apiPostJson('/api/iptv/editor/categories/visibility', { categoryIds: [catId], isHidden: isHidden }).then(function() {
                    loadEditorCategories();
                  });
                }

                function bulkCategoryVisibility(isHidden) {
                  var pid = document.getElementById('edProfileSelect').value;
                  if (!pid) return;
                  apiPostJson('/api/iptv/editor/categories/visibility', { profileId: pid, applyAll: true, isHidden: isHidden }).then(function() {
                    loadEditorCategories();
                    showBanner('editorBanner', true, isHidden ? 'All categories hidden.' : 'All categories visible.');
                  });
                }

                // ---- CUSTOM PERSONAL GROUPS ----
                function loadCustomGroups() {
                  apiGet('/api/iptv/custom-groups').then(function(d) {
                    customGroupsCache = (d && d.groups) || [];
                    if (selectedCustomGroupId && !customGroupsCache.some(function(g) { return g.id === selectedCustomGroupId; })) {
                      selectedCustomGroupId = '';
                    }
                    if (!selectedCustomGroupId && customGroupsCache.length > 0) {
                      selectedCustomGroupId = customGroupsCache[0].id;
                    }
                    renderCustomGroups();
                    if (lastLoadedChannels.length > 0) renderEditorChannelsTable(lastLoadedChannels);
                  }).catch(function() {});
                }

                function selectCustomGroup(id) {
                  selectedCustomGroupId = id;
                  renderCustomGroups();
                  if (lastLoadedChannels.length > 0) renderEditorChannelsTable(lastLoadedChannels);
                }

                function renderCustomGroups() {
                  var box = document.getElementById('customGroupsList');
                  var detail = document.getElementById('activeCustomGroupDetail');
                  if (!box || !detail) return;
                  if (!customGroupsCache || customGroupsCache.length === 0) {
                    box.innerHTML = '<span class="chip muted">No custom groups yet. Create one above to collect channels from any category.</span>';
                    detail.style.display = 'none';
                    return;
                  }
                  var html = '';
                  var active = null;
                  for (var i = 0; i < customGroupsCache.length; i++) {
                    var g = customGroupsCache[i];
                    var isSel = g.id === selectedCustomGroupId;
                    if (isSel) active = g;
                    html += '<button type="button" class="btn btn-sm btn-chip' + (isSel ? ' selected' : '') + '" onclick="selectCustomGroup(\'' + esc(g.id) + '\')">' + esc(g.name) + ' (' + esc(g.channelCount || 0) + ')</button>';
                  }
                  box.innerHTML = html;
                  if (!active) {
                    detail.style.display = 'none';
                    return;
                  }
                  detail.style.display = 'block';
                  document.getElementById('renameCustomGroupInput').value = active.name;
                  document.getElementById('activeCustomGroupMeta').textContent = (active.channelCount || 0) + ' channel(s) — click "+ Group" in table below to add';
                  var chBox = document.getElementById('activeCustomGroupChannels');
                  var chs = active.channels || [];
                  if (chs.length === 0) {
                    chBox.innerHTML = '<span class="chip muted">Empty group — search channels below and click "+ Group".</span>';
                  } else {
                    var chHtml = '';
                    for (var c = 0; c < chs.length; c++) {
                      var ch = chs[c];
                      chHtml += '<span class="chip">' + esc(ch.name) + ' <button type="button" style="border:none;background:transparent;color:#FCA5A5;cursor:pointer;font-weight:700;padding:0 0 0 4px" onclick="toggleChannelInCustomGroup(' + ch.id + ',true)">&times;</button></span>';
                    }
                    chBox.innerHTML = chHtml;
                  }
                }

                function createCustomGroup() {
                  var inp = document.getElementById('newCustomGroupName');
                  var name = (inp.value || '').trim();
                  if (!name) {
                    showBanner('editorBanner', false, 'Enter a custom group name first.');
                    return;
                  }
                  apiPostJson('/api/iptv/custom-groups/create', { name: name }).then(function(res) {
                    if (res && res.ok) {
                      inp.value = '';
                      customGroupsCache = res.groups || [];
                      selectedCustomGroupId = res.groupId || '';
                      renderCustomGroups();
                      if (lastLoadedChannels.length > 0) renderEditorChannelsTable(lastLoadedChannels);
                      showBanner('editorBanner', true, 'Created custom group "' + esc(name) + '".');
                    }
                  });
                }

                function renameSelectedCustomGroup() {
                  if (!selectedCustomGroupId) return;
                  var name = (document.getElementById('renameCustomGroupInput').value || '').trim();
                  if (!name) return;
                  apiPostJson('/api/iptv/custom-groups/rename', { id: selectedCustomGroupId, name: name }).then(function(res) {
                    if (res && res.ok) {
                      customGroupsCache = res.groups || [];
                      renderCustomGroups();
                      showBanner('editorBanner', true, 'Renamed group to "' + esc(name) + '".');
                    }
                  });
                }

                function deleteSelectedCustomGroup() {
                  if (!selectedCustomGroupId) return;
                  apiPostJson('/api/iptv/custom-groups/delete', { id: selectedCustomGroupId }).then(function(res) {
                    if (res && res.ok) {
                      customGroupsCache = res.groups || [];
                      selectedCustomGroupId = customGroupsCache.length > 0 ? customGroupsCache[0].id : '';
                      renderCustomGroups();
                      if (lastLoadedChannels.length > 0) renderEditorChannelsTable(lastLoadedChannels);
                      showBanner('editorBanner', true, 'Deleted custom group.');
                    }
                  });
                }

                function getSelectedCustomGroupChannelSet() {
                  var set = {};
                  for (var i = 0; i < customGroupsCache.length; i++) {
                    if (customGroupsCache[i].id === selectedCustomGroupId) {
                      var ids = customGroupsCache[i].channelIds || [];
                      for (var j = 0; j < ids.length; j++) set[String(ids[j])] = true;
                      break;
                    }
                  }
                  return set;
                }

                function toggleChannelInCustomGroup(channelId, alreadyInGroup) {
                  if (!selectedCustomGroupId) {
                    showBanner('editorBanner', false, 'Create or select a custom group first.');
                    return;
                  }
                  apiPostJson('/api/iptv/custom-groups/channels', {
                    id: selectedCustomGroupId,
                    action: alreadyInGroup ? 'remove' : 'add',
                    channelId: channelId
                  }).then(function(res) {
                    if (res && res.ok) {
                      customGroupsCache = res.groups || [];
                      renderCustomGroups();
                      if (lastLoadedChannels.length > 0) renderEditorChannelsTable(lastLoadedChannels);
                    }
                  });
                }

                // ---- LINEUP JSON EXPORT / IMPORT ----
                function exportLineupJson() {
                  showBanner('editorBanner', true, 'Preparing lineup backup JSON...');
                  fetch('/api/iptv/lineup/export', { method: 'GET', credentials: 'same-origin' }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    if (!r.ok) throw new Error('Lineup export failed (HTTP ' + r.status + ').');
                    var disp = r.headers.get('Content-Disposition') || '';
                    var match = disp.match(/filename="?([^";]+)"?/i);
                    var filename = match ? match[1] : 'vigil-lineup.json';
                    return r.blob().then(function(blob) { return { blob: blob, filename: filename }; });
                  }).then(function(res) {
                    var url = URL.createObjectURL(res.blob);
                    var a = document.createElement('a');
                    a.href = url;
                    a.download = res.filename;
                    document.body.appendChild(a);
                    a.click();
                    document.body.removeChild(a);
                    setTimeout(function() { URL.revokeObjectURL(url); }, 1000);
                    showBanner('editorBanner', true, 'Exported <strong>' + esc(res.filename) + '</strong>.');
                  }).catch(function(err) {
                    showBanner('editorBanner', false, esc((err && err.message) || 'Lineup export failed.'));
                  });
                }

                function importLineupJson() {
                  var inp = document.getElementById('lineupImportFile');
                  var file = inp && inp.files && inp.files[0];
                  if (!file) return;
                  showBanner('editorBanner', true, 'Importing lineup JSON...');
                  file.text().then(function(rawText) {
                    return fetch('/api/iptv/lineup/import', {
                      method: 'POST',
                      credentials: 'same-origin',
                      headers: { 'Content-Type': 'application/json' },
                      body: rawText
                    });
                  }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    return r.json().then(function(d) { return { ok: r.ok, data: d }; });
                  }).then(function(res) {
                    inp.value = '';
                    if (res.ok && res.data && res.data.ok) {
                      var d = res.data;
                      customGroupsCache = d.groups || [];
                      renderCustomGroups();
                      loadEditorCategories();
                      loadEditorChannels();
                      showBanner('editorBanner', true,
                        'Lineup restored: ' + esc(d.customGroupsRestored) + ' custom group(s), ' +
                        esc(d.hiddenCategoriesApplied) + ' hidden group(s), ' +
                        esc(d.pinnedCategoriesRestored) + ' pinned group(s), ' +
                        esc(d.favoritesRestored) + ' favorite(s).');
                    } else {
                      showBanner('editorBanner', false, esc((res.data && res.data.error) || 'Invalid lineup JSON.'));
                    }
                  }).catch(function(err) {
                    inp.value = '';
                    showBanner('editorBanner', false, esc((err && err.message) || 'Lineup import failed.'));
                  });
                }

                function saveEditorOffset() {
                  var pid = document.getElementById('edProfileSelect').value;
                  var hrs = parseFloat(document.getElementById('edOffsetHours').value || '0');
                  var mins = Math.round((isNaN(hrs) ? 0 : hrs) * 60);
                  apiPostJson('/api/iptv/editor/epg-offset', { profileId: pid, offsetMinutes: mins }).then(function(res) {
                    showBanner('editorBanner', !!res.ok, res.ok ? 'EPG offset saved. Re-sync profile to shift stored guide rows.' : esc(res.error || 'Failed.'));
                    loadProfiles();
                  });
                }

                function scheduleChannelReload() {
                  clearTimeout(editorSearchTimer);
                  editorPage = 0;
                  editorSearchTimer = setTimeout(loadEditorChannels, 220);
                }

                function renderEditorChannelsTable(rows) {
                  var body = document.getElementById('editorChannelsBody');
                  if (!rows || rows.length === 0) {
                    body.innerHTML = '<tr><td colspan="6" style="color:#94A3B8">No channels match your filter.</td></tr>';
                    return;
                  }
                  var groupSet = getSelectedCustomGroupChannelSet();
                  var html = '';
                  for (var i = 0; i < rows.length; i++) {
                    var ch = rows[i];
                    var effNum = ch.customNumber != null ? ch.customNumber : (ch.channelNumber != null ? ch.channelNumber : '');
                    var effName = ch.customName || ch.name || '';
                    var effEpg = ch.customEpgChannelId || ch.epgChannelId || '';
                    var inGroup = !!groupSet[String(ch.id)];
                    var grpBtn = selectedCustomGroupId
                      ? '<button type="button" class="btn btn-sm ' + (inGroup ? 'btn-accent' : '') + '" onclick="toggleChannelInCustomGroup(' + ch.id + ',' + inGroup + ')">' + (inGroup ? '&#10003; In Group' : '+ Group') + '</button>'
                      : '<span style="font-size:11px;color:#64748B">&mdash;</span>';
                    html += '<tr class="' + (ch.isHidden ? 'hidden-row' : '') + '">' +
                      '<td><input type="number" id="chNum_' + ch.id + '" value="' + esc(effNum) + '" placeholder="#" /></td>' +
                      '<td><input type="text" id="chName_' + ch.id + '" value="' + esc(effName) + '" /></td>' +
                      '<td><input type="text" id="chEpg_' + ch.id + '" value="' + esc(effEpg) + '" placeholder="tvg-id" /></td>' +
                      '<td>' + grpBtn + '</td>' +
                      '<td><input type="checkbox" id="chVis_' + ch.id + '" ' + (!ch.isHidden ? 'checked' : '') + ' style="width:18px;height:18px" /></td>' +
                      '<td><button type="button" class="btn btn-sm btn-primary" onclick="saveChannelRow(' + ch.id + ')">Save</button></td>' +
                    '</tr>';
                  }
                  body.innerHTML = html;
                }

                function loadEditorChannels() {
                  var pid = document.getElementById('edProfileSelect').value;
                  if (!pid) return;
                  var q = document.getElementById('edSearchInput').value.trim();
                  var url = '/api/iptv/editor/channels?profileId=' + encodeURIComponent(pid) +
                    '&categoryId=' + encodeURIComponent(selectedEditorCategoryId) +
                    '&q=' + encodeURIComponent(q) +
                    '&page=' + editorPage + '&pageSize=50';
                  apiGet(url).then(function(d) {
                    var rows = (d && d.channels) || [];
                    lastLoadedChannels = rows;
                    loadedChannelIds = rows.map(function(r) { return r.id; });
                    document.getElementById('editorChannelCount').textContent = '(' + (d.total || 0) + ' total)';
                    renderEditorChannelsTable(rows);
                    var totalPages = Math.max(1, Math.ceil((d.total || 0) / 50));
                    var pager = '';
                    if (editorPage > 0) pager += '<button type="button" class="btn btn-sm" onclick="editorPage--;loadEditorChannels()">&larr; Prev</button>';
                    pager += '<span style="font-size:12px;color:#94A3B8">Page ' + (editorPage + 1) + ' / ' + totalPages + '</span>';
                    if (editorPage + 1 < totalPages) pager += '<button type="button" class="btn btn-sm" onclick="editorPage++;loadEditorChannels()">Next &rarr;</button>';
                    document.getElementById('editorPager').innerHTML = pager;
                  });
                }

                function saveChannelRow(id) {
                  var numRaw = document.getElementById('chNum_' + id).value.trim();
                  var payload = {
                    channelId: id,
                    customName: document.getElementById('chName_' + id).value.trim(),
                    customNumber: numRaw === '' ? null : parseInt(numRaw, 10),
                    customEpgChannelId: document.getElementById('chEpg_' + id).value.trim(),
                    isHidden: !document.getElementById('chVis_' + id).checked
                  };
                  apiPostJson('/api/iptv/editor/channel', payload).then(function(res) {
                    if (res.ok) {
                      showBanner('editorBanner', true, 'Channel edit saved live to TV.');
                      loadEditorChannels();
                    } else {
                      showBanner('editorBanner', false, esc(res.error || 'Failed to save channel.'));
                    }
                  });
                }

                function bulkVisibleChannels(isHidden) {
                  if (loadedChannelIds.length === 0) return;
                  apiPostJson('/api/iptv/editor/channels/bulk', { channelIds: loadedChannelIds, isHidden: isHidden }).then(function() {
                    loadEditorChannels();
                    showBanner('editorBanner', true, (isHidden ? 'Hid ' : 'Shown ') + loadedChannelIds.length + ' listed channel(s).');
                  });
                }

                // ---- TAB 5: PLAYBACK ----
                function applyPlaybackChips(d) {
                  highlightChips('[data-fmt]', 'data-fmt', d.liveStreamFormat);
                  highlightChips('[data-rec]', 'data-rec', String(d.autoReconnectLive));
                  highlightChips('[data-sub]', 'data-sub', d.subtitleScale);
                  highlightChips('[data-skip]', 'data-skip', d.skipIntroMode || 'BUTTON');
                  highlightChips('[data-next]', 'data-next', d.autoPlayNextMode || 'AUTO_COUNTDOWN');
                  highlightChips('[data-smart]', 'data-smart', String(d.smartPlayEnabled !== false));
                  highlightChips('[data-qual]', 'data-qual', d.preferredQuality || 'UHD_4K_HDR');
                  highlightChips('[data-cap]', 'data-cap', String(d.maxFileSizeGb != null ? d.maxFileSizeGb : 25));
                  highlightChips('[data-cam]', 'data-cam', String(d.excludeCamRips !== false));
                }

                function loadPlayback() {
                  apiGet('/api/playback').then(function(d) {
                    if (!d || !d.ok) return;
                    applyPlaybackChips(d);
                  }).catch(function() {});
                }

                function highlightChips(selector, attr, activeValue) {
                  var els = document.querySelectorAll(selector);
                  for (var i = 0; i < els.length; i++) {
                    els[i].classList.toggle('selected', els[i].getAttribute(attr) === activeValue);
                  }
                }

                function savePlayback(patch) {
                  apiPostJson('/api/playback', patch).then(function(d) {
                    if (d && d.ok) {
                      applyPlaybackChips(d);
                      showBanner('playbackBanner', true, 'Playback preference saved to TV.');
                    }
                  });
                }

                // ---- TAB 6: BACKUP & RESTORE ----
                function backupAuthHeaders(extra) {
                  var h = extra ? Object.assign({}, extra) : {};
                  if (SESSION_TOKEN) h['X-Session-Token'] = SESSION_TOKEN;
                  return h;
                }

                function downloadBackup() {
                  var includeSecrets = !!document.getElementById('backupIncludeSecrets').checked;
                  showBanner('backupExportBanner', true, 'Preparing backup JSON...');
                  fetch('/api/backup/export?includeSecrets=' + (includeSecrets ? 'true' : 'false'), {
                    method: 'GET',
                    credentials: 'same-origin',
                    headers: backupAuthHeaders()
                  }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    if (!r.ok) {
                      return r.json().then(function(d) {
                        throw new Error((d && d.error) || ('Export failed (HTTP ' + r.status + ').'));
                      });
                    }
                    var disp = r.headers.get('Content-Disposition') || '';
                    var match = disp.match(/filename="?([^";]+)"?/i);
                    var filename = match ? match[1] : 'vigil-backup.json';
                    return r.blob().then(function(blob) { return { blob: blob, filename: filename }; });
                  }).then(function(res) {
                    var url = URL.createObjectURL(res.blob);
                    var a = document.createElement('a');
                    a.href = url;
                    a.download = res.filename;
                    document.body.appendChild(a);
                    a.click();
                    document.body.removeChild(a);
                    setTimeout(function() { URL.revokeObjectURL(url); }, 1000);
                    showBanner('backupExportBanner', true, 'Downloaded <strong>' + esc(res.filename) + '</strong>' + (includeSecrets ? ' (includes API keys &amp; passwords).' : ' (secrets redacted).'));
                  }).catch(function(err) {
                    showBanner('backupExportBanner', false, esc((err && err.message) || 'Backup export failed.'));
                  });
                }

                function restoreBackup() {
                  var input = document.getElementById('backupFileInput');
                  var file = input && input.files && input.files[0];
                  if (!file) {
                    showBanner('backupImportBanner', false, 'Choose a .json backup file first.');
                    return;
                  }
                  showBanner('backupImportBanner', true, 'Validating and restoring backup...');
                  file.text().then(function(rawText) {
                    return fetch('/api/backup/import', {
                      method: 'POST',
                      credentials: 'same-origin',
                      headers: backupAuthHeaders({ 'Content-Type': 'application/json' }),
                      body: rawText
                    });
                  }).then(function(r) {
                    if (r.status === 401) { window.location.replace('/'); throw new Error('Unauthorized'); }
                    return r.json().then(function(d) { return { ok: r.ok, data: d }; });
                  }).then(function(res) {
                    if (res.ok && res.data && res.data.ok) {
                      var d = res.data;
                      showBanner('backupImportBanner', true,
                        'Restore complete: ' + esc(d.profilesRestored) + ' profile(s), ' +
                        esc(d.addonsRestored) + ' add-on(s), ' +
                        esc(d.favoritesRestored) + ' favorite(s), ' +
                        esc(d.watchedRestored) + ' watched item(s), ' +
                        esc(d.channelOverridesRestored) + ' channel override(s).');
                      input.value = '';
                      loadAccounts();
                      loadAddons();
                      loadProfiles();
                      loadPlayback();
                    } else {
                      showBanner('backupImportBanner', false, esc((res.data && res.data.error) || 'Invalid backup file.'));
                    }
                  }).catch(function(err) {
                    showBanner('backupImportBanner', false, esc((err && err.message) || 'Restore failed.'));
                  });
                }

                function finishPairing() {
                  apiPostJson('/api/finish', {}).then(function() {
                    document.getElementById('appRoot').innerHTML =
                      '<div class="card" style="max-width:520px;margin:48px auto;border-color:#22C55E">' +
                        '<h1 style="color:#22C55E;margin:0 0 8px">Pairing Complete</h1>' +
                        '<p>Your Vigil settings are saved on the TV and this local companion session is now closed. You may close this browser tab.</p>' +
                      '</div>';
                  });
                }

                toggleProfileModeFields();
                switchTab(INITIAL_TAB);
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
