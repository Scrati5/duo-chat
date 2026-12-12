# Partners in Crime

A two-player missions app for couples, styled like an open-world crime game HUD (original art and names).
Your live location on a dark recoloured OpenStreetMap, a heading-up radar, mission blips, a GPS route line,
and big cut-scene style banners. One partner posts missions, the other completes them to earn rewards
(affection, time together, chores, treats or anything custom).

## How it plays
- **+** posts a mission for your partner: name, briefing, difficulty (100/250/500 hearts), reward (category + preset or your own),
  optional map pin with an area radius and a "must be there" lock, optional deadline.
- Missions show as blips on the map and radar (off-radar blips stick to the rim). Tap one for the briefing, **Set waypoint**
  draws a magenta route (OSRM public router, straight line if it's down).
- Walk into a locked mission's area and a **TAP Complete** prompt appears. Completion fires the **Mission complete** banner.
- The reward is then owed: the doer taps **Cash in**, the poster gets a "Payday" banner, then taps **Reward delivered**.
- Top right: clock, hearts earned, and up to five gold hearts for open missions on you. Under the radar: each partner's completion rate.
- Menu: Night / Dusk / Day map, share live location with your partner (off by default), copy setup code / Firestore rules, unpair.
- Demo mode on the first screen runs offline with a fake partner who finishes your missions in ~12 s.

## Backend
Firebase Auth (email/password) + Firestore, same pattern as Duo. You can reuse Duo's Firebase project: the `users` docs are
shared, so Duo accounts sign in here too.
1. Firestore > Rules: paste the rules from the app (setup screen or Menu > Copy Firestore rules) and Publish. They include Duo's rules.
2. Give the app the config: paste a Duo setup code (`duo1:`), this app's code (`pic1:`) or a google-services.json on first launch,
   or set the `GOOGLE_SERVICES_JSON` repo secret so CI bakes it in.
3. Both sign up, then one enters the other's email to pair.

Background notifications: a WorkManager check every ~15 minutes (no FCM, that needs the Blaze plan). Live updates while open.

## Build
`.github/workflows/build-missions.yml` builds, verifies signing, runs the demo on an emulator with screenshots, and publishes
release `missions-latest` (PartnersInCrime.apk). Signed with the repo's shared keystore.
Map data (c) OpenStreetMap contributors. Font: Anton (SIL OFL, see FONT-LICENSE-Anton.txt).
