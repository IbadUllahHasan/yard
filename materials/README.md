# Materials

`water.mat` is the material of lakes and the sea, and `world.mat` that of everything else. The app loads the compiled files, `app/src/main/assets/water.filamat` and `world.filamat`.

Compile them again after a change to either, and after a change of the Filament version in `app/build.gradle.kts`. A material only loads in the Filament version that compiled it.

1. Download the Filament release for your computer with the same version as in `app/build.gradle.kts`, from https://github.com/google/filament/releases, and unpack it.
2. From the top of this project, run its `matc`:

```bash
for name in world water; do
  matc -O -p mobile -a opengl -V skinning,dynamicLighting,ssr,stereo \
    -o app/src/main/assets/$name.filamat materials/$name.mat
done
```

`-V` leaves out effects that the app does not use, which keeps the file small.
