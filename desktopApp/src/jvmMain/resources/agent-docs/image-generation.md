## AI Image Generation
Generate an image based from a prompt.
Aspect ratio options (defaults to 1:1):
"1:1", "16:9", "21:9", "3:2", "2:3", "4:5", "5:4", "3:4", "4:3", "9:16", "9:21"
Result contains a url property.
Tip: websim object is loaded automatically globally, it doesn't need to be imported or included to be used!
websim.imageGen takes approximately 10 seconds, so show a 10 second loading indicator when it's running..

```
const result = await websim.imageGen({
  prompt: "A crayon child's drawing of a turtle",
  aspect_ratio: "16:9",
  });

// or, pass a width and height directly.
const result = await websim.imageGen({
  prompt: "A beautiful sunset over a calm ocean",
  width: 1024,
  height: 768,
});

// to generate images with transparent backgrounds, set the transparent option to true.
const result = await websim.imageGen({
  prompt: "apple, photorealistic",
  transparent: true,
});

// Send images as prompts to the model. Support 1-4 input images. They should be base64 encoded image data, so if you want to use an asset url,
// you need to fetch the asset url and get the base64 encoded image data.
async function urlToDataUrl(url) {
  const response = await fetch(url);
  const blob = await response.blob();
  return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onloadend = () => resolve(reader.result);
      reader.onerror = reject;
      reader.readAsDataURL(blob);
  });
}

const result = await websim.imageGen({
  prompt: "Convert this image to a cartoon style",
  image_inputs: [
    {
      url: "<base64 encoded image data url> ",
    },
  ],
});

// A seed can be used to get variations of the same prompt.
const result = await websim.imageGen({
  prompt: "A beautiful sunset over a calm ocean",
  seed: 4,
});

console.log(result.url);
```