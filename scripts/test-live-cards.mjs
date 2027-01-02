// Run with node --test scripts/test-live-cards.mjs. All responses are in memory.
import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
import { runInNewContext } from 'node:vm';
import { setTimeout as wait } from 'node:timers/promises';

const script = await readFile(new URL('../app/src/main/assets/live/checkout.js', import.meta.url), 'utf8');
class FileReader {
  async readAsDataURL(blob) {
    this.result = 'data:image/png;base64,' + Buffer.from(await blob.arrayBuffer()).toString('base64');
    this.onload();
  }
}
function page(url, serve, links = [], images = []) {
  const calls = [];
  const window = {};
  const location = new URL(url);
  const checkout = runInNewContext(script, {
    window, self: window, top: window, URL, location, AbortController, setTimeout, clearTimeout, FileReader,
    document: {images: images.map(src => ({src})), querySelectorAll: () => links.map(href => ({href}))},
    fetch: async (path, init) => {
      calls.push(path);
      assert.equal(init.method, 'GET');
      assert.equal(init.credentials, 'same-origin');
      assert.equal(init.mode, 'same-origin');
      assert.equal(init.cache, 'no-store');
      assert.equal(init.redirect, 'manual');
      if (location.origin === 'https://magnit.ru') {
        assert.equal(init.headers['x-magnit-bff'],'1');
        assert.equal(init.headers['x-permissions-jwt'],'true');
      }
      return serve(path);
    }
  });
  let id = 0;
  async function read(shop) {
    const n = ++id;
    let result = checkout(shop, 'start', n);
    for (let i=0; result.state === 'waiting' && i<250; i++) {
      await wait(10);
      result = checkout(shop, 'take', n);
    }
    return JSON.parse(JSON.stringify(result));
  }
  return {calls, read, checkout, location};
}

const x5 = 'https://x5club.ru/lk/home';
const magnit = 'https://magnit.ru/profile';
const card = '001122334455';
const png = () => new Response('png-fixture', {headers:{'Content-Type':'image/png'}});
const data = (amounts) => {
  const fields = ['idCurrency', 1, 'balance'];
  for (const n of amounts) fields.push({'_0':1, '_2':fields.length+1}, n);
  const chunk = JSON.stringify(fields);
  const body = [chunk.slice(0,14),chunk.slice(14)].map(t => 'streamController.enqueue('+JSON.stringify(t)+')').join('\n');
  return new Response(body, {headers:{'Content-Type':'text/html; charset=utf-8'}});
};

test('X5 reads one card, ignores promotional images, rejects ambiguous balances', async () => {
  for (const [amounts, expected] of [[[22.5],22.5],[[0,0],0],[[0,3],null],[[],null]]) {
    const portal = page(x5, path => path.startsWith('/qrcode/') ? png() : data(amounts),
      [], ['https://unrelated.test/qrcode/'+card, '/qrcode/'+card+'?ts=9']);
    const result = await portal.read('X5');
    assert.equal(result.balance,expected);
    assert.equal(Buffer.from(result.png,'base64').toString(),'png-fixture');
    assert.deepEqual(portal.calls,['/qrcode/'+card,'/lk/cards/'+card]);
  }
});

test('X5 requires selection and rejects an HTML sign-in response instead of a PNG',async () => {
  const portal = page(x5, null, ['/lk/cards/'+card,'/lk/cards/222222222222']);
  assert.equal((await portal.read('X5')).state,'choose');
  assert.deepEqual(portal.calls,[]);
  const selected = page('https://x5club.ru/lk/cards/'+card,()=>data([10]));
  assert.equal((await selected.read('X5')).state,'format');
  assert.deepEqual(selected.calls,['/qrcode/'+card]);
});

test('Magnit retries only on user refresh and shows changing code independently of balance', async () => {
  let index=0;
  const portal = page(magnit, path => {
    if (path === '/webgate/v3/user/balance') return index===1 ? Response.json({totalPointBalance:0}) : new Response('',{status:500});
    return Response.json({identifier:card,totp:String(++index).padStart(6,'0')});
  });
  const first = await portal.read('MAGNIT');
  const second = await portal.read('MAGNIT');
  assert.equal(first.balance,0);
  assert.equal(second.balance,null);
  assert.equal(first.identifier,card);
  assert.equal(first.temporary,'000001');
  assert.equal(second.temporary,'000002');
  assert.deepEqual(portal.calls,Array(2).fill(['/webgate/v1/user/totp','/webgate/v3/user/balance']).flat());
});

test('Sign-in, rate limits, invalid origin and cancellation never yield a code', async () => {
  for (const [status,state] of [[401,'login'],[429,'blocked'],[403,'blocked'],[500,'error']]) {
    const portal=page(magnit,()=>new Response('',{status}));
    assert.equal((await portal.read('MAGNIT')).state,state);
    assert.equal(portal.calls.length,1);
  }
  for(const url of ['https://magnit.ru.evil.test/profile','http://magnit.ru/profile','https://id.magnit.ru/profile',x5]) {
    const portal = page(url,null);
    assert.equal((await portal.read('MAGNIT')).state,'page');
    assert.equal(portal.calls.length,0);
  }
  const portal = page(magnit,()=>Response.json({identifier:card,totp:'111111'}));
  portal.checkout('MAGNIT','start',42);
  portal.checkout('MAGNIT','cancel',42);
  assert.equal(portal.checkout('MAGNIT','take',42).state,'page');
});
