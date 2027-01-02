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
function page(url, serve, links = [], images = [], elements = {}, body = "") {
  const calls = [];
  const window = {};
  const location = new URL(url);
  const checkout = runInNewContext(script, {
    window, self: window, top: window, URL, location, AbortController, setTimeout, clearTimeout, FileReader, FormData,
    document: {images: images.map(img => typeof img === "string" ? {src:img,alt:"qr-code"} : img), body:{innerText:body}, querySelector: sel=>elements[sel]??null, querySelectorAll: () => links.map(href => ({href}))},
    fetch: async (path, init) => {
      calls.push(path);
      if (path==='/ajax/ajax.php') {
        assert.equal(init.method,'POST');
        assert.equal(init.body.get('action'),'personal_main_menu');
      }else assert.equal(init.method, 'GET');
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

test('X5 reads only one primary QR and main balance, not other cards', async () => {
  for (const [label, expected] of [['Баланс\n22,5\n123 ₽',22.5],['Баланс\n0\n0 ₽',0],['Баланс\nнеизвестно',null],['Баланс\n1 234,5\n0 ₽',1234.5]]) {
    const portal=page('https://x5club.ru/lk',()=>png(),
      ['/lk/cards/222222222222'], ['https://unrelated.test/qrcode/'+card,
      '/qrcode/'+card+'?ts=9',{src:'/qrcode/222222222222',alt:'promo'}],
      {'[aria-label="Перейти к балансу"][role="button"]':{innerText:label}});
    const result=await portal.read('X5');
    assert.equal(result.balance,expected);
    assert.equal(Buffer.from(result.png,'base64').toString(),'png-fixture');
    assert.deepEqual(portal.calls,['/qrcode/'+card]);
  }
});

test('X5 does not enumerate cards and rejects invalid primary response',async () => {
  const absent=page(x5,null,['/lk/cards/'+card,'/lk/cards/222222222222']);
  assert.equal((await absent.read('X5')).state,'choose');
  assert.deepEqual(absent.calls,[]);
  const ambiguous=page(x5,null,[],['/qrcode/'+card,'/qrcode/222222222222']);
  assert.equal((await ambiguous.read('X5')).state,'choose');
  const selected=page(x5,()=>data([10]),[],['/qrcode/'+card]);
  assert.equal((await selected.read('X5')).state,'format');
  assert.deepEqual(selected.calls,['/qrcode/'+card]);
  assert.equal((await page('https://x5club.ru/lk/cards/'+card,null).read('X5')).state,'page');
});

test('Magnit actual cabinet reads one balance and routes to the official QR',async()=>{
  const home=page('https://my.magnit.ru/today',null,[],[],{'a[href="/profile/mplus"]':{innerText:'Бонусы 123,45 К сгоранию 10'}});
  assert.deepEqual(await home.read('MAGNIT'),{state:'magnit-qr',balance:123.45});
  assert.deepEqual(home.calls,[]);
  const make=png=>({src:'data:image/png;base64,'+png,naturalWidth:640,naturalHeight:640,getClientRects:()=>[{}]});
  for(const payload of ['cG5nLWZpeHR1cmU=','cG5nLWZpeHR1cmUy']){
    const qr=page('https://my.magnit.ru/qr',null,[],[make(payload)],{},'Покажите QR-код кассиру');
    assert.deepEqual(await qr.read('MAGNIT'),{state:'ready',png:payload,balance:null});
    assert.deepEqual(qr.calls,[]);
  }
  const ambiguous=page('https://my.magnit.ru/qr',null,[],[make('AAAA'),make('BBBB')],{},'Покажите QR-код кассиру');
  assert.equal((await ambiguous.read('MAGNIT')).state,'choose');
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

test('Dixy uses signed QR from current session without modifying it; only menu, zero balance',async()=>{
  const payload=JSON.stringify({id:card,t:Math.floor(Date.now()/1000),h:'0123456789abcdef'});
  const dixy=page('https://dixy.ru/',()=>Response.json({success:true,template:{card,QR:payload,balance:0}}));
  const result=await dixy.read('DIXY');
  assert.equal(result.state,'ready');
  assert.equal(result.payload,payload);
  assert.equal(result.balance,0);
  assert.ok(result.validMs>0&&result.validMs<=45000);
  assert.deepEqual(dixy.calls,['/ajax/ajax.php']);
});

test('Dixy rejects expired, conflicting card, inactive session or wrong origin',async()=>{
  const valid={id:card,t:Math.floor(Date.now()/1000),h:'0123456789abcdef'};
  for(const [template,state] of [
    [{card:'222222222222',QR:JSON.stringify(valid)},'format'],
    [{card,QR:JSON.stringify({...valid,t:valid.t-61})},'format'],
    [{card,QR:JSON.stringify({...valid,h:'fake'})},'format'],[{},'login']
  ]) {
    const dixy=page('https://dixy.ru/',()=>Response.json({success:true,template}));
    assert.equal((await dixy.read('DIXY')).state,state);
  }
  const invalid=page('https://dixy.ru.evil.test/',null);
  assert.equal((await invalid.read('DIXY')).state,'page');
  assert.deepEqual(invalid.calls,[]);
});

test('Lenta uses active PDF417 payload and server TTL, points independently',async()=>{
  const code='P'+card+';SYNTHETIC-017';
  const site=page('https://lenta.com/my-account/loyalty/',path=>{
    if(path.endsWith('/bonuscards')) return Response.json({timeInterval:17,cards:[
      {cardStatus:'inactive',cardCode:'P222222222222;ignored'},
      {cardStatus:'active',cardCode:code},
      {cardStatus:'active',cardType:'pro',cardCode:'P333333333333;other'}]});
    return Response.json({bonus:{points:0}});
  });
  const result=await site.read('LENTA');
  assert.equal(result.state,'ready');
  assert.equal(result.payload,code);
  assert.equal(result.validMs,17000);
  assert.equal(result.balance,0);
  assert.deepEqual(site.calls,['/api-gateway/v1/users/bonuscards','/api-gateway/v1/users/loyalty/profile']);
});

test('Lenta refuses ambiguous, inactive, wrong format and verification denial',async()=>{
  const c={cardStatus:'active',cardCode:'P'+card+';X'};
  for(const [data,state] of [[{timeInterval:10,cards:[c,{...c,cardCode:'P222222222222;Y'}]},'choose'],
    [{timeInterval:10,cards:[{...c,cardStatus:'inactive'}]},'format'],
    [{timeInterval:0,cards:[c]},'format'],
    [{timeInterval:10,cards:[{...c,cardCode:card}]},'format']]){
    const site=page('https://lenta.com/my-account/loyalty/',()=>Response.json(data));
    assert.equal((await site.read('LENTA')).state,state);
    assert.equal(site.calls.length,1);
  }
  const denied=page('https://lenta.com/my-account/loyalty/',()=>new Response('',{status:403}));
  assert.equal((await denied.read('LENTA')).state,'blocked');
  assert.equal(denied.calls.length,1);
});
