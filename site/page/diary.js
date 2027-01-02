// What else there is to do with a library: the diary by month, lists, covers, playing along, a year to share, and the file to keep.

const photosOf = (x, s, as) => { const e = el('span', as); for (const name of s.photos.slice(0, 12)) Promise.resolve(ownPicture(x, name)).then(src => { if (src) e.append(as === 'little' ? el('img', { alt: '', src }) : el('button', { type: 'button', class: 'taken', 'aria-label': 'Enlarge the picture', onclick: () => large(src, 'Picture from ' + dayText(s.on)) }, el('img', { alt: '', src }))) }); return e }
const large = (src, alt) => { const d = el('dialog', { class: 'large-shot', 'aria-label': alt, onclose: () => d.remove(), onclick: () => d.close() }, el('img', { alt, src }), round('Close', 'Close', () => d.close())); document.body.append(d); d.showModal() }
const endIn = (x, year) => x.plays.some(p => p.state === 'FINISHED' && p.ended !== null && yearOf(p.ended) === year)
/** What the article about a game says it is, for one the app has not looked up yet. It is only shown, as the app finds more. */
const whatItIs = x => { if (L.off || num(x.g.aboutAskedAt, 1, 1e15)) return ''; const e = el('details', { class: 'pane', hidden: true }); articleOf([x.title, x.title + ' (video game)']).then(a => { if (a) { e.hidden = false; e.append(el('summary', 'item', 'About'), el('p', '', a.about), el('p', '', el('a', { href: a.aboutLink, target: '_blank', rel: 'noreferrer' }, 'From Wikipedia'))) } }, none); return e }

const PLACED = (name, type) => { const a = el('a', { href: URL.createObjectURL(new Blob([type], { type: 'text/csv;charset=utf-8' })), download: name }); document.body.append(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(a.href), 6e4) }
const libraryMenu = () => {
  const bare = [...L.games.values()].filter(x => !x.g.coverFile && !web(x.g.coverUrl) && !steamIn(x.g)), file = importButton()
  document.body.append(file[0]); setTimeout(() => file[0].remove(), 6e5)
  return choose('Library', [['Statistics', () => go('?show=statistics')], ['Diary', () => go('?show=diary')], ['Lists', () => go('?show=lists')], ...(L.off ? [] : [['Import a spreadsheet', () => file[0].click()]]), ...(L.games.size ? [['Download as a spreadsheet', () => PLACED('backlit-' + isoDay(today()) + '.csv', csvOf([...L.games.values()]))]] : []), ...(bare.length && !L.off ? [['Look up ' + many(bare.length, 'missing cover', 'missing covers'), () => findArt(bare)]] : [])])
}
/** Asks once more for games that stand there without a picture. What they have already stays. */
const findArt = async some => {
  const said = t => { toast(t); clearTimeout(toast.end) }; said('Looking up ' + many(some.length, 'game', 'games'))
  const rows = some.map(x => ({ key: x.key, game: { title: x.title, year: x.g.year || null, genres: cut(x.g.genres, 300), developer: x.g.developer, publisher: x.g.publisher, priceId: x.g.priceId } })); await learnRows(rows).catch(none)
  const found = new Map(rows.filter(r => r.game.coverUrl).map(r => [r.key, r.game])); if (!found.size) return toast('None of them were found')
  const r = await doing(() => changeMany([...found.keys()], (v, g, x) => { const f = found.get(x.key); if (g.coverUrl || g.coverFile) return false; for (const k of ['coverUrl', 'priceId', 'year', 'genres', 'developer', 'publisher']) if (!g[k] && f[k]) g[k] = f[k] })); if (r) { toast(many(r.n, 'cover', 'covers') + ' found'); render() }
}

