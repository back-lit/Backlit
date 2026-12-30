"""Writes the app's page on the web: what tells Bluesky about Backlit, and what shows a shared post to people without the app. Run it with the address it will be on."""
import base64, hashlib, json, pathlib, re, sys

if len(sys.argv) != 2 or not re.fullmatch(r"https://[a-z0-9-]+(\.[a-z0-9-]+)+(/[A-Za-z0-9_-][A-Za-z0-9._-]*)*/?", sys.argv[1]):
    sys.exit("Usage: python3 site/make.py https://yourname.github.io/backlit")
home = sys.argv[1].rstrip("/")
page = home + "/oauth-client-metadata.json"
owner = ".".join(reversed(home.removeprefix("https://").split("/")[0].split(".")))
root = owner + ".backlit"

# The same words as Client.scope in SignIn.kt. A test compares them.
scope = ("atproto " + " ".join(f"repo:{root}.{kind}" for kind in ("profile", "share", "follow", "like", "reply"))
         + " repo:app.bsky.feed.post?action=create&action=delete blob:image/* rpc:com.atproto.moderation.createReport?aud=*"
         + f" space:{root}.friends?authority=*&collection={root}.share&collection={root}.like&collection={root}.reply&manage=create&manage=update&manage=delete")

# The fingerprint of the key that signs the app. Not a secret: it is in every copy of the app.
SIGNED = "BF:5B:04:AE:B8:65:0D:4A:7B:07:03:BA:E6:1E:85:12:29:18:A6:E2:7A:6C:70:CB:16:0C:14:EB:A4:99:04:C2"

