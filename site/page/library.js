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
  const plays = all(v.playthroughs).map(p => ({ raw: p, state: p.state || 'IN_PROGRESS', platform: cut(p.platform, 60), started: num(p.startedOn, -1e5, 1e6), ended: num(p.endedOn, -1e5, 1e6), sessions: all(p.sessions).map(s => ({ raw: s, on: num(s.playedOn, -1e5, 1e6) ?? 0, minutes: num(s.minutes, 0, 6e6) || 0, note: cut(s.note, 5000, true), feel: Object.hasOwn(FEELS, s.feel || '') ? s.feel : '', source: cut(s.source, 40) })), before: num(p.startingMinutes, 0, 6e6) || 0 }))
  const sessions = plays.flatMap((p, i) => p.sessions.map((s, n) => ({ ...s, play: i, at: n }))).sort((a, b) => b.on - a.on || b.play - a.play || b.at - a.at)
  const shelf = Object.hasOwn(SHELF, g.shelf || '') ? g.shelf : 'BACKLOG', now = plays.findLast(p => p.state === 'IN_PROGRESS')
  return { key, cid, v, g, shelf, title: cut(g.title, 200), score: num(g.tenths, 1, 100), plays, sessions, now, minutes: plays.reduce((n, p) => n + p.before + p.sessions.reduce((m, s) => m + s.minutes, 0), 0), platform: (now || plays[plays.length - 1] || {}).platform || cut(g.ownedOn, 60), lists: words(g.lists, '|'), genres: words(g.genres, ','), at: Number(g.touchedAt) || 0, counted: sessions.some(s => s.source) }
}
const all = x => (Array.isArray(x) ? x : []).filter(o => o && typeof o === 'object'), words = (text, by) => cut(text, 2000).split(by).map(t => t.trim()).filter(Boolean)
const keepL = () => keep('library', { who: L.who, rev: L.rev, extras: L.extras, rows: [...L.games.values()].map(x => [x.key, x.cid, x.v]), gone: L.gone }).catch(none)
const taken = (key, cid, v) => { const x = gameIn(key, cid, v); if (x) { L.games.set(key, x); delete L.gone[key] } else { L.games.delete(key); L.gone[key] = cid } }
const row = async (kind, key) => { try { return await space('getRecord', { collection: ROOT + '.' + kind, rkey: key }) } catch (e) { if (e.code === 'RecordNotFound' || LOST.includes(e.code)) return null; throw e } }
let reading = null
/** Reads what changed since the last look. A look costs one short question while nothing did. */
const library = anew => reading ||= (async () => {
  if (!mayKeep()) throw new Fail(0, 'NotAllowed')
  if (L.who !== S.me) { L = { who: S.me, rev: null, games: new Map(), extras: null, gone: {}, at: 0 }; const had = await kept('library'); if (had && had.who === S.me) { L.rev = had.rev; L.extras = had.extras; L.gone = had.gone || {}; for (const [k, c, v] of had.rows) taken(k, c, v) } }
  if (!anew && Date.now() - L.at < 60000) return L
  const rev = await space('getLatestCommit').then(r => r.commit && r.commit.rev || '', e => { if (LOST.includes(e.code)) return ''; throw e })
  if (!rev) { L.games.clear(); L.extras = null; L.gone = {} } else if (rev !== L.rev) {
    const list = async (bare, use) => { let cursor; do { const r = await space('listRecords', { collection: ROOT + '.game', limit: bare ? 1000 : 50, ...(bare ? { excludeValues: true } : {}), ...(cursor ? { cursor } : {}) }), some = r.records || []; some.forEach(x => use(x.rkey || String(x.uri).split('/').pop(), x)); cursor = some.length && r.cursor !== cursor ? r.cursor : null } while (cursor) }
    const there = new Map(); await list(true, (k, x) => there.set(k, x.cid))
    for (const k of [...L.games.keys()]) if (!there.has(k)) L.games.delete(k)
    const news = [...there].filter(([k, c]) => (L.games.has(k) ? L.games.get(k).cid : L.gone[k]) !== c).map(x => x[0])
    if (news.length > 20) await list(false, (k, x) => taken(k, x.cid, x.value)); else await Promise.all(news.map(k => turn(() => row('game', k)).then(r => r && taken(k, r.cid, r.value))))
    const rest = await row('extras', 'self'); L.extras = rest && rest.value
  }
  L.rev = rev; L.at = Date.now(); await keepL(); return L
})().finally(() => { reading = null })
/** The game in the library this title is about, or the one that was asked for by its key. */
const mineOf = (title, key) => { if (key && L.games.has(key)) return L.games.get(key); const c = core(title), same = [...L.games.values()].filter(x => core(x.title) === c); return same.sort((a, b) => b.at - a.at)[0] || null }

let writing = Promise.resolve(), last = 0
const inTurn = work => { const next = writing.catch(none).then(work); writing = next; return next }
const freshKey = () => { last = Math.max(Date.now() * 1000, last + 1); let n = BigInt(last) << 10n | 9n, out = ''; for (let i = 0; i < 13; i++) { out = '234567abcdefghijklmnopqrstuvwxyz'[Number(n & 31n)] + out; n >>= 5n } return out }
/** What has its usual value is not written, as in the app. */
const USUAL = { shelf: 'BACKLOG', state: 'IN_PROGRESS', startingMinutes: 0 }
const slim = o => { for (const k of Object.keys(o)) if (o[k] === null || o[k] === undefined || o[k] === '' || o[k] === USUAL[k]) delete o[k]; return o }
const store = async (key, value) => {
  slim(value.game); for (const p of all(value.playthroughs)) { slim(p); all(p.sessions).forEach(slim) }
  for (const k of ['playthroughs', 'opinions']) if (value[k] && !value[k].length) delete value[k]
  const write = () => call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.game', rkey: key, record: value })
  const r = await write().catch(async e => { if (!LOST.includes(e.code)) throw e; await call('com.atproto.space.createSpace', { spaceType: ROOT + '.library', skey: 'self', policy: { $type: 'com.atproto.personalspace.policy' } }).catch(x => { if (x.code !== 'SpaceAlreadyExists') throw x }); return write() })
  taken(key, r.cid, value); L.rev = null; L.at = Date.now(); await keepL(); return L.games.get(key)
}
/** Changes a game. It is read again just before, so what a phone wrote meanwhile stays. */
const change = (key, edit) => inTurn(async () => {
  const r = await row('game', key); if (!r || r.value.gone) { L.games.delete(key); throw new Fail(0, 'Deleted') }
  const v = structuredClone(r.value); v.game = { ...v.game }; v.playthroughs = all(v.playthroughs); v.opinions = all(v.opinions); edit(v, v.game); return store(key, v)
})
/** Saves, says so when it did not work, and shows the page again. */
const doing = async (work, said) => { try { const out = await work(); if (said) toast(said); return out || true } catch (e) { e.code === 'Deleted' ? toast('This game was deleted on another device') : e.code === 'NotAllowed' ? toast('Sign in again to use your library here') : wrong(e); return null } }

