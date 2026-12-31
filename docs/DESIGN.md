# FlightLoop design

FlightLoop follows a flight and texts the traveller's family from the traveller's own phone.
There is no server: the phone asks AirLabs for the flight's status, works out what changed, and
sends the texts itself.

## The journey of one flight

Green rounded boxes are texts. Each one can be switched off in Settings.

```mermaid
%%{init: {"theme": "base", "themeVariables": {"primaryColor": "#eaf2ff", "primaryTextColor": "#111111", "primaryBorderColor": "#1f6feb", "lineColor": "#1f6feb", "textColor": "#111111", "edgeLabelBackground": "#ffffff", "clusterBkg": "#f6f8fa", "clusterBorder": "#8b949e"}}}%%
flowchart TD
    calendar["App opened<br/>today's flights in the calendar"] --> listed
    add["Add flight<br/>number, date, optional airport code"] --> listed{"Listed by AirLabs yet?<br/>about 10 hours ahead"}
    listed -- "No" --> saved["Saved for later<br/>checked every 3 hours"]
    saved --> listed
    listed -- "Yes" --> wait["Wait until about 2 hours before departure<br/>(nothing texted; a cancellation goes straight out)"]
    wait --> details(["Text: Flight details"])
    details --> before

    subgraph before["Before departure: sent as they happen"]
        direction LR
        delay(["Text: Delay<br/>15 minutes or more"])
        gate(["Text: Gate<br/>assigned or changed"])
        atAirport(["Text: At the airport<br/>phone within 2.5 km"])
        atGate(["Text: At the gate<br/>you tap the button"])
        boarded(["Text: Boarded<br/>you tap the button"])
    end

    before --> cancelled{"Cancelled?"}
    cancelled -- "Yes" --> cancelText(["Text: Cancelled"])
    cancelText --> done
    cancelled -- "No" --> departs{"Departure reported while<br/>the phone is still online?"}
    departs -- "Yes" --> departed(["Text: Departed"])
    departs -- "No" --> air
    departed --> air["In the air<br/>phone offline"]
    air --> landed(["Text: Landed<br/>when the phone reconnects"])
    landed --> connection{"Another tracked flight from<br/>this airport within 12 hours?"}
    connection -- "Yes" --> next["Connection<br/>that flight gets its own texts"]
    connection -- "No" --> watch["Phone position checked<br/>for up to 3 hours"]
    watch --> away{"More than 2.5 km<br/>from the airport?"}
    away -- "Yes" --> left(["Text: Left the airport"])
    away -- "Not within 3 hours" --> done
    left --> done["Flight finished"]
    next --> done

    classDef text fill:#e6f6ea,stroke:#2f9e44,color:#111111,stroke-width:2px
    classDef ask fill:#fff4d6,stroke:#b7791f,color:#111111,stroke-width:2px
    classDef default fill:#eaf2ff,stroke:#1f6feb,color:#111111,stroke-width:1.5px
    class details,delay,gate,atAirport,atGate,boarded,cancelText,departed,landed,left text
    class listed,cancelled,departs,connection,away ask
    style before fill:#f6f8fa,stroke:#8b949e,color:#111111
    linkStyle default stroke:#1f6feb,stroke-width:2.5px
```

Notes:

- "At the gate" and "Boarded" are the only steps that need a tap. Everything else is automatic.
- Pushback and take-off produce one "Departed" text, whichever is reported first.
- If the phone is already at the airport when the flight details go out, that one text says so
  ("At EWR airport now.") instead of a separate "At the airport" text repeating the same times.
- A flight is not texted about while another tracked flight is still in the air towards its
  departure airport, so the first flight's "Landed" always goes out first. This lasts until an hour
  after that flight was due to land.
- AirLabs does not flag diversions, so the "diverted" text in the code is not triggered at present.
- The flight's card is greyed out from "Landed" onwards.
- Under each flight, a line of dots shows the journey: a dot is solid with a tick once its text
  has been sent, and empty while the text is still to come. "At gate" and "Boarded" also appear
  as buttons while they can be tapped. A stage whose text will not be sent
  is left out.
- "Left the airport" only counts once the phone has been seen at the airport, or 45 minutes after
  landing. A runway can be further than 2.5 km from the terminal, so the first position after
  touchdown proves nothing.

## What happens on each check

