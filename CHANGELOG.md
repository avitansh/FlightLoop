# Changelog

What changed in each version of FlightLoop, newest first. The version on a phone is shown in
Settings, under About.

## 0.6.0 (31 December 2026)

- Opening the app adds today's flights from the phone's calendar by itself and follows them as usual,
  so they no longer have to be added by hand. It needs the Calendar permission, which "Finish setup"
  asks for. Only your own calendar is used, not ones other people share with you. A flight you
  remove is not added again, and one that was due to leave more than 3 hours ago is left out.
- Every text now starts with the time it was made, such as "[14:05:32]", by the phone's clock. The
  texts listed in the app show the seconds too.

## 0.5.1 (17 December 2026)

- When you are already at the airport as the flight details go out, that one text now says "At
  DEN airport now." instead of being followed by an "At the airport" text with the same times.
- With a connection, the second flight is no longer texted about while the first is still in the
  air. The first flight's "Landed" goes out before anything for the next flight.
- "Landed" is picked up sooner: a flight is checked every minute around its planned landing, and a
  group text that has not gone through after 3 minutes (was 10) is sent as separate texts.

## 0.5.0 (16 December 2026)

- The flight-details text now goes out about 2 hours before departure rather than as soon as the
  flight is added, so it carries the times as they stand on the day. A flight added later than
  that is texted straight away, as is a cancellation. Nothing else is texted before then either:
  a delay or gate known by then is simply part of the first text. Tapping "At gate" or "Boarded"
  earlier sends the flight details first, then the tapped text. The switch in Settings is now
  "Flight details, 2 hours before departure".

## 0.4.2 (16 December 2026)

- "From calendar" and "Add flight" now sit side by side, in the same colour.

## 0.4.1 (16 December 2026)

- A "From calendar" button sits next to "Add flight" on the main page. It opens the list of calendar
  flights straight away; tapping one goes on to Add flight with everything filled in.

## 0.4.0 (16 December 2026)

- "Find in my calendar" in Add flight lists the flights in the phone's calendar that are not added
  yet, such as the "Flight to Denver (UA 486)" events Gmail adds from booking emails. Tapping one
  fills in the airline, number, airport and date and looks the flight up. It asks for the
  Calendar permission the first time, and only reads events whose title starts "Flight to".

## 0.3.5 (15 December 2026)

- The note at the bottom of the main page is gone (it is still under About in Settings), and the
  "Add flight" button now sits in the bottom right corner with more room for the flights above it.
- The airline list starts with the most used airlines: United, American, Delta and Southwest.
  They are still under United States too.

## 0.3.4 (15 December 2026)

- Each flight's card now shows a short greeting: "Have a safe trip!" once the flight is added,
  "Have a safe flight!" after it departs, and "Welcome to <city>! Hope you enjoyed the trip." after
  it lands. The greetings are shown in the app only; no text is sent for them.

## 0.3.3 (14 December 2026)

- The opening screen shows the version number at the bottom.

## 0.3.2 (14 December 2026)

- The airline list opens in two steps: "Other airline" and the headings United States, India and
  Other countries come first, and choosing a heading shows its airlines, with a Back arrow.

## 0.3.1 (14 December 2026)

- The airline list now also has the major airlines of other countries (Air Canada, British
  Airways, Lufthansa, Icelandair, Fiji Airways, Qantas, Emirates and others), under their own
  heading below the United States ones. Indian airlines (Air India, Air India Express, IndiGo,
  SpiceJet, Akasa Air, Alliance Air and Star Air) have a heading of their own.

## 0.3.0 (14 December 2026)

- Add flight now has an Airline drop-down, so only the number has to be typed: pick Delta, type
  1006, and it looks up DL1006. It lists the main United States airlines and the regional ones
  that sell flights under their own name. "Other airline" is first in the list, for any airline
  not on it, and there the full number is typed as before.
- The airline last used is chosen again the next time.

## 0.2.0 (14 December 2026)

A new look for the main page.

- An opening screen with the Aviamitech logo, shown for about three seconds or until tapped.
- One light blue page colour for the main page, Settings and the opening screen, running to the
  edges of the screen.
- The flight card is laid out like a boarding pass: the two airports with their times and gates,
  and a coloured badge for the flight's state (On time, Delayed, In the air, Landed and so on).
- A line of dots replaces the row of stage chips. "At gate" and "Boarded" are now buttons.
- A flight's texts are folded to one line, such as "3 texts sent", and open when tapped. A text
  that failed stays in view.

## 0.1.1 (10 December 2026)

Fixed

- A flight number typed with leading zeros, such as `DL 0808`, was not found. Leading zeros are
  now dropped before the lookup, so `DL0808`, `dl 808` and `DL808` all find the same flight.

## 0.1.0 (9 December 2026)

First version shared outside the developer's phone.

- Follows a flight using AirLabs and texts the people on your list from your own phone.
- Texts for flight details, delays, gate changes, cancellations, reaching the airport, departure,
  landing and leaving the airport, each with its own switch. "At gate" and "Boarded" are one tap.
- People can be added from contacts or typed in, and each person can be switched off without
  being deleted.
- Optional group text (MMS) that puts everyone in one conversation.
- Each flight shows a row of stages and the texts sent for it.
