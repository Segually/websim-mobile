# websim-mobile

## Linux desktop notes

Video playback on the desktop build uses JavaFX media, which needs the system `libswscale` (Debian/Ubuntu: `sudo apt install libswscale-dev`). Without it videos show "Can't play this video here" and the log prints `ERROR_MISSING_LIBSWSCALE`.
