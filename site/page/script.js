'use strict'
const ROOT = '%ROOT%', SCHEME = '%SCHEME%', SOURCE = '%SOURCE%', PLACES = %PLACES%
// Every public share points at this, which is how the index of links knows them all.
const MARK = 'backlit:app', POST = 'app.bsky.feed.post'
const DID = /^did:(plc:[a-z2-7]{24}|web:[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)+)$/, KEY = /^[A-Za-z0-9._:~-]{1,512}$/, CID = /^[a-z0-9]{30,100}$/
const DOES = { finished: 'finished', started: 'is playing', dropped: 'dropped', planned: 'wants to play', wished: 'wants to get', list: 'made a list', goal: 'reached a goal', vote: 'asks what to play next', along: 'starts a play along', year: 'looks back on a year' }, ofGame = p => !['list', 'goal', 'vote', 'year'].includes(p.kind)
const SHELVES = { playing: 'Playing', want: 'Want to play', finished: 'Finished' }
const FACES = %FACES%, TONES = ['4A5468', '5A4A60', '45594C', '5C5145', '5B5A43', '42566A', '654A4A']
const FLAGS = ['!hide', '!takedown', '!warn', '!suspend', 'spam', 'impersonation', 'threat', 'intolerant', 'porn', 'sexual', 'nudity', 'graphic-media']
const ICONS = {
  Home: 'M4 11l8-7 8 7v7.500a1.500 1.500 0 0 1-1.500 1.500h-13A1.500 1.500 0 0 1 4 18.500zM10 20v-6h4v6', Person: 'M8 8a4 4 0 1 0 8 0 4 4 0 1 0-8 0M4.500 20c.700-4 3.700-6 7.500-6s6.800 2 7.500 6',
  Grip: 'M5 9.500h14M5 14.500h14', Library: 'M5 5h3.500v14H5zM11 5h3.500v14H11zM17 6l3-.700 1.500 12.700-3 .600', Chart: 'M5 19v-7M12 19V5M19 19v-10', Add: 'M12 5v14M5 12h14', Check: 'M5 12.500l4.500 4.500L19 7.500',
  Back: 'M14 6l-6 6 6 6M8 12h12', More: 'M12 5.500v.01M12 12v.01M12 18.500v.01', Search: 'M11 5a6 6 0 1 0 0 12 6 6 0 0 0 0-12zM15.500 15.500L20 20', Close: 'M6 6l12 12M18 6L6 18', Next: 'M10 6l6 6-6 6',
  Bell: 'M6 16h12l-1.500-2.500V10a4.500 4.500 0 0 0-9 0v3.500zM10.500 19h3', Share: 'M12 15V4M8 8l4-4 4 4M5 13v6h14v-6', PersonAdd: 'M6 8.500a3.500 3.500 0 1 0 7 0 3.500 3.500 0 1 0-7 0M3.500 19.500c.600-3.600 2.900-5.500 6-5.500s5.400 1.900 6 5.500M18.500 7.500v6M15.500 10.500h6',
  Heart: 'M12 19.500S4.500 15 4.500 9.500a4 4 0 0 1 7.500-1.900 4 4 0 0 1 7.500 1.900C19.500 15 12 19.500 12 19.500z', Talk: 'M6.500 5h11A2.500 2.500 0 0 1 20 7.500v6a2.500 2.500 0 0 1-2.500 2.500H11l-4 3.500V16h-.500A2.500 2.500 0 0 1 4 13.500v-6A2.500 2.500 0 0 1 6.500 5z',
  People: 'M5.500 8a3.500 3.500 0 1 0 7 0 3.500 3.500 0 1 0-7 0M3 19c0-3.300 2.700-5 6-5s6 1.700 6 5M16 5a3.500 3.500 0 0 1 0 6.500M17.500 14.400c2 .600 3.500 2.100 3.500 4.600', Star: 'M12 4.500l2.300 4.800 5.200.700-3.800 3.600.900 5.200-4.600-2.500-4.600 2.500.900-5.200L4.500 10l5.200-.700z',
  Send: 'M12 19V5M6 11l6-6 6 6', Phone: 'M8.500 3.500h7A1.500 1.500 0 0 1 17 5v14a1.500 1.500 0 0 1-1.500 1.500h-7A1.500 1.500 0 0 1 7 19V5a1.500 1.500 0 0 1 1.500-1.500zM11 17.500h2', Lock: 'M6.500 11h11v8.500h-11zM8.500 11V8a3.500 3.500 0 0 1 7 0v3', Edit: 'M5 19l1-4L16 5l3 3L9 18z',
}
const BUTTERFLY = 'M5.202 2.857C7.954 4.922 10.913 9.110 12 11.358c1.087-2.247 4.046-6.436 6.798-8.501C20.783 1.366 24 .213 24 3.883c0 .732-.42 6.156-.667 7.037-.856 3.061-3.978 3.842-6.755 3.370 4.854.826 6.089 3.562 3.422 6.299-5.065 5.196-7.280-1.304-7.847-2.970-.104-.305-.152-.448-.153-.327 0-.121-.05.022-.153.327-.568 1.666-2.782 8.166-7.847 2.970-2.667-2.737-1.432-5.473 3.422-6.300-2.777.473-5.899-.308-6.755-3.369C.42 10.040 0 4.615 0 3.883c0-3.670 3.217-2.517 5.202-1.026z'
// The games on the wall, by their number on Steam: the same as in the app.
const WALL = [[1245620], [406550], [1145360], [555220], [292030, 'dd1c19c4e41b120ddfa35734cc31f79254c25082', 'library_capsule'], [730390, '35272c15d9854dae68f59a60168010c570b9d8b6'], [977880], [2379780], [1491670], [814380], [231200], [413150], [1030300, '5a63944159e3d0bf21246b87faaaf87bed08ce36', 'library_capsule'], [1562700], [620], [40700], [632470], [1809540], [1201270], [504230], [774361], [1903340, '8b21381a43ac5a535a838f723815f8fe14ceaf7c'], [368080, '0618badbe24259d341ef0fe78a3e9e528bcb281f'], [367520, '1eebc7e077ee345f126df35cd99c124273c4e4e3', 'library_capsule'], [753640], [505230], [1282730], [612390], [1062110], [1578650], [1687950], [683320], [1086940], [1496590], [2358720], [1931770]]
const $ = id => document.getElementById(id), main = $('main'), E = encodeURIComponent
const android = /Android/.test(navigator.userAgent), calm = matchMedia('(prefers-reduced-motion: reduce)')
// Nobody gets to put this page inside another one and have people press its buttons there.
const framed = window.top !== window.self

%CSV%
// Making things

/** [as] is a class, or attributes and what happens on events. What people wrote only ever goes in as text, never as part of the page. */
const el = (tag, as, ...inside) => {
  const e = document.createElement(tag)
  if (typeof as === 'string') { if (as) e.className = as } else for (const [k, v] of Object.entries(as || {})) if (typeof v === 'function') e[k] = v; else if (v !== null && v !== undefined && v !== false) e.setAttribute(k, v === true ? '' : v)
  e.append(...inside.flat().filter(x => x !== null && x !== undefined && x !== '' && x !== false)); return e
}
const svg = (view, paths) => { const NS = 'http://www.w3.org/2000/svg', s = document.createElementNS(NS, 'svg'); s.setAttribute('viewBox', view); s.setAttribute('aria-hidden', 'true'); for (const [d, fill, opacity] of paths) { const p = document.createElementNS(NS, 'path'); p.setAttribute('d', d); if (fill) p.setAttribute('fill', fill); if (opacity) p.setAttribute('opacity', opacity); s.append(p) } return s }
const icon = name => { const s = svg('0 0 24 24', [[ICONS[name]]]); s.classList.add('icon', name); return s }
const round = (name, label, does) => el('button', { class: 'round', 'aria-label': label, title: label, onclick: does }, icon(name))
const cut = (x, n, lines) => { if (typeof x !== 'string') return ''; const t = [...x.replace(lines ? /[\u0000-\u0009\u000b-\u001f\u007f-\u009f\u200e\u200f\u202a-\u202e\u2066-\u2069]/g : /[\u0000-\u001f\u007f-\u009f\u200e\u200f\u202a-\u202e\u2066-\u2069]/g, '').replace(/\n{3,}/g, '\n\n').trim()]; return t.length <= n ? t.join('') : t.slice(0, n).join('').trimEnd() + '\u2026' }
const num = (x, low, high) => Number.isInteger(x) && x >= low && x <= high ? x : null
const isKey = k => KEY.test(k || '') && k !== '.' && k !== '..'
const many = (n, one, more) => n === 1 ? '1 ' + one : n.toLocaleString() + ' ' + more
const none = () => null
const points = tenths => tenths === 100 ? '10' : (tenths / 10).toFixed(1)
const time = minutes => minutes >= 60 ? Math.round(minutes / 6) / 10 + ' h' : minutes + ' min'
const when = at => {
  const m = Math.floor((Date.now() - at) / 60000), day = new Date(at)
  return !at ? '' : m < 1 ? 'Just now' : m < 60 ? m + ' min ago' : m < 720 ? Math.floor(m / 60) + ' h ago' : day.toLocaleDateString(undefined, { day: 'numeric', month: 'short', ...(day.getFullYear() === new Date().getFullYear() ? {} : { year: 'numeric' }) })
}
const big = text => text[0].toUpperCase() + text.slice(1)

// Asking servers

