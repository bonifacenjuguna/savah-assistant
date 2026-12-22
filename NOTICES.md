# Third-party notices

Savah is built on the work of others. These are the components it directly includes, with their licences. Their own
transitive dependencies carry their own licences, mostly Apache 2.0. The full Apache License 2.0 text is in
[licenses/APACHE-2.0.txt](licenses/APACHE-2.0.txt).

Keep this list in step with `app/build.gradle.kts`: add or remove a row whenever a dependency changes.

## Included in the app

| Component | Version | Licence |
|---|---|---|
| Jetpack Compose (BOM), including UI, Material 3 and Material Icons Extended | 2024.09.00 | Apache 2.0 |
| AndroidX Core KTX and Core SplashScreen | 1.13.1 / 1.0.1 | Apache 2.0 |
| AndroidX Activity Compose | 1.9.2 | Apache 2.0 |
| AndroidX Lifecycle (runtime compose, viewmodel compose) | 2.8.6 | Apache 2.0 |
| AndroidX WorkManager | 2.9.1 | Apache 2.0 |
| AndroidX Biometric and Fragment KTX | 1.1.0 / 1.8.3 | Apache 2.0 |
| kotlinx.coroutines (Android) | 1.8.1 | Apache 2.0 |
| Kotlin standard library | with the Kotlin compiler | Apache 2.0 |
| Google ML Kit Text Recognition (bundled on-device model, Latin script) | 16.0.1 | Google ML Kit terms of service (not open source) |
| Shizuku API and provider (dev.rikka.shizuku) | 13.1.5 | MIT |
| Vosk speech recognition for Android (com.alphacephei) | 0.3.47 | Apache 2.0 |
| JNA, the bridge Vosk uses | 5.13.0 | Apache 2.0 (chosen from Apache 2.0 / LGPL 2.1) |
| SCOWL English word list (assets/words_en.txt) | 2011 | Permissive, see licenses/SCOWL-WORDS.txt |
| Mozilla Rhino, the JavaScript engine that runs scripts | 1.7.15 | Mozilla Public License 2.0 |
| Poppins Medium, the lettering of screen titles | Poppins Project Authors | SIL Open Font License 1.1 |

Mozilla Rhino is included unmodified, as a library. Its source is at https://github.com/mozilla/rhino and the Mozilla
Public License 2.0 is at https://www.mozilla.org/MPL/2.0/. The licence covers Rhino's own files only.

Poppins is copyright 2020 The Poppins Project Authors (https://github.com/itfoundry/Poppins) and is licensed under the
SIL Open Font License 1.1, which allows it to be bundled in apps. The licence text is at https://openfontlicense.org.

## Used only to build and test, not in the app

| Component | Licence |
|---|---|
| JUnit 4.13.2 | Eclipse Public License 1.0 |
| org.json 20240303 | Public domain |

## Savah's own work

The Savah source code, logo and design are private to their owner. See [LICENSE](LICENSE).
