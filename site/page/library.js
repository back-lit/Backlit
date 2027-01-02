// The library: the private copy the app keeps in the account. Only the account's own server ever has it, and only its owner can read it.
// A game is one record, written by the app's rules in Kept.kt and Library.kt: what has its usual value is left out, and what this page does not know stays as it came.

const SHELF = { PLAYING: 'Playing', FINISHED: 'Finished', BACKLOG: 'Backlog', WISHLIST: 'Wishlist', DROPPED: 'Dropped' }, FEELS = { GREAT: 'Great', FINE: 'Fine', SLOG: 'A slog' }
const PLATFORMS = ['PC', 'Steam Deck', 'PlayStation 5', 'PlayStation 4', 'Xbox Series X|S', 'Xbox One', 'Nintendo Switch 2', 'Nintendo Switch', 'Android', 'iPhone']
let L = { who: null, rev: null, games: new Map(), extras: null, at: 0 }
const day = at => { const d = new Date(at); return Math.floor((d - d.getTimezoneOffset() * 6e4) / 864e5) }, today = () => day(Date.now()), dayText = n => new Date(n * 864e5).toLocaleDateString(undefined, { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' }), isoDay = n => new Date(n * 864e5).toISOString().slice(0, 10), dayIn = text => /^\d{4}-\d\d-\d\d$/.test(text) ? Math.round(Date.parse(text) / 864e5) : null
/** Signed in before the page could keep a library, someone has not yet said that it may. */
const mayKeep = () => !!S.scope && S.scope.includes('space:')
const room = () => 'at:space/' + S.me + '/' + ROOT + '.library/self', space = (name, q) => fetchMine('com.atproto.space.' + name, { space: room(), ...(name === 'getSpace' ? {} : { repo: S.me }), ...q })
const LOST = ['SpaceNotFound', 'RepoNotFound']
/** One record of a game as the page uses it. Null for one that was deleted, or is no game. */
const gameIn = (key, cid, v) => {
  const g = v && !v.gone && v.game; if (!g || typeof g !== 'object' || !cut(g.title, 200)) return null
  const plays = all(v.playthroughs).map(p => ({ raw: p, state: p.state || 'IN_PROGRESS', platform: cut(p.platform, 60), started: num(p.startedOn, -1e5, 1e6), ended: num(p.endedOn, -1e5, 1e6), rough: p.rough === 'YEAR' || p.rough === 'MONTH' ? p.rough : null, sessions: all(p.sessions).map(s => ({ raw: s, on: num(s.playedOn, -1e5, 1e6) ?? 0, minutes: num(s.minutes, 0, 6e6) || 0, note: cut(s.note, 5000, true), feel: Object.hasOwn(FEELS, s.feel || '') ? s.feel : '', source: cut(s.source, 40), photos: words(cut(s.photos, 2000, true), '\n') })), before: num(p.startingMinutes, 0, 6e6) || 0 }))
  const sessions = plays.flatMap((p, i) => p.sessions.map((s, n) => ({ ...s, play: i, at: n }))).sort((a, b) => b.on - a.on || b.play - a.play || b.at - a.at)
  const shelf = Object.hasOwn(SHELF, g.shelf || '') ? g.shelf : 'BACKLOG', now = plays.findLast(p => p.state === 'IN_PROGRESS')
  return { key, cid, v, g, shelf, title: cut(g.title, 200), score: num(g.tenths, 1, 100), plays, sessions, now, minutes: plays.reduce((n, p) => n + p.before + p.sessions.reduce((m, s) => m + s.minutes, 0), 0), platform: (now || plays[plays.length - 1] || {}).platform || cut(g.ownedOn, 60), lists: words(g.lists, '|'), genres: words(g.genres, ','), at: Number(g.touchedAt) || 0, counted: sessions.some(s => s.source) }
}
const all = x => (Array.isArray(x) ? x : []).filter(o => o && typeof o === 'object'), words = (text, by) => cut(text, 2000).split(by).map(t => t.trim()).filter(Boolean)
const keepL = () => keep('library', { who: L.who, rev: L.rev, extras: L.extras, rows: [...L.games.values()].map(x => [x.key, x.cid, x.v]), gone: L.gone }).catch(none)
const taken = (key, cid, v) => { const x = gameIn(key, cid, v); if (x) { L.games.set(key, x); delete L.gone[key] } else { L.games.delete(key); L.gone[key] = cid } }
const row = async (kind, key) => { try { return await space('getRecord', { collection: ROOT + '.' + kind, rkey: key }) } catch (e) { if (e.code === 'RecordNotFound' || LOST.includes(e.code)) return null; throw e } }
let reading = null, recalled = null
/** What this browser kept of the library, without asking anyone. */
const recall = () => L.who === S.me ? Promise.resolve() : recalled ||= (async () => { const who = S.me, had = await kept('library'); if (S.me !== who) return; L = { who, rev: null, games: new Map(), extras: null, gone: {}, at: 0, news: 0 }; if (had && had.who === who) { L.rev = had.rev; L.extras = had.extras; L.gone = had.gone || {}; for (const [k, c, v] of had.rows) taken(k, c, v) } })().finally(() => { recalled = null })
/** Whom the app hides is part of the library, and this page hides them too. */
const hush = () => { const p = L.extras && L.extras.people || {}, names = x => (Array.isArray(x) ? x : []).filter(d => typeof d === 'string'), next = { blocked: names(p.blocked), muted: names(p.muted), games: p.mutedGames && typeof p.mutedGames === 'object' ? p.mutedGames : {} }; if (JSON.stringify(next) === JSON.stringify({ blocked: quiet().blocked, muted: quiet().muted, games: quiet().games })) return; S.quiet = next; shelf('quiet', next); following = null; S.wall = null }
const keepQuiet = (name, who, on) => doing(() => changeExtras(v => { const p = { ...v.people }, had = Array.isArray(p[name]) ? p[name] : []; p[name] = on ? [...new Set([...had, who])] : had.filter(d => d !== who); if (!p[name].length) delete p[name]; v.people = p }))
/** Reads what changed since the last look. A look costs one short question while nothing did. */
const library = anew => reading ||= (async () => {
  const off = () => { L.off = true; L.at = Date.now() - 50000; return L }
  if (!mayKeep()) throw new Fail(0, 'NotAllowed')
  await recall()
  if (!anew && Date.now() - L.at < 60000) return L
  // Without a connection, what was read last stands there to be looked at.
  if (navigator.onLine === false && L.games.size) return off()
  let rev; try { rev = await space('getLatestCommit').then(r => r.commit && r.commit.rev || '', e => { if (LOST.includes(e.code)) return ''; throw e }) } catch (e) { if (e.code === 'Offline' && L.games.size) return off(); throw e }
  L.off = false
  if (!rev) { L.news++; L.games.clear(); L.extras = null; L.gone = {} } else if (rev !== L.rev) {
    const list = async (bare, use) => { let cursor; do { const r = await space('listRecords', { collection: ROOT + '.game', limit: bare ? 1000 : 50, ...(bare ? { excludeValues: true } : {}), ...(cursor ? { cursor } : {}) }), some = r.records || []; some.forEach(x => use(x.rkey || String(x.uri).split('/').pop(), x)); cursor = some.length && r.cursor !== cursor ? r.cursor : null } while (cursor) }
    const there = new Map(); await list(true, (k, x) => there.set(k, x.cid))
    for (const k of [...L.games.keys()]) if (!there.has(k)) { L.games.delete(k); L.news++ }
    const news = [...there].filter(([k, c]) => (L.games.has(k) ? L.games.get(k).cid : L.gone[k]) !== c).map(x => x[0])
    if (news.length) L.news++
    if (news.length > 20) await list(false, (k, x) => taken(k, x.cid, x.value)); else await Promise.all(news.map(k => turn(() => row('game', k)).then(r => r && taken(k, r.cid, r.value))))
    const rest = (await row('extras', 'self') || {}).value || null; if (JSON.stringify(rest) !== JSON.stringify(L.extras || null)) L.news++; L.extras = rest; hush()
  }
  L.rev = rev; L.at = Date.now(); await keepL(); return L
})().finally(() => { reading = null })
/** The game in the library this title is about, or the one that was asked for by its key. Two can share a title, years apart. */
const mineOf = (title, key, year) => { if (key && L.games.has(key)) return L.games.get(key); const c = core(title), same = [...L.games.values()].filter(x => core(x.title) === c && (!year || !x.g.year || Math.abs(year - x.g.year) <= 1)); return same.sort((a, b) => b.at - a.at)[0] || null }

let writing = Promise.resolve(), last = 0
const inTurn = work => { const next = writing.catch(none).then(work); writing = next; return next }
const freshKey = () => { last = Math.max(Date.now() * 1000, last + 1); let n = BigInt(last) << 10n | 9n, out = ''; for (let i = 0; i < 13; i++) { out = '234567abcdefghijklmnopqrstuvwxyz'[Number(n & 31n)] + out; n >>= 5n } return out }
/** What has its usual value is not written, as in the app. */
const USUAL = { shelf: 'BACKLOG', state: 'IN_PROGRESS', startingMinutes: 0 }
const slim = o => { for (const k of Object.keys(o)) if (o[k] === null || o[k] === undefined || o[k] === '' || o[k] === USUAL[k]) delete o[k]; return o }
const madeRoom = () => call('com.atproto.space.createSpace', { spaceType: ROOT + '.library', skey: 'self', policy: { $type: 'com.atproto.personalspace.policy' } }).catch(x => { if (x.code !== 'SpaceAlreadyExists') throw x })
const tidy = value => { slim(value.game); for (const p of all(value.playthroughs)) { slim(p); all(p.sessions).forEach(slim) } for (const k of ['playthroughs', 'opinions']) if (value[k] && !value[k].length) delete value[k]; return value }
const store = async (key, value) => {
  tidy(value)
  const write = () => call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.game', rkey: key, record: value })
  const r = await write().catch(async e => { if (!LOST.includes(e.code)) throw e; await madeRoom(); return write() })
  taken(key, r.cid, value); L.rev = null; L.at = Date.now(); await keepL(); return L.games.get(key)
}
/** Changes a game. It is read again just before, so what a phone wrote meanwhile stays. */
const change = (key, edit) => inTurn(async () => {
  const r = await row('game', key); if (!r || r.value.gone) { L.games.delete(key); throw new Fail(0, 'Deleted') }
  const v = structuredClone(r.value); v.game = { ...v.game }; v.playthroughs = all(v.playthroughs); v.opinions = all(v.opinions); edit(v, v.game); const x = await store(key, v); x.was = r.value; return x
})
/** Changes many games in as few questions as can be. What [edit] says false to stays as it is. */
const changeMany = (keys, edit) => inTurn(async () => {
  await library(true); const todo = keys.map(k => L.games.get(k)).filter(Boolean).map(x => { const v = structuredClone(x.v); v.game = { ...v.game }; v.playthroughs = all(v.playthroughs); v.opinions = all(v.opinions); return edit(v, v.game, x) === false ? null : [x.key, tidy(v)] }).filter(Boolean)
  try { for (let i = 0; i < todo.length; i += 50) { const some = todo.slice(i, i + 50), r = await call('com.atproto.space.applyWrites', { space: room(), repo: S.me, writes: some.map(([rkey, value]) => ({ $type: 'com.atproto.space.applyWrites#update', collection: ROOT + '.game', rkey, value })) }); some.forEach(([k, v], n) => taken(k, ((r.results || [])[n] || {}).cid || '', v)) } } finally { if (todo.length) { L.rev = null; L.at = Date.now(); await keepL() } }
  return { n: todo.length }
})
/** Puts a game back as it was, unless something else changed it since. */
const restore = (x, was, to) => async () => { const cid = x.cid; if (await doing(() => inTurn(async () => { const r = await row('game', x.key); if ((r && r.cid) !== cid) throw new Fail(0, 'Moved'); return store(x.key, was) }), 'It is back')) to ? go(to) : render() }
/** Saves, says so when it did not work, and shows the page again. */
const doing = async (work, said) => { try { const out = await work(); if (said) toast(said); return out || true } catch (e) { e.code === 'Deleted' ? toast('This game was deleted on another device') : e.code === 'Moved' ? toast('This changed on another device. Open it again') : e.code === 'NotAllowed' ? toast('Sign in again to use your library here') : wrong(e); return null } }

const current = v => v.playthroughs.findLast(p => (p.state || 'IN_PROGRESS') === 'IN_PROGRESS'), again = (v, g) => (g.shelf || 'BACKLOG') === 'PLAYING' ? (g.mode === 'PAUSED' ? null : g.mode) : !current(v) && v.playthroughs.some(p => p.state === 'FINISHED') ? 'REPLAYING' : null
const lastOn = v => (v.playthroughs[v.playthroughs.length - 1] || {}).platform
const setScore = (v, g, score) => {
  const old = g.tenths ?? null, on = today(); if (score === old) return
  const latest = v.opinions[v.opinions.length - 1], days = num(g.ratedOn, -1e5, 1e6)
  if (latest && latest.changedOn === on) { if (latest.tenths === score) { v.opinions.pop(); g.tenths = score; g.place = null; g.ratedOn = latest.ratedOn ?? null; return } }
  else if (old !== null && (days === null || days <= on - 30)) v.opinions.push(slim({ tenths: old, ratedOn: days, changedOn: on }))
  g.tenths = score; g.place = null; g.ratedOn = score === null ? null : on
}
const setShelf = (v, g, to, platform, end) => {
  const on = today(), now = current(v)
  if (to === 'PLAYING') { g.mode = again(v, g); if (!now && g.progress === 100) g.progress = null; if (!now) v.playthroughs.push({ platform: platform || lastOn(v) || g.ownedOn, startedOn: on, sessions: [] }); g.upNext = g.dropReason = null; g.touchedAt = Date.now() }
  else if (to === 'FINISHED' || to === 'DROPPED') {
    if (now) { for (const p of v.playthroughs) if ((p.state || 'IN_PROGRESS') === 'IN_PROGRESS') { p.state = p === now ? to : 'DROPPED'; p.endedOn = on; delete p.rough } } else if (!v.playthroughs.some(p => p.state === to)) v.playthroughs.push({ platform: platform || g.ownedOn, state: to, sessions: [], ...end })
    g.mode = g.upNext = null; if (to === 'FINISHED') { g.progress = 100; g.dropReason = null }; g.touchedAt = Date.now()
  } else { g.mode = null; if (to !== 'BACKLOG' && to !== 'WISHLIST') g.upNext = null; g.dropReason = null }
  g.shelf = to
}
const setLog = (v, g, on, minutes, note, feel) => {
  let now = current(v); const mode = again(v, g); if (!now) v.playthroughs.push(now = { platform: lastOn(v) || g.ownedOn, startedOn: on, sessions: [] })
  now.sessions = all(now.sessions); now.sessions.push({ playedOn: on, minutes, note, feel }); g.mode = mode; g.shelf = 'PLAYING'; g.touchedAt = Date.now(); g.upNext = g.dropReason = null
}
/** How long a game usually takes, in hours: the owner's own word, then the known times, then the average. */
const lengthOf = g => { const t = ['toExtras', 'toStory', 'toAll'].map(k => num(g[k], 1, 60000)).find(Boolean), own = num(g.typicalHours, 1, 9999); return g.lengthSet || !t ? own : Math.max(1, Math.round(t / 60)) }
/** The minutes still to go in it, or null when nothing says so. */
const leftOf = x => { if (x.shelf === 'PLAYING' && x.g.mode === 'ENDLESS') return null; const spent = x.now ? x.now.before + x.now.sessions.reduce((n, s) => n + s.minutes, 0) : 0, all = lengthOf(x.g), part = num(x.g.progress, 5, 99); return all && all * 60 > spent ? all * 60 - spent : spent && part ? Math.trunc(spent * (100 - part) / part) : null }
/** Changes what belongs to no one game: goals and the settings the app keeps with them. */
const changeExtras = edit => inTurn(async () => { const had = await row('extras', 'self'), v = { $type: ROOT + '.extras', ...(had ? structuredClone(had.value) : {}) }; edit(v); await call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.extras', rkey: 'self', record: v }).catch(async e => { if (!LOST.includes(e.code)) throw e; await madeRoom(); await call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.extras', rkey: 'self', record: v }) }); L.extras = v; L.rev = null; await keepL(); return true })
/** Puts one of a list in the place of another, or takes it out. The list is read again first, so the old one is looked for by what it says. */
const swap = (v, name, old, next) => { const list = all(v[name]), same = o => JSON.stringify(Object.entries(o).sort()), i = old ? list.findIndex(o => same(o) === same(old)) : -1; if (old && i < 0) throw new Fail(0, 'Moved'); if (next) { if (i < 0) list.push(next); else list[i] = next } else list.splice(i, 1); if (list.length) v[name] = list; else delete v[name] }
/** What the owner hid in the app stays hidden here. */
const wanted = name => { const h = (L.extras && L.extras.look || {}).hidden; return !(Array.isArray(h) && h.includes(name)) }
const setLists = text => { const seen = new Set(); return text.replace(/\|/g, ' ').split(',').map(t => t.trim()).filter(t => t && !seen.has(t.toLowerCase()) && seen.add(t.toLowerCase())).sort((a, b) => a.toLowerCase() < b.toLowerCase() ? -1 : 1).join('|') }
const addGame = (found, shelf, platform, end) => inTurn(async () => {
  await library(true); const same = mineOf(found.title, null, found.year); if (same) return same
  const g = { title: found.title, year: found.year, genres: found.genres, coverUrl: found.cover, priceId: found.steam, developer: found.studio, publisher: found.publisher, touchedAt: Date.now(), ownedOn: platform, ...(found.about ? { about: found.about, aboutSource: 'WIKIPEDIA', aboutLink: found.aboutLink } : {}), ...(found.platform ? { platforms: found.platform } : {}) }, v = { $type: ROOT + '.game', game: g }
  if (shelf === 'PLAYING') v.playthroughs = [{ platform, startedOn: today(), sessions: [] }]; else if (shelf === 'FINISHED' || shelf === 'DROPPED') v.playthroughs = [{ platform, state: shelf, sessions: [], ...end }]; if (shelf === 'FINISHED') g.progress = 100
  g.shelf = shelf; return store(freshKey(), v)
})

