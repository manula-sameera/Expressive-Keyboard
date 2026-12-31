# Expressive Keyboard: Sinhala edition

A fork of [kotlalipopus/Expressive-Keyboard](https://github.com/kotlalipopus/Expressive-Keyboard), an Android
keyboard built with Kotlin, Jetpack Compose and Material 3 Expressive. This fork makes it a good everyday
keyboard for Sri Lanka: proper Sinhala layouts, Singlish typing with Sinhala suggestions, an optional Sinhala
AI model, Sri Lankan themes and festival effects, and a much smaller download.

<p>
  <img src="docs/media/screenshots/keyboard-wijesekara.png" width="250" alt="Wijesekara layout">
  <img src="docs/media/screenshots/keyboard-singlish.png" width="250" alt="Singlish with Sinhala suggestions">
  <img src="docs/media/screenshots/theme-ceylon-tea.png" width="250" alt="Ceylon Tea theme">
</p>

## Download

Get the latest APK from [Releases](https://github.com/manula-sameera/Expressive-Keyboard/releases/latest).
Requires Android 8.0 or newer.

## What is different from upstream, and why

The upstream keyboard is aimed at Russian and English speakers. It had a basic Sinhala (Wijesekara) layout,
but no Sinhala dictionary, no way to type Sinhala from a Latin keyboard, and its APK had grown to about 100 MB
because of a bundled AI model. This fork fixes those for Sinhala users and keeps merging upstream updates
(current fork version: 11.18.0).

| | Upstream | This fork |
|---|---|---|
| Sinhala layouts | Wijesekara only | Wijesekara, Smart Wijesekara and Singlish, grouped under one language like Gboard |
| Sinhala suggestions | None | Bundled Sinhala dictionary (about 175,000 words, plus word pairs and common typos) |
| Typing Sinhala in English letters | Not possible | Singlish layout: `gedara` suggests ගෙදර |
| AI next-word prediction | Russian/English model, always inside the APK | One AI toggle; models download per language, including a Sinhala model |
| Seasonal effects | None | 17 toggleable effects for Sri Lankan holidays and each month |
| Themes | Material, Liquid Glass, Classic, Neon, Neumorphism, Samsung-like, Nothing-like | Plus Ceylon Tea, Perahera, Fluent, HyperOS and OxygenOS |
| APK size | About 100 MB (debug) | About 12 MB release; extras download only if you turn them on |

### Sinhala layouts, Gboard style

**Why:** Sinhala users type in very different ways. Some learned Wijesekara on a typewriter, some want a
simpler phone layout, and many just type Singlish on QWERTY.

- In **Settings → Languages → Add language → Sinhala** you tick the layouts you want, just like Gboard.
  Each ticked layout is its own keyboard in the language switcher.
- **Wijesekara:** the standard Sri Lankan layout.
- **Smart Wijesekara:** a compact three-row Wijesekara with the most used letters and vowel signs on the main keys.
  (If you made this layout yourself in an earlier version, it is moved over automatically.)
- **Singlish:** an English QWERTY keyboard that turns what you type into Sinhala (see below).

<p>
  <img src="docs/media/screenshots/keyboard-wijesekara.png" width="250" alt="Wijesekara">
  <img src="docs/media/screenshots/keyboard-smart-wijesekara.png" width="250" alt="Smart Wijesekara">
  <img src="docs/media/screenshots/keyboard-singlish.png" width="250" alt="Singlish">
</p>
<p><img src="docs/media/screenshots/settings-sinhala-layouts.png" width="250" alt="Choosing Sinhala layouts"></p>

### Sinhala app menus

The app's menus and settings are available in Sinhala: **Settings → App language → සිංහල**, or automatically when the
phone is in Sinhala. Theme Studio, the advanced theme editor, stays in English.

### Singlish to Sinhala suggestions

**Why:** most people in Sri Lanka chat in Singlish because it is faster on a QWERTY keyboard, but they would
rather send real Sinhala.

- On the Singlish layout, type a word the way you would spell it in English letters: `gedara`, `mama`, `oyata`.
- The suggestion bar shows the matching Sinhala words (ගෙදර, මම, ඔයාට) from the Sinhala dictionary,
  so several spellings of the same sound still find the right word.
- Tap a suggestion, or press space to take the first one.
- **Swipe it:** glide through the letters of `gedara` to get ගෙදර. Swiping works on both Wijesekara layouts too.
- **Singlish → සිංහල** in the toolbar turns text you already typed into Sinhala: the selection, or the whole field.
  English words, links and numbers stay as they are.
- Words you teach one Sinhala layout are known on all three.

<p><img src="docs/media/sinhala-ai/singlish-suggestions.gif" width="300" alt="Typing gedara gives ගෙදර"></p>

### Optional AI suggestions, now with Sinhala

**Why:** upstream ships its AI model and the ONNX Runtime engine inside every APK, which made it huge even
for people who never use AI. A good Sinhala model also did not exist in the app.

- **Settings → Languages → Neural predictions** is one switch. When you turn it on, the app downloads the
  engine once and a model for each language you have enabled, so a Sinhala-only user does not download the
  Russian/English model.
- **Sinhala AI pack** (`ai-model-si`, about 21 MB): [sinhala-bert-small](https://huggingface.co/Ransaka/sinhala-bert-small),
  quantised to INT8. In our tests on Sinhala chat text it got the next word right in the top 3 about 4x more
  often than the word-pair dictionary alone (11.9% vs 2.7%), and finishing a word after the first letter
  went from about 15% to 32%.
- Downloads are checked with SHA-256. With the switch off, nothing is downloaded and the keyboard uses the
  normal dictionary suggestions.

<p>
  <img src="docs/media/sinhala-ai/next-word.gif" width="300" alt="Sinhala next-word prediction">
  <img src="docs/media/sinhala-ai/word-completion.gif" width="300" alt="Sinhala word completion">
</p>
<p><img src="docs/media/screenshots/settings-neural-predictions.png" width="250" alt="Neural predictions setting"></p>

### Optional English grammar fixes, on the phone

**Why:** autocorrect fixes single words, but not "She have went home" or "their" for "there", and sending
messages to a server for that is not everyone's idea of a keyboard.

- Turn on **Settings → Typing → Grammar fixes**. It downloads about 50 MB (`ai-grammar-en`), plus the shared AI
  engine if you don't have it yet. Switch it off to delete it.
- Tap **Fix grammar** in the toolbar. Each correction is shown as "was → becomes": tap one to apply it, ✕ to
  skip it, or **Fix all**. Undo brings your text back.
- It checks the selected text, or the whole field. English only: Sinhala and Singlish sentences are left alone.
- Everything runs on the phone. The model is loaded when you tap the button and leaves memory after a minute.
- In our own test of 230 sentences with mistakes it fixed 183 (80%), and it changed 7 of 247 correct sentences.

Built on [AutoFalcon](https://github.com/KvcHub/AutoFalcon) (Apache 2.0, itself fine-tuned from Google's FLAN-T5
Small): we trained its model further and ported its correction rules to Kotlin. Training sentences:
[C4_200M](https://github.com/google-research-datasets/C4_200M-synthetic-dataset-for-grammatical-error-correction) by
Google Research (CC BY 4.0) and [SODA](https://huggingface.co/datasets/allenai/soda) by the Allen Institute for AI
(CC BY 4.0), with mistakes added. Word list: SCOWL by Kevin Atkinson, via wordlist-english (MIT), and
an-array-of-english-words (MIT).

### Seasonal effects

**Why:** a small festive touch for Sri Lankan holidays, done lightly so it never gets in the way.

Turn them on in **Settings → Keyboard background → Seasonal effects**. They are off by default. Choose
**Automatic by date** or pin one effect, pick a density, and switch off any single effect you don't like
(this also works in automatic mode). Effects are drawn in code (no images), use a few dozen particles at
about 30 fps, run only while the keyboard is on screen, ignore touches, and stop when Battery Saver is on.
Poya, Deepavali and Eid dates are worked out from the moon each year, so there is no calendar to update.

| Effect | When (automatic mode) | Preview |
|---|---|---|
| New Year fireworks | 31 Dec and 1 Jan | <img src="docs/media/seasonal/new-year.gif" width="200"> |
| Independence Day confetti in flag colours | 3 to 5 Feb | <img src="docs/media/seasonal/independence.gif" width="200"> |
| Avurudu food: kokis, kavum, kiribath | 10 to 16 Apr | <img src="docs/media/seasonal/avurudu-food.gif" width="200"> |
| Deepavali lamps and sparks | Deepavali (by the moon) | <img src="docs/media/seasonal/deepavali.gif" width="200"> |
| Ramazan and Hajj: crescent and stars | Eid al-Fitr and Eid al-Adha | <img src="docs/media/seasonal/eid.gif" width="200"> |
| Poya: full moon and araliya flowers | Full moon (Poya) days | <img src="docs/media/seasonal/poya.gif" width="200"> |
| Thai Pongal: sunrise and marigolds | January | <img src="docs/media/seasonal/pongal.gif" width="200"> |
| Hearts | February | <img src="docs/media/seasonal/hearts.gif" width="200"> |
| Nil Manel: blue water lilies | March | <img src="docs/media/seasonal/nil-manel.gif" width="200"> |
| Avurudu: erabadu petals | April | <img src="docs/media/seasonal/avurudu.gif" width="200"> |
| Vesak: kudu lanterns and light strings | May | <img src="docs/media/seasonal/vesak.gif" width="200"> |
| Monsoon rain | June and November | <img src="docs/media/seasonal/monsoon.gif" width="200"> |
| Esala Perahera: elephant procession | July | <img src="docs/media/seasonal/perahera.gif" width="200"> |
| Kites | August | <img src="docs/media/seasonal/kites.gif" width="200"> |
| Fireflies | September | <img src="docs/media/seasonal/fireflies.gif" width="200"> |
| Soap bubbles: Children's Day | October | <img src="docs/media/seasonal/bubbles.gif" width="200"> |
| Christmas snowflakes | December | <img src="docs/media/seasonal/christmas.gif" width="200"> |

Holidays take priority over the monthly effect on their days.

### New themes

**Why:** two themes with a Sri Lankan feel, and three more phone-brand looks to sit next to the existing
Samsung-like and Nothing-like designs. Pick them in **Settings → Themes**.

- **Ceylon Tea:** cream keys, tea green and a gold Enter key.
- **Perahera:** maroon and gold with warm festival lights.
- **Fluent (Microsoft):** Mica background, thin outlines and the Windows 11 blue accent.
- **HyperOS (Xiaomi):** soft, very round keys and the Xiaomi blue accent.
- **OxygenOS (OnePlus):** graphite keys and the OnePlus red Enter key.

<p>
  <img src="docs/media/screenshots/theme-ceylon-tea.png" width="250" alt="Ceylon Tea">
  <img src="docs/media/screenshots/theme-perahera.png" width="250" alt="Perahera">
  <img src="docs/media/screenshots/theme-fluent.png" width="250" alt="Fluent">
</p>
<p>
  <img src="docs/media/screenshots/theme-hyperos.png" width="250" alt="HyperOS">
  <img src="docs/media/screenshots/theme-oxygenos.png" width="250" alt="OxygenOS">
</p>

### Smaller APK

**Why:** a keyboard should be a quick download on mobile data.

The release APK is about 16 MB. The AI models, the ONNX Runtime engine (one pack per CPU type), emoji image
styles, the large Russian dictionary, word lists for other languages
([language-packs](language-packs/v1/NOTICE.txt), CC BY-SA 4.0) and the swipe model for non-Latin layouts are download-on-demand packs.
The swipe model for Latin letters (English, Singlish) stays in the APK, so it works offline from the start.

## Everything else from upstream

Upstream features are still here, except those that need the upstream author's private server (Expressive Cloud:
free AI relay, cloud Whisper, Kumo assistant, supporter page and cloud backup). They are switched off in this build:

- **Typing:** word suggestions, autocorrect, glide (swipe) typing
- **Languages:** 90+ layouts; Chinese (Pinyin) and Japanese (Romaji → Kana) input; Indic scripts (InScript)
- **Emoji:** all Unicode 16 emoji, search, skin tones, built-in styles (Twemoji, Noto, Blob, OpenMoji)
- **Designs and shapes:** Material 3 Expressive, Material 3, Liquid Glass, Classic, Neon, Neumorphism, Samsung-like, Nothing-like
- **Panels:** emoji, GIFs, clipboard, translator, voice input
- **Look:** Material You colours, skins, custom fonts, a photo from your gallery behind the keys
- **Layout and feedback:** key size, spacing, one-handed mode, vibration and sound
- **Privacy:** incognito mode; no learning in password fields
- **Plugins and mods:** custom buttons, layouts, themes and JavaScript scripts

## Installation

1. Download and install the APK from [Releases](https://github.com/manula-sameera/Expressive-Keyboard/releases/latest).
2. Open the app and enable the keyboard in system settings.
3. Select Expressive Keyboard as your input method.

## Permissions

| Permission | Why |
|---|---|
| Internet | GIFs (Giphy), translator, downloading dictionaries and AI model packs, mods with the `network` permission |
| Microphone | Voice input |
| Vibration | Haptic feedback on key press |

Your typed text is not sent anywhere (the AI models run on your phone) unless you use the translator yourself or install a mod
that has both network and text-reading permissions.

## Plugins and mods

Plugins are imported in **Settings → Plugins and mods**. The format and JavaScript API are described
in [PLUGINS.md](PLUGINS.md) (in Russian); examples live in [`app/src/main/assets/plugins`](app/src/main/assets/plugins).

## Building from source

You need Android Studio (or JDK 17 and Android SDK 35). The Expressive APIs come from
`material3:1.5.0-alpha13`, the newest version that still builds with compileSdk 35 and AGP 8.7.

```bash
git clone https://github.com/manula-sameera/Expressive-Keyboard.git
cd Expressive-Keyboard
./gradlew assembleDebug
```

Install Android NDK (Side by side) version `28.2.13676358` from the Android Studio SDK Manager to build QuickJS.
The APK will be in `app/build/outputs/apk/debug/`.

### Publishing a release

The **Release** workflow (`.github/workflows/release.yml`) builds a signed APK and attaches it to a GitHub Release;
the in-app update check reads those releases. It needs the repository secrets `KEYSTORE_BASE64`
(`base64 -w0 release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and push.
2. Open **Actions → Build APK → Run workflow**, pick the branch, keep **Publish a release** ticked and run it.
   The release is tagged `v<versionName>` on that commit. (Running **Actions → Release** by hand, or pushing a
   tag such as `v11.5.0`, does the same.)

A version that is already released is refused: bump the version first. Untick **Publish a release** to only
build an APK artifact; pushes to `main` and pull requests also just build artifacts.

Emoji image styles, the large Russian dictionary, the AI models (`ai-model`, `ai-model-si`, `ai-grammar-en`) and the ONNX Runtime
engine (`ai-engine-<abi>`) are not inside the APK.
The build packs them into `app/build/packs/*.zip` (names contain a content hash), the Release workflow uploads
them to a pre-release named `packs`, and the app downloads a pack when it is needed and checks its SHA-256.
To try a pack that is not published yet, put it inside a test APK: `./gradlew assembleDebug -PbundlePacks=ai-grammar-en`.
Theme fonts in `app/src/main/res/font` are subset with `tools/fonts/subset_fonts.sh`; run it again after
replacing a font.

To enable GIF search, put your own Giphy key into `GIPHY_API_KEY` in
`app/src/main/java/com/expressive/keyboard/Common.kt`. Without a key, a built-in GIF set is used.

## License

[MIT](LICENSE)
