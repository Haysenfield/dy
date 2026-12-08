// 离线跑一遍 SiteScript 的 JS：桩一个假 fetch + 假页面，看报告解释层拿到什么。
// 不验证站点，只验证脚本本身不抛错、字段能对上、请求 URL 长什么样。
const fs = require('fs');
// 相对脚本自身定位，本地与 CI 都能跑
const SRC = require('path').join(__dirname, '..', 'app/src/main/java/dev/twonest/app/engine/SiteScript.kt');
const src = fs.readFileSync(SRC, 'utf8');
const common = /private const val COMMON = """([\s\S]*?)"""/.exec(src)[1];
const body = (name) => new RegExp(`const val ${name} = """([\\s\\S]*?)"""`).exec(src)[1];

// 与 Kotlin 的 SiteScript.funXxx 保持一致：参数按位置塞进去
const ID = '7300000000000000001';
const FEED_URL = 'https://www.douyin.com/aweme/v1/web/tab/feed/?aid=6383';

function render(name) {
  let s = body(name).trim().split('$COMMON').join(common);
  if (name === 'VIDEO') return s.split('/*ID*/').join("'" + ID + "'").split('/*A_BOGUS*/').join("'SIG'");
  if (name === 'FEED') return s.split('/*FEED*/').join("'" + FEED_URL + "'");
  if (name === 'COMMENTS') {
    return s.split('/*ID*/').join("'" + ID + "'")
      .split('/*CURSOR*/').join('20')
      .split('/*COUNT*/').join('50')
      .split('/*INSERT*/').join("'c1,c2'");
  }
  if (name === 'LIKE') return s.split('/*ID*/').join("'" + ID + "'").split('/*A_BOGUS*/').join("'SIG'");
  return s;
}

const fakeDetail = {aweme_detail: {aweme_id: ID, desc: '测试文案',
  author: {uid: '1', sec_uid: 'MS4w', nickname: '某人'},
  video: {duration: 15000, cover: {url_list: ['https://p3.douyinpic.com/a.jpg']},
    play_addr: {url_list: ['https://v3-web.douyinvod.com/play.mp4']}},
  statistics: {digg_count: 12, comment_count: 3, collect_count: 1, share_count: 0, play_count: 900}}};

global.window = {byted_acrawler: {}, signDatas: (u) => 'SIGNED(' + u + ')', _SSR_HYDRATED_DATA: {x: {aid: 6383}}};
global.document = {
  cookie: 'sessionid=abc; ttwid=tt; passport_csrf_token=pc',
  querySelector: () => null,
  querySelectorAll: (sel) => (String(sel).indexOf('/video/') >= 0 ? [{getAttribute: () => '/video/' + ID}] : []),
  readyState: 'complete',
  body: {innerText: ''},
};
global.location = {pathname: '/discover', href: 'https://www.douyin.com/discover'};
const calls = [];
global.fetch = async (url, opt) => {
  calls.push(((opt && opt.method) || 'GET') + ' ' + url);
  let body = {};
  if (url.indexOf('/aweme/detail/') >= 0) body = fakeDetail;
  if (url.indexOf('/comment/list/') >= 0) body = {comments: [{cid: 'c1', text: '第一句', user: {nickname: '甲'}, digg_count: 2, reply_comment_total: 0}], cursor: 20, has_more: 1};
  if (url.indexOf('/tab/feed/') >= 0) body = {aweme_list: [{aweme_id: ID, desc: '推荐', video: {cover: {url_list: ['c']}}, statistics: {digg_count: 5}}]};
  if (url.indexOf('/commit/item/digg/') >= 0) body = {status_code: 0};
  return {status: 200, text: async () => JSON.stringify(body)};
};

(async () => {
  const run = async (name) => {
    const code = render(name);
  fs.writeFileSync('/tmp/probe-' + name + '.js', code);
  const out = await eval(code);
    const o = JSON.parse(out);
    console.log('---', name, o.ok ? 'ok' : 'FAIL', JSON.stringify(o).length + 'B');
    return o;
  };
  const st = await run('STATE');
  console.log('  sources', Object.keys(st.data).join(','));
  console.log('  sign', JSON.stringify(st.data.sign));
  const pick = await run('PICK_ID');
  console.log('  picked', pick.id, pick.from);
  const det = await run('VIDEO');
  console.log('  item', det.item && det.item.id, det.item && det.item.urls.length, 'url, code', det.req.env.code, 'sign', det.sign && det.sign.param);
  const feed = await run('FEED');
  console.log('  feed count', feed.count);
  const cm = await run('COMMENTS');
  console.log('  comments', cm.count, 'hasMore', cm.hasMore);
  const like = await run('LIKE');
  console.log('  like code', like.req.env.code);
  console.log('calls:\n' + calls.join('\n'));
})().catch((e) => { console.error('CRASH', e); process.exit(1); });
