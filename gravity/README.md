Gravidade (tilt maze) for the GT-I5500B (portrait).

Tilt the phone and the ball rolls downhill. Avoid the black holes, grab the 3 stars and roll into the green goal.
6 levels; finishing one unlocks the next, and the best star count per level is saved.

Controls:
- Tilt (accelerometer): at the start of each level hold the phone however is comfortable and keep it still for a
  second ("Segure o celular..."); that pose becomes "flat". The little bubble in the top bar shows the pull.
- D-pad: same as tilting, for testing without moving the phone.
- Menu button: restart the level (and re-calibrate). Back: level select, then exit. Tap "< Fase" to go back too.

Axis convention: ball force = (-ax, +ay) of TYPE_ACCELEROMETER (Android standard). If the ball goes the wrong way
on the device, flip the signs in GravityView.step() (tiltX / tiltY).

Build with ./gravity/build.sh, or ./gravity/build.sh install with the phone plugged in and USB debugging on.
