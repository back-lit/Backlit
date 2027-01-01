// The web app must take two titles for the same game exactly when the app does. The app's tests hold Twins.kt to titles.json, and this holds script.js to it.
const fs = require('fs'), vm = require('vm'), script = fs.readFileSync(__dirname + '/page/script.js', 'utf8'), file = __dirname + '/titles.json'
const part = script.slice(script.indexOf("const W = '"), script.indexOf('const markOf')), core = vm.runInNewContext(part + ';core')
const all = JSON.parse(fs.readFileSync(file)), wrong = Object.keys(all).filter(t => core(t) !== all[t])
if (process.argv[2] === 'write') fs.writeFileSync(file, JSON.stringify(Object.fromEntries(Object.keys(all).map(t => [t, core(t)])), null, 1) + '\n')
else { wrong.forEach(t => console.log(`${JSON.stringify(t)}: ${core(t)}, not ${all[t]}`)); console.log(wrong.length ? `${wrong.length} wrong` : `${Object.keys(all).length} titles agree`) }
// And it must read a spreadsheet as the app does. rows.json holds files with what comes out of them.
const sheets = __dirname + '/rows.json', csv = vm.runInNewContext(fs.readFileSync(__dirname + '/page/csv.js', 'utf8') + ';({ rowsIn, freshRows })'), files = JSON.parse(fs.readFileSync(sheets))
const read = text => { const rows = csv.rowsIn(text); return rows && { rows: rows.map(({ game, ...r }) => ({ ...Object.fromEntries(Object.entries(game).filter(([, v]) => v !== null && v !== '')), ...r })), added: csv.freshRows(rows, []).length } }
const off = files.filter(f => JSON.stringify(read(f.text)) !== JSON.stringify(f.says))
if (process.argv[2] === 'write') fs.writeFileSync(sheets, JSON.stringify(files.map(f => ({ text: f.text, says: read(f.text) })), null, 1) + '\n')
else { off.forEach(f => console.log('Read otherwise:', JSON.stringify(f.text.slice(0, 80)))); console.log(off.length ? `${off.length} wrong` : `${files.length} spreadsheets agree`); process.exit(wrong.length + off.length ? 1 : 0) }
