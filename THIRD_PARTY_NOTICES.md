# Third-party notices

GlassMate depends on the following open-source projects. They are fetched by
Gradle and are not vendored in this repository unless noted otherwise.

| Project | Use | License |
| --- | --- | --- |
| Android Gradle Plugin and AndroidX | Android build and application APIs | Apache License 2.0 |
| Jetpack Compose and Material Components | Phone user interface | Apache License 2.0 |
| Kotlin and kotlinx.coroutines | Language runtime and concurrency | Apache License 2.0 |
| Gson | JSON protocol encoding | Apache License 2.0 |
| OkHttp | HTTP transfers | Apache License 2.0 |
| JUnit 4 | Unit tests | Eclipse Public License 1.0 |
| Gradle Wrapper | Reproducible build launcher | Apache License 2.0 |

The exact versions used by a build are declared in the Gradle build files and
can be inspected with `./gradlew dependencies`.

## Yandex Music API interoperability

The Yandex Music integration follows the public, reverse-engineered API and OAuth device
flow documented by the MIT-licensed
[`MarshalX/yandex-music-api`](https://github.com/MarshalX/yandex-music-api) project. The
community OAuth client identifies the Yandex Music application and is not a GlassMate user
credential. GlassMate is not affiliated with or endorsed by Yandex.

## Google Glass API signatures

The `glass-gdk-stubs` module contains independently authored, compile-only API
signatures for the small subset of Google Glass classes used by GlassMate. It
contains no Google Glass implementation and is not packaged into the Glass APK.
At runtime those classes are supplied by Google Glass Explorer Edition.

Google Glass and Android are trademarks of Google LLC. This project is not
affiliated with or endorsed by Google.
