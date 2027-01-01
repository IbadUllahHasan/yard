# Materials

`water.mat` is the material of lakes and the sea, `glow.mat` that of lamplight on the streets, `rain.mat` that of falling rain, `blur.mat` that of turning propellers, and `world.mat` that of everything else. In the light picture for slow phones, `pond.mat` takes the place of `water.mat`, and `plain.mat` that of `world.mat`. The app loads the compiled files, `app/src/main/assets/*.filamat`.

Compile them again after a change to any of them, and after a change of the Filament version in `app/build.gradle.kts`. A material only loads in the Filament version that compiled it.

1. Download the Filament release for your computer with the same version as in `app/build.gradle.kts`, from https://github.com/google/filament/releases, and unpack it.
2. From the top of this project, run its `matc`:

```bash
for name in world water glow rain blur plain pond; do
  matc -O -p mobile -a opengl -V skinning,dynamicLighting,ssr,stereo \
    -o app/src/main/assets/$name.filamat materials/$name.mat
done
```

`-V` leaves out effects that the app does not use, which keeps the file small.
