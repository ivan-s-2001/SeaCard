// Read-only Android adaptation of SonChegg/loyalty-cards-qr-bot. See NOTICE.txt.
// Runs in the selected store's own document. No Android bridge or session export.
(function checkout(shop, command, ticket) {
  'use strict';
  const {origin, pathname, href} = location;
  const x5 = shop === 'X5';
  const dixy = shop === 'DIXY';
  const lenta = shop === 'LENTA';
  const allowed = x5
    ? origin === 'https://x5club.ru' && /^\/lk(?:\/home)?\/?$/.test(pathname)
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

  // On the main cabinet only, use the primary QR, not the list of cards.
  function x5Path() {
    if (!/^\/lk(?:\/home)?\/?$/.test(pathname)) return null;
    const found = new Set();
    for (const img of document.images) {
      if (img.alt !== 'qr-code') continue;
      let u;
      try { u = new URL(img.currentSrc || img.src, href); } catch { continue; }
      if (u.origin === origin && /^\/qrcode\/\d{10,24}$/.test(u.pathname)) found.add(u.pathname);
    }
    return found.size === 1 ? [...found][0] : null;
  }

  function pointsFrom(element, label) {
    const value = (element?.innerText || '').trim().match(new RegExp('^'+label+'\\s+([0-9]+(?:[ \u00a0\u202f][0-9]{3})*(?:[.,][0-9]+)?)'));
    if (!value) return null;
    const points = Number(value[1].replace(/[ \u00a0\u202f]/g,'').replace(',','.'));
    return Number.isFinite(points) ? points : null;
  }

  function magnitHome() {
    if (pathname === '/today') {
      const account = document.querySelector('a[href="/profile/mplus"]');
      const qr = document.querySelector('a[href="/qr"]');
      if (!account && !qr) return {state:'choose'};
      return {state:'magnit-qr',balance:pointsFrom(account,'Бонусы')};
    }
    if (!/Покажите QR-код кассиру/i.test(document.body?.innerText || '')) return {state:'choose'};
    const images = [...document.images].filter(img => img.naturalWidth >= 128 &&
      img.naturalWidth === img.naturalHeight && img.getClientRects().length &&
      /^data:image\/png;base64,[A-Za-z0-9+/=]+$/.test(img.currentSrc || img.src));
    if (images.length !== 1) return {state:'choose'};
    const png=(images[0].currentSrc || images[0].src).split(',')[1];
    if (png.length > 1048576) return {state:'format'};
    return {state:'ready',png,balance:null};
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
    if (!x5 && origin === 'https://my.magnit.ru') return finish(magnitHome());
    if (x5) {
      const path = x5Path();
      if (!path) return finish({state:'choose'});
      const code=await x5Code(path);
      return finish({state:'ready',...code,balance:pointsFrom(document.querySelector('[aria-label="Перейти к балансу"][role="button"]'),'Баланс')});
    }
    const code = await magnitCode();
    const balance=await Promise.race([
      magnitData('/webgate/v3/user/balance').then(x=>x.totalPointBalance).catch(()=>null),
      new Promise(resolve=>setTimeout(()=>resolve(null),1200))
    ]);
    finish({state:'ready',...code,balance:Number.isFinite(balance)?balance:null});
  }
  read().catch(e => finish({state: ['login','blocked','format','choose'].includes(e) ? e : 'error'}));
  return {state: 'waiting'};
})
