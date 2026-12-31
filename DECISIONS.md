# Decisions

## Picture axes stay, physics uses east/north/up

The camera, maps, and home point already use y up and ground x/z. Rewriting that would touch the renderer. The simulator keeps east, north, and up, and a thin adapter copies pose and velocity across. Yaw 0 looks along camera +z, which is north.

## Fixed step and 25 substeps

The integrator uses 2 ms. A 30 Hz frame needs about 17 steps, and the view model allows a 50 ms frame, so the cap is 25. A cap of 5 would drop most of a 30 Hz frame, and the 30 Hz and 120 Hz checks would not agree. Leftover time is discarded only when the cap is hit.

## Published speed is a hard cap

Cine's attitude lag otherwise coasts to about 7.2 m/s on a 6 m/s command. After the velocity update, a positioning mode scales horizontal ground speed back to `vmax`. `ATTI` has no horizontal cap.

## Hold commands skip the stick lag

Stick speed still lags by `tau_cmd`, and stick climb still lags by `tau_vz`. A position hold writes its velocity command immediately. An altitude hold uses a 0.05 s velocity lag.

## ATTI is not a remote switch position

`SpeedMode` remains Sport, Normal, and Cine, because that is all the stick frame can say. `PhysicsMode.ATTI` is selected in the settings. While it is selected, remote and HUD mode changes do not reload the preset.

## A flight starts and ends on the pad

A reset or a map change parks the drone on the pad with the motors off and a full battery. Take off rises to 1.2 m, as DJI's does. The left stick pushed up does the same, because the remote has no takeoff button. It has to rest in the middle first, so a stick still held from the last flight cannot start the next one. DJI's two-stick motor start is not offered.

The motors stop 0.7 s after a touchdown with the left stick held down, or 4 s after one without. That ends the flight. A new flight always starts from the pad, wherever the last one ended.

## The drone slows its own landing

Below about 4 m the allowed descent shrinks with height, down to 0.6 m/s, as DJI's landing protection does, so there is no such thing as a hard landing. In the last half meter a cushion of air takes up to 40% more off the descent, and holding height there takes less power. A landed drone does not slide or turn.

## Battery

A calm hover empties it in the 31 minutes DJI publishes for the Mini 2. Lift power grows with thrust to the power 1.5, and climbing and pushing against drag add to it. Full Sport speed gives roughly 18 minutes. The share of drag power that counts (half) is an assumption.

At 20% there is a warning. When the charge is only just enough to get home with 10% left, a 10 second countdown starts a return, unless the pilot chooses to fly on. When it is only just enough to come down, the drone lands where it is, and the pilot can only steer it sideways. It never falls out of the air.

## The menu pauses

Changing a setting at 16 m/s used to end in a wall. The app also pauses when it leaves the screen.

## The pilot name stays on the phone

There is no account. A login would need an online service and would add nothing for one person.

## Calm air never moves the drone

The simulator used to add random position error of the size DJI publishes for vision and GPS. The drone kept chasing it, up to 5 m off at 15 m high in Normal, which looked like wind with nothing to show for it. The error is gone. Only wind moves a hovering drone, and wind is always shown in the top bar.

## Wind is estimated, not integrated

The speed controller used to sum its error over time to cancel wind. The sum also grew while speeding up, and made the drone back up after a stop, by 2.9 m in Cine. The controller now measures the push that tilt and still-air drag do not explain, and leans against that. In the same way, a position hold starts from where the drone will come to rest, and stays latched through a gust until a stick moves.

## A hit ends the flight

The physics stop at the hit. The fall after it is only for the eye: the drone drops straight down, bounces once and lies on its side, and the summary comes up after about 1.5 s. The aircraft is a ball reaching from its middle to a prop tip, about 17 cm with the published sizes, so a changed diagonal or prop size changes what it clears.

## Return home goes over, not around

It climbs 2 m above the tallest thing within 1 m of the line home. Going around would need a route planner. If something is directly overhead, such as a tree, climbing would hit it, so Return home stops and says why.

## Filament 1.75.1, not the newest

Later versions ask for Android 37 to build against, which needs a newer Android build plugin than this project has. 1.75.1 is the last one that does not.

## Maps are made in code

There are no model files, so the install file stays small, and a house that is drawn is always the same house that is hit. The price is that everything is square to the map's axes, apart from trees and roofs.

## The far hills are scenery

They start about 500 m from the pad and cannot be hit. Nothing stops the drone from flying there. The hills, cliffs and shores of the Lake and Coast maps are closer, and those are real ground.

## What the drone can land on

Level tops at least 0.8 m wide each way, and ground of up to 35 degrees. Anything narrower, such as a fence, is a hit, and steeper ground tips the drone over. So does touching down at more than 4 m/s sideways. Water ends the flight. Pitched roofs are always a hit, because the drone would slide off.

## Gates cannot be hit

A miss costs time, which is enough. A frame that ended the race would make the narrow ones no fun. A straight flight from each gate to the next is clear of everything, and a test holds the maps to that.

## The race clock starts at takeoff