/** A picture of the user's own, or one of those the searches know. */
const chooseCover = async x => {
  const file = el('input', { type: 'file', accept: 'image/*', hidden: true }), into = el('div', { class: 'many small-tiles covers', role: 'group', 'aria-label': 'Covers' }), says = el('p', { class: 'muted', role: 'status' }, 'Looking for covers'); let shut_ = null
  const set = (edit, said) => doing(() => change(x.key, (v, g) => { const old = g.coverFile; edit(v, g); g.coverSettled = true; if (old && old !== g.coverFile && v.art && !v.playthroughs.some(p => all(p.sessions).some(s => String(s.photos || '').split('\n').includes(old)))) { delete v.art[old]; if (!Object.keys(v.art).length) delete v.art } }), said).then(ok => ok && render())
  file.onchange = async () => {
    const f = file.files[0]; file.value = ''; if (!f) return; let small; try { small = await smaller(f) } catch (e) { return toast('This picture cannot be opened') }
    shut_(''); toast('Saving the cover'); const name = 'web' + freshKey() + '.jpg'
    await doing(async () => { const blob = await upload(small.file); await set((v, g) => { v.art = { ...v.art, [name]: blob }; g.coverFile = name; g.coverUrl = null }, 'Cover changed'); return true })
  }
  const offer = all_ => { const had = new Set(), some = all_.filter(u => u && !had.has(u) && had.add(u)); into.replaceChildren(...some.map(u => { const b = el('button', { type: 'button', hidden: true, 'aria-label': 'Use this cover', onclick: () => { shut_(''); set((v, g) => { g.coverUrl = u; g.coverFile = null }, 'Cover changed') } }, el('img', { alt: '', src: u, onload: () => { b.hidden = false; says.textContent = '' }, onerror: () => b.remove() })); return b })) }
  const first = [steamArt(steamIn(x.g), 'library_600x900'), web(x.g.coverUrl)]; offer(first)
  Promise.all([wiki(x.title).catch(none), phones(x.title).catch(none)]).then(([a, b]) => { offer([...first, ...(a || []).flatMap(g => [g.cover]), ...(b || []).map(g => g.icon && g.icon.replace(/\/100x100bb\.(jpg|png)$/, '/512x512bb.$1'))]); if (!into.firstChild) says.textContent = 'No covers found' })
  await sheet('Cover of ' + x.title, shut => { shut_ = shut; return el('div', '', el('button', { class: 'button quiet wide', onclick: () => file.click() }, 'Choose a picture'), file, says, into) })
}

// Playing along

/** Whoever said they play along has that say how far they are now. */
const tellAlong = title => { for (const p of S.posts.values()) if (p.kind === 'along' && S.choices.has(p.uri) && p.by !== S.me && core(p.title) === core(title)) join(p, true) }
const playAlong = async x => {
  const on = el('input', { type: 'date', value: isoDay(today()), required: true })
  if (await asking('Play ' + x.title + ' along with others', [el('p', 'muted', 'Everyone on Backlit sees it and can join. Each of them shows how far they are.'), labelled('Starts', on)], () => dayIn(on.value) !== null, 'Share') !== true) return
  toast('Sharing'); const g = x.g, id = n => num(g[n], 1, 1e12), p = await doing(async () => { const cover = await smallCover(x), r = await create('share', slim({ app: MARK, about: await markOf(x.title), kind: 'along', game: slim({ title: x.title, year: num(g.year, 1950, 2100), steam: steamIn(g), igdb: id('igdbId'), rawg: id('rawgId'), studio: cut(g.developer || g.publisher, 80).split('|')[0] }), starts: on.value, cover, createdAt: now() })); delete S.theirs[S.me]; S.wall = null; following = null; return fetchPost(S.me, r.uri.split('/').pop()) }, 'Shared'); if (p && p.key) go(toPost(p))
}

// A year and a list to share

