/*
 * The host side of a websim project: the page the project's iframe talks to.
 *
 * websim loads every project in `iframe#contentWindow` on `{projectId}.c.websim.com` and the project's injected bridge
 * (api.websim.com/dist/index.js) asks its parent for everything that needs the signed-in user, over
 * `postMessage({id, name: "parent", fn, args})` -> `{id, result | error}`; ReadableStreams in a result go back as
 * `{id: "stream:…", result: {done, value}}` chunks. This file answers that protocol, method by method, the way the
 * site's own host does (read from its bundle and checked against live projects).
 *
 * The app serves this page as `https://websim.com/__ws_host` (so the project sees the real host origin and a websim Referer)
 * with `window.__WS` set first:
 *   { projectId, version|null, token, dark, cookies: [[name, value]] }
 * Things only the app can do (open a link, show the login sheet, open the comment composer) go out as
 * `GET https://websim.com/__ws_native/<verb>?p=<json>`, which the embedding browser intercepts.
 */
(function () {
  'use strict';
  var CFG = window.__WS;
  var ORIGIN = 'https://websim.com';
  var API_ORIGIN = 'https://api.websim.com';
  var CONTENT_ORIGIN = 'https://{PROJECT_ID}.c.websim.com';
  var CLIENT_VERSION = 0; // `websimUpdateVersion` (Db) in the site bundle
  // The site's own cookies (`sb-…-auth-token`, theme), for the few site routes that read only the cookie.
  (CFG.cookies || []).forEach(function (c) { document.cookie = c[0] + '=' + c[1] + '; path=/; max-age=34560000; secure; samesite=lax'; });
  var token = CFG.token || null;
  window.__wsSetToken = function (t, jar) {
    token = t;
    (jar || []).forEach(function (c) { document.cookie = c[0] + '=' + c[1] + '; path=/; max-age=34560000; secure; samesite=lax'; });
  };

  // ───────────────────────────── helpers ─────────────────────────────
  function native(verb, obj) {
    try { fetch(ORIGIN + '/__ws_native/' + CFG.nonce + '/' + verb + '?p=' + encodeURIComponent(JSON.stringify(obj || {})), { cache: 'no-store' }).catch(function () {}); } catch (e) {}
  }
  function uuid() { return crypto.randomUUID ? crypto.randomUUID() : ('xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) { var r = Math.random() * 16 | 0; return (c === 'x' ? r : (r & 3 | 8)).toString(16); })); }
  function uuid7() { var t = Date.now().toString(16).padStart(12, '0'); var u = uuid(); return t.slice(0, 8) + '-' + t.slice(8, 12) + '-7' + u.slice(15); }
  function authHeaders(h, force) {
    var out = new Headers(h || {});
    if (token && !out.has('authorization')) out.set('Authorization', 'Bearer ' + token);
    return out;
  }
  // `G().ref("VERB /path").fetch()`: JSON in, { status, ok, body } out, against the site's own /api/v1.
  async function api(method, path, o) {
    o = o || {};
    var url = new URL('/api/v1' + path, ORIGIN);
    if (o.query) for (var k in o.query) url.searchParams.set(k, o.query[k]);
    var headers = authHeaders(o.headers);
    var init = { method: method, headers: headers, credentials: 'include', signal: o.signal };
    if (o.body !== undefined) { headers.set('Content-Type', 'application/json'); init.body = JSON.stringify(o.body); }
    var r = await fetch(url, init);
    var text = await r.text();
    var body = null; try { body = text ? JSON.parse(text) : null; } catch (e) { body = text; }
    return { status: r.status, ok: r.ok, body: body };
  }

  // ───────────────────────────── gestures (SZ) ─────────────────────────────
  // A comment, reaction or notification prompt is only honoured when the user just touched the page.
  var COOLDOWN = 5000, FRESH = 1000;
  var gesture = (function () {
    var pending = false, seen = null, spent = null;
    function active() { return navigator.userActivation && navigator.userActivation.isActive === true; }
    function cooling() { return spent !== null && Date.now() - spent < COOLDOWN; }
    return {
      report: function () { var h = active(); seen = Date.now(); if (h && !cooling()) pending = true; return h; },
      available: function () { if (cooling()) return false; if (pending) return true; return seen !== null && Date.now() - seen < FRESH && active(); },
      spend: function () { pending = false; seen = null; spent = Date.now(); },
      cooling: cooling,
    };
  })();
  var WAIT_MSG = 'Wait a few seconds between posts, then click again';

  // ───────────────────────────── state ─────────────────────────────
  var S = { user: null, project: null, revision: null, site: null, iframe: null, frameOrigin: null, fetchApiSession: 'party-' + Math.random().toString(36).slice(2) };
  var distinctId = null, sessionId = uuid7();
  var tail = [];
  function ready() { return S.ready; }

  // A flaky connection must not leave the project blank for good: retry a failed fetch (network error or 5xx) with backoff.
  async function withRetry(fn) {
    var r;
    for (var i = 0; i < 4; i++) {
      try { r = await fn(); if (r && (r.ok || r.status < 500)) return r; } catch (e) { if (i === 3) throw e; }
      await new Promise(function (ok) { setTimeout(ok, 700 * Math.pow(2, i)); });
    }
    return r;
  }
  var stopEvents = null, loginTimer = null;
  // Developer setting "Inset": the site's `show_inset` gives the project's frame its large rounded corners (`rounded-2xl`).
  var INSET = false;
  window.__wsInset = function (on) { INSET = !!on; if (S.iframe) S.iframe.style.borderRadius = INSET ? '16px' : ''; };
  // Show another revision (or the latest, with null) in place: the app's browser stays, only the project's frame is rebuilt.
  window.__wsReload = function (version) { CFG.version = version || null; CFG.preview = null; return rebuild(); };
  // The build session's live preview (the site's builder takeover): the frame shows the sandbox's own preview url, `?r=<nonce>`, instead of a saved revision.
  window.__wsPreview = function (p) { CFG.preview = p && p.url ? p : null; return rebuild(); };
  function rebuild() {
    try { if (S.iframe) S.iframe.remove(); } catch (e) {}
    S.iframe = null; S.ready = false; minted = null;
    if (stopEvents) { try { stopEvents(); } catch (e) {} stopEvents = null; }
    return boot().catch(function (e) { console.error('[ws-host]', e); });
  }
  var bootGen = 0;
  async function boot() {
    var my = ++bootGen; // a newer boot (a version change mid-load) supersedes this one
    var p1 = token ? api('GET', '/user').catch(function () { return null; }) : Promise.resolve(null);
    var path = CFG.version ? '/projects/' + CFG.projectId + '/revisions/' + CFG.version : '/projects/' + CFG.projectId;
    var p2 = withRetry(function () { return api('GET', path); });
    var u = await p1, r = await p2;
    if (my !== bootGen) return;
    if (u && u.ok && u.body && u.body.user) S.user = u.body.user;
    if (!r.ok) { native('error', { status: r.status, message: 'Couldn’t open this project.' }); throw new Error('project ' + r.status); }
    S.site = r.body.site; S.project = r.body.project; S.revision = r.body.project_revision || { project_id: S.project.id, version: S.project.current_version };
    distinctId = S.user ? S.user.id : (localStorage.getItem('ws_distinct') || (function () { var i = uuid(); localStorage.setItem('ws_distinct', i); return i; })());
    S.frameOrigin = CONTENT_ORIGIN.replace('{PROJECT_ID}', S.project.id);
    var route = (S.project.slug && S.project.created_by) ? { type: 'slug', username: S.project.created_by.username, slug: S.project.slug } : { type: 'project', id: S.project.id };
    if (CFG.version) route.version = CFG.version;
    var src = S.frameOrigin + '/?' + new URLSearchParams([['v', String(S.revision.version)], ['__websim_origin', ORIGIN], ['__websim_route', JSON.stringify(route)]]).toString();
    if (CFG.preview && CFG.preview.url) {
      try { var pu = new URL(CFG.preview.url); pu.searchParams.set('r', String(CFG.preview.nonce || 0)); S.frameOrigin = pu.origin; src = pu.toString(); } catch (e) { CFG.preview = null; }
    }
    // Private projects need the content origin's session cookie before the first request; the rest log in alongside.
    var login = CFG.preview ? previewLogin(CFG.preview) : projectLogin();
    if (CFG.preview || S.project.visibility === 'private') await login.catch(function () {});
    if (my !== bootGen) return;
    var f = document.createElement('iframe');
    f.id = 'contentWindow'; f.name = 'contentWindow';
    f.setAttribute('allow', ['accelerometer *', 'autoplay *', 'bluetooth *', 'camera *', 'encrypted-media *', 'display-capture *', 'geolocation *', 'gyroscope *', 'magnetometer *', 'microphone *', 'midi *', 'clipboard-read *', 'clipboard-write *', 'serial *', 'xr-spatial-tracking *', 'fullscreen *', 'payment *'].join('; '));
    f.style.cssText = 'position:fixed;inset:0;width:100%;height:100%;border:0;overflow:hidden';
    if (INSET) f.style.borderRadius = '16px';
    f.addEventListener('load', function () { sendReady(); });
    f.src = src;
    S.iframe = f; document.body.appendChild(f);
    S.ready = true;
    projectEvents();
    native('loaded', { project: S.project.id, version: S.revision.version });
    if (!window.__wsGpuSent) {
      window.__wsGpuSent = true;
      // Which WebGL renderer this browser got (a GPU name, or SwiftShader for software); the app prints it.
      try {
        var gl = document.createElement('canvas').getContext('webgl2') || document.createElement('canvas').getContext('webgl');
        var dbg = gl && gl.getExtension('WEBGL_debug_renderer_info');
        native('gpu', { renderer: gl ? String(dbg ? gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER)) : 'WebGL is not available' });
      } catch (e) { native('gpu', { renderer: 'WebGL check failed: ' + e }); }
    }
  }
  // The content origins (`{id}.c.websim.com`, `{slug}--{user}.on.websim.com`, custom domains) only know the viewer through a
  // `__Host-websim_session` cookie they set when handed the project-scoped token (`POST {origin}/login`); the token is minted by
  // `GET /projects/:id` and refreshed twice a day.
  var minted = null;
  // A build session's sandbox preview takes its own token (`preview_auth_token`) the same way (`POST {preview origin}/login`).
  var previewLoggedIn = null;
  async function previewLogin(P) {
    if (!P.token || previewLoggedIn === P.token) return;
    var r = await fetch(new URL('login', P.url).toString(), { method: 'POST', headers: { 'x-websim-project-scoped-token': P.token }, credentials: 'include' });
    if (!r.ok) throw new Error('Preview login returned ' + r.status);
    previewLoggedIn = P.token;
  }
  async function projectLogin() {
    if (!token) return;
    var r = await api('GET', '/projects/' + S.project.id);
    if (!r.ok || !r.body || !r.body.token) return;
    minted = r.body.token;
    var p = S.project, urls = [S.frameOrigin + '/'];
    if (p.slug && p.created_by) urls.push('https://' + p.slug + '--' + p.created_by.username + '.on.websim.com/');
    (p.domains || []).forEach(function (d) { urls.push(/\.on\.websim\.(ai|com)$/.test(d.name) ? 'https://' + d.name.replace(/\.on\.websim\.(ai|com)$/, '') + '.on.websim.com/' : 'https://' + d.name + '/'); });
    var results = await Promise.all(urls.map(function (u, i) {
      return fetch(new URL('login', u).toString(), { method: 'POST', headers: { 'x-websim-project-scoped-token': minted }, credentials: 'include' }).then(function (x) { if (!x.ok && i === 0) throw new Error('Content login failed (' + x.status + ')'); }).catch(function (e) { if (i === 0) throw e; });
    }));
    clearTimeout(loginTimer); loginTimer = setTimeout(function () { projectLogin().catch(function () {}); }, 12 * 60 * 60 * 1000);
  }
  // The site's project event stream (/api/v1/projects/:id/events, SSE, reconnect backoff min(3s*2^(n-1), 60s) jittered):
  // comment:created is relayed to the project so websim.addEventListener('comment:created') fires.
  function projectEvents() {
    var url = location.origin + '/api/v1/projects/' + S.project.id + '/events', es = null, timer = null, fails = 0, dead = false;
    stopEvents = function () { dead = true; clearTimeout(timer); if (es) es.close(); es = null; };
    function open() {
      if (dead) return;
      es = new EventSource(url, { withCredentials: true });
      es.onopen = function () { fails = 0; };
      es.onmessage = function (m) {
        var ev; try { ev = JSON.parse(m.data); } catch (e) { return; }
        if (ev && ev.type === 'revision:updated' && ev.data && ev.data.project_revision && S.revision && ev.data.project_revision.version === S.revision.version) {
          var was = S.revision.draft === true; S.revision = Object.assign({}, S.revision, ev.data.project_revision);
          // The site remounts the preview when the revision it shows stops being a draft (its build finished).
          if (was && !S.revision.draft) { try { S.iframe.src = S.iframe.src; } catch (e) {} }
        }
        if (ev && /^comment:/.test(ev.type || '')) native('comments', { type: ev.type });
        if (ev && ev.type === 'comment:created') { try { S.iframe.contentWindow.postMessage({ type: 'comment:created', data: ev.data }, S.frameOrigin); } catch (e) {} }
      };
      es.onerror = function () {
        if (es.readyState === 2) { es.close(); fails += 1; var n = Math.min(3000 * Math.pow(2, fails - 1), 60000); timer = setTimeout(open, Math.round(n / 2 + Math.random() * n / 2)); }
      };
    }
    open();
    window.addEventListener('pagehide', function () { if (stopEvents) stopEvents(); });
  }
  function sendReady() { try { S.iframe.contentWindow.postMessage({ type: 'host_ready' }, S.frameOrigin); } catch (e) {} }

  // ───────────────────────────── streams over postMessage (yie / xp) ─────────────────────────────
  function errMsg(e) { return e instanceof Error ? e.message : String(e); }
  function pumpStream(rs, origin, target) {
    var id = 'stream:' + Math.random().toString(36).slice(2), reader = rs.getReader();
    (async function () {
      try {
        for (;;) { var r = await reader.read(); if (r.done) break; target.postMessage({ id: id, result: { done: false, value: r.value } }, origin, [r.value.buffer]); }
        target.postMessage({ id: id, result: { done: true } }, origin);
      } catch (e) { reader.cancel(e).catch(function () {}); try { target.postMessage({ id: id, error: errMsg(e), result: { done: true } }, origin); } catch (e2) {} }
    })();
    return { __stream__: true, id: id };
  }
  function xp(v, origin, target) {
    if (!v) return v;
    if (v instanceof ReadableStream) return pumpStream(v, origin, target);
    if (Array.isArray(v)) return v.map(function (x) { return xp(x, origin, target); });
    if (typeof v === 'object') { var o = {}; Object.keys(v).forEach(function (k) { o[k] = xp(v[k], origin, target); }); return o; }
    return v;
  }
  function toStream(chunks) { var enc = new TextEncoder(); return new ReadableStream({ start: function (c) { chunks.forEach(function (x) { c.enqueue(enc.encode(x)); }); } }); }

  // ───────────────────────────── methods ─────────────────────────────
  var M = {};
  function userRef(u) { return u ? { id: u.id, username: u.username, avatar_url: u.avatar_url } : null; }
  M.sendFallbackReadyEvent = function () { return true; };
  M.setLoaded = function () { native('loaded', {}); };
  M.setProgress = function () {};
  M.setReady = function () {};
  M.getFetchParams = function () { return { websimUpdateVersion: CLIENT_VERSION }; };
  M.reload = function () { native('reload', {}); };
  M.setTitle = function () {};
  M.focusUrl = function () {};
  M.getParams = function () { return { pathname: '/p/' + S.project.id }; };
  M.getPlugins = function () { return Promise.resolve([]); };
  M.getUser = function () { return S.user ? userRef(S.user) : { id: '1', username: 'anonymous', avatar_url: null }; };
  M.getDistinctId = function () { return distinctId; };
  M.getBootstrap = function () { return { distinct_id: distinctId, session_id: sessionId }; };
  M.getCreatedBy = function () { return userRef(S.project.created_by); };
  M.getCreator = function () { return userRef(S.project.created_by); };
  M.getCurrentProject = async function () { return { id: S.project.id || '', title: S.project.title || '', description: S.project.description || '' }; };
  // renderVideo: the site's Remotion render service (POST /render, then poll /render/progress), with the watermark ending the site adds
  // for projects whose /video-watermark says so (checked with a 3s budget, failing open to no watermark as the site does).
  var RENDER_API = 'https://5wo4x5hmlhhrjkffzsfuias7ye0vfczp.lambda-url.us-west-1.on.aws', WM = '__websimWatermark', WM_FRAMES = Math.round(2.5 * 30), MAX_FRAMES = 30 * 60 * 10;
  M._renderVideo = async function (q) {
    if (!q || !q.composition) throw new Error('`composition` is required');
    var pid = S.project && S.project.id; if (!pid) throw new Error('`projectId` is required');
    var serveUrl = CONTENT_ORIGIN.replace('{PROJECT_ID}', pid);
    function post(data) { try { S.iframe.contentWindow.postMessage({ type: 'render:progress', id: q.id, data: data }, S.frameOrigin); } catch (e) {} }
    var wm = await new Promise(function (res) {
      var ac = new AbortController(), t = setTimeout(function () { ac.abort(); res(false); }, 3000);
      api('GET', '/video-watermark', { query: { project_id: pid }, signal: ac.signal }).then(function (r) { clearTimeout(t); res(r.ok && r.body && r.body.enabled === true); }, function () { clearTimeout(t); res(false); });
    });
    var scene = { composition: q.composition, inputProps: q.inputProps || {} }, opts = q.options;
    if (wm) {
      var fr = opts && opts.frameRange, scn = {}; for (var k in scene) scn[k] = scene[k]; scn[WM] = { endingStartFrame: null };
      scene = scn;
      if (Array.isArray(fr)) { var a = fr[0], b = fr[1]; if (Number.isInteger(a) && Number.isInteger(b) && a >= 0 && b >= a && b < MAX_FRAMES) { scene[WM] = { endingStartFrame: b + 1 }; var o2 = {}; for (var k2 in opts) o2[k2] = opts[k2]; o2.frameRange = [a, b + WM_FRAMES]; opts = o2; } }
    }
    var n = opts || {};
    var body = { serveUrl: serveUrl, composition: 'DynamicCompositionShim', inputProps: scene, codec: n.codec || 'h264', outName: 'scene-' + Date.now() + '.mp4', jpegQuality: n.quality, scale: n.scale, audioBitrate: n.audioBitrate, videoBitrate: n.videoBitrate, frameRange: n.frameRange, muted: n.muted, forceWidth: n.forceWidth, forceHeight: n.forceHeight };
    var r = await fetch(RENDER_API + '/render', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
    if (!r.ok) throw new Error('Render failed (status ' + r.status + '): ' + (await r.text().catch(function () { return 'Unknown error'; })));
    var j = await r.json();
    var url = await new Promise(function (resolve, reject) {
      (function tick() {
        fetch(RENDER_API + '/render/progress/' + j.renderId + '?bucketName=' + encodeURIComponent(j.bucketName)).then(function (pr) {
          if (!pr.ok) throw new Error('Failed to get progress: ' + pr.statusText); return pr.json();
        }).then(function (p) { post(p); if (p.type === 'done') resolve(p.url); else if (p.type === 'error') reject(new Error(p.message || 'Render failed')); else setTimeout(tick, 1000); }, reject);
      })();
    });
    if (!url) throw new Error('Render failed');
    return { url: url, renderId: j.renderId };
  };
  M.getColorScheme = function () { return CFG.dark ? 'dark' : 'light'; };
  M.reportError = function () {};
  M.openEditor = function () { native('openEditor', { project: S.project.id }); };
  M.relayUrlToHost = function (u) { native('relay', { url: u }); };
  M.iframeInteraction = function () { gesture.report(); };
  M.login = function () { native('login', { reason: 'app-auth', app: S.project.title }); };
  M.addEventListener = function () {};

  // Links from the project. A GET to a websim page the app can show goes to the app; anything else opens outside.
  var SITE_ROUTES = [
    [/^https:\/\/websim\.(?:ai|com)\/p\/([a-z0-9_-]{20})(\/\d+)?(\?.*)?$/, function (m) { return { type: 'project', project_id: m[1], version: m[2] ? parseInt(m[2].slice(1)) : undefined }; }],
    [/^https:\/\/websim\.(?:ai|com)\/@([^?/#]+)\/([^?/#]+)(\/\d+)?(\?.*)?$/, function (m) { return { type: 'slug', username: m[1], slug: m[2], version: m[3] ? parseInt(m[3].slice(1)) : undefined }; }],
    [/^https:\/\/websim\.(?:ai|com)\/@([^?/#]+)(\?.*)?$/, function (m) { return { type: 'profile', username: m[1] }; }],
  ];
  var PINNED_EXTERNAL = ['https://twitter.com/websim_ai', 'https://discord.gg/E45DduwuG7', 'https://www.reddit.com/r/WebSim'];
  M.navigate = async function (a) {
    var method = a.method, url = a.url, target = a.target;
    if (method === 'GET' && url) {
      if (target === '_blank') { if (!/^(https?:\/\/|\/(?![/\\]))/i.test(url)) return; native('open', { url: url.charAt(0) === '/' ? ORIGIN + url : url }); return; }
      var abs = url.charAt(0) === '/' ? ORIGIN + url : (url.charAt(0) === '@' ? ORIGIN + '/' + url : url);
      if (PINNED_EXTERNAL.indexOf(url) >= 0 || /^(https?:\/\/)?discord\.com/.test(url)) { native('open', { url: url }); return; }
      for (var i = 0; i < SITE_ROUTES.length; i++) { var m = SITE_ROUTES[i][0].exec(abs); if (m) { native('navigate', SITE_ROUTES[i][1](m)); return; } }
      if (abs === ORIGIN + '/auth/login') { native('login', { reason: 'signin' }); return; }
      if (/^https?:\/\//.test(abs)) { native('open', { url: abs }); return; }
    }
    native('toast', { error: 'This project uses a retired websim feature (prompt links). Edit the project with the Build agent instead.' });
  };

  // `fetchApi`: the project's own fetch() lands here (the bridge rewrites it).
  var INTERNAL = [{ from: '/internal/api/v1/run_sql_internal', to: '/api/v1/internal/run_sql' }, { from: '/internal/api/v1/run_embed_internal', to: '/api/v1/internal/run_embed' }];
  M.fetchApi = async function (a) {
    var q = a.url, V = a.options || {}, res;
    var u = new URL(q);
    var internal = INTERNAL.filter(function (x) { return u.pathname === x.from; })[0];
    if (internal) {
      if (!token) { native('login', { reason: 'app-auth', app: S.project.title }); return { status: 401, statusText: 'Unauthorized', headers: {}, body: null }; }
      return { status: 403, statusText: 'Forbidden', headers: {}, body: null }; // `__websim_allow_internal=true` is never set in the app's host
    }
    if (u.pathname.indexOf('/api/v1/') === 0) {
      var local = new URL(u.pathname + u.search, ORIGIN);
      if (local.pathname === '/api/v1/sql' || local.pathname === '/api/v1/sql/') if (S.site) local.pathname = '/api/v1/sites/' + S.site.id + '/sql';
      var method = (V.method || 'GET').toUpperCase();
      var withCreds = [{ m: 'POST', p: /^\/api\/v1\/activity\/log$/ }, { m: 'GET', p: /^\/api\/v1\/projects\/[^/]+\/comments$/ }, { m: 'GET', p: /^\/api\/v1\/projects\/[^/]+\/comments\/[^/]+\/replies$/ }].some(function (x) { return x.m === method && x.p.test(local.pathname); });
      var h = withCreds ? authHeaders(V.headers) : new Headers(V.headers);
      if (S.project && S.project.id) h.set('x-websim-caller-project', S.project.id);
      var init = Object.assign({}, V, { headers: h, credentials: withCreds ? 'include' : 'omit' });
      res = await fetch(local, init);
    } else {
      if (document.visibilityState === 'hidden') throw new Error('Generative API is not allowed');
      var pu = new URL('/parties/fetch_api/' + S.fetchApiSession, ORIGIN);
      pu.searchParams.set('url', q);
      if (!S.site) throw new Error('No current page id');
      pu.searchParams.set('site_id', S.site.id);
      var hh = new Headers(V.headers); hh.set('Authorization', 'Bearer ' + (token || ''));
      res = await fetch(pu, Object.assign({}, V, { headers: hh }));
    }
    if (res.status === 400 && res.headers.get('X-Websim-Client-Outdated') === 'true') native('outdated', {});
    var hs = {}; res.headers.forEach(function (v, k) { hs[k] = v; });
    return { status: res.status, statusText: res.statusText, headers: hs, body: res.body };
  };

  // ── AI ──
  function appName() { return S.project ? S.project.title : undefined; }
  M.chatCompletion = async function (a) {
    if (!S.project) throw new Error('No project found');
    var r = await api('POST', '/inference/run_chat_completion', { body: { project_id: S.project.id, messages: a.messages.slice(-50), json: a.json } });
    if (r.status === 429) { var code = r.body && r.body.code; if (code === 'hourly_limit_anonymous') native('login', { reason: 'app-ai-limit', app: appName() }); throw new Error((r.body && r.body.error) || 'Rate limit exceeded'); }
    if (!r.ok) throw new Error('Failed to get chat completion');
    return { role: 'assistant', content: r.body.content };
  };
  M.getAiSdkUrl = async function () { return API_ORIGIN + '/dist/websim-ai.js?v=' + CLIENT_VERSION; };
  M.generateImage2 = async function (a) {
    if (!a.prompt) throw new Error('Prompt is required');
    if (!S.project) throw new Error('No project');
    var body = { project_id: S.project.id, prompt: a.prompt };
    if (a.width) body.width = a.width; if (a.height) body.height = a.height; if (a.aspect_ratio) body.aspect_ratio = a.aspect_ratio;
    if (a.seed) body.seed = a.seed; if (a.transparent) body.transparent = a.transparent; if (a.image_inputs) body.image_inputs = a.image_inputs;
    var r = await api('POST', '/inference/run_image_generation', { body: body });
    if (r.status === 401) { if (r.body && r.body.code === 'auth_required') native('login', { reason: 'app-auth', app: appName() }); throw new Error((r.body && r.body.error) || 'Error: 401'); }
    if (r.status === 429) {
      var c = r.body && r.body.code;
      if (c === 'daily_limit_anonymous' || c === 'hourly_limit_anonymous') native('login', { reason: 'app-ai-limit', app: appName() });
      else if (c === 'auth_required') native('login', { reason: 'app-auth', app: appName() });
      if (c === 'no_available_limit' || c === 'daily_limit') native('paywall', { reason: c === 'daily_limit' ? 'image_generation.out_of_credits' : 'site_generation.out_of_credits' });
      throw new Error((r.body && r.body.error) || 'Error: 429');
    }
    if (!r.ok) throw new Error('Error: ' + r.status);
    if (!r.body || typeof r.body.url !== 'string') throw new Error('Invalid image response');
    return { url: r.body.url };
  };
  M.generateTextToSpeech = async function (a) {
    if (!a.text) throw new Error('Text is required');
    if (!S.project) throw new Error('No project');
    var body = { project_id: S.project.id, text: a.text, voice: a.voice, voice_sample: a.voice_sample };
    var r;
    for (var i = 0; i < 4; i++) {
      r = await api('POST', '/inference/run_text_to_speech', { body: body });
      if (!(r.status === 503 && r.body && typeof r.body === 'object' && r.body.code === 'tts_busy')) break;
      var wait = Number(r.body.retry_after_seconds); wait = isFinite(wait) ? Math.min(10, Math.max(1, wait)) : 5;
      if (i < 3) await new Promise(function (ok) { setTimeout(ok, wait * 1000); });
    }
    if (!r.ok) throw new Error('Error: ' + r.status);
    return { url: r.body.url };
  };
  var agentCap = {}, agentAbort = {};
  M.agentChatCompletion = async function (a) {
    var req = a.request, rid = a.requestId;
    if (!S.project) throw new Error('No project found');
    if (agentAbort[rid]) agentAbort[rid].abort();
    var ac = new AbortController(); agentAbort[rid] = ac;
    var res;
    try {
      if (!token) { native('login', { reason: 'app-ai-limit', app: appName() }); throw new Error('Sign in to use this app’s AI'); }
      var key = S.user.id + ':' + S.project.id, cap = agentCap[key];
      if (!cap || cap.expiresAt <= Date.now() / 1000 + 30) {
        var cr = await fetch(ORIGIN + '/_api/agent-capability', { method: 'POST', headers: { 'content-type': 'application/json' }, credentials: 'include', body: JSON.stringify({ project_id: S.project.id }), signal: ac.signal });
        if (!cr.ok) { if (cr.status === 401) native('login', { reason: 'app-ai-limit', app: appName() }); throw new Error('Could not authorize this app’s AI request'); }
        cap = await cr.json(); agentCap[key] = cap;
      }
      var hdr = { 'content-type': 'application/json', Authorization: 'Bearer ' + token }; hdr['x-websim-agent-capability'] = cap.token;
      res = await fetch(new URL('/api/v1/inference/chat/completions', ORIGIN), { method: 'POST', headers: hdr, credentials: 'include', body: JSON.stringify(req), signal: ac.signal });
    } catch (e) { if (agentAbort[rid] === ac) delete agentAbort[rid]; throw e; }
    if (res.status === 402) {
      var eb = await res.clone().json().catch(function () { return null; });
      var ec = eb && eb.error && eb.error.code;
      if (ec === 'sign_in_required') native('login', { reason: 'app-ai-limit', app: appName() });
      else if (ec === 'credits_required') native('paywall', { reason: 'app_ai.out_of_credits' });
    }
    var hd = {};
    ['x-websim-agent-charged', 'x-websim-agent-free-remaining', 'x-websim-agent-free-project', 'x-websim-agent-cached', 'x-websim-agent-model'].forEach(function (k) { var v = res.headers.get(k); if (v) hd[k] = v; });
    var charged = hd['x-websim-agent-charged'] === '1';
    var stream = null;
    if (res.body) {
      var rd = res.body.getReader(), done = false;
      var fin = function () { if (done) return; done = true; if (agentAbort[rid] === ac) delete agentAbort[rid]; if (charged) native('credits', {}); };
      stream = new ReadableStream({
        pull: async function (c) { try { var x = await rd.read(); if (x.done) { fin(); c.close(); } else c.enqueue(x.value); } catch (e) { fin(); c.error(e); } },
        cancel: async function (r) { try { await rd.cancel(r); } finally { fin(); } },
      });
    } else { if (agentAbort[rid] === ac) delete agentAbort[rid]; if (charged) native('credits', {}); }
    return { status: res.status, headers: hd, stream: stream };
  };
  M.cancelAgentChatCompletion = async function (a) { var ac = agentAbort[a.requestId]; if (ac) { delete agentAbort[a.requestId]; ac.abort(); } };

  // ── post grants (the site's Ece): a transcoded upload can hand back a single-use grant that lets that video's post skip the click ──
  var grants = { map: {}, order: [], gen: 0, ttl: 5 * 60000, max: 16 };
  function grantToken() { var b = crypto.getRandomValues(new Uint8Array(16)), t = ''; for (var i = 0; i < b.length; i++) t += String.fromCharCode(b[i]); return btoa(t).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); }
  function grantSweep() { var now = Date.now(); grants.order = grants.order.filter(function (k) { if (grants.map[k].expiresAt <= now) { delete grants.map[k]; return false; } return true; }); }
  function grantIssue(url, userId) {
    grantSweep();
    while (grants.order.length >= grants.max) delete grants.map[grants.order.shift()];
    var t = grantToken(); grants.map[t] = { url: url, projectId: S.project.id, frameOrigin: S.frameOrigin, userId: userId, expiresAt: Date.now() + grants.ttl, gen: grants.gen }; grants.order.push(t); return t;
  }
  function grantClaim(t) {
    if (typeof t !== 'string') return { ok: false, reason: 'not a post grant' };
    var g = grants.map[t]; if (!g) return { ok: false, reason: 'unknown or already used' };
    delete grants.map[t]; grants.order = grants.order.filter(function (k) { return k !== t; }); grantSweep(); return { ok: true, grant: g };
  }
  function grantVerify(g, userId, content) {
    if (Date.now() >= g.expiresAt) return 'expired';
    if (g.gen !== grants.gen || g.projectId !== S.project.id || g.frameOrigin !== S.frameOrigin) return 'issued to another frame';
    if (g.userId !== userId) return 'issued to another user';
    var esc = g.url.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    if (!new RegExp('!\\[[^\\]]*\\]\\(\\s*<?' + esc + '>?(?:\\s+"[^"]*")?\\s*\\)').test(content)) return 'content does not embed the uploaded video';
    return null;
  }

  // ── uploads ──
  async function uploadBlob(file, opts) {
    var fd = new FormData();
    if (opts && opts.video) { var c = {}; c[file.name] = { preprocessVideo: true, source: 'project' }; fd.append('contents', JSON.stringify(c)); }
    fd.append('file', file);
    var r = await fetch(ORIGIN + '/api/v1/projects/' + ((opts && opts.projectId) || S.project.id) + '/revisions/' + ((opts && opts.projectVersion) || S.revision.version) + '/blobs', { method: 'POST', headers: token ? { Authorization: 'Bearer ' + token } : {}, body: fd });
    if (!r.ok) { var eb = null; try { eb = await r.json(); } catch (e) {} throw new Error((eb && eb.error && eb.error.message) || 'Upload failed'); }
    return await r.json();
  }
  // While a build session's preview is showing (the site's builder takeover) an upload also lands in the sandbox's workspace: the file's bytes go to the
  // app in pieces (a native call carries its data in the url) and the app writes them through the build session; a checkpoint save follows 2s later.
  var sandboxWaits = {};
  window.__wsSandboxDone = function (id, err) { var w = sandboxWaits[id]; if (!w) return; delete sandboxWaits[id]; if (err) w.reject(new Error(err)); else w.resolve(); };
  function fileBase64(file) {
    return new Promise(function (ok, no) { var r = new FileReader(); r.onload = function () { var s = String(r.result); ok(s.slice(s.indexOf(',') + 1)); }; r.onerror = function () { no(r.error || new Error('Read failed')); }; r.readAsDataURL(file); });
  }
  async function sandboxWrite(name, size, data) {
    var id = uuid(), PIECE = 96 * 1024, n = Math.max(1, Math.ceil(data.length / PIECE));
    var done = new Promise(function (resolve, reject) { sandboxWaits[id] = { resolve: resolve, reject: reject }; });
    for (var i = 0; i < n; i++) native('sandboxChunk', { id: id, i: i, n: n, name: name, size: size, data: data.slice(i * PIECE, (i + 1) * PIECE) });
    return done;
  }
  async function takeoverUpload(file, video) {
    var P = CFG.preview; if (!P) throw new Error('The build session is not connected');
    var m = await uploadBlob(file, { video: video, projectId: P.projectId, projectVersion: P.projectVersion });
    await sandboxWrite(file.name, file.size, await fileBase64(file));
    return m;
  }
  var VIDEO = /\.(mp4|m4v|webm|mov|mkv|avi|ogv|3gp)$/i;
  M.uploadFile = async function (blob, opts) {
    var transcode = opts && typeof opts === 'object' && opts.transcode === true;
    var file = blob instanceof File ? new File([blob], blob.name, { type: blob.type, lastModified: blob.lastModified }) : new File([blob], 'blob', { type: blob.type });
    if (transcode) {
      var isVideo = blob.type ? (blob.type.indexOf('video/') === 0 || blob.type === 'application/mp4') : (blob instanceof File && VIDEO.test(blob.name));
      if (!isVideo) throw new Error('transcode is only supported for video files');
      if (!(gesture.available())) throw new Error("Can't transcode upload: call it from a click on the page");
      gesture.spend();
      if (!S.user) { native('login', { reason: 'app-auth', app: appName() }); throw new Error('Sign in to upload a video'); }
      var name = (file.name || '').replace(/[^A-Za-z0-9._-]/g, '_') || 'video.mp4';
      var vf = new File([file], VIDEO.test(name) ? name : name + '.mp4', { type: file.type });
      var vr = CFG.preview ? await takeoverUpload(vf, true) : await uploadBlob(vf, { video: true });
      if (opts.postGrant === true && S.user && !S.user.is_anonymous) return { url: vr.url, postGrant: grantIssue(vr.url, S.user.id) };
      return opts.postGrant === true ? { url: vr.url } : vr.url;
    }
    if (CFG.preview) return (await takeoverUpload(file, false)).url;
    if (!token) { native('login', { reason: 'app-auth', app: appName() }); throw new Error('Sign in to upload'); }
    var r = await uploadBlob(file);
    return r.url;
  };

  // ── comments ──
  function validData(d) {
    if (d === undefined || d === null) return { ok: true, data: undefined };
    var allowed = { type: 1, kind: 1, status: 1 };
    var ks = Object.keys(d || {});
    var bad = ks.some(function (k) { return !allowed[k]; }) || d.type !== 'project_board_post' || (d.kind !== undefined && ['art', 'bug', 'feature'].indexOf(d.kind) < 0) || (d.status !== undefined && ['art', 'open'].indexOf(d.status) < 0) || (d.status === 'art' && d.kind !== 'art');
    return bad ? { ok: false } : { ok: true, data: d };
  }
  function commentResult(r) {
    if (r.ok) return { comment: r.body.comment };
    return { error: r.status === 429 ? 'Rate limited: too many comments, try again soon' : r.status === 403 ? 'Comments are closed on this project' : 'Failed to post comment (HTTP ' + r.status + ')' };
  }
  M.postComment = async function (a) {
    var credits = typeof a.credits === 'number' && a.credits > 0;
    if (a.postGrant !== undefined && a.postGrant !== null) { if (typeof a.postGrant !== 'string') return { error: 'postGrant must be the string upload() returned' }; if (credits) return { error: 'postGrant cannot be combined with credits' }; }
    var vd = validData(a.data);
    if (!vd.ok) return { error: "Invalid comment data: only { type: 'project_board_post', kind?: 'art' | 'bug' | 'feature', status?: 'art' | 'open' } is allowed, and status 'art' requires kind 'art'" };
    if (vd.data !== undefined) { if (credits) return { error: 'data cannot be combined with credits' }; if (a.parent_comment_id) return { error: 'data cannot be set on a reply' }; }
    var content = (a.content || '').trim(); var imgs = (a.images || []).slice(0, 4);
    if (imgs.length) { if (content.length) content += '\n\n'; content += imgs.map(function (u) { return '[![](' + u + ')](' + u + ')'; }).join(' '); }
    var grantWhy = null;
    if (a.postGrant && !credits) {
      var gc = grantClaim(a.postGrant);
      if (gc.ok) {
        if (S.user && !S.user.is_anonymous) {
          grantWhy = grantVerify(gc.grant, S.user.id, content);
          if (!grantWhy) {
            try { return commentResult(await api('POST', '/projects/' + S.project.id + '/comments', { body: { content: content, parent_comment_id: a.parent_comment_id || undefined, source: 'project', data: vd.data } })); } catch (e) { return { error: 'Failed to post comment' }; }
          }
        } else grantWhy = 'not signed in';
      } else grantWhy = gc.reason;
    }
    if (!gesture.available()) return { error: grantWhy ? 'Post grant refused (' + grantWhy + '); post from a click instead' : gesture.cooling() ? WAIT_MSG : 'User has not interacted with the page' };
    gesture.spend();
    if (!S.user) { native('login', { reason: 'comment', app: appName() }); return { error: 'User was not logged in' }; }
    if (!credits) {
      if (!content) return { error: 'Comment content is required' };
      try {
        var r = await api('POST', '/projects/' + S.project.id + '/comments', { body: { content: content, parent_comment_id: a.parent_comment_id || undefined, source: 'project', data: vd.data } });
        return commentResult(r);
      } catch (e) { return { error: 'Failed to post comment' }; }
    }
    native('composer', { projectId: S.project.id, content: a.content, images: a.images || [], parent_comment_id: a.parent_comment_id, credits: a.credits });
    return {};
  };
  M.reactToComment = async function (a) {
    if (!gesture.available()) return { error: gesture.cooling() ? WAIT_MSG : 'User has not interacted with the page' };
    gesture.spend();
    if (!S.user) { native('login', { reason: 'comment', app: appName() }); return { error: 'User was not logged in' }; }
    var emoji = (a.emoji || '').trim();
    if (!a.comment_id || !emoji) return { error: 'comment_id and emoji are required' };
    try {
      var path = '/projects/' + S.project.id + '/comments/' + a.comment_id + '/reactions';
      var r = await api(a.remove ? 'DELETE' : 'POST', path, { body: { emoji: emoji } });
      if (r.ok) return { comment: r.body.comment };
      return { error: r.status === 429 ? 'Rate limited: too many reactions, try again soon' : r.status === 403 ? 'Reactions are unavailable on this project' : r.status === 404 ? 'Comment not found' : r.status === 400 ? 'Unknown emoji: ' + emoji : 'Failed to react (HTTP ' + r.status + ')' };
    } catch (e) { return { error: 'Failed to react to comment' }; }
  };
  M._keepPiece = async function () { return { recorded: false }; };

  // ── notifications ──
  M.getNotificationPermission = async function () {
    if (!S.user) return { state: 'default' };
    try { var r = await api('GET', '/projects/' + S.project.id + '/subscription'); return r.ok ? { state: r.body.subscribed ? 'granted' : 'default' } : { state: 'default' }; } catch (e) { return { state: 'default' }; }
  };
  M.requestNotificationPermission = async function () {
    if (!gesture.available()) return { state: 'default', error: gesture.cooling() ? WAIT_MSG : 'User has not interacted with the page' };
    gesture.spend();
    if (!S.user) { native('login', { reason: 'notifications', app: appName() }); return { state: 'default', error: 'User was not logged in' }; }
    try { var r = await api('GET', '/projects/' + S.project.id + '/subscription'); if (r.ok && r.body.subscribed) return { state: 'granted' }; } catch (e) {}
    var key = 'websim:notification-permission-declined:' + S.project.id, day = 24 * 60 * 60 * 1000, at = 0;
    try { at = Number(localStorage.getItem(key)); } catch (e) {}
    var answer = await new Promise(function (ok) { pendingAsk = ok; native('notifications', { projectId: S.project.id, title: S.project.title || 'This project', recentlyDeclined: !!(at && Date.now() - at < day) }); });
    if (answer === 'granted') return { state: 'granted' };
    if (answer === 'error') return { state: 'default', error: 'Could not turn on notifications' };
    if (answer === 'cooldown') return { state: 'denied' };
    try { localStorage.setItem(key, String(Date.now())); } catch (e) {}
    return { state: 'denied' };
  };
  var pendingAsk = null;
  // The app's notification sheet answers here: 'granted' | 'declined' | 'error' | 'cooldown'.
  window.__wsNotificationAnswer = function (a) { if (pendingAsk) { var f = pendingAsk; pendingAsk = null; f(a); } };
  M.revokeNotificationPermission = async function () {
    if (!S.user) return { state: 'default' };
    try { var r = await api('DELETE', '/projects/' + S.project.id + '/subscription'); if (!r.ok) return { state: 'granted', error: 'Could not turn off notifications' }; } catch (e) { return { state: 'granted', error: 'Could not turn off notifications' }; }
    return { state: 'default' };
  };

  // ── multiplayer sockets (partysocket against api.websim.com) ──
  var PING = '\0websim:ping', PONG = '\0websim:pong', RESUMED = '\0websim:resumed', WARN = '\0websim:warn:', ROOM_LIMIT = 240;
  function wsUrl(party, room, extra) {
    var u = new URL('wss://' + API_ORIGIN.replace(/^https?:\/\//, '') + '/parties/' + party + '/' + room);
    Object.keys(extra).forEach(function (k) { if (extra[k] !== undefined && extra[k] !== null) u.searchParams.set(k, extra[k]); });
    return u.toString();
  }
  // A small reconnecting socket (what partysocket does for the site): backoff, heartbeat, queue while closed.
  function party(o) {
    var ws = null, closedByUs = false, retry = 0, hb = null, listeners = { open: [], message: [], close: [] }, hbKey = Array.from(crypto.getRandomValues(new Uint8Array(16)), function (b) { return b.toString(16).padStart(2, '0'); }).join('');
    var api2 = {
      readyState: 0, id: uuid(),
      set onopen(f) { listeners.open = [f]; }, set onmessage(f) { listeners.message = [f]; }, set onclose(f) { listeners.close = [f]; },
      send: function (d) { if (ws && ws.readyState === 1) ws.send(d); },
      close: function () { closedByUs = true; clearInterval(hb); if (ws) try { ws.close(1000); } catch (e) {} },
    };
    async function connect() {
      var q = await o.query(); q._pk = api2.id; q.hb = hbKey;
      ws = new WebSocket(wsUrl(o.party, o.room, q));
      ws.onopen = function () { retry = 0; api2.readyState = 1; listeners.open.forEach(function (f) { f && f(); }); clearInterval(hb); hb = setInterval(function () { if (ws && ws.readyState === 1) ws.send(PING); }, 15000); };
      ws.onmessage = function (e) { listeners.message.forEach(function (f) { f && f(e); }); };
      ws.onclose = function (e) {
        api2.readyState = 3; clearInterval(hb);
        listeners.close.forEach(function (f) { f && f(e); });
        if (closedByUs || (e.code === 1000 && e.reason !== 'timeout') || e.code > 4000) return;
        retry++; setTimeout(function () { if (!closedByUs) connect(); }, Math.min(1000 * Math.pow(1.3, Math.max(retry - 1, 0)) + Math.random() * 4000, 10000));
      };
    }
    connect();
    return api2;
  }
  var sock = null, sockStream = null, sockQueue = [];
  M.connectSocket = async function () {
    var rev = S.revision; var uname = (S.user && S.user.username) || ('anon-' + Math.random().toString(36).slice(2, 7)); var avatar = (S.user && S.user.avatar_url) || '';
    if (!rev) throw new Error('No room ID available');
    var room = rev.project_id + '*' + rev.version;
    if (sock && sock.room !== room) { sockQueue = []; sock.close(); sock = null; }
    if (!sock) { sock = party({ party: 'project_revision', room: room, query: async function () { return { token: token || undefined }; } }); sock.room = room; }
    var enc = new TextEncoder();
    var stream = new ReadableStream({
      start: function (c) {
        if (sockStream) try { sockStream.close(); } catch (e) {}
        sockStream = c;
        var wasOpen = sock.readyState === 1;
        sock.onopen = function () { sockQueue.splice(0).forEach(function (m) { sock.send(m); }); if (wasOpen) { try { c.enqueue(enc.encode(JSON.stringify({ type: 'websim_socket_reconnected' }))); } catch (e) {} } wasOpen = true; };
        sock.onmessage = function (e) { if (e.data === PONG) return; try { c.enqueue(enc.encode(e.data)); } catch (x) {} };
        sock.onclose = function (e) { if (e.reason && e.reason !== 'timeout') native('toast', { error: 'socket closed: ' + e.reason }); };
      },
    });
    return { stream: stream, connectionId: sock.id, username: uname, avatarUrl: avatar };
  };
  M.sendSocketMessage = function (m) { if (!sock || sock.readyState !== 1) { sockQueue.push(m); return; } sock.send(m); };
  var room = null;
  M.connectRoomSocket = async function () {
    // The site's builder takeover: while a build session's preview shows, the frame joins the sandbox's draft room (`<project>:draft`, served from the preview's `/server.js`).
    var P = CFG.preview, own = S.project && S.project.id;
    var pid = (P && P.projectId && P.projectId !== own ? P.projectId : null) || own; if (!pid) throw new Error('No project found');
    if (room) { room.socket.close(); room = null; }
    var base = P ? P.url.replace(/\/+$/, '') : null, source = base ? base + '/server.js' : null, sessionRef = null;
    if (base) { try { var mm = new URL(base).host.match(/^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})(?:__[^.]+)?\.sandbox\.(?:websim\.com|websim\.localhost:\d+)$/); sessionRef = mm ? mm[1] : null; } catch (e) {} }
    var socket = party({ party: 'project_room', room: source ? pid + ':draft' : pid, query: async function () { var q = { token: token || undefined, resume: '1' }; if (source) { q.source = source; if (sessionRef) q.sessionRef = sessionRef; } return q; } });
    var st = { socket: socket, queue: [], appPings: 0 }; room = st;
    var enc = new TextEncoder();
    var stream = new ReadableStream({
      start: function (c) {
        function put(o) { try { c.enqueue(enc.encode(JSON.stringify(o))); } catch (e) {} }
        function reconnected() { st.queue.length = 0; st.appPings = 0; put({ kind: 'reconnected' }); }
        var first = false;
        socket.onopen = function () {
          if (first) reconnected();
          else { var q = st.queue.splice(0); if (q.length > ROOM_LIMIT) put({ kind: 'message', data: WARN + q.length + ' messages were sent before the room connected; the room takes ' + ROOM_LIMIT + ' at once, so about ' + (q.length - ROOM_LIMIT) + ' of them will be dropped' }); q.forEach(function (m) { socket.send(m); }); }
          first = true;
        };
        socket.onmessage = function (e) { if (e.data === RESUMED) { reconnected(); return; } if (e.data === PONG) { if (st.appPings === 0) return; st.appPings -= 1; } put({ kind: 'message', data: e.data }); };
        socket.onclose = function (e) { if ((e.code === 1000 || e.code > 4000) && e.reason !== 'timeout') { put({ kind: 'closed', code: e.code, reason: e.reason }); socket.close(); if (room === st) room = null; } };
      },
    });
    return { stream: stream };
  };
  M.sendRoomSocketMessage = function (m) { var r = room; if (!r) return; if (m === PING) r.appPings += 1; if (r.socket.readyState !== 1) { r.queue.push(m); return; } r.socket.send(m); };
  M.closeRoomSocket = function () { var r = room; if (r) { r.socket.close(); room = null; } };

  // ── BroadcastChannel relay (per project + channel name) ──
  var channels = {};
  M.sendBroadcastChannelMessage = function (a) {
    var pid = S.project && S.project.id; if (!pid || typeof a.channelName !== 'string') return;
    var key = 'websim-project:' + pid + ':' + a.channelName;
    switch (a.eventType) {
      case 'WEBSIM_BROADCAST_CHANNEL_INIT': {
        var ex = channels[key]; if (ex) { ex.refs += 1; return; }
        var ch = new BroadcastChannel(key);
        ch.onmessage = function (e) { try { S.iframe.contentWindow.postMessage({ type: 'WEBSIM_BROADCAST_CHANNEL_MESSAGE', channelName: a.channelName, message: e.data }, S.frameOrigin); } catch (x) {} };
        channels[key] = { channel: ch, refs: 1 }; return;
      }
      case 'WEBSIM_BROADCAST_CHANNEL_POST': { var c = channels[key]; if (c) c.channel.postMessage(a.message); return; }
      case 'WEBSIM_BROADCAST_CHANNEL_CLOSE': { var d = channels[key]; if (d) { d.refs -= 1; if (d.refs <= 0) { d.channel.close(); delete channels[key]; } } return; }
    }
  };

  // ───────────────────────────── dispatcher (vie) ─────────────────────────────
  window.addEventListener('message', async function (ev) {
    if (!ev.isTrusted || !S.ready || ev.origin !== S.frameOrigin) return;
    var win = S.iframe && S.iframe.contentWindow;
    if (!win || ev.source !== win) return;
    var d = ev.data;
    if (!d || d.name !== 'parent') return;
    var id = d.id, fn = d.fn, args = d.args || [];
    try {
      if (typeof M[fn] !== 'function' || !Object.prototype.hasOwnProperty.call(M, fn)) throw new Error('host.' + fn + ' is not a function');
      var result = await M[fn].apply(null, args);
      win.postMessage({ id: id, result: xp(result, S.frameOrigin, win) }, S.frameOrigin);
    } catch (e) {
      try { win.postMessage({ id: id, error: e }, S.frameOrigin); } catch (e2) { win.postMessage({ id: id, error: errMsg(e) }, S.frameOrigin); }
    }
  });

  // Dark mode is a class on <html> in the site; the project asks for it through getColorScheme.
  if (CFG.dark) document.documentElement.classList.add('dark');
  boot().catch(function (e) { console.error('[ws-host]', e); });
  // A navigation inside the project (its own pages) keeps the host; a version change comes from the app via a reload.
})();
