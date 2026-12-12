# Fit Room

Dress-up app for two linked phones. Male and female avatars with full body measurements and looks,
each with its own wardrobe built from photos of real clothes.

- **Avatars**: 25 hair styles, any hair / eye / skin colour (presets + HSV), brows, lips, facial hair,
  12 body measurements (height, shoulders, neck, chest/bust, under-bust, waist, hips, thigh, inseam, arm, head, shoe size).
- **Clothes from photos**: background removal with ML Kit subject segmentation (on-device, model via Play services),
  falling back to an on-device colour flood fill; erase/restore brush for touch-ups.
- **Fit**: the size label (or typed flat measurements) sets the garment's real scale; the photo gives its shape.
  Each row of the garment is compared with the body's circumference there: smaller stretches to the skin with
  strain lines, bigger drapes from the widest point above. Sleeves are rotated onto the arms, pant legs onto the legs,
  extra length piles at the floor. A per-garment report lists ease at chest/waist/hips/thigh, length, sleeves, rise.
- **Linking**: each phone shows a 16-character code; entering it on the other phone links them. Records sync as
  AES-GCM encrypted messages over ntfy.sh (no account); photos travel as encrypted ntfy attachments (3 h retention,
  re-requested automatically if missed), with ~2 KB chunked messages as a fallback.

Build: `.github/workflows/build-wardrobe.yml` → release `wardrobe-latest` (FitRoom.apk).
Demo mode for screenshots: `adb shell am start -n com.scrat.fitroom/.MainActivity --ez demo true --es screen home|dress|dressm|edit|hair|add`.
