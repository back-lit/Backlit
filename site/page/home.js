// What to play. The games to suggest from come as one file, which games.mjs writes once a week. What somebody has and how they liked it is only compared here, in the browser.

/** The ways into the search for someone without a title in mind: Steam's number for the genre, and the game whose picture stands for it. */
const WAYS = [[19, 'Action', 814380], [122, 'RPG', 1086940], [1625, 'Platformer', 504230], [9, 'Strategy', 289070], [1664, 'Puzzle', 620], [21, 'Adventure', 1496590], [1667, 'Horror', 883710], [97376, 'Cozy', 413150, true], [1742, 'Story', 1903340], [1695, 'Open world', 292030]]
// These lists are as in Suggest.kt, and check.js holds the two together.
const MOOD_TAGS = { Calm: 1654, Cozy: 97376, Funny: 4136, Sad: 5608, Dark: 4342, Tense: 4064, Scary: 1667, Epic: 3965, Thoughtful: 15277, Challenging: 4026, Social: 7178 }
const TASTE = {
  4166: ['atmospheric', true, .6], 1654: ['relaxing', true], 97376: ['cozy', true], 4026: ['difficult', true, .8], 4136: ['funny', true, .9], 5608: ['emotional', true], 4342: ['dark', true, .8], 4726: ['cute', true, .8], 1742: ['story-rich', true, .6], 1695: ['open world', true, .7],
  15277: ['thoughtful', true], 1677: ['turn-based', true, .9], 4004: ['retro', true, .7], 1716: ['roguelike', false], 1628: ['metroidvania', false], 29482: ['soulslike', false], 32322: ['deckbuilding', false], 1662: ['survival', false, .9], 1643: ['building', false, .9], 4328: ['city building', false], 87918: ['farming', false],
  4434: ['Japanese role-playing', false], 122: ['role-playing', false, .6], 5716: ['mystery', false], 3942: ['science fiction', false, .6], 1684: ['fantasy', false, .5], 1667: ['horror', false], 1685: ['co-op', false, .7], 1774: ['shooter', false, .8], 1743: ['fighting', false], 699: ['racing', false], 701: ['sports', false], 1752: ['rhythm', false],
  12472: ['management', false], 1687: ['stealth', false], 1664: ['puzzle', false, .8], 1625: ['platform', false, .8], 9: ['strategy', false, .7], 255534: ['automation', false], 1698: ['point and click', false], 3834: ['exploration', false, .6],
}
const KIN = { 3959: 1716, 42804: 1716, 1741: 1677, 4325: 1677, 14139: 1677, 1721: 1667, 3978: 1667, 4231: 122, 4474: 122, 5537: 1625, 1719: 4136, 19995: 4136, 1663: 1774, 3814: 1774, 5613: 5716, 7332: 1643 }
const KNOWN = { RPG: 122, Platformer: 1625, Strategy: 9, Puzzle: 1664, Shooter: 1774, Fighting: 1743, Racing: 699, Sports: 701, 'Co-op': 1685, Cozy: 97376, 'Story rich': 1742, 'Open world': 1695, Roguelike: 1716, Metroidvania: 1628, Soulslike: 29482, Horror: 1667, 'Turn-based': 1677, Difficult: 4026, ...MOOD_TAGS }
const LOUD = [19, 21, 122, 9, 492, 4182, 3859, 7368, 4166, 3871, 4191, 1742, 128, 113, 7481, 3839, 1697, 597, 1684, 21978, 8666, 5350, 493, 12095, 6650, 4667, 4345]

