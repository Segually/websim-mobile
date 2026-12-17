## Text to Speech

Speaks text aloud using the browser's built-in Web Speech API (Microsoft voices
on Windows/Edge). Audio plays directly in the page — there is no audio file, so
`result.url` is empty. The promise resolves when playback finishes.

```
// Plays the text aloud; await it to know when speaking has finished.
await websim.textToSpeech({
  text: "Hello, world!",
});
```

```
// Pass a "<language>-<gender>" voice code (e.g. "en-female", "es-male") to pick
// a matching browser voice. Voices available depend on the user's browser/OS.
await websim.textToSpeech({
  text: "Hola, mundo!",
  voice: "es-female",
});
```

```
// Pass `generateFile: true` to use the server-side TTS engine instead. This
// returns a playable audio-file URL in `result.url` (e.g. to attach to a
// video, save, or play via an <audio> element), and supports `voice_sample`
// for voice cloning. Slower and incurs a server call.
const result = await websim.textToSpeech({
  text: "Hello, world!",
  generateFile: true,
});
const audio = new Audio(result.url);
audio.play();
```