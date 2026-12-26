# Third-party notices

The source code of this project is MIT licensed (see [LICENSE](LICENSE)).
The bundled word lists are not: they are derived from third-party data and
keep their own terms, described below.

## Dutch word list (`assets/words_nl.txt`)

Derived from **FrequencyWords** by Hermit Dave:
<https://github.com/hermitdave/FrequencyWords>
(file `content/2016/nl/nl_50k.txt`, built from the OpenSubtitles corpus).

Upstream licensing: MIT for the code, **Creative Commons
Attribution-ShareAlike 4.0 International (CC BY-SA 4.0) for the content**,
which includes the word lists:
<https://creativecommons.org/licenses/by-sa/4.0/>

Changes made here: the list was filtered (profanity, names, malformed
tokens removed), truncated to the most frequent ~12,000 words, stripped of
frequency counts, and extended with a small set of everyday/tech words.
Because the result is an adaptation of CC BY-SA 4.0 content, this derived
Dutch list is shared under the same CC BY-SA 4.0 license, with attribution
to Hermit Dave / FrequencyWords and the OpenSubtitles corpus.

## English word list (`assets/words_en.txt`)

Derived from **google-10000-english** by first20hours (Josh Kaufman):
<https://github.com/first20hours/google-10000-english>
(file `google-10000-english-usa-no-swears.txt`).

This list is **not plain MIT**. Per the upstream `LICENSE.md`, the data is
derived from the *Google Web Trillion Word Corpus* (Thorsten Brants and
Alex Franz), distributed by the Linguistic Data Consortium (LDC). Upstream
states that educational and personal/research use is permitted under the
LDC license, Peter Norvig's MIT license for his contributions, and US fair
use doctrine, and that commercial use is not recommended without licensing
the data from the LDC.

Changes made here: filtered, truncated to ~9,900 words, and extended with a
small set of everyday/tech words. If you want to use this app or its
English list commercially, check the upstream `LICENSE.md` and the LDC
terms first.

## Theme color palettes

The 23 bundled color palettes are derived from the Omarchy themes as
shipped in Omalauncher (<https://github.com/SimonSchubert/omalauncher>),
used under the MIT license with this attribution.
