# Language learning

Open **Settings → Language learning** and turn on **Enable language learning**. The new dictionary is available in **Word lookup** on this page. Reader features are opt-in.

## First lookup

1. Under **Dictionaries**, install **JMdict** or **JMdict + examples**. Choose one to avoid duplicate entries. Add **KANJIDIC** for individual kanji.
2. Under **Word lookup**, enter **食べさせられませんでした** and tap **Look up**. The Japanese profile tries the spelling you entered first, then possible base forms such as **食べる**.
3. Tap a word in a definition to look it up. **Back** returns to the previous result. You can change the gesture to long press, hover or Shift + click. Choose **Off** to select definition text instead.

The catalog downloads English-language [Yomitan editions](https://github.com/yomidevs/jmdict-yomitan) of [EDRDG dictionaries](https://www.edrdg.org/). See **Attribution** under an installed dictionary for its source information. Automatic checks are optional and run when the learning page opens. You can also check a catalog dictionary manually.

## Anime study

1. Enable language learning, install a dictionary, then turn on **Anime study → Look up anime subtitles**. Open an episode and choose **Study** in the player controls. On TV, open **More → Study** and use the remote to select a character in the current lines.
2. Tap a subtitle to pause and look up a word. Desktop users can also enable hover lookup. Closing the last result resumes an episode that was playing. An episode you paused stays paused.
3. Use **Primary** or **Secondary** to load text subtitles from the source or a file (SRT, WebVTT, ASS or SSA). Adjust the timing of each file in 100 ms steps. Use **Follow player subtitles** to return to the player’s selected track. Study mode displays plain text and may omit styling and positioning.
4. Search the transcript and select a line to seek to it. Files opened in Study include the entire transcript. For player subtitles, Study keeps up to 1,000 observed lines in memory for the current video.
5. For signs, bitmap subtitles or burned-in text, try **Scan frame**. Tap a recognized region to look it up. **Live OCR** repeats while playing. Choose **Stop OCR** to finish. Live outlines can lag behind moving text. Protected video and some streams block frame capture. Choose an OCR engine that accepts images. Mokuro sidecars apply only to manga.

### Optional services for video

- **Jimaku** uses your key to search by title and episode. Automatic loading sends those details when playback starts and requires a unique title and episode file. Use manual search for alternate names or multiple versions.
- **Renshuu** can color text from your synced vocabulary. Enable **Color anime subtitles and frame text** in the account settings.
- **Jiten** receives subtitle text, recognized text and lookup queries when enabled. Its vocabulary colors take priority over Renshuu. You can highlight lines containing one new word.
- **AnkiConnect** sends a Basic note to an existing deck when you choose the action in a lookup. Enter the server address and deck under Anime study. Loopback addresses refer to the device running the player. Use HTTPS for a remote server. The note includes the sentence, episode and time. You can attach the frame and, on Android or desktop, an audio clip when available. Android supports compatible AAC tracks. Desktop needs ffmpeg on the system path. Embedded subtitles and OCR use a short interval around the lookup. Streams requiring authentication or special playback support may produce a note without media.
- **Privacy**. Upload-based OCR sends video frames or crops to the configured provider, repeatedly during live scanning. Choose local OCR to keep frames on the device. Incognito disables Jimaku, Jiten, remote OCR, automatic lookup history and scene export through AnkiConnect.

## Local dictionaries and profiles

Use **Import Yomitan ZIP** for version 3 term, kanji, frequency or pitch dictionaries. Each ZIP is installed separately. Cancellation during import rolls back the current dictionary. Replacing a dictionary with the same title preserves profile selections.

Existing 0.6.0 entries remain searchable. Reimport the original ZIP to add formatting, images and attribution that 0.6.0 did not retain. Banks can be up to 16 MiB each. The viewer supports native text styles, lists, cross-references and local images up to 4 MiB each. The Hoshi viewer uses bundled scripts for display. It accepts local dictionary images and limits each lookup to 6 MiB of image data. It does not load external dictionary images.

Each learning profile has its own enabled dictionaries, priority order, lookup preferences and optional history. **Rename active profile** preserves title assignments. Choose a library title to preview the assigned profile. **Exit preview** returns to the active profile.

Deleting a dictionary removes it from all learning profiles. SQLite reuses the space for future imports. **Reclaim unused space** shrinks the file and may require extra free space while it runs.

## Reading the results

- **Frequency** shows dictionary values. For sources that report numeric ranks, you can enable the arithmetic mean. Different source corpora may rank the same word differently.
- **Pitch accent** shows the supplied accent position. The line indicates high and low pitch. The final circle represents a following particle.
- **Popup layout** controls the width, opacity, manga window height, color scheme and placement outside manga. The e-ink option uses high contrast.
- **Pronunciation** starts off disabled. Choosing JapanesePod101 or a custom HTTPS audio endpoint allows **Listen** to request audio for a word. The provider receives the word or reading included in the URL. For a custom provider, use a direct audio URL with `{term}` and/or `{reading}` placeholders. Each value is URL encoded. Avoid credentials in the URL.

Local dictionary searches and history stay on this device. The learning database is separate from the library backup. Keep your original ZIPs.

## Dictionary windows

On iOS and Android, Hoshi renders entries by default. Reimport older Yomitan archives to recover their full structured definitions. You can turn off **Hoshi dictionary renderer** under **Popup layout** to use the native view. Desktop uses the native view.

In manga, drag the handle to move the dictionary. Tap a word in a definition to look it up. Tap outside the window to dismiss one level without turning the page or opening reader controls. The three most recent windows stay mounted. Use the bookmark to save locally or the copy menu for text.

On iOS, **AnkiMobile deck** enables A+ for a deck that uses Basic notes with Front and Back fields. Tapping A+ passes the spelling, reading, definition and sentence to AnkiMobile. Leave the deck field blank to disable it.

## Renshuu

1. Open **Settings → Language learning → Renshuu** and select **Connect Renshuu**. Enter the API token from your Renshuu settings. The token is protected on this device and belongs to the active learning profile.
2. Use **Choose list or schedule** to select a vocabulary destination. Tap **R+** in a dictionary entry, or **Add to Renshuu** in the native view. This sends the headword to [Renshuu](https://api.renshuu.org/) and adds a unique exact match directly. If there are multiple matches or no exact match, select a result to add it. The export does not send manga images or sentences.
3. Optionally select **Refresh studied vocabulary**. Each page of results uses one API call. A completed download replaces the previous offline copy. Turn on highlighting for manga or novels and reopen the chapter. Green marks studied spellings at or above the threshold (70% by default), orange marks lower scores. The reader uses the longest matching spelling, so inflections can be missed and homographs can share a color.
4. Refresh manually to pick up changes. Disconnecting or replacing the token removes the local destination and downloaded words. Your lists and schedules on Renshuu are unaffected.

## Novels in 0.6.2

Enable **Hold words in novels for dictionary lookup**. Hold the first character of a Japanese word or any letter in a space-delimited word. This uses the learning dictionary in place of the online hold gesture while enabled. Use the copy menu to copy a sentence in Hoshi, or tap the sentence in the native viewer. **Save word** keeps the spelling, reading, definition, sentence and title on this device. Return to the active learning profile in settings to copy or remove entries. Highlights match exact spellings.

## Recognition in 0.6.3

**Manga text recognition** can use an on-device engine, a configured remote engine, or existing Mokuro text. Scanning the whole chapter can load pages over the network. The generated OCR cache holds up to 1,000 pages per app profile. **Clear generated OCR cache** preserves saved Mokuro volumes, models and vocabulary.

## Reading manga

1. Enable **Tap recognized bubbles in manga** and install a dictionary.
2. Open a chapter. In reader settings under **Pages**, you can pause or resume scanning, see page and failure counts, or import Mokuro text.
3. Tap a word directly on the manga to highlight it and open a dictionary beside vertical text or above or below horizontal text when space allows. Tap the highlighted word again to close the popup. Hold recognized text for bubble actions. Use **Copy bubble** to copy all the text or **Save bubble image** to export a JPEG of the recognized area. **Save word** stores a text entry. Saved spellings tint matching regions when highlighting is on.

The overlay pauses while page translation is active. Incognito mode skips the recognition cache. Explicitly saved words and exported files persist. Generated OCR uses the chapter and page address, so sources that refresh addresses may need a new scan.

For EPUBs that supply ruby markup, learning mode shows the base spelling without inline reading annotations. Regular reading retains the original text. When a source supplies only flattened text, the app cannot separate readings from the base spelling.

## Scanning manga on iPhone and iPad

In **Settings → Language learning**, enable learning and **Tap recognized bubbles in manga**. Install a dictionary for word lookup. Reopen the chapter after changing these settings.

Apple Vision reads the page on the device. No separate model download is needed. Tap the manga text once for lookup. Character positions are estimated from the recognized lines, so hold the text and choose the word from the transcription if needed. A dictionary is optional for copying text. The Japanese profile prioritizes Japanese when the device supports it. Stylized lettering and vertical columns can be harder to recognize.

Text outlines start hidden. Enable **Show text outlines** in Language learning to see recognition boundaries. In **Reader settings → Pages**, **Hide OCR** hides the overlay and pauses automatic scanning. **OCR** restores it. With **Scan pages manually** enabled, **OCR** scans only the current page. Saved Mokuro text still loads automatically.

If recognition misses a line, open **Reader settings → Pages → Scan area**. Tap the center of a bubble for a close scan, or drag a rectangle around just the text. Tap **Cancel** to return to normal reading. The manual crop comes from the displayed page and is not added to the recognition cache.

The reader controls show scan status. Open **Pages** in reader settings for chapter progress, pause and resume, or a matching Mokuro file. If you want to scan a chapter again, clear the generated OCR cache in Language learning settings before reopening it.

## On-device Manga OCR for iOS 17 and later

1. In **Settings → Language learning → OCR engine**, choose **Manga OCR (on device)** and tap **Download Manga OCR models**. The download is about 126 MiB. Leave extra space for the compiled models. You can cancel the download and retry later. Completed files are reused.
2. Reopen the chapter after the download. The first scan compiles the models on the device. If you have saved Mokuro data, it still takes priority. To compare engines, use a page without imported text.
3. The detector finds text regions on the page. The recognizer reads each crop as Japanese. For a missed region, **Scan area** sends the selected crop straight to the recognizer on the device. Select a close crop containing text because this model can guess a transcription even on a blank image.

The download uses [Nemu’s Core ML models](https://huggingface.co/nemu-pm/nemu-ocr-coreml/tree/691285cc539f4662f785540efcc9a62d51a1095c) from Hugging Face. This pack combines the [ogkalu comic text detector](https://huggingface.co/ogkalu/comic-text-and-bubble-detector) with [Manga OCR](https://github.com/kha-white/manga-ocr) by Maciej Budyś. The pinned files include the [license and attribution notice](https://huggingface.co/nemu-pm/nemu-ocr-coreml/blob/691285cc539f4662f785540efcc9a62d51a1095c/NOTICE). The app checks each file’s size and SHA-256 before installation. The models are shared across profiles. **Remove Manga OCR models** deletes the pack and compiled copies. iOS can also reclaim this cache. Apple Vision remains available on older systems and runs if the pack is missing, a scan fails or the model finds no text.

The reader uses the same boundaries for tapping and highlighting. It looks for gaps in the printed text and falls back to equal spacing where boundaries are unclear. Short columns, overlapping artwork, and uneven text can still throw off the estimate.

## Reading with Mokuro

Select **Mokuro only** to read precomputed text without running OCR. Turn off border cropping so the boxes line up. Use a .mokuro file of up to 16 MiB and 10,000 pages in the same reading order as your images. The reader checks page counts, so verify the edition and page order yourself.

- **Local manga** — Choose both `Book.cbz` and `Book.mokuro` in **Add files**, or put the files together in the local manga folder. ZIP archives and names like `Book.cbz.mokuro` work too.
- **Manual import** — Open reader settings → **Pages** → **Import Mokuro for this chapter**. An exact page count applies immediately. For a longer volume, enter the first page of this chapter, counting from 1. For example, after two cover pages, choose 3 for the first chapter. Check the displayed range and save. For subsequent chapters, select the saved volume under **Pages** and enter each starting page.
- **Online lookup** — In **Settings → Language learning**, choose **Fill in mokuro.moe** or enter your own HTTPS base URL, then **Save and enable server lookup**. Only a source named Mokuro with chapter IDs in the form `series|volume` triggers this lookup. The server must serve `<base>/<series>/<volume>.mokuro` directly, with each path component URL-encoded. This sends series and volume names. If no matching text is found, your selected OCR engine determines whether images can be uploaded.

Saved mappings load before sidecars and online lookups. **Remove** under **Pages** forgets a volume for this title across all its chapters. A matching sidecar or enabled server can supply it again on reopening. Incognito skips saved volumes, automatic discovery and server lookup. Manual imports in incognito last only for the current reader session.

## Choosing an OCR engine

Open **Settings → Language learning → OCR engine**. Each learning profile has its own choice. Newly created profiles start with on-device recognition. Reopen the reader after changing engines. Imported Mokuro pages take precedence over automatic recognition. Reimport older files if the reader cannot find them after upgrading.

| Selection | How text is recognized | What the OCR provider receives |
| --- | --- | --- |
| Apple Vision on iOS or On-device models on desktop and Android | Local recognition, the default | Nothing |
| Google ML Kit (on device) | Bundled Japanese and Latin recognition on Android and physical iOS devices | SDK metrics only |
| Automatic | On-device recognition with optional Lens first | Images go to Google only if you enable Lens uploads |
| Google Lens | Google Lens without local fallback | Page images and manual selections go to Google |
| Hayai OCR | The local engine finds text regions. Your server reads each crop. Use manual selection when detection misses a region. | Text crops and manual selections go to your server |
| Manga OCR (on device) | Optional Japanese manga models on iOS 17 and later, with Apple Vision fallback | Model download only, no page images |
| Mokuro only | Reads matching imported data. Open reader settings → Pages to import it. | Optional server lookup sends series and volume names |

**Automatic** needs no key. On mobile it tries ML Kit first. When a page or selected area returns no text or recognition fails, Japanese profiles on iOS can use installed Manga OCR models, followed by Apple Vision. Android can fall back to downloaded local models for full pages. Desktop relies on the downloaded models for local page scans. A successful scan ends the search, even if it missed some bubbles.

ML Kit processes images on device. Google receives [SDK performance and usage metrics](https://developers.google.com/ml-kit/terms). The app includes the Japanese SDK, so you can select **Google ML Kit (on device)** without a separate model download. To compare engines, reopen the same chapter after changing the engine and try **Scan area** on the same speech bubble.

**Set up Google Lens** in Automatic lets you opt into trying Lens before on-device recognition. Existing profiles that already allowed Automatic uploads keep that setting. **Stop Lens uploads and keep saved key** returns Automatic to local scanning. Selecting Automatic again from another engine always starts locally, even if you saved a key earlier.

Lens uses an unofficial protocol and requires a key authorized for the Lens endpoint. A generic Google Cloud Vision key is not sufficient. On desktop and Android, download the local models for automatic Hayai crop detection.

For Hayai, enter an HTTPS server address and an optional bearer token. The client appends `/v1/ocr` when needed. It posts a JPEG in a multipart field named `image` and accepts a JSON `text` value or the first element of `texts`.

Selecting a remote engine opens a confirmation dialog. Choosing **Allow uploads and save** permits automatic uploads for nearby pages and, if enabled, the entire chapter. Keys are protected with the device secret store. If the device cannot protect a key, saving it fails. Switching engines retains your protected Lens key for this learning profile. Choose **Forget saved Lens key** to remove it. To stop uploads, select the local engine or **Mokuro only**. Incognito reading disables remote OCR and persistent recognition caching.
