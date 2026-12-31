# FlightLoop

An Android app that texts your family as your flight progresses. Open it on the day and it picks up
your flight from the phone's calendar, or enter a flight number yourself.
FlightLoop sends SMS updates from your own phone number: flight details, delays, gate changes,
departure, landing and leaving the airport. "At gate" and "Boarded" are one tap in the app or
from the notification.

## How it works

- Flight status comes from [AirLabs](https://airlabs.co).
  The phone checks the flight on a timer that tightens as departure nears.
- Texts are sent by the phone itself, so there is no server and no monthly service fee.
- Each person on the list has their own switch, so someone can be skipped for a while (when they
  are abroad, say) without being deleted.
- By default each person gets a separate text. With "Send as one group text (MMS)" switched on in
  Settings, two or more people are put in one conversation instead. A group text needs mobile
  data; if it fails, separate texts are sent in its place. On the sender's own phone, the
  messaging app may show a group text twice or marked "Not sent" even though the carrier
  accepted it.
- The phone is offline in the air. The departed text is missed if the phone is already offline
  when the flight leaves, and the landing text goes out when the phone reconnects, with the real
  landing time in it.
- Reaching and leaving an airport are detected from the phone's location, within about 2.5 km of
  the airport. Both can be switched off in Settings.

Flow charts of the texts and of each check are in [docs/DESIGN.md](docs/DESIGN.md). What changed
in each version is listed in [CHANGELOG.md](CHANGELOG.md).

## What gets texted

Every kind of text has its own switch in Settings, and all are on to begin with. Each text starts
with the time it was made, by the phone's clock, such as "[14:05:32]".

| Text | Sent when |
|---|---|
| Flight details | About 2 hours before departure (straight away if the flight is added later than that, or if it is cancelled) |
| Delay, gate change, cancellation | The airline's data changes |
| At the airport | The phone comes near the departure airport |
| At the gate, Boarded | You tap the button in the app or the notification |
| Departed | The airline reports the departure (pushback or take-off, whichever comes first) |
| Landed | The flight has landed; names the arrival city or airport |
| Left the airport | The phone moves away from the arrival airport within three hours of landing |

"Left the airport" is skipped when another tracked flight leaves the same airport within 12
hours, because that is a connection; the texts above then run for that flight instead.

## The screens

The app opens on a short screen with the Aviamitech logo (about three seconds, or tap to skip).
The main page, Settings and that screen share one light blue colour. Each flight's card shows:

- the flight number and date, with a coloured badge for its state: On time, Delayed 40 min,
  Early, Left the gate, In the air, Landed, Arrived, Cancelled or Diverted;
- the two airports like a boarding pass, with the departure and arrival times, gates, and
  baggage claim once landed. Actual times replace the planned ones as they become known, and a
  moved departure also shows "was 2:30 PM";
- a greeting line under them: "Have a safe trip!" once the flight is added, "Have a safe flight!"
  after it departs, and "Welcome to <city>! Hope you enjoyed the trip." after it lands. These are
  shown in the app only and are never texted;
- a line of dots for the stages (Flight, At gate, Boarded, Departed, Landed, Left airport). A
  dot turns solid with a tick as each text goes out, and the line fills in behind it;
- "At gate" and "Boarded" buttons while they can be tapped;
- the texts themselves, folded to one line such as "3 texts sent". Tap it to see them all. A text
  that failed stays in view even when folded.

The card is greyed out once the flight has landed. Removing a flight also clears its texts from
the app. Texts sent with "Send a test text" are listed separately and have their own Clear
button.

## Keeping it running

The app does not need to stay open. Leaving it, locking the phone or swiping it away from the
recent apps all leave tracking in place. A Force stop from the phone's Settings does stop it,
until the app is opened again. From about six hours before departure a notification stays on
the phone while a flight is being followed.

## Set up on a phone

1. Add `AIRLABS_API_KEY=your-key` to `local.properties` and build. The key is built into the APK,
   so there is nothing to type on the phone, and the APK should not be shared.
2. Install the APK on the phone: see [Load it onto a phone](#load-it-onto-a-phone) below. Build
   `app-debug.apk` with `gradlew.bat assembleDebug`, or the signed `app-release.apk`.
3. Add the people to text, from your contacts or by typing a number, then use "Send a test text".
   No contacts permission is needed: Android's own picker hands over just the number chosen.
4. Work through the "Finish setup" card on the home screen: SMS, notifications, calendar,
   background running and location.
5. Open the app on the day of the flight: today's flights in your own calendar are added by
   themselves. To add one by hand, or ahead of time, tap "Add flight". Choose the airline from the list and type just the number (Delta and 1006
   looks up DL1006), or choose "Other airline" and type the full number. The airline list starts with
   United, American, Delta and Southwest, then opens by country: United States, India and Other
   countries. AirLabs lists flights
   about 10 hours before departure; earlier ones are saved and picked up automatically.
   Or tap "From calendar" on the main page (or "Find in my calendar" inside Add flight) to pick
   from the flights in the phone's calendar (Gmail adds them from booking emails as
   "Flight to Denver (UA 486)"); the first time, allow the Calendar
   permission. Flights already added are not listed again.

On recent Android versions a sideloaded app may be refused the SMS permission. If that happens,
open the app's App info page, tap the three-dot menu and choose "Allow restricted settings".

## Build

Requires JDK 17 or newer and the Android SDK (platform 37.2, build-tools 36.0.0). Point
`local.properties` at the SDK with `sdk.dir=...`.

```
gradlew.bat testDebugUnitTest    # run the unit tests
gradlew.bat assembleDebug        # APK for testing: app\build\outputs\apk\debug\app-debug.apk
gradlew.bat assembleRelease      # signed APK to share: app\build\outputs\apk\release\app-release.apk
```

The release APK is signed when `local.properties` has `RELEASE_STORE_PASSWORD=...` and the key
file `flightloop-release.jks` is in the project folder; otherwise it comes out unsigned and
cannot be installed. Keep a copy of the key file and its password somewhere safe: an update can
only be installed over the app if it is signed with the same key. A release build cannot be
installed over a debug build, or the other way round, without uninstalling first.

Debug builds also trust CA certificates installed on the device, so they work in an emulator on a
network that inspects HTTPS. Release builds trust only the system certificates.

Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts` for every release (a
phone refuses an update whose `versionCode` is not higher), and add the change to
[CHANGELOG.md](CHANGELOG.md).

## Load it onto a phone

Either over a USB cable from the PC, or by sending the APK file to the phone.

### Over USB

1. On the phone, turn on Developer options (Settings, About phone, Software information, then tap
   "Build number" seven times). In Developer options, turn on **USB debugging**. On Samsung
   phones, also turn off Auto Blocker (Settings, Security and privacy), which blocks USB
   debugging.
2. Connect the phone, unlock it, and choose **File transfer** in the USB notification. Accept
   "Allow USB debugging?" and tick "Always allow".
3. In a terminal, from the project folder, check that the phone is listed, then install:

```
%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe devices
%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\release\app-release.apk
```

`-r` replaces the installed copy and keeps its people, flights and settings. If `devices` shows
nothing, unplug and reconnect, try another USB port or cable (some cables only charge), and check
the two phone settings above. If the install says the signatures do not match, the phone has a
build signed with a different key (for example a debug build): uninstall FlightLoop on the phone
first, which loses its saved data.

### By file

Send `app-release.apk` to the phone (Dropbox, email, a cable copy) and open it there. Allow
installs from that source when asked. An APK installed this way is updated the same way, as long
as it is signed with the same key.

## Code layout

| Folder | Contents |
|---|---|
| `logic/` | Event detection, message wording, check schedule, text queue rules, and the card's badge and summary lines. Plain Kotlin, unit tested. |
| `api/` | AirLabs client and JSON parsing. The FlightAware AeroAPI client is kept but not used. |
| `tracking/` | Background service, alarms, location check, and the `Tracker` that ties it together. |
| `sms/` | Sending texts and recording delivery results. |
| `ui/` | Opening, Home and Settings screens (Jetpack Compose). |
| `data/` | App state, saved as one private JSON file. |
