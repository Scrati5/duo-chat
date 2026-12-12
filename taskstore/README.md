# Bounty Board

Two linked phones. One side posts tasks with a payout and stocks a store with custom rewards at custom prices; the other side completes tasks to earn virtual money and spends it in the store. Purchases show up on the task-setter's phone to deliver.

- No sign-in: a 16-character link code becomes an ntfy.sh topic + AES-256-GCM key.
- The wallet balance is never stored: it is worked out from approved tasks, bonuses and purchases, so both phones always agree.
- Built by `.github/workflows/build-taskstore.yml`, released as `taskstore-latest` (BountyBoard.apk).