class Fail extends Error { constructor(status, code) { super(code || String(status)); this.status = status; this.code = code || '' } }
const ask = async (url, init = {}) => { try { return await fetch(url, { credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error', cache: 'no-store', signal: AbortSignal.timeout(15000), ...init }) } catch (e) { throw new Fail(0, 'Offline') } }
const read = async r => { const json = await r.json().catch(none) || {}; if (!r.ok) throw new Fail(r.status, cut(json.error, 80)); return json }
const get = async (url, init) => read(await ask(url, init))
const line = most => { let free = most; const wait = []; return async work => { if (free > 0) free--; else await new Promise(go => wait.push(go)); try { return await work() } finally { const next = wait.shift(); if (next) next(); else free++ } } }
const turn = line(8)

/** The address of a server someone else named. Only the open internet by name, never a machine in the visitor's own network. */
const origin = address => {
  let u; try { u = new URL(address) } catch (e) { return null }
  return u.protocol === 'https:' && !u.port && !u.username && /^[a-z0-9.-]+\.[a-z][a-z0-9-]*$/.test(u.hostname) && !/\.(local|localhost|internal|lan|home|arpa|test|invalid|onion)$/.test(u.hostname) ? u.origin : null
}
const homes = {}, at = {}
/** The server that keeps someone's records, and the names they go by. */
const home = did => homes[did] ||= (async () => {
  if (!DID.test(did)) throw new Fail(0, 'UnknownAccount')
  const doc = await get(did.startsWith('did:plc:') ? PLACES.plc + '/' + did : 'https://' + did.slice(8) + '/.well-known/did.json')
  const place = (doc.service || []).find(s => s.id === '#atproto_pds' || s.id === did + '#atproto_pds'), there = origin(place && place.serviceEndpoint)
  if (doc.id !== did || !there) throw new Fail(0, 'UnknownAccount')
  at[did] = there
  return { server: there, names: (doc.alsoKnownAs || []).filter(n => typeof n === 'string' && n.startsWith('at://')).map(n => n.slice(5).toLowerCase()) }
})().catch(e => { delete homes[did]; throw e })
const repo = async (did, name, q) => get((await home(did)).server + '/xrpc/com.atproto.repo.' + name + '?' + new URLSearchParams({ repo: did, ...q }))
// The address is the one that was asked for, whatever the server says it is.
const record = async (did, kind, key) => ({ ...await repo(did, 'getRecord', { collection: ROOT + '.' + kind, rkey: key }), uri: 'at://' + did + '/' + ROOT + '.' + kind + '/' + key })
const records = async (did, kind, pages = 1, most = 100) => { let all = [], cursor; for (let i = 0; i < pages; i++) { const r = await repo(did, 'listRecords', { collection: kind.includes('.') ? kind : ROOT + '.' + kind, limit: most, ...(cursor ? { cursor } : {}) }); all = all.concat((r.records || []).filter(x => x && x.value && typeof x.uri === 'string' && x.uri.startsWith('at://' + did + '/'))); cursor = r.cursor; if (!cursor || !(r.records || []).length) break } return all }
const picture = (did, cid) => at[did] && CID.test(cid || '') ? at[did] + '/xrpc/com.atproto.sync.getBlob?did=' + E(did) + '&cid=' + cid : null
/** What points at [subject]. Null when the index is away: volunteers run it, and everything works without it, with fewer things found. */
const links = async (subject, source, limit, cursor) => { try { const r = await get(PLACES.links + '/xrpc/blue.microcosm.links.getBacklinks?' + new URLSearchParams({ subject, source: ROOT + '.' + source, limit, ...(cursor ? { cursor } : {}) })); return { total: num(r.total, 0, 1e9) || 0, from: (r.records || []).filter(x => DID.test(x.did) && isKey(x.rkey)), more: r.cursor || null } } catch (e) { return null } }

const bytes = text => new TextEncoder().encode(text)
const sha = async data => new Uint8Array(await crypto.subtle.digest('SHA-256', data))
const hex = data => [...data].map(b => b.toString(16).padStart(2, '0')).join('')
const url64 = data => btoa(String.fromCharCode(...new Uint8Array(data))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
const chance = n => url64(crypto.getRandomValues(new Uint8Array(n)))

// The same as Twins.kt in the app, or the two would not agree on which game a rating is about.
const W = '[ \\t\\n\\x0b\\f\\r]', BRACKETS = new RegExp(W + '*[(\\[][^)\\]]*[)\\]]', 'g')
const WRAPPING = new RegExp(`(?:${W}|[:,\\u2013\\u2014-])+(?:(?:the${W}+)?(?:game of the year|goty|definitive|complete|deluxe|digital deluxe|gold|ultimate|standard|premium|special|enhanced|anniversary|legendary|launch|windows(?: 10| 11)?|xbox(?: one| series x\\|s| 360)?|pc|console)${W}+(?:edition|version)|goty|game preview|for (?:windows|xbox|pc)(?: 10| 11| one| series x\\|s)?|windows(?: 10| 11)?|xbox(?: one| series x\\|s| 360))$`, 'i')
const ROMAN = { ii: 2, iii: 3, iv: 4, v: 5, vi: 6, vii: 7, viii: 8, ix: 9, x: 10, xi: 11, xii: 12, xiii: 13, xiv: 14, xv: 15, xvi: 16 }
const core = title => {
  let name = title.replace(/[\u2122\u00ae\u00a9]/g, '').replace(BRACKETS, '').trim()
  for (;;) { const less = name.replace(WRAPPING, '').trim(); if (less === name || !less) break; name = less }
  const words = name.toLowerCase().replace(/&/g, ' and ').split(/[^\p{L}\p{N}']+/u).map(w => w.replace(/'/g, '')).filter(Boolean).map((w, i) => i && Object.hasOwn(ROMAN, w) ? String(ROMAN[w]) : w)
  return (words.length > 1 && words[0] === 'the' ? words.slice(1) : words).join('')
}
const markOf = async title => 'backlit:game/' + hex((await sha(bytes(core(title)))).slice(0, 12))

// What is known

const S = { me: null, follows: new Set(), followers: new Set(), barred: new Set(), likes: new Map(), people: {}, icons: {}, intros: {}, pages: {}, theirs: {}, posts: new Map(), said: new Map(), hearts: new Map(), wall: null, leaf: new Map(), near: null, next: null, news: 0, scope: '', choices: new Map(), polls: new Map(), tastes: new Map(), along: new Map(), quiet: null, shown: new Map(), settled: null }
const shelf = (name, value) => { try { if (value === undefined) return JSON.parse(localStorage.getItem('backlit.' + name)); if (value === null) localStorage.removeItem('backlit.' + name); else localStorage.setItem('backlit.' + name, JSON.stringify(value)) } catch (e) { return null } }
const blocked = () => shelf('blocked') || []
/** Whom and what the app hides, from the copy it keeps in the account. It stands in this browser too, so the first page needs no answer for it. */
const quiet = () => S.quiet ||= { blocked: [], muted: [], games: {}, ...shelf('quiet') }
const hidden = did => S.barred.has(did) || blocked().includes(did) || quiet().blocked.includes(did)
const hushed = p => p.by !== S.me && (quiet().muted.includes(p.by) || ofGame(p) && Object.hasOwn(quiet().games, core(p.title)))

const coverOf = blob => { const c = blob && blob.ref && blob.ref.$link; return CID.test(c || '') ? c : null }
const listed = (all, most) => (Array.isArray(all) ? all : []).slice(0, most).map(g => g && cut(g.title, 200) ? { title: cut(g.title, 200), year: num(g.year, 1950, 2100), score: num(g.score, 1, 100), cover: coverOf(g.cover) } : null).filter(Boolean)
/** A clock a little ahead is forgiven. Anything further goes to the end, or it would be the newest at every look. */
const timeOf = v => { const at = Date.parse(v.createdAt) || 0; return at > Date.now() + 864e5 ? 0 : Math.min(at, Date.now()) }
const goalOf = g => { const year = num(g && g.year, 1950, 2100), target = num(g && g.target, 1, 10000), done = num(g && g.done, 0, 10000); return year && target && done !== null ? { year, target, done } : null }
/** A screenshot with the shape it says it has, so the page does not jump when it arrives. */
const shotIn = s => { const image = s && coverOf(s.image), wide = s && num(s.width, 1, 20000) || 16, high = s && num(s.height, 1, 20000) || 9; return image ? { image, shape: Math.min(2.4, Math.max(.5, wide / high)) } : null }
/** Reads a share. Null for anything that is not one, as everyone writes to their own server whatever they like. */
const postOf = ({ uri, cid, value: v }) => {
  const [by, kind, key] = String(uri).slice(5).split('/')
  if (!String(uri).startsWith('at://') || !DID.test(by) || kind !== ROOT + '.share' || !isKey(key) || !v || !Object.hasOwn(DOES, v.kind)) return null
  const thing = v[['list', 'goal', 'vote'].includes(v.kind) ? v.kind : v.kind === 'year' ? 'lookback' : 'game'], made = timeOf(v), base = { uri, cid: cut(cid, 200), by, key, kind: v.kind, at: made }
  if (!thing || typeof thing !== 'object') return null
  if (v.kind === 'goal') { const g = goalOf(thing); return g && g.done >= g.target ? { ...base, ...g, title: g.done + ' of ' + g.target + ' games finished', games: listed(thing.games, 1), words: '' } : null }
  if (v.kind === 'vote') { const games = listed(thing.games, 4); return games.length > 1 ? { ...base, title: 'What should I play next?', games, size: games.length, words: '' } : null }
  if (v.kind === 'year') { const year = num(thing.year, 1950, 2100), games = listed(thing.games, 4); return year && games.length ? { ...base, year, title: year + ' in games', games, size: num(thing.finished, 0, 10000) || 0, minutes: num(v.minutes, 1, 600000), words: '' } : null }
  const starts = v.kind === 'along' && typeof v.starts === 'string' ? dayIn(v.starts) : null; if (v.kind === 'along' && starts === null) return null
  const title = cut(thing.name && v.kind === 'list' ? thing.name : thing.title, 200), games = v.kind === 'list' ? listed(thing.games, 100) : []
  return title ? {
    ...base, title, games, size: Math.max(games.length, num(thing.size, 0, 100000) || 0), steam: v.kind === 'list' ? null : num(thing.steam, 1, 1e9), studio: v.kind === 'list' ? '' : cut(thing.studio, 80), year: num(thing.year, 1950, 2100), score: num(v.score, 1, 100), before: num(v.before, 1, 100), minutes: num(v.minutes, 1, 6000000), platform: cut(v.platform, 40),
    words: cut(v.text, 3000, true), spoilers: v.spoilers === true, cover: coverOf(v.cover), rating: v.rating === true && v.kind !== 'list', starts, feels: v.rating === true && Array.isArray(v.feels) ? [...new Set(v.feels.map(feelIn).filter(Boolean))].slice(0, 15) : [], progress: num(v.progress, 1, 100), edited: typeof v.editedAt === 'string', shot: v.kind === 'list' ? null : shotIn(v.shot), bluesky: typeof v.bluesky === 'string' && v.bluesky.startsWith('at://' + by + '/' + POST + '/') ? v.bluesky : null,
  } : null
}
const did = p => { const rated = p.score && 'rated it ' + points(p.score); return p.kind === 'year' ? 'looks back on ' + p.year : p.kind === 'goal' ? 'reached a goal for ' + p.year : p.rating && p.score && p.before && p.before !== p.score ? 'changed the score from ' + points(p.before) + ' to ' + points(p.score) : p.rating ? rated || 'reviewed' : rated && p.kind !== 'list' ? DOES[p.kind] + ' and ' + rated : DOES[p.kind] }
/** The same with the game in it. The feed has no other line that names it. */
const didIt = p => p.kind === 'goal' || p.kind === 'year' ? did(p) : p.kind === 'list' ? 'made a list' : p.rating && p.score && p.before && p.before !== p.score ? 'changed the score from ' + points(p.before) : p.rating ? p.score ? 'rated' : 'reviewed' : DOES[p.kind]
const keepPost = p => { if (p) S.posts.set(p.uri, p); return p }
const fetchPost = async (by, key) => keepPost(postOf(await record(by, 'share', key)))
const postsBy = async (who, most) => (await records(who, 'share', 1, most)).map(postOf).filter(Boolean).map(keepPost).sort((a, b) => b.at - a.at)

const front = async who => {
  try { const { value: v } = await record(who, 'profile', 'self'), g = v.page; S.icons[who] = cut(v.icon, 32); S.intros[who] = { bio: cut(v.bio, 300, true), banner: v.banner && coverOf(v.banner.cover) ? { cover: coverOf(v.banner.cover), x: num(v.banner.x, 0, 100) ?? 50, y: num(v.banner.y, 0, 100) ?? 50, zoom: num(v.banner.zoom, 100, 400) ?? 100 } : null }; S.pages[who] = g && typeof g === 'object' ? { goal: goalOf(g.goal), favorites: listed(g.favorites, 4), shelves: (Array.isArray(g.shelves) ? g.shelves : []).filter(s => s && Object.hasOwn(SHELVES, s.id)).map(s => { const games = listed(s.games, 60); return { id: s.id, games, size: Math.max(games.length, num(s.size, 0, 100000) || 0) } }) } : null; return true }
  catch (e) { if (e.status !== 400 && e.status !== 404) return null; S.icons[who] = ''; S.pages[who] = null; return false }
}
const personOf = p => ({ did: p.did, handle: p.handle === 'handle.invalid' ? '' : cut(p.handle, 253), name: cut(p.displayName, 64), about: cut(p.description, 300, true), avatar: /^https:\/\/cdn\.bsky\.app\//.test(p.avatar || '') ? p.avatar : '', flagged: (p.labels || []).some(l => l && FLAGS.includes(l.val) && !l.neg) })
/** Learns names, pictures and chosen icons. */
const meet = async (dids, anew) => {
  const want = [...new Set(dids)].filter(d => DID.test(d) && (anew || !S.people[d])), parts = []
  for (let i = 0; i < want.length; i += 25) parts.push(want.slice(i, i + 25))
  await Promise.all([...parts.map(async some => { const r = await get(PLACES.book + '/xrpc/app.bsky.actor.getProfiles?' + some.map(d => 'actors=' + E(d)).join('&')).catch(none); if (r) for (const d of some) S.people[d] = personOf((r.profiles || []).find(p => p.did === d) || { did: d }) }), ...want.filter(d => anew || !(d in S.icons)).map(d => turn(() => front(d)))])
}
const person = who => { const p = S.people[who] || { did: who, handle: '', name: '', avatar: '', about: '' }; return { ...p, name: p.name || p.handle.split('.')[0] || 'Someone', icon: S.icons[who] } }
/** Someone Bluesky took down or marked is not put in front of strangers. */
const shows = who => !hidden(who) && (who === S.me || S.follows.has(who) || !!(S.people[who] && S.people[who].handle && !S.people[who].flagged))

// Likes and comments

const replyOf = ({ uri, cid, value: v }, subject) => { const text = v && cut(v.text, 500, true), up = v && v.parent && v.parent.uri; return text && v.subject && v.subject.uri === subject ? { uri, cid: cut(cid, 200), by: uri.slice(5).split('/')[0], subject, text, at: Math.min(Date.parse(v.createdAt) || 0, Date.now()), up: typeof up === 'string' && up !== uri ? up : null } : null }
const countHearts = async uri => { const l = await links(uri, 'like:subject.uri', 100); if (l) S.hearts.set(uri, Math.max(0, (l.more ? l.total : new Set(l.from.map(x => x.did)).size) - (l.from.some(x => x.did === S.me) ? 1 : 0))); return l }
const hearts = uri => (S.hearts.get(uri) || 0) + (S.likes.has(uri) ? 1 : 0)
const heard = new Map()
/** Reads what others make of a share. */
const listen = async (post, most, anew) => {
  if (post.kind === 'vote' && (anew || !S.polls.has(post.uri))) tally(post.uri, 'like:subject.uri', 'choice', choiceIn, S.me, S.choices.get(post.uri)).then(v => { if (v) { S.polls.set(post.uri, v); drawVotes(post.uri) } })
  if (post.kind === 'along' && (anew || !S.along.has(post.uri))) await joiners(post)
  if (!anew && Date.now() - (heard.get(post.uri) || 0) < 600000) return
  heard.set(post.uri, Date.now())
  const [, l] = await Promise.all([countHearts(post.uri), links(post.uri, 'reply:subject.uri', most)])
  if (!l) { heard.delete(post.uri); return }
  const readOne = (who, key) => turn(async () => { try { return replyOf(await record(who, 'reply', key), post.uri) } catch (e) { return null } })
  const said = (await Promise.all(l.from.map(x => readOne(x.did, x.rkey)))).filter(Boolean), there = new Set(said.map(r => r.uri))
  // The index is some seconds behind, so what was written here just now stays.
  for (const r of S.said.get(post.uri) || []) if (r.by === S.me && Date.now() - r.at < 600000 && !there.has(r.uri)) { said.push(r); there.add(r.uri) }
  // What answers a comment that was deleted went with it. One that is only on another page is read now.
  for (const up of new Set(said.map(r => r.up).filter(u => u && !there.has(u)))) { const [who, kind, key] = up.slice(5).split('/'); const r = up.startsWith('at://') && kind === ROOT + '.reply' && DID.test(who) && isKey(key) && await readOne(who, key); if (r) { said.push(r); there.add(r.uri) } }
  S.said.set(post.uri, said); await meet(said.map(r => r.by))
}
/** The comments as they are read: each with its answers under it, oldest first, without those whose question is gone. */
const talkOf = uri => {
  const all = [...(S.said.get(uri) || [])].sort((a, b) => a.at - b.at), by = Object.fromEntries(all.map(r => [r.uri, r]))
  const top = r => { const been = new Set(); while (r && r.up) { if (been.has(r.uri)) return null; been.add(r.uri); r = by[r.up] } return r }
  const there = all.filter(r => top(r) && !hidden(r.by) && (r.by === S.me || S.follows.has(r.by) || !(S.people[r.by] || {}).flagged))
  return there.filter(r => !r.up).flatMap(head => [head, ...there.filter(r => r.up && top(r) === head)])
}
const under = reply => { const all = S.said.get(reply.subject) || [], out = new Set([reply.uri]); for (let n = -1; n !== out.size;) { n = out.size; for (const r of all) if (out.has(r.up)) out.add(r.uri) } out.delete(reply.uri); return all.filter(r => out.has(r.uri)) }

// Signing in. The password is only ever typed on Bluesky's own page.

const kv = (mode, work) => new Promise((yes, no) => { const o = indexedDB.open('backlit', 1); o.onupgradeneeded = () => o.result.createObjectStore('kept'); o.onerror = () => no(o.error); o.onsuccess = () => { const t = o.result.transaction('kept', mode), r = work(t.objectStore('kept')); t.oncomplete = () => { o.result.close(); yes(r && r.result) }; t.onerror = t.onabort = () => { o.result.close(); no(t.error) } } })
const kept = name => kv('readonly', s => s.get(name)).catch(none)
const keep = (name, value) => kv('readwrite', s => value === null ? s.delete(name) : s.put(value, name))

const nonces = {}
/** The proof that goes with every request. The key behind it cannot be read, not even by this page. */
const proof = async (key, method, url, nonce, token) => {
  const { kty, crv, x, y } = await crypto.subtle.exportKey('jwk', key.publicKey)
  const head = url64(bytes(JSON.stringify({ typ: 'dpop+jwt', alg: 'ES256', jwk: { kty, crv, x, y } }))) + '.' + url64(bytes(JSON.stringify({ jti: chance(16), htm: method, htu: url.split('?')[0], iat: Math.floor(Date.now() / 1000), ...(nonce ? { nonce } : {}), ...(token ? { ath: url64(await sha(bytes(token))) } : {}) })))
  return head + '.' + url64(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key.privateKey, bytes(head)))
}
/** The server may first want its own number in the proof, so it is sent twice at most. */
const proven = async (key, method, url, token, headers, body) => {
  const place = new URL(url).origin
  for (let twice = false; ; twice = true) {
    const used = nonces[place], r = await ask(url, { method, body, headers: { ...headers, DPoP: await proof(key, method, url, used, token), ...(token ? { Authorization: 'DPoP ' + token } : {}) } })
    const next = r.headers.get('dpop-nonce'); if (next) nonces[place] = next
    if (twice || (r.status !== 400 && r.status !== 401) || !next || next === used) return r
    const why = await r.clone().json().catch(none)
    if (!((why && why.error) + ' ' + r.headers.get('www-authenticate')).includes('use_dpop_nonce')) return r
  }
}
const form = (key, url, fields) => proven(key, 'POST', url, null, { 'Content-Type': 'application/x-www-form-urlencoded' }, new URLSearchParams(fields).toString())
const door = async server => {
  const named = await get(server + '/.well-known/oauth-protected-resource').catch(e => { if (e.status) return {}; throw e }), issuer = origin((named.authorization_servers || [])[0]) || server
  const m = await get(issuer + '/.well-known/oauth-authorization-server')
  if (m.issuer !== issuer || ![m.authorization_endpoint, m.token_endpoint, m.pushed_authorization_request_endpoint].every(origin)) throw new Fail(0, 'Refused')
  return { issuer, page: m.authorization_endpoint, tokens: m.token_endpoint, push: m.pushed_authorization_request_endpoint, revoke: origin(m.revocation_endpoint) ? m.revocation_endpoint : null, creates: (m.prompt_values_supported || []).includes('create') }
}
/** What people type or paste: "@Robin", "robin.bsky.social" or the address of a profile. */
const clean = typed => { const n = typed.replace(/[^\x21-\x7e]/g, '').replace(/^.*\/profile\//, '').split(/[/?]/)[0].replace(/^@/, ''); return n.startsWith('did:') ? n : (n.toLowerCase().replace(/\.+$/, '') + (n && !n.includes('.') ? '.bsky.social' : '')) }
const findPerson = async typed => {
  const name = clean(typed); if (DID.test(name)) return name
  if (!/^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?$/.test(name)) throw new Fail(0, 'NoSuchHandle')
  const r = await get(PLACES.book + '/xrpc/com.atproto.identity.resolveHandle?handle=' + E(name)).catch(e => { if (e.status === 400) throw new Fail(0, 'NoSuchHandle'); throw e })
  if (!DID.test(r.did) || !(await home(r.did)).names.includes(name)) throw new Fail(0, 'NoSuchHandle')
  return r.did
}
const signIn = async typed => {
  const who = typed ? await findPerson(typed) : null, d = await door(who ? (await home(who)).server : PLACES.home)
  const key = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, false, ['sign', 'verify']), state = chance(18), secret = chance(48)
  const pushed = await read(await form(key, d.push, { client_id: PLACES.client, response_type: 'code', redirect_uri: PLACES.back, scope: PLACES.scope, state, code_challenge: url64(await sha(bytes(secret))), code_challenge_method: 'S256', ...(who ? { login_hint: clean(typed) } : {}) }))
  if (!pushed.request_uri) throw new Fail(0, 'Refused')
  await keep('pending', { who, key, state, secret, issuer: d.issuer, tokens: d.tokens, revoke: d.revoke })
  location.assign(d.page + '?' + new URLSearchParams({ client_id: PLACES.client, request_uri: pushed.request_uri }))
}
const sessionOf = (t, old) => typeof t.access_token === 'string' && typeof t.refresh_token === 'string' && /^dpop$/i.test(t.token_type) && String(t.scope).split(' ').includes('atproto') ? { ...old, scope: String(t.scope), access: t.access_token, refresh: t.refresh_token, until: Date.now() + (num(t.expires_in, 1, 1e8) || 300) * 1000 } : null
/** Turns what the browser came back with into a session. */
const arrive = async q => {
  const p = await kept('pending')
  // Anyone can make a link that looks like an answer, so one nobody asked for changes nothing.
  if (!p || q.get('state') !== p.state) return false
  await keep('pending', null)
  if (q.get('iss') !== p.issuer) throw new Fail(0, 'Refused')
  if (q.has('error')) throw new Fail(0, q.get('error') === 'access_denied' ? 'Cancelled' : 'Refused')
  const t = await read(await form(p.key, p.tokens, { grant_type: 'authorization_code', code: q.get('code') || '', redirect_uri: PLACES.back, client_id: PLACES.client, code_verifier: p.secret }))
  if (!DID.test(t.sub) || (p.who && p.who !== t.sub)) throw new Fail(0, 'Refused')
  // Any server could claim to speak for anyone, so the account's own server has to name this one.
  delete homes[t.sub]; const server = (await home(t.sub)).server
  if ((await door(server)).issuer !== p.issuer) throw new Fail(0, 'Refused')
  const s = sessionOf(t, { did: t.sub, server, key: p.key, issuer: p.issuer, tokens: p.tokens, revoke: p.revoke }); if (!s) throw new Fail(0, 'Refused')
  await keep('session', s); shelf('me', s.did); return true
}
const locked = work => navigator.locks ? navigator.locks.request('backlit-session', work) : work()
/** One renewal at a time, over all open tabs: a refresh token works once, and using it twice ends the sign-in. */
const session = stale => locked(async () => {
  const s = await kv('readonly', o => o.get('session')).catch(() => { throw new Fail(0, 'Storage') }); if (!s) { gone(); throw new Fail(401, 'Ended') }
  if (s.access !== stale && s.until > Date.now() + 60000) return s
  const r = await form(s.key, s.tokens, { grant_type: 'refresh_token', refresh_token: s.refresh, client_id: PLACES.client })
  const t = await r.clone().json().catch(none) || {}
  if ((r.status === 400 || r.status === 401) && ['invalid_grant', 'invalid_client', 'unauthorized_client', 'access_denied'].includes(t.error)) { await keep('session', null); gone(); wrong({ code: 'Ended' }); throw new Fail(401, 'Ended') }
  await read(r); const fresh = t.sub === s.did && sessionOf(t, s); if (!fresh) throw new Fail(0, 'Refused')
  await keep('session', fresh); return fresh
})
const gone = () => { shelf('me', null); shelf('quiet', null); S.quiet = null; keep('library', null).catch(none); if (self.caches) caches.delete('covers').catch(none); for (const url of files.keys()) URL.revokeObjectURL(url); files.clear(); own.clear(); L = { who: null, rev: null, games: new Map(), extras: null, gone: {}, at: 0 }; Object.assign(S, { me: null, scope: '', choices: new Map(), follows: new Set(), followers: new Set(), barred: new Set(), likes: new Map(), near: null, news: 0, along: new Map() }); following = null; dock() }
/** The visitor's own server, asked as them. */
const signed = async (method, name, body, headers) => {
  const go = s => proven(s.key, method, s.server + '/xrpc/' + name, s.access, { ...headers }, body)
  const first = await session(), r = await go(first)
  if (r.status !== 401) return r
  const why = await r.clone().json().catch(none)
  return ['invalid_token', 'ExpiredToken'].includes(why && why.error) ? go(await session(first.access)) : r
}
const call = async (name, body, headers) => read(await signed('POST', name, JSON.stringify(body), { 'Content-Type': 'application/json', ...headers })), fetchMine = async (name, q) => read(await signed('GET', name + '?' + new URLSearchParams(q)))
const now = () => new Date().toISOString()
const put = (kind, key, value) => call('com.atproto.repo.putRecord', { repo: S.me, collection: ROOT + '.' + kind, rkey: key, record: { $type: ROOT + '.' + kind, ...value } })
const create = (kind, value) => call('com.atproto.repo.createRecord', { repo: S.me, collection: ROOT + '.' + kind, record: { $type: ROOT + '.' + kind, ...value } })
const erase = uri => { const [, collection, rkey] = uri.slice(5).split('/'); return call('com.atproto.repo.deleteRecord', { repo: S.me, collection, rkey }) }

/** What the visitor follows, likes and blocked. */
const settle = async who => {
  S.me = who
  const mine = async (kind, pages) => (await records(who, kind, pages).catch(() => [])).map(r => ({ uri: r.uri, to: r.value.subject && r.value.subject.uri || r.value.subject, choice: choiceIn(r.value.choice) }))
  const [follows, likes, bars] = await Promise.all([mine('follow', 10), mine('like', 10), mine('app.bsky.graph.block', 10), meet([who])])
  S.follows = new Set(follows.map(r => r.to).filter(d => DID.test(d) && d !== who)); S.likes = new Map(likes.filter(r => typeof r.to === 'string').map(r => [r.to, r.uri])); S.choices = new Map(likes.filter(r => r.choice !== null).map(r => [r.to, r.choice])); S.barred = new Set(bars.map(r => r.to).filter(d => DID.test(d)))
}
const leave = async () => { const s = await kept('session'); if (s && s.revoke) await form(s.key, s.revoke, { token: s.refresh, client_id: PLACES.client }).catch(none); await keep('session', null); gone(); go('./') }

// Doing things

/** With [back] there is a way to undo it, for a while longer. */
const toast = (text, back) => { const t = el('p', '', text, back ? el('button', { class: 'text', type: 'button', onclick: () => { t.remove(); back() } }, 'Undo') : ''); $('toast').replaceChildren(t); clearTimeout(toast.end); toast.end = setTimeout(() => t.remove(), back ? 10000 : 5000) }
const wrong = e => toast(e && e.status === 0 && navigator.onLine === false ? 'You are offline' : e && e.code === 'Ended' ? 'Your Bluesky sign-in has ended. Sign in again under Profile' : e && e.status === 429 ? 'That was a lot at once. Try again in a few minutes' : e && (e.status === 0 || e.status >= 500) ? 'Bluesky did not answer. Try again in a moment' : 'Bluesky did not accept that. Try again in a moment')
/** Sends someone without a sign-in to where they can get one, and remembers what they were looking at. */
const needs = () => { if (S.me) return false; try { sessionStorage.setItem('back', location.search) } catch (e) { } go('?show=you'); return true }
const heart = async (uri, cid) => {
  const had = S.likes.get(uri), key = hex((await sha(bytes(uri))).slice(0, 12)), mine = 'at://' + S.me + '/' + ROOT + '.like/' + key
  if (had) S.likes.delete(uri); else S.likes.set(uri, mine)
  draw(uri)
  try { if (had) await erase(had); else await put('like', key, { subject: { uri, ...(cid ? { cid } : {}) }, createdAt: now() }) } catch (e) { if (had) S.likes.set(uri, had); else S.likes.delete(uri); draw(uri); wrong(e) }
}
const FEELING = [...MOODS, 'Slow', 'Steady', 'Fast'], feelIn = s => typeof s === 'string' && s.startsWith('backlit:feel/') ? FEELING.find(f => f.toLowerCase() === s.slice(13)) || null : null, feelMark = f => 'backlit:feel/' + f.toLowerCase()
const feelWord = f => ({ Slow: 'slow-paced', Steady: 'steady', Fast: 'fast-paced' })[f] || f.toLowerCase(), feelChip = f => ({ Slow: 'Slow pace', Steady: 'Steady pace', Fast: 'Fast pace' })[f] || f
/** What most people who rated a game say of it, by the last word of each. Fewer than five say too little. */
const felt = async mark => {
  const said = new Map(); let cursor
  try { for (let i = 0; i < 5; i++) { const r = await get(PLACES.links + '/xrpc/blue.microcosm.links.getManyToMany?' + new URLSearchParams({ subject: mark, source: ROOT + '.share:about', pathToOther: 'feels[]', limit: 100, ...(cursor ? { cursor } : {}) })); for (const x of r.items || []) { const f = feelIn(x.otherSubject), l = x.linkRecord; if (!f || !l || hidden(l.did)) continue; const had = said.get(l.did); if (!had || had.key < l.rkey) said.set(l.did, { key: l.rkey, words: new Set([f]) }); else if (had.key === l.rkey) had.words.add(f) } cursor = r.cursor; if (!cursor) break } } catch (e) { return [] }
  if (said.size < 5) return []
  const count = new Map(); for (const { words } of said.values()) for (const f of words) count.set(f, (count.get(f) || 0) + 1)
  return [...count].filter(([, n]) => n * 3 >= said.size).sort((a, b) => b[1] - a[1]).slice(0, 3).map(x => x[0])
}
/** Who plays along, and how far each of them is. Being in is a like that says so. */
const joiners = async p => {
  const l = await links(p.uri, 'like:subject.uri', 50); if (!l) return
  const all = (await Promise.all([...new Map(l.from.map(x => [x.did, x])).values()].filter(x => !hidden(x.did) && x.did !== S.me).map(x => turn(async () => { const { value: v } = await record(x.did, 'like', x.rkey); return v.subject && v.subject.uri === p.uri && choiceIn(v.choice) !== null ? { by: x.did, progress: num(v.progress, 1, 100), minutes: num(v.minutes, 1, 600000), done: v.done === true } : null }).catch(none)))).filter(Boolean)
  await meet(all.map(x => x.by)); S.along.set(p.uri, all); drawAlong(p.uri)
}
const drawAlong = uri => document.querySelectorAll('[data-along]').forEach(e => { if (e.dataset.along === uri) e.show() })
/** What the visitor played of it since it began. Nothing of a game that is kept private. */
const reached = p => {
  const x = S.me && mineOf(p.title); if (!x || x.g.secret) return {}
  const done = x.plays.some(q => q.state === 'FINISHED' && !q.rough && q.ended !== null && q.ended >= p.starts), minutes = x.sessions.filter(s => s.on >= p.starts).reduce((n, s) => n + s.minutes, 0), times = num(x.g.toStory, 1, 1e6)
  return { ...(done ? { done: true } : x.shelf === 'PLAYING' ? (n => n ? { progress: n } : {})(num(x.g.progress, 1, 100) || times && x.minutes && Math.max(1, Math.min(99, Math.floor(x.minutes * 100 / times)))) : {}), ...(minutes ? { minutes } : {}) }
}
const join = async (p, on) => {
  const key = hex((await sha(bytes(p.uri))).slice(0, 12)), mine = 'at://' + S.me + '/' + ROOT + '.like/' + key, set = v => { if (v) { S.choices.set(p.uri, 0); S.likes.set(p.uri, mine) } else { S.choices.delete(p.uri); S.likes.delete(p.uri) } drawAlong(p.uri) }
  set(on); if (on && mayKeep()) await library().catch(none)
  try { if (on) await put('like', key, { subject: { uri: p.uri, ...(p.cid ? { cid: p.cid } : {}) }, choice: 'backlit:choice/0', ...reached(p), createdAt: now() }); else await erase(mine) } catch (e) { set(!on); wrong(e) }
  drawAlong(p.uri)
}
const howFar = x => x.done ? ['Finished', x.minutes && time(x.minutes)].filter(Boolean).join(', ') : [x.minutes && time(x.minutes), x.progress && 'about ' + x.progress + '%'].filter(Boolean).join(', ') || 'Not started yet'
/** When it starts and who is in, and with [whole] how far each of them is. */
const alongOf = (p, whole) => {
  const e = el('div', { class: 'along', 'data-along': p.uri })
  e.show = () => {
    const mine = S.choices.has(p.uri), all = [...(S.along.get(p.uri) || []), ...(mine ? [{ by: S.me, ...reached(p) }] : [])].sort((a, b) => !!b.done - !!a.done || (b.progress || 0) - (a.progress || 0) || (b.minutes || 0) - (a.minutes || 0)), held = e.contains(document.activeElement)
    e.replaceChildren(el('div', 'line', el('span', '', el('span', 'item', (p.starts > today() ? 'Starts ' : 'Started ') + dayText(p.starts)), all.length ? el('span', 'muted small', many(all.length, 'person is in', 'people are in')) : ''), p.by === S.me ? '' : el('button', { class: 'button quiet slight', onclick: () => { if (!needs()) join(p, !mine) } }, mine ? 'Leave' : 'I\u2019m in')),
      ...(whole ? all.map(x => { const b = el('span', { class: 'bar', 'aria-hidden': 'true' }); b.style.setProperty('--full', (x.progress || 0) + '%'); return el('a', { class: 'person joined', href: toPerson(x.by) }, face(x.by), el('span', '', el('b', '', person(x.by).name), el('span', 'muted small', howFar(x)), x.progress && !x.done ? b : '')) }) : []))
    if (held) { const b = e.querySelector('button'); if (b) b.focus() }
  }
  e.show(); return e
}
const choiceIn = s => { const m = /^backlit:choice\/([0-3])$/.exec(s || ''); return m ? +m[1] : null }
/** Votes for one of the games, for another one than before, or for none when it was the same again. A vote is a like that says which. */
const vote = async (p, n) => {
  const had = S.choices.get(p.uri), key = hex((await sha(bytes(p.uri))).slice(0, 12)), mine = 'at://' + S.me + '/' + ROOT + '.like/' + key, off = had === n, set = v => { if (v === undefined) { S.choices.delete(p.uri); S.likes.delete(p.uri) } else { S.choices.set(p.uri, v); S.likes.set(p.uri, mine) } drawVotes(p.uri) }
  set(off ? undefined : n)
  try { if (off) await erase(mine); else await put('like', key, { subject: { uri: p.uri, ...(p.cid ? { cid: p.cid } : {}) }, choice: 'backlit:choice/' + n, createdAt: now() }) } catch (e) { set(had); wrong(e) }
}
const drawVotes = uri => document.querySelectorAll('[data-vote]').forEach(e => { if (e.dataset.vote === uri) e.show() })
/** The games of a vote. How many votes each has shows once the visitor has voted, so nobody is led by it. */
const ballot = (p, covers) => {
  const e = el('div', { class: 'ballot' + (covers ? ' with-covers' : ''), 'data-vote': p.uri, role: 'group', 'aria-label': p.title })
  e.show = () => {
    const mine = S.choices.get(p.uri), others = S.polls.get(p.uri) || {}, votes = p.games.map((g, i) => (others[i] || 0) + (i === mine ? 1 : 0)), total = votes.reduce((a, b) => a + b, 0), shown = p.by === S.me || mine !== undefined, held = e.contains(document.activeElement) ? [...e.children].indexOf(document.activeElement) : -1
    e.replaceChildren(...p.games.map((g, i) => { const inside = [covers ? art(g.title, picture(p.by, g.cover)) : '', el('span', 'item', g.title), i === mine ? icon('Check') : '', shown && total ? el('span', { class: 'item count', 'aria-label': many(votes[i], 'vote', 'votes') }, String(votes[i])) : ''], b = p.by === S.me ? el('a', { href: toGame(g.title) }, ...inside) : el('button', { 'aria-pressed': String(i === mine), onclick: () => { if (!needs()) vote(p, i) } }, ...inside); b.style.setProperty('--full', (shown && total ? votes[i] / total * 100 : 0) + '%'); return b }), shown ? el('span', 'muted small', total ? many(total, 'vote', 'votes') : 'No votes yet') : '')
    if (held >= 0) e.children[held].focus()
  }
  e.show(); return e
}
const follow = async (who, on) => { try { if (on) await put('follow', who, { subject: who, createdAt: now() }); else await erase('at://' + S.me + '/' + ROOT + '.follow/' + who); if (on) S.follows.add(who); else S.follows.delete(who); following = null } catch (e) { wrong(e) } }

/** A small window in the middle, or at the foot of a phone. Resolves with what was chosen. */
const sheet = (title, ...inside) => new Promise(done => {
  const d = el('dialog', { 'aria-labelledby': 'sheet-title', onclose: () => { d.remove(); done(d.returnValue || '') }, onclick: e => { if (e.target === d) d.close('') } }, el('div', 'sheet', el('h2', { id: 'sheet-title' }, title), ...inside.map(x => typeof x === 'function' ? x(v => d.close(v)) : x)))
  document.body.append(d); d.showModal()
})
const sure = async (title, text, yes) => await sheet(title, el('p', 'muted', text), shut => el('div', 'answers', el('button', { class: 'button quiet', onclick: () => shut('') }, 'Cancel'), el('button', { class: 'button', onclick: () => shut('yes') }, yes))) === 'yes'
const choose = async (title, all) => { const n = await sheet(title, shut => el('div', 'choices', all.map(([label], i) => el('button', { onclick: () => shut(String(i)) }, label)))); if (n !== '') return all[n][1]() }
const send = async link => { try { if (navigator.share && matchMedia('(pointer: coarse)').matches) return await navigator.share({ url: link }); await navigator.clipboard.writeText(link); toast('Link copied') } catch (e) { if (e.name !== 'AbortError') toast(link) } }
const place = () => location.origin + location.pathname
const linkTo = (who, key) => place() + (key ? '?post=' + who + '/' + E(key) : '?person=' + who)
const report = async (who, post, reply) => {
  let why = null; const name = person(who).name, words = el('textarea', { rows: 3, maxlength: 1000, 'aria-label': 'Details (optional)', placeholder: 'Details (optional)' })
  const reasons = { reasonSpam: 'Spam', reasonRude: 'Rude or harassing', reasonSexual: 'Sexual content', reasonViolation: 'Against the law', reasonOther: 'Something else' }
  const said = await sheet(reply ? 'Report this comment' : post ? 'Report this post' : 'Report ' + name, el('p', 'muted', 'This goes to Bluesky\u2019s moderators with your handle. ' + name + ' is not told.'),
    shut => { const b = el('button', { class: 'button', disabled: true, onclick: () => shut('send') }, 'Send report'); return el('div', 'answers tall', el('div', 'reasons', Object.entries(reasons).map(([id, label]) => el('label', '', el('input', { type: 'radio', name: 'why', onchange: () => { why = id; b.disabled = false } }), label))), words, b) })
  if (said !== 'send') return
  try { await call('com.atproto.moderation.createReport', { reasonType: 'com.atproto.moderation.defs#' + why, reason: ['Shared in Backlit, a game tracker.', words.value.trim()].filter(Boolean).join(' '), subject: reply || post ? { $type: 'com.atproto.repo.strongRef', uri: (reply || post).uri, cid: (reply || post).cid } : { $type: 'com.atproto.admin.defs#repoRef', did: who } }, { 'atproto-proxy': PLACES.moderation }); toast('Sent to Bluesky\u2019s moderators') } catch (e) { wrong(e) }
}
const reword = async p => {
  const text = el('textarea', { rows: 6, maxlength: 3000, 'aria-label': 'Text' }); text.value = p.words
  if (await asking('Edit text', [text], () => true) !== true) return
  if (await doing(async () => { const { value: { $type, ...v } } = await record(S.me, 'share', p.key); if (text.value.trim()) v.text = text.value.trim(); else { delete v.text; if (!v.shot) delete v.spoilers } await put('share', p.key, { ...v, editedAt: now() }); await fetchPost(S.me, p.key); delete S.theirs[S.me]; following = null; return true }, 'Saved')) render()
}
/** Everything else that can be done with a post or a person. */
const menu = (who, post, after, reply) => {
  const p = person(who), own = who === S.me, block = on => {
    const q = quiet(), set = name => { S.quiet = { ...q, [name]: on ? [...new Set([...q[name], who])] : q[name].filter(d => d !== who) }; shelf('quiet', S.quiet) }
    shelf('blocked', on && !(S.me && mayKeep()) ? [...new Set([...blocked(), who])] : blocked().filter(d => d !== who)); set('blocked'); if (on && S.follows.has(who)) follow(who, false)
    // The phone keeps the same list, in the account.
    if (S.me && mayKeep()) keepQuiet('blocked', who, on)
    toast(on ? p.name + ' is blocked' : p.name + ' is not blocked anymore'); after ? after() : render()
  }, mute = on => { const q = quiet(); S.quiet = { ...q, muted: on ? [...new Set([...q.muted, who])] : q.muted.filter(d => d !== who) }; shelf('quiet', S.quiet); keepQuiet('muted', who, on); toast(on ? p.name + ' is muted' : p.name + ' is not muted anymore'); after ? after() : render() }
  choose(post ? post.title : p.name, [
    ['Send a link', () => send(linkTo(who, post && post.key))],
    ...(p.handle && !post ? [[own ? 'Edit name and picture on Bluesky' : 'Open on Bluesky', () => open('https://bsky.app/profile/' + p.handle, '_blank', 'noopener')]] : []),
    ...(own && post ? [[post.bluesky ? 'Delete here and on Bluesky' : 'Delete post', async () => {
      if (!await sure('Delete this post?', 'Its likes and comments go too' + (post.bluesky ? ', and so does the post on Bluesky' : '') + '. This cannot be undone.', 'Delete')) return
      try { await erase(post.uri); if (post.bluesky) await erase(post.bluesky).catch(none); S.posts.delete(post.uri); delete S.theirs[who]; if (S.wall) S.wall = S.wall.filter(u => u !== post.uri); following = null; toast('Deleted'); after ? after() : render() } catch (e) { wrong(e) }
    }]] : []),
    ...(own && post && ofGame(post) && !post.rating && mayKeep() ? [['Edit text', () => reword(post)]] : []),
    ...(own && !post ? [['Edit profile', editProfile], ['Statistics', () => go('?show=statistics')], ['Sign out', leave]] : []),
    ...(!own && S.me ? [['Report', () => report(who, post, reply)]] : []),
    ...(!own && S.me && mayKeep() ? [[quiet().muted.includes(who) ? 'Show ' + p.name + ' in Home again' : 'Mute ' + p.name, () => mute(!quiet().muted.includes(who))]] : []),
    ...(!own ? (is => [[is ? 'Unblock ' + p.name : 'Block ' + p.name, () => block(!is)]])(blocked().includes(who) || quiet().blocked.includes(who)) : []),
  ])
}

// Pieces of a page

const face = (who, size) => {
  const p = person(who), drawn = p.icon && Object.hasOwn(FACES, p.icon) && FACES[p.icon], e = el('span', { class: 'face' + (size ? ' ' + size : ''), 'aria-hidden': 'true' })
  if (drawn) { e.style.background = '#' + drawn[0]; e.append(svg('0 0 24 24', drawn[1].map(([ink, d]) => [d, ink === 2 ? '#' + drawn[0] : '#F7F1E6', ink === 1 ? '.55' : '']))); e.firstChild.style.transform = 'scale(.66)'; return e }
  let h = 0; for (const c of who) h = Math.imul(h, 31) + c.charCodeAt(0) | 0
  e.style.background = '#' + TONES[(h % TONES.length + TONES.length) % TONES.length]
  e.append(el('span', '', [...p.name][0].toUpperCase()))
  if (p.avatar) e.append(el('img', { alt: '', src: p.avatar, onerror() { this.remove() } }))
  return e
}
const art = (title, src, score, named) => {
  const e = el('span', named ? { class: 'art', role: 'img', 'aria-label': title + (score ? ', ' + points(score) + ' out of 10' : '') } : { class: 'art', 'aria-hidden': 'true' }, el('i', '', title))
  if (src) e.append(el('img', { alt: '', src, loading: 'lazy', decoding: 'async', onload() { this.classList.add('on') }, onerror() { this.remove() } }))
  if (score) e.append(el('span', 'chip', points(score)))
  return e
}
const blocks = score => { const e = el('span', { class: 'blocks', 'aria-hidden': 'true' }); for (let i = 0; i < 10; i++) { const s = el('span'); s.style.setProperty('--full', Math.max(0, Math.min(10, score - i * 10)) * 10 + '%'); e.append(s) } return e }
const toGame = title => '?game=' + E(title), toPost = p => '?post=' + p.by + '/' + E(p.key), toPerson = who => who === S.me ? '?show=you' : '?person=' + who
const byline = (p, words, more) => el('a', { class: 'person', href: toPerson(p.by) }, face(p.by), el('span', '', el('span', '', el('b', '', person(p.by).name), ' ' + (words || did(p))), el('span', 'muted small', [more, when(p.at), p.edited && 'edited', p.by === S.me && p.bluesky && 'also on Bluesky'].filter(Boolean).join(', '))))
const yearFacts = p => [p.size && many(p.size, 'game', 'games') + ' finished', p.minutes && time(p.minutes)].filter(Boolean).join(', ')
const facts = p => [p.platform, p.minutes && time(p.minutes), p.progress && p.progress + '% through'].filter(Boolean).join(', ')
const taken_ = p => { const src = p.shot && picture(p.by, p.shot.image); if (!src) return null; const e = el('button', { class: 'taken', 'aria-label': 'Enlarge the screenshot from ' + p.title, onclick: () => { const d = el('dialog', { class: 'large-shot', 'aria-label': 'Screenshot from ' + p.title, onclose: () => d.remove(), onclick: () => d.close() }, el('img', { alt: 'Screenshot from ' + p.title, src }), round('Close', 'Close', () => d.close())); document.body.append(d); d.showModal() } }, el('img', { alt: '', src, loading: 'lazy', decoding: 'async', onerror() { e.remove() } })); e.style.aspectRatio = p.shot.shape; return e }
/** What someone wrote, and the screenshot they put with it. Both wait behind one tap when they give something away. */
const wordsOf = p => { if (!p.words && !p.shot) return null; const said = () => el('div', 'told', p.words ? el('p', 'words', p.words) : null, taken_(p)); return p.spoilers ? el('button', { class: 'button quiet', onclick() { this.replaceWith(said()) } }, 'Show the ' + (p.words && p.shot ? 'review and screenshot, they have' : p.words ? 'review, it has' : 'screenshot, it has') + ' spoilers') : said() }
/** A heart that fills with a ring and sparks around it, once, when it is pressed. */
const heartFor = (uri, cid, small, bare) => {
  const b = el('button', { class: 'mark like' + (small ? ' small' : ''), 'data-heart': uri, onclick: () => { if (needs()) return; if (!S.likes.has(uri) && !calm.matches) { b.classList.remove('burst'); void b.offsetWidth; b.classList.add('burst') } heart(uri, cid) } }, el('span', 'beat', icon('Heart'), el('i'), ...Array.from({ length: 7 }, (_, i) => { const s = el('u'); s.style.setProperty('--at', i * 360 / 7 + 'deg'); return s })), el('span', 'count'))
  b.bare = bare; drawHeart(b); return b
}
const drawHeart = b => { const uri = b.dataset.heart, on = S.likes.has(uri), n = hearts(uri); b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); b.lastChild.textContent = b.bare ? n || '' : n ? many(n, 'like', 'likes') : 'Like'; if (b.bare) b.setAttribute('aria-label', n ? 'Like, ' + many(n, 'like', 'likes') : 'Like') }
const draw = uri => document.querySelectorAll('[data-heart]').forEach(b => { if (b.dataset.heart === uri) drawHeart(b) })
/** With [bare] only the numbers stand there, and a screen reader hears the rest. */
const marks = (p, bare) => {
  const n = talkOf(p.uri).length
  return el('div', 'marks', p.kind === 'vote' || p.kind === 'along' ? '' : heartFor(p.uri, p.cid, false, bare), el('a', { class: 'mark', href: toPost(p) + '#write', ...(bare ? { 'aria-label': n ? 'Comment, ' + many(n, 'comment', 'comments') : 'Comment' } : {}) }, icon('Talk'), el('span', '', bare ? n || '' : n ? many(n, 'comment', 'comments') : 'Comment')))
}
/** Where Steam keeps the wide picture of a game. Newer ones are elsewhere, and then what came with the post stands in. */
const wide = p => p && p.steam ? ['library_hero.jpg', 'header.jpg'].map(f => 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + p.steam + '/' + f) : []
/** The first of [all] that loads. A tall one is shown whole, so nothing of it is cut away. */
const scene = (all, place) => {
  const e = el('span', { class: 'scene', 'aria-hidden': 'true' }), left = all.filter(Boolean)
  const next = () => { const src = left.shift(); if (src) e.replaceChildren(el('img', { alt: '', src, decoding: 'async', onload() { if (this.naturalHeight > this.naturalWidth && !place) e.classList.add('tall'); if (place) { this.style.objectPosition = place.x + '% ' + place.y + '%'; this.style.transform = 'scale(' + place.zoom / 100 + ')'; this.style.transformOrigin = this.style.objectPosition } this.classList.add('on') }, onerror: next })); else e.classList.add('bare') }
  next(); return e
}
/** The picture across the head of a page. It runs out into the slate. */
const banner = (all, place) => { const s = scene(all, place); s.classList.add('banner'); return s }
const fan = (by, games) => el('div', { class: 'fan', 'aria-hidden': 'true' }, games.map((g, i, all) => { const off = i - (all.length - 1) / 2, a = art(g.title, picture(by, g.cover)); a.style.transform = `translate(${72 * off}px, ${6 * off * off}px) rotate(${off * 6}deg)`; return a }))
const strip = (by, games, kind) => el('div', kind || 'four', games.map(g => el('a', { href: toGame(g.title) }, art(g.title, picture(by, g.cover), g.score, true))))
/** The box of a game, from Steam or else from the post. */
const boxed = (title, all) => { const e = art(title, null), left = all.filter(Boolean); const next = () => { const src = left.shift(); if (src) e.append(el('img', { alt: '', src, loading: 'lazy', decoding: 'async', onload() { this.classList.add('on') }, onerror() { this.remove(); next() } })) }; next(); return e }
/** One share in the feed: the game's box down its left side, with what was said beside it. [own] is one on the page of its game, where the art is there already. */
const card = (p, own) => {
  const list = p.kind === 'list', goal = p.kind === 'goal', vote = p.kind === 'vote', back = p.kind === 'year', along = p.kind === 'along', several = !ofGame(p), arted = !own && (!several || p.games.length), e = el('article', arted ? 'post' : 'pane card'), foot = el('div', 'foot'), box = arted ? el('div', 'body') : e
  const tell = () => { const first = !p.spoilers && talkOf(p.uri)[0]; foot.replaceChildren(el('div', 'line', marks(p, arted), p.by === S.me || arted ? round('More', 'More options', () => menu(p.by, p)) : null), ...(first && !arted ? [el('a', { class: 'first', href: toPost(p) }, face(first.by, 'little'), el('span', 'muted', el('b', '', first.by === S.me ? 'You' : person(first.by).name), ' ' + first.text))] : [])) }
  tell()
  if (arted) {
    const lead = several ? p.games.find(g => g.cover) || p.games[0] : p, src = picture(p.by, lead.cover)
    if (src) e.append(el('img', { class: 'tint', alt: '', src, loading: 'lazy', onerror() { this.remove() } }))
    e.append(el('a', { class: (list || vote || back) && p.games.length > 3 ? 'side of-four' : (vote || back) && p.games.length > 1 ? p.games.length > 2 ? 'side of-three' : 'side of-two' : 'side', href: toPost(p), 'aria-label': 'Open the post about ' + p.title }, ...(vote || back && p.games.length > 1 || list && p.games.length > 3 ? p.games.slice(0, 4).map(g => art(g.title, picture(p.by, g.cover))) : [boxed(lead.title, [!several && p.steam && 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + p.steam + '/library_600x900.jpg', src])])), box)
  }
  const score = () => p.score && !own ? el('span', { class: 'figure', role: 'img', 'aria-label': points(p.score) + ' out of 10' }, points(p.score)) : null
  if (arted) {
    box.append(byline(p, didIt(p)), goal ? el('div', 'line', el('span', 'what', el('a', { class: 'name', href: toPost(p) }, p.title), el('span', 'muted small', 'Most liked: ' + p.games[0].title + (p.games[0].score ? ', ' + points(p.games[0].score) : '')))) : el('div', 'line', el('span', 'what', el('a', { class: 'name', href: toPost(p) }, p.title), el('span', 'muted small', list ? many(p.size, 'game', 'games') : back ? yearFacts(p) : p.studio ? 'by ' + p.studio.split(',')[0].trim() : '')), list ? null : score()))
    if (vote) box.append(ballot(p)); if (along) box.append(alongOf(p)); if (back) box.append(el('p', 'muted small', p.games.map(g => g.title).join(', ')))
    if (!several && !p.rating && facts(p)) box.append(el('p', 'muted small', facts(p)))
  } else {
    box.append(el('div', 'line', byline(p)))
    if (own) { if (p.score) box.append(blocks(p.score)); if (facts(p)) box.append(el('p', 'muted small', facts(p))) }
    else box.append(el('a', { class: 'name', href: toPost(p) }, p.title), vote ? ballot(p) : along ? alongOf(p) : '')
  }
  const words = wordsOf(p); if (words) { const text = words.querySelector('.words'); if (text) text.classList.add('short'); box.append(words) }
  box.append(foot)
  e.onclick = x => { if (!x.target.closest('a, button') && !String(getSelection())) go(toPost(p)) }
  seen(e, () => listen(p, 20).then(tell))
  return e
}
/** The same as calm() in Records.kt: of each stranger three cards out of any day, and the same longer text only once. */
const fewer = posts => {
  const seen = {}
  return posts.filter(p => {
    if (p.by === S.me || S.follows.has(p.by)) return true
    const o = seen[p.by] = seen[p.by] || { cards: [], said: new Set(), run: 0, length: 0 }, quick = p.rating && !p.words && p.score && !p.shot
    if (quick && o.length && o.length < 12 && o.run - p.at <= 432e5) return !!++o.length
    if (o.cards.filter(at => at - p.at < 864e5).length >= 3) return false
    const said = (p.words || '').toLowerCase().replace(/[^\p{L}\p{N}]/gu, '')
    if (said.length >= 40) { if (o.said.has(said)) return false; o.said.add(said) }
    o.cards.push(p.at); if (quick) { o.run = p.at; o.length = 1 }
    return true
  })
}
/** Ratings without a word that one person gave within half a day stand together. */
const bundled = posts => {
  const out = [], open = {}
  for (const p of posts) {
    if (!p.rating || p.words || !p.score || p.shot) { out.push([p]); continue }
    const o = open[p.by]; if (o && o[0].at - p.at <= 432e5 && o.length < 12) o.push(p); else out.push(open[p.by] = [p])
  }
  return out.flatMap(all => all.length >= 3 ? [all] : all.map(p => [p])).sort((a, b) => b[0].at - a[0].at)
}
/** The same as arranged in Records.kt: newer days first, and within a day posts about the visitor's games, with words, or by people close to them move up some hours. */
const arranged = lines => {
  const games = S.near ? S.near.games : new Set(), close = d => S.follows.has(d) || !!S.near && S.near.people.has(d), out = [], groups = new Map()
  const nudge = ([p, ...more]) => 36e5 * (p.by === S.me ? 11 : (close(p.by) ? 5 : 0) + ([p, ...more].some(x => ofGame(x) && games.has(core(x.title))) ? 4 : 0) + (p.words ? 2 : 0))
  const about = all => all.length === 1 && ofGame(all[0]) ? core(all[0].title) : null, alike = (a, b) => a[0].by === b[0].by || about(a) !== null && about(a) === about(b)
  for (const l of lines) { const at = new Date(l[0].at), key = String(S.leaf.get(l[0].uri) || 0).padStart(6, '0') + ' ' + String(1e8 - Math.floor((at - at.getTimezoneOffset() * 6e4) / 864e5)); groups.set(key, [...(groups.get(key) || []), l]) }
  for (const key of [...groups.keys()].sort()) {
    const left = groups.get(key).map(l => [l[0].at + nudge(l), l]).sort((a, b) => b[0] - a[0]).map(x => x[1])
    while (left.length) {
      const count = {}, fits = l => !out.length || !alike(out[out.length - 1], l); for (const l of left) count[l[0].by] = (count[l[0].by] || 0) + 1
      const next = left.findIndex(l => count[l[0].by] * 2 > left.length && fits(l)); out.push(left.splice(next >= 0 ? next : Math.max(0, left.findIndex(fits)), 1)[0])
    }
  }
  return out
}
/** Whom the visitor's people follow, and the games the visitor shared something about or has in their library. */
const closeBy = async () => {
  const me = S.me, of = [...S.follows].sort().join(); if (!me || S.near && S.near.me === me && S.near.of === of) return
  const [theirs, posts] = await Promise.all([Promise.all([...S.follows].filter(d => !hidden(d)).slice(0, 40).map(d => turn(() => records(d, 'follow')).catch(() => []))), postsBy(me, 100).catch(() => [])])
  if (mayKeep()) await library().catch(none)
  if (S.me === me) S.near = { me, of, people: new Set(theirs.flat().map(r => r.value.subject).filter(d => DID.test(d))), games: new Set([...posts.filter(ofGame), ...L.games.values()].map(p => core(p.title))) }
}
/** Every game of a list, in the order it was given. */
const rows = p => el('ol', 'rows', p.games.map((g, i) => el('li', '', el('a', { href: toGame(g.title) }, el('span', 'muted', String(i + 1)), art(g.title, picture(p.by, g.cover)), el('span', '', el('span', 'item', g.title), g.year ? el('span', 'muted small', String(g.year)) : null), g.score ? el('span', { class: 'figure small-figure', role: 'img', 'aria-label': points(g.score) + ' out of 10' }, points(g.score)) : null))), p.size > p.games.length ? el('li', 'muted', 'And ' + many(p.size - p.games.length, 'more game', 'more games')) : null)
/** Several ratings as one post. Each title opens its own, and the heart is for the newest. */
const ratedCard = all => {
  const p = all[0], first = all.find(x => x.cover) || p, src = picture(first.by, first.cover), foot = el('div', 'foot'), games = el('div', 'rated')
  const tell = () => foot.replaceChildren(el('div', 'line', marks(p, true), round('More', 'More options', () => menu(p.by, p))))
  const name = some => games.replaceChildren(...some.map(x => el('a', { href: toPost(x) }, el('span', 'item', x.title), el('span', { class: 'figure small-figure', role: 'img', 'aria-label': points(x.score) + ' out of 10' }, points(x.score)))), ...(some.length < all.length ? [el('button', { class: 'button quiet', type: 'button', onclick: () => name(all) }, 'And ' + many(all.length - some.length, 'more game', 'more games'))] : []))
  name(all.length <= 5 ? all : all.slice(0, 4)); tell()
  const e = el('article', 'post', src ? el('img', { class: 'tint', alt: '', src, loading: 'lazy', onerror() { this.remove() } }) : null, el('a', { class: all.length > 3 ? 'side of-four' : 'side of-three', href: toPost(p), 'aria-label': 'Open the post about ' + p.title }, ...all.slice(0, 4).map(x => art(x.title, picture(x.by, x.cover)))), el('div', 'body', byline(p, 'rated ' + all.length + ' games'), games, foot))
  e.onclick = x => { if (!x.target.closest('a, button') && !String(getSelection())) go(toPost(p)) }
  seen(e, () => listen(p, 20).then(tell))
  return e
}
const cards = (posts, order = x => x) => order(bundled(posts)).map(all => all.length === 1 ? card(all[0]) : ratedCard(all))
const watched = new WeakMap(), watcher = new IntersectionObserver(all => all.forEach(x => { if (!x.isIntersecting) return; watcher.unobserve(x.target); const f = watched.get(x.target); if (f) f() }), { rootMargin: '200px' })
const seen = (e, f) => { watched.set(e, f); watcher.observe(e) }
const faint = (n, kind) => el('div', { class: 'stack', role: 'status', 'aria-label': 'Loading' }, Array.from({ length: n }, () => el('div', 'faint ' + (kind || ''))))
const empty = (title, text, ...more) => el('div', 'pane still', el('h2', '', title), text ? el('p', 'muted', text) : null, ...more)
// A title in capitals takes the largest size at which no word is cut.
const fit = () => { const e = main.querySelector('.title'); if (!e) return; let size = Math.min(innerWidth < 820 ? .13 * innerWidth : 72, 1.9 * innerWidth / Math.sqrt(e.textContent.length + 4)); do e.style.fontSize = size + 'px'; while (e.scrollWidth > e.clientWidth && (size -= 2) > 22) }
addEventListener('resize', fit); document.fonts.ready.then(() => fit())

// The pages

let following = null, shown = 0
/** Those who use Backlit, as far as a relay knows them. */
const users = async () => { for (const relay of PLACES.relays) { const r = await get(relay + '/xrpc/com.atproto.sync.listReposByCollection?limit=1000&collection=' + ROOT + '.profile').catch(none); if (r) return (r.repos || []).map(x => x.did).filter(d => DID.test(d)) } return null }
/** Everything shared on Backlit, newest first, a page at a time. The index only says where a share is. What it says comes from whoever shared it. */
const wall = async further => {
  const l = await links(MARK, 'share:app', 40, further ? S.next : null)
  let found
  const had = {}, mine = d => d === S.me || S.follows.has(d)
  if (l) found = await Promise.all(l.from.filter(x => mine(x.did) || (had[x.did] = (had[x.did] || 0) + 1) <= 15).map(x => { const had = S.posts.get('at://' + x.did + '/' + ROOT + '.share/' + x.rkey); return had && !had.rating ? had : turn(() => fetchPost(x.did, x.rkey)).catch(none) }))
  else if (further) throw new Fail(0, 'Offline')
  else { // While the index is away, some of those who use Backlit are asked one by one.
    const who = await users(); if (!who) throw new Fail(0, 'Offline')
    const day = Math.floor(Date.now() / 864e5) * 7919, all = [...who]; all.push(...all.splice(0, day % (all.length || 1)))
    found = (await Promise.all(all.slice(0, 40).map(d => turn(() => postsBy(d, 10)).catch(() => [])))).flat().filter(p => p.at > 0)
  }
  found = found.filter(Boolean).sort((a, b) => b.at - a.at); await meet(found.map(p => p.by))
  if (found.length && !found.some(p => S.people[p.by])) throw new Fail(0, 'Offline')
  if (!further) S.leaf.clear(); const leaf = further ? Math.max(0, ...S.leaf.values()) + 1 : 0; for (const p of found) if (!S.leaf.has(p.uri)) S.leaf.set(p.uri, leaf)
  S.wall = [...new Set([...(further ? S.wall : []), ...found.map(p => p.uri)])]; S.next = l && l.from.length ? l.more : null
}
const nearby = async () => {
  const who = [S.me, ...S.follows].filter(d => !hidden(d)).slice(0, 200), all = (await Promise.all(who.map(d => turn(() => postsBy(d, 20)).catch(() => [])))).flat()
  await meet(all.map(p => p.by)); following = all.sort((a, b) => b.at - a.at).slice(0, 120)
}
const feed = async (into, live, mine, anew) => {
  const ready = () => mine ? following && following.filter(p => !hushed(p)) : S.wall && fewer(S.wall.map(u => S.posts.get(u)).filter(p => p && shows(p.by) && !hushed(p)).sort((a, b) => b.at - a.at))
  const show = () => {
    const all = ready(), more = !mine && S.next && el('div', 'end', faint(1)), out = el('div', 'stack', cards(all, mine ? undefined : arranged), more)
    if (!all.length && !more) out.append(mine && !S.follows.size ? empty('Nobody to follow yet', '', el('a', { class: 'button', href: '?show=people' }, 'Find people')) : empty('Nothing shared yet', '', el('a', { class: 'button', href: '?show=people' }, 'Find people')))
    into.replaceChildren(out)
    if (more) seen(more, async () => { try { await wall(true); if (live()) { const y = scrollY; show(); scrollTo(0, y) } } catch (e) { more.replaceChildren(el('button', { class: 'button quiet', onclick: () => { more.replaceChildren(faint(1)); watcher.observe(more) } }, 'Older posts did not load. Try again')) } })
  }
  if (ready()) show(); else into.replaceChildren(faint(3))
  if (ready() && !anew) return
  try { await (mine ? nearby() : Promise.all([wall(), Promise.race([closeBy().catch(none), new Promise(r => setTimeout(r, 2500))])])); if (live()) show() } catch (e) { if (live() && !ready()) into.replaceChildren(empty('Bluesky did not answer', 'Check your connection.', el('button', { class: 'button', onclick: () => render(true) }, 'Try again'))) }
}
/** Someone found by name. Only who uses Backlit has a page here and can be followed. */
const personRow = (who, here) => { const p = person(who), b = on => { const e = el('button', { class: 'button slight' + (on ? ' quiet' : ''), 'aria-label': (on ? 'Stop following ' : 'Follow ') + p.name, onclick: async () => { if (needs()) return; e.disabled = true; await follow(who, !on); e.replaceWith(b(S.follows.has(who))) } }, on ? 'Following' : 'Follow'); return e }; return el('div', 'line found', el(here ? 'a' : 'div', here ? { class: 'person', href: toPerson(who) } : 'person', face(who), el('span', '', el('b', '', p.name), el('span', 'muted small', '@' + p.handle + (here ? '' : ', not on Backlit')))), here ? b(S.follows.has(who)) : null) }
/** Those on Bluesky whose name starts like this, who uses Backlit first. */
const peopleLike = async text => {
  const words_ = text.trim().replace(/^@/, ''), r = await get(PLACES.book + '/xrpc/app.bsky.actor.searchActorsTypeahead?limit=12&q=' + E(words_)), all = (r.actors || []).filter(p => DID.test(p.did) && p.did !== S.me && !hidden(p.did)); for (const p of all) S.people[p.did] = personOf(p)
  const here = await Promise.all(all.map(p => turn(() => front(p.did).catch(none)))); return all.map((p, i) => [p.did, here[i] === true]).filter(([d]) => shows(d)).sort((a, b) => b[1] - a[1])
}
const views = {
  async post(q, live) {
    const [who, key] = q.get('post').split('/'), uri = 'at://' + who + '/' + ROOT + '.share/' + key, had = S.posts.get(uri)
    if (!had || !S.people[who]) main.replaceChildren(el('div', 'faint tall'))
    const [p] = await Promise.all([had || fetchPost(who, key), meet([who]), home(who)])
    if (!live()) return
    if (!p) throw new Fail(400, 'Gone')
    if (hidden(who)) return main.replaceChildren(empty('You blocked ' + person(who).name, '', el('button', { class: 'button quiet', onclick: () => menu(who) }, 'More options')))
    if (S.people[who] && S.people[who].flagged && who !== S.me && !S.follows.has(who) && !views.post.anyway) return main.replaceChildren(empty('Marked by Bluesky\u2019s moderators', 'It may show something you would rather not see.', el('button', { class: 'button quiet', onclick: () => { views.post.anyway = true; render() } }, 'Show it anyway')))
    document.title = p.title + ', shared from Backlit'
    const list = p.kind === 'list', goal = p.kind === 'goal', vote = p.kind === 'vote', back = p.kind === 'year', along = p.kind === 'along', rest = el('div', 'rest'), out = el('article', 'column page'), src = picture(who, p.cover)
    const does = el('div', 'does', round('Share', 'Send a link', () => send(linkTo(who, key))), round('More', 'More options', () => menu(who, p, () => go('?show=community'))))
    if (list) out.append(does, fan(who, p.games.slice(0, 4)), el('h1', 'large', p.title), byline(p, null, many(p.size, 'game', 'games')))
    else if (back) out.append(does, fan(who, p.games), el('h1', 'large', p.title), byline(p, null, yearFacts(p)))
    else if (vote) out.append(does, fan(who, p.games), el('h1', 'large', p.title), byline(p))
    else if (goal) out.append(does, el('h1', 'large', p.title), byline(p))
    else out.append(banner([...wide(p), src]), does, el('div', 'over', el('h1', 'title', el('a', { href: toGame(p.title) }, p.title)), p.score ? el('p', { class: 'score', role: 'img', 'aria-label': points(p.score) + ' out of 10' }, points(p.score)) : null), p.studio ? el('p', 'facts', 'by ', el('b', '', p.studio)) : '', byline(p, null, facts(p)))
    const talk = el('div', 'said-here'); rest.append(...[wordsOf(p), along ? alongOf(p, true) : null, list || back ? rows(back ? { ...p, size: 0 } : p) : vote ? ballot(p, true) : null, talk].filter(Boolean)); out.append(rest); main.replaceChildren(out); fit()
    let to = null, shut = () => { }
    const field = el('textarea', { rows: 1, maxlength: 500, enterkeyhint: 'send', 'aria-label': 'Your comment', placeholder: 'Add comment...' }), sendIt = el('button', { class: 'round main', 'aria-label': 'Send comment', type: 'submit' }, icon('Send')), toward = el('p', { class: 'toward muted small', hidden: true })
    const aim = reply => { to = reply; toward.hidden = !reply; field.placeholder = reply ? 'Add reply...' : 'Add comment...'; toward.replaceChildren(...(reply ? ['Replying to ' + (reply.by === S.me ? 'yourself' : person(reply.by).name), el('button', { class: 'text', type: 'button', onclick: () => aim(null) }, 'Comment on the post instead')] : [])); if (reply) field.focus() }
    const grow = () => { field.style.height = 'auto'; field.style.height = Math.min(field.scrollHeight, 144) + 'px'; sendIt.hidden = !field.value.trim() }; field.oninput = grow; sendIt.hidden = true
    const write = el('form', { class: 'write', onsubmit: async e => {
      e.preventDefault(); const text = field.value.trim(), answered = to; if (!text || sendIt.disabled) return
      sendIt.disabled = true; field.blur()
      try {
        const r = await create('reply', { subject: { uri, ...(p.cid ? { cid: p.cid } : {}) }, ...(answered ? { parent: { uri: answered.uri, ...(answered.cid ? { cid: answered.cid } : {}) } } : {}), text, createdAt: now() })
        S.said.set(uri, [...(S.said.get(uri) || []), { uri: r.uri, cid: r.cid, by: S.me, subject: uri, text, at: Date.now(), up: answered && answered.uri }]); field.value = ''; aim(null); grow(); say(r.uri)
      } catch (x) { wrong(x) } finally { sendIt.disabled = false }
    } }, toward, el('div', '', face(S.me || who, ''), el('span', 'field', field, sendIt)))
    if (matchMedia('(pointer: fine)').matches) field.onkeydown = e => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); write.requestSubmit() } }
    write.join = el('button', { class: 'button quiet', onclick: needs }, 'Sign in to like and comment')
    const said = fresh => r => el('div', { class: 'said' + (r.up ? ' under' : '') + (r.uri === fresh ? ' new' : '') }, el('a', { href: toPerson(r.by), 'aria-label': 'Open the page of ' + person(r.by).name }, face(r.by, r.up ? 'little' : '')), el('div', '', el('b', '', r.by === S.me ? 'You' : person(r.by).name), el('time', '', when(r.at)), el('p', '', r.text), el('div', 'marks', heartFor(r.uri, r.cid, true), S.me ? el('button', { class: 'mark small', onclick: () => aim(r) }, 'Reply') : null)), r.by === S.me ? round('Close', 'Delete your comment', async () => {
      const below = under(r), n = below.length
      if (!await sure('Delete your comment?', (n ? (n === 1 ? 'The reply to it goes too. ' : n + ' replies to it go too. ') : '') + 'This cannot be undone.', 'Delete')) return
      try { await erase(r.uri); for (const x of below) if (x.by === S.me) await erase(x.uri).catch(none); const out = new Set([r, ...below].map(x => x.uri)); S.said.set(uri, S.said.get(uri).filter(x => !out.has(x.uri))); if (to && out.has(to.uri)) aim(null); say() } catch (e) { wrong(e) }
    }) : round('More', 'More options', () => menu(r.by, null, null, r)))
    const say = fresh => {
      if (!live()) return
      const all = talkOf(uri), there = talk.contains(S.me ? write : write.join)
      talk.querySelectorAll('.marks, .talk').forEach(x => x.remove())
      talk.prepend(el('div', 'marks', vote || along ? '' : heartFor(uri, p.cid), el('span', 'mark', icon('Talk'), many(all.length, 'comment', 'comments'))), ...(all.length ? [el('section', { class: 'talk', 'aria-label': 'Comments' }, all.map(said(fresh)))] : []))
      if (!there) talk.append(S.me ? write : write.join)
    }
    say(); if (location.hash === '#write') { if (S.me) field.focus(); else talk.scrollIntoView({ block: 'center' }) }
    // The words are there first. What others say takes a moment longer.
    await listen(p, 50, true); say()
    await Promise.all(talkOf(uri).slice(-20).map(r => turn(() => countHearts(r.uri)))); talkOf(uri).forEach(r => draw(r.uri))
  },

  async person(q, live, anew, who = q.get('person')) {
    const own = who === S.me
    let had = S.theirs[who]
    if (!had || anew || Date.now() - had.at > 120000) {
      if (!had) main.replaceChildren(el('div', 'faint tall'))
      const [, , posts, back] = await Promise.all([home(who), meet([who], true), postsBy(who, 100), S.me && !own ? record(who, 'follow', S.me).then(() => true, () => false) : false])
      had = S.theirs[who] = { posts, back, at: Date.now() }; if (!live()) return
    }
    const { posts, back } = had
    const p = person(who), g = S.pages[who] || { favorites: [], shelves: [] }, scored = posts.filter(x => x.rating && x.score), best = g.favorites.length ? g.favorites.map(f => ({ ...f, href: toGame(f.title) })) : [...posts].filter(x => x.score && ofGame(x)).sort((a, b) => b.score - a.score).filter((x, i, all) => all.findIndex(y => core(y.title) === core(x.title)) === i).slice(0, 4).map(x => ({ ...x, href: toPost(x) }))
    document.title = p.name + ' on Backlit'
    const joined = on => { const b = el('button', { class: 'button follow' + (on ? ' quiet' : ''), 'aria-pressed': String(on), onclick: async () => { if (needs()) return; b.disabled = true; await follow(who, !on); b.replaceWith(joined(S.follows.has(who))) } }, on ? 'Following' : 'Follow'); return b }
    const know = [p.handle && '@' + p.handle, back && (S.follows.has(who) ? 'You follow each other' : 'Follows you'), own && 'Follows ' + S.follows.size].filter(Boolean)
    const intro = S.intros[who] || {}, top = [...posts].filter(ofGame).sort((a, b) => (b.score || 0) - (a.score || 0))[0], out = el('div', 'column page')
    if (!hidden(who)) out.append(intro.banner ? banner([picture(who, intro.banner.cover)], intro.banner) : banner([...wide(top), picture(who, (best.find(x => x.cover) || top || {}).cover)]))
    out.append(el('div', 'does', round('Share', 'Send a link', () => send(linkTo(who))), round('More', 'More options', () => menu(who))), el('div', 'person big', own ? el('button', { class: 'own', 'aria-label': 'Edit profile', onclick: editProfile }, face(who, 'huge'), el('span', 'pen', icon('Edit'))) : face(who, 'huge'), el('div', '', el('h1', 'large', p.name), know.map(f => el('p', 'muted small', f)))))
    if (intro.bio && !hidden(who)) out.append(el('p', 'bio', intro.bio))
    if (hidden(who)) { out.append(empty('You blocked ' + p.name, '')); return main.replaceChildren(out) }
    if (!own) out.append(joined(S.follows.has(who))); else out.append(el('div', 'pair-of', el('button', { class: 'button quiet', onclick: editProfile }, 'Edit profile'), el('a', { class: 'button quiet', href: '?show=statistics' }, 'Statistics'), el('a', { class: 'button quiet', href: '?show=diary' }, 'Diary')))
    if (best.length) out.append(...(g.favorites.length ? [] : [el('h2', '', 'Highest scores')]), el('div', 'four', best.map(x => el('a', { href: x.href }, art(x.title, picture(who, x.cover), x.score, true)))))
    if (scored.length) out.append(el('div', 'pane', el('div', 'numbers', [[scored.length, scored.length === 1 ? 'rating' : 'ratings'], [posts.filter(x => x.words).length, posts.filter(x => x.words).length === 1 ? 'review' : 'reviews'], [points(Math.round(scored.reduce((n, x) => n + x.score, 0) / scored.length)), 'average score']].map(([n, label]) => el('p', '', el('b', '', String(n)), el('span', 'muted small', label)))), spreadOf(scored.map(x => [x.score, 1]))))
    if (S.me && !own) { const c = common(await postsOf(S.me), posts); if (!live()) return; if (c.pairs.length) out.append(el('a', { class: 'pane both', href: '?with=' + who }, el('span', '', el('span', 'item', 'You and ' + p.name), el('span', 'muted small', many(c.pairs.length, 'game', 'games') + ' in common')), c.pairs.length > 2 ? el('span', 'muted', c.agree + '% alike') : null, icon('Next'))) }
    if (g.goal) { const bar = el('span', { class: 'bar', 'aria-hidden': 'true' }); bar.style.setProperty('--full', Math.min(100, g.goal.done / g.goal.target * 100) + '%'); out.append(el('div', 'pane goal', el('p', '', el('b', '', g.goal.done + ' of ' + g.goal.target), ' games finished in ' + g.goal.year), bar)) }
    for (const s of g.shelves) if (s.games.length) out.append(el('h2', '', SHELVES[s.id], el('span', 'muted', ' ' + s.size)), strip(who, s.games.slice(0, 9), 'row'))
    out.append(el('h2', '', 'Shared lately'), posts.length ? el('div', 'stack', cards(posts.slice(0, 40))) : empty('Nothing shared yet', own ? 'Open a game in your library and choose Share.' : ''))
    if (own) out.append(el('p', 'muted small', 'Friends-only posts show only in the app.'))
    main.replaceChildren(out)
  },

  async game(q, live) {
    const title = cut(q.get('game'), 200), mark = await markOf(title), known = [...S.posts.values()].filter(p => ofGame(p) && core(p.title) === core(title)), into = el('div', 'rest', faint(1))
    document.title = title + ' on Backlit'
    // What is known of it here stands there at once, and the visitor's own part before what others say.
    let mine = null, has = !S.me; const top = el('div'), had = await (S.me && mayKeep() ? library().then(() => mineOf(title, q.get('id')), none) : null); if (!live()) return; mine = had; has ||= !mayKeep()
    // A game from a suggestion or a search is known before anyone shares something about it.
    if (!mine && q.has('steam') && !S.shown.has(core(title))) { await shopped().catch(none); if (!live()) return } const steam = num(+q.get('steam'), 1, 1e9), g = mine ? null : S.shown.get(core(title)) || shop && shop.by.get(core(title)) || (steam ? { title, steam, cover: steamArt(steam, 'library_600x900') } : null)
    top.append(mine ? ownPart(mine) : S.me && mayKeep() ? L.off ? offline() : el('button', { class: 'button', onclick: () => { const p = [...S.posts.values()].filter(p => ofGame(p) && core(p.title) === core(title)).sort((a, b) => !!b.steam - !!a.steam)[0] || {}; addIt(g ? g.tags ? asFound(g) : g : { title: p.title || title, year: p.year, steam: p.steam, studio: p.studio, cover: steamArt(p.steam, 'library_600x900') }) } }, 'Add to your library') : '')
    const paint = all => { const p = all.find(x => x.steam) || all.find(x => x.cover) || all[0], shot = all.find(x => x.cover), studio = (all.find(x => x.studio) || {}).studio || g && g.studio; const by = mine && cut(mine.g.developer || mine.g.publisher, 80).split('|')[0] || studio; main.replaceChildren(el('article', 'column page', banner([...(mine ? wideOf(mine) : []), ...wide(p), shot && picture(shot.by, shot.cover), ...(g ? [...wide(g), g.cover] : [])]), mine && !L.off ? el('div', 'does', round('More', 'More options', () => ownMenu(mine))) : '', el('div', 'over', el('h1', 'title', mine ? mine.title : p ? p.title : g ? g.title : title), el('div', 'rated')), by || mine || g ? el('p', 'facts', [by && 'by ' + by, mine ? mine.g.year : g && g.year, mine ? mine.genres.slice(0, 3).join(', ') : g && (g.tags ? genresOf(g) : g.genres)].filter(Boolean).join(', ')) : '', top, into)); fit() }
    paint(known)
    const feeling = felt(mark), [scores, l, about] = await Promise.all([tally(mark, 'share:about', 'scored', scoreIn), links(mark, 'share:said', 40), links(mark, 'share:about', 12)])
    const find = l => Promise.all((l ? l.from : []).map(x => turn(() => fetchPost(x.did, x.rkey)).catch(none))).then(all => all.filter(p => p && core(p.title) === core(title))), [said, others] = await Promise.all([find(l), find(about)]); await meet([...said, ...others].map(p => p.by))
    if (!live()) return
    const reviews = said.filter(p => p.rating && p.words && shows(p.by)).sort((a, b) => b.at - a.at), like = await alikeTo(reviews.map(p => p.by)); if (!live()) return; reviews.sort((a, b) => (like[b.by] >= 80 ? like[b.by] : 0) - (like[a.by] >= 80 ? like[a.by] : 0)); if (S.me && !mine || !main.querySelector('.over')) paint([...known, ...reviews, ...others].filter(p => shows(p.by)))
    const count = scores ? Object.values(scores).reduce((a, b) => a + b, 0) : 0, parts = []
    // Fewer than five say more about who they are from than about the game.
    if (count >= 5) {
      const mean = Math.round(Object.entries(scores).reduce((n, [s, c]) => n + s * c, 0) / count)
      main.querySelector('.rated').append(el('p', { class: 'score', role: 'img', 'aria-label': points(mean) + ' out of 10 on average' }, points(mean)))
      parts.push(el('div', 'pane', el('p', 'muted small', many(count, 'rating', 'ratings')), spreadOf(Object.entries(scores).map(([s, c]) => [+s, c]))))
    } else parts.push(el('p', 'muted', count ? many(count, 'rating', 'ratings') + ' so far. The average shows from five.' : l || scores ? 'No ratings yet' : 'The ratings did not load. Try again in a moment.'))
    const feels = await feeling; if (!live()) return; if (feels.length) parts.push(el('p', 'muted', 'People find it ' + feels.map(feelWord).join(', ')))
    const wants = [...new Set([...known, ...others].filter(p => (p.kind === 'planned' || p.kind === 'wished') && p.by !== S.me && shows(p.by) && !p.rating).map(p => p.by))]; if (wants.length) parts.push(el('p', 'muted', wants.slice(0, 2).map(d => person(d).name).join(' and ') + (wants.length > 2 ? ' and ' + many(wants.length - 2, 'other', 'others') : '') + (wants.length > 1 ? ' want to play it' : ' wants to play it')))
    parts.push(el('h2', '', 'Reviews'), reviews.length ? el('div', 'stack', reviews.map(p => { const e = card(p, true); if (like[p.by] !== undefined) e.querySelector('.person > span + span > span + span')?.prepend(like[p.by] + '% alike, '); return e })) : el('p', 'muted', 'No reviews yet')); into.replaceChildren(...parts)
  },

  async you(q, live, anew) {
    if (S.me) return views.person(q, live, anew, S.me)
    document.title = 'Sign in to Backlit'
    const problem = el('p', { class: 'problem small', role: 'alert' }), button = el('button', { class: 'button wide', onclick: () => start(null) }), other = el('button', { class: 'button plain wide small', onclick: () => elsewhere() }, 'Use another server')
    const label = busy => { button.disabled = other.disabled = busy; button.replaceChildren(svg('0 0 24 24', [[BUTTERFLY, 'currentColor']]), busy ? 'Opening Bluesky' : 'Continue with Bluesky') }
    const WHY = { NoSuchHandle: 'No Bluesky account has this handle. It looks like name.bsky.social', Offline: 'Bluesky did not answer. Check your connection and try again', Cancelled: 'You turned the sign-in down on Bluesky' }, tell = (e, to = problem) => { to.textContent = WHY[e.code] || 'Bluesky did not accept the sign-in. Try again in a moment' }
    const start = async (handle, to) => { problem.textContent = ''; label(true); try { await signIn(handle); return true } catch (e) { tell(e, to) } finally { label(false) } }
    // For an account that lives somewhere else than on Bluesky's own server. Its handle says where.
    const elsewhere = () => { const wrongs = el('p', { id: 'problem', class: 'problem small', role: 'alert' }), field = el('input', { type: 'text', autocomplete: 'username', autocapitalize: 'none', spellcheck: 'false', inputmode: 'url', maxlength: 300, placeholder: 'name.example.com', id: 'handle', 'aria-describedby': 'problem' }), yes = el('button', { class: 'button wide', type: 'submit' }, 'Continue')
      sheet('Use another server', el('p', 'muted', 'For accounts that are not on bsky.social'), el('form', { class: 'server', onsubmit: async e => { e.preventDefault(); if (!field.value.trim()) return field.focus(); yes.disabled = true; wrongs.textContent = ''; if (!await start(field.value, wrongs)) field.focus(); yes.disabled = false } }, el('label', { for: 'handle' }, 'Your handle'), field, wrongs, yes)) }
    label(false)
    main.replaceChildren(el('div', 'join', el('div', 'behind', leaning()), el('div', 'words-in', el('h1', '', 'Share what you play'), el('ul', '', [['People', 'See what your friends are playing'], ['Star', 'Rate, review, and reply']].map(([i, t]) => el('li', '', icon(i), t))),
      framed ? el('p', 'muted', 'Open this page by itself to sign in.') : [problem, button, el('p', 'muted small', 'New to Bluesky? Sign up on the same page.'), other])))
    if (views.you.why) { tell(views.you.why); views.you.why = null }
  },

  /** The visitor beside someone else, from what both have shared. */
  async with(q, live) {
    if (needs()) return
    const who = q.get('with'); main.replaceChildren(el('div', 'faint tall'))
    const [mine, theirs] = await Promise.all([postsOf(S.me), postsOf(who), meet([who]), home(who), home(S.me)]); if (!live()) return
    const name = person(who).name, c = common(mine, theirs), far = Math.min(3, Math.floor(c.pairs.length / 2)), played = new Set(mine.map(p => core(p.title)))
    document.title = 'You and ' + name + ' on Backlit'
    const at = (d, n, aside = 0) => { const f = face(d, 'tiny'); f.style.left = `calc(${n}% + ${aside}px)`; return f }
    const row = x => { const gap = el('i'); gap.style.left = Math.min(x.mine, x.theirs) + '%'; gap.style.width = x.apart + '%'; return el('a', { class: 'scale', href: toGame(x.post.title), 'aria-label': `${x.post.title}. You ${points(x.mine)}, ${name} ${points(x.theirs)}` }, art(x.post.title, picture(x.post.by, x.post.cover)), el('span', '', el('span', 'item', x.post.title), el('span', 'track', el('span', '', gap, at(who, x.theirs, x.apart < 5 ? x.theirs > x.mine ? 8 : -8 : 0), at(S.me, x.mine, x.apart < 5 ? x.theirs > x.mine ? -8 : 8 : 0)))), el('span', 'two', el('span', '', points(x.mine)), el('span', 'muted small', points(x.theirs)))) }
    const loved = theirs.filter((p, i, all) => p.score >= 80 && p.kind !== 'list' && !played.has(core(p.title)) && all.findIndex(y => core(y.title) === core(p.title)) === i).sort((a, b) => b.score - a.score).slice(0, 12)
    main.replaceChildren(el('div', 'column', el('div', 'pair', el('div', 'faces', face(S.me, 'huge'), face(who, 'huge')), c.pairs.length > 2 ? el('p', 'score', c.agree + '%') : null, el('h1', '', 'You and ' + name), el('p', 'muted', c.pairs.length ? many(c.pairs.length, 'game', 'games') + ' in common' + (c.pairs.length > 2 ? ', ' + points(Math.round(c.mean)) + ' apart on average' : '') : 'No game that you both rated yet')),
      c.pairs.length < 4 ? c.pairs.map(row) : [el('h2', '', 'Closest'), ...c.pairs.slice(0, Math.min(3, c.pairs.length - far)).map(row), el('h2', '', 'Furthest apart'), ...c.pairs.slice(-far).reverse().map(row)],
      loved.length ? [el('h2', '', name + ' loved, you have not shared'), strip(who, loved, 'row')] : null))
  },

  async people(q, live) {
    document.title = 'Find people on Backlit'
    const into = el('div'), field = el('input', { type: 'search', placeholder: 'Name or Bluesky handle', 'aria-label': 'Name or Bluesky handle', autocapitalize: 'none', spellcheck: 'false', enterkeyhint: 'search' })
    main.replaceChildren(el('div', 'column', el('h1', '', 'Find people'), el('div', 'search', icon('Search'), field), into))
    let turnNo = 0, ready = null
    const suggest = async () => {
      if (ready) return into.replaceChildren(ready)
      into.replaceChildren(faint(3, 'low')); const mineNow = ++turnNo
      const who = await users() || S.wall && [...new Set(S.wall.map(u => u.slice(5).split('/')[0]))]
      const here = (who || []).filter(d => d !== S.me && !hidden(d)); let known = []
      if (S.me) { let cursor; for (let i = 0; i < 10; i++) { const r = await get(PLACES.book + '/xrpc/app.bsky.graph.getFollows?' + new URLSearchParams({ actor: S.me, limit: 100, ...(cursor ? { cursor } : {}) })).catch(none); known.push(...(r && r.follows || []).map(p => p.did)); cursor = r && r.cursor; if (!cursor) break } known = known.filter(d => here.includes(d) && !S.follows.has(d)).slice(0, 50) }
      const some = known.length ? known : here.filter(d => !S.follows.has(d)).slice(0, 12); await meet(some)
      if (!live() || mineNow !== turnNo) return
      const all = some.filter(shows); ready = el('div', '', all.length ? [el('h2', '', known.length ? 'Already on your Bluesky' : 'On Backlit'), el('p', 'muted small', 'Follows here stay in Backlit'), ...all.map(d => personRow(d, true))] : el('p', 'muted', who ? 'Search for a name.' : 'Bluesky did not answer. Try again in a moment')); into.replaceChildren(ready)
    }
    const search = async () => {
      const words = field.value.trim().replace(/^@/, ''), mineNow = ++turnNo; if (!words) return suggest()
      into.replaceChildren(faint(3, 'low')); await new Promise(go => setTimeout(go, 300)); if (mineNow !== turnNo) return
      const found = await peopleLike(words).catch(none); if (!live() || mineNow !== turnNo) return
      into.replaceChildren(el('div', '', found && found.length ? found.map(x => personRow(...x)) : el('p', 'muted', found ? 'Nobody on Bluesky has this name' : 'Bluesky did not answer. Try again in a moment')))
    }
    field.oninput = search; if (matchMedia('(pointer: fine)').matches) field.focus()
    return suggest()
  },

  async activity(q, live) {
    if (needs()) return
    document.title = 'Activity on Backlit'
    const into = el('div', '', faint(4, 'low')); main.replaceChildren(el('div', 'column', el('h1', '', 'Activity'), into))
    const all = await happened(); if (!live()) return
    const was = new Set(shelf('seen') || []), thing = p => p.kind === 'vote' ? 'your question what to play next' : p.kind === 'goal' ? 'your goal for ' + p.year : p.kind === 'year' ? 'your ' + p.year + ' in games' : p.kind === 'list' ? 'your list ' + p.title : (p.rating ? 'your rating of ' : 'your post about ') + p.title
    const names = who => { const n = who.map(d => person(d).name); return n.length === 1 ? n[0] : n.length === 2 ? n[0] + ' and ' + n[1] : n[0] + ' and ' + (n.length - 1) + ' others' }
    into.replaceChildren(all.length ? el('div', 'pane happened', all.map(a => el('a', { href: a.what === 'follow' ? toPerson(a.by[0]) : toPost(a.post) }, face(a.by[0]), el('span', '', el('span', '', el('b', '', names(a.by)), ' ' + (a.what === 'like' && a.post.kind === 'vote' ? 'voted on what you play next' : a.what === 'like' && a.post.kind === 'along' ? 'plays ' + a.post.title + ' along with you' : a.what === 'like' ? 'liked ' + thing(a.post) : a.what === 'follow' ? 'follows you' : a.what === 'answer' ? 'replied to your comment' : 'commented on ' + thing(a.post))), a.text ? el('span', 'muted small quote', a.text) : null, a.at ? el('span', 'muted small', when(a.at)) : null), a.keys.some(k => !was.has(k)) ? el('i', { class: 'dot', role: 'img', 'aria-label': 'New' }) : null))) : empty('Nothing yet', 'Likes and comments on what you share, and people who follow you, are listed here.'))
    shelf('seen', all.flatMap(a => a.keys)); S.news = 0
  },
}
/** What someone shared, read again after two minutes. */
const postsOf = async who => { let had = S.theirs[who]; if (!had || Date.now() - had.at > 120000) had = S.theirs[who] = { posts: await postsBy(who, 100), back: false, at: Date.now() }; return had.posts }
/** The games two people both scored, the closest first, and what is left of the scale after the average distance between them. */
const common = (mine, theirs) => {
  const latest = all => { const out = new Map(); for (const p of [...all].sort((a, b) => b.at - a.at)) if (p.score && ofGame(p) && !out.has(core(p.title))) out.set(core(p.title), p); return out }
  const a = latest(mine), pairs = [...latest(theirs)].filter(([k]) => a.has(k)).map(([k, p]) => ({ post: p, mine: a.get(k).score, theirs: p.score, apart: Math.abs(a.get(k).score - p.score) })).sort((x, y) => x.apart - y.apart || y.theirs - x.theirs), mean = pairs.reduce((n, x) => n + x.apart, 0) / (pairs.length || 1)
  return { pairs, mean, agree: Math.max(0, Math.round(100 - mean)), mine: a }
}
/** How alike the visitor and each of these people score, in percent, where they have at least three games in common. */
const alikeTo = async who => {
  if (!S.me) return {}
  const mine = [...(await postsOf(S.me).catch(() => [])), ...[...L.games.values()].filter(x => x.score).map(x => ({ title: x.title, score: x.score, kind: 'finished', at: x.at }))], out = {}
  await Promise.all([...new Set(who)].filter(d => d !== S.me && !hidden(d)).slice(0, 20).map(d => turn(async () => { if (!S.tastes.has(d)) S.tastes.set(d, await postsBy(d, 100)); const c = common(mine, S.tastes.get(d)); if (c.pairs.length > 2) out[d] = c.agree }).catch(none))); return out
}
/** How often each score was given, as ten bars. */
const spreadOf = scores => {
  const spread = Array(10).fill(0); for (const [s, c] of scores) spread[Math.min(10, Math.max(1, Math.floor(s / 10))) - 1] += c
  return el('div', { class: 'spread', role: 'img', 'aria-label': 'How often each score was given: ' + spread.map((n, i) => (i + 1) + ': ' + n).join(', ') }, spread.map((n, i) => { const bar = el('i'); bar.style.height = Math.max(3, n / Math.max(...spread) * 72) + 'px'; return el('span', '', bar, el('small', 'muted', String(i + 1))) }))
}
const scoreIn = s => { const m = /^backlit:score\/(\d{1,3})$/.exec(s || ''); return m && num(+m[1], 1, 100) }
/** How many people gave each score, or vote. Without [me], and without [mine] of them where only sums are to be had. Null when the index is away. */
const tally = async (mark, source, path, scoreIn, me, mine) => {
  const q = new URLSearchParams({ subject: mark, source: ROOT + '.' + source, pathToOther: path, limit: 100 })
  try {
    const out = {}, last = {}, all = {}, twice = {}; let cursor
    for (let i = 0; i < 5; i++) { const some = await get(PLACES.links + '/xrpc/blue.microcosm.links.getManyToMany?' + q + (cursor ? '&cursor=' + E(cursor) : '')); for (const r of some.items || []) { const s = scoreIn(r.otherSubject), l = r.linkRecord; if (s === null || !l || l.did === me) continue; (all[l.did] ||= new Set()).add(s); if (!last[l.did] || last[l.did][0] < l.rkey) last[l.did] = [l.rkey, s] } cursor = some.cursor; if (!cursor) break }
    if (!cursor) { for (const [, s] of Object.values(last)) out[s] = (out[s] || 0) + 1; return out }
    // Of the sums, what the people read so far gave beside their last word is taken off, or one account could count once for every score.
    for (const d of Object.keys(all)) for (const s of all[d]) if (s !== last[d][1]) twice[s] = (twice[s] || 0) + 1
    for (const c of (await get(PLACES.links + '/xrpc/blue.microcosm.links.getManyToManyCounts?' + q)).counts_by_other_subject || []) { const s = scoreIn(c.subject); if (s !== null) out[s] = Math.max(0, (num(c.distinct, 0, 1e7) || 0) - (s === mine ? 1 : 0) - (twice[s] || 0)) } return out
  } catch (e) { return null }
}
/** What others did about something of the visitor's, from the index of links. */
const happened = async () => {
  const mine = (await postsBy(S.me, 25).catch(() => [])), out = [], other = d => d !== S.me && !hidden(d)
  await Promise.all([...mine.map(p => turn(async () => {
    const l = await links(p.uri, 'like:subject.uri', 50), who = [...new Set((l ? l.from : []).map(x => x.did).filter(other))]; if (who.length) out.push({ what: 'like', by: who, post: p, at: 0, sort: p.at, keys: who.map(d => 'like ' + d + ' ' + p.uri) })
  })), ...mine.map(p => listen(p, 50, true).then(() => { for (const r of talkOf(p.uri)) if (other(r.by)) { const up = (S.said.get(p.uri) || []).find(x => x.uri === r.up); out.push({ what: up && up.by === S.me ? 'answer' : 'comment', by: [r.by], post: p, text: r.text, at: r.at, sort: r.at, keys: [r.uri] }) } })),
  links(S.me, 'follow:subject', 100).then(l => { for (const d of new Set((l ? l.from : []).map(x => x.did).filter(other))) out.push({ what: 'follow', by: [d], at: 0, sort: 0, keys: ['follow ' + d] }) })])
  await meet(out.flatMap(a => a.by.slice(0, 2))); return out.sort((a, b) => b.sort - a.sort).slice(0, 60)
}
const pickIcon = async () => {
  const mine = S.icons[S.me], pick = await sheet('Your picture', el('p', 'muted', 'Everyone on Backlit sees it.'), shut => el('div', 'icons', Object.keys(FACES).map(name => { const b = el('button', { 'aria-label': name, 'aria-pressed': String(name === mine), onclick: () => shut(name) }); S.icons[S.me] = name; b.append(face(S.me)); S.icons[S.me] = mine; return b })), shut => el('button', { class: 'button quiet', onclick: () => shut('none') }, 'Use the one from Bluesky'))
  if (!pick) return
  try { const had = await record(S.me, 'profile', 'self').then(r => r.value, e => { if (e.status === 400 || e.status === 404) return {}; throw e }), { icon: old, ...rest } = had; await put('profile', 'self', { createdAt: now(), ...rest, ...(pick === 'none' ? {} : { icon: pick }) }); S.icons[S.me] = pick === 'none' ? '' : pick; render() } catch (e) { wrong(e) }
}

// Getting around

const asked = () => {
  const q = new URLSearchParams(location.search)
  if (q.has('post')) { const [d, k, more] = q.get('post').split('/'); if (DID.test(d) && isKey(k) && !more) return ['post', q] }
  else if (q.has('person')) { if (DID.test(q.get('person'))) return [q.get('person') === S.me ? 'you' : 'person', q] }
  else if (q.has('with')) { if (DID.test(q.get('with')) && q.get('with') !== S.me) return ['with', q] }
  else if (q.has('game')) { if (cut(q.get('game'), 200)) return ['game', q] }
  else if (['you', 'people', 'activity', 'library', 'search', 'add', 'find', 'community', 'statistics', 'next', 'diary', 'lists'].includes(q.get('show'))) return [q.get('show'), q]
  return ['home', q]
}
const TABS = ['home', 'search', 'community', 'library', 'you']
const dock = () => { const shown_ = asked()[0], name = shown_ === 'add' ? 'search' : shown_, tab = TABS.indexOf(name); document.body.classList.toggle('in', !!S.me); for (const a of $('dock').children) { const on = a.dataset.tab === name; if (on) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current') } const talk = $('dock').children[2]; talk.classList.toggle('new', S.news > 0); talk.setAttribute('aria-label', 'Community' + (S.news > 0 ? ', ' + S.news + ' new' : '')); if (tab >= 0) { $('dock').style.setProperty('--at', tab); $('dock').style.setProperty('--cells', TABS.map((_, i) => i === tab ? 'var(--open)' : 'var(--wide)').join(' ')) } $('dock').classList.toggle('none', tab < 0); document.body.dataset.at = name }
let depth = 0
const going = { back: false }
const render = async anew => {
  const mine = ++shown, live = () => mine === shown, [name, q] = asked(), on = document.activeElement, named = e => e.tagName + ' ' + (e.getAttribute('aria-label') || e.textContent), was = render.at === location.search && main.contains(on) && on !== main ? named(on) : null; render.at = location.search
  $('hello').hidden = true; if (name !== 'post') views.post.anyway = false
  document.title = 'Backlit, a game log'; dock(); header(name, q)
  try { await views[name](q, live, anew); if (was && live() && document.activeElement === document.body) { const e = [...main.querySelectorAll('button, a, input, select')].find(e => named(e) === was); if (e) e.focus({ preventScroll: true }) } } catch (e) {
    if (!live()) return
    const lost = e.status === 400 || e.status === 404
    main.replaceChildren(el('div', 'still-big', el('h1', '', name === 'post' ? 'This post is not there anymore' : 'This page cannot be shown'), el('p', '', name === 'post' && lost ? 'It was deleted by whoever shared it.' : 'Its server is not answering.'), lost ? null : el('button', { class: 'button quiet', onclick: () => render(true) }, 'Try again')))
  }
}
// The newest release on GitHub. Until it is known, and if GitHub does not answer, the buttons open its page there.
let apk = SOURCE + '/releases/latest'
const latest = async () => {
  const r = await get(SOURCE.replace('https://github.com/', 'https://api.github.com/repos/') + '/releases/latest', { cache: 'default' })
  const file = r.assets.find(a => a.name.endsWith('.apk') && a.browser_download_url.startsWith(SOURCE + '/releases/download/')); if (!file) return
  const before = apk; apk = file.browser_download_url; for (const a of [$('open'), $('get')]) if (a.href === before) a.href = apk
  $('version').textContent = `Version ${cut(r.tag_name, 20).replace(/^v/, '')}, ${(file.size / 1e6).toFixed(1)} MB, for`
}
const header = (name, q) => {
  const open = $('open'), shared = name === 'post' || name === 'person'
  $('back').hidden = !depth || TABS.includes(name)
  open.hidden = !!S.me && !(android && shared) || name === 'you'
  if (android && shared) { const link = SCHEME + ':/open?' + (name === 'post' ? 'post=' + q.get('post') : 'person=' + q.get('person')); open.textContent = 'Open in app'; open.href = link; open.onclick = () => setTimeout(() => { if (document.visibilityState === 'visible') { toast('Backlit does not seem to be on this phone'); open.onclick = null; open.textContent = 'Get the app'; open.href = apk } }, 2000) }
  else if (!TABS.includes(name) && (android || innerWidth >= 820)) { open.textContent = innerWidth >= 820 ? 'Get Backlit for Android' : 'Get the app'; open.href = apk; open.onclick = null }
  else { open.textContent = 'Sign in'; open.href = '?show=you'; open.onclick = null }
}
const go = href => {
  const to = new URL(href, location.href)
  if (to.search === location.search && !to.hash) { scrollTo({ top: 0, behavior: calm.matches ? 'auto' : 'smooth' }); return render(true) }
  history.replaceState({ ...history.state, y: scrollY }, ''); history.pushState({ depth: ++depth }, '', to); scrollTo(0, 0); render().then(() => { const h = main.querySelector('h1'); if (h && document.activeElement === document.body) { h.tabIndex = -1; h.focus({ preventScroll: true }) } })
}
addEventListener('popstate', async e => {
  if (going.back) { going.back = false; return }
  if (e.state === null && location.hash) return
  const to = e.state && e.state.depth || 0, open_ = [...document.querySelectorAll('dialog[open]')].pop()
  // With a window open, Back closes that one and the page stays.
  if (open_ && to < depth) { open_.close(''); going.back = true; return history.go(depth - to) }
  for (const d of document.querySelectorAll('dialog[open]')) d.close('')
  depth = to; const y = e.state && e.state.y || 0, done = render(); requestAnimationFrame(() => scrollTo(0, y)); await done; if (scrollY < y - 200) scrollTo(0, y)
})
document.addEventListener('click', e => {
  const a = e.target.closest('a[href]'); if (!a || e.defaultPrevented || e.button || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || a.target || a.hasAttribute('download')) return
  const h = a.getAttribute('href'); if (h === '#main') { e.preventDefault(); main.focus() } else if (h[0] === '?' || h === './') { e.preventDefault(); go(h) }
})
$('back').append(icon('Back')); $('back').onclick = () => history.back()
for (const a of $('dock').children) a.prepend(icon({ home: 'Home', search: 'Search', community: 'People', library: 'Library', you: 'Person' }[a.dataset.tab]))

/** Covers on a wall that leans back, each column drifting down at its own pace. The style sheet stops it for whoever turned animations off. */
const leaning = () => {
  const box = el('div', { class: 'wall', 'aria-hidden': 'true' }), plane = el('div', 'plane'), fill = () => {
    const unit = Math.min(1.35, Math.max(.8, box.clientWidth / 390)), w = box.clientWidth / unit, h = box.clientHeight / unit / .72, columns = Math.ceil((w * .87 + h * .5) * 1.32 / 162), rows = Math.ceil((w * .5 + h * .87) * 1.36 / 237) + 1
    if (!w || fill.had === columns + ' ' + rows) return
    fill.had = columns + ' ' + rows; plane.style.cssText = `width:${columns * 162}px;height:${(rows - 1) * 237}px;--unit:${unit}`
    // Each column stands there twice, so it can start over without anyone seeing where.
    plane.replaceChildren(...Array.from({ length: columns }, (_, c) => { const one = () => Array.from({ length: rows }, (_, r) => { const [app, folder, file] = WALL[(c * 6 + r) % WALL.length]; return el('img', { alt: '', decoding: 'async', src: 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + app + '/' + (folder ? folder + '/' : '') + (file || 'library_600x900') + '.jpg', onerror() { this.style.visibility = 'hidden' } }) }), e = el('div', '', one(), one()), round = rows * 237
      e.style.cssText = `--round:${round}px;animation-duration:${round / [18, 27, 21, 30, 19, 25][c % 6]}s;animation-delay:${-([40, 170, 95, 10, 130, 60][c % 6]) / [18, 27, 21, 30, 19, 25][c % 6]}s`; return e }))
  }
  box.append(plane); new ResizeObserver(fill).observe(box); return box
}

%LIBRARY%
const begin = async () => {
  history.scrollRestoration = 'manual'; depth = history.state && history.state.depth || 0
  const [name, q] = asked(), way = performance.getEntriesByType('navigation')[0]
  // Whoever has the app goes straight there. Without it, nothing happens. Coming back or reloading means they want the page.
  if (android && !S.me && (name === 'post' || name === 'person') && way && way.type === 'navigate' && !document.referrer.startsWith(location.origin)) location.href = SCHEME + ':/open?' + (name === 'post' ? 'post=' + q.get('post') : 'person=' + q.get('person'))
  let then = null
  // A sign-in comes back to an address of its own, which the app does not open. From there on it is the ordinary one, without loading again.
  if (location.pathname.endsWith('/signed-in.html')) history.replaceState(null, '', './' + location.search)
  if (q.has('state') && !framed) {
    history.replaceState(null, '', location.pathname); try { then = sessionStorage.getItem('back'); sessionStorage.removeItem('back') } catch (e) { }
    main.replaceChildren(faint(3)); $('hello').hidden = true
    try {
      if (await arrive(q)) {
        const who = shelf('me'); S.me = who; S.scope = (await kept('session')).scope
        // One record says that someone uses Backlit, so others can find them. What is there already stays as it is.
        if (await front(who) === false) put('profile', 'self', { createdAt: now() }).catch(none)
      }
    } catch (e) { S.me = null; views.you.why = e; then = '?show=you' }
    if (then && then !== '?show=you' || views.you.why) history.replaceState(null, '', then)
  }
  const me = framed ? null : shelf('me')
  if (me || asked()[0] !== 'home') { $('hello').hidden = true; if (!main.firstChild) main.replaceChildren(faint(3)) }
  if (me) { const read_ = () => kv('readonly', o => o.get('session')), s = await read_().catch(read_).catch(() => 'later'); if (s && s.did === me) { S.me = me; S.scope = s.scope || '' } else if (s !== 'later') shelf('me', null) }
  // Whoever has a library here can open it without a connection too. That takes a copy of this page in the browser.
  if (S.me && navigator.serviceWorker) navigator.serviceWorker.register('offline.js').catch(none)
  if (!S.me) latest().catch(none)
  const first = asked()[0]
  // The library is in this browser already. It does not wait for whom its owner follows.
  if (S.me) { dock(); S.settled = settle(S.me); if (['home', 'search', 'find', 'library', 'next', 'statistics', 'diary', 'lists', 'add'].includes(first)) S.settled.catch(none); else await S.settled }
  await render()
  if (S.me) happened().then(all => { const was = shelf('seen'), keys = all.flatMap(a => a.keys); if (!was) return shelf('seen', keys); S.news = keys.filter(k => !was.includes(k)).length; if (S.news && asked()[0] === 'community') { const y = scrollY; render(); scrollTo(0, y) } else dock() }).catch(none)
}
// Back in touch: what stood there to be looked at can be changed again.
addEventListener('online', () => { if (L.off) { L.at = 0; render() } })
// Signed in or out in another tab.
document.addEventListener('visibilitychange', () => { if (!document.hidden && !framed && begun && (shelf('me') || null) !== S.me) location.reload() })
let begun = false
begin().finally(() => { begun = true })
