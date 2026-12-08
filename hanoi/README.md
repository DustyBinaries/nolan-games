Torre de Hanói for the GT-I5500B (portrait).

Move all the discs from the left peg to the right peg. Only one disc at a time, always the top one, and a big disc
can never sit on top of a smaller one. There are 6 levels, with 2, 3, 4, 5, 6 and 7 discs.

Controls:
- Touch a peg to lift its top disc, then touch the peg where it should go. You can also drag the disc onto a peg.
  Touch the lifted peg again to put the disc back.
- A wrong move (big disc on a small one) flashes the peg red.
- Top left: level number. Top right: moves made / fewest moves possible (2^n - 1).
- Stars at the end: 3 for the fewest moves, 2 for up to 1.5x that, 1 for anything else.
- Bottom buttons: previous level, next level (only unlocked ones), undo (unlimited), hint (lightbulb: shows the next
  move of the shortest solution from the current position), restart.
- Winning shows the stars; touch anywhere to go on. Menu = undo, Search = restart. Progress is saved.

Build with ./hanoi/build.sh, or ./hanoi/build.sh install with the phone plugged in and USB debugging on.