const current = v => v.playthroughs.findLast(p => (p.state || 'IN_PROGRESS') === 'IN_PROGRESS'), again = (v, g) => (g.shelf || 'BACKLOG') === 'PLAYING' ? (g.mode === 'PAUSED' ? null : g.mode) : !current(v) && v.playthroughs.some(p => p.state === 'FINISHED') ? 'REPLAYING' : null
const lastOn = v => (v.playthroughs[v.playthroughs.length - 1] || {}).platform
const setScore = (v, g, score) => {
  const old = g.tenths ?? null, on = today(); if (score === old) return
  const latest = v.opinions[v.opinions.length - 1], days = num(g.ratedOn, -1e5, 1e6)
  if (latest && latest.changedOn === on) { if (latest.tenths === score) { v.opinions.pop(); g.tenths = score; g.place = null; g.ratedOn = latest.ratedOn ?? null; return } }
  else if (old !== null && (days === null || days <= on - 30)) v.opinions.push(slim({ tenths: old, ratedOn: days, changedOn: on }))
  g.tenths = score; g.place = null; g.ratedOn = score === null ? null : on
}
const setShelf = (v, g, to, platform) => {
  const on = today(), now = current(v)
  if (to === 'PLAYING') { g.mode = again(v, g); if (!now && g.progress === 100) g.progress = null; if (!now) v.playthroughs.push({ platform: platform || lastOn(v) || g.ownedOn, startedOn: on, sessions: [] }); g.upNext = g.dropReason = null; g.touchedAt = Date.now() }
  else if (to === 'FINISHED' || to === 'DROPPED') {
    if (now) { for (const p of v.playthroughs) if ((p.state || 'IN_PROGRESS') === 'IN_PROGRESS') { p.state = p === now ? to : 'DROPPED'; p.endedOn = on } } else if (!v.playthroughs.some(p => p.state === to)) v.playthroughs.push({ platform: platform || g.ownedOn, state: to, sessions: [] })
    g.mode = g.upNext = null; if (to === 'FINISHED') { g.progress = 100; g.dropReason = null }; g.touchedAt = Date.now()
  } else { g.mode = null; if (to !== 'BACKLOG' && to !== 'WISHLIST') g.upNext = null; g.dropReason = null }
  g.shelf = to
}
const setLog = (v, g, on, minutes, note, feel) => {
  let now = current(v); const mode = again(v, g); if (!now) v.playthroughs.push(now = { platform: lastOn(v) || g.ownedOn, startedOn: on, sessions: [] })
  now.sessions = all(now.sessions); now.sessions.push({ playedOn: on, minutes, note, feel }); g.mode = mode; g.shelf = 'PLAYING'; g.touchedAt = Date.now(); g.upNext = g.dropReason = null
}
const setLists = text => { const seen = new Set(); return text.replace(/\|/g, ' ').split(',').map(t => t.trim()).filter(t => t && !seen.has(t.toLowerCase()) && seen.add(t.toLowerCase())).sort((a, b) => a.toLowerCase() < b.toLowerCase() ? -1 : 1).join('|') }
const addGame = (found, shelf, platform) => inTurn(async () => {
  await library(true); const same = mineOf(found.title); if (same && (!found.year || !same.g.year || Math.abs(found.year - same.g.year) <= 1)) return same
  const g = { title: found.title, year: found.year, genres: found.genres, coverUrl: found.cover, steamAppId: found.steam, developer: found.studio, publisher: found.publisher, touchedAt: Date.now(), ...(found.platform ? { platforms: found.platform } : {}) }, v = { $type: ROOT + '.game', game: g }
  if (shelf === 'PLAYING') v.playthroughs = [{ platform, startedOn: today(), sessions: [] }]; else if (shelf === 'FINISHED' || shelf === 'DROPPED') v.playthroughs = [{ platform, state: shelf, sessions: [] }]
  g.shelf = shelf; return store(freshKey(), v)
})

// Pictures

