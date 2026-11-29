#!/bin/bash
# Compile l'accueil sans Gradle. Clés hors du dépôt : ../.cache/tmdb.key (images des titres), ../.cache/unsplash.key (fonds de saison).
set -e
cd "$(dirname "$0")"; SDK=~/Android/Sdk; BT=$SDK/build-tools/35.0.0; JAR=$SDK/platforms/android-35/android.jar
O=../.cache/build; rm -rf $O; mkdir -p $O/cls $O/dex $O/assets
[ -f ../.cache/tmdb.key ] && cp ../.cache/tmdb.key $O/assets/tmdb.key
[ -f ../.cache/unsplash.key ] && cp ../.cache/unsplash.key $O/assets/unsplash.key
$BT/aapt2 compile --dir res -o $O/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml -A $O/assets -o $O/base.apk $O/res.zip --java $O/gen
javac -source 11 -target 11 -Xlint:-options -encoding UTF-8 -classpath $JAR -d $O/cls $(find src $O/gen -name '*.java')
$BT/d8 --lib $JAR --min-api 25 --output $O/dex $(find $O/cls -name '*.class')
cp $O/base.apk $O/u.apk; (cd $O/dex && zip -q ../u.apk classes.dex)
$BT/zipalign -f 4 $O/u.apk $O/a.apk
$BT/apksigner sign --ks ../.cache/debug.keystore --ks-pass pass:android --out ../.cache/accueil.apk $O/a.apk
rm -rf $O
echo OK .cache/accueil.apk
