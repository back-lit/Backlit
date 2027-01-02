"""Writes the app's page on the web: what tells Bluesky about Backlit, and the web app, which also shows what people share by link. Run it with the address it will be on."""
import base64, hashlib, json, pathlib, re, shutil, sys

if len(sys.argv) != 2 or not re.fullmatch(r"https://[a-z0-9-]+(\.[a-z0-9-]+)+(/[A-Za-z0-9_-][A-Za-z0-9._-]*)*/?", sys.argv[1]):
    sys.exit("Usage: python3 site/make.py https://yourname.github.io/backlit")
home = sys.argv[1].rstrip("/")
page = home + "/oauth-client-metadata.json"
owner = ".".join(reversed(home.removeprefix("https://").split("/")[0].split(".")))
root = owner + ".backlit"

# The same words as Client.scope in SignIn.kt. A test compares them.
scope = ("atproto " + " ".join(f"repo:{root}.{kind}" for kind in ("profile", "share", "follow", "like", "reply"))
         + " repo:app.bsky.feed.post?action=create&action=delete blob:image/* rpc:com.atproto.moderation.createReport?aud=*"
         + f" space:{root}.friends?authority=*&collection={root}.share&collection={root}.like&collection={root}.reply&manage=create&manage=update&manage=delete"
         + f" space:{root}.library?collection={root}.game&collection={root}.extras&manage=create&manage=update&manage=delete")

# The web app may do what the app may, except for what is for friends only: it does not show that, so it cannot reach it.
web = home + "/web-client-metadata.json"
web_scope = " ".join(part for part in scope.split(" ") if not part.startswith(f"space:{root}.friends"))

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
(out / "web-client-metadata.json").write_text(json.dumps({
    "client_id": web, "client_name": "Backlit", "client_uri": home + "/", "logo_uri": home + "/icon.png", "application_type": "web",
    "redirect_uris": [home + "/signed-in.html", home + "/"], "scope": web_scope, "grant_types": ["authorization_code", "refresh_token"],
    "response_types": ["code"], "token_endpoint_auth_method": "none", "dpop_bound_access_tokens": True,
}, indent=2) + "\n")
places = {
    "client": web, "back": home + "/signed-in.html", "scope": web_scope, "home": "https://bsky.social", "book": "https://public.api.bsky.app", "plc": "https://plc.directory",
    "links": "https://constellation.microcosm.blue", "relays": ["https://relay1.us-east.bsky.network", "https://bsky.network"],
    "moderation": "did:plc:ar7c4by46qjdydhdevvrndac#atproto_labeler",
}
# The page itself, with the look of the app. Only the script written here may run on it.
parts = pathlib.Path(__file__).parent / "page"
# Where the source is, and the releases the page offers for download.
source = "https://github.com/back-lit/Backlit"
script = (parts / "script.js").read_text().replace("%LIBRARY%", (parts / "library.js").read_text() + (parts / "diary.js").read_text() + (parts / "home.js").read_text()).replace("%CSV%", (parts / "csv.js").read_text()).replace("%ROOT%", root).replace("%SCHEME%", owner).replace("%SOURCE%", source).replace("%PLACES%", json.dumps(places)).replace("%FACES%", (parts / "faces.json").read_text())
allowed = "sha256-" + base64.b64encode(hashlib.sha256(script.encode()).digest()).decode()
words = {"%ALLOWED%": allowed, "%SOURCE%": source, "%HOME%": home, "%STYLE%": (parts / "style.css").read_text(), "%SCRIPT%": script}
text = (parts / "index.html").read_text()
for name, value in words.items(): text = text.replace(name, value)
(out / "index.html").write_text(text)
# The same page again, where a sign-in on the web comes back to. The app opens links to the address above, so that one would go to the app.
(out / "signed-in.html").write_text(text)
# What keeps the page for when there is no connection. It changes with the page, and that is how a browser learns of a new one.
(out / "offline.js").write_text((parts / "offline.js").read_text().replace("%VERSION%", hashlib.sha256(text.encode()).hexdigest()[:16]))
for file in (*parts.glob("*.woff2"), parts / "icon.png", parts / "card.png"): shutil.copy(file, out)
(out / "app.webmanifest").write_text(json.dumps({
    "name": "Backlit", "short_name": "Backlit", "start_url": "./", "scope": "./", "description": "Rate the games you play, keep a private log of them, and see what friends play.", "display": "standalone", "background_color": "#090a0c", "theme_color": "#090a0c",
    "icons": [{"src": "icon.png", "sizes": "512x512", "type": "image/png", "purpose": "any maskable"}],
}, indent=2) + "\n")
# Lets Android open links in the app at once, without the page in between. It only counts at the very top of a web address.
(top / ".well-known").mkdir(exist_ok=True)
(top / ".well-known" / "assetlinks.json").write_text(json.dumps([{"relation": ["delegate_permission/common.handle_all_urls"], "target": {
    "namespace": "android_app", "package_name": "app.backlit", "sha256_cert_fingerprints": [SIGNED]}}], indent=2) + "\n")
# GitHub Pages leaves out folders that start with a dot unless this file is there.
(top / ".nojekyll").write_text("")
print(f"Wrote {top}. Put everything in it at the top of https://{home.removeprefix('https://').split('/')[0]}/, hidden files too")
print(f"Then add this line to gradle.properties and build again:\nbacklit.page={page}")