const web = url => typeof url === 'string' && /^https:\/\/[^\s"'<>]+$/.test(url) ? url : null, steamArt = (id, file) => id ? 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + id + '/' + file + '.jpg' : null
const own = new Map(), files = new Map()
/** A picture of the user's own is as private as the rest of the library, so it is asked for with the key and never has an address. */
const ownCover = x => { const b = x.g.coverFile && x.v.art && coverOf(x.v.art[x.g.coverFile]); if (!b) return null; if (!own.has(b)) own.set(b, turn(async () => { const r = await signed('GET', 'com.atproto.space.getBlob?' + new URLSearchParams({ space: room(), repo: S.me, cid: b })); if (!r.ok) throw new Fail(r.status); const file = await r.blob(); if (!/^image\/(jpeg|png|webp)$/.test(file.type) && file.type) throw new Fail(0); const url = URL.createObjectURL(new Blob([file], { type: 'image/jpeg' })); files.set(url, file); return url }).catch(() => { own.delete(b); return null })); return own.get(b) }
const coversOf = x => { const id = num(x.g.steamAppId, 1, 1e9), u = web(x.g.coverUrl); return u && !u.includes('rawg.io') ? [u, steamArt(id, 'library_600x900')] : [steamArt(id, 'library_600x900'), u] }
const tile = (x, badge) => { const e = boxed(x.title, x.g.coverFile ? [] : [...new Set(coversOf(x))]); e.removeAttribute('aria-hidden'); e.setAttribute('role', 'img'); e.setAttribute('aria-label', x.title + (x.score ? ', ' + points(x.score) + ' out of 10' : '')); if (x.g.coverFile) seen(e, async () => { const src = await ownCover(x), left = [src, ...coversOf(x)].filter(Boolean); if (left.length) e.append(el('img', { alt: '', src: left[0], onload() { this.classList.add('on') }, onerror() { left.shift(); if (left[0]) this.src = left[0]; else this.remove() } })) }); if (badge) e.append(el('span', 'chip', badge)); return e }
const wideOf = x => [web(x.g.wideUrl), ...wide({ steam: num(x.g.steamAppId, 1, 1e9) }), ...coversOf(x)]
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
const upload = async file => { const r = await read(await signed('POST', 'com.atproto.repo.uploadBlob', file, { 'Content-Type': file.type })); return r.blob }

// Finding a game. Steam's own search does not answer web pages, so names come from Wikidata, which knows the number of a game on Steam, and phone games from Apple.

const WIKI = 'https://www.wikidata.org/w/api.php', GENRES = /^(video game|computer game)$/i
const wikis = p => get(WIKI + '?' + new URLSearchParams({ format: 'json', origin: '*', ...p })), labelIn = t => cut(((t && t.labels || {}).en || (t && t.labels || {}).mul || {}).value, 200)
const claims = (t, p) => ((t.claims || {})[p] || []).filter(c => c.rank !== 'deprecated').map(c => c.mainsnak && c.mainsnak.datavalue && c.mainsnak.datavalue.value).filter(Boolean)
/** It answers only so many questions a minute, so each search is two, and is asked once. Who made a game is a third, for the one that is chosen. */
const found_ = new Map(), wiki = async text => {
  const key = text.toLowerCase(); if (found_.has(key)) return found_.get(key)
  const q = wikis, hits = (await q({ action: 'query', list: 'search', srlimit: 12, srsearch: text.replace(/[^\p{L}\p{N}' ]+/gu, ' ').trim() + (/[\p{L}\p{N}]{2}$/u.test(text) ? '*' : '') + ' haswbstatement:P31=Q7889' })).query
  const ids = (hits && hits.search || []).map(h => h.title).filter(t => /^Q\d+$/.test(t)); if (!ids.length) { found_.set(key, []); return [] }
  const things = (await q({ action: 'wbgetentities', ids: ids.join('|'), props: 'labels|descriptions|claims', languages: 'en|mul' })).entities || {}
  const out = ids.map(i => things[i]).filter(labelIn).map(t => { const years = claims(t, 'P577').map(v => +String(v.time).slice(1, 5)).filter(y => y > 1950), steam = num(+claims(t, 'P1733')[0], 1, 1e9); return { title: labelIn(t), year: years.length ? Math.min(...years) : null, steam, cover: steamArt(steam, 'library_600x900'), says: cut(((t.descriptions || {}).en || {}).value, 100).replace(/^\d{4} /, '').replace(/^./, c => c.toUpperCase()), more: ['P178', 'P123', 'P136'].map(p => claims(t, p).slice(0, 3).map(v => v.id).filter(i => /^Q\d+$/.test(i || ''))) } })
  found_.set(key, out); return out
}
/** Fills in who made it and its genres. Without an answer the game is added all the same. */
const learned = async g => {
  if (!g.more || !g.more.flat().length) return g
  const e = (await wikis({ action: 'wbgetentities', ids: [...new Set(g.more.flat())].join('|'), props: 'labels', languages: 'en|mul' }).catch(none) || {}).entities || {}, [made, sold, kinds] = g.more.map(l => l.map(i => labelIn(e[i])).filter(Boolean))
  return { ...g, studio: made[0], publisher: sold[0], genres: kinds.filter(n => !GENRES.test(n)).map(n => big(n.replace(/ (video )?game$/i, '').replace(/,/g, ' '))).join(', ') }
}
const phones = async text => ((await get('https://itunes.apple.com/search?' + new URLSearchParams({ term: text, entity: 'software', genreId: 6014, limit: 25 }))).results || []).filter(a => a && (a.genreIds || []).includes('6014') && cut(a.trackName, 200)).slice(0, 6).map(a => ({ title: cut(a.trackName, 200), year: num(+String(a.releaseDate).slice(0, 4), 1950, 2100), cover: null, icon: web(a.artworkUrl100), studio: cut(a.artistName, 80), genres: all((a.genres || []).map(n => ({ n }))).map(o => cut(o.n, 40)).filter(n => n && n !== 'Games').slice(0, 2).join(', '), platform: 'iPhone', phone: true }))

// Its pages

const pickOne = (options, chosen, does, label) => { const e = el('div', { class: 'chips', role: 'group', 'aria-label': label }, options.map(([id, text]) => el('button', { type: 'button', 'aria-pressed': String(id === chosen), onclick: () => { for (const b of e.children) b.setAttribute('aria-pressed', String(b.dataset.id === id)); does(id) }, 'data-id': id }, text))); return e }
const labelled = (text, field) => el('label', 'labelled', el('span', '', text), field)
const field = (value, more) => el('input', { type: 'text', value, maxlength: 200, autocomplete: 'off', ...more })
const done = (shut, text, bad) => el('div', 'answers', bad || el('button', { class: 'button quiet', type: 'button', onclick: () => shut('') }, 'Cancel'), el('button', { class: 'button', type: 'submit' }, text))
/** A small window with a form in it. Resolves with true when it was sent. */
const asking = (title, inside, save, text = 'Save', extra) => sheet(title, shut => el('form', { class: 'form', onsubmit: e => { e.preventDefault(); if (save() !== false) shut('yes') } }, ...inside, done(shut, text, extra && extra(shut)))).then(r => r === 'yes' || r)
const platformField = value => { const list = el('datalist', { id: 'platforms' }, [...new Set([...[...L.games.values()].map(x => x.platform).filter(Boolean), ...PLATFORMS])].map(p => el('option', { value: p }))), f = field(value, { list: 'platforms', maxlength: 60 }); return [f, el('span', '', labelled('Played on', f), list)] }

const logTime = async (x, had) => {
  const usual = had ? had.minutes : (x.sessions[0] || {}).minutes || 60, on = el('input', { type: 'date', value: isoDay(had ? had.on : today()), max: isoDay(today()), required: true }), h = el('input', { type: 'number', min: 0, max: 24, inputmode: 'numeric', value: Math.floor(usual / 60) }), m = el('input', { type: 'number', min: 0, max: 59, inputmode: 'numeric', value: usual % 60 }), note = el('textarea', { rows: 3, maxlength: 5000 }); note.value = had ? had.note : ''
  let feel = had ? had.feel : ''; const fixed = had && had.source, minutes = () => Math.min(1440, (+h.value || 0) * 60 + (+m.value || 0))
  const r = await asking(had ? 'Edit entry' : 'Log time', [...(fixed ? [el('p', 'muted small', time(had.minutes) + ' on ' + dayText(had.on) + ', ' + big(fixed.replace(/^From/, 'from')))] : [el('div', 'side-by-side', labelled('Day', on), labelled('Hours', h), labelled('Minutes', m))]), pickOne(Object.entries(FEELS), feel, id => { feel = id }, 'How was it'), labelled('Note (optional)', note)], () => fixed || minutes() > 0 && dayIn(on.value) !== null, 'Save', had && !fixed ? shut => el('button', { class: 'button quiet', type: 'button', onclick: () => shut('delete') }, 'Delete') : null)
  if (!r) return
  const find = v => { const s = all((v.playthroughs[had.play] || {}).sessions), i = s.findIndex(o => o.playedOn === had.raw.playedOn && o.minutes === had.raw.minutes && (o.note || '') === (had.raw.note || '')); if (i < 0) throw new Fail(0, 'Moved'); return [v.playthroughs[had.play], i] }
  if (await doing(() => change(x.key, (v, g) => {
    if (!had) return setLog(v, g, dayIn(on.value), minutes(), note.value.trim(), feel)
    const [p, i] = find(v); if (r === 'delete') p.sessions.splice(i, 1); else Object.assign(p.sessions[i], { note: note.value.trim(), feel, ...(fixed ? {} : { playedOn: dayIn(on.value), minutes: minutes() }) })
  }), had ? '' : 'Logged ' + time(minutes()))) render()
}
const details = async x => {
  const g = x.g, title = field(x.title, { required: true }), year = el('input', { type: 'number', min: 1950, max: 2100, value: g.year || '' }), [on, onField] = platformField(x.platform), lists = field(x.lists.join(', '), { placeholder: 'Cozy, Co-op', maxlength: 500 }), genres = field(x.genres.join(', '), { maxlength: 300 }), length = el('input', { type: 'number', min: 1, max: 9999, value: g.typicalHours || '' }), far = el('input', { type: 'number', min: 0, max: 100, value: g.progress ?? '' })
  if (await asking('Edit details', [labelled('Title', title), el('div', 'side-by-side', labelled('Year', year), labelled('Usual hours', length), labelled('Progress, %', far)), onField, labelled('Genres', genres), labelled('Lists', lists)], () => !!title.value.trim()) !== true) return
  if (await doing(() => change(x.key, (v, g) => {
    // Only what was changed here is written, so an edit on the phone in the meantime stays.
    if (title.value.trim() !== x.title) { g.title = title.value.trim(); g.releaseSet = undefined }
    const whole = (f, low, high) => f.value === '' ? null : num(+f.value, low, high); const y = whole(year, 1950, 2100), t = whole(length, 1, 9999), p = whole(far, 0, 100)
    if (y !== (x.g.year ?? null)) g.year = y; if (t !== (x.g.typicalHours ?? null)) g.typicalHours = t; if (p !== (x.g.progress ?? null)) g.progress = p
    if (genres.value.trim() !== x.genres.join(', ')) g.genres = words(genres.value, ',').join(', '); if (lists.value.trim() !== x.lists.join(', ')) g.lists = setLists(lists.value)
    if (on.value.trim() !== x.platform) { const p = current(v) || v.playthroughs[v.playthroughs.length - 1]; if (p) p.platform = on.value.trim(); else g.ownedOn = on.value.trim() }
  }))) { const now = L.games.get(x.key); if (now && now.title !== x.title) go(toMine(now)); else render() }
}
const review = async x => {
  const text = el('textarea', { rows: 8, maxlength: 3000, 'aria-label': 'Your review' }); text.value = cut(x.g.review, 20000, true)
  if (await asking('Review', [text], () => true) !== true) return
  if (await doing(() => change(x.key, (v, g) => { g.review = text.value.trim() }))) { await follows(x.key); render() }
}
const remove = async x => { if (await sure('Delete ' + x.title + '?', 'Its scores, notes and hours go too, here and in the app. This cannot be undone.', 'Delete') && await doing(() => inTurn(async () => { await call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.game', rkey: x.key, record: { $type: ROOT + '.game', gone: true } }); L.games.delete(x.key); L.rev = null; await keepL(); return true }), 'Deleted')) go('?show=library') }

// Sharing from it

const KINDS = { PLAYING: 'started', FINISHED: 'finished', BACKLOG: 'planned', WISHLIST: 'wished', DROPPED: 'dropped' }
const ratingsOf = async title => (await postsBy(S.me, 100)).filter(p => p.rating && core(p.title) === core(title))
const shareGame = async (x, { spoilers, bluesky, rating, cover }) => {
  const g = x.g, mark = await markOf(x.title), text = cut(g.review, 3000, true), old = rating ? await ratingsOf(x.title) : [], key = freshKey(), id = n => num(g[n], 1, 1e12), kind = KINDS[x.shelf], uri = 'at://' + S.me + '/' + ROOT + '.share/' + key
  const art = cover === undefined ? await smallCover(x) : cover; let post = null
  if (bluesky) post = (await call('com.atproto.repo.createRecord', { repo: S.me, collection: POST, record: { $type: POST, text: [...(big(DOES[kind]) + ' ' + x.title + (x.score ? '. ' + points(x.score) + ' out of 10.' : '.') + (text && !spoilers ? '\n\n' + text : ''))].slice(0, 290).join(''), createdAt: now(), embed: { $type: 'app.bsky.embed.external', external: { uri: linkTo(S.me, key), title: x.title, description: 'Shared from Backlit', ...(art ? { thumb: art } : {}) } } } })).uri
  await call('com.atproto.repo.createRecord', { repo: S.me, collection: ROOT + '.share', rkey: key, record: { $type: ROOT + '.share', app: MARK, about: mark, ...(rating ? { rating: true, ...(x.score ? { scored: 'backlit:score/' + x.score } : {}), ...(text ? { said: mark } : {}) } : {}), kind,
    game: slim({ title: x.title, year: num(g.year, 1950, 2100), steam: id('steamAppId'), igdb: id('igdbId'), rawg: id('rawgId'), studio: cut(g.developer || g.publisher, 80).split('|')[0] }), ...slim({ score: x.score, before: old[0] && old[0].score !== x.score ? old[0].score : null, minutes: x.minutes || null, platform: x.platform, text, spoilers: spoilers && text ? true : null, progress: x.shelf === 'PLAYING' ? num(g.progress, 1, 99) : null, cover: art, bluesky: post }), createdAt: now() } })
  // An older rating makes room. What someone liked or answered stays as an ordinary post, and no longer counts.
  for (const p of old) try { await listen(p, 5, true); if (!hearts(p.uri) && !talkOf(p.uri).length && !p.bluesky) await erase(p.uri); else { const { value: v } = await record(S.me, 'share', p.key), { rating: a, scored: b, said: c, $type: d, ...rest } = v; await put('share', p.key, rest) } } catch (e) { }
  delete S.theirs[S.me]; S.wall = null; following = null; return keepPost(await fetchPost(S.me, key).catch(none))
}
/** Whoever shares their ratings, or this one, has it follow the library. */
const follows = async key => {
  const x = L.games.get(key), people = L.extras && L.extras.people || {}; if (!x || !x.score && !x.g.review) return
  try { const old = (await ratingsOf(x.title))[0]; if (!old && people.rates !== 'EVERYONE' || old && old.score === x.score && old.words === cut(x.g.review, 3000, true)) return; await shareGame(x, { rating: true, spoilers: old && old.spoilers, cover: old && old.cover ? (await record(S.me, 'share', old.key)).value.cover : undefined }); toast('Your rating of ' + x.title + ' is updated for everyone') } catch (e) { wrong(e) }
}
const share = async x => {
  const text = !!cut(x.g.review, 20), spoilers = el('input', { type: 'checkbox' }), too = el('input', { type: 'checkbox' }), shows = [SHELF[x.shelf], x.score && points(x.score), x.minutes && time(x.minutes), text && 'your review'].filter(Boolean).join(', ')
  if (await asking('Share ' + x.title, [el('p', 'muted', 'Everyone on Backlit sees: ' + shows + '.'), text ? el('label', 'tick', spoilers, 'My review has spoilers') : '', el('label', 'tick', too, 'Post it on Bluesky too')], () => true, 'Share') !== true) return
  toast('Sharing'); const p = await doing(() => shareGame(x, { spoilers: spoilers.checked, bluesky: too.checked, rating: !!x.score || text }), 'Shared'); if (p && p.key) go(toPost(p))
}

/** The part of a game's page that is the visitor's own. */
const ownPart = x => {
  const figure = el('span', 'figure', x.score ? points(x.score) : 'No score'), range = el('input', { type: 'range', min: 0, max: 100, value: x.score || 0, 'aria-label': 'Your score' }), bars = el('span', 'blocks'), late = n => { figure.textContent = n ? points(n) : 'No score'; bars.replaceChildren(...blocks(n || 0).childNodes); range.setAttribute('aria-valuetext', n ? points(n) + ' out of 10' : 'No score') }
  let wait; range.oninput = () => late(+range.value); range.onchange = () => { clearTimeout(wait); const n = +range.value || null; wait = setTimeout(async () => { if (n === x.score) return; if (await doing(() => change(x.key, (v, g) => setScore(v, g, n)))) { x = L.games.get(x.key) || x; await follows(x.key) } else late(x.score) }, 700) }; late(x.score)
  const log = x.sessions, some = n => log.slice(0, n).map(s => el('button', { class: 'entry', onclick: () => logTime(x, s) }, el('span', '', el('span', 'item', dayText(s.on)), s.note ? el('span', 'muted small quote', s.note) : null), el('span', 'muted', [s.minutes ? time(s.minutes) : '', s.feel && FEELS[s.feel]].filter(Boolean).join(', ')))), entries = el('div', 'entries', some(5)); if (log.length > 5) entries.append(el('button', { class: 'button quiet', onclick: () => entries.replaceChildren(...some(500)) }, 'All ' + log.length + ' entries'))
  const steps = all(x.v.steps).filter(s => cut(s.text, 300)), ticked = el('span', 'item'), count = () => { ticked.textContent = 'Checklist, ' + steps.filter(s => s.done).length + ' of ' + steps.length }, shots = words(String(x.g.screenshots || '').replace(/\n/g, '|'), '|').filter(web).slice(0, 12), about = cut(x.g.about, 6000, true), hours = [['Story', x.g.toStory], ['With extras', x.g.toExtras], ['Everything', x.g.toAll]].filter(([, n]) => num(n, 1, 1e6)), text = cut(x.g.review, 20000, true)
  count()
  const part = el('section', { class: 'mine', 'aria-label': 'In your library' },
    pickOne(Object.entries(SHELF), x.shelf, async to => { if (to !== x.shelf) { await doing(() => change(x.key, (v, g) => setShelf(v, g, to))); render() } }, 'Shelf'),
    el('div', 'pane rate', el('div', 'line', el('span', 'item', 'Your score'), figure), el('div', 'slide', bars, range)),
    text ? el('div', 'pane', el('div', 'line', el('span', 'item', 'Your review'), round('Edit', 'Edit your review', () => review(x))), el('p', 'words', text)) : '',
    el('div', 'pair-of', text ? '' : el('button', { class: 'button quiet', onclick: () => review(x) }, 'Write a review'), el('button', { class: 'button quiet', onclick: () => logTime(x) }, 'Log time'), el('button', { class: 'button quiet', onclick: () => share(x) }, 'Share')),
    x.minutes || log.length ? el('div', 'pane', el('div', 'line', el('span', 'item', time(x.minutes) + ' played'), el('span', 'muted', [x.platform, num(x.g.progress, 1, 100) && x.g.progress + '%'].filter(Boolean).join(', '))), entries) : '',
    steps.length ? el('div', 'pane', ticked, steps.map(s => el('label', 'tick', el('input', { type: 'checkbox', checked: !!s.done, onchange: e => { const on = e.target.checked; s.done = on; count(); doing(() => change(x.key, v => { const o = all(v.steps).find(o => o.text === s.text && o.kind === s.kind); if (o) { if (on) { o.done = true; o.doneOn = today() } else { delete o.done; delete o.doneOn } } })) } }), cut(s.text, 300)))) : '',
    hours.length ? el('div', 'pane', el('span', 'item', 'How long to beat'), el('div', 'numbers', hours.map(([l, n]) => el('p', '', el('b', '', String(Math.round(n / 60)) + ' h'), el('span', 'muted small', l))))) : '',
    about ? el('details', 'pane', el('summary', 'item', 'About'), el('p', '', about)) : '', shots.length ? el('div', 'shots', shots.map(s => el('img', { alt: 'Screenshot of ' + x.title, src: s, loading: 'lazy', onerror() { this.remove() } }))) : '')
  return part
}
const ownMenu = x => choose(x.title, [['Edit details', () => details(x)], ['Share', () => share(x)], ['Delete from your library', () => remove(x)]])
/** Puts a game in the library, after one question. */
const addIt = async found => {
  const n = await sheet('Add ' + found.title, shut => el('div', 'choices', Object.entries(SHELF).map(([id, label]) => el('button', { onclick: () => shut(id) }, label)))); if (!n) return
  const x = await doing(async () => addGame(await learned(found), n, found.platform)); if (x && x.key) { toast(x.shelf === n ? 'Added to ' + SHELF[n] : 'Already in your library'); go(toMine(x)) }
}

const noLibrary = e => e.code === 'Ended' ? empty('You are signed out', '', el('button', { class: 'button', onclick: () => go('?show=you') }, 'Sign in')) : e.code === 'NotAllowed' ? empty('Sign in again to see your library', 'This page can now show and change it. Bluesky asks you once whether it may.', el('button', { class: 'button', onclick: async b => { b.target.disabled = true; try { await signIn(person(S.me).handle || S.me) } catch (x) { b.target.disabled = false; wrong(x) } } }, 'Continue with Bluesky'))
  : ['InvalidRequest', 'MethodNotImplemented', 'XRPCNotSupported'].includes(e.code) || e.status === 501 || e.status === 404 ? empty('Your server cannot keep a library yet', 'It stays on your phone until your Bluesky server can.') : empty('Your library did not load', 'Check your connection.', el('button', { class: 'button', onclick: () => render(true) }, 'Try again'))
const ORDERS = { recent: ['Last played', (a, b) => b.at - a.at], title: ['Title', (a, b) => a.title.localeCompare(b.title)], score: ['Score', (a, b) => (b.score || 0) - (a.score || 0) || a.title.localeCompare(b.title)], hours: ['Hours', (a, b) => b.minutes - a.minutes], year: ['Release', (a, b) => (b.g.year || 0) - (a.g.year || 0)] }
const backlogOf = () => { const all = [...L.games.values()].filter(x => x.shelf === 'BACKLOG' && !x.v.parent), next = x => num(x.g.upNext, 0, 1e6) ?? 1e7; return all.sort((a, b) => next(a) - next(b) || b.at - a.at) }
const pickForMe = () => {
  const from = backlogOf(), loved = new Map(); for (const x of L.games.values()) if (x.score >= 75) x.genres.forEach(g => loved.set(g, (loved.get(g) || 0) + 1))
  const like = x => x.genres.reduce((n, g) => n + (loved.get(g) || 0), 0) / (x.genres.length || 1), line_ = from.map(x => [Math.random() * (1 + like(x)) + (x.g.upNext != null ? 3 : 0), x]).sort((a, b) => b[0] - a[0]).map(p => p[1]); let i = 0; const into = el('div', 'picked')
  const show = shut => { const x = line_[i % line_.length], why = x.g.upNext != null ? 'It is in your queue' : x.genres.find(g => loved.has(g)); into.replaceChildren(tile(x), el('h3', '', x.title), el('p', 'muted small', [why && x.g.upNext == null ? 'You like ' + why : why, num(x.g.typicalHours, 1, 9999) && x.g.typicalHours + ' h'].filter(Boolean).join(', ')), el('div', 'answers', el('button', { class: 'button quiet', disabled: line_.length < 2, onclick: () => { i++; show(shut) } }, 'Another'), el('button', { class: 'button', onclick: async () => { shut('play'); if (await doing(() => change(x.key, (v, g) => setShelf(v, g, 'PLAYING')))) go(toMine(x)) } }, 'Play this'))); return into }
  return sheet('What to play next', show)
}
const askOthers = async () => {
  const from = backlogOf().slice(0, 60), chosen = new Set(from.slice(0, Math.min(3, from.length)).map(x => x.key))
  const ok = await asking('What should I play next?', [el('p', 'muted', 'Choose two to four games. People on Backlit vote.'), el('div', 'many small-tiles', from.map(x => { const b = el('button', { type: 'button', 'aria-pressed': String(chosen.has(x.key)), 'aria-label': x.title, onclick: () => { if (chosen.has(x.key)) chosen.delete(x.key); else if (chosen.size < 4) chosen.add(x.key); b.setAttribute('aria-pressed', String(chosen.has(x.key))) } }, tile(x)); return b }))], () => chosen.size >= 2, 'Ask'); if (ok !== true) return
  toast('Sharing'); const p = await doing(async () => { const games = await Promise.all(from.filter(x => chosen.has(x.key)).map(async x => { const cover = await smallCover(x, 240, 360); return slim({ title: x.title, year: num(x.g.year, 1950, 2100), cover }) })), r = await create('share', { app: MARK, kind: 'vote', vote: { games }, createdAt: now() }); delete S.theirs[S.me]; S.wall = null; following = null; return fetchPost(S.me, r.uri.split('/').pop()) }, 'Shared'); if (p && p.key) go(toPost(p))
}

Object.assign(views, {
  async library(q, live, anew) {
    document.title = 'Your library on Backlit'
    if (!S.me) { try { sessionStorage.setItem('back', '?show=library') } catch (e) { } return views.you(q, live) }
    const column = inside => main.replaceChildren(el('div', 'column wide', el('h1', 'unseen', 'Library'), inside)); if (L.who !== S.me || !L.at) column(faint(2))
    try { await library(anew) } catch (e) { if (live()) column(noLibrary(e)); return }
    if (!live()) return
    const games = [...L.games.values()].filter(x => !x.v.parent), into = el('div'), field_ = el('input', { type: 'search', placeholder: 'Find in your library', 'aria-label': 'Find in your library', value: q.get('find') || '' }), count = id => games.filter(x => x.shelf === id).length
    const order = el('select', { 'aria-label': 'Sort by' }, Object.entries(ORDERS).map(([id, [label]]) => el('option', { value: id }, label))), only = el('select', { 'aria-label': 'List or genre' }, el('option', { value: '' }, 'All lists and genres'), [...new Set(games.flatMap(x => x.lists))].sort().map(n => el('option', { value: 'l' + n }, n)), [...new Set(games.flatMap(x => x.genres))].sort().map(n => el('option', { value: 'g' + n }, n)))
    let shelf_ = shelf('shelf') || 'ALL'; order.value = Object.hasOwn(ORDERS, shelf('order') || '') ? shelf('order') : 'recent'; if (q.get('list')) only.value = 'l' + q.get('list')
    const paint = () => {
      const w = field_.value.trim().toLowerCase(), pick = only.value, found = games.filter(x => (w || shelf_ === 'ALL' || x.shelf === shelf_) && (!pick || (pick[0] === 'l' ? x.lists : x.genres).includes(pick.slice(1))) && (!w || [x.title, x.platform, x.g.developer, x.g.review, ...x.lists, ...x.genres, ...x.sessions.map(s => s.note)].some(t => t && String(t).toLowerCase().includes(w)))).sort(ORDERS[order.value][1]), grid = el('div', 'many'), stage = !w && !pick && shelf_ === 'ALL' && games.filter(x => x.shelf === 'PLAYING').sort(ORDERS.recent[1])[0]
      const more = from => { grid.append(...found.slice(from, from + 60).map(x => el('a', { href: toMine(x) }, tile(x, x.score ? points(x.score) : shelf_ === 'ALL' ? SHELF[x.shelf] : '')))); if (found.length > from + 60) seen(grid.lastChild, () => more(from + 60)) }; more(0)
      const top = stage && el('div', 'stage', scene(wideOf(stage)), el('div', 'over', el('div', '', el('a', { class: 'title', href: toMine(stage) }, stage.title), el('p', 'muted', [stage.platform, stage.minutes && time(stage.minutes)].filter(Boolean).join(', '))), el('button', { class: 'button', onclick: () => logTime(stage) }, 'Log time')))
      const next = shelf_ === 'BACKLOG' && !w && games.filter(x => x.shelf === 'BACKLOG').length ? el('div', 'pair-of', el('button', { class: 'button quiet', onclick: pickForMe }, 'Pick one for me'), count('BACKLOG') > 1 ? el('button', { class: 'button quiet', onclick: askOthers }, 'Ask others') : '') : null
      into.replaceChildren(...[top, next, found.length ? grid : empty(games.length ? 'Nothing here' : 'Your library is empty', games.length ? '' : 'Add the games you play, or open Backlit on your phone and it brings its library here.', games.length ? '' : el('a', { class: 'button', href: '?show=add' }, 'Add a game'))].filter(Boolean)); const t = into.querySelector('.stage .title'); if (t) t.style.fontSize = Math.min(48, 760 / Math.sqrt(stage.title.length + 6) / 2) + 'px'
    }
    field_.oninput = paint; only.onchange = paint; order.onchange = () => { shelf('order', order.value); paint() }
    column([el('div', 'tools', el('div', 'search', icon('Search'), field_), round('Chart', 'Statistics', () => go('?show=statistics')), round('Add', 'Add a game', () => go('?show=add'))), pickOne([['ALL', 'All ' + games.length], ...Object.entries(SHELF).map(([id, label]) => [id, label + ' ' + count(id)])], shelf_, id => { shelf_ = id; shelf('shelf', id); paint() }, 'Shelf'), games.length ? el('div', 'selects', order, only) : '', into]); paint()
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
      const text = f.value.trim(), mineNow = ++n; if (text.length < 2) return into.replaceChildren(manual())
      into.replaceChildren(faint(4, 'low')); await new Promise(go => setTimeout(go, 600)); if (mineNow !== n) return
      const [a, b] = await Promise.all([wiki(text).catch(() => new Promise(go => setTimeout(go, 2500)).then(() => mineNow === n ? wiki(text) : null)).catch(none), phones(text).catch(none)]); if (!live() || mineNow !== n) return
      // A game that several know is one result, the one that says more. What people here shared is known without asking anyone.
      const known = new Set((a || []).map(g => core(g.title))), here = new Map(); for (const p of S.posts.values()) if (ofGame(p) && p.steam && p.title.toLowerCase().includes(text.toLowerCase())) here.set(core(p.title), { title: p.title, year: p.year, steam: p.steam, studio: p.studio, cover: steamArt(p.steam, 'library_600x900') })
      for (const k of known) here.delete(k); for (const k of here.keys()) known.add(k)
      const near = g => core(g.title) === core(text) ? 0 : core(g.title).startsWith(core(text)) ? 1 : 2, found = [...(a || []), ...here.values(), ...(b || []).filter(g => !known.has(core(g.title)))].map((g, i) => [near(g), i, g]).sort((x, y) => x[0] - y[0] || (x[0] === 1 ? x[2].title.length - y[2].title.length : 0) || x[1] - y[1]).map(x => x[2])
      into.replaceChildren(el('div', 'rows', found.map(g => { const has = mineOf(g.title); return el('button', { class: 'result', onclick: () => has ? go(toMine(has)) : addIt(g) }, boxed(g.title, [g.cover, g.icon]), el('span', '', el('span', 'item', g.title), el('span', 'muted small', [g.year, g.says || g.studio, g.phone && 'phone game'].filter(Boolean).join(', '))), has ? el('span', 'muted small', 'In your library') : icon('Add')) })), found.length && a ? '' : el('p', 'muted', a ? 'No game found' : b ? 'Only phone games answered. Try again in a minute for the rest' : 'The search did not answer. Try again in a minute'), manual())
    }
    f.oninput = search; f.focus(); return search()
  },

  async statistics(q, live) {
    if (needs()) return
    document.title = 'Your statistics on Backlit'; main.replaceChildren(el('div', 'column', faint(2)))
    try { await library() } catch (e) { if (live()) main.replaceChildren(el('div', 'column', noLibrary(e))); return }
    if (!live()) return
    const games = [...L.games.values()].filter(x => !x.v.parent), yearOf = n => new Date(n * 864e5).getUTCFullYear(), years = [...new Set(games.flatMap(x => [...x.sessions.map(s => yearOf(s.on)), ...x.plays.filter(p => p.state === 'FINISHED' && p.ended !== null).map(p => yearOf(p.ended))]))].sort((a, b) => b - a), into = el('div', 'column')
    const paint = year => {
      const inYear = n => year === null || yearOf(n) === year, log = games.flatMap(x => x.sessions.filter(s => inYear(s.on)).map(s => ({ x, ...s }))), ends = games.flatMap(x => x.plays.filter(p => p.state === 'FINISHED' && (year === null || p.ended !== null && inYear(p.ended))).map(() => x)), scored = games.filter(x => x.score && (year === null || num(x.g.ratedOn, -1e5, 1e6) !== null && inYear(x.g.ratedOn)))
      const minutes = year === null ? games.reduce((n, x) => n + x.minutes, 0) : log.reduce((n, s) => n + s.minutes, 0), sums = (list, by) => { const m = new Map(); for (const s of list) { const k = by(s); if (k) m.set(k, (m.get(k) || 0) + s.minutes) } return [...m].filter(p => p[1]).sort((a, b) => b[1] - a[1]) }
      const months = Array(12).fill(0); for (const s of log) months[new Date(s.on * 864e5).getUTCMonth()] += s.minutes
      const most = (year === null ? games.map(x => [x, x.minutes]).filter(p => p[1]).sort((a, b) => b[1] - a[1]) : sums(log, s => s.x)).slice(0, 5), on = (year === null ? sums(games.flatMap(x => x.plays.map(p => ({ p: p.platform, minutes: p.before + p.sessions.reduce((n, s) => n + s.minutes, 0) }))), s => s.p) : sums(log.map(s => ({ ...s, p: s.x.plays[s.play].platform })), s => s.p)).slice(0, 6)
      const bars = (title, list) => list.length ? el('div', 'pane', el('span', 'item', title), list.map(([name, n]) => { const b = el('span', { class: 'bar', 'aria-hidden': 'true' }); b.style.setProperty('--full', n / list[0][1] * 100 + '%'); return el('div', 'ranked', el('span', 'line', name.title ? el('a', { href: toMine(name) }, name.title) : el('span', '', name), el('span', 'muted', time(n))), b) })) : ''
      const goal = num(L.extras && L.extras.look && +L.extras.look.goal, 1, 1e4), doneNow = new Set(games.filter(x => x.plays.some(p => p.state === 'FINISHED' && p.ended !== null && yearOf(p.ended) === new Date().getFullYear()))).size, goalBar = el('span', { class: 'bar', 'aria-hidden': 'true' }); if (goal) goalBar.style.setProperty('--full', Math.min(100, doneNow / goal * 100) + '%')
      into.replaceChildren(el('h1', '', 'Statistics'), pickOne([['', 'All time'], ...years.map(y => [String(y), String(y)])], year === null ? '' : String(year), id => paint(id ? +id : null), 'Year'),
        el('div', 'pane', el('div', 'numbers', [[Math.round(minutes / 60).toLocaleString(), 'hours'], [ends.length, 'finished'], [scored.length ? points(Math.round(scored.reduce((n, x) => n + x.score, 0) / scored.length)) : 'None', 'average score']].map(([n, l]) => el('p', '', el('b', '', String(n)), el('span', 'muted small', l)))), scored.length ? spreadOf(scored.map(x => [x.score, 1])) : ''),
        goal && (year === null || year === new Date().getFullYear()) ? el('div', 'pane goal', el('p', '', el('b', '', doneNow + ' of ' + goal), ' games finished in ' + new Date().getFullYear()), goalBar, el('button', { class: 'button quiet', onclick: setGoal }, 'Change goal')) : year === null || year === new Date().getFullYear() ? el('button', { class: 'button quiet', onclick: setGoal }, 'Set a goal for ' + new Date().getFullYear()) : '',
        months.some(Boolean) ? el('div', 'pane', el('span', 'item', 'Hours by month'), barsOf(months, months.map((_, i) => new Date(2026, i, 1).toLocaleDateString(undefined, { month: 'narrow' })), months.map((n, i) => new Date(2026, i, 1).toLocaleDateString(undefined, { month: 'long' }) + ': ' + time(n)).join(', '))) : '', bars('Most played', most), bars('Platforms', on),
        ...(log.length ? [el('h2', '', 'Diary'), el('div', 'pane entries', log.sort((a, b) => b.on - a.on).slice(0, 40).map(s => el('a', { class: 'entry', href: toMine(s.x) }, el('span', '', el('span', 'item', s.x.title), el('span', 'muted small quote', [dayText(s.on), s.note].filter(Boolean).join('. '))), el('span', 'muted', s.minutes ? time(s.minutes) : ''))))] : []))
    }
    main.replaceChildren(into); paint(years.includes(new Date().getFullYear()) ? new Date().getFullYear() : null)
  },
})
/** The goal for the year, which the app keeps with its settings. */
const setGoal = async () => {
  const n = el('input', { type: 'number', min: 0, max: 9999, inputmode: 'numeric', value: num(+(L.extras && L.extras.look || {}).goal, 1, 9999) || 12 })
  if (await asking('Goal for ' + new Date().getFullYear(), [labelled('Games to finish', n)], () => true) !== true) return
  if (await doing(() => inTurn(async () => { const had = await row('extras', 'self'), v = { $type: ROOT + '.extras', ...(had ? had.value : {}) }; v.look = { ...v.look, goal: num(+n.value, 0, 9999) || 0 }; await call('com.atproto.space.putRecord', { space: room(), repo: S.me, collection: ROOT + '.extras', rkey: 'self', record: v }); L.extras = v; L.rev = null; await keepL(); return true }))) render()
}
/** Bars side by side, with a letter under each. */
const barsOf = (list, under, said) => { const e = el('div', { class: 'spread', role: 'img', 'aria-label': said }, list.map((n, i) => { const bar = el('i'); bar.style.height = Math.max(3, n / Math.max(...list) * 72) + 'px'; return el('span', '', bar, el('small', 'muted', under[i])) })); e.style.setProperty('--n', list.length); return e }

/** Name, bio and what stands across the head of the profile. */
const editProfile = async () => {
  const had = S.intros[S.me] || {}, bio = el('textarea', { rows: 3, maxlength: 300 }); bio.value = had.bio || ''
  await library().catch(none); const some = [...L.games.values()].filter(x => x.g.coverUrl || x.g.coverFile || x.g.steamAppId).sort((a, b) => a.title.localeCompare(b.title)), game = el('select', '', el('option', { value: '' }, had.banner ? 'Keep the one I have' : 'My highest rated game'), had.banner ? el('option', { value: 'none' }, 'My highest rated game') : '', some.map(x => el('option', { value: x.key }, x.title))), high = el('input', { type: 'range', min: 0, max: 100, value: had.banner ? had.banner.y : 50, 'aria-label': 'Position of the banner' }), look = el('div', 'preview')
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
