# Changelog

What changed in each version of FlightLoop, newest first. The version on a phone is shown in
Settings, under About.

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
