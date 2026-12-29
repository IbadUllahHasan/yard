# Materials

`world.mat` is the source of the one material that every map is drawn with. The app loads the compiled file, `app/src/main/assets/world.filamat`.

Compile it again after a change to `world.mat`, and after a change of the Filament version in `app/build.gradle.kts`. A material only loads in the Filament version that compiled it.

1. Download the Filament release for your computer with the same version as in `app/build.gradle.kts`, from https://github.com/google/filament/releases, and unpack it.
2. From the top of this project, run its `matc`:

```bash
matc -O -p mobile -a opengl -V skinning,vsm,dynamicLighting,ssr,stereo \
  -o app/src/main/assets/world.filamat materials/world.mat
```

`-V` leaves out effects that the app does not use, which keeps the file small.