let shop = null, shopping = null
const WEEK = 7 * 864e5, shopped = () => shop ? Promise.resolve(shop) : shopping ||= get('games.json', { cache: 'default' }).then(r => {
  const games = r.games.map(([steam, title, year, studio, liked, votes, box, tags]) => ({ steam, title, year: year || null, studio, liked, votes, core: core(title), cover: 'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/' + steam + '/' + (box || 'library_600x900.jpg'), tags: Array.from({ length: tags.length / 2 }, (_, i) => [tags[2 * i], tags[2 * i + 1]]) }))
  const at = new Map(games.map(g => [g.steam, g])), by = new Map(); for (const g of games) if (!by.has(g.core)) by.set(g.core, g)
  // What rose two weeks ago is not popular this week.
  return shop = { games, at, by, climbed: Date.now() - r.on < 11 * 864e5 ? r.climbed.map(([id, n]) => [at.get(id), n]).filter(p => p[0]) : [] }
}).catch(e => { shopping = null; throw e })
/** How a game of the visitor's stands in the shop, also one that they play elsewhere. */
const inShop = x => shop && (shop.at.get(steamIn(x.g)) || shop.by.get(core(x.title))) || null
const GENRE_NAMES = { ...Object.fromEntries(WAYS.slice(0, 7)), 1774: 'Shooter', 1743: 'Fighting', 699: 'Racing', 701: 'Sports' }, genresOf = g => g.tags.map(([t]) => KIN[t] || t).filter((t, i, all) => all.indexOf(t) === i).map(t => GENRE_NAMES[t]).filter(Boolean).slice(0, 3).join(', ')
/** What is known of a game that is not in the library, to put it there. */
const asFound = g => ({ title: g.title, year: g.year, steam: g.steam, studio: g.studio, cover: g.cover, genres: genresOf(g), names: [g.title, g.title + ' (video game)'] })