# The folder "upload" is the whole address, from its very top. The page sits in it where the address says.
top = pathlib.Path(__file__).parent / "upload"
out = top.joinpath(*home.removeprefix("https://").split("/")[1:])
out.mkdir(parents=True, exist_ok=True)
(out / "oauth-client-metadata.json").write_text(json.dumps({
    "client_id": page, "client_name": "Backlit", "client_uri": home + "/", "application_type": "native",
    "redirect_uris": [owner + ":/back"], "scope": scope, "grant_types": ["authorization_code", "refresh_token"],
    "response_types": ["code"], "token_endpoint_auth_method": "none", "dpop_bound_access_tokens": True,
}, indent=2) + "\n")
script = r"""
'use strict'
const ROOT = '%ROOT%', SCHEME = '%SCHEME%', DID = /^did:(plc:[a-z2-7]{24}|web:[a-z0-9-]+(\.[a-z0-9-]+)+)$/, KEY = /^[A-Za-z0-9._:~-]{1,512}$/
const DID_WORDS = { finished: 'finished', started: 'is playing', dropped: 'dropped', planned: 'wants to play', wished: 'wants to get', list: 'made a list', goal: 'reached a goal' }
const box = document.getElementById('shared'), about = document.getElementById('about')
// Everything that people wrote goes in as text, never as part of the page.
const add = (tag, text, name) => { const e = document.createElement(tag); e.textContent = text; if (name) e.className = name; box.append(e); return e }
const get = async url => { const r = await fetch(url, { credentials: 'omit', referrerPolicy: 'no-referrer' }); if (!r.ok) throw Error(r.status); return r.json() }
const cut = (x, n) => typeof x === 'string' ? x.slice(0, n) : ''
const show = async () => {
  const asked = new URLSearchParams(location.search)
  const [did, key] = asked.has('post') ? asked.get('post').split('/') : [asked.get('person')]
  if (!DID.test(did || '') || asked.has('post') && (!KEY.test(key || '') || key === '.' || key === '..')) return
  about.hidden = true; box.hidden = false
  const app = SCHEME + ':/open?' + (key ? 'post=' + did + '/' + key : 'person=' + did), way = performance.getEntriesByType('navigation')[0]
  // Whoever has the app goes straight there. Without it, nothing happens. Coming back or reloading means they want the page.
  if (/Android/.test(navigator.userAgent) && way && way.type === 'navigate') location.href = app
  const wait = add('p', 'One moment')
  const name = await get('https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=' + encodeURIComponent(did)).then(p => cut(p.displayName, 64) || cut(p.handle, 253)).catch(() => 'Someone')
  try {
    if (!key) { wait.remove(); add('h1', name); add('p', 'shares the games they play on Backlit.') }
    else {
      const doc = await get(did.startsWith('did:plc:') ? 'https://plc.directory/' + did : 'https://' + did.slice(8) + '/.well-known/did.json')
      const home = new URL(doc.service.find(s => s.id.endsWith('#atproto_pds')).serviceEndpoint)
      if (home.protocol !== 'https:') throw Error('Not safe')
      const ask = q => home.origin + '/xrpc/com.atproto.' + q
      const { value } = await get(ask('repo.getRecord?repo=' + encodeURIComponent(did) + '&collection=' + ROOT + '.share&rkey=' + encodeURIComponent(key)))
      const thing = value.game || value.list || value.goal || {}, score = Number.isInteger(value.score) && value.score >= 10 && value.score <= 100 ? (value.score / 10).toFixed(1) : ''
      const rated = score && 'rated it ' + score, did_ = DID_WORDS[value.kind] || 'shared'
      wait.remove()
      add('p', name + ' ' + (value.rating ? rated || 'reviewed' : rated && value.game ? did_ + ' and ' + rated : did_), 'who')
      const art = value.cover && value.cover.ref && value.cover.ref.$link
      if (/^[a-z0-9]{20,100}$/.test(art || '')) { const i = add('img', ''); i.alt = ''; i.src = ask('sync.getBlob?did=' + encodeURIComponent(did) + '&cid=' + art) }
      add('h1', cut(thing.title || thing.name, 200) || (thing.year ? 'The goal for ' + Number(thing.year) : 'A game'))
      if (thing.studio) add('p', 'by ' + cut(thing.studio, 80))
      if (value.text && value.spoilers) { const b = add('button', 'Show the review, it has spoilers'); b.onclick = () => { b.replaceWith(Object.assign(document.createElement('p'), { textContent: cut(value.text, 3000), className: 'words' })) } }
      else if (value.text) add('p', cut(value.text, 3000), 'words')
    }
  } catch (e) { wait.remove(); add('h1', 'This post is not there any more'); add('p', 'It was deleted, or its server does not answer right now.') }
  const open = add('a', 'Open in Backlit', 'open'); open.href = app
  add('p', 'Backlit is a game log for Android. This button does nothing without it.', 'small')
}
show()
""".replace("%ROOT%", root).replace("%SCHEME%", owner)
allowed = "sha256-" + base64.b64encode(hashlib.sha256(script.encode()).digest()).decode()
(out / "index.html").write_text("""<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src '%ALLOWED%'; style-src 'unsafe-inline'; img-src https:; connect-src https:; base-uri 'none'; form-action 'none'">
<meta name="referrer" content="no-referrer">
<title>Backlit, a game log for Android</title>
<style>
body { margin: 0; min-height: 100vh; display: grid; align-content: center; padding: 32px; box-sizing: border-box; background: #0b0c0e; color: #f3f4f6; font: 18px/1.5 system-ui, sans-serif }
main { width: 100%; max-width: 34rem; margin: 0 auto }
[hidden] { display: none }
h1 { font-weight: 300; font-size: 44px; line-height: 1.1; margin: 0 0 16px; overflow-wrap: anywhere }
p { color: #b4b8c0; margin: 0 0 12px }
img { display: block; width: 160px; border-radius: 16px; margin: 0 0 24px }
.who { color: #f3f4f6; margin-bottom: 24px }
.words { color: #f3f4f6; white-space: pre-wrap; overflow-wrap: anywhere; margin: 16px 0 }
.small { font-size: 14px }
.open, button { display: inline-block; box-sizing: border-box; min-height: 48px; padding: 12px 24px; border-radius: 24px; font: inherit; line-height: 24px; text-decoration: none; border: 0; cursor: pointer }
.open { background: #f3f4f6; color: #0b0c0e; margin: 24px 0 16px }
button { background: #1d1f24; color: #f3f4f6; margin: 8px 0 }
:focus-visible { outline: 2px solid #f3f4f6; outline-offset: 3px }
</style>
<main>
<div id="about">
<h1>Backlit</h1>
<p>A private log of the games you play on Android. It needs no account.</p>
<p>If you like, sign in with Bluesky to share games and see what friends play. Nothing is posted to Bluesky unless you say so.</p>
</div>
<div id="shared" hidden></div>
</main>
<script>%SCRIPT%</script>
</html>
""".replace("%ALLOWED%", allowed).replace("%SCRIPT%", script))
# Lets Android open links in the app at once, without the page in between. It only counts at the very top of a web address.
(top / ".well-known").mkdir(exist_ok=True)
(top / ".well-known" / "assetlinks.json").write_text(json.dumps([{"relation": ["delegate_permission/common.handle_all_urls"], "target": {
    "namespace": "android_app", "package_name": "app.backlit", "sha256_cert_fingerprints": [SIGNED]}}], indent=2) + "\n")
# GitHub Pages leaves out folders that start with a dot unless this file is there.
(top / ".nojekyll").write_text("")
print(f"Wrote {top}. Put everything in it at the top of https://{home.removeprefix('https://').split('/')[0]}/, hidden files too")
print(f"Then add this line to gradle.properties and build again:\nbacklit.page={page}")
