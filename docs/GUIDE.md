# Guide

## Fly with a DJI RC-N1 remote

1. Turn the remote on. Leave the drone off.
2. Unplug the short clamp cable. That one is for the usual flying app.
3. Plug a USB-C data cable into the port on the bottom of the remote, between the sticks, and into your phone.
4. Open Yard, tap **I already fly** or **Start**, then tap **Not connected**. Allow USB access if Android asks.
5. Tap **Fly** and move a stick. The stick on the screen should move with it, and the line should say **Live**.

If it doesn't connect:

- Use a data cable. Some cables only charge.
- If Android only offers charging, add a USB-C OTG adapter on the phone side.
- If the line says **Slow**, the remote is still in control. The sticks on the screen take over after a second with no messages from the remote.

The phone does not charge from the remote.

## Controls

- **Left stick:** climb, descend and turn. **Right stick:** forward, back and sideways. Let go of both to hover.
- **Slider on the right edge:** tilts the camera.
- **Cine, Normal, Sport:** slow, medium and fast.
- **Return home:** climbs over anything in the way, flies back to the pad and lands.
- **Small map:** tap it to see the whole map from above. Tap again to fly on. The flight waits meanwhile.
- **House button:** pauses the flight. Keep flying, start again, change the map or go to the main menu.
- **Menu button:** pauses the flight and opens the settings.

**Light** in the menu switches between day and sunset. **Graphics** is on Auto, which drops the costly effects first when your phone gets slow. High keeps all of them, and Battery is the simplest picture.

You can land on flat roofs, decks and gentle slopes. Hitting anything solid, or the water, ends the flight.

## Photos and videos

The buttons above the right stick work like a real drone app.

- **Photo or Video**, then the round shutter button. What you save is the picture alone, without sticks, numbers or buttons. It goes into your phone's gallery, in the album Yard.
- **1×** zooms to 2× and 4×, and back.
- **Auto** films by itself in a free flight. Put a house, a tree or a spot on the ground in the middle of the picture, then pick **Circle**, **Pull away**, **Rocket** or **Spiral**. The drone checks first that nothing is in the way. Move a stick to take over.

Videos have no sound, like those of a real Mini 2. They wait while the menu is open, and end with the flight.

## Flight school

Pick **Flight school** under the map choice. The tutorial and the lessons are open from the start. Each lesson and job gives up to three stars:

1. for finishing it,
2. for finishing it in the time shown,
3. for flying it smoothly, or for landing in the middle of the pad. The list says which.

Stars open the jobs, from filming a house to finding a raft. Each flight sets its own map, wind and battery, and yours come back afterwards.

## Keep your progress

Stars and records are kept on your phone, and uninstalling Yard can delete them. In the menu, **Save to a file** makes a copy you can put anywhere. **Load a file** brings it back, also on another phone, and keeps the better result where the two differ.

## Build it yourself

You need JDK 17 or newer and Android SDK platform 35, with `ANDROID_HOME` pointing at the SDK.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The install file is `app/build/outputs/apk/debug/app-debug.apk`. It is signed with your own key, so uninstall the released Yard before you install it. Add `-PyardTrial` to get a separate app that installs beside it.
