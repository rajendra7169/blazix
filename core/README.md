# Core

The engine shared by all three apps, written once in Kotlin Multiplatform: the
video service client, downloads and data.

- Android and desktop use it as a normal Kotlin library.
- The iPhone app links it as the `BlazixCore` framework. iPhone builds need a
  Mac, so on Linux those targets are skipped.

```bash
./gradlew :core:assemble
```