A countdown would need another screen and another rule for false starts. The clock runs in the simulator's time, so a slow phone does not lose the race.

## Sound is computed

There are no recordings, which saves download size and licences. It is off whenever the flight is paused or out of sight.

## Flight school is not a separate mode

A mission sits beside the gate race and precision landing, and uses the same flight, picture and end card. Lessons are all open, because someone who can fly should not have to prove it, and only the jobs need stars.

## A progress file instead of an account

Yard has no internet access. A file can go wherever the pilot keeps things, and loading one never lowers a result.

## Mirrors instead of ray tracing

Filament has no ray tracing, and phones that could do it are few. Lakes and the sea are level, so a second picture from below the surface is exact, and only maps with water pay for it. Glass mirrors one picture taken over the pad. That is wrong up close and looks right from a drone.

## Shadows that stand still are painted once

The maps are light. What made them slow was drawing them up to six times for one picture: four times for the shadows and once for the water. Nearly everything that throws a shadow never moves, so its shadow is painted when the map loads. One dot of it covers up to 80 cm, which looks soft, so better phones still draw sharp ones close to the camera.

## An even 30 before an uneven 45

A slow phone gets every second picture of the screen, always at the same distance in time. That looks smoother than more pictures that come unevenly, and it leaves time for shadows and the water's mirror.

## A second, light picture for slow phones

An Oppo A5s drew 10 pictures a second where a Galaxy S23 Ultra drew 60. Drawing fewer dots alone would have left it blurred and still slow. The light picture does several times less for each dot, so it can stay sharp. It has no button of its own: Auto goes there when a phone lags, tries the way back once, and then stays.

## A glow that nobody sees

On Battery, 3.0 showed static on a Galaxy S23 Ultra. Only there, and in the lowest steps of Auto, was the glow off, and then Filament finishes the picture on another path that reads back from the screen while it draws ([a similar report](https://github.com/google/filament/issues/7794)). So a glow too faint to see stays on. With it the static was gone on that phone.

## Rooms are drawn by the material

Behind each pane the material works out a box of a room along the line of sight. It costs no triangles, and the lights in it can come on at sunset.

## Automatic shots move the sticks

They could move the camera along a perfect line. Going through the sticks keeps the wind and the drone's own lag in the film, and a pilot can take over at any moment. It costs up to a meter of accuracy, so the path keeps two meters from everything.

## Trees sway but their obstacles do not

In the strongest wind a treetop moves by up to about 20 cm, about the drone's own radius.

## A gamepad does not lock the screen

The DJI remote takes over from the screen, because it repeats its sticks all the time and has its own mode switch. A gamepad only speaks when something moves, and it may lie on the table. So its sticks fly while they are pushed, and every button on the screen keeps working.

## Yard does not say "works" for what nobody has flown

A gamepad from a known maker "should work". The word "tested" waits for a report from a person who has flown with it.

## The remote's shutter is guessed, and the lesson checks it

The two button bytes of the DJI remote have bits that no maker has described. Others report the shutter on two of them, and Yard starts with that. A bit nobody has named counts as the return button. Yard once took any new bit for the shutter while the lesson asked for it. Then a curious press of the return button gave it the shutter's job, and the shutter did nothing. So now the same button has to answer three times in a row before Yard believes it. The shared report lists the bits it has seen.

## Everything has one place

The house button holds what belongs to the flight, and the settings hold only settings. The flying screen had a third way to start again, and the settings a fourth, and nobody knew which was which.

## People are bumped, not hit

A person is not an obstacle that ends a flight. The drone bounces off, they lean away and say something, and nobody is hurt. A simulator that lets people be hurt teaches the wrong thing, and one that ends the flight for it teaches nothing.

## The remote's return button stops first

On the real drone a short press brakes, and only holding it flies home. Yard does the same, and that is why the button cannot get another job for being held.

## Landing asks for a hold

One wrong tap must not end a flight, so both ways down fill a ring for most of a second. A question in the middle of the picture would cover what the pilot has to see.

## The moon is where the camera can see it

A real full moon stands high at midnight, but the drone's camera never looks above the horizon. So this one hangs low, and is twelve times as wide as the real one.

## Traffic runs on rails

Cars do not see the drone or each other. Their routes and starting times keep them apart, and that is the same on every phone and costs almost nothing.

## People cannot be hit

Flying into someone should not be part of a game, not even by accident. They step aside, and the pilot is told to give them room.

## The daily challenge has no server

Yard has no internet access, so there is no list of the best pilots. Everyone gets the same course from the date alone, and a shared picture does the comparing. Nothing stops somebody from changing the date.

## Only the quickest race is kept as a ghost

It is about 20 KB for each course, in the app's own folder. It is not part of the progress file, which is text that a person can read.

## The daily challenge ends with a landing

A race teaches speed. The hundred points at the end are for slowing down in time.

## The drone looks like a small folding one, without a maker's name

It has the proportions of the drone that Yard flies like, and is drawn 1.6 times as large so that it can be seen from behind. The shape is our own code, not a scan or a downloaded model, and it carries Yard's Y instead of a logo.
