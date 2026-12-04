import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const source = fs.readFileSync(new URL('../app/src/main/java/com/amin/tvos/browser/MyMovizSeriesDom.kt', import.meta.url), 'utf8');
const script = source.split('"""')[1].replaceAll('${"$"}', '$');
const tabsSelector = '#downloads #episodes a.t-st[data-season]';
const rowsSelector = '#downloads #sp .t-eps .t-ep[data-s][data-e]';
const heroSelector = '#tHead .t-act-tv a.t-watch';
const toEnglishDigits = (text) => String(text).replace(/[۰-۹٠-٩]/g, c =>
  String(c.charCodeAt(0) - (c >= '۰' ? '۰' : '٠').charCodeAt(0)));

const node = (attrs = {}, textContent = '', all = {}, child = {}) => ({
  getAttribute: name => attrs[name] ?? null,
  hasAttribute: name => Object.hasOwn(attrs, name),
  querySelectorAll: selector => all[selector] ?? [],
  querySelector: selector => child[selector] ?? null,
  textContent
});
const tab = (id, href = '?s=' + id + '#episodes') => node(
  { 'data-season': id, href }, 'فصل ' + id, {}, { '.t-stn': node({}, 'فصل ' + id) }
);
const row = (s, e, watch = []) => node(
  { 'data-s': s, 'data-e': e }, '', { 'a.t-watch': watch }, { '.t-epn': node({}, 'قسمت ' + e) }
);
const watch = (href, attrs) => {
  const anchor = node({ href, ...attrs });
  anchor.click = () => clicks.push(href);
  return anchor;
};
const page = (tabs, rows, heroes = []) => node({}, '', {
  [tabsSelector]: tabs, [rowsSelector]: rows, [heroSelector]: heroes
});
const clicks = [];
const assignments = [];
const fetches = [];
const location = new URL('https://mymoviz.co/tvshows/225930/sword-and-silence-2026');
location.assign = value => assignments.push(value);
const documents = new Map();
const ctx = vm.createContext({
  URL, location, Date, AbortController, setTimeout, clearTimeout, toEnglishDigits,
  clean: value => String(value || '').trim(),
  visible: element => !element.hasAttribute('hidden'),
  DOMParser: class { parseFromString(input) { return documents.get(input); } },
  fetch: async (url, opts) => {
    fetches.push([url, opts.credentials, opts.redirect]);
    return { ok: true, text: async () => new URL(url).search };
  }
});
vm.runInContext(script, ctx);
const plain = value => JSON.parse(JSON.stringify(value));

// Real current shape: Persian-labeled rows, one official free entrance, and no downloads as play.
ctx.document = page([tab('1')], [row('1', '۲'), row('1', '۱'), row('1', '۱'), row('2', '1'),
  row('1', '9', [watch('/watch/225930/1/9', { download: '' })])],
  [watch('/watch/225930/1/1'), watch('https://elsewhere.test/watch/225930/1/2')]);
const first = plain(await ctx.myMovizClassicEditions());
assert.deepEqual(first[0].seasons[0].episodes.map(x => [x.id,x.isAvailableOnline]),
  [['1-ep-1',true],['1-ep-2',false],['1-ep-9',false]]);
assert.equal(fetches.length, 0);
assert.equal(await ctx.myMovizClassicActivate('1', '1', x => x), 'CLICKED:mymoviz');
assert.deepEqual(clicks, ['/watch/225930/1/1']);
assert.equal(await ctx.myMovizClassicActivate('1', '2', x => x), 'NOT_FOUND:play-control');
assert.equal(clicks.length, 1);
console.log('PASS current first season: exact Watch, correct order, no downloads or foreign hosts');

documents.set('?s=2', page([tab('2')], [
  row('1', '5'), row('2', '6'), row('2', '1', [watch('/watch/225930/2/1')])
]));
ctx.document = page([tab('1'), tab('2'), tab('3', 'https://elsewhere.test/tvshows/225930/title?s=3'),
  tab('4', '?s=2#episodes')], [row('1', '1')]);
const multi = plain(await ctx.myMovizClassicEditions());
assert.deepEqual(multi[0].seasons.map(x => [x.id,x.episodes.map(ep => ep.id)]),
  [['1',['1-ep-1']],['2',['2-ep-1','2-ep-6']]]);
assert.deepEqual(fetches, [['https://mymoviz.co/tvshows/225930/sword-and-silence-2026?s=2',
  'same-origin','error']]);
assert.equal(await ctx.myMovizClassicActivate('2','1', x => x), 'CLICKED:mymoviz');
assert.deepEqual(assignments, ['https://mymoviz.co/watch/225930/2/1']);
assert.equal(await ctx.myMovizClassicActivate('2','6', x => x), 'NOT_FOUND:play-control');
assert.equal(assignments.length, 1);
console.log('PASS multiple seasons: real tab only, exact fetched row, safe manual fallback');

ctx.document = page([tab('1')], [row('1', '1', [watch('/watch/7788/1/1'),
  watch('/watch/225930/1/1?unexpected=value'), watch('/watch/225930/1/2')])]);
assert.equal(plain(await ctx.myMovizClassicEditions())[0].seasons[0].episodes[0].isAvailableOnline, false);
assert.equal(await ctx.myMovizClassicActivate('1','1', x => x), 'NOT_FOUND:play-control');
ctx.location = new URL('https://elsewhere.test/tvshows/225930/sword-and-silence-2026');
assert.equal(await ctx.myMovizClassicEditions(), null);
ctx.location = location;
ctx.document = page([], [], []);
assert.equal(await ctx.myMovizClassicEditions(), null);
console.log('PASS wrong title/episode/host rejected; modern layout remains eligible for its existing parser');

const accessHead = 'main#main section.nf h1#nfH.nf-t';
const accessBody = 'main#main section.nf p.nf-n';
const realSeries = '#downloads #episodes a.t-st[data-season], .mv-tv__season[data-season]';
ctx.document = node({}, '', {}, {
  [accessHead]: node({}, 'Error 404, Page not found'), [accessBody]: node({}, '404')
});
assert.equal(ctx.myMovizClassicAccessPage(), true);
ctx.document = node({}, '', {}, {
  [accessHead]: node({}, 'Error 404, Page not found'), [accessBody]: node({}, '404'), [realSeries]: tab('1')
});
assert.equal(ctx.myMovizClassicAccessPage(), false);
console.log('PASS HTTP-200 access error is distinct from a real title with an episode list');
