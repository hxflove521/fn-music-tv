package com.fnmusic.tv.core.data.pairing

/**
 * 手机配对页：完全内嵌，不加载任何外部资源。
 * 配对密钥通过 URL fragment 传递，不会随请求行发送到电视端。
 */
internal val PAIRING_PAGE_HTML: String = """
    <!DOCTYPE html>
    <html lang="zh-CN">
    <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <title>飞牛音乐 · 手机登录</title>
    <style>
    :root{color-scheme:dark}
    *{box-sizing:border-box}
    body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0f1312;color:#eef2f0;font:16px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"PingFang SC","Microsoft YaHei",sans-serif;padding:24px}
    .card{width:100%;max-width:420px}
    h1{font-size:22px;margin:0 0 4px}
    .sub{color:#8b9794;font-size:13px;margin:0 0 20px}
    label{display:block;font-size:13px;color:#8b9794;margin:14px 0 6px}
    input{width:100%;height:48px;padding:0 14px;border-radius:10px;border:1px solid #2f3836;background:#171d1c;color:#eef2f0;font-size:16px;outline:none;appearance:none}
    input:focus{border-color:#e2725b}
    button{width:100%;height:50px;margin-top:22px;border:0;border-radius:25px;background:#e2725b;color:#ffffff;font-size:17px;font-weight:600}
    button:disabled{background:#333a39;color:#8b9794}
    .msg{margin-top:16px;font-size:14px;min-height:20px;color:#e0a53a}
    .msg.ok{color:#4fbf9f}
    .hint{margin-top:16px;font-size:12px;color:#6d7876;line-height:1.6}
    </style>
    </head>
    <body>
    <div class="card">
    <h1>飞牛音乐</h1>
    <p class="sub">在手机上输入飞牛音乐账号密码，电视端会立即登录。</p>
    <form id="pairform" autocomplete="off">
    <label for="u">账号</label>
    <input id="u" type="text" autocapitalize="off" autocorrect="off" spellcheck="false">
    <label for="p">密码</label>
    <input id="p" type="password">
    <label for="c">安全码（未启用可留空）</label>
    <input id="c" type="password">
    <button id="b" type="submit">登录电视</button>
    </form>
    <p class="msg" id="m"></p>
    <p class="hint">凭据在本页加密后只通过局域网发送给电视。此链接两分钟内有效，且仅能使用一次。</p>
    </div>
    <script>
    var B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    function b64uDecode(text) {
      var s = String(text == null ? "" : text);
      while (s.length > 0 && s.charAt(s.length - 1) === "=") s = s.slice(0, -1);
      s = s.replace(/\+/g, "-").replace(/\//g, "_");
      var out = [], buf = 0, bits = 0, i, value;
      for (i = 0; i < s.length; i++) {
        value = B64.indexOf(s.charAt(i));
        if (value < 0) throw new Error("bad_base64");
        buf = (buf << 6) | value;
        bits += 6;
        if (bits >= 8) {
          bits -= 8;
          out.push((buf >> bits) & 255);
        }
      }
      return new Uint8Array(out);
    }

    function b64uEncode(bytes) {
      var out = "", i, b0, b1, b2;
      for (i = 0; i < bytes.length; i += 3) {
        b0 = bytes[i];
        b1 = i + 1 < bytes.length ? bytes[i + 1] : 0;
        b2 = i + 2 < bytes.length ? bytes[i + 2] : 0;
        out += B64.charAt(b0 >> 2);
        out += B64.charAt(((b0 & 3) << 4) | (b1 >> 4));
        if (i + 1 < bytes.length) out += B64.charAt(((b1 & 15) << 2) | (b2 >> 6));
        if (i + 2 < bytes.length) out += B64.charAt(b2 & 63);
      }
      return out;
    }

    function gfXtime(b) {
      return ((b << 1) ^ ((b & 128) ? 27 : 0)) & 255;
    }

    var SBOX = (function () {
      var exp = new Uint8Array(512), log = new Uint8Array(256), sbox = new Uint8Array(256), inv = new Uint8Array(256);
      var i, j, x = 1, s, b;
      for (i = 0; i < 255; i++) {
        exp[i] = x;
        log[x] = i;
        x ^= gfXtime(x);
      }
      for (i = 0; i < 255; i++) exp[255 + i] = exp[i];
      inv[0] = 0;
      for (i = 1; i < 256; i++) inv[i] = exp[255 - log[i]];
      for (i = 0; i < 256; i++) {
        s = inv[i];
        b = s;
        for (j = 0; j < 4; j++) b ^= ((s << (j + 1)) | (s >> (7 - j))) & 255;
        sbox[i] = (b ^ 99) & 255;
      }
      return sbox;
    })();

    function aesSubWord(word) {
      return ((SBOX[(word >>> 24) & 255] << 24) | (SBOX[(word >>> 16) & 255] << 16) |
        (SBOX[(word >>> 8) & 255] << 8) | SBOX[word & 255]) >>> 0;
    }

    function aesExpandKey(key) {
      var w = new Uint32Array(60), i, t, rcon = 1;
      for (i = 0; i < 8; i++) {
        w[i] = ((key[4 * i] << 24) | (key[4 * i + 1] << 16) | (key[4 * i + 2] << 8) | key[4 * i + 3]) >>> 0;
      }
      for (i = 8; i < 60; i++) {
        t = w[i - 1];
        if (i % 8 === 0) {
          t = aesSubWord(((t << 8) | (t >>> 24)) >>> 0) ^ (rcon << 24);
          rcon = gfXtime(rcon);
        } else if (i % 8 === 4) {
          t = aesSubWord(t);
        }
        w[i] = (w[i - 8] ^ t) >>> 0;
      }
      return w;
    }

    function aesAddRoundKey(state, w, round) {
      var c, word;
      for (c = 0; c < 4; c++) {
        word = w[round * 4 + c];
        state[4 * c] ^= (word >>> 24) & 255;
        state[4 * c + 1] ^= (word >>> 16) & 255;
        state[4 * c + 2] ^= (word >>> 8) & 255;
        state[4 * c + 3] ^= word & 255;
      }
    }

    function aesSubBytes(state) {
      for (var i = 0; i < 16; i++) state[i] = SBOX[state[i]];
    }

    function aesShiftRows(state) {
      var copy = new Uint8Array(state), r, c;
      for (r = 0; r < 4; r++) {
        for (c = 0; c < 4; c++) copy[4 * c + r] = state[4 * ((c + r) & 3) + r];
      }
      state.set(copy);
    }

    function aesMixColumns(state) {
      var c, i, a0, a1, a2, a3, all;
      for (c = 0; c < 4; c++) {
        i = 4 * c;
        a0 = state[i];
        a1 = state[i + 1];
        a2 = state[i + 2];
        a3 = state[i + 3];
        all = a0 ^ a1 ^ a2 ^ a3;
        state[i] ^= all ^ gfXtime(a0 ^ a1);
        state[i + 1] ^= all ^ gfXtime(a1 ^ a2);
        state[i + 2] ^= all ^ gfXtime(a2 ^ a3);
        state[i + 3] ^= all ^ gfXtime(a3 ^ a0);
      }
    }

    function aesEncryptBlock(w, input) {
      var state = new Uint8Array(input), round;
      aesAddRoundKey(state, w, 0);
      for (round = 1; round < 14; round++) {
        aesSubBytes(state);
        aesShiftRows(state);
        aesMixColumns(state);
        aesAddRoundKey(state, w, round);
      }
      aesSubBytes(state);
      aesShiftRows(state);
      aesAddRoundKey(state, w, 14);
      return state;
    }

    function gcmInc32(block) {
      for (var i = 15; i >= 12; i--) {
        block[i] = (block[i] + 1) & 255;
        if (block[i] !== 0) break;
      }
    }

    function gcmMul(x, y) {
      var z = new Uint8Array(16), v = new Uint8Array(y), i, j, bit, lsb;
      for (i = 0; i < 128; i++) {
        bit = (x[i >> 3] >> (7 - (i & 7))) & 1;
        if (bit) {
          for (j = 0; j < 16; j++) z[j] ^= v[j];
        }
        lsb = v[15] & 1;
        for (j = 15; j > 0; j--) v[j] = ((v[j] >> 1) | ((v[j - 1] & 1) << 7)) & 255;
        v[0] = v[0] >> 1;
        if (lsb) v[0] ^= 225;
      }
      return z;
    }

    function gcmGhash(h, data) {
      var y = new Uint8Array(16), i, j;
      for (i = 0; i < data.length; i += 16) {
        for (j = 0; j < 16; j++) y[j] ^= data[i + j];
        y = gcmMul(y, h);
      }
      return y;
    }

    function gcmWriteLength(block, offset, bitLength) {
      var value = bitLength;
      for (var i = 15; i >= offset; i--) {
        block[i] = value & 255;
        value = Math.floor(value / 256);
      }
    }

    function gcmEncrypt(key, iv, plaintext) {
      var w = aesExpandKey(key);
      var h = aesEncryptBlock(w, new Uint8Array(16));
      var j0 = new Uint8Array(16);
      j0.set(iv);
      j0[15] = 1;
      var counter = new Uint8Array(j0);
      var ciphertext = new Uint8Array(plaintext.length), offset, length, index, keystream;
      for (offset = 0; offset < plaintext.length; offset += 16) {
        gcmInc32(counter);
        keystream = aesEncryptBlock(w, counter);
        length = Math.min(16, plaintext.length - offset);
        for (index = 0; index < length; index++) {
          ciphertext[offset + index] = plaintext[offset + index] ^ keystream[index];
        }
      }
      var padded = new Uint8Array(ciphertext.length + ((16 - (ciphertext.length & 15)) & 15) + 16);
      padded.set(ciphertext, 0);
      var lengthBlock = new Uint8Array(16);
      gcmWriteLength(lengthBlock, 8, ciphertext.length * 8);
      padded.set(lengthBlock, padded.length - 16);
      var s = gcmGhash(h, padded);
      var tag = aesEncryptBlock(w, j0);
      for (index = 0; index < 16; index++) tag[index] ^= s[index];
      var out = new Uint8Array(12 + ciphertext.length + 16);
      out.set(iv, 0);
      out.set(ciphertext, 12);
      out.set(tag, 12 + ciphertext.length);
      return out;
    }

    function pairingRandomBytes(length) {
      var out = new Uint8Array(length);
      if (typeof crypto !== "undefined" && crypto.getRandomValues) {
        crypto.getRandomValues(out);
        return out;
      }
      for (var i = 0; i < length; i++) out[i] = Math.floor(Math.random() * 256);
      return out;
    }

    function pairingUtf8(text) {
      if (typeof TextEncoder !== "undefined") return new TextEncoder().encode(text);
      var encoded = unescape(encodeURIComponent(text)), out = new Uint8Array(encoded.length);
      for (var i = 0; i < encoded.length; i++) out[i] = encoded.charCodeAt(i);
      return out;
    }
    </script>
    <script>
    (function () {
      "use strict";
      var message = document.getElementById("m");
      var button = document.getElementById("b");
      var key = null;
      try {
        key = b64uDecode(location.hash.replace(/^#/, ""));
      } catch (error) {
        key = null;
      }
      if (!key || key.length !== 32) {
        message.setAttribute("class", "msg");
        message.textContent = "配对链接无效，请在电视上重新扫码。";
        button.disabled = true;
        return;
      }
      function show(text, ok) {
        message.setAttribute("class", ok ? "msg ok" : "msg");
        message.textContent = text;
      }
      function failureText(code) {
        if (code === "expired") return "配对已过期，请在电视上重新扫码。";
        if (code === "already_paired") return "该配对链接已被使用，请在电视上重新扫码。";
        if (code === "invalid_payload") return "凭据校验失败，请在电视上重新扫码。";
        if (code === "too_many_attempts") return "尝试次数过多，请在电视上重新扫码。";
        return "发送失败，请重试。";
      }
      document.getElementById("pairform").addEventListener("submit", function (event) {
        event.preventDefault();
        var username = document.getElementById("u").value.trim();
        var password = document.getElementById("p").value;
        var accessCode = document.getElementById("c").value;
        if (!username || !password) {
          show("请填写账号和密码。", false);
          return;
        }
        var plaintext = pairingUtf8(JSON.stringify({ u: username, p: password, c: accessCode }));
        var payload = b64uEncode(gcmEncrypt(key, pairingRandomBytes(12), plaintext));
        for (var i = 0; i < plaintext.length; i++) plaintext[i] = 0;
        button.disabled = true;
        show("正在发送…", false);
        fetch("/submit", {
          method: "POST",
          headers: { "Content-Type": "text/plain" },
          body: payload,
          cache: "no-store",
          credentials: "omit",
          referrerPolicy: "no-referrer"
        }).then(function (response) {
          return response.text().then(function (text) {
            return { ok: response.ok, text: text };
          });
        }).then(function (result) {
          if (result.ok && result.text === "ok") {
            document.getElementById("p").value = "";
            show("登录成功，请查看电视。", true);
          } else {
            button.disabled = false;
            show(failureText(result.text), false);
          }
        })["catch"](function () {
          button.disabled = false;
          show("网络请求失败，请确认手机与电视在同一局域网。", false);
        });
      });
    })();
    </script>
    </body>
    </html>
""".trimIndent()
