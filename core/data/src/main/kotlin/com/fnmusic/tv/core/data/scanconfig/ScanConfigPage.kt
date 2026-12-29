package com.fnmusic.tv.core.data.scanconfig

/**
 * 扫码配置页：完全内嵌，不加载任何外部资源。
 * 配置密钥通过 URL fragment 传递，页面把密钥放进 X-Config-Key 头访问 /api。
 */
internal val SCAN_CONFIG_PAGE_HTML: String = """
    <!DOCTYPE html>
    <html lang="zh-CN">
    <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <title>飞牛音乐 · 手机配置</title>
    <style>
    :root{color-scheme:dark}
    *{box-sizing:border-box}
    body{margin:0;min-height:100vh;background:#0f1312;color:#eef2f0;font:15px/1.55 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"PingFang SC","Microsoft YaHei",sans-serif;padding:22px 18px 40px}
    .card{max-width:480px;margin:0 auto}
    h1{font-size:22px;margin:0 0 4px}
    .sub{color:#98a5a1;font-size:13px;margin:0 0 14px}
    .status{margin:0 0 14px;padding:10px 14px;border-radius:12px;background:#171d1c;border:1px solid #2a3331;font-size:13px;min-height:18px;color:#e0a53a}
    .status.ok{color:#4fbf9f;border-color:#2f554b}
    .status.warn{color:#e0a53a}
    .group{background:#161c1b;border:1px solid #2a3331;border-radius:14px;padding:14px 16px 16px;margin:12px 0}
    h2{font-size:15px;margin:0 0 10px;color:#eef2f0;display:flex;align-items:center;gap:8px}
    h2::before{content:"";width:3px;height:15px;border-radius:2px;background:#e2725b;flex:0 0 auto}
    .label{font-size:13px;color:#dfe7e4;margin:14px 0 7px;font-weight:600}
    .label:first-of-type{margin-top:4px}
    .seg{display:flex;flex-wrap:wrap;gap:8px}
    .seg button{flex:0 0 auto;min-width:72px;height:38px;padding:0 14px;border-radius:19px;border:1px solid #333e3b;background:#1c2422;color:#d2dbd8;font-size:14px}
    .seg button.on{border-color:#e2725b;background:#3a2723;color:#ffffff;font-weight:600}
    .sortlist{display:flex;flex-direction:column;gap:6px}
    .sortrow{display:flex;align-items:center;gap:6px;padding:5px 6px;border-radius:10px;border:1px solid #333e3b;background:#1c2422}
    .sortrow.on{border-color:#4fbf9f}
    .sortrow.off{opacity:.6}
    .sortrow .toggle{flex:1;text-align:left;height:34px;padding:0 8px;border:0;border-radius:8px;background:transparent;color:#d2dbd8;font-size:14px}
    .sortrow.on .toggle{color:#ffffff;font-weight:600}
    .sortrow .toggle::before{content:"○ ";color:#8b9794}
    .sortrow.on .toggle::before{content:"● ";color:#4fbf9f}
    .sortrow .move{width:34px;height:34px;border-radius:8px;border:1px solid #333e3b;background:#252e2f;color:#d2dbd8;font-size:14px}
    .sortrow .move:disabled{opacity:.3}
    .hint{font-size:12px;color:#9aa7a3;margin:7px 0 0;line-height:1.6}
    .file{display:block;margin:12px 0 0;font-size:13px;color:#aab6b2}
    input[type=file]{display:block;width:100%;margin-top:6px;padding:10px;border-radius:10px;border:1px dashed #394541;background:#141918;color:#cfd8d5;font-size:13px}
    .field{display:block;font-size:13px;color:#aab6b2;margin:12px 0 0}
    input[type=url]{width:100%;height:44px;margin-top:6px;padding:0 12px;border-radius:10px;border:1px solid #333e3b;background:#1c2422;color:#eef2f0;font-size:15px;outline:none;appearance:none}
    input[type=url]:focus{border-color:#e2725b}
    .range-row{display:flex;align-items:center;gap:12px;margin-top:6px}
    .range-row input[type=range]{flex:1;accent-color:#e2725b;height:32px;margin:0}
    #opacityValue{min-width:46px;text-align:right;font-size:14px;color:#eef2f0;font-weight:600}
    .row{display:flex;gap:8px;margin-top:10px}
    .row button{flex:1;height:42px;border-radius:21px;border:0;font-size:14px;font-weight:600;background:#e2725b;color:#ffffff}
    .row button.ghost{background:#252e2f;color:#d2dbd8;border:1px solid #333e3b}
    button.primary{display:block;width:100%;height:48px;margin-top:18px;border:0;border-radius:24px;background:#4fbf9f;color:#0f1312;font-size:16px;font-weight:700}
    button:disabled{opacity:.5}
    </style>
    </head>
    <body>
    <div class="card">
    <h1>飞牛音乐</h1>
    <p class="sub">在手机上调整播放外观与音频频谱，保存后电视端立即生效。</p>
    <p class="status" id="status">正在连接电视…</p>

    <div class="group">
    <h2>外观主题</h2>
    <p class="label">主题模式</p>
    <div class="seg" id="appThemes"></div>
    <p class="hint">「跟随系统」随电视系统昼夜自动切换；也可固定白天或黑夜。</p>
    </div>

    <div class="group">
    <h2>播放与频谱</h2>
    <p class="label">播放界面</p>
    <div class="seg" id="styles"></div>
    <p class="label">音频频谱</p>
    <div class="seg" id="spectra"></div>
    <p class="label">频谱色彩</p>
    <div class="seg" id="spectrumColors"></div>
    <p class="label">频谱透明度</p>
    <div class="range-row">
    <input id="spectrumOpacity" type="range" min="20" max="100" step="20" value="80">
    <span id="opacityValue">80%</span>
    </div>
    <p class="label">频谱柱粗细</p>
    <div class="seg" id="spectrumBarWidths"></div>
    <p class="hint">频谱固定在播放页底部，随音乐实时变化；动态彩色按频段与能量显示，选「关闭」即可隐藏。</p>
    </div>

    <div class="group">
    <h2>歌词外观</h2>
    <p class="label">全屏歌词字号</p>
    <div class="seg" id="sizes"></div>
    <p class="label">全屏歌词字体</p>
    <div class="seg" id="families"></div>
    <p class="label">字体应用范围</p>
    <div class="seg" id="fontScopes"></div>
    <p class="hint">「仅歌词」只改变歌词字体；「全应用」同步应用到整个 APP 界面。</p>
    <p class="hint" id="fontStatus">未上传自定义字体</p>
    <label class="file">选择本地字体文件（.ttf / .otf，最大 12 MB）
    <input id="fontFile" type="file" accept=".ttf,.otf,font/ttf,font/otf,application/x-font-ttf,application/x-font-opentype,application/octet-stream">
    </label>
    <div class="row">
    <button id="fontUpload" class="ghost">上传并启用</button>
    <button id="fontClear" class="ghost">清除自定义字体</button>
    </div>
    </div>

    <div class="group">
    <h2>动态背景</h2>
    <p class="label">背景选源</p>
    <div class="seg" id="policies"></div>
    <p class="hint">“随机”在每次进入全屏歌词或切歌时，于封面与动态背景之间随机二选一。</p>
    <label class="field">背景地址
    <input id="bgUrl" type="url" inputmode="url" placeholder="https://example.com/bg.gif 或 bg.mp4">
    </label>
    <div class="row">
    <button id="bgApply">应用地址</button>
    <button id="bgUrlClear" class="ghost">清除地址</button>
    </div>
    <label class="file">上传图片或视频（图片最大 24 MB，视频最大 64 MB）
    <input id="bgFile" type="file" accept="image/*,video/mp4,video/webm,video/quicktime,.mp4,.mov,.webm,.mkv">
    </label>
    <div class="row">
    <button id="bgUpload" class="ghost">上传背景</button>
    <button id="bgClear" class="ghost">清除本地背景</button>
    </div>
    <p class="hint" id="bgStatus">未设置动态背景</p>
    <p class="hint">图片与视频共用同一个背景位；地址按扩展名判断类型，上传按文件头判断。</p>
    </div>

    <div class="group">
    <h2>首页显示</h2>
    <p class="hint">点击名称显示或隐藏，用 ↑ ↓ 调整顺序；内容栏目至少保留一个。</p>
    <p class="label">入口卡片</p>
    <div class="sortlist" id="homeEntries"></div>
    <p class="label">内容栏目</p>
    <div class="sortlist" id="homeSections"></div>
    </div>

    <div class="group">
    <h2>其他</h2>
    <div class="row">
    <button id="recentClear" class="ghost">清除最近在听</button>
    </div>
    <p class="hint">首页第一张卡展示当前歌曲；清除后会停播并清掉续播进度，卡片回落到无当前播放的形态。</p>
    </div>

    <button id="done" class="primary">完成并停止服务</button>
    <p class="hint">离开本页或关闭浏览器后电视端会立即停止服务；链接最长 5 分钟有效，且只对同一局域网开放。</p>
    </div>
    <script>
    (function () {
      "use strict";
      var KEY = location.hash.replace(/^#/, "");
      var statusLine = document.getElementById("status");
      var fontStatus = document.getElementById("fontStatus");
      var bgUrlInput = document.getElementById("bgUrl");
      var bgStatus = document.getElementById("bgStatus");
      var opacityInput = document.getElementById("spectrumOpacity");
      var opacityValue = document.getElementById("opacityValue");
      var timer = null;
      var remaining = 0;
      var state = null;

      var THEMES = [["System", "跟随系统"], ["Light", "白天"], ["Dark", "黑夜"]];
      var STYLES = [["Cover", "CD 转盘"], ["Poster", "大海报"], ["Lyrics", "全屏歌词"]];
      var SPECTRA = [["Off", "关闭"], ["Bars", "律动柱"], ["Dots", "点阵"], ["Wave", "流动波"], ["Radial", "环形光环"]];
      var SPECTRUM_COLORS = [["Theme", "主题色"], ["Dynamic", "动态彩色"]];
      var SPECTRUM_BAR_WIDTHS = [["Thin", "细"], ["Medium", "标准"], ["Thick", "粗"]];
      var SIZES = [["Small", "小"], ["Medium", "标准"], ["Large", "大"], ["ExtraLarge", "特大"]];
      var FAMILIES = [["System", "系统默认"], ["Sans", "思源黑体"], ["Serif", "思源宋体"], ["Custom", "自定义"]];
      var FONT_SCOPES = [["Lyrics", "仅歌词"], ["WholeApp", "全应用"]];
      var POLICIES = [["CoverFirst", "封面优先"], ["AlwaysBackground", "强制背景"], ["Random", "随机"]];
      var ENTRIES = [["RecentListening", "最近在听"], ["Roam", "漫游"], ["Favorites", "收藏"], ["RecentPlayed", "最近播放"], ["Playlists", "我的歌单"]];
      var SECTIONS = [["RecentPlayed", "最近播放"], ["RecentAddedTracks", "最近添加歌曲"], ["RecentAddedAlbums", "最近添加专辑"], ["MyPlaylists", "我的歌单"]];

      function setStatus(text, kind) {
        statusLine.textContent = text;
        statusLine.setAttribute("class", kind === "ok" ? "status ok" : (kind === "warn" ? "status warn" : "status"));
      }

      function errorText(code) {
        switch (code) {
          case "unsupported_font": return "字体格式不受支持，请选择有效的 TTF / OTF 文件。";
          case "invalid_font": return "字体无法加载，文件可能已损坏。";
          case "unsupported_background": return "文件不是受支持的图片或视频。";
          case "payload_too_large": return "文件超过大小限制。";
          case "custom_font_missing": return "请先上传可用的自定义字体。";
          case "home_sections_required": return "三个内容栏目至少保留一个。";
          case "invalid_payload": return "请求内容无效，请重试。";
          case "unauthorized": return "链接已失效，请在电视上重新打开。";
          case "too_many_attempts": return "尝试次数过多，电视端服务已停止。";
          case "expired": return "链接已过期，请在电视上重新打开。";
          case "io_error": return "电视端写入文件失败，请重试。";
          case "internal_error": return "电视端处理失败，请重试。";
          default: return "操作失败，请重试。";
        }
      }

      function api(path, options) {
        var settings = options || {};
        var headers = settings.headers || {};
        headers["X-Config-Key"] = KEY;
        settings.headers = headers;
        settings.cache = "no-store";
        return fetch(path, settings).then(function (response) {
          return response.text().then(function (text) {
            var data = null;
            try { data = text ? JSON.parse(text) : null; } catch (error) { data = null; }
            if (!response.ok || !data || data.ok !== true) {
              var code = data && data.error ? data.error : "http_" + response.status;
              throw new Error(code);
            }
            return data;
          });
        });
      }

      function renderSegment(elementId, items, current, onPick) {
        var container = document.getElementById(elementId);
        container.textContent = "";
        items.forEach(function (item) {
          var button = document.createElement("button");
          button.type = "button";
          button.textContent = item[1];
          if (item[0] === current) button.setAttribute("class", "on");
          button.addEventListener("click", function () { onPick(item[0]); });
          container.appendChild(button);
        });
      }

      function renderSortable(elementId, definitions, current, minOne, onSave) {
        var container = document.getElementById(elementId);
        container.textContent = "";
        var visible = (current || []).filter(function (name) {
          return definitions.some(function (item) { return item[0] === name; });
        });
        var hidden = definitions.map(function (item) { return item[0]; }).filter(function (name) {
          return visible.indexOf(name) < 0;
        });
        var labels = {};
        definitions.forEach(function (item) { labels[item[0]] = item[1]; });
        visible.concat(hidden).forEach(function (name) {
          var isOn = visible.indexOf(name) >= 0;
          var row = document.createElement("div");
          row.setAttribute("class", "sortrow " + (isOn ? "on" : "off"));
          var toggle = document.createElement("button");
          toggle.type = "button";
          toggle.setAttribute("class", "toggle");
          toggle.textContent = labels[name];
          toggle.addEventListener("click", function () {
            if (isOn && minOne && visible.length <= 1) {
              setStatus("内容栏目至少保留一个。", "warn");
              return;
            }
            var next = visible.slice();
            if (isOn) {
              next = next.filter(function (item) { return item !== name; });
            } else {
              next.push(name);
            }
            onSave(next);
          });
          var up = document.createElement("button");
          up.type = "button";
          up.setAttribute("class", "move");
          up.textContent = "↑";
          up.disabled = !isOn || visible.indexOf(name) === 0;
          up.addEventListener("click", function () {
            var pos = visible.indexOf(name);
            if (pos <= 0) return;
            var next = visible.slice();
            next[pos - 1] = name;
            next[pos] = visible[pos - 1];
            onSave(next);
          });
          var down = document.createElement("button");
          down.type = "button";
          down.setAttribute("class", "move");
          down.textContent = "↓";
          down.disabled = !isOn || visible.indexOf(name) === visible.length - 1;
          down.addEventListener("click", function () {
            var pos = visible.indexOf(name);
            if (pos < 0 || pos >= visible.length - 1) return;
            var next = visible.slice();
            next[pos + 1] = name;
            next[pos] = visible[pos + 1];
            onSave(next);
          });
          row.appendChild(toggle);
          row.appendChild(up);
          row.appendChild(down);
          container.appendChild(row);
        });
      }

      function renderSegments() {
        if (!state) return;
        renderSegment("appThemes", THEMES, state.appThemeMode || "Dark", function (value) { pick({ appThemeMode: value }); });
        renderSegment("styles", STYLES, state.playerStyle, function (value) { pick({ playerStyle: value }); });
        renderSegment("spectra", SPECTRA, state.spectrumStyle, function (value) { pick({ spectrumStyle: value }); });
        renderSegment("spectrumColors", SPECTRUM_COLORS, state.spectrumColorMode, function (value) { pick({ spectrumColorMode: value }); });
        renderSegment("spectrumBarWidths", SPECTRUM_BAR_WIDTHS, state.spectrumBarWidth || "Medium", function (value) { pick({ spectrumBarWidth: value }); });
        renderSegment("sizes", SIZES, state.lyricsFontSize, function (value) { pick({ lyricsFontSize: value }); });
        renderSegment("families", FAMILIES, state.lyricsFontFamily, function (value) { pick({ lyricsFontFamily: value }); });
        renderSegment("fontScopes", FONT_SCOPES, state.fontScope || "Lyrics", function (value) { pick({ fontScope: value }); });
        renderSegment("policies", POLICIES, state.backgroundPolicy, function (value) { pick({ backgroundPolicy: value }); });
        renderSortable("homeEntries", ENTRIES, state.homeEntries || [], false, function (next) {
          pick({ homeEntries: next });
        });
        renderSortable("homeSections", SECTIONS, state.homeSections || [], true, function (next) {
          pick({ homeSections: next });
        });
      }

      opacityInput.addEventListener("input", function () {
        opacityValue.textContent = opacityInput.value + "%";
      });
      opacityInput.addEventListener("change", function () {
        pick({ spectrumOpacity: parseInt(opacityInput.value, 10) });
      });

      function startTimer(seconds) {
        remaining = seconds;
        if (timer) clearInterval(timer);
        renderTimer();
        timer = setInterval(function () {
          remaining = Math.max(0, remaining - 1);
          renderTimer();
        }, 1000);
      }

      function renderTimer() {
        if (remaining > 0) {
          var minutes = Math.floor(remaining / 60);
          var seconds = remaining % 60;
          setStatus("已连接电视 · 服务剩余 " + minutes + " 分 " + (seconds < 10 ? "0" + seconds : seconds) + " 秒", "ok");
        } else {
          setStatus("服务已停止，请在电视上重新打开扫码配置。", "warn");
          if (timer) clearInterval(timer);
        }
      }

      function applyState(next) {
        state = next;
        renderSegments();
        var opacity = next.spectrumOpacity || 80;
        opacityInput.value = String(opacity);
        opacityValue.textContent = opacity + "%";
        bgUrlInput.value = next.backgroundUrl || "";
        if (next.hasLocalBackground) {
          bgStatus.textContent = next.backgroundKind === "Video"
            ? "当前使用电视本地上传的视频"
            : "当前使用电视本地上传的图片";
        } else if (next.backgroundUrl) {
          bgStatus.textContent = next.backgroundKind === "Video"
            ? "当前使用网络视频地址"
            : "当前使用网络图片地址";
        } else {
          bgStatus.textContent = "未设置动态背景";
        }
        if (next.customFontName) {
          fontStatus.textContent = "自定义字体：" + next.customFontName +
            (next.customFontValid ? "（已生效）" : "（校验失败，已回落到系统字体）");
        } else {
          fontStatus.textContent = "未上传自定义字体";
        }
      }

      function refresh() {
        return api("/api/state").then(function (next) {
          applyState(next);
          startTimer(next.remainingSeconds);
          return next;
        });
      }

      function pick(payload) {
        api("/api/settings", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        }).then(function () {
          setStatus("已应用到电视。", "ok");
          return refresh();
        }).catch(function (error) {
          setStatus(errorText(error.message), "warn");
          refresh();
        });
      }

      function upload(inputId, path, maxBytes, successText) {
        var input = document.getElementById(inputId);
        var file = input.files && input.files[0];
        if (!file) {
          setStatus("请先选择文件。", "warn");
          return;
        }
        if (file.size > maxBytes) {
          setStatus("文件超过大小限制。", "warn");
          return;
        }
        var reader = new FileReader();
        reader.onload = function () {
          api(path + "?name=" + encodeURIComponent(file.name), {
            method: "POST",
            headers: { "Content-Type": "application/octet-stream" },
            body: reader.result
          }).then(function () {
            input.value = "";
            setStatus(successText, "ok");
            return refresh();
          }).catch(function (error) {
            setStatus(errorText(error.message), "warn");
          });
        };
        reader.onerror = function () { setStatus("读取文件失败，请重试。", "warn"); };
        reader.readAsArrayBuffer(file);
      }

      function uploadBlob(inputId, path, maxBytes, successText) {
        var input = document.getElementById(inputId);
        var file = input.files && input.files[0];
        if (!file) {
          setStatus("请先选择文件。", "warn");
          return;
        }
        if (file.size > maxBytes) {
          setStatus("文件超过大小限制。", "warn");
          return;
        }
        api(path + "?name=" + encodeURIComponent(file.name), {
          method: "POST",
          headers: { "Content-Type": "application/octet-stream" },
          body: file
        }).then(function () {
          input.value = "";
          setStatus(successText, "ok");
          return refresh();
        }).catch(function (error) {
          setStatus(errorText(error.message), "warn");
        });
      }

      document.getElementById("fontUpload").addEventListener("click", function () {
        upload("fontFile", "/api/font", 12 * 1024 * 1024, "字体已上传并启用。");
      });
      document.getElementById("fontClear").addEventListener("click", function () {
        pick({ clearCustomFont: true });
      });
      function isVideoUrl(url) {
        var path = url.split("#")[0].split("?")[0].toLowerCase();
        return /\.(mp4|m4v|mov|webm|mkv)$/.test(path);
      }

      document.getElementById("bgUpload").addEventListener("click", function () {
        uploadBlob("bgFile", "/api/background", 64 * 1024 * 1024, "动态背景已上传并启用。");
      });
      document.getElementById("bgClear").addEventListener("click", function () {
        pick({ clearBackgroundImage: true });
      });
      document.getElementById("bgUrlClear").addEventListener("click", function () {
        pick({ clearBackgroundUrl: true });
      });
      document.getElementById("bgApply").addEventListener("click", function () {
        var url = bgUrlInput.value.trim();
        if (!/^https?:\/\//i.test(url) || url.length > 600) {
          setStatus("请输入 http(s) 开头的背景地址。", "warn");
          return;
        }
        pick({ backgroundUrl: url, backgroundKind: isVideoUrl(url) ? "Video" : "Image" });
      });
      document.getElementById("recentClear").addEventListener("click", function () {
        api("/api/recent-listening/clear", { method: "POST" }).then(function () {
          setStatus("已清除最近在听。", "ok");
          return refresh();
        }).catch(function (error) {
          setStatus(errorText(error.message), "warn");
        });
      });
      document.getElementById("done").addEventListener("click", function () {
        api("/api/close", { method: "POST" }).then(function () {
          if (timer) clearInterval(timer);
          remaining = 0;
          setStatus("配置已完成，电视端服务已停止，可以关闭本页。", "ok");
        }).catch(function (error) {
          setStatus(errorText(error.message), "warn");
        });
      });
      window.addEventListener("pagehide", function () {
        try {
          fetch("/api/close", {
            method: "POST",
            headers: { "X-Config-Key": KEY },
            keepalive: true
          });
        } catch (error) {
          /* 页面卸载阶段失败可以忽略，超时兜底。 */
        }
      });

      if (!KEY) {
        setStatus("配置链接无效，请在电视上重新打开扫码配置。", "warn");
        return;
      }
      refresh().catch(function (error) {
        setStatus(errorText(error.message), "warn");
      });
    })();
    </script>
    </body>
    </html>
""".trimIndent()
