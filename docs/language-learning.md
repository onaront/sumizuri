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

**Manga text recognition** uses the same optional model pack as page translation. The learning reader runs recognition locally. Scanning the whole chapter can load pages over the network. The cache holds up to 1,000 pages per app profile, including imported pages. **Clear recognized text and Mokuro imports** leaves the models and your saved vocabulary in place.

## Manga in 0.6.4

1. Enable **Tap recognized bubbles in manga** and install a dictionary. Download the shared page models or bring a matching Mokuro file.
2. Open a chapter. In the reader settings under **Pages**, you can pause or resume scanning, see the page and failure counts, or import a single Mokuro file up to 16 MiB. For imports, turn off border cropping and check that the pages are in exactly the same order. Import replaces recognition for that chapter. Page count is checked automatically.
3. Tap an outlined region, then tap a word to look it up. Use **Copy bubble** to copy all the text or **Save bubble image** to export a JPEG of the recognized area. **Save word** stores a text entry. Saved spellings tint matching regions when highlighting is on.

The overlay pauses while page translation is active. Incognito mode skips the recognition cache. Explicitly saved words and exported files persist. The cache uses the chapter and page address, so sources that refresh addresses may need a new scan or import.

For EPUBs that supply ruby markup, learning mode shows the base spelling without inline reading annotations. Regular reading retains the original text. When a source supplies only flattened text, the app cannot separate readings from the base spelling.

## Scanning manga on iPhone and iPad

In **Settings → Language learning**, enable learning and **Tap recognized bubbles in manga**. Install a dictionary for word lookup. Reopen the chapter after changing these settings.

Apple Vision reads the page on the device. No separate model download is needed. Tap outlined text, then tap a word in the recognized text. A dictionary is optional for copying text. The Japanese profile prioritizes Japanese when the device supports it. Stylized lettering and vertical columns can be harder to recognize.

If an outline is missing, show the reader controls and tap **OCR**. Tap the center of a bubble for a close scan, or drag a rectangle around just the text. Tap **Cancel** to return to normal reading. The manual crop comes from the displayed page and is not added to the recognition cache.

The reader controls show scan status. Open **Pages** in reader settings for chapter progress, pause and resume, or a matching Mokuro file. If you want to scan a chapter again, clear recognized text in Language learning settings before reopening it. Clearing the cache also removes Mokuro imports.
