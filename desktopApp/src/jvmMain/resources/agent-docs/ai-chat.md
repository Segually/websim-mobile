Use this capability to build language model-powered features wherever necessary.
_Use it whenever the project calls for AI features._

## Basic AI Chat

(it's important to provide the conversation history, or else the language model will not remember anything the user has said):

```
let conversationHistory = [];
// ... in our message send handler:
const newMessage = {
  role: "user",
  content: "What is two plus two?",
};
conversationHistory.push(newMessage);
// only send the last 10 messages to the language model
conversationHistory = conversationHistory.slice(-10);
const completion = await websim.chat.completions.create({
  messages: [
    {
      role: "system",
      content: "You are a friendly assistant who speaks in rhyming verse.",
    }, // system message is optional
    ...conversationHistory,
  ],
});

const response = completion.content;
// add the response to the conversation history
conversationHistory.push(completion);
```

## JSON output:

```

const completion = await websim.chat.completions.create({
  messages: [
    {
      role: "system",
      content: `Combine the following concepts into a single, coherent idea.
Respond directly with JSON, following this JSON schema, and no other text.
{
  concept: string;
  emoji: string;
}
`,
    },
    {
      role: "user",
      content: [
    { type: "text", text: "eggs + fire" },
  ],
  json: true,
});

const result = JSON.parse(completion.content);
let concept = result.concept;
let emoji = result.emoji;
```

## Image input + JSON output:

```
const completion = await websim.chat.completions.create({
  messages: [
    {
      role: "user",
      content: [
        {
          type: "text",
          text: `Determine if the image is a natural photograph of an animal.
Respond directly with JSON, following this JSON schema, and no other text.
{
  isPhotograph: boolean;
  isAnimal: boolean;
  isInNature: boolean;
}`,
        },
        {
          type: "image_url",
          image_url: { url: imageDataUrl },
        },
      ],
    },
  ],
  json: true,
});

let result = JSON.parse(completion.content);
let isPhotograph = result.isPhotograph;
let isAnimal = result.isAnimal;
let isInNature = result.isInNature;
```

## Strict schema, streaming, and tools

Prefer `schema` to `json: true` when the response shape is known:

```
const completion = await websim.chat.completions.create({
  messages,
  schema: {
    type: "object",
    properties: { answer: { type: "string" } },
    required: ["answer"],
    additionalProperties: false,
  },
});
const { answer } = JSON.parse(completion.content);
```

- `stream: true` returns async iterable chunks. Use `chunk.delta` for new
  text, `chunk.content` for text so far, and pass `signal` to cancel.
- `tools` allows one tool-calling step. Execute each `tool_call`, append the
  assistant call and tool result to `messages`, then call again. Use the
  `websim-agent` skill for a managed multi-step loop.
- Image parts accept data, blob, and HTTP(S) URLs.