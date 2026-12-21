/* RFIDISX-App: Werbung im YouTube-Player entfernen (läuft in der YouTube-Einbettung) */
(function () {
  if (window.__rfidisxNoAds) return; window.__rfidisxNoAds = true;
  var KEYS = ["adPlacements", "playerAds", "adSlots", "adBreakHeartbeatParams", "adBreakParams", "adParams"];
  function strip(o, d) {
    try {
      if (!o || typeof o !== "object" || (d = d || 0) > 6) return o;
      for (var i = 0; i < KEYS.length; i++) if (KEYS[i] in o) delete o[KEYS[i]];
      if (o.playerResponse) strip(o.playerResponse, d + 1);
      if (o.embedded_player_response && typeof o.embedded_player_response === "object") strip(o.embedded_player_response, d + 1);
      if (Array.isArray(o)) for (var j = 0; j < o.length; j++) strip(o[j], d + 1);
      else if (o.response) strip(o.response, d + 1);
    } catch (e) {}
    return o;
  }
  var jp = JSON.parse;
  JSON.parse = function () { return strip(jp.apply(this, arguments)); };
  try { var rj = Response.prototype.json; Response.prototype.json = function () { return rj.apply(this, arguments).then(strip); }; } catch (e) {}
  ["ytInitialPlayerResponse", "playerResponse"].forEach(function (n) {
    try { var v; Object.defineProperty(window, n, { configurable: true, get: function () { return v; }, set: function (x) { v = strip(x); } }); } catch (e) {}
  });
  // falls doch eine Werbung startet: sofort überspringen
  setInterval(function () {
    try {
      var b = document.querySelector(".ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, .videoAdUiSkipButton");
      if (b) b.click();
      var p = document.querySelector(".html5-video-player.ad-showing, .html5-video-player.ad-interrupting");
      if (p) { var v = p.querySelector("video"); if (v && isFinite(v.duration) && v.duration > 0) { v.muted = true; v.currentTime = v.duration; } }
      var o = document.querySelectorAll(".ytp-ad-overlay-container, .ytp-ad-overlay-slot, .ytp-ad-image-overlay");
      for (var k = 0; k < o.length; k++) o[k].style.display = "none";
    } catch (e) {}
  }, 250);
})();