const loudness = t => LOUD.includes(t) ? .35 : 1, voiceOf = g => g.voice ||= new Map(g.tags.map(([t, n]) => [t, Math.sqrt(n) * loudness(t)]))
const likeness = (a, b) => { let both = 0, one = 0, two = 0; for (const [t, n] of a) { both += n * (b.get(t) || 0); one += n * n } for (const n of b.values()) two += n * n; return one && two ? both / Math.sqrt(one * two) : 0 }
const PARTIAL = /\b(prologue|demo|playtest|soundtrack|dedicated server)\b/i, sound = g => g.liked >= 78 && g.votes >= 800 && !PARTIAL.test(g.title), worth = g => g.votes < 1 ? 0 : g.liked / 100 * Math.min(1, Math.log10(g.votes) / 4.5)
/** What the parts and editions of one series have in common. */
const family = title => { const w = title.toLowerCase().split(':')[0].split(' - ')[0].split(/[^\p{L}\p{N}']+/u).filter(Boolean), end = w.slice(1).findIndex(t => /^(\d+|[ivx]+|remastered|remake|definitive|enhanced|complete|ultimate|deluxe|goty|edition|game|redux|directors?|director's)$/.test(t)); return (end < 0 ? w : w.slice(0, end + 1)).join(' ') }
/** What somebody thinks of a game: above 0 for more of it, below for less. Null when nothing says. */
const opinion = (x, average) => x.shelf === 'WISHLIST' ? null : x.score ? (n => x.score >= 80 ? Math.max(.8, n) : n)((x.score - (average ?? 70)) / 10) : x.shelf === 'DROPPED' ? -1 : x.minutes >= 1200 ? 1 : x.shelf === 'FINISHED' ? .5 : null
const meanOf = games => { const all = games.filter(x => x.score); return all.length ? Math.floor(all.reduce((n, x) => n + x.score, 0) / all.length) : null }
/** The games a suggestion may start from, the best first. Without scores it is the ones played most. */
const seedsOf = games => {
  const all = games.filter(x => x.shelf !== 'WISHLIST' && inShop(x)), good = all.filter(x => x.score >= 80).sort((a, b) => b.score - a.score || b.at - a.at).slice(0, 12)
  return good.length ? good : all.filter(x => !x.score && x.shelf !== 'DROPPED' && x.minutes >= 600).sort((a, b) => b.minutes - a.minutes).slice(0, 6)
}
const closest = (from, to, without = new Set(), most = 12) => {
  const series = new Set(); return from.filter(g => sound(g) && !without.has(g) && !mineOf(g.title, null, g.year)).map(g => [likeness(to, voiceOf(g)) * worth(g), g]).sort((a, b) => b[0] - a[0]).map(p => p[1]).filter(g => { const f = family(g.title); return !series.has(f) && series.add(f) }).slice(0, most)
}
/** What the visitor's games are called, weighed by what they think of them, with how many liked games each word is on. */
const tasteOf = games => {
  const average = meanOf(games), sum = new Map()
  for (const x of games) {
    const much = opinion(x, average); if (much === null) continue
    const s = inShop(x), said = new Map(s && s.tags.length ? s.tags.map(([t, n]) => [t, Math.sqrt(n / s.tags[0][1])]) : [...x.genres, ...words(x.g.traits, ',')].filter(n => Object.hasOwn(KNOWN, n)).map(n => [KNOWN[n], .7]))
    for (const m of words(x.g.moods, '|')) if (Object.hasOwn(KNOWN, m)) said.set(KNOWN[m], 1)
    const near = new Map(); for (const [t, n] of said) { const k = KIN[t] || t; near.set(k, Math.max(near.get(k) || 0, n)) }
    for (const [t, n] of near) { const [all, count] = sum.get(t) || [0, 0]; sum.set(t, [all + much * n, count + (much > 0)]) }
  }
  return sum
}
/** The one or two words that say best what somebody likes. Empty while too little is known: a word needs three games. */
const likesIn = taste => {
  const sure = [...taste].filter(([t, [n, count]]) => TASTE[t] && count >= 3 && n > 1).map(([t, [n]]) => [t, n * (TASTE[t][2] || 1)]).sort((a, b) => b[1] - a[1]); if (!sure.length) return []
  const feels = p => TASTE[p[0]][1], near = sure.slice(1).filter(p => p[1] >= sure[0][1] * .5), other = near.find(p => feels(p) !== feels(sure[0])) || (feels(sure[0]) ? near[0] : null)
  return [sure[0], other].filter(Boolean).sort((a, b) => feels(b) - feels(a)).map(p => p[0])
}
const ideasFor = (games, turn) => {
  const seeds = seedsOf(games); let from = null, because = []
  for (let i = 0; i < Math.min(3, seeds.length) && !from; i++) { const x = seeds[(today() + turn + i) % seeds.length], s = inShop(x), near = closest(shop.games, voiceOf(s), new Set([s])); if (near.length >= 4) { from = x; because = near } }
  const taste = tasteOf(games), likes = likesIn(taste), to = new Map([...taste].map(([t, [n]]) => [t, Math.max(0, n) * loudness(t)]))
  const liked = likes.length ? closest(shop.games.filter(g => { const own_ = g.tags.map(p => KIN[p[0]] || p[0]); return likes.every(t => own_.includes(t)) }), to, new Set(because.slice(0, 8))) : []
  return { from, because, liked: liked.length >= 4 ? liked : [], likes: likes.map(t => TASTE[t][0]).join(likes.length > 1 && likes.every(t => TASTE[t][1]) ? ', ' : ' ') }
}

// Covers that can be added

