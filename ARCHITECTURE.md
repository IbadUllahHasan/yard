# Architecture

The picture stays on the existing camera: y is up, and the ground is x/z. Flight physics lives in `yard.drone.app.physics` and uses east, north, and up. `DroneState.toCamera()` and `Simulator.adoptCamera` are the only axis conversion.

## Stick path

`StickFrame` still normalizes the remote. Right on a stick is right for the aircraft, on the remote and on screen, with nothing to configure. `Controls.command` is still the blend. `YardViewModel.frame` reads that blend, steps `Simulator`, and writes an `AircraftState` for the picture. Gimbal rate stays on `Aircraft.shape` and `Aircraft.GIMBAL_RATE_DEG`. The DUML codec, USB session, and stick parser are unchanged.

`RcLink` is the only type that talks to the USB manager. While Yard is on the screen it looks once a second, and `AutoConnect` decides whether to ask, open or rest. It lets go of the remote when Yard goes out of sight, so another app can have it. `PortProbe` asks every serial channel for the sticks. Each channel gets a connection of its own, because closing a channel closes its connection.

`ButtonWatch` turns the remote's button word into presses and releases, and `RemoteKeys` tells a press from a hold and one press of Fn from two. `ControllerDesk` knows which bits have been given a name, and an unnamed one counts as the return button. What a press then does is a `PadJob`, as on a gamepad, and `ControllerDesk` keeps the choice.

`RemoteGuide` is the lesson about the remote. It holds no pictures and no clock of its own, so a test can fly through it. `RemotePicture` draws the remote, and `RemoteGuideScreen` leaves a hole where the phone's glass is. The 3D picture under it is drawn into just that rectangle. Its little flight, `GuideFlight`, is not the simulator, so it cannot crash.

The view model says what the pilot should feel as a `Buzz`, and `Vibration` plays it as well as the phone's motor can.

`PadReader` is the only type that listens to Android's gamepad events. It hands a `Pad` with its axes, the axis values and the presses to the view model. `ControllerDesk` keeps the `PadSetup` for each model of pad, turns axis values into the same `Axes` the remote gives, and learns new buttons and sticks. In `Controls.choose` the remote comes first, then a gamepad with a stick pushed, then the screen. Presses that the flight does not take go on to Android, which moves through the menus with them. `ConnectPlan` leaves USB devices without a serial channel alone, so a gamepad on a cable stays with Android.

## Picture

