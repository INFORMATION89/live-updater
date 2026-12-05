# Third-party components

Live Updater is distributed under Apache-2.0. These dependencies are managed by the pinned Gradle version catalog. Nothing is fetched by the Android app at runtime.

| Component and pin | Purpose | License and upstream |
| --- | --- | --- |
| Gradle 8.13 | Build wrapper and toolchain | Apache-2.0, [Gradle checksums](https://gradle.org/release-checksums/), [license](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE) |
| Android Gradle Plugin 8.13.2 | Android build, lint, packaging | Apache-2.0, [Android build tools](https://developer.android.com/build/releases/agp-8-13-0-release-notes) |
| Kotlin and Compose compiler 2.2.21 | Kotlin language, standard library and Compose compiler | Apache-2.0, [Kotlin license](https://github.com/JetBrains/kotlin/blob/v2.2.21/license/LICENSE.txt) |
| KSP 2.2.21-2.0.4 | Build-time Room processing | Apache-2.0, [KSP](https://github.com/google/ksp) |
| AndroidX Compose BOM 2025.10.00, Material3 1.4.0, Activity 1.11.0, Lifecycle 2.9.4 | Native Material 3 UI and lifecycle | Apache-2.0, [AndroidX](https://github.com/androidx/androidx), [BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping) |
| AndroidX Room 2.8.3, DataStore 1.1.7 | Local on-device database and preferences | Apache-2.0, [Room](https://developer.android.com/jetpack/androidx/releases/room), [DataStore](https://developer.android.com/jetpack/androidx/releases/datastore) |
| kotlinx.coroutines 1.10.2 | Serialized state and structured concurrency | Apache-2.0, [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) |
| JUnit 4.13.2 and Hamcrest Core 1.3 | Host-only tests | EPL-1.0 and BSD-3-Clause, [JUnit](https://github.com/junit-team/junit4), [Hamcrest](https://hamcrest.org/JavaHamcrest/) |
| Gson 2.14.0 | Host-only parsing of the checked-in test fixtures | Apache-2.0, [Gson](https://github.com/google/gson) |
| GitHub checkout v4.3.1, setup-java v4.8.0 and upload-artifact v4.6.2 | CI only, pinned by Git revision | MIT, [checkout](https://github.com/actions/checkout), [setup-java](https://github.com/actions/setup-java), [upload-artifact](https://github.com/actions/upload-artifact) |

The runtime dependency graph includes AndroidX Core, SavedState, ProfileInstaller, Startup, SQLite, Compose Foundation/UI and Kotlin support libraries under the same upstream terms. DataStore uses Okio 3.4.0, Apache-2.0, and AndroidX's protobuf support artifact. Protobuf is BSD-3-Clause. See [Okio](https://github.com/square/okio) and [Protobuf license](https://github.com/protocolbuffers/protobuf/blob/main/LICENSE). Build and test dependencies remain on the host. Upstream license and notice resources supplied by Android libraries are retained.

## Material Symbols

Copyright Google LLC. Official Android VectorDrawable exports downloaded 2026-12-04 from the [Google Fonts Material Symbols catalog](https://fonts.google.com/icons). Apache-2.0, with the [upstream license](https://github.com/google/material-design-icons/blob/master/LICENSE) also included in this repository as [LICENSE](LICENSE). Variant: Rounded, optical size 24, weight 400, grade 0. The CDN endpoint does not expose a revision. Geometry is unchanged. The AppCompat-only tint attribute was removed so Compose can apply theme tint and Android can use the existing white alpha mask for small notification icons.

- Fill 0 and 1: `home`, `history`, `settings`
- Fill 0: `apps`
- Fill 1: `battery_charging_full`, `sync`, `timer`, `notifications_active`

Source URL pattern: `https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsrounded/{symbol}/{default|fill1}/24px.xml`.
