# Yard in the browser

All four maps, the flight school, gate races, landings, the daily challenge, photos, videos and sound, with touch
sticks, a keyboard or a gamepad. A DJI remote, its lesson, vibration and the speed test are only in the Android app.

It is at https://ibadullahhasan.github.io/yard/. `.github/workflows/website.yml` puts it there after each change on `main`.

```
./gradlew -p web site
```

The finished website is then in `web/build/site`. It needs a web server, for example
`python3 -m http.server -d web/build/site`, because browsers don't load its files from a folder.

## How it is made

- The flying, the maps, the lessons and the painting are the app's own files from `app/`, compiled to JavaScript.
  `shared` in `build.gradle.kts` lists the files that are used whole. `excerpts` lists the parts that are cut out of
  files that also hold Android screens. The build stops when one of those parts is renamed.
- `src/jsMain/kotlin/shim` stands in for the bits of Android, Java and Compose that those files use.
  `Filament.kt` there puts Filament's web version behind the same calls as the Android one.
- `src/jsMain/kotlin/yard` is the website's own code. The keys are in `JOBS` in `Hands.kt`,
  and the page that explains them is `#controls` in `index.html`.
- `Words.kt` there rewrites the texts that speak of sticks for whoever flies with keys. The build stops when one of the
  app's sentences has changed, so that the two stay together.
- Stars, best results and the best run stay in the browser's own storage. `Settings` saves them to a file that the app reads too.
- Videos are left out on phones that only manage the light picture (`films` in `CameraWork.kt`).
- `src/page/index.html` is the page, with its readouts and buttons.

## Trying things

Words after `#` in the address choose what is shown, for example `#coast-sunset-light`:
`city`, `coast`, `lake` or `homes`, then `day`, `sunset` or `night`, then `rain` or `fog`, then `breeze` or `gusty`, then how the picture
is drawn: `full`, `middle`, `light` or `lightest`. Without the last one it picks by itself what runs smoothly.
`fps` shows how many pictures a second it draws.

Changes in this folder, in `docs/` or in the README alone don't release a new phone app.
