package com.randomware.palmwebosemulator.core.apps

import org.json.JSONArray
import org.json.JSONObject

data class CustomWebOsApp(
    val id: String,
    val appId: String,
    val title: String,
    val version: String,
    val vendor: String,
    val iconColorHex: Long,
    val iconGlyph: String,
    val htmlContent: String,
    val isBuiltInSample: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("appId", appId)
        .put("title", title)
        .put("version", version)
        .put("vendor", vendor)
        .put("iconColorHex", iconColorHex)
        .put("iconGlyph", iconGlyph)
        .put("htmlContent", htmlContent)
        .put("isBuiltInSample", isBuiltInSample)

    companion object {
        fun fromJson(obj: JSONObject): CustomWebOsApp = CustomWebOsApp(
            id = obj.getString("id"),
            appId = obj.optString("appId", "com.custom.webapp"),
            title = obj.optString("title", "Custom webOS App"),
            version = obj.optString("version", "1.0.0"),
            vendor = obj.optString("vendor", "Homebrew"),
            iconColorHex = obj.optLong("iconColorHex", 0xFF39A0ED),
            iconGlyph = obj.optString("iconGlyph", "W"),
            htmlContent = obj.optString("htmlContent", defaultTemplateHtml("Custom App")),
            isBuiltInSample = obj.optBoolean("isBuiltInSample", false),
        )

        fun listToJson(apps: List<CustomWebOsApp>): String {
            val arr = JSONArray()
            apps.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(json: String): List<CustomWebOsApp> {
            val arr = JSONArray(json)
            return buildList {
                for (i in 0 until arr.length()) {
                    add(fromJson(arr.getJSONObject(i)))
                }
            }
        }

        /**
         * Injects authentic pre-LG webOS JS APIs (`PalmSystem`, `Mojo.Service.Request`,
         * and `enyo.PalmService`) wired directly to the Kotlin LunaServiceBus via `PALMulatorBridge`.
         */
        fun buildInjectedHtml(app: CustomWebOsApp, profileName: String, deviceModel: String): String {
            val bridgeShim = """
                <script>
                (function() {
                  window.__webosProfile = ${JSONObject.quote(profileName)};
                  window.__webosDevice = ${JSONObject.quote(deviceModel)};
                  window.PalmSystem = {
                    version: ${JSONObject.quote(profileName)},
                    deviceInfo: JSON.stringify({
                      modelName: ${JSONObject.quote(deviceModel)},
                      platformVersion: ${JSONObject.quote(profileName)},
                      screenWidth: window.innerWidth,
                      screenHeight: window.innerHeight
                    }),
                    stageReady: function() {},
                    addBannerMessage: function(msg) {
                      if (window.PALMulatorBridge) {
                        window.PALMulatorBridge.addBanner(${JSONObject.quote(app.title)}, String(msg || ''));
                      }
                    },
                    serviceCall: function(uri, params) {
                      if (!window.PALMulatorBridge) return '{"returnValue":false}';
                      var payload = typeof params === 'string' ? params : JSON.stringify(params || {});
                      return window.PALMulatorBridge.lunaCall(String(uri), payload, ${JSONObject.quote(app.appId)});
                    }
                  };
                  window.Mojo = window.Mojo || {};
                  window.Mojo.Service = window.Mojo.Service || {};
                  window.Mojo.Service.Request = function(url, options) {
                    options = options || {};
                    var method = options.method || '';
                    var fullUri = url.replace(/\/+$/, '') + (method ? '/' + method.replace(/^\/+/, '') : '');
                    try {
                      var raw = window.PalmSystem.serviceCall(fullUri, options.parameters || {});
                      var parsed = JSON.parse(raw);
                      if (parsed.returnValue !== false && typeof options.onSuccess === 'function') {
                        setTimeout(function() { options.onSuccess(parsed); }, 10);
                      } else if (parsed.returnValue === false && typeof options.onFailure === 'function') {
                        setTimeout(function() { options.onFailure(parsed); }, 10);
                      }
                    } catch (e) {
                      if (typeof options.onFailure === 'function') {
                        options.onFailure({ returnValue: false, errorText: String(e) });
                      }
                    }
                  };
                  window.enyo = window.enyo || {};
                  window.enyo.PalmService = function(config) {
                    this.call = function(params, callbacks) {
                      return new window.Mojo.Service.Request(config.service, {
                        method: config.method || '',
                        parameters: params || {},
                        onSuccess: callbacks && callbacks.onSuccess,
                        onFailure: callbacks && callbacks.onFailure
                      });
                    };
                  };
                })();
                </script>
            """.trimIndent()

            val headIdx = app.htmlContent.indexOf("<head>", ignoreCase = true)
            return if (headIdx >= 0) {
                val insertPos = headIdx + "<head>".length
                app.htmlContent.substring(0, insertPos) + "\n$bridgeShim" + app.htmlContent.substring(insertPos)
            } else {
                """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  $bridgeShim
                </head>
                <body>
                  ${app.htmlContent}
                </body>
                </html>
                """.trimIndent()
            }
        }

        fun defaultTemplateHtml(title: String): String = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                body { margin: 0; font-family: sans-serif; background: #161b22; color: #eef4fa; padding: 16px; }
                .header { background: linear-gradient(#3b434d, #222830); padding: 12px 14px; border-radius: 10px; border: 1px solid #4a5565; margin-bottom: 14px; }
                .card { background: #212832; border: 1px solid #354150; border-radius: 10px; padding: 12px; margin-bottom: 12px; }
                button { background: linear-gradient(#4ca9df, #2374a8); color: #fff; border: none; border-radius: 8px; padding: 10px 14px; font-weight: bold; margin-right: 8px; margin-top: 6px; }
                pre { background: #0d1117; padding: 10px; border-radius: 8px; overflow-x: auto; font-size: 12px; color: #7ee787; }
              </style>
            </head>
            <body>
              <div class="header">
                <h2 style="margin:0;">$title</h2>
                <small id="meta"></small>
              </div>
              <div class="card">
                <p>Call live Luna Bus services from JavaScript using <code>Mojo.Service.Request</code>:</p>
                <button onclick="checkPower()">Query Power</button>
                <button onclick="checkWan()">Query Radio</button>
                <button onclick="sendBanner()">Show Banner</button>
                <pre id="out">Tap a button to invoke luna://com.palm.*</pre>
              </div>
              <script>
                document.getElementById('meta').textContent = window.__webosProfile + ' • ' + window.__webosDevice;
                function checkPower() {
                  new Mojo.Service.Request('luna://com.palm.power', {
                    method: 'batteryStatus',
                    onSuccess: function(r) { document.getElementById('out').textContent = JSON.stringify(r, null, 2); }
                  });
                }
                function checkWan() {
                  new Mojo.Service.Request('luna://com.palm.wan', {
                    method: 'status',
                    onSuccess: function(r) { document.getElementById('out').textContent = JSON.stringify(r, null, 2); }
                  });
                }
                function sendBanner() {
                  PalmSystem.addBannerMessage('Hello from $title on ' + window.__webosProfile + '!');
                }
              </script>
            </body>
            </html>
        """.trimIndent()

        fun defaultSampleApps(): List<CustomWebOsApp> = listOf(
            CustomWebOsApp(
                id = "sample_memos",
                appId = "com.palm.app.notes",
                title = "Mojo Memos",
                version = "1.4.5",
                vendor = "Palm, Inc.",
                iconColorHex = 0xFFE6B800,
                iconGlyph = "M",
                isBuiltInSample = true,
                htmlContent = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <style>
                        body { margin: 0; font-family: Georgia, serif; background: #fbf1a9; color: #3a2e0b; min-height: 100vh; }
                        .bar { background: linear-gradient(#6b5324, #443211); color: #fff4c2; padding: 12px 16px; display:flex; justify-content:space-between; align-items:center; font-family: sans-serif; }
                        .bar button { background:#d4a017; color:#1f1600; border:none; border-radius:6px; padding:6px 12px; font-weight:bold; }
                        textarea { width:100%; box-sizing:border-box; min-height:240px; border:none; background:repeating-linear-gradient(#fbf1a9, #fbf1a9 29px, #d9c96f 30px); padding:14px 16px; font-size:16px; line-height:30px; color:#2f2406; outline:none; }
                        .note-list { padding: 10px 14px; font-family: sans-serif; }
                        .note-item { background: rgba(255,255,255,0.55); border-left: 4px solid #c28e0e; padding: 8px 10px; border-radius: 6px; margin-bottom: 8px; font-size: 13px; }
                      </style>
                    </head>
                    <body>
                      <div class="bar">
                        <strong>Mojo Memos</strong>
                        <button onclick="saveMemo()">Save Note</button>
                      </div>
                      <textarea id="pad" placeholder="Write a Palm webOS memo..."></textarea>
                      <div class="note-list" id="notes"></div>
                      <script>
                        var key = 'palmulator_memos_v1';
                        var saved = JSON.parse(localStorage.getItem(key) || '["Welcome to Palm webOS Mojo Memos! Tap Save Note to trigger a webOS banner."]');
                        function render() {
                          var el = document.getElementById('notes');
                          el.innerHTML = saved.map(function(n, i) {
                            return '<div class="note-item">' + n.replace(/</g,'&lt;') + '</div>';
                          }).join('');
                        }
                        function saveMemo() {
                          var txt = document.getElementById('pad').value.trim();
                          if (!txt) return;
                          saved.unshift(txt);
                          localStorage.setItem(key, JSON.stringify(saved.slice(0, 12)));
                          document.getElementById('pad').value = '';
                          render();
                          PalmSystem.addBannerMessage('Memo saved (' + saved.length + ' total)');
                        }
                        render();
                      </script>
                    </body>
                    </html>
                """.trimIndent(),
            ),
            CustomWebOsApp(
                id = "sample_telemetry",
                appId = "com.hp.app.telemetry",
                title = "System Telemetry",
                version = "3.0.5",
                vendor = "HP webOS Labs",
                iconColorHex = 0xFF0096D6,
                iconGlyph = "T",
                isBuiltInSample = true,
                htmlContent = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <style>
                        body { margin:0; background:#0d1721; color:#e6f4ff; font-family: sans-serif; padding: 14px; }
                        .panel { background:#142433; border:1px solid #26425b; border-radius:12px; padding:12px; margin-bottom:12px; }
                        .row { display:flex; justify-content:space-between; padding:6px 0; border-bottom:1px solid #1e354a; font-size:13px; }
                        .row:last-child { border-bottom:none; }
                        .val { color:#4cc9f0; font-weight:bold; }
                        button { width:100%; padding:10px; border:none; border-radius:8px; background:#0096d6; color:#fff; font-weight:bold; font-size:14px; }
                      </style>
                    </head>
                    <body>
                      <h3 style="margin:0 0 10px 0;">Luna Bus Live Telemetry</h3>
                      <div class="panel" id="powerBox">Loading powerd...</div>
                      <div class="panel" id="wanBox">Loading WAN radio...</div>
                      <button onclick="refresh()">Refresh via Mojo.Service.Request</button>
                      <script>
                        function renderObj(title, obj) {
                          var html = '<div style="font-weight:bold;margin-bottom:6px;color:#90e0ef;">' + title + '</div>';
                          Object.keys(obj).forEach(function(k) {
                            html += '<div class="row"><span>' + k + '</span><span class="val">' + obj[k] + '</span></div>';
                          });
                          return html;
                        }
                        function refresh() {
                          new Mojo.Service.Request('luna://com.palm.power', {
                            method: 'batteryStatus',
                            onSuccess: function(r) { document.getElementById('powerBox').innerHTML = renderObj('luna://com.palm.power/batteryStatus', r); }
                          });
                          new Mojo.Service.Request('luna://com.palm.wan', {
                            method: 'status',
                            onSuccess: function(r) { document.getElementById('wanBox').innerHTML = renderObj('luna://com.palm.wan/status', r); }
                          });
                        }
                        refresh();
                        setInterval(refresh, 3000);
                      </script>
                    </body>
                    </html>
                """.trimIndent(),
            ),
            CustomWebOsApp(
                id = "sample_enyo_sandbox",
                appId = "org.openwebos.sandbox",
                title = "Enyo JS Sandbox",
                version = "1.0.0",
                vendor = "Open webOS",
                iconColorHex = 0xFF00C2A8,
                iconGlyph = "E",
                isBuiltInSample = true,
                htmlContent = defaultTemplateHtml("Enyo JS Sandbox"),
            ),
        )
    }
}