/** The page of a game that may not be in the library. The number leads to its pictures when the page is opened again. */
const toFound = g => '?game=' + E(g.title) + (g.steam ? '&steam=' + g.steam : '')
/** A cover that leads to the game, with a button that puts it in the backlog at once. */
const addable = (g, said, named) => {
  let has = S.me && mineOf(g.title, null, g.year); const link = el('a', { href: has ? toMine(has) : toFound(g), 'aria-label': g.title + (said ? ', ' + said : ''), onclick: () => { S.shown.set(core(g.title), g) } }, boxed(g.title, [g.cover, steamArt(g.steam, 'header')].filter((u, i, all) => u && all.indexOf(u) === i))), spot = el('span', 'spot')
  const paint = () => spot.replaceChildren(has ? el('span', { class: 'plus on', role: 'img', 'aria-label': 'In your library' }, icon('Check')) : plus)
  const plus = el('button', { class: 'plus', 'aria-label': 'Add ' + g.title + ' to Backlog', title: 'Add to Backlog', onclick: async () => { if (needs()) return; plus.disabled = true; has = await quickAdd(g); plus.disabled = false; if (has) { link.href = toMine(has); paint() } } }, icon('Add'))
  if (!L.off) paint(); return el('div', 'idea', link, spot, named ? el('p', { 'aria-hidden': 'true' }, el('span', '', g.title), said ? el('span', 'muted small', said) : null) : null)
}
const quickAdd = async g => { const x = await doing(async () => addGame(await learned(g), 'BACKLOG', g.platform)); if (!x || !x.key) return null; toast(x.shelf === 'BACKLOG' ? g.title + ' added to Backlog' : 'Already in your library'); return x }
/** A row that goes on past the edge. A finger pushes it and a keyboard walks through it, so the two arrows are for a mouse. */
const pushed = (row, title, beside) => {
  const arrow = (way, name) => { const e = round(way < 0 ? 'Back' : 'Next', name, () => row.scrollBy({ left: way * row.clientWidth * .8, behavior: calm.matches ? 'auto' : 'smooth' })); e.tabIndex = -1; e.setAttribute('aria-hidden', 'true'); return e }, two = [arrow(-1, 'Back'), arrow(1, 'More')], tell = () => { two[0].disabled = row.scrollLeft < 8; two[1].disabled = row.scrollLeft + row.clientWidth > row.scrollWidth - 8; ends.hidden = row.scrollWidth <= row.clientWidth }, ends = el('span', 'ends', two)
  row.onscroll = tell; new ResizeObserver(tell).observe(row); return [el('div', 'top', el('h2', '', title), beside ? el('span', 'muted small', beside) : null, ends), row]
}
const ideaRow = (title, games, beside) => el('section', 'ideas', pushed(el('div', 'row', games.map(([g, said]) => addable(g, said, true))), title, beside))

/** What people here started this week, and how many of them. */
const playedNow = () => {
  const by = new Map(); for (const p of S.posts.values()) if (p.kind === 'started' && p.at > Date.now() - WEEK && shows(p.by) && !hushed(p)) { const c = core(p.title); by.set(c, [...(by.get(c) || []), p]) }
  return [...by.values()].map(all => [all.find(p => p.cover) || all.find(p => p.steam) || all[0], new Set(all.map(p => p.by)).size]).sort((a, b) => b[1] - a[1]).slice(0, 48)
}
const listsHere = () => { const had = new Set(); return [...S.posts.values()].filter(p => p.kind === 'list' && p.games.length > 2 && shows(p.by) && !hushed(p)).sort((a, b) => b.at - a.at).filter(p => { const k = p.by + core(p.title); return !had.has(k) && had.add(k) }) }
const listRow = p => el('a', { class: 'result', href: toPost(p) }, art(p.title, picture(p.by, (p.games.find(g => g.cover) || {}).cover)), el('span', '', el('span', 'item', p.title), el('span', 'muted small', many(p.size, 'game', 'games') + ', by ' + person(p.by).name)))
/** One game found. It opens the choice of shelves, and the plus puts it in the backlog at once. [again] draws the list anew, as more may have been found in the meantime. */
const result = (g, again) => {
  const has = S.me && mineOf(g.title, null, g.year), about = has ? has.score ? 'You gave it ' + points(has.score) : 'In ' + SHELF[has.shelf] : [g.year, g.says || g.studio, g.phone && 'phone game'].filter(Boolean).join(', '), done_ = () => { again(); const b = [...main.querySelectorAll('.hit')].find(h => h.dataset.of === core(g.title)); if (b) b.firstChild.focus({ preventScroll: true }) }
  const plus = has ? el('span', { class: 'plus on', role: 'img', 'aria-label': 'In your library' }, icon('Check')) : el('button', { class: 'plus', 'aria-label': 'Add ' + g.title + ' to Backlog', title: 'Add to Backlog', onclick: async () => { if (needs()) return; plus.disabled = true; if (await quickAdd(g)) done_(); else plus.disabled = false } }, icon('Add'))
  return el('div', { class: 'hit', 'data-of': core(g.title) }, el('button', { class: 'result', onclick: () => { if (has) return go(toMine(has)); S.shown.set(core(g.title), g); if (S.me) addIt(g, done_); else go(toFound(g)) } }, boxed(g.title, [g.cover, g.icon]), el('span', '', el('span', 'item', g.title), el('span', 'muted small', about))), has || !L.off ? plus : '')
}