```mermaid
%%{init: {"theme": "base", "themeVariables": {"primaryColor": "#eaf2ff", "primaryTextColor": "#111111", "primaryBorderColor": "#1f6feb", "lineColor": "#1f6feb", "textColor": "#111111", "edgeLabelBackground": "#ffffff"}}}%%
flowchart TD
    trigger["A check starts<br/>alarm, Refresh, adding a flight,<br/>or the phone coming back online"] --> each["For each flight being followed"]
    each --> final{"Landed, and only waiting to<br/>see the phone leave the airport?"}
    final -- "Yes" --> position["Read the phone's position<br/>no AirLabs request"]
    final -- "No" --> query["Ask AirLabs for the flight's status"]
    query --> compare["Compare with what the family<br/>has already been told"]
    position --> compare
    compare --> news{"Anything new that is<br/>switched on in Settings?"}
    news -- "Yes" --> queue["Queue one text per person switched on<br/>or one group text"]
    news -- "No" --> schedule
    queue --> send["Send by SMS from this phone"]
    send --> ok{"Sent?"}
    ok -- "Yes" --> log["Listed under the flight, greyed"]
    ok -- "No" --> retry["Retried on later checks<br/>up to 5 times, for up to a day"]
    log --> schedule["Set the alarm for the next check"]
    retry --> schedule

    classDef ask fill:#fff4d6,stroke:#b7791f,color:#111111,stroke-width:2px
    classDef default fill:#eaf2ff,stroke:#1f6feb,color:#111111,stroke-width:1.5px
    class final,news,ok ask
    linkStyle default stroke:#1f6feb,stroke-width:2.5px
```

What the family has been told is saved with the flight, so nothing is sent twice, even after the
phone restarts. When the phone has been offline for hours and several steps arrive at once, only
the latest is texted: a late "Departed" is dropped once "Landed" is waiting.

### Group texts

With "Send as one group text (MMS)" on and two or more recipients, each update is one MMS
addressed to everyone, which phones show as a single conversation. Android has no public way to
build that message, so `sms/MmsPdu.kt` writes it out byte by byte and hands it to Android's
messaging service to send.

A group text is less dependable than a plain text: it needs mobile data, and Android can spend
several minutes retrying before it reports a failure. So a group text is never retried by the
app. If it fails, or has been in flight for 3 minutes, it is replaced by a separate plain text
to each person. A late success after that means the family gets the update twice, which is
better than not at all.

Android reports success as soon as the carrier answers, whatever the answer says. So the app
also reads the carrier's reply, and a group text the carrier refused is treated as failed.

On the sender's phone, Android stores a copy of each group text in the messaging app. On a
Samsung phone with Google Messages, Android has been seen to save the text and the addresses
twice in that one copy, and the messaging app then shows two bubbles marked "Not sent" although
the carrier accepted the message once. The app cannot change that copy: only the default
messaging app may edit stored messages.

## How often a flight is checked

Every check that asks AirLabs uses one request from the monthly quota, so checks are sparse until
departure is near.

| Stage | Checked |
|---|---|
| Saved, not listed yet | Every 3 hours |
| More than 24 hours to departure | Every 6 hours at most |
| 3 to 24 hours to departure | Every hour at most |
| 1 to 3 hours to departure | Every 10 minutes |
| Under 1 hour, or departure overdue | Every 5 minutes |
| In the air | Every 15 minutes, then every 3 minutes near landing, every minute from 5 minutes before the planned landing until 30 minutes after |
| Landed | Every 3 minutes, until the flight is finished |

From 6 hours before departure until the flight is finished, a notification stays on the phone.
It keeps the checks running on time and carries the "At gate" and "Boarded" buttons.

## Where the code lives

| Part | File | Role |
|---|---|---|
| Rules for texts | `logic/EventDetector.kt` | Compares a new reading with what has been told |
| Wording | `logic/Messages.kt` | The text of every message, and the time put in front of it |
| Calendar flights | `logic/CalendarFlights.kt` | Reads flights from calendar events, and picks the ones to add when the app opens |
| Check timing | `logic/PollSchedule.kt` | When the next check is due |
| Leaving the airport | `logic/AirportExit.kt` | The exit and connection rules |
| Stage dots | `logic/FlightSteps.kt` | Which stages to show under a flight, and their state |
| Card summary | `logic/FlightSummary.kt` | The status badge, delay measure, actual or planned times, and the folded texts line |
| Airline list | `logic/Airlines.kt` | The airlines in the Add flight drop-down, and how an airline and a number make a flight number |
| Opening screen | `ui/SplashScreen.kt` | The logo screen shown at start |
| Screens and colours | `ui/HomeScreen.kt`, `ui/MainActivity.kt` | The flight card, and the page colour shared by every screen |
| Text queue | `logic/OutboxPlanner.kt` | What to send, retry or drop |
| Flight data | `api/AirLabsApi.kt` | AirLabs requests and JSON parsing |
| Orchestration | `tracking/Tracker.kt` | Runs a check from start to finish |
| Background running | `tracking/TrackingService.kt` | The notification, alarms and reconnect handling |
| Sending | `sms/SmsSender.kt` | Sends texts and records the result |
| Group texts | `sms/MmsPdu.kt` | Builds the MMS message for a group text |
