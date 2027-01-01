package com.example.shield

/**
 * Player-safe, crash-safe document-start JavaScript shield for embedded Streamtape iframes.
 * Blocks pop-up windows, push prompts, external anchor/form redirects, and explicit ad overlays
 * WITHOUT hiding Streamtape's .play-overlay, player containers, or video controls.
 */
object StreamtapeShieldScript {

  val SCRIPT: String =
    """
    (function() {
      // Never touch the top-level StreamFlix app page (index.html)
      if (window === window.top) return;
      if (window.__sfEmbedShieldActive) return;

      var curHost = (window.location.hostname || '').toLowerCase();
      var curPath = (window.location.pathname || '').toLowerCase();
      if (!curHost || curHost.indexOf('cloudflare') !== -1 || curHost.indexOf('google') !== -1) {
        return;
      }

      var isStreamtape =
        curHost.indexOf('streamtape') !== -1 ||
        curHost.indexOf('strtape') !== -1 ||
        curHost.indexOf('strcloud') !== -1 ||
        curHost.indexOf('streamta.') !== -1 ||
        curHost.indexOf('stape.') !== -1 ||
        curHost.indexOf('adblockstr') !== -1 ||
        curHost.indexOf('watchadsontape') !== -1 ||
        curHost.indexOf('streamadblocker') !== -1 ||
        curHost.indexOf('antiadtape') !== -1 ||
        curPath.indexOf('/e/') !== -1;

      if (!isStreamtape) return;
      window.__sfEmbedShieldActive = true;

      var ALLOWED_HOSTS = [
        'streamtape.com', 'streamtape.to', 'streamtape.net', 'streamtape.xyz',
        'streamtape.site', 'streamtape.cc', 'streamtape.cloud', 'streamtape.tech',
        'streamtape.fun', 'streamtape.co', 'streamta.pe',
        'stape.fun', 'stape.me', 'stape.ws', 'strtpe.link',
        'tapecontent.net', 'tapedata.net', 'tapecdn.net',
        'strtape.cloud', 'strcloud.link', 'strtapeadblock.club', 'strtapeadblock.me',
        'adblockstrtape.link', 'adblockstrtech.link', 'adblocktape.wiki',
        'antiadtape.com', 'noblocktape.com', 'watchadsontape.com', 'streamadblocker.xyz',
        'challenges.cloudflare.com', 'cdn.jsdelivr.net', 'cdnjs.cloudflare.com',
        'code.jquery.com', 'unpkg.com', 'plyr.io',
        'gstatic.com', 'googleapis.com'
      ];

      function isAllowedUrl(rawUrl) {
        if (!rawUrl || typeof rawUrl !== 'string') return true;
        var trimmed = rawUrl.trim();
        if (
          trimmed === '' ||
          trimmed === 'about:blank' ||
          trimmed.charAt(0) === '#' ||
          trimmed.charAt(0) === '/' ||
          trimmed.indexOf('./') === 0 ||
          trimmed.indexOf('../') === 0 ||
          trimmed.indexOf('javascript:') === 0 ||
          trimmed.indexOf('blob:') === 0 ||
          trimmed.indexOf('data:') === 0
        ) {
          return true;
        }
        try {
          var parsed = new URL(trimmed, window.location.href);
          if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
          var host = (parsed.hostname || '').toLowerCase();
          if (
            host.indexOf('tapeads') !== -1 ||
            host.indexOf('stapeads') !== -1 ||
            host.indexOf('tapedisplay') !== -1
          ) {
            return false;
          }
          for (var i = 0; i < ALLOWED_HOSTS.length; i++) {
            var d = ALLOWED_HOSTS[i];
            if (host === d || host.endsWith('.' + d)) return true;
          }
          return false;
        } catch (e) {
          return false;
        }
      }

      // 1. Neutralize window.open with a harmless stub so pop-up checks never throw
      var fakeWin = {
        closed: false,
        focus: function() {},
        blur: function() {},
        close: function() { this.closed = true; },
        postMessage: function() {},
        location: { href: '', replace: function() {}, assign: function() {} },
        document: { open: function() {}, write: function() {}, writeln: function() {}, close: function() {} }
      };
      try {
        Object.defineProperty(window, 'open', {
          value: function() { return fakeWin; },
          writable: true,
          configurable: true
        });
      } catch (e) {
        try { window.open = function() { return fakeWin; }; } catch (e2) {}
      }

      // 2. Deny push notifications and persistent ad service workers
      try {
        if (window.Notification && typeof window.Notification.requestPermission === 'function') {
          window.Notification.requestPermission = function() { return Promise.resolve('denied'); };
        }
      } catch (e) {}
      try {
        if (navigator.serviceWorker && typeof navigator.serviceWorker.register === 'function') {
          navigator.serviceWorker.register = function() { return Promise.reject(new Error('Blocked')); };
        }
      } catch (e) {}

      // 3. Block synthetic external/blank anchor.click() and form.submit() redirects
      try {
        var origAnchorClick = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = function() {
          var href = this.getAttribute('href') || this.href || '';
          if (href && !isAllowedUrl(href)) return;
          return origAnchorClick.apply(this, arguments);
        };
      } catch (e) {}

      try {
        var origSubmit = HTMLFormElement.prototype.submit;
        HTMLFormElement.prototype.submit = function() {
          var action = this.getAttribute('action') || this.action || '';
          var isBlank = (this.getAttribute('target') || '').toLowerCase() === '_blank';
          if (isBlank && action && !isAllowedUrl(action)) return;
          return origSubmit.apply(this, arguments);
        };
      } catch (e) {}

      // 4. Surgical cosmetic CSS — targets ONLY explicit ad-network elements, NEVER .play-overlay
      // or player wrappers, so Streamtape's play button and video initialization always work.
      function injectShieldCss() {
        var parent = document.head || document.documentElement;
        if (!parent || document.getElementById('sf-shield-css')) return;
        var css =
          'ins.adsbygoogle, #adoverlay, #ad-overlay, #ad_overlay, #popunder, #popup-ad,' +
          '.adoverlay, .ad-overlay, .ad_overlay, .vast-blocker, .popunder, .pop-under,' +
          '.popup-ad, .ad-popup, .floating-ad, .sticky-ad, .in-video-ad, .video-ad-overlay' +
          ' { display: none !important; visibility: hidden !important; opacity: 0 !important; pointer-events: none !important; }';
        var style = document.createElement('style');
        style.id = 'sf-shield-css';
        style.textContent = css;
        parent.appendChild(style);
      }

      // 5. Block capture-phase clicks ONLY on external non-Streamtape anchor links
      document.addEventListener('click', function(e) {
        try {
          var anchor = e.target && e.target.closest ? e.target.closest('a[href]') : null;
          if (!anchor) return;
          var href = anchor.getAttribute('href') || anchor.href || '';
          if (href && !isAllowedUrl(href)) {
            e.preventDefault();
            e.stopPropagation();
          }
        } catch (err) {}
      }, true);

      // 6. Lightweight childList-only cleanup for dynamically inserted external ad iframes only
      var seen = (typeof WeakSet === 'function') ? new WeakSet() : null;
      function checkIframe(el) {
        if (!el || el.nodeType !== 1 || el.tagName !== 'IFRAME') return;
        if (seen) {
          if (seen.has(el)) return;
          seen.add(el);
        }
        var src = el.getAttribute('src') || '';
        if (src && src !== 'about:blank' && !isAllowedUrl(src)) {
          el.setAttribute('src', 'about:blank');
          el.style.setProperty('display', 'none', 'important');
          el.style.setProperty('pointer-events', 'none', 'important');
        }
      }

      function startObserver() {
        injectShieldCss();
        if (!document.body) return;
        var existing = document.body.querySelectorAll('iframe');
        for (var k = 0; k < existing.length; k++) checkIframe(existing[k]);

        if (typeof MutationObserver !== 'function') return;
        try {
          var obs = new MutationObserver(function(mutations) {
            for (var i = 0; i < mutations.length; i++) {
              var added = mutations[i].addedNodes;
              if (!added) continue;
              for (var j = 0; j < added.length; j++) {
                var n = added[j];
                if (n && n.nodeType === 1) {
                  if (n.tagName === 'IFRAME') checkIframe(n);
                  else if (n.tagName === 'VIDEO') attachResumeTracker(n);
                }
              }
            }
          });
          obs.observe(document.body, { childList: true, subtree: true });
        } catch (e) {}

        scanForVideo();
      }

      // 7. Player-safe Resume Playback tracker (saves & restores video.currentTime via native bridge)
      var sfVideoId = (function() {
        var m = (window.location.pathname || '').match(/\/[ev]\/([A-Za-z0-9_-]{4,64})(?:\/|$|\?)/);
        return m ? m[1] : null;
      })();
      var attachedVideos = (typeof WeakSet === 'function') ? new WeakSet() : null;
      var savedResumePos = 0;
      var resumeApplied = false;
      var resumeRequested = false;
      var lastSentPos = -1;
      var lastSentAt = 0;

      function sendBridgeMessage(payload) {
        try {
          if (window.sfPlaybackBridge && typeof window.sfPlaybackBridge.postMessage === 'function') {
            window.sfPlaybackBridge.postMessage(JSON.stringify(payload));
          }
        } catch (e) {}
      }

      function tryApplyResume(video) {
        if (resumeApplied || savedResumePos < 5 || !video) return;
        try {
          var dur = Number(video.duration);
          if (!isFinite(dur) || dur <= 30) return;
          if (savedResumePos >= dur - 15) {
            resumeApplied = true;
            return;
          }
          if (Math.abs((video.currentTime || 0) - savedResumePos) < 2) {
            resumeApplied = true;
            return;
          }
          resumeApplied = true;
          video.currentTime = savedResumePos;
          sendBridgeMessage({ action: 'resumed', videoId: sfVideoId, pos: savedResumePos, dur: dur });
        } catch (e) {}
      }

      function setupBridgeListener() {
        try {
          if (!window.sfPlaybackBridge || window.__sfResumeListenerBound) return;
          window.__sfResumeListenerBound = true;
          window.sfPlaybackBridge.onmessage = function(ev) {
            try {
              var msg = JSON.parse((ev && ev.data) || '{}');
              if (msg.action === 'restore' && msg.videoId === sfVideoId) {
                var pos = Number(msg.pos);
                if (isFinite(pos) && pos >= 5) {
                  savedResumePos = pos;
                  var v = document.querySelector('video');
                  if (v && v.readyState >= 1) tryApplyResume(v);
                }
              }
            } catch (e) {}
          };
        } catch (e) {}
      }

      function attachResumeTracker(video) {
        if (!sfVideoId || !video || video.tagName !== 'VIDEO') return;
        if (attachedVideos) {
          if (attachedVideos.has(video)) return;
          attachedVideos.add(video);
        }
        setupBridgeListener();
        if (!resumeRequested) {
          resumeRequested = true;
          sendBridgeMessage({ action: 'get_progress', videoId: sfVideoId });
        }

        function saveNow(force) {
          try {
            if (!window.sfPlaybackBridge) return;
            var pos = Number(video.currentTime);
            var dur = Number(video.duration);
            if (!isFinite(pos) || !isFinite(dur) || dur <= 30) return;
            // Do not overwrite a pending resume position before the first seek occurs
            if (!resumeApplied && savedResumePos >= 5 && pos < 5) return;
            if (pos >= dur - 15) {
              sendBridgeMessage({ action: 'clear_progress', videoId: sfVideoId });
              lastSentPos = -1;
              return;
            }
            if (pos < 5) return;
            var now = Date.now();
            if (!force && (now - lastSentAt < 5000 || Math.abs(pos - lastSentPos) < 3)) return;
            lastSentAt = now;
            lastSentPos = pos;
            sendBridgeMessage({ action: 'save_progress', videoId: sfVideoId, pos: pos, dur: dur });
          } catch (e) {}
        }

        video.addEventListener('loadedmetadata', function() { tryApplyResume(video); }, { passive: true });
        video.addEventListener('canplay', function() { tryApplyResume(video); }, { passive: true });
        video.addEventListener('playing', function() { tryApplyResume(video); }, { passive: true });
        video.addEventListener('timeupdate', function() { saveNow(false); }, { passive: true });
        video.addEventListener('pause', function() { saveNow(true); }, { passive: true });
        video.addEventListener('seeked', function() { saveNow(true); }, { passive: true });
        video.addEventListener('ended', function() {
          resumeApplied = true;
          sendBridgeMessage({ action: 'clear_progress', videoId: sfVideoId });
        }, { passive: true });

        if (video.readyState >= 1) tryApplyResume(video);
      }

      var videoScanCount = 0;
      function scanForVideo() {
        if (!sfVideoId || !window.sfPlaybackBridge) return;
        setupBridgeListener();
        if (!resumeRequested) {
          resumeRequested = true;
          sendBridgeMessage({ action: 'get_progress', videoId: sfVideoId });
        }
        var vids = document.querySelectorAll('video');
        for (var i = 0; i < vids.length; i++) attachResumeTracker(vids[i]);
        if (vids.length === 0 && videoScanCount < 6) {
          videoScanCount++;
          setTimeout(scanForVideo, 2000);
        }
      }

      if (document.body) {
        startObserver();
      } else {
        document.addEventListener('DOMContentLoaded', startObserver, { once: true });
      }
      window.addEventListener('load', function() {
        injectShieldCss();
        scanForVideo();
      }, { once: true });
    })();
    """.trimIndent()
}
