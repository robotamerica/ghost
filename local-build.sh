#!/bin/zsh
set -e
set -o pipefail
cd ${0:A:h}
repo=robotamerica/ghost

ks=${GHOST_KEYSTORE:-$(mdfind -name ghost-signing.keystore 2>/dev/null | head -1)}
[[ -z $ks ]] && ks=$(find ~/Projects ~/Documents ~/Downloads -name ghost-signing.keystore -print -quit 2>/dev/null || true)
if [[ ! -f $ks ]]; then
  print -u2 "no ghost-signing.keystore found. if it has another name: GHOST_KEYSTORE=/path/to/file ./local-build.sh"
  exit 1
fi
print "keystore: $ks"

for tool in brew gh curl unzip; do
  command -v $tool >/dev/null || { print -u2 "missing: $tool"; exit 1; }
done

brew list openjdk@17 >/dev/null 2>&1 || brew install openjdk@17
brew list --cask android-commandlinetools >/dev/null 2>&1 || brew install --cask android-commandlinetools
export JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=$(brew --prefix)/share/android-commandlinetools
tools=$ANDROID_HOME/build-tools/34.0.0

if [[ ! -x $tools/apksigner || ! -d $ANDROID_HOME/platforms/android-34 ]]; then
  sdkmanager --sdk_root=$ANDROID_HOME --licenses
  sdkmanager --sdk_root=$ANDROID_HOME "platforms;android-34" "build-tools;34.0.0" "platform-tools"
fi

cache=~/.cache/ghost-build
gradle=$cache/gradle-8.7/bin/gradle
if [[ ! -x $gradle ]]; then
  mkdir -p $cache
  curl -fL -o $cache/gradle.zip https://services.gradle.org/distributions/gradle-8.7-bin.zip
  unzip -qo $cache/gradle.zip -d $cache
fi

export GHOST_KEYSTORE=$ks
export GITHUB_RUN_NUMBER=$(gh run list -R $repo -w build -L 1 --json number -q '.[0].number')
$gradle assembleDebug --no-daemon
cp app/build/outputs/apk/debug/app-debug.apk ghost.apk

tmp=$(mktemp -d)
gh release download nightly -R $repo -p ghost.apk -D $tmp
cert() { $tools/apksigner verify --print-certs $1 | grep 'SHA-256' }
if [[ "$(cert ghost.apk)" != "$(cert $tmp/ghost.apk)" ]]; then
  print -u2 "this keystore does not match the installed app. nothing was uploaded."
  exit 1
fi

read -q "ok?upload ghost.apk to the public nightly release? [y/N] " || { print "\nkept at $PWD/ghost.apk"; exit 0; }
print
gh release upload nightly ghost.apk -R $repo --clobber
gh release edit nightly -R $repo --notes "$(git rev-parse --short HEAD) · local build · signed CN=ghost"
print "done. run update in the ghost terminal."