// Home

let turned = 0, lovedBy = null
const nowPlaying = all => el('section', '', pushed(el('div', 'playing' + (all.length === 1 ? ' one' : ''), all.map(x => {
  const had = x.now ? x.now.before + x.now.sessions.reduce((n, s) => n + s.minutes, 0) : 0, last = x.sessions[0], usual = !x.counted && last && last.minutes
  const quick = usual && el('button', { class: 'button quiet slight', 'aria-label': 'Log ' + time(usual) + ' for today', onclick: async () => { quick.disabled = true; const done_ = await doing(() => change(x.key, (v, g) => setLog(v, g, today(), usual, '', ''))); quick.disabled = false; if (done_) { toast('Logged ' + time(usual), restore(done_, done_.was)); render() } } }, '+' + time(usual))
  return el('article', 'pane now', el('a', { href: toMine(x), 'aria-label': x.title }, tile(x)), el('div', '', el('a', { class: 'item', href: toMine(x) }, x.title), el('p', 'muted small', had ? time(had) + (last ? ', last played ' + lastDay(last.on) : '') : 'Just started'), L.off ? '' : el('div', 'duo', el('button', { class: 'button slight', onclick: () => logTime(x) }, 'Log'), quick)))
})), 'Playing'))
const lastDay = n => { const ago = today() - n; return ago <= 0 ? 'today' : ago === 1 ? 'yesterday' : ago < 7 ? new Date(n * 864e5).toLocaleDateString(undefined, { timeZone: 'UTC', weekday: 'long' }) : new Date(n * 864e5).toLocaleDateString(undefined, { timeZone: 'UTC', day: 'numeric', month: 'short' }) }
const fromBacklog = () => {
  const order = lineUp(); if (!order.length) return ''
  const lead = turns().find(x => x.shelf === 'BACKLOG'), into = el('section'); let i = 0
  const show = () => {
    const x = order[i % order.length], title = el('a', { class: 'title', href: toMine(x) }, x.title), facts = [x.genres.slice(0, 2).join(', '), lengthOf(x.g) && 'about ' + lengthOf(x.g) + ' h'].filter(Boolean).join(', '); title.style.fontSize = Math.min(40, 680 / Math.sqrt(x.title.length + 6) / 2) + 'px'
    into.replaceChildren(el('div', 'top', el('h2', '', x === lead ? 'Up next' : 'From your backlog'), el('a', { class: 'text', href: '?show=next' }, 'All')), el('div', 'ahead', scene(wideOf(x)), el('div', { class: 'over', 'aria-live': 'polite' }, title, facts ? el('p', 'muted', big(facts)) : ''), L.off ? '' : el('div', 'duo', el('button', { class: 'button', onclick: async () => { if (await doing(() => change(x.key, (v, g) => setShelf(v, g, 'PLAYING')))) go(toMine(x)) } }, 'Start'), order.length > 1 ? el('button', { class: 'button quiet', onclick: () => { i++; show(); into.querySelector('.duo .quiet').focus({ preventScroll: true }) } }, 'Another') : '')))
  }
  show(); return into
}
/** Nine or better from the people the visitor follows, without what they have. Those who score alike speak first. */
const findLoved = async () => {
  if (!following) await nearby(); const like = await alikeTo([...S.follows]), good = some => { const seen_ = new Set(); return some.filter(p => p.by !== S.me && ofGame(p) && p.score >= 90 && !hidden(p.by) && !hushed(p) && !mineOf(p.title, null, p.year)).sort((a, b) => b.score - a.score || b.at - a.at).filter(p => { const c = core(p.title); return !seen_.has(c) && seen_.add(c) }).slice(0, 12) }
  const near = good((following || []).filter(p => like[p.by] >= 80)), all_ = near.length >= 3 ? near : good(following || [])
  return lovedBy = { me: S.me, alike: near.length >= 3, games: all_.map(p => [{ title: p.title, year: p.year, steam: p.steam, studio: p.studio, cover: picture(p.by, p.cover) || steamArt(p.steam, 'library_600x900') }, person(p.by).name + ' ' + points(p.score)]) }
}
const popular = () => shop && shop.climbed.length ? ideaRow('Popular this week', shop.climbed.slice(0, 12).map(([g, n]) => [g, 'Up ' + many(n, 'place', 'places')]), 'on Steam') : ''

