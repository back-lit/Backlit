// Writes games.json, the games the web app suggests from: a thousand and some that people like, with what Steam's players call them, and what rose
// among the most played since last week. Steam's shop does not answer a web page, so this asks once a week for everyone.
// Run it with the file to write: node site/games.mjs backlit/games.json
import { writeFileSync } from 'node:fs'

const to = process.argv[2], API = process.env.STEAM || 'https://api.steampowered.com', NAME = '${FILENAME}'
if (!to) { console.error('Usage: node site/games.mjs games.json'); process.exit(2) }
const ABOUT = { context: { language: 'english', country_code: 'US' }, data_request: { include_assets: true, include_release: true, include_tag_count: 20, include_reviews: true, include_basic_info: true } }
// The genres and moods of the app, and the other words it may use to say what somebody likes.
const TAGS = [19, 122, 1625, 9, 1664, 21, 1667, 97376, 1742, 1695, 1654, 4136, 5608, 4342, 4064, 3965, 15277, 4026, 7178, 4726, 1677, 4004, 1716, 1628, 29482, 32322, 1662, 1643, 4328, 87918, 4434, 5716, 3942, 1685, 1774, 1743, 699, 701, 1752, 12472, 1687, 255534, 1698, 3834]

const ask = async (path, query) => {
  for (let i = 0; ; i++) {
    const r = await fetch(`${API}/${path}/v1/${query ? '?input_json=' + encodeURIComponent(JSON.stringify(query)) : ''}`, { headers: { 'User-Agent': 'Backlit (github.com/back-lit/Backlit)' }, signal: AbortSignal.timeout(30000) }).catch(e => e)
    if (r.ok) return (await r.json()).response || {}
    if (i === 3) throw new Error(`${path}: ${r.status || r.message}`)
    await new Promise(go => setTimeout(go, 5000 * (i + 1)))
  }
}
// As in Shop.games() of Steam.kt: only games, and none that the shop sells to adults alone.
const fine = g => g.appid > 0 && g.type === 0 && (g.name || '').trim() && !(g.content_descriptorids || []).some(w => w === 3 || w === 4) && !(g.tags || []).some(t => t.tagid === 9130)
const games = new Map(), take = (all, place = 1e4) => { for (const [i, g] of (all || []).filter(fine).entries()) { const had = games.get(g.appid); if (had) had.place = Math.min(had.place, place + i); else games.set(g.appid, { g, place: place + i }) } }
const sum = g => (g.reviews || {}).summary_filtered || {}

const chart = ((await ask('ISteamChartsService/GetMostPlayedGames')).ranks || []).filter(r => r.appid > 0 && r.rank > 0), last = Math.max(0, ...chart.map(r => r.rank))
// One that was not among them last week rose as if it came from just below.
const rose = chart.map(r => [r.appid, (r.last_week_rank > 0 ? r.last_week_rank : last + 1) - r.rank]).filter(r => r[1] > 0).sort((a, b) => b[1] - a[1]).slice(0, 40)
if (rose.length) take((await ask('IStoreBrowseService/GetItems', { ids: rose.map(r => ({ appid: r[0] })), ...ABOUT })).store_items)
for (const tag of TAGS) for (const start of [0, 50]) take((await ask('IStoreQueryService/Query', { query: { start, count: 50, sort: 11, filters: { released_only: true, type_filters: { include_games: true }, tagids_must_match: [{ tagids: [String(tag)] }] } }, ...ABOUT })).store_items, start)

const climbed = rose.filter(r => games.has(r[0])).slice(0, 20), up = new Set(climbed.map(r => r[0]))
const good = [...games.values()].filter(({ g }) => up.has(g.appid) || sum(g).percent_positive >= 70 && sum(g).review_count >= 300).sort((a, b) => a.place - b.place || (sum(b.g).review_count || 0) - (sum(a.g).review_count || 0)).slice(0, 1500)
const year = at => at > 0 ? new Date(at * 1000).getUTCFullYear() : 0
const box = a => { const f = a && a.asset_url_format, from = f && f.startsWith('steam/apps/') && f.includes(NAME) && a.library_capsule; if (!from) return ''; const path = f.replace(NAME, a.library_capsule).replace(/\?.*$/, '').split('/').slice(3).join('/'); return path === 'library_600x900.jpg' ? '' : path }
const line = ({ g }) => { const tags = (g.tags || []).filter(t => t.weight > 0).sort((a, b) => b.weight - a.weight).slice(0, 10); return [g.appid, g.name.replace(/[™®©]/g, '').replace(/\s+/g, ' ').trim(), year((g.release || {}).steam_release_date), ((((g.basic_info || {}).developers || [])[0] || {}).name || '').trim(), sum(g).percent_positive || 0, +(sum(g).review_count || 0).toPrecision(2), box(g.assets), tags.flatMap(t => [t.tagid, Math.max(1, Math.round(t.weight / tags[0].weight * 99))])] }
if (good.length < 500 || climbed.length < 5) throw new Error(`Only ${good.length} games and ${climbed.length} that rose`)
writeFileSync(to, JSON.stringify({ on: Date.now(), climbed, games: good.map(line) }).replace(/\],\[(?=\d+,")/g, '],\n[') + '\n')
console.log(`${good.length} games, ${climbed.length} that rose`)
