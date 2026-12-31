# Language learning

Open **Settings → Language learning** and turn on **Enable language learning**. The new dictionary is available in **Word lookup** on this page. Reader features are opt-in.

## First lookup

1. Under **Dictionaries**, install **JMdict** or **JMdict + examples**. Choose one to avoid duplicate entries. Add **KANJIDIC** for individual kanji.
2. Under **Word lookup**, enter **食べさせられませんでした** and tap **Look up**. The Japanese profile tries the spelling you entered first, then possible base forms such as **食べる**.
3. Tap a word in a definition to look it up. **Back** returns to the previous result. You can change the gesture to long press, hover or Shift + click. Choose **Off** to select definition text instead.

The catalog downloads English-language [Yomitan editions](https://github.com/yomidevs/jmdict-yomitan) of [EDRDG dictionaries](https://www.edrdg.org/). See **Attribution** under an installed dictionary for its source information. Automatic checks are optional and run when the learning page opens. You can also check a catalog dictionary manually.

## Local dictionaries and profiles

Use **Import Yomitan ZIP** for version 3 term, kanji, frequency or pitch dictionaries. Each ZIP is installed separately. Cancellation during import rolls back the current dictionary. Replacing a dictionary with the same title preserves profile selections.

Existing 0.6.0 entries remain searchable. Reimport the original ZIP to add formatting, images and attribution that 0.6.0 did not retain. Banks can be up to 16 MiB each. The viewer supports native text styles, lists, cross-references and local images up to 4 MiB each. It does not load external dictionary images or run web code.

Each learning profile has its own enabled dictionaries, priority order, lookup preferences and optional history. **Rename active profile** preserves title assignments. Choose a library title to preview the assigned profile. **Exit preview** returns to the active profile.

Deleting a dictionary removes it from all learning profiles. SQLite reuses the space for future imports. **Reclaim unused space** shrinks the file and may require extra free space while it runs.

## Reading the results

- **Frequency** shows dictionary values. For sources that report numeric ranks, you can enable the arithmetic mean. Different source corpora may rank the same word differently.
- **Pitch accent** shows the supplied accent position. The line indicates high and low pitch. The final circle represents a following particle.
- **Popup layout** controls the width, position and color scheme. The e-ink option uses high contrast.
- **Pronunciation** starts off disabled. Choosing JapanesePod101 or a custom HTTPS audio endpoint allows **Listen** to request audio for a word. The provider receives the word or reading included in the URL. For a custom provider, use a direct audio URL with `{term}` and/or `{reading}` placeholders. Each value is URL encoded. Avoid credentials in the URL.

Dictionary searches and history stay on this device. The learning database is separate from the library backup. Keep your original ZIPs.

## Novels in 0.6.2

Enable **Hold words in novels for dictionary lookup**. Hold the first character of a Japanese word or any letter in a space-delimited word. This uses the learning dictionary in place of the online hold gesture while enabled. Tap the sentence to copy it. **Save word** keeps the spelling, reading, definition, sentence and title on this device. Return to the active learning profile in settings to copy or remove entries. Highlights match exact spellings.

## Recognition in 0.6.3

**Manga text recognition** can use an on-device engine, a configured remote engine, or existing Mokuro text. Scanning the whole chapter can load pages over the network. The generated OCR cache holds up to 1,000 pages per app profile. **Clear generated OCR cache** preserves saved Mokuro volumes, models and vocabulary.

## Reading manga

1. Enable **Tap recognized bubbles in manga** and install a dictionary.
2. Open a chapter. In reader settings under **Pages**, you can pause or resume scanning, see page and failure counts, or import Mokuro text.
3. Tap a word directly on the manga to highlight it and see definitions on the opposite side of the screen. Tap the highlighted word again to close the popup. Hold recognized text for bubble actions. Use **Copy bubble** to copy all the text or **Save bubble image** to export a JPEG of the recognized area. **Save word** stores a text entry. Saved spellings tint matching regions when highlighting is on.

The overlay pauses while page translation is active. Incognito mode skips the recognition cache. Explicitly saved words and exported files persist. Generated OCR uses the chapter and page address, so sources that refresh addresses may need a new scan.

For EPUBs that supply ruby markup, learning mode shows the base spelling without inline reading annotations. Regular reading retains the original text. When a source supplies only flattened text, the app cannot separate readings from the base spelling.

## Scanning manga on iPhone and iPad

In **Settings → Language learning**, enable learning and **Tap recognized bubbles in manga**. Install a dictionary for word lookup. Reopen the chapter after changing these settings.

Apple Vision reads the page on the device. No separate model download is needed. Tap the manga text once for lookup. Character positions are estimated from the recognized lines, so hold the text and choose the word from the transcription if needed. A dictionary is optional for copying text. The Japanese profile prioritizes Japanese when the device supports it. Stylized lettering and vertical columns can be harder to recognize.

Text outlines start hidden. Enable **Show text outlines** in Language learning to see recognition boundaries. **Hide OCR** hides the overlay and pauses automatic scanning. **OCR** restores it. With **Scan pages manually** enabled, **OCR** scans only the current page. Saved Mokuro text still loads automatically.

If recognition misses a line, show the reader controls and tap **Scan area**. Tap the center of a bubble for a close scan, or drag a rectangle around just the text. Tap **Cancel** to return to normal reading. The manual crop comes from the displayed page and is not added to the recognition cache.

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
| Automatic · Lens first | Google Lens, then local recognition when Lens fails or returns no text | Page images and manual selections go to Google |
| Google Lens | Google Lens without local fallback | Page images and manual selections go to Google |
| Hayai OCR | The local engine finds text regions. Your server reads each crop. Use manual selection when detection misses a region. | Text crops and manual selections go to your server |
| Manga OCR (on device) | Optional Japanese manga models on iOS 17 and later, with Apple Vision fallback | Model download only, no page images |
| Mokuro only | Reads matching imported data. Open reader settings → Pages to import it. | Optional server lookup sends series and volume names |

Lens uses an unofficial protocol and requires a key authorized for the Lens endpoint. A generic Google Cloud Vision key is not sufficient. Automatic uses the same credential. On desktop and Android, download the local models for fallback or automatic Hayai crop detection.

For Hayai, enter an HTTPS server address and an optional bearer token. The client appends `/v1/ocr` when needed. It posts a JPEG in a multipart field named `image` and accepts a JSON `text` value or the first element of `texts`.

Selecting a remote engine opens a confirmation dialog. Choosing **Allow uploads and save** permits automatic uploads for nearby pages and, if enabled, the entire chapter. Keys are protected with the device secret store. If the device cannot protect a key, saving it fails. To stop uploads, select the local engine or **Mokuro only**. Incognito reading disables remote OCR and persistent recognition caching.
