# Emberwild

An original open-world voxel survival sandbox for Android, built with Godot 4.6 (Vulkan "Mobile" renderer).

## What's in it
- **Infinite world**, generated on worker threads in 16x16x128 chunks, with 10 biomes: Windmeadow, Ashwood Forest, Fir Taiga, Frostplain, Sunscald Desert, Rustlands, Mirefen (swamp), Skyridge Peaks, Shoreline, Open/Frozen Sea. Caves and ores (Emberite, Ironvein, Glimmer).
- **Graphics**: real-time sun shadows, day/night cycle with sunsets, moon and stars, depth fog, glow, animated water, wind-swaying plants, baked ambient occlusion + sky occlusion, dynamic flickering lights from torches, campfires and fire.
- **Survival**: health, food, water and stamina. Sprinting and jumping drain stamina; it only regenerates while fed and watered, and eating/drinking refills it directly. Health regenerates when well fed, drops from starvation, thirst, falls, drowning, fire, cactus and creatures. Deserts make you thirsty faster.
- **Building & crafting**: mine and place 40+ block types, 35+ recipes, 4 tool tiers (Timber, Flint, Iron, Glimmer) x 4 tool kinds, workbench / kiln / fire stations, cooking, cups for carrying water.
- **Fire**: a Fire Striker sets anything alight. Fire spreads through grass, leaves and wood, burns blocks away, chars turf and lights up the surroundings.
- **Creatures**: Bramblehare, Emberfox, Mossback, Tusker and the nocturnal Gloomling. Tame Emberfoxes (raw meat), Mossbacks (duskberries) and Tuskers (ashfruit). Pets get a name and collar, follow you, sit on command and fight Gloomlings.
- **Character creator / wardrobe**: skin tone, height, build, head size, eye colour, 8 hair styles + colour, face details; 5 clothing slots (hat, top, bottoms, shoes, extra) each with several styles, two colours (swatches or a full colour picker) and 7 patterns.

## Controls
Touch: left half = move stick, right half = look. Tap = use/place/attack, long-press = mine. Buttons: JUMP, RUN (toggle), MINE (hold), USE, EAT, BAG (inventory + crafting), CAM (1st/3rd person), II (pause).
Desktop: WASD, mouse, Space, Shift, LMB mine, RMB use, 1-8, E bag, Q eat, F5 camera, F3 FPS, Esc.

## Building
GitHub Actions (`.github/workflows/build-emberwild.yml`) installs Godot 4.6.2 + templates, runs a headless gameplay smoke test (`tests/smoke_test.gd`) and exports a signed arm64 APK, published as the `emberwild-latest` release.

Signing: without secrets, the workflow generates a debug-style key once and keeps it in the Actions cache (builds install over each other while the cache lives, ~7 days unused). For a permanent key add two repository secrets: `EMBERWILD_KEYSTORE_B64` (base64 of a .jks whose key alias is `emberwild`) and `EMBERWILD_KEYSTORE_PASSWORD`.