// Pictures

const web = url => typeof url === 'string' && /^https:\/\/[^\s"'<>]+$/.test(url) ? url : null, steamArt = (id, file) => id ? 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + id + '/' + file + '.jpg' : null
const own = new Map(), files = new Map()
/** A picture of the user's own is as private as the rest of the library, so it is asked for with the key and never has an address. */
const ownPicture = (x, name) => { const b = name && x.v.art && coverOf(x.v.art[name]); if (!b) return null; if (!own.has(b)) own.set(b, turn(async () => { const r = await signed('GET', 'com.atproto.space.getBlob?' + new URLSearchParams({ space: room(), repo: S.me, cid: b })); if (!r.ok) throw new Fail(r.status); const file = await r.blob(); if (!/^image\/(jpeg|png|webp)$/.test(file.type) && file.type) throw new Fail(0); const url = URL.createObjectURL(new Blob([file], { type: 'image/jpeg' })); files.set(url, file); return url }).catch(() => { own.delete(b); return null })); return own.get(b) }, ownCover = x => ownPicture(x, x.g.coverFile)
/** Where a game is in Steam's store. The app keeps its number apart while nobody has read its hours there, as a number in "steamAppId" means that Steam counts them. */
const steamIn = g => num(g.matched ? g.priceId : g.steamAppId ?? g.priceId, 1, 1e9)
const coversOf = x => { const id = steamIn(x.g), u = web(x.g.coverUrl); return u && !u.includes('rawg.io') ? [u, steamArt(id, 'library_600x900')] : [steamArt(id, 'library_600x900'), u] }
const tile = (x, badge) => { const e = boxed(x.title, x.g.coverFile ? [] : [...new Set(coversOf(x))]); e.removeAttribute('aria-hidden'); e.setAttribute('role', 'img'); e.setAttribute('aria-label', x.title + (x.score ? ', ' + points(x.score) + ' out of 10' : '')); if (x.g.coverFile) seen(e, async () => { const src = await ownCover(x), left = [src, ...coversOf(x)].filter(Boolean); if (left.length) e.append(el('img', { alt: '', src: left[0], onload() { this.classList.add('on') }, onerror() { left.shift(); if (left[0]) this.src = left[0]; else this.remove() } })) }); if (badge) e.append(el('span', 'chip', badge)); return e }
const wideOf = x => [web(x.g.wideUrl), ...wide({ steam: steamIn(x.g) }), ...coversOf(x)]
const toMine = x => '?game=' + E(x.title) + '&id=' + x.key
/** A small copy of a cover, to go with what is shared. */
const smallCover = async (x, w = 480, h = 720) => {
  for (const get of [() => ownCover(x), ...coversOf(x).filter(Boolean).map(u => () => u)]) try {
    const src = await get(); if (!src) continue
    let file = files.get(src); if (!file) { const r = await ask(src); if (!r.ok) continue; file = await r.blob() }
    const image = await createImageBitmap(file), c = el('canvas', { width: w, height: h }), k = Math.max(w / image.width, h / image.height); c.getContext('2d').drawImage(image, (w - image.width * k) / 2, (h - image.height * k) / 2, image.width * k, image.height * k)
    return await upload(await new Promise(yes => c.toBlob(yes, 'image/jpeg', .82)))
  } catch (e) { if (e.code === 'Ended') throw e }
  return null
}
/** A picture as it goes online: no wider or higher than 1600, and without what the file says about where it was taken. */
const smaller = async file => { const image = await createImageBitmap(file), k = Math.min(1, 1600 / Math.max(image.width, image.height)), c = el('canvas', { width: Math.max(1, Math.round(image.width * k)), height: Math.max(1, Math.round(image.height * k)) }); c.getContext('2d').drawImage(image, 0, 0, c.width, c.height); for (const q of [.85, .7, .5]) { const out = await new Promise(yes => c.toBlob(yes, 'image/jpeg', q)); if (out && out.size < 950000) return { file: out, width: c.width, height: c.height } } throw new Fail(0, 'TooLarge') }
const upload = async file => { const r = await read(await signed('POST', 'com.atproto.repo.uploadBlob', file, { 'Content-Type': file.type })); return r.blob }

// Finding a game. Steam's own search does not answer web pages, so names come from Wikidata, which knows the number of a game on Steam, and phone games from Apple.

const WIKI = 'https://www.wikidata.org/w/api.php', GENRES = /^(video game|computer game)$/i, KINDS_OF = ['Q7889', 'Q116774927', 'Q16070115', 'Q4393107']
const wikis = p => get(WIKI + '?' + new URLSearchParams({ format: 'json', origin: '*', ...p })), labelIn = t => cut(((t && t.labels || {}).en || (t && t.labels || {}).mul || {}).value, 200)
const claims = (t, p) => ((t.claims || {})[p] || []).filter(c => c.rank !== 'deprecated').map(c => c.mainsnak && c.mainsnak.datavalue && c.mainsnak.datavalue.value).filter(Boolean)
/** Boxes of games that are not on Steam, from the articles about them. What is wide is a logo or a scene. */
const boxesOf = async titles => {
  const r = titles.length ? await get('https://en.wikipedia.org/w/api.php?' + new URLSearchParams({ format: 'json', formatversion: 2, origin: '*', action: 'query', prop: 'pageimages', piprop: 'original', pilicense: 'any', pilimit: 50, titles: titles.join('|') })).catch(none) : null
  return new Map(((r && r.query || {}).pages || []).filter(p => p && p.original && p.original.height >= p.original.width * .95).map(p => [p.title, String(p.original.source).split('?')[0]]).filter(([, u]) => web(u) && u.startsWith('https://upload.wikimedia.org/') && !/\.svg$/i.test(u)))
}
/** It answers only so many questions a minute, so each search is two, and is asked once. Who made a game is a third, for the one that is chosen. */
const found_ = new Map(), wiki = async text => {
  const key = text.toLowerCase(); if (found_.has(key)) return found_.get(key)
  const q = wikis, hits = (await q({ action: 'query', list: 'search', srlimit: 12, srsearch: text.replace(/[^\p{L}\p{N}' ]+/gu, ' ').trim() + (/[\p{L}\p{N}]{2}$/u.test(text) ? '*' : '') + ' haswbstatement:P31=Q7889|P31=Q116774927|P31=Q16070115|P31=Q4393107' })).query
  const ids = (hits && hits.search || []).map(h => h.title).filter(t => /^Q\d+$/.test(t)); if (!ids.length) { found_.set(key, []); return [] }
  const things = (await q({ action: 'wbgetentities', ids: ids.join('|'), props: 'labels|descriptions|claims|sitelinks', sitefilter: 'enwiki', languages: 'en|mul' })).entities || {}, boxes = await boxesOf(ids.map(i => things[i]).filter(t => t && !claims(t, 'P1733').length).map(t => ((t.sitelinks || {}).enwiki || {}).title).filter(Boolean))
  const out = ids.map(i => things[i]).filter(labelIn).map(t => { const years = claims(t, 'P577').map(v => +String(v.time).slice(1, 5)).filter(y => y > 1950), steam = num(+claims(t, 'P1733')[0], 1, 1e9); return { title: labelIn(t), article: ((t.sitelinks || {}).enwiki || {}).title, year: years.length ? Math.min(...years) : null, steam, cover: steamArt(steam, 'library_600x900') || boxes.get(((t.sitelinks || {}).enwiki || {}).title) || null, says: cut(((t.descriptions || {}).en || {}).value, 100).replace(/^\d{4} /, '').replace(/^./, c => c.toUpperCase()), more: ['P178', 'P123', 'P136'].map(p => claims(t, p).slice(0, 3).map(v => v.id).filter(i => /^Q\d+$/.test(i || ''))) } })
  found_.set(key, out); return out
}
const genresIn = kinds => kinds.filter(n => !GENRES.test(n)).map(n => big(n.replace(/ (video )?game$/i, '').replace(/,/g, ' '))).join(', ')
/** The start of the article about a game. Only one that says it is about a game counts. */
const articles = new Map(), articleOf = async names => {
  const key = names.join('|'); if (articles.has(key)) return articles.get(key)
  const r = await get('https://en.wikipedia.org/w/api.php?' + new URLSearchParams({ format: 'json', formatversion: 2, origin: '*', action: 'query', redirects: 1, prop: 'extracts|description', exintro: 1, explaintext: 1, exlimit: 'max', titles: key })), p = ((r.query || {}).pages || []).filter(p => p && cut(p.extract, 20) && /game|visual novel/i.test(p.description || '')).sort((a, b) => /\(.*game\)$/.test(b.title) - /\(.*game\)$/.test(a.title))[0]
  const out = p ? { about: cut(p.extract.replace(/\n+/g, '\n\n'), 4000, true), aboutLink: 'https://en.wikipedia.org/wiki/' + E(p.title.replace(/ /g, '_')) } : null; articles.set(key, out); return out
}
/** Fills in who made it, its genres and what it is about. Without an answer the game is added all the same. */
const learned = async g => {
  if (g.article) g = { ...g, ...await articleOf([g.article]).catch(none) }
  if (!g.more || !g.more.flat().length) return g
  const e = (await wikis({ action: 'wbgetentities', ids: [...new Set(g.more.flat())].join('|'), props: 'labels', languages: 'en|mul' }).catch(none) || {}).entities || {}, [made, sold, kinds] = g.more.map(l => l.map(i => labelIn(e[i])).filter(Boolean))
  return { ...g, studio: made[0], publisher: sold[0], genres: genresIn(kinds) }
}
const phones = async text => ((await get('https://itunes.apple.com/search?' + new URLSearchParams({ term: text, entity: 'software', genreId: 6014, limit: 25 }))).results || []).filter(a => a && (a.genreIds || []).includes('6014') && cut(a.trackName, 200)).slice(0, 6).map(a => ({ title: cut(a.trackName, 200), year: num(+String(a.releaseDate).slice(0, 4), 1950, 2100), cover: null, icon: web(a.artworkUrl100), studio: cut(a.artistName, 80), genres: all((a.genres || []).map(n => ({ n }))).map(o => cut(o.n, 40)).filter(n => n && n !== 'Games').slice(0, 2).join(', '), platform: 'iPhone', phone: true }))

// Its pages

const pickOne = (options, chosen, does, label) => { const e = el('div', { class: 'chips', role: 'group', 'aria-label': label }, options.map(([id, text]) => el('button', { type: 'button', 'aria-pressed': String(id === chosen), onclick: () => { for (const b of e.children) b.setAttribute('aria-pressed', String(b.dataset.id === id)); does(id) }, 'data-id': id }, text))); return e }
const labelledGroup = (text, e) => el('div', 'labelled', el('span', '', text), e)
const labelled = (text, field) => el('label', 'labelled', el('span', '', text), field)
const field = (value, more) => el('input', { type: 'text', value, maxlength: 200, autocomplete: 'off', ...more })
const done = (shut, text, bad) => el('div', 'answers', bad || el('button', { class: 'button quiet', type: 'button', onclick: () => shut('') }, 'Cancel'), el('button', { class: 'button', type: 'submit' }, text))
/** A small window with a form in it. Resolves with true when it was sent. */
const asking = (title, inside, save, text = 'Save', extra) => sheet(title, shut => el('form', { class: 'form', onsubmit: e => { e.preventDefault(); if (save() !== false) shut('yes') } }, ...inside, done(shut, text, extra && extra(shut)))).then(r => r === 'yes' || r)
const platformField = value => { const list = el('datalist', { id: 'platforms' }, [...new Set([...[...L.games.values()].map(x => x.platform).filter(Boolean), ...PLATFORMS])].map(p => el('option', { value: p }))), f = field(value, { list: 'platforms', maxlength: 60 }); return [f, el('span', '', labelled('Played on', f), list)] }

const pickFrom = (options, chosen) => { const e = el('select', '', options.map(([id, text]) => el('option', { value: id }, text))); e.value = chosen; return e }
const COPIES = OWNED, PLANS = { GAME_PASS: 'Game Pass', PS_PLUS: 'PS Plus', SWITCH_ONLINE: 'Switch Online', EA_PLAY: 'EA Play', UBISOFT: 'Ubisoft+', OTHER: 'Another' }
/** Several of them, or none. */
const pickMany = (options, chosen, label) => el('div', { class: 'chips', role: 'group', 'aria-label': label }, options.map(([id, text]) => el('button', { type: 'button', 'aria-pressed': String(chosen.has(id)), onclick: e => { const on = !chosen.has(id); if (on) chosen.add(id); else chosen.delete(id); e.target.setAttribute('aria-pressed', String(on)) } }, text)))
/** The day something ended, or only its month or year. */
const endText = p => p.rough === 'YEAR' ? isoDay(p.ended).slice(0, 4) : p.rough === 'MONTH' ? new Date(p.ended * 864e5).toLocaleDateString(undefined, { timeZone: 'UTC', month: 'long', year: 'numeric' }) : dayText(p.ended)
const endField = (on, rough, label = 'Ended') => {
  const d = el('input', { type: 'date', value: on === null ? '' : isoDay(on), max: isoDay(today()) }), how = pickFrom([['', 'To the day'], ['MONTH', 'Only the month'], ['YEAR', 'Only the year']], rough || ''), e = el('div', 'side-by-side', labelled(label, d), labelled('Known', how))
  return { e, d, value: () => { const n = dayIn(d.value), t = d.value, r = how.value; return n === null ? { endedOn: null, rough: null } : { endedOn: r === 'YEAR' ? dayIn(t.slice(0, 4) + '-01-01') : r === 'MONTH' ? dayIn(t.slice(0, 7) + '-01') : n, rough: r || null } } }
}
/** When it was finished, for a game nobody logged. Null when the user thought better of it. */
const askEnd = async title => { const f = endField(today(), null, 'Finished'); return await asking('When did you finish ' + title + '?', [f.e, el('p', 'muted small', 'Leave it empty if you do not remember.')], () => true) === true ? f.value() : null }
const needsEnd = (to, x) => to === 'FINISHED' && !(x && (x.now || x.plays.some(p => p.state === 'FINISHED')))
const STAGES = { IN_PROGRESS: 'In progress', FINISHED: 'Finished', DROPPED: 'Dropped' }
/** One time through a game: what it was played on, how it ended, and when. */
const playthrough = async (x, n) => {
  const fresh = n === x.plays.length, p = x.plays[n] || { raw: {}, state: 'FINISHED', platform: x.platform, started: null, ended: null, rough: null, before: 0, sessions: [] }, [on, onField] = platformField(p.platform), from = el('input', { type: 'date', value: p.started === null ? '' : isoDay(p.started), max: isoDay(today()) }), until_ = endField(p.ended, p.rough), to = until_.d, until = until_.e, h = el('input', { type: 'number', min: 0, max: 99999, inputmode: 'numeric', value: Math.floor(p.before / 60) }), m = el('input', { type: 'number', min: 0, max: 59, inputmode: 'numeric', value: p.before % 60 }), bad = el('p', { class: 'problem', role: 'alert' })
  let state = p.state; const stage = id => { if (id !== 'IN_PROGRESS' && state === 'IN_PROGRESS' && !to.value) to.value = isoDay(today()); state = id; until.hidden = id === 'IN_PROGRESS' }; stage(state)
  const r = await asking(fresh ? 'Add a playthrough' : x.plays.length > 1 ? nth(n) : 'Playthrough', [pickOne(Object.entries(STAGES), state, stage, 'How it stands'), onField, labelled('Started', from), until, el('div', 'side-by-side', labelled('Hours before', h), labelled('Minutes', m)), bad], () => { const wrong_ = !until.hidden && from.value && to.value && to.value < from.value; bad.textContent = wrong_ ? 'The end date is before the start date' : ''; return !wrong_ }, 'Save', fresh ? null : shut => el('button', { class: 'button quiet', type: 'button', onclick: () => shut('delete') }, 'Delete'))
  if (!r) return
  const now_ = await doing(() => change(x.key, (v, g) => {
    if (fresh) { const o = { platform: on.value.trim(), state, startedOn: dayIn(from.value), ...(state === 'IN_PROGRESS' ? {} : until_.value()), startingMinutes: Math.max(0, (+h.value || 0) * 60 + (+m.value || 0)), sessions: [] }; v.playthroughs.push(o); if (state === 'IN_PROGRESS' || g.shelf !== 'PLAYING' && state === 'FINISHED') g.shelf = current(v) ? 'PLAYING' : state; if (g.shelf === 'FINISHED') g.progress = 100; return }
    const o = v.playthroughs[n], was = p.raw; if (!o || ['state', 'platform', 'startedOn', 'endedOn'].some(k => (o[k] ?? '') !== (was[k] ?? ''))) throw new Fail(0, 'Moved')
    if (r === 'delete') return v.playthroughs.splice(n, 1)
    Object.assign(o, { platform: on.value.trim(), state, startedOn: dayIn(from.value), ...(state === 'IN_PROGRESS' ? { endedOn: null, rough: null } : until_.value()), startingMinutes: Math.max(0, (+h.value || 0) * 60 + (+m.value || 0)) })
    if (state !== p.state) { g.shelf = current(v) ? 'PLAYING' : state; if (g.shelf !== 'PLAYING') g.mode = null }
  })); if (!now_) return
  toast(r === 'delete' ? 'Deleted' : 'Saved', r === 'delete' ? restore(now_, now_.was) : null); render()
}
const nth = n => (['First', 'Second', 'Third', 'Fourth', 'Fifth'][n] || 'Later') + ' playthrough'
/** In the order given, all others out of it. Only games that stand somewhere else than before are written. */
const setTurns = keys => changeMany([...L.games.values()].filter(x => { const i = keys.indexOf(x.key); return (x.g.upNext ?? null) !== (i < 0 ? null : i) }).map(x => x.key), (v, g, x) => { const i = keys.indexOf(x.key); g.upNext = i < 0 ? null : i })
/** One save of the order after another. */
let ordering = Promise.resolve()
const inOrder = work => { const next = ordering.catch(none).then(work); ordering = next; return next }
const turns = () => [...L.games.values()].filter(x => (x.shelf === 'BACKLOG' || x.shelf === 'WISHLIST') && num(x.g.upNext, 0, 1e6) !== null).sort((a, b) => a.g.upNext - b.g.upNext)

const logTime = async (x, had) => {
  const usual = had ? had.minutes : (x.sessions[0] || {}).minutes || 60, on = el('input', { type: 'date', value: isoDay(had ? had.on : today()), max: isoDay(today()), required: true }), h = el('input', { type: 'number', min: 0, max: 24, inputmode: 'numeric', value: Math.floor(usual / 60) }), m = el('input', { type: 'number', min: 0, max: 59, inputmode: 'numeric', value: usual % 60 }), note = el('textarea', { rows: 3, maxlength: 5000 }); note.value = had ? had.note : ''
  let feel = had ? had.feel : ''; const fixed = had && had.source, bad = el('p', { class: 'problem', role: 'alert' }), minutes = () => Math.min(1440, (+h.value || 0) * 60 + (+m.value || 0))
  const r = await asking(had ? 'Edit entry' : 'Log time', [...(fixed ? [el('p', 'muted small', time(had.minutes) + ' on ' + dayText(had.on) + ', ' + big(fixed.replace(/^From/, 'from')))] : [el('div', 'side-by-side', labelled('Day', on), labelled('Hours', h), labelled('Minutes', m))]), pickOne(Object.entries(FEELS), feel, id => { feel = id }, 'How was it'), labelled('Note (optional)', note), had && had.photos.length ? photosOf(x, had, 'shots') : '', bad], () => { bad.textContent = fixed ? '' : dayIn(on.value) === null ? 'Choose a day' : dayIn(on.value) > today() ? 'That day is still to come' : minutes() > 0 || had && !had.minutes ? '' : 'Enter how long you played'; return !bad.textContent }, 'Save', had && !fixed ? shut => el('button', { class: 'button quiet', type: 'button', onclick: () => shut('delete') }, 'Delete') : null)
  if (!r) return
  const find = v => { const s = all((v.playthroughs[had.play] || {}).sessions), i = s.findIndex(o => o.playedOn === had.raw.playedOn && o.minutes === had.raw.minutes && (o.note || '') === (had.raw.note || '')); if (i < 0) throw new Fail(0, 'Moved'); return [v.playthroughs[had.play], i] }
  const now_ = await doing(() => change(x.key, (v, g) => {
    if (!had) return setLog(v, g, dayIn(on.value), minutes(), note.value.trim(), feel)
    const [p, i] = find(v); if (r === 'delete') p.sessions.splice(i, 1); else Object.assign(p.sessions[i], { note: note.value.trim(), feel, ...(fixed ? {} : { playedOn: dayIn(on.value), minutes: minutes() }) })
  })); if (!now_) return
  if (r === 'delete') toast('Deleted', restore(now_, now_.was)); else if (!had) toast('Logged ' + time(minutes())); tellAlong(x.title); render()
}
const details = async x => {
  const g = x.g, title = field(x.title, { required: true }), year = el('input', { type: 'number', min: 1950, max: 2100, value: g.year || '' }), [on, onField] = platformField(x.platform), lists = field(x.lists.join(', '), { placeholder: 'Cozy, Co-op', maxlength: 500 }), genres = field(x.genres.join(', '), { maxlength: 300 }), length = el('input', { type: 'number', min: 1, max: 9999, value: lengthOf(g) || '' }), far = el('input', { type: 'number', min: 0, max: 100, value: g.progress ?? '' }), copy = pickFrom([['', 'Not set'], ...Object.entries(COPIES)], g.ownership || ''), plan = pickFrom([['', 'Not set'], ...Object.entries(PLANS)], g.service || ''), planned = labelled('Subscription', plan), others = words(String(g.moreCopies || '').replace(/\n/g, '\u0000'), '\u0000').map(l => { const i = l.lastIndexOf('|'); return i < 0 ? [l, ''] : [l.slice(0, i), l.slice(i + 1)] }), also = field(others.map(o => o[0]).join(', '), { placeholder: 'PC, Nintendo Switch', maxlength: 300 })
  copy.onchange = () => { planned.hidden = copy.value !== 'SUBSCRIPTION' }; copy.onchange()
  if (await asking('Edit details', [labelled('Title', title), el('div', 'side-by-side', labelled('Year', year), labelled('Usual hours', length), labelled('Progress, %', far)), onField, labelled('Owned as', copy), planned, labelled('Also owned on', also), labelled('Genres', genres), labelled('Lists', lists)], () => !!title.value.trim()) !== true) return
  if (await doing(() => change(x.key, (v, g) => {
    // Only what was changed here is written, so an edit on the phone in the meantime stays.
    if (title.value.trim() !== x.title) { g.title = title.value.trim(); g.releaseSet = undefined }
    const whole = (f, low, high) => f.value === '' ? null : num(+f.value, low, high); const y = whole(year, 1950, 2100), t = whole(length, 1, 9999), p = whole(far, 0, 100)
    if (y !== (x.g.year ?? null)) g.year = y; if (t !== lengthOf(x.g)) { g.typicalHours = t; g.lengthSet = t !== null || undefined }; if (copy.value !== (x.g.ownership || '')) g.ownership = copy.value; if (!planned.hidden && plan.value !== (x.g.service || '')) g.service = plan.value; if (p !== (x.g.progress ?? null)) g.progress = p
    if (genres.value.trim() !== x.genres.join(', ')) g.genres = words(genres.value, ',').join(', '); if (lists.value.trim() !== x.lists.join(', ')) g.lists = setLists(lists.value)
    if (on.value.trim() !== x.platform) { const p = current(v) || v.playthroughs[v.playthroughs.length - 1]; if (p) p.platform = on.value.trim(); if (!p || !g.ownedOn || g.ownedOn === x.platform) g.ownedOn = on.value.trim() }
    if (also.value.trim() !== others.map(o => o[0]).join(', ')) g.moreCopies = words(also.value.replace(/\|/g, ' '), ',').map(n => n + '|' + (others.find(o => o[0].toLowerCase() === n.toLowerCase()) || ['', ''])[1]).join('\n')
  }))) { const now = L.games.get(x.key); if (now && now.title !== x.title) go(toMine(now)); else render() }
}
const feelsOf = g => [...words(g.moods, '|').filter(m => MOODS.includes(m)), ...(PACES[g.pace] ? [PACES[g.pace]] : [])]
const review = async x => {
  const text = el('textarea', { rows: 8, maxlength: 3000, 'aria-label': 'Your review' }), moods = new Set(words(x.g.moods, '|')), who = el('p', 'muted small'); text.value = cut(x.g.review, 20000, true); let pace = x.g.pace || ''
  const says = out => { who.textContent = x.g.secret ? 'Only you see it, as this game is private.' : out || (L.extras && L.extras.people || {}).rates === 'EVERYONE' && !x.g.review && !x.score ? 'Everyone on Backlit sees it.' : 'Only you see it until you share the game.' }; says(false); if (!x.g.secret) ratingsOf(x.title).then(r => says(r.length > 0), none)
  if (await asking('Review', [text, labelledGroup('How it feels', pickMany(MOODS.map(m => [m, m]), moods, 'How it feels')), labelledGroup('Pace', pickOne([['', 'Not set'], ...Object.entries(PACES)], pace, id => { pace = id }, 'Pace')), who], () => true) !== true) return
  if (await doing(() => change(x.key, (v, g) => { g.review = text.value.trim(); g.moods = MOODS.filter(m => moods.has(m)).join('|'); g.pace = pace }))) { await follows(x.key); render() }
}
const remove = async x => { if (await sure('Delete ' + x.title + '?', 'Its scores, notes and hours go too, here and in the app.', 'Delete')) { const was = x.v, cid = await doing(() => inTurn(async () => { const r = await call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.game', rkey: x.key, record: { $type: ROOT + '.game', gone: true } }); L.games.delete(x.key); L.rev = null; await keepL(); return r.cid || 'gone' })); if (cid) { go('?show=library'); toast('Deleted ' + x.title, restore({ key: x.key, cid }, was, toMine(x))) } } }

// Sharing from it

const KINDS = { PLAYING: 'started', FINISHED: 'finished', BACKLOG: 'planned', WISHLIST: 'wished', DROPPED: 'dropped' }
const ratingsOf = async title => (await postsBy(S.me, 100)).filter(p => p.rating && core(p.title) === core(title))
const shareGame = async (x, { spoilers, bluesky, rating, cover, shot, carried }) => {
  const g = x.g, mark = await markOf(x.title), text = cut(g.review, 3000, true), old = rating ? await ratingsOf(x.title) : [], key = freshKey(), id = n => num(g[n], 1, 1e12), kind = KINDS[x.shelf], uri = 'at://' + S.me + '/' + ROOT + '.share/' + key
  const art = cover === undefined ? await smallCover(x) : cover; let post = null
  if (bluesky) post = (await call('com.atproto.repo.createRecord', { repo: S.me, collection: POST, record: { $type: POST, text: [...(big(DOES[kind]) + ' ' + x.title + (x.score ? '. ' + points(x.score) + ' out of 10.' : '.') + (text && !spoilers ? '\n\n' + text : ''))].slice(0, 290).join(''), createdAt: now(), embed: { $type: 'app.bsky.embed.external', external: { uri: linkTo(S.me, key), title: x.title, description: 'Shared from Backlit', ...(art ? { thumb: art } : {}) } } } })).uri
  await call('com.atproto.repo.createRecord', { repo: S.me, collection: ROOT + '.share', rkey: key, record: { $type: ROOT + '.share', app: MARK, about: mark, ...(rating ? { rating: true, ...(x.score ? { scored: 'backlit:score/' + x.score } : {}), ...(text ? { said: mark } : {}), ...(feelsOf(g).length ? { feels: feelsOf(g).map(feelMark) } : {}) } : {}), kind,
    game: slim({ title: x.title, year: num(g.year, 1950, 2100), steam: steamIn(g), igdb: id('igdbId'), rawg: id('rawgId'), studio: cut(g.developer || g.publisher, 80).split('|')[0] }), ...slim({ score: x.score, before: old[0] && old[0].score !== x.score ? old[0].score : null, minutes: x.minutes || null, platform: x.platform, text, spoilers: spoilers && (text || shot) ? true : null, shot, progress: x.shelf === 'PLAYING' ? num(g.progress, 1, 99) : null, cover: art, bluesky: post }), createdAt: now() } })
  // An older rating makes room. What someone liked or answered stays as an ordinary post, and no longer counts.
  for (const p of old) try { await listen(p, 5, true); if (!hearts(p.uri) && !talkOf(p.uri).length && !p.bluesky && (!p.shot || carried)) await erase(p.uri); else { const { value: v } = await record(S.me, 'share', p.key), { rating: a, scored: b, said: c, feels: f, $type: d, ...rest } = v; await put('share', p.key, rest) } } catch (e) { }
  delete S.theirs[S.me]; S.wall = null; following = null; return keepPost(await fetchPost(S.me, key).catch(none))
}
/** A rating that is out follows the library. Of the others only the first score of a game goes out, where the user sends all of them, and never a review that was only theirs so far. */
const follows = async (key, first) => {
  const x = L.games.get(key), people = L.extras && L.extras.people || {}; if (!x || x.g.secret || !x.score && !x.g.review) return
  try { const old = (await ratingsOf(x.title))[0]; if (!old && (!first || x.g.review || people.rates !== 'EVERYONE') || old && old.score === x.score && old.words === cut(x.g.review, 3000, true) && old.feels.join() === feelsOf(x.g).join()) return; const had = old && (old.cover || old.shot) ? (await record(S.me, 'share', old.key)).value : {}; await shareGame(x, { rating: true, spoilers: old && old.spoilers, cover: had.cover, shot: had.shot, carried: true }); toast('Your rating of ' + x.title + ' is updated for everyone') } catch (e) { wrong(e) }
}
const share = async x => {
  const text = !!cut(x.g.review, 20), spoilers = el('input', { type: 'checkbox' }), too = el('input', { type: 'checkbox' }), shows = [SHELF[x.shelf], x.score && points(x.score), x.minutes && time(x.minutes), text && 'your review'].filter(Boolean).join(', ')
  const file = el('input', { type: 'file', accept: 'image/*', hidden: true }), look = el('div', 'preview shot'), pick = el('button', { class: 'button quiet', type: 'button', onclick: () => { if (!shot) return file.click(); shot = null; paint() } }), hide = el('label', 'tick', spoilers, 'Hide spoilers behind a tap'); let shot = null
  const paint = () => { hide.hidden = !text && !shot; look.hidden = !shot; look.replaceChildren(shot ? el('img', { alt: 'The screenshot to share', src: shot.src }) : ''); pick.textContent = shot ? 'Remove screenshot' : 'Add a screenshot' }; paint()
  file.onchange = async () => { const f = file.files[0]; file.value = ''; if (!f) return; try { const s = await smaller(f); shot = { ...s, src: URL.createObjectURL(s.file) } } catch (e) { toast('This picture cannot be opened') } paint() }
  const ok = await asking('Share ' + x.title, [el('p', 'muted', 'Everyone on Backlit sees: ' + shows + '.'), look, pick, file, hide, el('label', 'tick', too, 'Post it on Bluesky too')], () => true, 'Share'); if (shot) URL.revokeObjectURL(shot.src); if (ok !== true) return
  toast('Sharing'); const p = await doing(async () => shareGame(x, { spoilers: spoilers.checked, bluesky: too.checked, rating: !!x.score || text, shot: shot && { image: await upload(shot.file), width: shot.width, height: shot.height } }), 'Shared'); if (p && p.key) go(toPost(p))
}

const offline = () => el('p', { class: 'muted small offline', role: 'status' }, 'You are offline. You can look, but not change anything.')
/** A score is set anywhere on its blocks. An iPhone moves a slider only by its thumb, which is not to be seen here, so the finger is read by hand. */
const slideOf = (bars, range) => {
  const slide = el('div', 'slide', bars, range), put = n => { range.value = n; range.dispatchEvent(new Event('input')) }, at = e => { const r = slide.getBoundingClientRect(); put(Math.round(Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) * 100)) }; let before = null
  slide.onmousedown = e => e.preventDefault()
  slide.onpointerdown = e => { if (e.button) return; before = range.value; slide.setPointerCapture(e.pointerId); range.focus({ preventScroll: true }); at(e) }
  slide.onpointermove = e => { if (before !== null) at(e) }
  slide.onpointerup = () => { if (before === null) return; before = null; range.dispatchEvent(new Event('change')) }
  // The page is being scrolled instead.
  slide.onpointercancel = () => { if (before !== null) put(before); before = null }
  return slide
}
/** The part of a game's page that is the visitor's own. */
const ownPart = x => {
  const figure = el('span', 'figure', x.score ? points(x.score) : 'No score'), range = el('input', { type: 'range', min: 0, max: 100, value: x.score || 0, 'aria-label': 'Your score' }), bars = el('span', 'blocks'), late = n => { figure.textContent = n ? points(n) : 'No score'; bars.replaceChildren(...blocks(n || 0).childNodes); range.setAttribute('aria-valuetext', n ? points(n) + ' out of 10' : 'No score') }
  let wait; range.oninput = () => late(+range.value); range.onchange = () => { clearTimeout(wait); const n = +range.value || null; wait = setTimeout(async () => { if (n === x.score) return; const first = x.score === null; if (await doing(() => change(x.key, (v, g) => setScore(v, g, n)))) { x = L.games.get(x.key) || x; await follows(x.key, first) } else late(x.score) }, 700) }; late(x.score)
  const log = x.sessions, some = n => log.slice(0, n).map(s => el('button', { class: 'entry', onclick: () => logTime(x, s) }, el('span', '', el('span', 'item', dayText(s.on)), s.note ? el('span', 'muted small quote', s.note) : null, s.photos.length ? photosOf(x, s, 'little') : null), el('span', 'muted', [s.minutes ? time(s.minutes) : '', s.feel && FEELS[s.feel]].filter(Boolean).join(', ')))), entries = el('div', 'entries', some(5)); if (log.length > 5) entries.append(el('button', { class: 'button quiet more', onclick: () => entries.replaceChildren(...some(500)) }, 'All ' + log.length + ' entries'))
  const steps = all(x.v.steps).filter(s => cut(s.text, 300)), ticked = el('span', 'item'), count = () => { ticked.textContent = 'Checklist, ' + steps.filter(s => s.done).length + ' of ' + steps.length }, shots = words(String(x.g.screenshots || '').replace(/\n/g, '|'), '|').filter(web).slice(0, 12), about = cut(x.g.about, 6000, true), hours = [['Story', x.g.toStory], ['With extras', x.g.toExtras], ['Everything', x.g.toAll]].filter(([, n]) => num(n, 1, 1e6)), text = cut(x.g.review, 20000, true)
  count()
  const part = el('section', { class: 'mine', 'aria-label': 'In your library' },
    pickOne(Object.entries(SHELF), x.shelf, async to => { if (to === x.shelf) return; const end = needsEnd(to, x) ? await askEnd(x.title) : undefined; if (end !== null && await doing(() => change(x.key, (v, g) => setShelf(v, g, to, undefined, end)))) tellAlong(x.title); render() }, 'Shelf'),
    x.shelf === 'PLAYING' ? pickOne([['', 'For the first time'], ...Object.entries(MODES)], x.g.mode || '', id => { if (id === 'REPLAYING' && !x.now) return; doing(() => change(x.key, (v, g) => { g.mode = id })) }, 'How you play it') : x.shelf === 'DROPPED' ? labelledGroup('Dropped because', pickOne([['', 'Not set'], ...Object.entries(REASONS)], x.g.dropReason || '', id => doing(() => change(x.key, (v, g) => { g.dropReason = id })), 'Dropped because')) : '',
    el('div', 'pane rate', el('div', 'line', el('span', 'item', 'Your score'), figure), slideOf(bars, range), feelsOf(x.g).length ? el('p', 'muted small', feelsOf(x.g).map(feelChip).join(', ')) : ''),
    text ? el('div', 'pane', el('div', 'line', el('span', 'item', 'Your review'), round('Edit', 'Edit your review', () => review(x))), el('p', 'words', text)) : '',
    el('div', 'pair-of', text ? '' : el('button', { class: 'button quiet', onclick: () => review(x) }, 'Write a review'), el('button', { class: 'button quiet', onclick: () => logTime(x) }, 'Log time'), x.g.secret ? '' : el('button', { class: 'button quiet', onclick: () => share(x) }, 'Share')),
    x.minutes || log.length ? el('div', 'pane', el('div', 'line', el('span', 'item', time(x.minutes) + ' played'), el('span', 'muted', [x.platform, num(x.g.progress, 1, 100) && x.g.progress + '%'].filter(Boolean).join(', '))), entries) : '',
    x.plays.length ? el('div', 'pane', el('span', 'item', x.plays.length > 1 ? 'Playthroughs' : 'Playthrough'), el('div', 'entries', x.plays.map((p, i) => { const sum = p.before + p.sessions.reduce((n, s) => n + s.minutes, 0), days = p.ended !== null ? endText(p) : p.started !== null ? 'since ' + dayText(p.started) : ''; return el('button', { class: 'entry', onclick: () => playthrough(x, i) }, el('span', '', el('span', 'item', x.plays.length > 1 ? nth(i) : STAGES[p.state] || STAGES.IN_PROGRESS), el('span', 'muted small quote', [x.plays.length > 1 && STAGES[p.state], days && big(days), p.platform].filter(Boolean).join(', '))), el('span', 'muted', sum ? time(sum) : 'Edit')) })), el('button', { class: 'button quiet more', onclick: () => playthrough(x, x.plays.length) }, 'Add a playthrough')) : x.shelf === 'FINISHED' || x.shelf === 'DROPPED' ? el('button', { class: 'button quiet wide', onclick: () => playthrough(x, 0) }, 'Add a playthrough') : '',
    addOns(x),
    steps.length ? el('div', 'pane', ticked, steps.map(s => el('label', 'tick', el('input', { type: 'checkbox', checked: !!s.done, onchange: e => { const on = e.target.checked; s.done = on; count(); doing(() => change(x.key, v => { const o = all(v.steps).find(o => o.text === s.text && o.kind === s.kind); if (o) { if (on) { o.done = true; o.doneOn = today() } else { delete o.done; delete o.doneOn } } })) } }), cut(s.text, 300)))) : '',
    hours.length ? el('div', 'pane', el('span', 'item', 'How long to beat'), el('div', 'numbers', hours.map(([l, n]) => el('p', '', el('b', '', String(Math.round(n / 60)) + ' h'), el('span', 'muted small', l))))) : '',
    num(x.g.featsAll, 1, 1e5) ? el('div', 'pane', el('div', 'line', el('span', 'item', 'Achievements'), el('span', 'muted', (num(x.g.featsDone, 0, 1e5) || 0) + ' of ' + x.g.featsAll))) : '',
    about ? el('details', 'pane', el('summary', 'item', 'About'), el('p', '', about)) : whatItIs(x), shots.length ? el('div', 'shots', shots.map(s => el('img', { alt: 'Screenshot of ' + x.title, src: s, loading: 'lazy', onerror() { this.remove() } }))) : '')
  if (L.off) { part.querySelectorAll('button:not(.more), input').forEach(b => { b.disabled = true }); part.querySelectorAll('.pair-of, .round').forEach(b => b.remove()); part.prepend(offline()) }
  return part
}
const ownMenu = x => choose(x.title, [['Edit details', () => details(x)], ...(x.shelf === 'BACKLOG' || x.shelf === 'WISHLIST' ? [turns().some(o => o.key === x.key) ? ['Take out of Up next', () => doing(() => setTurns(turns().map(o => o.key).filter(k => k !== x.key)), 'Taken out of Up next')] : ['Add to Up next', () => doing(() => setTurns([...turns().map(o => o.key), x.key]), 'Added to Up next')]] : []), ['Change the cover', () => chooseCover(x)], ...(x.g.secret ? [] : [['Play it along with others', () => playAlong(x)]]),
  [x.g.secret ? 'Stop keeping it private' : 'Keep it private', () => doing(() => change(x.key, (v, g) => { g.secret = x.g.secret ? undefined : true }), x.g.secret ? x.title + ' is no longer private' : 'Only you see ' + x.title + ' now').then(ok => ok && render())],
  (on => [on ? 'Show posts about it again' : 'Mute posts about it', () => doing(() => changeExtras(v => { const p = { ...v.people }, games = { ...p.mutedGames }; if (on) delete games[core(x.title)]; else games[core(x.title)] = x.title; if (Object.keys(games).length) p.mutedGames = games; else delete p.mutedGames; v.people = p; }).then(hush).then(() => true), on ? 'Posts about it show again' : 'Posts about it no longer show in Home')])(Object.hasOwn(quiet().games, core(x.title))), ['Delete from your library', () => remove(x)]])
/** Puts a game in the library, after one question. */
const addIt = async (found, stay) => {
  const n = await sheet('Add ' + found.title, shut => el('div', 'choices', Object.entries(SHELF).map(([id, label]) => el('button', { onclick: () => shut(id) }, label)))); if (!n) return
  const end = needsEnd(n) ? await askEnd(found.title) : undefined; if (end === null) return
  const x = await doing(async () => addGame(await learned(found), n, found.platform, end)); if (x && x.key) { toast(x.shelf === n ? 'Added to ' + SHELF[n] : 'Already in your library'); if (stay) stay(x); else go(toMine(x)) }
}

/** What Wikidata knows of games by their exact names, twenty-five at a time, as it says a lot about each. Whatever it does not answer stays as it was in the file. */
const learnRows = async rows => {
  const left = new Map(), low = t => t.toLowerCase(); let failed = 0; for (const r of rows) if (!r.game.coverUrl) left.set(low(r.game.title), [...(left.get(low(r.game.title)) || []), r])
  /** Wikidata answers only so many questions a minute, so one it refuses is asked again a little later. */
  const steady = async ask_ => { for (const wait of [2000, 8000]) try { return await ask_() } catch (e) { if (e.code === 'Offline') throw e; await new Promise(go => setTimeout(go, wait)) } return ask_() }
  for (const ending of ['', ' (video game)']) for (let names = [...left.keys()]; names.length && failed < 3;) {
    const some = names.splice(0, 25)
    try {
      const r = await steady(() => wikis({ action: 'wbgetentities', sites: 'enwiki', titles: some.map(t => left.get(t)[0].game.title.replace(/[|#<>[\]{}]/g, ' ') + ending).join('|'), props: 'labels|claims|sitelinks', sitefilter: 'enwiki', languages: 'en|mul' })), name = t => ((t.sitelinks || {}).enwiki || {}).title || ''
      const games = Object.values(r.entities || {}).filter(t => name(t) && claims(t, 'P31').some(v => KINDS_OF.includes(v.id))), boxes = await boxesOf(games.filter(t => !claims(t, 'P1733').length).map(name)), ids = [...new Set(games.flatMap(t => ['P178', 'P123', 'P136'].flatMap(p => claims(t, p).slice(0, 3).map(v => v.id))))].filter(i => /^Q\d+$/.test(i || '')), labels = {}
      while (ids.length) { const part = ids.splice(0, 50).join('|'); Object.assign(labels, (await steady(() => wikis({ action: 'wbgetentities', ids: part, props: 'labels', languages: 'en|mul' }))).entities) }
      for (const t of games) {
        const key = some.find(s => s + ending === low(name(t))), years = claims(t, 'P577').map(v => +String(v.time).slice(1, 5)).filter(y => y > 1950), year = years.length ? Math.min(...years) : null, row = (left.get(key) || []).find(r => !r.game.year || !year || Math.abs(r.game.year - year) <= 1); if (!row) continue
        const g = row.game, steam = num(+claims(t, 'P1733')[0], 1, 1e9), says = p => claims(t, p).slice(0, 3).map(v => labelIn(labels[v.id])).filter(Boolean), rest = left.get(key).filter(r => r !== row); if (rest.length) left.set(key, rest); else left.delete(key)
        Object.assign(g, { year: g.year || year, priceId: g.priceId || steam, coverUrl: steamArt(steam, 'library_600x900') || boxes.get(name(t)) || null, developer: g.developer || says('P178')[0], publisher: g.publisher || says('P123')[0], genres: g.genres || genresIn(says('P136')) })
      }
    } catch (e) { failed++ }
  }
}
/** Writes many new games at once. Halves what is refused, so one bad row does not keep the others out. */
const storeAll = async (rows, tell) => {
  let n = 0; const time_ = ({ shelf, platform, minutes, started, ended, rough }) => { const state = { PLAYING: 'IN_PROGRESS', FINISHED: 'FINISHED', DROPPED: 'DROPPED' }[shelf] || (minutes > 0 ? 'IN_PROGRESS' : null), over = state !== 'IN_PROGRESS'; return state && slim({ platform, state, startedOn: started, endedOn: over ? ended : null, rough: over && ended !== null ? rough : null, startingMinutes: minutes }) }, make = ({ game, plays }) => { const g = slim({ ...game, title: cut(game.title, 200), review: cut(game.review, 20000, true), sorted: true }); return { $type: ROOT + '.game', game: g, ...(all(plays.map(time_)).length ? { playthroughs: all(plays.map(time_)) } : {}) } }
  const send = async some => {
    const write = () => call('com.atproto.space.applyWrites', { space: room(), repo: S.me, writes: some.map(([rkey, value]) => ({ $type: 'com.atproto.space.applyWrites#create', collection: ROOT + '.game', rkey, value })) })
    let r; try { r = await write().catch(async e => { if (!LOST.includes(e.code)) throw e; await madeRoom(); return write() }) } catch (e) { if (e.status !== 400 && e.status !== 413) throw e; if (some.length > 1) { const half = some.length >> 1; await send(some.slice(0, half)); await send(some.slice(half)) } return }
    some.forEach(([key, value], i) => { const x = (r.results || [])[i]; taken(key, x && x.cid || '', value) }); tell(n += some.length)
  }
  try { for (let i = 0; i < rows.length; i += 50) await send(rows.slice(i, i + 50).map(r => [freshKey(), make(r)])) } finally { L.rev = null; L.at = Date.now(); await keepL() }
  return n
}
const importFile = async file => {
  const rows = file.size < 2e7 ? rowsIn(await file.text()) : null; if (!rows) return sheet('No games found', el('p', 'muted', 'Save it as CSV with a first row of names, one of them Title.'), shut => el('div', 'answers', el('button', { class: 'button', onclick: () => shut('') }, 'OK')))
  const have = () => [...L.games.values()].map(x => [x.title, x.g.year]), fresh = () => freshRows(rows, have()); if (!await doing(() => library(true))) return
  const n = fresh().length, here = rows.filter(hadAmong(have())).length; if (!n) return toast(rows.length ? 'All of them are in your library already' : 'This file has no games in it')
  if (!await sure('Import ' + many(n, 'game', 'games') + '?', (here ? many(here, 'is', 'are') + ' in your library already. ' : '') + 'Nothing is shared.', 'Import')) return
  const stay = e => e.preventDefault(), said = t => { toast(t); clearTimeout(toast.end) }; addEventListener('beforeunload', stay); said('Looking up the games')
  try { const added = await doing(() => inTurn(async () => { await library(true); const some = fresh(); await learnRows(some).catch(none); said('Adding the games'); return { n: await storeAll(some, k => said('Added ' + k + ' of ' + some.length)) } })); if (added) { toast(added.n.toLocaleString() + ' added' + (here ? ', ' + here.toLocaleString() + ' already here' : '')); go('?show=library') } } finally { removeEventListener('beforeunload', stay) }
}
const importButton = kind => { const file = el('input', { type: 'file', accept: '.csv,.tsv,.txt,text/csv', hidden: true, onchange: () => { const f = file.files[0]; file.value = ''; if (f) importFile(f).catch(wrong) } }); return [file, el('button', { class: 'button quiet ' + (kind || ''), onclick: () => file.click() }, 'Import a spreadsheet')] }

const noLibrary = e => e.code === 'Ended' ? empty('You are signed out', '', el('button', { class: 'button', onclick: () => { needs() || render() } }, 'Sign in')) : e.code === 'NotAllowed' ? empty('Sign in again to see your library', 'This page can now show and change it. Bluesky asks you once whether it may.', el('button', { class: 'button', onclick: async b => { b.target.disabled = true; try { sessionStorage.setItem('back', location.search) } catch (x) { } try { await signIn(person(S.me).handle || S.me) } catch (x) { b.target.disabled = false; wrong(x) } } }, 'Continue with Bluesky'))
  : ['InvalidRequest', 'MethodNotImplemented', 'XRPCNotSupported'].includes(e.code) || e.status === 501 || e.status === 404 ? empty('Your server cannot keep a library yet', 'It stays on your phone until your Bluesky server can.') : empty('Your library did not load', 'Check your connection.', el('button', { class: 'button', onclick: () => render(true) }, 'Try again'))
/** The rules of a list, read as the app reads them: what fits is on it, beside what was put there by hand. */
const SYSTEMS = { PC: /^(pc|steam|windows|mac.*|linux)$/i, DECK: /steam deck/i, PLAYSTATION: /playstation|^ps ?[1-5]$|ps vita/i, XBOX: /xbox/i, SWITCH: /switch/i, PHONE: /\b(android|ios|iphone|ipad|mobile|phone|tablet)\b/i }
const fits = (r, x) => {
  const g = x.g, split = t => words(t, '|'), shelves = split(r.shelves), on = split(r.platforms), tags = split(r.tags), most = num(r.longest, 1, 9999), least = num(r.shortest, 1, 9999), score = num(r.lowest, 1, 100), h = lengthOf(g)
  if (!shelves.length && !on.length && !tags.length && !most && !least && !score && !r.unplayed && !r.service) return false
  const own = [...x.plays.map(p => p.platform), cut(g.ownedOn, 60)].filter(Boolean), systems = (own.length ? own : split(g.platforms)).map(p => Object.keys(SYSTEMS).find(k => SYSTEMS[k].test(p.trim()))), known = new Set([...x.genres, ...split(g.traits), ...split(g.moods)])
  return (!shelves.length || shelves.includes(x.shelf)) && (!on.length || systems.some(s => on.includes(s))) && tags.every(t => known.has(t)) && (!most || h && h <= most) && (!least || h && h >= least) && (!score || x.score >= score) && (!r.unplayed || !x.minutes) && (!r.service || g.ownership === 'SUBSCRIPTION' && g.service === r.service)
}
/** Every list with its rules, by name. */
const listsOf = games => { const all_ = new Map(), add = (n, r) => { const k = n.toLowerCase(); if (!all_.has(k)) all_.set(k, { name: n, rules: [] }); if (r) all_.get(k).rules.push(r) }; for (const r of all(L.extras && L.extras.smartLists)) if (cut(r.name, 60)) add(cut(r.name, 60), r); games.forEach(x => x.lists.forEach(n => add(n))); return [...all_.values()].sort((a, b) => a.name.localeCompare(b.name)) }
const onList = (l, x) => x.lists.some(n => n.toLowerCase() === l.name.toLowerCase()) || l.rules.some(r => fits(r, x))
const ORDERS = { recent: ['Last played', (a, b) => b.at - a.at], title: ['Title', (a, b) => a.title.localeCompare(b.title)], score: ['Score', (a, b) => (b.score || 0) - (a.score || 0) || a.title.localeCompare(b.title)], hours: ['Hours', (a, b) => b.minutes - a.minutes], year: ['Release', (a, b) => (b.g.year || 0) - (a.g.year || 0)] }
/** An add-on stands with its main game. Where that one is not among them, it stands for itself. */
const shown_ = some => { const here = new Set(some.map(x => x.key)); return some.filter(x => !here.has(x.v.parent)) }
const addOns = x => { const main_ = L.games.get(x.v.parent), some = [...L.games.values()].filter(o => o.v.parent === x.key); return main_ || some.length ? el('div', 'pane', el('span', 'item', main_ ? 'Part of' : 'Add-ons'), el('div', 'entries', (main_ ? [main_] : some).map(o => el('a', { class: 'entry', href: toMine(o) }, el('span', 'item', o.title), el('span', 'muted', [SHELF[o.shelf], o.score && points(o.score)].filter(Boolean).join(', ')))))) : '' }
const backlogOf = () => { const all = shown_([...L.games.values()].filter(x => x.shelf === 'BACKLOG')), next = x => num(x.g.upNext, 0, 1e6) ?? 1e7; return all.sort((a, b) => next(a) - next(b) || b.at - a.at) }
/** One game to play now. What the user put first goes first, and the rest come by taste and luck. */
const oneToPlay = () => {
  const from = backlogOf(), loved = new Map(); for (const x of L.games.values()) if (x.score >= 75) x.genres.forEach(g => loved.set(g, (loved.get(g) || 0) + 1))
  const like = x => x.genres.reduce((n, g) => n + (loved.get(g) || 0), 0) / (x.genres.length || 1), first = turns().find(x => x.shelf === 'BACKLOG'), line_ = from.map(x => [x === first ? 1e9 : Math.random() * (1 + like(x)), x]).sort((a, b) => b[0] - a[0]).map(p => p[1]); let i = 0; const into = el('div', 'picked')
  const show = () => { const x = line_[i % line_.length], why = x === first ? 'First in Up next' : x.genres.find(g => loved.has(g)); into.replaceChildren(tile(x), el('h3', '', x.title), el('p', 'muted small', [why && x !== first ? 'You like ' + why : why, lengthOf(x.g) && lengthOf(x.g) + ' h'].filter(Boolean).join(', ')), el('div', 'answers', el('button', { class: 'button quiet', disabled: line_.length < 2, onclick: () => { i++; show() } }, 'Another'), el('button', { class: 'button', onclick: async () => { if (await doing(() => change(x.key, (v, g) => setShelf(v, g, 'PLAYING')))) go(toMine(x)) } }, 'Play this'))); return into }
  return from.length ? show() : ''
}
/** Draws a page from what this browser kept, and again when the account has news. */
const opened = async (live, draw, hold, anew) => {
  if (mayKeep()) await recall(); if (!live()) return
  const there = L.games.size > 0, news = L.news, off = !!L.off; if (there) draw(); else hold()
  try { await library(anew) } catch (e) { if (live() && !(there && (e.code === 'Offline' || e.status >= 500))) main.replaceChildren(el('div', 'column', noLibrary(e))); return }
  if (live() && (!there || L.news !== news || !!L.off !== off)) { const at = document.activeElement, find = at && at.type === 'search' && main.contains(at); draw(); if (find) { const f = main.querySelector('[type=search]'); if (f) { f.focus(); f.setSelectionRange(f.value.length, f.value.length) } } }
}
/** The games themselves. What was looked for stays with the page, so Back shows it again. */
const shelves = q => {
  const games = [...L.games.values()], had = (history.state || {}).shelves || {}, into = el('div'), field_ = el('input', { type: 'search', placeholder: 'Find in your library', 'aria-label': 'Find in your library', value: had.find ?? (q.get('find') || '') }), count = id => shown_(games.filter(x => x.shelf === id)).length, whole = shown_(games)
  const lists = listsOf(games), order = el('select', { 'aria-label': 'Sort by' }, Object.entries(ORDERS).map(([id, [label]]) => el('option', { value: id }, label))), only = el('select', { 'aria-label': 'List or genre' }, el('option', { value: '' }, 'All lists and genres'), lists.map(l => el('option', { value: 'l' + l.name }, l.name)), [...new Set(games.flatMap(x => x.genres))].sort().map(n => el('option', { value: 'g' + n }, n)))
  let shelf_ = had.shelf || (q.get('list') ? 'ALL' : shelf('shelf')) || 'ALL', many_ = Math.min(had.many || 60, 2000); order.value = Object.hasOwn(ORDERS, shelf('order') || '') ? shelf('order') : 'recent'; only.value = had.only ?? (q.get('list') ? 'l' + q.get('list') : ''); if (only.selectedIndex < 0) only.value = ''
  const note = () => history.replaceState({ ...history.state, shelves: { find: field_.value, only: only.value, shelf: shelf_, many: many_ } }, '')
  const paint = anew => {
    if (anew) many_ = 60; note()
    const w = field_.value.trim().toLowerCase(), pick = only.value, list = pick[0] === 'l' && lists.find(l => l.name === pick.slice(1)), fit = games.filter(x => (w || shelf_ === 'ALL' || x.shelf === shelf_) && (!pick || (list ? onList(list, x) : x.genres.includes(pick.slice(1)))) && (!w || [x.title, x.platform, x.g.developer, x.g.review, ...x.lists, ...x.genres, ...x.sessions.map(s => s.note)].some(t => t && String(t).toLowerCase().includes(w)))), found = (w || pick ? fit : shown_(fit)).sort(ORDERS[order.value][1]), grid = el('div', 'many'), stage = !w && !pick && shelf_ === 'ALL' && games.filter(x => x.shelf === 'PLAYING').sort(ORDERS.recent[1])[0]
    const more = (from, to) => { grid.append(...found.slice(from, to).map(x => el('a', { href: toMine(x) }, tile(x, x.score ? points(x.score) : shelf_ === 'ALL' ? SHELF[x.shelf] : '')))); if (found.length > to) seen(grid.lastChild, () => { many_ = to + 60; note(); more(to, to + 60) }) }; more(0, many_)
    const top = stage && el('div', 'stage', scene(wideOf(stage)), el('div', 'over', el('div', '', el('a', { class: 'title', href: toMine(stage) }, stage.title), el('p', 'muted', [stage.platform, stage.minutes && time(stage.minutes)].filter(Boolean).join(', '))), L.off ? '' : el('button', { class: 'button', onclick: () => logTime(stage) }, 'Log time')))
    const next = shelf_ === 'BACKLOG' && !w && count('BACKLOG') ? el('a', { class: 'button quiet wide', href: '?show=next' }, 'What to play next') : null
    into.replaceChildren(...[top, next, found.length ? grid : empty(games.length ? 'Nothing here' : 'Your library is empty', games.length ? '' : 'Add the games you play, or open Backlit on your phone and it brings its library here.', games.length ? '' : el('div', 'pair-of', el('a', { class: 'button', href: '?show=add' }, 'Add a game'), ...importButton()))].filter(Boolean)); const t = into.querySelector('.stage .title'); if (t) t.style.fontSize = Math.min(48, 760 / Math.sqrt(stage.title.length + 6) / 2) + 'px'
  }
  field_.oninput = () => paint(true); only.onchange = () => paint(true); order.onchange = () => { shelf('order', order.value); paint(true) }
  main.replaceChildren(el('div', 'column wide', el('h1', 'unseen', 'Library'), el('div', 'tools', el('div', 'search', icon('Search'), field_), round('More', 'More', () => libraryMenu()), L.off ? '' : round('Add', 'Add a game', () => go('?show=add'))), L.off ? offline() : '', pickOne([['ALL', 'All ' + whole.length], ...Object.entries(SHELF).map(([id, label]) => [id, label + ' ' + count(id)])], shelf_, id => { shelf_ = id; shelf('shelf', id); paint(true) }, 'Shelf'), games.length ? el('div', 'selects', order, only) : '', into)); paint()
}
const askOthers = async () => {
  const from = backlogOf().filter(x => !x.g.secret).slice(0, 60), chosen = new Set(from.slice(0, Math.min(3, from.length)).map(x => x.key))
  const ok = await asking('What should I play next?', [el('p', 'muted', 'Choose two to four games. People on Backlit vote.'), el('div', 'many small-tiles', from.map(x => { const b = el('button', { type: 'button', 'aria-pressed': String(chosen.has(x.key)), 'aria-label': x.title, onclick: () => { if (chosen.has(x.key)) chosen.delete(x.key); else if (chosen.size < 4) chosen.add(x.key); b.setAttribute('aria-pressed', String(chosen.has(x.key))) } }, tile(x)); return b }))], () => chosen.size >= 2, 'Ask'); if (ok !== true) return
  toast('Sharing'); const p = await doing(async () => { const games = await Promise.all(from.filter(x => chosen.has(x.key)).map(async x => { const cover = await smallCover(x, 240, 360); return slim({ title: x.title, year: num(x.g.year, 1950, 2100), cover }) })), r = await create('share', { app: MARK, kind: 'vote', vote: { games }, createdAt: now() }); delete S.theirs[S.me]; S.wall = null; following = null; return fetchPost(S.me, r.uri.split('/').pop()) }, 'Shared'); if (p && p.key) go(toPost(p))
}

Object.assign(views, {
  async library(q, live, anew) {
    document.title = 'Your library on Backlit'
    if (!S.me) { try { sessionStorage.setItem('back', '?show=library') } catch (e) { } return views.you(q, live) }
    return opened(live, () => shelves(q), () => main.replaceChildren(el('div', 'column wide', el('h1', 'unseen', 'Library'), faint(2))), anew)
  },

  async add(q, live) {
    if (needs()) return
    document.title = 'Add a game to Backlit'
    const into = el('div', { role: 'status' }), f = el('input', { type: 'search', placeholder: 'Name of a game', 'aria-label': 'Name of a game', enterkeyhint: 'search' }); f.value = cut(q.get('find'), 200)
    main.replaceChildren(el('div', 'column', el('h1', '', 'Add a game'), el('div', 'search', icon('Search'), f), into))
    try { await library() } catch (e) { if (live()) main.replaceChildren(el('div', 'column', noLibrary(e))); return }
    const byHand = async () => { const t = field(f.value.trim(), { required: true }), y = el('input', { type: 'number', min: 1950, max: 2100 }), [on, onField] = platformField(''); if (await asking('Add manually', [labelled('Title', t), labelled('Year', y), onField], () => !!t.value.trim(), 'Next') === true) addIt({ title: t.value.trim(), year: y.value ? num(+y.value, 1950, 2100) : null, platform: on.value.trim() }) }
    let n = 0; const manual = () => el('button', { class: 'button quiet wide', onclick: byHand }, 'Don\u2019t see it? Add manually')
    const search = async () => {
      const text = f.value.trim(), mineNow = ++n; if (text.length < 2) return into.replaceChildren(manual(), ...importButton('wide'))
      into.replaceChildren(faint(4, 'low')); await new Promise(go => setTimeout(go, 600)); if (mineNow !== n) return
      const [a, b] = await Promise.all([wiki(text).catch(() => new Promise(go => setTimeout(go, 2500)).then(() => mineNow === n ? wiki(text) : null)).catch(none), phones(text).catch(none)]); if (!live() || mineNow !== n) return
      // A game that several know is one result, the one that says more. What people here shared is known without asking anyone.
      const known = new Set((a || []).map(g => core(g.title))), here = new Map(); for (const p of S.posts.values()) if (ofGame(p) && p.steam && p.title.toLowerCase().includes(text.toLowerCase())) here.set(core(p.title), { title: p.title, year: p.year, steam: p.steam, studio: p.studio, cover: steamArt(p.steam, 'library_600x900') })
      for (const k of known) here.delete(k); for (const k of here.keys()) known.add(k)
      const near = g => core(g.title) === core(text) ? 0 : core(g.title).startsWith(core(text)) ? 1 : 2, found = [...(a || []), ...here.values(), ...(b || []).filter(g => !known.has(core(g.title)))].map((g, i) => [near(g), i, g]).sort((x, y) => x[0] - y[0] || (x[0] === 1 ? x[2].title.length - y[2].title.length : 0) || x[1] - y[1]).map(x => x[2])
      into.replaceChildren(el('div', 'rows', found.map(g => { let has = mineOf(g.title, null, g.year); const end = el('span', 'muted small'), b = el('button', { class: 'result', onclick: () => has ? go(toMine(has)) : addIt(g, x => { has = x; end.replaceChildren(SHELF[x.shelf]); b.focus() }) }, boxed(g.title, [g.cover, g.icon]), el('span', '', el('span', 'item', g.title), el('span', 'muted small', [g.year, g.says || g.studio, g.phone && 'phone game'].filter(Boolean).join(', '))), end); end.append(has ? 'In your library' : icon('Add')); return b })), found.length && a ? '' : el('p', 'muted', a ? 'No game found' : b ? 'Only phone games answered. Try again in a minute for the rest' : 'The search did not answer. Try again in a minute'), manual())
    }
    f.oninput = search; f.focus(); return search()
  },

  async next(q, live) {
    if (needs()) return
    document.title = 'What to play next on Backlit'
    return opened(live, () => {
    let order = turns(), sending = 0; const pick = oneToPlay(), into = el('div', 'column')
    const save = async () => { const mine = ++sending; if (!await doing(() => inOrder(() => mine === sending ? setTurns(order.map(x => x.key)) : true)) && live()) { order = turns(); paint() } }
    const move = (x, to, hold) => { const i = order.indexOf(x); if (to < 0 || to >= order.length || i === to) return; order.splice(to, 0, ...order.splice(i, 1)); paint(hold && x) }
    const length = x => { const n = leftOf(x); return n ? time(n) + ' to go' : 'Length unknown' }
    const paint = hold => {
      const open = [...L.games.values()].filter(x => x.shelf === 'BACKLOG' || x.shelf === 'PLAYING' && x.g.mode !== 'ENDLESS'), known = open.map(leftOf).filter(Boolean), guess = known.length ? known.reduce((a, b) => a + b, 0) / known.length : 0, sum = known.reduce((a, b) => a + b, 0) + (open.length - known.length) * guess, rest = [...L.games.values()].filter(x => x.shelf === 'BACKLOG' && !order.some(o => o.key === x.key)).sort((a, b) => b.at - a.at)
      const log = [...L.games.values()].flatMap(x => x.sessions), since = today() - 83, first = log.reduce((n, s) => Math.min(n, s.on), today()), pace = log.filter(s => s.on >= since && s.on <= today()).reduce((n, s) => n + s.minutes, 0) / Math.min(12, Math.max(1, (today() - Math.max(first, since) + 1) / 7)), days = pace >= 1 ? sum * 7 / pace : 0
      const line = (x, i) => {
        const grip = el('button', { class: 'round grip', 'aria-label': 'Move ' + x.title, title: 'Drag to move', onclick: () => { if (grip.moved) { grip.moved = false; return } choose(x.title, [...(i ? [['Move to the top', () => { move(x, 0, true); save() }], ['Move up', () => { move(x, i - 1, true); save() }]] : []), ...(i < order.length - 1 ? [['Move down', () => { move(x, i + 1, true); save() }]] : []), ['Take out', () => { order = order.filter(o => o !== x); paint(); save() }]]) }, onkeydown: e => { const by = { ArrowUp: -1, ArrowDown: 1 }[e.key]; if (by) { e.preventDefault(); move(x, i + by, true); save() } } }, icon('Grip')), row_ = el('li', 'turn', el('span', 'place muted', String(i + 1)), el('a', { class: 'result', href: toMine(x) }, tile(x), el('span', '', el('span', 'item', x.title), el('span', 'muted small', length(x)))), grip)
        grip.onpointerdown = e => {
          if (e.button) return; e.preventDefault(); grip.focus(); grip.setPointerCapture(e.pointerId); const from = e.clientY, high = row_.offsetHeight, rows = [...row_.parentNode.children]; let to = i; grip.moved = false
          grip.onpointermove = e => { const by = e.clientY - from; if (Math.abs(by) > 6) grip.moved = true; if (!grip.moved) return; row_.classList.add('held'); to = Math.max(0, Math.min(order.length - 1, i + Math.round(by / high))); rows.forEach((r, n) => { r.style.transform = n === i ? 'translateY(' + by + 'px)' : n > i && n <= to ? 'translateY(-' + high + 'px)' : n < i && n >= to ? 'translateY(' + high + 'px)' : '' }) }
          grip.onpointerup = grip.onpointercancel = e => { grip.onpointermove = grip.onpointerup = grip.onpointercancel = null; row_.classList.remove('held'); rows.forEach(r => { r.style.transform = '' }); if (grip.moved && e.type === 'pointerup' && to !== i) { move(x, to, true); save() } }
        }
        return row_
      }
      into.replaceChildren(el('h1', '', 'What to play next'), pick, backlogOf().length > 1 ? el('button', { class: 'button quiet wide', onclick: askOthers }, 'Ask others') : '', el('h2', '', 'Up next'), open.length && guess ? el('p', 'muted', Math.round(sum / 60).toLocaleString() + ' hours to go in Backlog and Playing' + (days && days < 36525 ? '. At ' + time(Math.round(pace)) + ' a week, done around ' + new Date(Date.now() + days * 864e5).toLocaleDateString(undefined, { month: 'long', year: 'numeric' }) : '')) : '', order.length ? el('ol', 'turns', order.map(line)) : el('p', 'muted', rest.length ? 'Add games from your backlog, then drag them into order.' : 'Your backlog is empty.'),
        ...(rest.length ? [el('h2', '', 'In your backlog'), el('div', 'rows', rest.map(x => el('div', 'turn', el('a', { class: 'result', href: toMine(x) }, tile(x), el('span', '', el('span', 'item', x.title), el('span', 'muted small', [lengthOf(x.g) && lengthOf(x.g) + ' h', x.genres[0]].filter(Boolean).join(', ')))), round('Add', 'Add ' + x.title + ' to Up next', () => { order.push(x); paint(); save() }))))] : [])); if (hold) into.querySelectorAll('.grip')[order.indexOf(hold)].focus()
    }
    main.replaceChildren(into); paint()
    }, () => main.replaceChildren(el('div', 'column', faint(2))))
  },

  async statistics(q, live) {
    if (needs()) return
    document.title = 'Your statistics on Backlit'
    return opened(live, () => {
    const games = [...L.games.values()], years = [...new Set(games.flatMap(x => [...x.sessions.map(s => yearOf(s.on)), ...x.plays.filter(p => p.state === 'FINISHED' && p.ended !== null).map(p => yearOf(p.ended))]))].sort((a, b) => b - a), into = el('div', 'column')
    const paint = year => {
      const inYear = n => year === null || yearOf(n) === year, log = games.flatMap(x => x.sessions.filter(s => inYear(s.on)).map(s => ({ x, ...s }))), ends = games.flatMap(x => x.plays.filter(p => p.state === 'FINISHED' && (year === null || p.ended !== null && inYear(p.ended))).map(() => x)), scored = games.filter(x => x.score && (year === null || num(x.g.ratedOn, -1e5, 1e6) !== null && inYear(x.g.ratedOn)))
      const minutes = year === null ? games.reduce((n, x) => n + x.minutes, 0) : log.reduce((n, s) => n + s.minutes, 0), sums = (list, by) => { const m = new Map(); for (const s of list) { const k = by(s); if (k) m.set(k, (m.get(k) || 0) + s.minutes) } return [...m].filter(p => p[1]).sort((a, b) => b[1] - a[1]) }
      const months = Array(12).fill(0); for (const s of log) months[new Date(s.on * 864e5).getUTCMonth()] += s.minutes
      const most = (year === null ? games.map(x => [x, x.minutes]).filter(p => p[1]).sort((a, b) => b[1] - a[1]) : sums(log, s => s.x)).slice(0, 5), on = (year === null ? sums(games.flatMap(x => x.plays.map(p => ({ p: p.platform, minutes: p.before + p.sessions.reduce((n, s) => n + s.minutes, 0) }))), s => s.p) : sums(log.map(s => ({ ...s, p: s.x.plays[s.play].platform })), s => s.p)).slice(0, 6)
      const bars = (title, list) => list.length ? el('div', 'pane', el('span', 'item', title), list.map(([name, n]) => { const b = el('span', { class: 'bar', 'aria-hidden': 'true' }); b.style.setProperty('--full', n / list[0][1] * 100 + '%'); return el('div', 'ranked', el('span', 'line', name.title ? el('a', { href: toMine(name) }, name.title) : el('span', '', name), el('span', 'muted', time(n))), b) })) : ''
      into.replaceChildren(el('h1', '', 'Statistics'), pickOne([['', 'All time'], ...years.map(y => [String(y), String(y)])], year === null ? '' : String(year), id => paint(id ? +id : null), 'Year'),
        el('div', 'pane', el('div', 'numbers', [[Math.round(minutes / 60).toLocaleString(), 'hours'], [ends.length, 'finished'], [scored.length ? points(Math.round(scored.reduce((n, x) => n + x.score, 0) / scored.length)) : 'None', 'average score']].map(([n, l]) => el('p', '', el('b', '', String(n)), el('span', 'muted small', l)))), scored.length ? spreadOf(scored.map(x => [x.score, 1])) : ''),
        ...goalsOf(games, year),
        year !== null && !L.off && games.some(x => !x.g.secret && endIn(x, year)) ? el('button', { class: 'button quiet goal', onclick: () => shareYear(year, games) }, 'Share your ' + year + ' in games') : '',
        months.some(Boolean) ? el('div', 'pane', el('span', 'item', 'Hours by month'), barsOf(months, months.map((_, i) => new Date(2026, i, 1).toLocaleDateString(undefined, { month: 'narrow' })), months.map((n, i) => new Date(2026, i, 1).toLocaleDateString(undefined, { month: 'long' }) + ': ' + time(n)).join(', '))) : '', bars('Most played', most), bars('Platforms', on),
        ...(log.length ? [el('h2', '', 'Diary'), el('div', 'pane entries', log.sort((a, b) => b.on - a.on).slice(0, 8).map(s => el('a', { class: 'entry', href: toMine(s.x) }, el('span', '', el('span', 'item', s.x.title), el('span', 'muted small quote', [dayText(s.on), s.note].filter(Boolean).join('. '))), el('span', 'muted', s.minutes ? time(s.minutes) : '')))), el('a', { class: 'button quiet wide', href: '?show=diary' }, 'All of it')] : []))
    }
    main.replaceChildren(into); paint(years.find(y => y <= new Date().getFullYear()) ?? null)
    }, () => main.replaceChildren(el('div', 'column', faint(2))))
  },
})
// Goals, by the rules of Challenges.kt

const GOALS = { SHORT: ['Finish short games', 'Hours at most', 10], LONG: ['Finish long games', 'Hours at least', 40], OLD: ['Finish older games', 'Released before', 2010], GENRES: ['Finish different genres'], PLATFORMS: ['Finish on different platforms'], HOURS: ['Play for hours'], DAYS: ['Play on days'] }
const goalText = c => { const n = many(c.target, 'game', 'games'); return { SHORT: 'Finish ' + n + ' under ' + c.bound + ' hours', LONG: 'Finish ' + n + ' over ' + c.bound + ' hours', OLD: 'Finish ' + n + ' from before ' + c.bound, GENRES: 'Finish games in ' + c.target + ' genres', PLATFORMS: 'Finish games on ' + c.target + ' platforms', HOURS: 'Play for ' + c.target + ' hours', DAYS: 'Play on ' + c.target + ' days' }[c.kind] }
const yearOf = n => new Date(n * 864e5).getUTCFullYear()
/** How far along one is. Each game counts once, however often it was finished, and by the owner's own hours when there are any. */
const goalAt = (c, games) => {
  const ends = games.flatMap(x => { const p = x.plays.filter(p => p.state === 'FINISHED' && p.ended !== null && yearOf(p.ended) === c.year).sort((a, b) => a.ended - b.ended).pop(); return p ? [{ x, p, long: p.before + p.sessions.reduce((n, s) => n + s.minutes, 0) || (lengthOf(x.g) || 0) * 60 }] : [] }), log = games.flatMap(x => x.sessions.filter(s => yearOf(s.on) === c.year))
  return { YEARLY: () => ends.length, SHORT: () => ends.filter(e => e.long && e.long <= c.bound * 60).length, LONG: () => ends.filter(e => e.long >= c.bound * 60 && e.long).length, OLD: () => ends.filter(e => e.x.g.year && e.x.g.year < c.bound).length, GENRES: () => new Set(ends.flatMap(e => e.x.genres)).size, PLATFORMS: () => new Set(ends.map(e => e.p.platform.toLowerCase()).filter(Boolean)).size, HOURS: () => Math.floor(log.reduce((n, s) => n + s.minutes, 0) / 60), DAYS: () => new Set(log.map(s => s.on)).size }[c.kind]()
}
const challenges = () => all(L.extras && L.extras.challenges).filter(c => Object.hasOwn(GOALS, c.kind) && num(c.target, 1, 1e5) && num(c.year, 1950, 2200))
/** The goal of past years stands beside that of this one: "2026:12 2027:15". */
const goalYears = look => Object.fromEntries(words((look || {}).goals, ' ').map(t => t.split(':').map(Number)).filter(([y, n]) => num(y, 1951, 2200) && num(n, 1, 9999)))
const yearly = (year = new Date().getFullYear()) => { const look = L.extras && L.extras.look || {}; return year === new Date().getFullYear() ? num(+look.goal, 1, 9999) : num(goalYears(look)[year], 1, 9999) }
/** What was set out to do in a year. Over all time it is this year's. */
const goalsOf = (games, year) => {
  const now_ = new Date().getFullYear(), of = year || now_, more = wanted('CHALLENGES'), list = [...(yearly(of) && of <= now_ ? [{ kind: 'YEARLY', target: yearly(of), year: of }] : []), ...(more ? challenges().filter(c => c.year === of) : [])], open = of >= now_ && (more || !yearly())
  if (!list.length && !open) return []
  return [el('h2', '', 'Goals'), ...list.map(c => { const n = goalAt(c, games), bar = el('span', { class: 'bar', 'aria-hidden': 'true' }); bar.style.setProperty('--full', Math.min(100, n / c.target * 100) + '%'); return el('button', { class: 'pane goal', onclick: () => setGoal(c) }, el('span', 'line', el('span', 'item', c.kind === 'YEARLY' ? 'Finish ' + many(c.target, 'game', 'games') + ' in ' + c.year : goalText(c)), el('span', 'muted', n >= c.target ? 'Done, ' + n : n + ' of ' + c.target)), bar) }), open && !L.off ? el('button', { class: 'button quiet goal', onclick: () => setGoal(null, of) }, 'New goal') : '']
}
const setGoal = async (had, year = new Date().getFullYear()) => {
  const now_ = new Date().getFullYear(), fixed = had && had.kind === 'YEARLY', kinds = [...(fixed || !had && !yearly() && year === now_ ? [['YEARLY', 'Finish games each year']] : []), ...(fixed || !wanted('CHALLENGES') ? [] : Object.entries(GOALS).map(([id, [label]]) => [id, label]))]
  const kind = pickFrom(kinds, had ? had.kind : kinds[0][0]), target = el('input', { type: 'number', min: 1, max: 99999, inputmode: 'numeric', required: true, value: had ? had.target : 12 }), bound = el('input', { type: 'number', min: 1, max: 9999, inputmode: 'numeric', value: had && had.bound || '' }), when = pickFrom([...new Set([had && had.year, year, now_, now_ + 1].filter(Boolean))].sort().map(y => [String(y), String(y)]), String(had ? had.year : year)), ask_ = el('span', ''), line_ = labelled('', bound), units = el('span', ''), much = el('label', 'labelled', units, target), years = labelled('Year', when)
  line_.firstChild.replaceWith(ask_)
  const fit = anew => { const k = kind.value, g = GOALS[k] || []; ask_.textContent = g[1] || ''; line_.hidden = !g[1]; years.hidden = k === 'YEARLY'; units.textContent = { GENRES: 'Genres', PLATFORMS: 'Platforms', HOURS: 'Hours', DAYS: 'Days' }[k] || 'Games'; target.max = k === 'DAYS' ? 366 : 9999; if (anew) { target.value = { HOURS: 200, DAYS: 100, YEARLY: 12 }[k] || 5; bound.value = g[2] || '' } }; kind.onchange = () => fit(true); fit(!had)
  const r = await asking(had ? 'Edit goal' : 'New goal', [kinds.length > 1 ? labelled('Goal', kind) : '', el('div', 'side-by-side', much, line_), years], () => num(+target.value, 1, 9999) !== null && (line_.hidden || num(+bound.value, 1, 9999) !== null), 'Save', had ? shut => el('button', { class: 'button quiet', type: 'button', onclick: () => shut('delete') }, 'Remove') : null); if (!r) return
  const k = kind.value, yearly_ = k === 'YEARLY', next = { kind: k, target: +target.value, ...(line_.hidden ? {} : { bound: +bound.value }), year: +when.value }
  if (await doing(() => changeExtras(v => { if (yearly_) { const n = r === 'delete' ? 0 : +target.value, of = fixed ? had.year : now_, all_ = goalYears(v.look); if (n) all_[of] = n; else delete all_[of]; v.look = { ...v.look, ...(of === now_ ? { goal: n } : {}), goals: Object.keys(all_).sort().map(y => y + ':' + all_[y]).join(' ') } } else swap(v, 'challenges', had, r === 'delete' ? null : next) }))) render()
}

/** Bars side by side, with a letter under each. */
const barsOf = (list, under, said) => { const e = el('div', { class: 'spread', role: 'img', 'aria-label': said }, list.map((n, i) => { const bar = el('i'); bar.style.height = Math.max(3, n / Math.max(...list) * 72) + 'px'; return el('span', '', bar, el('small', 'muted', under[i])) })); e.style.setProperty('--n', list.length); return e }

/** Name, bio and what stands across the head of the profile. */
const editProfile = async () => {
  const had = S.intros[S.me] || {}, bio = el('textarea', { rows: 3, maxlength: 300 }); bio.value = had.bio || ''
  await library().catch(none); const some = [...L.games.values()].filter(x => x.g.coverUrl || x.g.coverFile || steamIn(x.g)).sort((a, b) => a.title.localeCompare(b.title)), game = el('select', '', el('option', { value: '' }, had.banner ? 'Keep the one I have' : 'My highest rated game'), had.banner ? el('option', { value: 'none' }, 'My highest rated game') : '', some.map(x => el('option', { value: x.key }, x.title))), high = el('input', { type: 'range', min: 0, max: 100, value: had.banner ? had.banner.y : 50, 'aria-label': 'Position of the banner' }), look = el('div', 'preview')
  const paint = () => { const x = L.games.get(game.value), src = x ? wideOf(x) : had.banner && !game.value ? [picture(S.me, had.banner.cover)] : []; look.hidden = !src.length; look.replaceChildren(src.length ? scene(src, { x: 50, y: +high.value, zoom: 100 }) : '') }; game.onchange = paint; high.oninput = () => { const i = look.querySelector('img'); if (i) i.style.objectPosition = '50% ' + high.value + '%' }; paint()
  if (await asking('Edit profile', [el('button', { class: 'button quiet', type: 'button', onclick: e => { e.target.closest('dialog').close(''); pickIcon() } }, 'Change picture'), labelled('Bio', bio), ...(some.length || had.banner ? [labelled('Banner', game), look, labelled('Move it up or down', high)] : [])], () => true) !== true) return
  if (await doing(async () => {
    const { value: old } = await record(S.me, 'profile', 'self').catch(e => { if (e.status === 400 || e.status === 404) return { value: { createdAt: now() } }; throw e }), next = { ...old }; delete next.$type
    if (bio.value.trim()) next.bio = bio.value.trim(); else delete next.bio
    const x = L.games.get(game.value)
    if (game.value === 'none') delete next.banner
    else if (x) { let cover = null; for (const u of wideOf(x).filter(Boolean)) { try { const r = await ask(u); if (!r.ok) continue; const image = await createImageBitmap(await r.blob()), k = Math.min(1, 1600 / image.width), c = el('canvas', { width: Math.round(image.width * k), height: Math.round(image.height * k) }); c.getContext('2d').drawImage(image, 0, 0, c.width, c.height); cover = await upload(await new Promise(yes => c.toBlob(yes, 'image/jpeg', .82))); break } catch (e) { if (e.code === 'Ended') throw e } } if (!cover) throw new Fail(0); next.banner = { title: x.title, cover, x: 50, y: +high.value, zoom: 100 } }
    else if (next.banner) next.banner = { ...next.banner, y: +high.value }
    await put('profile', 'self', next); return true
  }, 'Saved')) render(true)
}
