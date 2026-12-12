# Partners in Crime

A two-player missions app for couples, styled like an open-world crime game HUD (original art and names).
Your live location on a dark recoloured OpenStreetMap, a heading-up radar, mission blips, a GPS route line,
and big cut-scene style banners. One partner posts missions, the other completes them to earn rewards
(affection, time together, chores, treats or anything custom).

## How it plays
- First launch: type your name and pick a side, **I do the missions** or **I give the missions**. No accounts.
- One phone taps **Start a new crew** and sends the 16-character code; the other taps **Join crew** and types it.
- The giver posts missions: name, briefing, **love reward** (5 to 150), optional extra reward (affection, time together,
  chores, treats, custom), optional map pin with radius and "must be there" lock, optional deadline.
- The doer sees blips on the map and radar, sets waypoints (magenta route), and completes missions (inside the area if locked).
- Each completion adds its love to the **love meter** (holds 150). When it fills, the doer gets the **big reward** the giver
  picked (meter menu / tap the meter). Doer taps Claim, giver taps Big reward delivered, the meter starts again with any overflow.
- Extra rewards: doer taps Cash in, giver taps Reward delivered.
- Demo on the first screen runs offline with a pretend partner.

## Sync
No backend to set up. Phones talk through the free public relay ntfy.sh on a topic derived from the crew code, and every
message is AES-256-GCM encrypted with a key derived from the code, so the relay only sees noise. State merges
order-independently (missions only move forward, newest edit wins), each phone keeps its own copy, and phones re-send
everything every few hours because the relay keeps messages for about 12 hours. A background check every ~15 minutes
catches up and notifies while the app is closed. If both phones stay closed for over 12 hours, changes still arrive the
next time the sending phone opens the app or its background check runs.

## Build
`.github/workflows/build-missions.yml`: unit tests (including a live two-phone round trip through the relay), release
build, signing check, emulator demo screenshots, then release `missions-latest` (PartnersInCrime.apk).
Map data (c) OpenStreetMap contributors. Font: Anton (SIL OFL, see FONT-LICENSE-Anton.txt).
