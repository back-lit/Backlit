// A library from a spreadsheet. The same rules as Csv.kt: site/rows.json holds both to the same answers.

/** Rows of cells. Quoted cells may hold separators, quotes and line breaks. */
const cellsOf = text => {
  const body = text.replace(/^\uFEFF/, ''), first = body.split(/\r\n|\n|\r/)[0], split = [',', ';', '\t'].map(c => [c, first.split(c).length]).reduce((a, b) => b[1] > a[1] ? b : a)[0], rows = []
  let row = [], cell = '', quoted = false
  const endCell = () => { row.push(cell.trim()); cell = '' }, endRow = () => { endCell(); if (row.some(Boolean)) rows.push(row); row = [] }
  for (let i = 0; i < body.length; i++) {
    const c = body[i]
    if (quoted) { if (c !== '"') cell += c; else if (body[i + 1] === '"') { cell += '"'; i++ } else quoted = false }
    else if (c === '"' && !cell.trim()) { cell = ''; quoted = true } else if (c === split) endCell(); else if (c === '\n') endRow(); else if (c === '\r') { if (body[i + 1] !== '\n') endRow() } else cell += c
  }
  endRow(); return rows
}
const COLUMNS = {
  title: 'title|name|game|game title|game name', shelf: 'shelf|shelves|status|list|state|play status|category|completion status', score: 'score|rating|my rating|your rating|user rating|stars',
  hours: 'hours|hours played|playtime|play time|time played|playtime (hours)|main story|time', platform: 'platform|platforms|system|console|played on', started: 'started|date started|start date|started on',
  finished: 'finished|date finished|finish date|completed|completion date|date completed|finished on|end date|beaten', year: 'year|release year|release date|released|first release date', genres: 'genres|genre', lists: 'lists|tags',
  review: 'review|notes|comment|comments|note', paid: 'paid|price|price paid|cost|purchase price', copy: 'copy|ownership|ownership type|format', story: 'story', gameplay: 'gameplay', art: 'art', sound: 'sound', moods: 'moods|mood', pace: 'pace',
  mode: 'status', progress: 'progress', edition: 'edition', condition: 'condition', lent: 'lent to', barcode: 'barcode|upc|ean', reason: 'dropped because',
}
const MODES = { REPLAYING: 'Replaying', ENDLESS: 'Endless', PAUSED: 'Paused' }, CONDITIONS = { SEALED: 'Sealed', LIKE_NEW: 'Like new', GOOD: 'Good', WORN: 'Worn', LOOSE: 'No case' }, PACES = { SLOW: 'Slow', STEADY: 'Steady', FAST: 'Fast' }
const OWNED = { DIGITAL: 'Digital', DISC: 'Disc or cartridge', SUBSCRIPTION: 'Subscription', BORROWED: 'Borrowed' }, REASONS = { BORING: 'Got boring', HARD: 'Too hard', LONG: 'Too long', STORY: 'The story', CONTROLS: 'The controls', BUGS: 'Bugs', SPENDING: 'Pushes spending', TIME: 'No time for it' }
const MOODS = ['Calm', 'Cozy', 'Funny', 'Hopeful', 'Sad', 'Dark', 'Tense', 'Scary', 'Epic', 'Thoughtful', 'Challenging', 'Social'], MONTHS = ['january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september', 'october', 'november', 'december']
/** The words trackers use for a shelf, the most telling first: "unplayed" also holds "played". */
const shelfIn = text => { const w = text.toLowerCase(), has = r => r.test(w); return has(/wish|want/) ? 'WISHLIST' : has(/unplayed|not played|never played|backlog|to play|not started|owned|up next/) ? 'BACKLOG' : has(/drop|abandon|retired|shelved|gave up|quit|not finish|n't finish|dnf/) ? 'DROPPED' : has(/playing|in progress|started|paused|on hold|replaying|endless/) ? 'PLAYING' : has(/unfinish|incomplet|uncomplet|not complet|not beat|unbeat|never finish|never beat|never complet/) ? 'BACKLOG' : has(/finish|complet|beat|played|master|done|100%/) ? 'FINISHED' : null }
/** "8,5", "8.5/10" and "$19.99" all hold one number. */
const numberIn = text => { const m = /\d+(?:[.,]\d+)?/.exec(text.replace(/(\d)[ ,.](?=\d{3}\b)/g, '$1')); return m ? +m[0].replace(',', '.') : null }
/** Hours as a number, or written out such as "12h 30m" or "12:30", in minutes. */
const minutesIn = text => {
  const w = text.toLowerCase(), clock = /^(\d+):(\d{2})(?::\d{2})?$/.exec(w); if (clock) return +clock[1] * 60 + +clock[2]
  const h = /(\d+(?:[.,]\d+)?)\s*h/.exec(w), m = /(\d+)\s*m/.exec(w); if (h || m) return Math.round((h ? +h[1].replace(',', '.') : 0) * 60) + (m ? +m[1] : 0)
  return Math.round((/^\d+\.\d+$/.test(w) ? +w : numberIn(w) || 0) * 60)
}
/** Whether 03/04 is the third of April. One date in the file that can only be read one way settles it for all. */
const daysFirst = dates => { const pairs = dates.map(d => /^(\d{1,2})[/.-](\d{1,2})[/.-]\d{4}/.exec(d)).filter(Boolean); return pairs.some(p => +p[1] > 12) ? true : pairs.some(p => +p[2] > 12) ? false : !/-(US|PH)\b/i.test(globalThis.navigator && navigator.language || '') }
const dateIn = (text, dayFirst) => {
  // The time of day, if there is one, comes last.
  const w = text.trim().replace(/[T ]+\d{1,2}:\d{2}.*$/, '').replace(/\s+/g, ' ').trim(), month = t => MONTHS.findIndex(m => m === t.toLowerCase() || m.slice(0, 3) === t.toLowerCase()) + 1; let m, y, mo, d
  if (m = /^(\d{4})([-/])(\d{1,2})\2(\d{1,2})$/.exec(w)) [y, mo, d] = [m[1], m[3], m[4]]; else if (m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/.exec(w)) [y, mo, d] = dayFirst ? [m[3], m[2], m[1]] : [m[3], m[1], m[2]]
  else if (m = /^([a-z]+) (\d{1,2}), (\d{4})$/i.exec(w)) [y, mo, d] = [m[3], month(m[1]), m[2]]; else if (m = /^(\d{1,2}) ([a-z]+) (\d{4})$/i.exec(w)) [y, mo, d] = [m[3], month(m[2]), m[1]]; else return null
  return +mo < 1 || +mo > 12 || +d < 1 || +d > 31 ? null : Date.UTC(+y, +mo - 1, Math.min(+d, new Date(Date.UTC(+y, +mo, 0)).getUTCDate())) / 864e5
}
/** "2019", "March 2019", "2019-03" or "3/2019": the first day of it, and how much of it is known. */
const roughIn = text => {
  const w = text.trim().replace(/\s+/g, ' '), first = (y, mo, rough) => +y >= 1951 && +y <= new Date().getFullYear() && +mo >= 1 && +mo <= 12 ? { on: Date.UTC(+y, +mo - 1, 1) / 864e5, rough } : null; let m
  if (/^\d{4}$/.test(w)) return first(w, 1, 'YEAR')
  if (m = /^(\d{4})[-/.](\d{1,2})$/.exec(w)) return first(m[1], m[2], 'MONTH')
  if (m = /^(\d{1,2})[-/.](\d{4})$/.exec(w)) return first(m[2], m[1], 'MONTH')
  if (!(m = /^(\p{L}{3,9})\.?,? (\d{4})$/u.exec(w))) return null
  const t = m[1].toLowerCase(), n = MONTHS.findIndex(o => o === t || o.slice(0, 3) === t); return n < 0 ? null : first(m[2], n + 1, 'MONTH')
}
/** Null when no column holds titles. Columns are found by name, so their order and any others do not matter. */
const rowsIn = text => {
  const cells = cellsOf(text), head = (cells[0] || []).map(t => t.toLowerCase().replace(/_/g, ' ').trim()), at = {}
  for (const [name, known] of Object.entries(COLUMNS)) { const n = known.split('|').find(k => head.includes(k)); at[name] = n ? head.indexOf(n) : -1 }
  if (at.title < 0) return null
  const of = (row, name) => (row[at[name]] || '').trim(), rows = cells.slice(1).filter(r => of(r, 'title')), within = (n, low, high) => Math.min(high, Math.max(low, Math.round(n)))
  // Every site has its own scale. The highest score in the file tells which.
  const top = Math.max(0, ...rows.slice(0, 50000).map(r => numberIn(of(r, 'score')) || 0)), scale = top > 10 ? 1 : top > 5 || head.includes('shelf') && head.includes('status') ? 10 : 20, dayFirst = daysFirst(rows.flatMap(r => [of(r, 'started'), of(r, 'finished')]))
  return rows.map(r => {
    const day_ = dateIn(of(r, 'finished'), dayFirst), about = day_ === null ? roughIn(of(r, 'finished')) : null, ended = day_ ?? (about && about.on), shelf = shelfIn(of(r, 'shelf')) || (ended !== null ? 'FINISHED' : 'BACKLOG'), part = name => { const n = numberIn(of(r, name)); return n === null ? null : within(n * 10, 1, 100) }, several = name => of(r, name).split(/[|,;]/).map(t => t.trim()).filter(Boolean)
    const named = (name, words) => (Object.entries(words).find(([, t]) => t.toLowerCase() === of(r, name).toLowerCase()) || [null])[0], score = numberIn(of(r, 'score')), paid = numberIn(of(r, 'paid')), far = numberIn(of(r, 'progress')), year = /(19|20)\d{2}/.exec(of(r, 'year')), low = t => t.toLowerCase(), lists = several('lists'), moods = several('moods').map(low)
    return { minutes: minutesIn(of(r, 'hours')), started: dateIn(of(r, 'started'), dayFirst), ended, ...(about ? { rough: about.rough } : {}), game: {
      title: of(r, 'title'), shelf, year: year ? +year[0] : null, genres: several('genres').join(', '), tenths: score ? within(score * scale, 1, 100) : null, review: of(r, 'review'),
      lists: lists.filter((t, i) => lists.findIndex(o => low(o) === low(t)) === i).sort((a, b) => low(a) < low(b) ? -1 : low(a) > low(b) ? 1 : 0).join('|'), ownedOn: of(r, 'platform').split(/[,;]|\|(?!S\b)/).map(t => t.trim()).find(Boolean) || '', ownership: named('copy', OWNED), mode: shelf === 'PLAYING' ? named('mode', MODES) : null,
      paid: paid === null ? null : Math.round(paid * 100), storyTenths: part('story'), playTenths: part('gameplay'), artTenths: part('art'), soundTenths: part('sound'), moods: MOODS.filter(m => moods.includes(low(m))).join('|'), pace: named('pace', PACES),
      progress: far !== null ? within(far, 0, 100) : shelf === 'FINISHED' ? 100 : null, edition: of(r, 'edition'), condition: named('condition', CONDITIONS), lentTo: of(r, 'lent'), barcode: of(r, 'barcode'), dropReason: named('reason', REASONS),
    } }
  })
}
/** The same words for a title, whatever stands between them, as the app compares an import with the library. */
const plain = title => title.toLowerCase().replace(/[^\p{L}\p{N}]/gu, '')
const ORDER = ['PLAYING', 'FINISHED', 'DROPPED', 'BACKLOG', 'WISHLIST']
/** Two rows about one game as one, as in Twins.kt. */
const oneOf = (a, b) => {
  const names = (x, y, by, with_) => [...new Map([...(x || '').split(by), ...(y || '').split(by)].map(t => t.trim()).filter(Boolean).reverse().map(t => [t.toLowerCase(), t])).values()].reverse().join(with_), shelf = ORDER.find(s => s === a.shelf || s === b.shelf), out = { ...a }
  for (const k of Object.keys(b)) if (out[k] === null || out[k] === undefined || out[k] === '') out[k] = b[k]
  const copies = []; for (const c of [a, b].flatMap(g => [{ on: g.ownedOn || '', as: g.ownership || '' }, ...(g.moreCopies || '').split('\n').filter(Boolean).map(l => ({ on: l.slice(0, l.lastIndexOf('|')), as: l.slice(l.lastIndexOf('|') + 1) }))])) { if (!c.on && !c.as) continue; const same = copies.find(o => o.on.toLowerCase() === c.on.toLowerCase() && (o.as === c.as || !o.as || !c.as)); if (same) same.as ||= c.as; else copies.push({ ...c }) }
  return { ...out, shelf, review: [...new Set([a.review, b.review].filter(t => t && t.trim()))].join('\n\n'), lists: names(a.lists, b.lists, '|', '|'), moods: names(a.moods, b.moods, '|', '|'), progress: shelf === 'FINISHED' ? 100 : Math.max(a.progress ?? -1, b.progress ?? -1) < 0 ? null : Math.max(a.progress ?? 0, b.progress ?? 0), paid: a.paid === null && b.paid === null ? null : (a.paid || 0) + (b.paid || 0),
    mode: shelf !== 'PLAYING' ? null : a.shelf === 'PLAYING' ? a.mode : b.mode, dropReason: shelf === 'DROPPED' ? a.dropReason || b.dropReason : null, ownedOn: (copies[0] || {}).on || '', ownership: (copies[0] || {}).as || null, moreCopies: copies.slice(1).map(c => c.on + '|' + c.as).join('\n') }
}
const same = (a, b) => !a || !b || Math.abs(a - b) <= 1
const hadAmong = have => { const known = new Map(); for (const [title, year] of have) known.set(plain(title), [...(known.get(plain(title)) || []), year]); return r => (known.get(plain(r.game.title)) || []).some(o => same(o, r.game.year)) }
/** The games that are not in the library yet, each with its times through. Two games can share a title, years apart. Trackers do not always agree on the year, so one year off is the same game, and they give a game that was played twice a row for each. */
const freshRows = (rows, have) => {
  const had = hadAmong(have), said = new Set(), here = new Map(), out = []
  for (const r of rows) {
    const text = JSON.stringify(r), k = plain(r.game.title), y = r.game.year; if (said.has(text)) continue; said.add(text)
    if (had(r)) continue
    const all_ = here.get(k) || [], with_ = all_.find(some => some.every(o => same(o.game.year, y))); if (with_) with_.push(r); else { const some = [r]; here.set(k, [...all_, some]); out.push(some) }
  }
  return out.map(some => ({ game: some.map(r => r.game).reduce(oneOf), plays: some.map(({ game, ...r }) => ({ ...r, platform: game.ownedOn, shelf: game.shelf })) }))
}

/** The library as a spreadsheet: the columns of Csv.kt, so the app reads it as its own. */
const csvOf = games => {
  const tenth = n => n || n === 0 ? Math.trunc(n / 10) + '.' + n % 10 : '', cell = v => { const t = v === null || v === undefined ? '' : String(v); return /[,"\n\r]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t }, iso = n => new Date(n * 864e5).toISOString().slice(0, 10), split = t => (t || '').split('|').filter(Boolean).join(', ')
  const lines = { Title: x => x.title, Shelf: x => SHELF[x.shelf], Status: x => x.shelf === 'PLAYING' ? MODES[x.g.mode] : '', Score: x => tenth(x.score), Hours: x => x.minutes ? tenth(Math.round(x.minutes / 6)) : '', Platform: x => x.platform, Copy: x => OWNED[x.g.ownership], Started: x => { const d = x.plays.map(p => p.started).filter(n => n !== null); return d.length ? iso(Math.min(...d)) : '' },
    Finished: x => { const p = x.plays.filter(p => p.state !== 'IN_PROGRESS' && p.ended !== null).sort((a, b) => b.ended - a.ended)[0]; return p ? iso(p.ended).slice(0, p.rough === 'YEAR' ? 4 : p.rough === 'MONTH' ? 7 : 10) : '' }, Playthroughs: x => x.plays.length || '', Progress: x => x.g.progress, Year: x => x.g.year, Genres: x => x.g.genres, Lists: x => x.lists.join(', '),
    Story: x => tenth(x.g.storyTenths), Gameplay: x => tenth(x.g.playTenths), Art: x => tenth(x.g.artTenths), Sound: x => tenth(x.g.soundTenths), Moods: x => split(x.g.moods), Pace: x => PACES[x.g.pace], Paid: x => Number.isInteger(x.g.paid) ? (x.g.paid / 100).toFixed(2) : '', Edition: x => x.g.edition, Condition: x => CONDITIONS[x.g.condition], 'Lent to': x => x.g.lentTo, Barcode: x => x.g.barcode, 'Dropped because': x => REASONS[x.g.dropReason], Review: x => x.g.review }
  // Excel takes the file for another alphabet without this mark.
  return '\uFEFF' + [Object.keys(lines).join(','), ...[...games].sort((a, b) => a.title.toLowerCase() < b.title.toLowerCase() ? -1 : 1).map(x => Object.values(lines).map(f => cell(f(x))).join(','))].join('\r\n') + '\r\n'
}
