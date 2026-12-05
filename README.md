# Mot à Mot

An offline French word game for Android tablets (phones work too), played against a computer
opponent that adapts to the player's level. No ads, no network, no account.

It follows the classic rules: 15×15 board with letter/word multipliers, 102 French tiles
(2 blanks), 7-tile racks, 50-point bonus for playing all seven tiles, exchanges while the bag
holds at least 7 tiles, and end-of-game rack penalties. Words are checked against the official
French word list (ODS8, 402,325 playable words).

The interface is designed for older players: large tiles and buttons, plain-language messages,
a live preview of each word's score (or why it is not valid), and a "Une idée ?" button that
suggests a move.

## Install

Copy `release/MotAMot-1.0.apk` to the device and open it (allow installing from unknown sources
when Android asks). Requires Android 4.4 or newer.

## Project layout

```
core/                 Pure Kotlin game engine (no Android dependency), unit-tested on the JVM
  model/              Tiles, board, bonus squares, placements
  dictionary/         DAWG word graph reader
  rules/              Move validation and scoring
  engine/             Move generator (Appel & Jacobson algorithm)
  ai/                 Computer player and adaptive difficulty
  game/               Turn flow, end of game, save format
app/                  Android application
  data/               Dictionary loading, saved game and settings
  ui/                 Screen, game controller, board view, dialogs
  src/main/assets/    ods8.dawg (compiled word list)
tools/
  dictionary/ods8.txt Source word list
  dawg-builder/       Compiles the word list into ods8.dawg
```

## Adaptive opponent

The computer generates every legal move, then picks one whose score is close to a target. In the
default "adaptive" mode the target is recomputed every turn from the current score, like a rubber
band: it starts from the player's recent points per turn, then adds or removes half of the gap
between the actual lead and the desired one. The desired lead follows a slow wave between +25 and
-25 points (its timing changes from game to game), so the computer takes the lead at times, then
drifts back to trailing by 20 as the bag empties. In simulations a weak player wins about two
games out of three, with close final scores, and the computer leads by 15+ at some point in nearly
every game. Tune `SWING`, `FINAL_LEAD` and `CATCH_UP_RATE` in `core/.../ai/AiPlayer.kt`. Easy, medium and hard (always the best move) levels are also available
from the menu.

## Build

Requirements: JDK 17 and the Android SDK (platform 34). Set `sdk.dir` in `local.properties`.

```
./gradlew test            # engine tests + UI tests (Robolectric, with screenshots in app/build/screenshots)
./gradlew assembleRelease # app/build/outputs/apk/release/app-release.apk
```

The release APK is signed with the local debug key: this is a personal project, not published on
the Play Store. Builds made on another machine use a different key, so uninstall the old version
before installing one built elsewhere.

## Regenerating the dictionary

```
java tools/dawg-builder/BuildDawg.java tools/dictionary/ods8.txt app/src/main/assets/ods8.dawg
```

Word list source: [Thecoolsim/French-Scrabble-ODS8](https://github.com/Thecoolsim/French-Scrabble-ODS8).
