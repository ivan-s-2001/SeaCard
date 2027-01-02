// Read-only Android adaptation of SonChegg/loyalty-cards-qr-bot. See NOTICE.txt.
// Runs in the selected store's own document. No Android bridge or session export.
(function checkout(shop, command, ticket) {
  'use strict';
  const {origin, pathname, href} = location;
  const x5 = shop === 'X5';
  const dixy = shop === 'DIXY';
  const lenta = shop === 'LENTA';
  const allowed = x5
    ? origin === 'https://x5club.ru' && /^\/lk(?:\/home|\/cards(?:\/\d{10,24})?)?\/?$/.test(pathname)
    : dixy ? origin === 'https://dixy.ru' && pathname === '/'
    : lenta ? origin === 'https://lenta.com' && ['/my-account/loyalty', '/my-account/loyalty/'].includes(pathname)
    : shop === 'MAGNIT' && (
      (origin === 'https://magnit.ru' && ['/', '/profile', '/profile/'].includes(pathname)) ||
      (origin === 'https://my.magnit.ru' && ['/today', '/qr'].includes(pathname)));
  if (!allowed || self !== top) return {state: 'page'};

  const key = Symbol.for('karman.checkout');
  const previous = window[key];
  if (command === 'cancel') {
    if (previous?.ticket === ticket) { previous.abort(); delete window[key]; }
    return null;
  }
  if (command === 'take') {
    if (!previous || previous.ticket !== ticket || previous.href !== href) return {state: 'page'};
    const reply = previous.reply;
    if (reply.state !== 'waiting') { previous.abort(); delete window[key]; }
    return reply;
  }
  if (command !== 'start') return {state: 'page'};
  if (previous) previous.abort();
  const controller = new AbortController();
  const cutoff = setTimeout(() => controller.abort(), 11000);
  const slot = window[key] = {
    ticket, href, reply: {state: 'waiting'},
    abort() { clearTimeout(cutoff); controller.abort(); }
  };
  function finish(data) {
    if (window[key] === slot && href === location.href) slot.reply = data;
  }

  async function get(path, accept, limit, form = null) {
    const headers = {Accept: accept};
    if (!x5 && origin === 'https://magnit.ru') {
      headers['x-magnit-bff'] = '1';
      headers['x-permissions-jwt'] = 'true';
    }
    const response = await fetch(path, {
      method: form ? 'POST' : 'GET', ...(form ? {body:form} : {}), mode: 'same-origin', credentials: 'same-origin', redirect: 'manual',
      cache: 'no-store', signal: controller.signal, headers
    });
    if (response.type === 'opaqueredirect' || response.status === 401) throw 'login';
    if (response.status === 403 || response.status === 429) throw 'blocked';
    if (response.status !== 200 || Number(response.headers.get('content-length')) > limit) throw 'error';
    const mime = (response.headers.get('content-type') || '').split(';')[0].trim();
    if (mime !== accept && !(dixy && form && ['text/html','text/plain'].includes(mime))) throw 'format';
    const blob = await response.blob();
    if (blob.size > limit) throw 'format';
    return blob;
  }

  // Read only a single unambiguous card path that the shop offered in this document.
  function x5Path() {
    const detail = /^\/lk\/cards\/(\d{10,24})\/?$/.exec(pathname);
    if (detail) return '/qrcode/' + detail[1];
    const found = new Set();
    for (const img of document.images) {
      let u;
      try { u = new URL(img.currentSrc || img.src, href); } catch { continue; }
      if (u.origin === origin && /^\/qrcode\/\d{10,24}$/.test(u.pathname)) found.add(u.pathname);
    }
    if (!found.size) {
      for (const a of document.querySelectorAll('a[href]')) {
        let u;
        try { u = new URL(a.href, href); } catch { continue; }
        const match = /^\/lk\/cards\/(\d{10,24})\/?$/.exec(u.pathname);
        if (match && u.origin === origin) found.add('/qrcode/' + match[1]);
      }
    }
    return found.size === 1 ? [...found][0] : null;
  }

  // React Router's serialized data uses indices for both field names and values.
  // Never send page HTML, account metadata or ambiguous balances to Android.
  function x5Points(html) {
    let source = '';
    for (const m of html.matchAll(/streamController\.enqueue\(("(?:[^"\\]|\\.)*")\)/g)) {
      source += JSON.parse(m[1]);
    }
    const values = [];
    for (const line of source.split('\n')) {
      const row = values.length ? /^[A-Z]\d+:(\[.*)$/.exec(line)?.[1] : line;
      if (!row?.startsWith('[')) continue;
      const decoded = JSON.parse(row);
      if (Array.isArray(decoded)) for (const value of decoded) values.push(value);
    }
    const balances = new Set();
    for (const row of values) {
      if (!row || typeof row !== 'object' || Array.isArray(row)) continue;
      let currency = false, points = null;
      for (const [k, i] of Object.entries(row)) {
        if (!/^_\d+$/.test(k) || !Number.isInteger(i) || i < 0) continue;
        const field = values[Number(k.slice(1))];
        if (field === 'idCurrency') currency = true;
        if (field === 'balance') points = values[i];
      }
      if (currency && Number.isFinite(points)) balances.add(points);
    }
    return balances.size === 1 ? [...balances][0] : null;
  }

  async function x5Code(path) {
    const file = await get(path, 'image/png', 1048576);
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve({png: reader.result.split(',')[1]});
      reader.onerror = () => reject('format');
      reader.readAsDataURL(file);
    });
  }
  async function magnitData(path) {
    const blob = await get(path, 'application/json', 65536);
    return JSON.parse(await blob.text());
  }
  async function magnitCode() {
    const {identifier, totp} = await magnitData('/webgate/v1/user/totp');
    if ([identifier, totp].some(v => typeof v !== 'string' && !Number.isSafeInteger(v))) throw 'format';
    return {identifier: String(identifier), temporary: String(totp)};
  }
  async function dixyCode() {
    const form = new FormData();
    form.set('action','personal_main_menu');
    const data = JSON.parse(await (await get('/ajax/ajax.php','application/json',65536,form)).text());
    const template = data?.template;
    if (data?.success !== true || !template || typeof template.QR !== 'string') throw 'login';
    const payload = template.QR;
    let qr;
    try { qr = JSON.parse(payload); } catch { throw 'format'; }
    if (payload.length > 300 || !/^\d{10,24}$/.test(String(qr?.id ?? '')) ||
        !Number.isSafeInteger(qr?.t) || !/^[\da-f]{16,128}$/i.test(String(qr?.h ?? ''))) throw 'format';
    // Compare the card returned by the authenticated page if it offers a scalar number.
    const menuCard=String(template.card ?? '');
    if (/^\d{10,24}$/.test(menuCard) && String(qr.id)!==menuCard) throw 'format';
    const age=Date.now()-qr.t*1000;
    if (age < -10000 || age >= 45000) throw 'format';
    return {payload, validMs: Math.min(45000,45000-Math.max(0,age)),
      balance:Number.isFinite(template.balance)?template.balance:null};
  }
  async function lentaCode() {
    // No captured headers or refresh tokens; rely on the logged-in site's own session.
    const data=JSON.parse(await (await get('/api-gateway/v1/users/bonuscards','application/json',65536)).text());
    if (!Array.isArray(data?.cards)) throw 'format';
    const active=data.cards.filter(c=>c?.cardStatus==='active'&&typeof c.cardCode==='string');
    const standard=active.filter(c=>c.cardType!=='pro');
    const candidates=standard.length?standard:active;
    if (candidates.length!==1) throw candidates.length?'choose':'format';
    const payload=candidates[0].cardCode,ttl=Number(data.timeInterval);
    if (!/^P\d{8,24};[ -~]+$/.test(payload)||payload.length>120||!Number.isFinite(ttl)||ttl<=0||ttl>3600) throw 'format';
    const balance=await Promise.race([
      get('/api-gateway/v1/users/loyalty/profile','application/json',65536)
        .then(b=>b.text()).then(t=>JSON.parse(t)?.bonus?.points).catch(()=>null),
      new Promise(resolve=>setTimeout(()=>resolve(null),1200))
    ]);
    return {payload,validMs:Math.min(50000,ttl*1000),balance:Number.isFinite(balance)?balance:null};
  }
  async function read() {
    if(dixy || lenta) return finish({state:'ready',...await (dixy?dixyCode():lentaCode())});
    const path = x5 ? x5Path() : null;
    if (x5 && !path) return finish({state: 'choose'});
    const code = await (x5 ? x5Code(path) : magnitCode());
    // Points must never block the code or turn an unavailable balance into zero.
    const points = async () => {
      if (!x5) return (await magnitData('/webgate/v3/user/balance')).totalPointBalance;
      const page = '/lk/cards/' + path.slice('/qrcode/'.length);
      return x5Points(await (await get(page, 'text/html', 4194304)).text());
    };
    const balance = await Promise.race([
      points().catch(() => null), new Promise(resolve => setTimeout(() => resolve(null), 1200))
    ]);
    finish({state: 'ready', ...code, balance: Number.isFinite(balance) ? balance : null});
  }
  read().catch(e => finish({state: ['login','blocked','format','choose'].includes(e) ? e : 'error'}));
  return {state: 'waiting'};
})
