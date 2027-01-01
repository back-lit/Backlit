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
const shelfIn = text => { const w = text.toLowerCase(), has = r => r.test(w); return has(/wish|want/) ? 'WISHLIST' : has(/unplayed|not played|backlog|to play|not started|owned|up next/) ? 'BACKLOG' : has(/drop|abandon|retired|shelved|gave up|quit/) ? 'DROPPED' : has(/playing|in progress|started|paused|on hold|replaying|endless/) ? 'PLAYING' : has(/finish|complet|beat|played|master|done|100%/) ? 'FINISHED' : null }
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
/** Null when no column holds titles. Columns are found by name, so their order and any others do not matter. */
const rowsIn = text => {
  const cells = cellsOf(text), head = (cells[0] || []).map(t => t.toLowerCase().replace(/_/g, ' ').trim()), at = {}
  for (const [name, known] of Object.entries(COLUMNS)) { const n = known.split('|').find(k => head.includes(k)); at[name] = n ? head.indexOf(n) : -1 }
  if (at.title < 0) return null
  const of = (row, name) => (row[at[name]] || '').trim(), rows = cells.slice(1).filter(r => of(r, 'title')), within = (n, low, high) => Math.min(high, Math.max(low, Math.round(n)))
  // Every site has its own scale. The highest score in the file tells which.
  const top = Math.max(0, ...rows.slice(0, 50000).map(r => numberIn(of(r, 'score')) || 0)), scale = top > 10 ? 1 : top > 5 || head.includes('shelf') && head.includes('status') ? 10 : 20, dayFirst = daysFirst(rows.flatMap(r => [of(r, 'started'), of(r, 'finished')]))
  return rows.map(r => {
    const ended = dateIn(of(r, 'finished'), dayFirst), shelf = shelfIn(of(r, 'shelf')) || (ended !== null ? 'FINISHED' : 'BACKLOG'), part = name => { const n = numberIn(of(r, name)); return n === null ? null : within(n * 10, 1, 100) }, several = name => of(r, name).split(/[|,;]/).map(t => t.trim()).filter(Boolean)
    const named = (name, words) => (Object.entries(words).find(([, t]) => t.toLowerCase() === of(r, name).toLowerCase()) || [null])[0], score = numberIn(of(r, 'score')), paid = numberIn(of(r, 'paid')), far = numberIn(of(r, 'progress')), year = /(19|20)\d{2}/.exec(of(r, 'year')), low = t => t.toLowerCase(), lists = several('lists'), moods = several('moods').map(low)
    return { minutes: minutesIn(of(r, 'hours')), started: dateIn(of(r, 'started'), dayFirst), ended, game: {
      title: of(r, 'title'), shelf, year: year ? +year[0] : null, genres: several('genres').join(', '), tenths: score ? within(score * scale, 1, 100) : null, review: of(r, 'review'),
      lists: lists.filter((t, i) => lists.findIndex(o => low(o) === low(t)) === i).sort((a, b) => low(a) < low(b) ? -1 : low(a) > low(b) ? 1 : 0).join('|'), ownedOn: of(r, 'platform').split(/[,;]|\|(?!S\b)/).map(t => t.trim()).find(Boolean) || '', ownership: named('copy', OWNED), mode: shelf === 'PLAYING' ? named('mode', MODES) : null,
      paid: paid === null ? null : Math.round(paid * 100), storyTenths: part('story'), playTenths: part('gameplay'), artTenths: part('art'), soundTenths: part('sound'), moods: MOODS.filter(m => moods.includes(low(m))).join('|'), pace: named('pace', PACES),
      progress: far !== null ? within(far, 0, 100) : shelf === 'FINISHED' ? 100 : null, edition: of(r, 'edition'), condition: named('condition', CONDITIONS), lentTo: of(r, 'lent'), barcode: of(r, 'barcode'), dropReason: named('reason', REASONS),
    } }
  })
}
/** The same words for a title, whatever stands between them, as the app compares an import with the library. */
const plain = title => title.toLowerCase().replace(/[^\p{L}\p{N}]/gu, '')
/** The rows that are not in the library yet. Two games can share a title, years apart. Trackers do not always agree on the year, so one year off is the same game. */
const freshRows = (rows, have) => {
  const known = new Map(); for (const [title, year] of have) known.set(plain(title), [...(known.get(plain(title)) || []), year])
  return rows.filter(({ game: g }) => { const k = plain(g.title), years = known.get(k) || [], yes = !years.length || g.year !== null && years.every(y => y && Math.abs(y - g.year) > 1); if (yes) known.set(k, [...years, g.year]); return yes })
}
