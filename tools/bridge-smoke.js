// 验证 evalAsync 那层 Promise→JS 桥的包装：用真实脚本按 Kotlin 里的拼法包一遍，
// 桩一个 __minisBridge，看回调能否拿到 JSON（而不是 Promise 的 {}）。
const fs = require('fs');
const path = require('path');
const SRC = path.join(__dirname, '..', 'app/src/main/java/dev/twonest/app/engine/SiteScript.kt');
const src = fs.readFileSync(SRC, 'utf8');
const common = /private const val COMMON = """([\s\S]*?)"""/.exec(src)[1];
const body = (n) => new RegExp('const val ' + n + ' = """([\\s\\S]*?)"""').exec(src)[1];

// 与 Kotlin 的 HiddenWeb.evalAsync 一致
function wrapKotlin(script, id) {
  const expr = script.trim().replace(/;+$/, '');
  return '(function(){try{' +
    'Promise.resolve(' + expr + ').then(' +
    "function(v){__minisBridge.resolve('" + id + "', v == null ? '' : String(v));}," +
    "function(e){__minisBridge.resolve('" + id + "', JSON.stringify({ok:false,err:String((e && e.message) || e)}));}" +
    ');}catch(e){__minisBridge.resolve(\'' + id + '\', JSON.stringify({ok:false,err:String(e)}));}})();';
}

global.window = {byted_acrawler: {}, signDatas: (u) => 'SIG(' + u + ')', _SSR_HYDRATED_DATA: {x: {aid: 6383}}};
global.document = {
  cookie: 'sessionid=abc; UIFID=u1; ttwid=tt',
  querySelector: () => null,
  querySelectorAll: () => [],
  readyState: 'complete',
  body: {innerText: ''},
};
global.location = {pathname: '/jingxuan', href: 'https://www.douyin.com/jingxuan'};
global.fetch = async () => ({status: 200, text: async () => JSON.stringify({aweme_list: []})});

let resolved = null;
global.__minisBridge = {resolve: (id, v) => { resolved = {id, v}; }};

(async () => {
  const script = body('STATE').trim().split('$COMMON').join(common) + ';';
  const wrapped = wrapKotlin(script, 'p1');
  eval(wrapped);
  for (let i = 0; i < 20 && !resolved; i++) await new Promise(r => setTimeout(r, 50));
  if (!resolved) { console.error('FAIL: 回调没来（说明包装没跑起来）'); process.exit(1); }
  const parsed = JSON.parse(resolved.v);
  console.log('bridge id', resolved.id, '| ok', parsed.ok, '| uifid', parsed.data.uifid, '| sign', parsed.data.sign.raw.slice(0, 20));
  console.log(JSON.stringify(parsed.data).length, 'bytes  ← 说明拿到的是真 JSON，不是 {}');
})().catch(e => { console.error('CRASH', e); process.exit(1); });
