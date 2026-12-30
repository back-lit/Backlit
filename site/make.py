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
         + f" space:{root}.friends?authority=*&collection={root}.share&collection={root}.like&collection={root}.reply&manage=create&manage=update&manage=delete")

# The web app has no library, so all it may touch is what it needs: follows, likes, comments, the picture, and taking back what was shared.
# It cannot post to Bluesky, and it does not reach what is for friends only.
web = home + "/web-client-metadata.json"
web_scope = ("atproto " + " ".join(f"repo:{root}.{kind}" for kind in ("profile", "follow", "like", "reply")) + f" repo:{root}.share?action=delete"
             + " repo:app.bsky.feed.post?action=delete rpc:com.atproto.moderation.createReport?aud=*")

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
    "redirect_uris": [home + "/"], "scope": web_scope, "grant_types": ["authorization_code", "refresh_token"],
    "response_types": ["code"], "token_endpoint_auth_method": "none", "dpop_bound_access_tokens": True,
}, indent=2) + "\n")
places = {
    "client": web, "back": home + "/", "scope": web_scope, "home": "https://bsky.social", "book": "https://public.api.bsky.app", "plc": "https://plc.directory",
    "links": "https://constellation.microcosm.blue", "relays": ["https://relay1.us-east.bsky.network", "https://bsky.network"],
    "moderation": "did:plc:ar7c4by46qjdydhdevvrndac#atproto_labeler",
}
# The page itself, with the look of the app. Only the script written here may run on it.
parts = pathlib.Path(__file__).parent / "page"
project = pathlib.Path(__file__).parent.parent
version = re.search(r'versionName = "([^"]+)"', (project / "app" / "build.gradle.kts").read_text())[1]
apk = f"Backlit-{version}.apk"
if (project / "dist" / apk).exists():
    for old in out.glob("Backlit-*.apk"): old.unlink()
    shutil.copy(project / "dist" / apk, out)
size = f"{(out / apk).stat().st_size / 1e6:.1f} MB" if (out / apk).exists() else "under 5 MB"
script = (parts / "script.js").read_text().replace("%ROOT%", root).replace("%SCHEME%", owner).replace("%APK%", apk).replace("%PLACES%", json.dumps(places)).replace("%FACES%", (parts / "faces.json").read_text())
allowed = "sha256-" + base64.b64encode(hashlib.sha256(script.encode()).digest()).decode()
words = {"%ALLOWED%": allowed, "%APK%": apk, "%VERSION%": version, "%SIZE%": size, "%SOURCE%": "https://github.com/back-lit/Backlit", "%STYLE%": (parts / "style.css").read_text(), "%SCRIPT%": script}
text = (parts / "index.html").read_text()
for name, value in words.items(): text = text.replace(name, value)
(out / "index.html").write_text(text)
for file in (*parts.glob("*.woff2"), parts / "icon.png"): shutil.copy(file, out)
(out / "app.webmanifest").write_text(json.dumps({
    "name": "Backlit", "short_name": "Backlit", "start_url": "./", "scope": "./", "display": "standalone", "background_color": "#090a0c", "theme_color": "#090a0c",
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