const coversFor = (some, most) => Promise.all(some.map((x, i) => i < most ? turn(() => smallCover(x, 240, 360)) : null)), listedAs = (some, covers) => some.map((x, i) => slim({ title: x.title, year: num(x.g.year, 1950, 2100), score: x.score, cover: covers[i] }))
const shareYear = async (year, games) => {
  const mine = games.filter(x => !x.g.secret), ends = mine.filter(x => endIn(x, year)), spent = new Map(mine.map(x => [x, x.sessions.filter(s => yearOf(s.on) === year).reduce((n, s) => n + s.minutes, 0)])), minutes = [...spent.values()].reduce((a, b) => a + b, 0), best = [...new Set([...ends.filter(x => x.score).sort((a, b) => b.score - a.score), ...[...mine].filter(x => spent.get(x)).sort((a, b) => spent.get(b) - spent.get(a)), ...ends])].slice(0, 4)
  if (!await sure('Share your ' + year + ' in games?', 'Everyone on Backlit sees ' + yearFacts({ size: ends.length, minutes }) + ', with ' + best.map(x => x.title).join(', ') + '.', 'Share')) return
  toast('Sharing'); const p = await doing(async () => { const r = await create('share', { app: MARK, kind: 'year', lookback: { year, finished: ends.length, games: listedAs(best, await coversFor(best, 4)) }, ...(minutes ? { minutes } : {}), createdAt: now() }); delete S.theirs[S.me]; S.wall = null; following = null; return fetchPost(S.me, r.uri.split('/').pop()) }, 'Shared'); if (p && p.key) go(toPost(p))
}
const shareList = async (l, games) => {
  const some = games.filter(x => !x.g.secret).sort(ORDERS.score[1]); if (!some.length) return toast('There is nothing on it to share')
  if (!await sure('Share ' + l.name + '?', 'Everyone on Backlit sees its name and ' + many(some.length, 'game', 'games') + '.', 'Share')) return
  toast('Sharing'); const p = await doing(async () => { const first = some.slice(0, 100), r = await create('share', { app: MARK, kind: 'list', list: { name: l.name, size: some.length, games: listedAs(first, await coversFor(first, 12)) }, createdAt: now() }); delete S.theirs[S.me]; S.wall = null; following = null; return fetchPost(S.me, r.uri.split('/').pop()) }, 'Shared'); if (p && p.key) go(toPost(p))
}

const NAMED = { PC: 'PC', DECK: 'Steam Deck', PLAYSTATION: 'PlayStation', XBOX: 'Xbox', SWITCH: 'Switch', PHONE: 'Phone' }
/** A list that fills itself: what fits the rules is on it, here and in the app. */
const ruleList = async had => {
  const name = field(had ? had.name : '', { required: true, maxlength: 60 }), on = k => new Set(words((had || {})[k], '|')), shelves_ = on('shelves'), systems = on('platforms'), tags = on('tags'), number = (k, by) => el('input', { type: 'number', min: 1, max: 9999, inputmode: 'numeric', value: had && had[k] ? had[k] / (by || 1) : '', ...(by ? { max: 10, step: .1, inputmode: 'decimal' } : {}) }), most = number('longest'), least = number('shortest'), score = number('lowest', 10), bad = el('p', { class: 'problem', role: 'alert' }), unplayed = el('input', { type: 'checkbox', checked: !!(had && had.unplayed) })
  const often = new Map(); for (const x of L.games.values()) for (const t of [...x.genres, ...words(x.g.traits, '|'), ...words(x.g.moods, '|')]) often.set(t, (often.get(t) || 0) + 1); const known = [...new Set([...tags, ...[...often].sort((a, b) => b[1] - a[1]).slice(0, 30).map(t => t[0])])]
  const whole = (f, by = 1) => f.value === '' ? null : Math.round(+f.value * by), next = () => slim({ ...had, name: name.value.trim(), shelves: Object.keys(SHELF).filter(s => shelves_.has(s)).join('|'), platforms: Object.keys(NAMED).filter(s => systems.has(s)).join('|'), tags: [...tags].join('|'), longest: whole(most), shortest: whole(least), lowest: whole(score, 10), unplayed: unplayed.checked || null })
  const r = await asking(had ? 'Edit list' : 'New list by rules', [labelled('Name', name), labelledGroup('Shelves', pickMany(Object.entries(SHELF), shelves_, 'Shelves')), labelledGroup('Platforms', pickMany(Object.entries(NAMED), systems, 'Platforms')), known.length ? labelledGroup('Genres, kinds and moods', pickMany(known.map(t => [t, t]), tags, 'Genres, kinds and moods')) : '', el('div', 'side-by-side', labelled('At least, hours', least), labelled('At most, hours', most), labelled('Your score from', score)), el('label', 'tick', unplayed, 'Only games not played yet'), bad], () => { const n = next(); bad.textContent = !n.name ? 'Give it a name' : ['shelves', 'platforms', 'tags', 'longest', 'shortest', 'lowest', 'unplayed', 'service'].every(k => !n[k]) ? 'Choose at least one rule' : ''; return !bad.textContent }, 'Save', had ? shut => el('button', { class: 'button quiet', type: 'button', onclick: () => shut('delete') }, 'Delete') : null); if (!r) return
  const made = next(); if (!await doing(() => changeExtras(v => swap(v, 'smartLists', had, r === 'delete' ? null : made)))) return
  toast(r === 'delete' ? 'Deleted' : 'Saved', r === 'delete' ? async () => { if (await doing(() => changeExtras(v => swap(v, 'smartLists', null, had)), 'It is back')) render() } : null); render()
}
/** Which games stand on a list by hand. */
const handList = async had => {
  const name = field(had || '', { required: true, maxlength: 60 }), games = [...L.games.values()].sort((a, b) => a.title.localeCompare(b.title)), low = t => t.toLowerCase(), on = new Set(games.filter(x => had && x.lists.some(n => low(n) === low(had))).map(x => x.key)), was = new Set(on), find = field('', { type: 'search', placeholder: 'Find a game', 'aria-label': 'Find a game' }), into = el('div', 'many small-tiles')
  const paint = () => into.replaceChildren(...games.filter(x => low(x.title).includes(low(find.value.trim()))).sort((a, b) => was.has(b.key) - was.has(a.key)).slice(0, 120).map(x => { const b = el('button', { type: 'button', 'aria-pressed': String(on.has(x.key)), 'aria-label': x.title, onclick: () => { if (on.has(x.key)) on.delete(x.key); else on.add(x.key); b.setAttribute('aria-pressed', String(on.has(x.key))) } }, tile(x)); return b })); find.oninput = paint; paint()
  const bad = el('p', { class: 'problem', role: 'alert' }); if (await asking(had ? 'Edit list' : 'New list', [labelled('Name', name), find, into, bad], () => { bad.textContent = !setLists(name.value) ? 'Give it a name' : !on.size && !had ? 'Choose at least one game' : ''; return !bad.textContent }) !== true) return
  const now_ = setLists(name.value.replace(/,/g, ' ')), moved = had && now_ !== had
  if (await doing(() => changeMany(games.filter(x => on.has(x.key) !== was.has(x.key) || moved && on.has(x.key)).map(x => x.key), (v, g, x) => { const rest = x.lists.filter(n => low(n) !== low(had || now_) && low(n) !== low(now_)); g.lists = setLists([...rest, ...(on.has(x.key) ? [now_] : [])].join(',')) }), 'Saved')) render()
}