`ScenePainter` draws the flight picture with [Filament](https://github.com/google/filament), and `FlightScene` puts it on a `SurfaceView` that lies under the Compose readouts. The settings slide over it, so neither its size nor the view changes. When the map or the light changes, `Veil` darkens the picture first, and the new one opens from there. The home arrow and the crosshair are still drawn by Compose, with `cameraPoint`. A test holds `cameraPoint` and the 3D camera to the same view.

A map is a `BuiltWorld`: flat pieces from `WorldBuilder`, and obstacles. `MapPicture` looks at the same pieces from straight above and paints the small map, the big one's cards and the shared score from them, so a map never differs from its picture. `meshParts` cuts the pieces into 100 m stretches, and longer ones far out, so that whatever is outside the picture is skipped. Cars, lamps, balconies and the like go into `small` and are only drawn from about 200 m. Water uses `materials/water.mat`, and everything else `materials/world.mat`. A `Finish` can name a `Pattern`, such as bricks or a window with a room behind it, which the material draws from the position alone. Nothing is loaded from picture or model files: the sky with its clouds comes from `Sky`, and maps and sky are worked out off the main thread.

The scene is right-handed, so its z is the map's z the other way around. `cameraAxes` and `meshParts` are the only places that turn it.

`Daylight` holds the sun, sky and lamps of a time of day. When a map or the light changes, `ScenePainter` takes one small picture all around the pad, and glass and paint mirror that. `WaterMirror` draws the scene a second time, from as far below the water as the camera is above it, and the water shows that picture where it lies. Except in the best picture it does so only every other frame. The water finds itself in the mirror with the matrix from when that was painted, so an older one still fits while the drone turns.

`StillShadows` paints the shadows of everything that stands still once, seen from the sun, when the map or the light changes. `world.mat` looks them up, so they cost almost nothing in a frame, and every phone has them. Shadows that are drawn anew in each frame are only added close to the camera, for cars and people, and only when `Sharpness.liveShadows` is on. That is why `world.mat` works out the sunlight itself, in `surfaceShading`. The drone has a round shadow of its own in there too.

The drone is `assets/drone.mesh`, which `DroneModel` unpacks. `DroneShape`, among the tests, draws it and darkens its corners, which takes seconds, so it is done ahead. `DroneMeshTest` says how to write the file again, and fails when the file and the shape differ. Above half of the speed in a hover, `ScenePainter` swaps the blades for `blurFaces`.

The light picture is for phones that cannot keep up otherwise. `Plain` holds its materials: light falls on the corners of a surface and not on each dot, bumps are looked up in `Grain`, and the colors go straight to the screen, with no finishing pass. So `plain.mat` does the haze and the tones itself, and `onScreen` does the same sums for the sky. `ScenePainter.dress` changes over between the two. The graphics chip smooths the edges, except while a video is recorded.

`WaterDrift` and `RainFall` add up how far the wind has carried the ripples and the rain. The materials get that sum and never a wind times a clock, because then each gust would move all of the water at once.

`Graphics` is Auto, Battery or High. `AutoSharpness` watches for late frames in Auto and in High, and goes down a list of `Sharpness` steps, each less work than the one before. The later ones draw an even 30 pictures a second, and the last ones are the light picture. It tries the way back up when the picture has been smooth for a while, and `FlightScene` keeps the step for the next start. `FlightScene` never draws more than 1080 lines, and the screen makes them fit.

`PictureStarts` counts starts whose picture never showed up, because nothing can catch a graphics driver that takes the app down with it. After one, `FlightScene` begins with the lightest picture, and after two Yard opens without it. `CrashNote` keeps the reason of a crash for the next start, and `ClosedLastTime` offers to share it.

`SpeedRun` is the speed test in the settings. It flies over two maps in four fixed pictures, counts frames, and leaves out the ones that would be far too slow.

`Air` is a `Daylight` with a `Weather` over it. Rain is one mesh of streaks in a box that travels with the camera (`rain.mat`), and the pools of light under street lamps and in front of cars only add to what is below them (`glow.mat`).

## What moves

A `Mover` follows a `Route`, a closed line with round corners, and where it is depends only on the clock. So nothing has to be simulated, nothing can get stuck, and a test can check for a whole lap that nobody runs into the map or each other. `Life` hands the drone's surroundings to the picture as `Pose`s and to the simulator as moving obstacles. `Crowd` draws all copies of a model from the same triangles.

## Photos and videos

`CameraWork` listens to the shutter in the view model. A photo is the last picture drawn once more at about 4K into a texture (`ScenePainter.still`). For a video, `FlightScene` copies every second picture onto the surface of a `MediaRecorder`. The readouts are Compose and lie over the surface, so neither ever has them in it. `CameraRoll` puts the files in the gallery.

An automatic shot is a `ShotPath` that is worked out and checked for obstacles before it starts, and a `ShotPilot` that follows it by moving the sticks, as Return home does.

## Physics

`Simulator` integrates at a fixed 2 ms. `PhysicsParams` holds one preset (`Sport`, `Normal`, `Cine`, or `ATTI`). `StickFeel` and `Wind` adjust it. `ParamCatalog` lists every number with its unit and where it came from. The core has no `android.*` imports.

`ATTI` is a physics preset. The remote Sport/Normal/Cine switch updates that preset only when the preset is not `ATTI`, so a button frame cannot clear `ATTI`.

## A flight

`YardViewModel.screen` is the welcome screen, the map choice or the flight. Only the flight steps the simulator, and not while the menu is open. Behind the other two, `tourView` moves the camera around the pad.

`aircraft` is where the drone is, and `eye` is where the picture is taken from. They differ after a hit, when `CrashFall` moves the camera, and in the view from behind, which `ChaseCamera` works out. Everything drawn over the picture is placed with `eye`.

`Stage` says who has the sticks. `PARKED` lets nobody. `TAKING_OFF` and `LANDING` belong to `PadPilot`, and in `FLYING` the pilot has them, or `HomePilot` during a return. `CRASHED` is the fall after a hit. All of them move the drone with sticks, as a pilot would. `keepGoing` goes from a landing back to `PARKED` on the same spot. `Battery` and `FlightLog` read the drone's state after each step. When the motors stop, or something is hit, `FlightSummary` is what the end card shows. The pilot name and the longest landed flight are kept in the `yard` preferences.

The remote repeats its return button's state many times a second, so the view model acts only when it changes.

`Activity` is a free flight, a gate race, precision landing or the daily challenge. `GateRace` and `LandingRun` keep count, and `courseOf` has the gates and targets of each map. `FlightScene` holds each of them twice, as the next one and as a later one, and swaps them as the pilot gets on.

`Activity.SCHOOL` is the flight school. A `Mission` is a map, a wind, a battery charge and a list of `Step`s. `LessonRun` watches the drone and moves on from step to step, and `LessonResult` turns the finished flight into stars. The number of stars decides which jobs are open. The bot in `SchoolTest` flies every mission to three stars.

An emergency is a mission with `troubles`: while such a step lasts, the view model takes the sticks away, blows harder, empties the battery or flies with the `ATTI` preset.

`Daily` works out everything about a day from its date. Its gates are random spots that are kept only when `Clearance` finds a straight and free way from the last one, and a test does that for 400 days. `TrackRecorder` writes a race down ten times a second, `TrackShelf` keeps the quickest one of each course in the app's folder, and `ghostFor` says where it was at this moment.

`BigMap` is the same scene seen from straight above by `viewFromAbove`, with the pins and the drone drawn over it by `onMap`. The flight is paused under it.

`Progress` writes stars and records to a text file the pilot picks, and merges such a file back.

`FlightSound` carries what the flight sounds like to the thread that plays it. `Synth` turns that into samples, and only `playFlight` touches Android.

`TiltSlider` sets the same camera angle that the remote's wheel turns.

## Settings

`SettingsMenu` lies over the flight and has a page for each `SideTab`: the world, flying, the controls and the app. What belongs to the flight itself, such as starting again, is only behind the house button, in `HomeMenu`. Choices are stored by name in the `yard` preferences. Before 1.4 every number had a slider, and values saved from those are deleted at launch.

Return-to-home is not part of the physics step. The view model asks `HomePilot` for stick positions each frame. `HomePilot` slows the approach so the aircraft can stop over the pad, then descends when it is close and slow. `ReturnPath` runs first. When a house, tree or pole is on the straight line to the pad, it stops the aircraft and climbs over, and `HomePilot` gets the sticks once the line is clear.

## Ground

`Terrain` gives the height of the land and the level of the water. Homes and City are `FlatLand`. Lake and Coast each fill a `HeightField` from a formula, and `addTerrain` draws the same triangles that the simulator stands on. The pad is at height 0 everywhere. `DroneState.floor` is whatever is right below: the land, or a roof or deck from the obstacle list.

## Collisions

`WorldBuilder` records an `Obstacle` for each house, tree, pole, car and so on as it draws it, so the picture and the solid shapes come from the same numbers. The pad is drawn but is not an obstacle. The view model hands the map's list to `Simulator`, which checks it every 2 ms step. `ObstacleGrid` narrows that check to the few obstacles nearby. A hit sets `Simulator.crash`, which ends the flight, and the aircraft stays put until a new one.
