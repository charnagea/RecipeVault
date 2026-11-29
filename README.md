# Recipe Vault

Personal Android app: give it a recipe link and it keeps only the ingredients and steps, in order.

- **Paste a link** or use **Share → Recipe Vault** from the browser.
- **Extraction:** schema.org JSON-LD → microdata → common recipe plugins (WPRM, Tasty, Mediavine) → a heading-based fallback for blogs ("Ingrediente", "Mod de preparare").
- **Translation:** Romanian (or any other ML Kit language) → English, on-device with Google ML Kit. The ~30 MB language model downloads once on first use; no API key.
- **Units:** grams/kg/oz → US cups using an ingredient density table; ml/l → cups. Small amounts become tbsp/tsp. The original amount stays in brackets, e.g. `1 ⅔ cups flour (200 g)`. Ingredients without a sensible volume (meat, vegetables) keep their weight.
- **Cooking mode:** tick off ingredients, tap steps as you finish them, screen stays on. "Original" chip shows the untouched text.

## Build

GitHub Actions runs the unit tests and builds the APK on every push to `main`.
Download `RecipeVault.apk` from the latest release (or the run's artifact).

Code layout: `core/` (pure Kotlin: extractor, parser, converter, all unit-tested), `importer/` (download + ML Kit), `data/` (Room), `ui/` (Compose).