Object.assign(views, {
  async lists(q, live) {
    if (needs()) return
    document.title = 'Your lists on Backlit'
    return opened(live, () => {
      const games = [...L.games.values()], lists = listsOf(games)
      main.replaceChildren(el('div', 'column', el('h1', '', 'Lists'), L.off ? offline() : '', lists.length ? el('div', 'rows', lists.map(l => {
        const some = games.filter(x => onList(l, x)).sort(ORDERS.score[1]), rule = l.rules[0]
        return el('div', 'turn', el('a', { class: 'result', href: '?show=library&list=' + E(l.name) }, some[0] ? tile(some[0]) : boxed(l.name, []), el('span', '', el('span', 'item', l.name), el('span', 'muted small', many(some.length, 'game', 'games') + (rule ? ', fills itself' : '')))), L.off ? '' : round('More', 'Options for ' + l.name, () => choose(l.name, [['Share', () => shareList(l, some)], rule ? ['Edit the rules', () => ruleList(rule)] : ['Edit', () => handList(l.name)]])))
      })) : el('p', 'muted', 'No lists yet.'), L.off ? '' : el('div', 'pair-of', el('button', { class: 'button quiet', onclick: () => handList() }, 'New list'), el('button', { class: 'button quiet', onclick: () => ruleList() }, 'New list by rules'))))
    }, () => main.replaceChildren(el('div', 'column', faint(2))))
  },

  async diary(q, live) {
    if (needs()) return
    document.title = 'Your diary on Backlit'
    return opened(live, () => {
      const games = [...L.games.values()], log = games.flatMap(x => x.sessions.map(s => ({ x, ...s }))), ends = games.flatMap(x => x.plays.filter(p => p.state === 'FINISHED' && p.ended !== null && p.rough !== 'YEAR').map(p => ({ x, on: p.ended, rough: p.rough, end: true }))), month = n => isoDay(n).slice(0, 7), first = [...log, ...ends].reduce((n, s) => Math.min(n, s.on), today()), last_ = month(today()), into = el('div', 'column')
      let at = (history.state || {}).month || (/^\d{4}-\d\d$/.test(q.get('month') || '') ? q.get('month') : month(log.reduce((n, s) => Math.max(n, Math.min(s.on, today())), first))), chosen = null
      const step = by => { const d = new Date(at + '-01T00:00:00Z'); d.setUTCMonth(d.getUTCMonth() + by); return d.toISOString().slice(0, 7) }
      const paint = hold => {
        history.replaceState({ ...history.state, month: at }, '')
        const start = dayIn(at + '-01'), size = dayIn(step(1) + '-01') - start, some = log.filter(s => month(s.on) === at), done_ = ends.filter(s => month(s.on) === at), by = new Map(), sums = new Map(); for (const s of some) { by.set(s.on, (by.get(s.on) || 0) + s.minutes); sums.set(s.x, (sums.get(s.x) || 0) + s.minutes) }
        const title = new Date(start * 864e5).toLocaleDateString(undefined, { timeZone: 'UTC', month: 'long', year: 'numeric' }), most = Math.max(1, ...by.values()), minutes = [...by.values()].reduce((a, b) => a + b, 0), weekday = n => (Math.floor(n) + 4) % 7, info = (() => { try { const l = new Intl.Locale(navigator.language); return (l.getWeekInfo ? l.getWeekInfo() : l.weekInfo || {}).firstDay || 1 } catch (e) { return 1 } })() % 7, lead = (weekday(start) - info + 7) % 7
        const days = Array.from({ length: size }, (_, i) => { const n = start + i, m = by.get(n) || 0, over = done_.filter(s => s.on === n && !s.rough), b = el('button', { type: 'button', class: 'day', disabled: !by.has(n) && !over.length, 'aria-pressed': String(chosen === n), 'aria-label': dayText(n) + (m ? ', ' + time(m) : '') + over.map(s => ', finished ' + s.x.title).join(''), onclick: () => { chosen = chosen === n ? null : n; paint(dayText(n)) } }, String(i + 1)); b.style.setProperty('--heat', by.has(n) ? Math.max(.14, m / most * .5).toFixed(2) : 0); if (over.length) b.classList.add('over-day'); return b })
        const top = [...sums].filter(p => p[1]).sort((a, b) => b[1] - a[1]).slice(0, 4), rows = [...some, ...done_].filter(s => chosen === null || s.on === chosen && !s.rough).sort((a, b) => b.on - a.on || !!b.end - !!a.end)
        const turn_ = (name, label, by_, off) => { const b = round(name, label, () => { at = step(by_); chosen = null; paint(label) }); b.disabled = off; return b }
        into.replaceChildren(el('h1', '', 'Diary'), el('div', 'line month', turn_('Back', 'The month before', -1, at <= month(first)), el('h2', '', title), turn_('Next', 'The month after', 1, at >= last_)),
          el('div', 'pane', el('div', 'numbers', [[Math.round(minutes / 6) / 10, 'hours'], [by.size, by.size === 1 ? 'day' : 'days'], [new Set(done_.map(s => s.x)).size, 'finished']].map(([n, l]) => el('p', '', el('b', '', n.toLocaleString()), el('span', 'muted small', l)))), top.length ? el('div', 'many four', top.map(([x, n]) => el('a', { href: toMine(x) }, tile(x, time(n))))) : ''),
          el('div', 'pane calendar', Array.from({ length: 7 }, (_, i) => el('span', { class: 'muted small', 'aria-hidden': 'true' }, new Date(Date.UTC(2026, 1, 1 + (info + i) % 7)).toLocaleDateString(undefined, { timeZone: 'UTC', weekday: 'narrow' }))), Array.from({ length: lead }, () => el('span', '')), days),
          rows.length ? el('div', 'pane entries', rows.map(s => el('a', { class: 'entry', href: toMine(s.x) }, el('span', '', el('span', 'item', s.x.title), el('span', 'muted small quote', [s.end ? 'Finished' + (s.rough ? '' : ', ' + dayText(s.on)) : dayText(s.on), s.note].filter(Boolean).join('. ')), !s.end && s.photos.length ? photosOf(s.x, s, 'little') : null), el('span', 'muted', s.end ? s.x.score ? points(s.x.score) : '' : s.minutes ? time(s.minutes) : '')))) : el('p', 'muted', 'Nothing logged.'))
        if (hold) { const b = [...into.querySelectorAll('button')].find(b => (b.getAttribute('aria-label') || '').startsWith(hold)); if (b && !b.disabled) b.focus() }
      }
      main.replaceChildren(into); paint()
    }, () => main.replaceChildren(el('div', 'column', faint(2))))
  },
})
