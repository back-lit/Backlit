// The web app must take two titles for the same game exactly when the app does. The app's tests hold Twins.kt to titles.json, and this holds script.js to it.
const fs = require('fs'), vm = require('vm'), script = fs.readFileSync(__dirname + '/page/script.js', 'utf8'), file = __dirname + '/titles.json'
const part = script.slice(script.indexOf("const W = '"), script.indexOf('const markOf')), core = vm.runInNewContext(part + ';core')
const all = JSON.parse(fs.readFileSync(file)), wrong = Object.keys(all).filter(t => core(t) !== all[t])
if (process.argv[2] === 'write') fs.writeFileSync(file, JSON.stringify(Object.fromEntries(Object.keys(all).map(t => [t, core(t)])), null, 1) + '\n')
else { wrong.forEach(t => console.log(`${JSON.stringify(t)}: ${core(t)}, not ${all[t]}`)); console.log(wrong.length ? `${wrong.length} wrong` : `${Object.keys(all).length} titles agree`); process.exit(wrong.length ? 1 : 0) }
