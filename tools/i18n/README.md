# Translating Reikai

Reikai looks every on-screen string up in a small dictionary, `app/src/main/assets/i18n/<tag>.json`
(`{"English text": "Translation"}`). Text with no entry is shown in English, so a language can be added
or grown a few strings at a time and nothing breaks.

* A `{}` in a key stands for a changing part: `"Version {}": "Versión {}"` matches "Version 1.1.0".
* Keys are the exact English text from the code. ALL-CAPS labels are matched to their normal-case entry automatically.
* `python3 tools/i18n/missing.py` shows coverage; `python3 tools/i18n/missing.py es` lists what Spanish still lacks.

## Adding a language

1. Create `app/src/main/assets/i18n/<tag>.json` (BCP-47 tag, e.g. `sv`, `pt-PT`, `th`).
2. Add a line to `AppLanguages.all` in `ui/I18n.kt` (tag, its own name, English name; `rtl = true` for right-to-left).
3. Add `<locale android:name="<tag>" />` to `res/xml/locales_config.xml` so Android 13+ lists it in system settings.

Right-to-left scripts need nothing else: the manifest already has `supportsRtl`, and the layout direction follows the language.
