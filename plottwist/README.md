# Plot Twist

Interactive vertical dramas. 60 original shows; type anything and the story changes. Write your own shows too.

- `content/shows*.txt`: the shows, one per line. Run `python3 content/build_shows.py` after an edit to refresh `app/src/main/assets/shows.txt`.
- `content/make_audio.py`: synthesises the score and stings.
- `live/probe.py`: checks those video servers and their limits from CI.
- `media/generate.py` and `media/request.txt`: the footage. Commit `images all`, then `video all` and `moods all`, or name show numbers, to (re)make packs. They go to the `plottwist-media` release, which the app downloads from, so do not delete that release. Posters and faces go to `plottwist-art` and are committed under `app/src/main/assets`.
- `app/.../data`: story engine, typed-input reader, script format. `ai`: optional Gemini story and voices, with the viewer's own free key. `media`: packs, voices, sound, and `Film.kt`, which films typed lines on free public Hugging Face Spaces (LTX-2.5; about 3 scenes a day per connection without a token).
- CI: `.github/workflows/build-plottwist.yml` tests, builds, plays an episode on an emulator and publishes `plottwist-latest`.