Object.assign(views, {
  async home(q, live, anew) {
    if (!S.me) {
      $('hello').hidden = false; $('hello').querySelectorAll('img[data-src]').forEach(i => { i.src = i.dataset.src; i.removeAttribute('data-src') }); if (!$('wall').firstChild) $('wall').append(leaning())
      main.replaceChildren(); await shopped().catch(none); if (live()) main.replaceChildren(el('div', 'column wide ideas-only', popular())); return
    }
    if (anew) { turned++; lovedBy = null } if (lovedBy && lovedBy.me !== S.me) lovedBy = null
    const into = el('div', 'column wide home'); let trouble = null
    const draw = () => {
      if (!live()) return
      const games = [...L.games.values()], playing = shown_(games.filter(x => x.shelf === 'PLAYING')).sort(ORDERS.recent[1]), ideas = shop && games.length ? ideasFor(games, turned) : null
      into.replaceChildren(...[el('h1', 'unseen', 'Home'), trouble && noLibrary(trouble), L.off ? offline() : null, !games.length && !trouble ? empty('Your shelves are empty', '', el('div', 'pair-of', el('a', { class: 'button', href: '?show=search' }, 'Add a game'), ...importButton())) : null, playing.length ? nowPlaying(playing) : null, games.length ? fromBacklog() : null,
        ideas && ideas.from && ideaRow(ideas.from.score ? 'Because you gave ' + ideas.from.title + ' ' + points(ideas.from.score) : 'Because you played ' + ideas.from.title, ideas.because.map(g => [g])), ideas && ideas.liked.length ? ideaRow('You like ' + ideas.likes + ' games', ideas.liked.map(g => [g])) : null,
        lovedBy && lovedBy.games.length ? ideaRow(lovedBy.alike ? 'Loved by people who score like you' : 'Loved by people you follow', lovedBy.games) : null, popular()].filter(Boolean))
    }
    if (mayKeep()) await recall(); if (!live()) return; main.replaceChildren(into); if (L.games.size) draw(); else into.replaceChildren(el('h1', 'unseen', 'Home'), faint(2))
    const news = L.news; await Promise.all([library(anew).catch(e => { if (!(L.games.size && (e.code === 'Offline' || e.status >= 500))) trouble = e }), shopped().catch(none)]); draw()
    if (!lovedBy && !L.off) { await S.settled; if (!S.follows.size || !live()) return; await findLoved().catch(none); if (lovedBy && lovedBy.games.length) { const y = scrollY; draw(); scrollTo(0, y) } }
  },

  async community(q, live, anew) {
    const into = el('div'), mine = !!S.me && shelf('feed') === 'following'; document.title = 'Community on Backlit'
    const pick = to => () => { shelf('feed', to); views.community(q, live) }, seg = (label, to, on) => el('button', { 'aria-pressed': String(on), onclick: pick(to) }, label)
    const bell = round('Bell', S.news ? 'Activity, ' + S.news + ' new' : 'Activity', () => go('?show=activity')); if (S.news) bell.append(el('i', 'dot'))
    main.replaceChildren(el('div', 'column', el('h1', S.me ? 'unseen' : '', 'Community'), S.me ? el('div', 'tools', el('div', { class: 'tabs', role: 'group', 'aria-label': 'What to show' }, seg('Everyone', 'everyone', !mine), seg('Following', 'following', mine)), bell) : '', into))
    return feed(into, live, mine, anew)
  },

  async search(q, live) {
    document.title = 'Search Backlit'
    const had = (history.state || {}).find, f = el('input', { type: 'search', placeholder: 'Games, people and lists', 'aria-label': 'Games, people and lists', enterkeyhint: 'search', autocapitalize: 'none', spellcheck: 'false' }), into = el('div', { role: 'status' }), idle = el('div')
    f.value = had ?? cut(q.get('find'), 200); main.replaceChildren(el('div', 'column wide', el('h1', 'unseen', 'Search'), el('div', 'search', icon('Search'), f), into, idle))
    if (S.me && mayKeep()) library().catch(none); shopped().then(() => { if (live() && redraw) redraw() }, none)
    const byHand = async () => { if (needs()) return; const t = field(f.value.trim(), { required: true }), y = el('input', { type: 'number', min: 1950, max: 2100 }), [on, onField] = platformField(''); if (await asking('Add a game', [labelled('Title', t), labelled('Year', y), onField], () => !!t.value.trim(), 'Next') === true) addIt({ title: t.value.trim(), year: y.value ? num(+y.value, 1950, 2100) : null, platform: on.value.trim() }) }
    const ways = () => idle.replaceChildren(el('div', 'chips links', ...[['By mood', '?show=find&what=mood'], ['Well known', '?show=find&what=known'], playedNow().length ? ['Played now', '?show=find&what=now'] : null, listsHere().length ? ['Lists', '?show=find&what=lists'] : null, ['People', '?show=people']].filter(Boolean).map(([t, to]) => el('a', { href: to }, t)), ...(S.me ? importButton() : [])), el('h2', '', 'Genres'), el('div', 'genres', WAYS.map(([t, name, art_, right]) => el('a', { href: '?show=find&what=' + t, class: right && 'right' }, scene([steamArt(art_, 'library_hero'), steamArt(art_, 'header')]), el('span', '', name)))))
    let n = 0, allGames = false, allPeople = false, redraw = null
    const search = async () => {
      const text = f.value.trim(), turn_ = ++n, now_ = () => live() && turn_ === n; history.replaceState({ ...history.state, find: f.value }, '')
      idle.hidden = text.length >= 2; redraw = null; if (text.length < 2) return into.replaceChildren()
      const low = text.toLowerCase(), c = core(text), near = g => core(g.title) === c ? 0 : core(g.title).startsWith(c) ? 1 : 2, close = t => t.toLowerCase().includes(low) || c && core(t).includes(c)
      let a, b, who
      const paint = redraw = () => {
        const sold = shop ? shop.games.filter(g => close(g.title)).sort((a, b) => near(a) - near(b) || b.votes - a.votes).slice(0, 12).map(asFound) : [], lists = listsHere().filter(p => close(p.title) || p.games.some(g => core(g.title) === c)).slice(0, 8)
        // A game that several know is one result, the one that says more. What people here shared is known without asking anyone.
        const own_ = [...L.games.values()].filter(x => close(x.title)).map(x => ({ title: x.title, year: num(x.g.year, 1950, 2100), steam: steamIn(x.g), cover: coversOf(x)[0] })), all_ = new Map(), put_ = g => { const k = core(g.title), had = all_.get(k); all_.set(k, had ? { ...g, ...had, article: had.article || g.article, more: had.more || g.more, says: had.says || g.says, year: had.year || g.year, cover: had.cover || g.cover } : g) }
        own_.forEach(put_); sold.forEach(put_); for (const p of S.posts.values()) if (ofGame(p) && p.steam && p.title.toLowerCase().includes(low)) put_({ title: p.title, year: p.year, steam: p.steam, studio: p.studio, cover: steamArt(p.steam, 'library_600x900') }); (a || []).forEach(put_); for (const g of b || []) if (!all_.has(core(g.title))) put_(g)
        const found = [...all_.values()].map((g, i) => [near(g), i, g]).sort((x, y) => x[0] - y[0] || (x[0] === 1 ? x[2].title.length - y[2].title.length : 0) || x[1] - y[1]).map(x => x[2]), waits = a === undefined, folks = (who || []).length, cut_ = !allGames && found.length > 4 && (folks || lists.length)
        const head = (title, more, all) => el('div', 'top', el('h2', '', title), more ? el('button', { class: 'text', onclick: all }, 'All') : null)
        into.replaceChildren(...[head('Games', cut_, () => { allGames = true; paint() }), found.length ? el('div', 'rows', (cut_ ? found.slice(0, 4) : found).map(g => result(g, paint))) : waits ? faint(4, 'low') : el('p', 'muted', a ? 'No game found' : b ? 'Only phone games answered. Try again in a minute for the rest' : 'The search did not answer. Try again in a minute'),
          folks ? el('div', '', head('People', who.length > 3 && !allPeople, () => { allPeople = true; paint() }), (allPeople ? who : who.slice(0, 3)).map(x => personRow(...x))) : null, lists.length ? el('div', '', head('Lists'), el('div', 'rows', lists.map(listRow))) : null, waits ? null : el('button', { class: 'button quiet by-hand', onclick: byHand }, 'Not here? Add it yourself')].filter(Boolean))
      }
      paint(); await new Promise(go_ => setTimeout(go_, 500)); if (!now_()) return
      await Promise.all([
        Promise.all([wiki(text).catch(() => new Promise(go_ => setTimeout(go_, 2500)).then(() => now_() ? wiki(text) : null)).catch(none), phones(text).catch(none)]).then(r => { [a, b] = r; if (now_()) paint() }),
        peopleLike(text).then(r => { who = r; if (now_()) paint() }).catch(none)])
    }
    f.oninput = () => { allGames = allPeople = false; search() }; ways(); if (f.value) search(); else if (matchMedia('(pointer: fine)').matches) f.focus()
    if (!S.wall) { await wall().catch(none); if (live() && S.wall) { ways(); if (redraw) redraw() } }
  },

  /** A wall of covers: one genre, a mood, what is well known, or what people here play. */
  async find(q, live) {
    const what = q.get('what') || '', name = (WAYS.find(k => String(k[0]) === what) || [])[1] || { mood: 'By mood', known: 'Well known', now: 'Played now', lists: 'Lists' }[what]; if (!name) return go('?show=search')
    document.title = name + ' on Backlit'; const into = el('div'), chips = el('div'), page = el('div', 'column wide', el('h1', '', name), chips, into); main.replaceChildren(page); into.replaceChildren(faint(2))
    if (S.me && mayKeep()) await recall(); if (what === 'now' || what === 'lists') { if (!S.wall) await wall(); if (!live()) return; if (what === 'lists') return into.replaceChildren(el('div', 'rows', listsHere().map(listRow))); return into.replaceChildren(el('div', 'many wall-of', playedNow().map(([p, n]) => addable({ title: p.title, year: p.year, steam: p.steam, studio: p.studio, cover: picture(p.by, p.cover) }, many(n, 'person', 'people'), true)))) }
    await shopped(); if (!live()) return
    const fill = all => { const grid = el('div', 'many wall-of'), more = (from, to) => { grid.append(...all.slice(from, to).map(g => addable(g))); if (all.length > to) seen(grid.lastChild, () => more(to, to + 48)) }; into.replaceChildren(grid); more(0, 48) }
    const called = tag => shop.games.filter(g => g.liked >= 70 && g.votes >= 300 && !PARTIAL.test(g.title) && g.tags.some(p => p[0] === tag)).sort((a, b) => strength(b, tag) * Math.log10(b.votes) - strength(a, tag) * Math.log10(a.votes)), strength = (g, tag) => .5 + g.tags.find(p => p[0] === tag)[1] / 200
    if (what === 'known') return fill([...shop.games].filter(g => g.liked >= 80).sort((a, b) => b.votes - a.votes).slice(0, 96))
    if (what !== 'mood') return fill(called(+what))
    const mood = (history.state || {}).mood, pick = m => { history.replaceState({ ...history.state, mood: m }, ''); fill(called(MOOD_TAGS[m])) }, first = Object.hasOwn(MOOD_TAGS, mood || '') ? mood : 'Calm'
    chips.replaceWith(pickOne(Object.keys(MOOD_TAGS).map(m => [m, m]), first, m => pick(m || first), 'Mood')); pick(first)
  },
})
views.add = views.search
