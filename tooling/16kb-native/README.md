# 16 KB page-size native rebuilds

GrapheneOS / Android 15+ devices with 16 KB pages reject APKs whose ELF
`LOAD` segments are still 4 KB-aligned (`align 2**12`).

Molly Maven artifacts `im.molly:argon2:13.1-1` and `im.molly:native-utils:1.0.0`
shipped 4 KB-aligned `.so` files. This tree rebuilds them with NDK r28
(`-Wl,-z,max-page-size=16384`) into `app/src/main/jniLibs/`.

Rebuild (requires NDK 28.0.13004108):

```sh
tooling/16kb-native/rebuild.sh
```
