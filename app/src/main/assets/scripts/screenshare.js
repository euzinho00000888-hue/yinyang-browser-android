// Yin&Yang: getDisplayMedia para o WebView do Android (o WebView nao tem compartilhamento de tela).
// O app captura a tela (MediaProjection) e envia quadros JPEG por esta ponte. Aqui eles sao
// desenhados num canvas, e o captureStream() do canvas vira o MediaStream entregue ao site.
(function () {
  'use strict';
  if (window.__yyScreenShim) return;
  var md = navigator.mediaDevices;
  if (!md || location.protocol !== 'https:') return;
  if (typeof md.getDisplayMedia === 'function') return;
  window.__yyScreenShim = true;

  var session = null;
  var listening = false;

  function fail(name, message) {
    try { return new DOMException(message, name); }
    catch (e) { var x = new Error(message); x.name = name; return x; }
  }

  function post(obj) {
    try { window.yyScreen.postMessage(JSON.stringify(obj)); } catch (e) {}
  }

  function b64ToBuffer(b64) {
    var bin = atob(b64), n = bin.length, u = new Uint8Array(n);
    for (var i = 0; i < n; i++) u[i] = bin.charCodeAt(i);
    return u.buffer;
  }

  function draw(s, bmp) {
    try { s.ctx.drawImage(bmp, 0, 0, s.canvas.width, s.canvas.height); } catch (e) {}
  }

  function showFrame(s, buf) {
    if (s.decoding) { s.queued = buf; return; }
    s.decoding = true;
    createImageBitmap(new Blob([buf], { type: 'image/jpeg' })).then(function (bmp) {
      if (session !== s) { if (bmp.close) bmp.close(); return; }
      draw(s, bmp);
      var old = s.last;
      s.last = bmp;
      if (old && old.close) old.close();
    }).catch(function () {}).then(function () {
      s.decoding = false;
      if (s.queued) { var q = s.queued; s.queued = null; showFrame(s, q); }
    });
  }

  function finish(s, tellNative, fireEnded) {
    if (session !== s) return;
    session = null;
    clearInterval(s.keep);
    clearTimeout(s.timer);
    if (tellNative) post({ t: 'stop' });
    if (!s.resolved) { s.reject(fail('NotReadableError', 'Could not start screen capture')); return; }
    s.tracks.forEach(function (t) {
      try { s.nativeStop.call(t); } catch (e) {}
      if (fireEnded) { try { t.dispatchEvent(new Event('ended')); } catch (e) {} }
    });
    if (s.last && s.last.close) { s.last.close(); s.last = null; }
  }

  function onInfo(s, m) {
    var w = m.w | 0, h = m.h | 0;
    if (w < 2 || h < 2) return;
    s.canvas.width = w;
    s.canvas.height = h;
    s.ctx.fillStyle = '#000';
    s.ctx.fillRect(0, 0, w, h);
    if (s.last) draw(s, s.last);
    if (s.resolved) return;
    s.resolved = true;
    clearTimeout(s.timer);
    var stream = s.canvas.captureStream(m.fps || 12);
    var track = stream.getVideoTracks()[0];
    s.tracks = [track];
    s.nativeStop = track.stop;
    track.stop = function () {
      s.nativeStop.call(track);
      if (session === s) finish(s, true, false);
    };
    var getSettings = track.getSettings;
    track.getSettings = function () {
      var o = getSettings.call(track);
      o.displaySurface = 'monitor';
      o.cursor = 'never';
      return o;
    };
    try { Object.defineProperty(track, 'label', { value: 'Tela inteira' }); } catch (e) {}
    // A tela parada nao gera quadros novos; redesenhar mantem o stream "vivo" para o WebRTC.
    s.keep = setInterval(function () { if (s.last) draw(s, s.last); }, 1000);
    s.resolve(stream);
  }

  function onNative(ev) {
    var s = session;
    if (!s) return;
    var d = ev.data;
    if (typeof d !== 'string') { showFrame(s, d); return; }
    if (d.charAt(0) === 'F' && d.charAt(1) === ':') { showFrame(s, b64ToBuffer(d.substring(2))); return; }
    var m;
    try { m = JSON.parse(d); } catch (e) { return; }
    if (m.t === 'info') onInfo(s, m);
    else if (m.t === 'denied') {
      session = null;
      clearTimeout(s.timer);
      s.reject(fail('NotAllowedError', 'Permission denied'));
    } else if (m.t === 'ended') finish(s, false, true);
  }

  function getDisplayMedia(constraints) {
    return new Promise(function (resolve, reject) {
      if (!window.yyScreen) { reject(fail('NotSupportedError', 'Screen capture is not available')); return; }
      if (!listening) { window.yyScreen.onmessage = onNative; listening = true; }
      if (session) finish(session, true, false);
      var fps = 12;
      try {
        var f = constraints && constraints.video && constraints.video.frameRate;
        if (typeof f === 'number') fps = f;
        else if (f && (f.ideal || f.max)) fps = f.ideal || f.max;
      } catch (e) {}
      fps = Math.max(5, Math.min(20, Math.round(fps) || 12));
      var canvas = document.createElement('canvas');
      canvas.width = 2;
      canvas.height = 2;
      var s = {
        canvas: canvas, ctx: canvas.getContext('2d'), resolve: resolve, reject: reject,
        resolved: false, tracks: [], last: null, decoding: false, queued: null,
        keep: 0, timer: 0, nativeStop: null
      };
      s.timer = setTimeout(function () {
        if (session === s && !s.resolved) { session = null; post({ t: 'stop' }); reject(fail('AbortError', 'Timed out')); }
      }, 120000);
      session = s;
      post({ t: 'start', fps: fps });
    });
  }

  try {
    Object.defineProperty(Object.getPrototypeOf(md), 'getDisplayMedia', {
      value: getDisplayMedia, writable: true, configurable: true, enumerable: true
    });
  } catch (e) {
    md.getDisplayMedia = getDisplayMedia;
  }
})();
