# Guide

## Fly with a DJI RC-N1 remote

1. Turn the remote on. Leave the drone off.
2. Unplug the short clamp cable. That one is for the usual flying app.
3. Plug a USB-C data cable into the port on the bottom of the remote, between the sticks, and into your phone.
4. Open Yard. It looks for the remote by itself, as long as it is on the screen. Allow USB access if Android asks.
5. Tap **Fly** and move a stick. The stick on the screen should move with it, and the line should say **Live**.

If it doesn't connect:

- Use a data cable. Some cables only charge. Turn it around, or try another one.
- If Android only offers charging, add a USB-C OTG adapter on the phone side. If the phone shows a notification about USB, open it and let the phone control the USB.
- Close DJI Fly and other flying apps, then plug the remote in again.
- Open **Set up and test**. It says whether your phone sees the remote, and **Share the report** adds the details that help to find the fault.
- If the line says **Slow**, the remote is still in control. The sticks on the screen take over after a second with no messages from the remote.

The phone does not charge from the remote.

The RC-N2 and RC-N3 should work the same way, but nobody has tried them yet.

## Fly with a gamepad

Connect the gamepad in your phone's Bluetooth settings, or with a cable. Yard finds it by itself, and its name shows at the top left of the flight.

| Xbox | PlayStation | In Yard |
| :--- | :--- | :--- |
| Left stick | Left stick | Climb, descend and turn |
| Right stick | Right stick | Forward, back and sideways |
| Triggers | L2 and R2 | Tilt the camera down and up |
| A | Cross | Take off, or return home |
| B | Circle | Open the big map |
| X | Square | Zoom |
| Y | Triangle | See the drone from behind, or fly from its camera |
| Left bumper | L1 | Switch between photo and video |
| Right bumper | R1 | Take a photo, or start and stop a video |
| Cross left and right | Cross left and right | Slower and faster flight mode |
| Cross up | Cross up | Point the camera straight ahead, or straight down |
| Cross down | Cross down | Land here, or stop landing |
| Menu | Options | Pause and menu |
| View | Create | Settings |

In the menus, move with the cross and pick with A. The sticks on the screen work too while the gamepad's sticks rest.

**Set up and test**, on the screen where you choose a flight and in the settings, shows whether each stick and button arrives. There you can also choose what each button does, and which stick flies which way. Remotes for model planes that show up as a gamepad work the same way.

**Share the report** sends the name of the controller, your phone's model and what worked, through whichever app you pick. Yard sends nothing by itself.

## Controls

- **Left stick:** climb, descend and turn. **Right stick:** forward, back and sideways. Let go of both to hover.
- **Slider on the right edge:** tilts the camera.
- **Cine, Normal, Sport:** slow, medium and fast.
- **Take off and Land:** one button at the top left. In the air, tap it and hold one of the two for a moment. **Land here** goes straight down, and the right stick still moves the spot. **Return home** climbs over anything in the way, flies back to the pad and lands. The same button stops either of them. So does pushing the left stick up while the drone lands.
- **Small map:** shows what is around the drone, with north up. The higher you fly, the more it shows. Tap it to see the whole map from above, or the part with the gates and targets in a challenge. Tap again to fly on. The flight waits meanwhile.
- **House button:** pauses the flight. Keep flying, start again, change the map or go to the main menu.
- **Menu button:** pauses the flight and opens the settings over the picture. Tap beside them to close them.

After a landing, **Keep flying** takes off again from where you are, with the battery that is left. If that is too little, it gives you a new one. Pushing the left stick up does the same.

## Settings

The settings have four tabs:

- **World:** light, weather and wind.
- **Flying:** how the sticks feel, the view, and ATTI mode, which flies without GPS.
- **Controls:** the controller, the size of the sticks on the screen, and vibration.
- **App:** graphics, sound, units, your progress, and what is new.

**Vibration** switches off what you feel when you crash, land, press a button, or run low on battery.

**Graphics** is on Auto, which finds the best picture that your phone can keep smooth, and remembers it. A slow phone gets a lighter picture that stays sharp. High starts with everything on and only eases off when your phone struggles. Battery saves power with a simpler picture. **Test this phone's speed** flies by itself for a minute and shows how fast your phone is.

If Yard ever closes by itself, it says so at the next start. **Share the reason** sends what went wrong to an app you choose. Yard sends nothing by itself.

You can land on flat roofs, decks and gentle slopes. Hitting anything solid, a moving car or the water ends the flight. People step aside, and Yard tells you when you get too close. If you bump into someone, the drone bounces off, nobody is hurt, and they say what they think of it.

## Photos and videos

The buttons above the right stick work like a real drone app.

- **Photo or Video**, then the round shutter button. What you save is the picture alone, without sticks, numbers or buttons. It goes into your phone's gallery, in the album Yard.
- **1×** zooms to 2× and 4×, and back.
- **Auto** films by itself in a free flight. Put a house, a tree or a spot on the ground in the middle of the picture, then pick **Circle**, **Pull away**, **Rocket** or **Spiral**. The drone checks first that nothing is in the way. Move a stick to take over.

Videos have no sound, like those of a real Mini 2. They wait while the menu is open, and end with the flight.

## Daily challenge

Pick **Daily**. Every day has its own map, light, weather, wind and course: eight gates, and then a landing on the pad. It is the same for everyone, because the app works it out from the date.

A quick time through the gates is worth 900 points, and a quicker one more. The landing adds up to 100. Fly as often as you like, and your best score of the day counts. **Share** makes a picture of your score for any app on your phone.

## Race yourself

In a gate race and in the daily challenge, your best run flies along as a blue drone. After each gate you see how many seconds you are ahead (−) or behind (+). **Your best race** in the settings hides it.

## Flight school

Pick **Flight school** under the map choice. The tutorial and the lessons are open from the start. Each lesson and job gives up to three stars:

1. for finishing it,
2. for finishing it in the time shown,
3. for flying it smoothly, or for landing in the middle of the pad. The list says which.

Three stars open the **emergencies**: a lost signal, a sudden gust, a battery fault, and flying without GPS. More stars open the jobs, from filming a house to finding a raft. Each flight sets its own map, wind and battery, and yours come back afterwards.

## Keep your progress

Stars and records are kept on your phone, and uninstalling Yard can delete them. In the settings, under **App**, **Save to a file** makes a copy you can put anywhere. **Load a file** brings it back, also on another phone, and keeps the better result where the two differ.

## Build it yourself

You need JDK 17 or newer and Android SDK platform 35, with `ANDROID_HOME` pointing at the SDK.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The install file is `app/build/outputs/apk/debug/app-debug.apk`. It is signed with your own key, so uninstall the released Yard before you install it. Add `-PyardTrial` to get a separate app that installs beside it.
