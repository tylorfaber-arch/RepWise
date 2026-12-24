# RepWise

## [⬇ Download RepWise for Android](https://github.com/tylorfaber-arch/RepWise/releases/download/latest/RepWise.apk)

Open this page on your phone, tap the link, then open the file to install. It always gets the newest build. From then on the app offers each update when you open it and installs it itself, after you confirm (it compares `versionCode` in `app/build.gradle.kts`, so raise it for every release).

A personal Android calorie tracker and strength-training app. It builds each workout around your most-recovered muscles, suggests weights for progressive overload, tracks a daily calorie budget, and writes workouts, food and weigh-ins to Health Connect.

Restaurant and chain food: create a key at calorieapi.com (free for non-commercial use, 1,000 searches a month) and paste it into the Me tab. Powered by Food Database API.

## Install on your phone (no cable)

1. On the Pixel, open the repo's **Releases** page and tap **RepWise.apk** under "RepWise (latest build)". Every push to `main` rebuilds it.
2. Open the download. The first time, Android asks you to allow installs from your browser or Files app; allow it and tap Install.
3. In the app, open **Me** > **Connect Health Connect** and allow the permissions.

Updates install over the old version and keep your data, because every build is signed with the same key (`app/debug.keystore`).

To build yourself: open the folder in Android Studio, or run `./gradlew :app:assembleRelease` (shrunk, about 33 MB, mostly the exercise videos).

## Food data

- **Barcode**: tap + Add on a meal > Scan barcode. It uses Google's on-device scanner (no camera permission needed) and looks the code up in Open Food Facts (3M+ products, free, no key), then USDA FoodData Central branded foods (~400k US products) if Open Food Facts doesn't have it.
- **Search**: searches USDA (including generic foods like "banana") and Open Food Facts together.
- **Units**: serving, g, oz, lb, kg, ml, L, fl oz, cup, tbsp, tsp. Volumes convert at about 1 g per ml.
- USDA works out of the box with a shared demo key that has a low rate limit. For your own limit, get a free key at https://api.data.gov/signup and paste it in **Me** > Profile.

## Layout

| Module | What's in it |
| --- | --- |
| `core` | Plain Kotlin, no Android: exercise library, recovery model, workout generator, progression, calorie math. Unit-tested (`./gradlew :core:test`). |
| `app` | Compose UI (Food, Train, Recipes, Me tabs), Room database, Health Connect writes, WorkManager sync. |

## What syncs to Health Connect

RepWise can also read other apps' food, workouts and weigh-ins (**Me** > **Allow reading other apps**). It flags likely duplicates, counts nothing until you choose, and never writes a counted entry back.

| In RepWise | Health Connect record |
| --- | --- |
| Finished workout | `ExerciseSessionRecord` (strength training) with one segment per set |
| Workout calories (estimate) | `ActiveCaloriesBurnedRecord` |
| Food entry | `NutritionRecord` (calories, protein, carbs, fat, meal) |
| Weigh-in | `WeightRecord` |

Weights lifted per set stay in RepWise; Health Connect has no field for them.

## What's in the app

- **Food**: a diary by meal. Tap a food to edit its amount, nutrition, meal, day or time. Move, copy, reorder or delete one food or several, with undo. Rename meals and set each one's share of the daily budget.
- **Train**: generated or hand-built workouts, offline video demos, a follow-along player with rest timer, and history.
- **Recipes**: saved recipes and a shopping list you can check off and share.
- **Me**: profile, weigh-ins, Health Connect, and an optional guided setup.

## Exercise video credits

Clips were re-encoded for offline playback and preview frames extracted from them. Per-exercise sources are in `app/src/main/assets/guides.json`.

- CC0: [Workout Free Videos](https://github.com/namnq/workout-free-videos) by namnq
- dip: Goulart · wger · CC BY-SA 4.0 ([source](https://wger.de/media/exercise-video/194/d039ec90-474d-47a9-a3ad-bf0b00828c82.MP4), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- machine press: gustavo5 · wger · CC BY-SA 4.0 ([source](https://wger.de/media/exercise-video/379/8de493cd-9bed-4791-8260-1a11485452a0.mp4), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- rdl: Goulart · wger · CC BY-SA 4.0 ([source](https://wger.de/media/exercise-video/507/d665fe2c-ffc7-4479-af26-39a579593fa2.mp4), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- db rdl: Goulart · wger · CC BY-SA 4.0 ([source](https://wger.de/media/exercise-video/507/b683ff23-5eb7-4631-bd82-12ca7cd61165.mp4), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- air squat: Danielflefil · CC BY-SA 4.0 ([source](https://commons.wikimedia.org/wiki/File:Bodyweight_Squats.gif), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- pike push up: Danielflefil · CC BY-SA 4.0 ([source](https://commons.wikimedia.org/wiki/File:Pike_Push_Ups.gif), [licence](https://creativecommons.org/licenses/by-sa/4.0/))
- hanging leg raise: FitnessScape · CC BY 3.0 ([source](https://commons.wikimedia.org/wiki/File:Leg_raises_-_exercise_demonstration_video.webm), [licence](https://creativecommons.org/licenses/by/3.0/))
- Public domain excerpts from DVIDS (US Marine Corps; CPT Matthew Holfinger). No endorsement implied.
