# sign.sh key.zip unsigned.apk signed.apk
# Signs the way every version so far was signed, with the key in the zip, which holds backlit.jks and keystore.properties. The key is gone afterwards, whatever happens.
set -euo pipefail
umask 077
key=$(mktemp -d)
trap 'rm -rf "$key" "$1"' EXIT
unzip -q "$1" backlit.jks keystore.properties -d "$key"
value() { sed -nE "s/^$1=//p" "$key/keystore.properties" | tr -d '\r\n'; }
if [ -n "${GITHUB_ACTIONS:-}" ]; then for name in storePassword keyPassword; do echo "::add-mask::$(value $name)"; done; fi
value storePassword > "$key/store"
value keyPassword > "$key/key"
tool=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)
"${tool}zipalign" -c -P 16 4 "$2"
"${tool}apksigner" sign --v3-signing-enabled false --v4-signing-enabled false --ks "$key/backlit.jks" --ks-key-alias "$(value keyAlias)" --ks-pass "file:$key/store" --key-pass "file:$key/key" --out "$3" "$2"
