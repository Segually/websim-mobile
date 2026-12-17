## AI agents — `websim.agent` and `websim.ai`

Use `websim.agent.create` for multi-step tool calling. It wraps the Vercel
AI SDK's `ToolLoopAgent`; tools use JSON Schema and plain functions.

```js
const actor = await websim.agent.create({
  instructions: "You are a game character. Use your tools to act.",
  tools: {
    walkTo: {
      description: "Walk to a named place",
      parameters: { type: "object", properties: { place: { type: "string" } }, required: ["place"] },
      execute: async ({ place }) => {
        await sprite.walkTo(place);
        return { arrived: place };
      },
    },
  },
  maxSteps: 4,
});

let messages = [];
messages.push({ role: "user", content: playerText });
const result = await actor.generate({ messages });
messages.push(...result.response.messages);
```

- The app owns conversation history. Pass it on each turn, append
  `result.response.messages` (including tool results), and trim or persist it
  as needed.
- Tool execution is awaited. Return a small JSON-serializable result; thrown
  errors are returned to the model.
- One step may carry several tool calls; each one is awaited before the next
  step. Use an array argument when one call should perform several actions.
- `reasoning` defaults to `true`. Set it to `false` for lower latency when
  the task does not need planning. Any reasoning text the model returns is
  in `result.reasoningText`, `step.reasoning`, and `reasoning-delta` parts
  on `fullStream`. It is often empty or a short summary; never depend on it.
- For streaming, use `actor.stream({ messages, abortSignal })`, consume
  `textStream`, then append `(await result.response).messages`.
- Image message parts may contain URLs, data URLs, blobs, files, bytes,
  canvases, or images.
- To debug what the page actually sent and got back, call
  `tools.websim_agent_logs` (inside `execute`): the recent steps with
  messages, tool calls, reasoning, tokens, cache hits, cost and errors
  (`{ since: "15m" }`, `search`, `subject` for one visitor, `errors: true`,
  `json: true`).

`await websim.ai()` returns the Vercel AI SDK v7. Use its exports with
`model: websim.ai.model()`; websim supplies the model and credentials.

### Text editing tools

Use `createTextTools` when an agent edits code or other stored text.

```js
const { createTextTools, textToolsGuidelines } = await websim.ai();
const files = { "index.html": "<h1>Hello</h1>" };
const coder = await websim.agent.create({
  instructions: "Edit the app.\n" + textToolsGuidelines,
  tools: { ...createTextTools(files, { onChange: render }) },
});
```

- The returned tools list, read, search, edit, write, and delete files. Include
  `textToolsGuidelines` in the agent instructions.
- Pass a string map or a sync/async store. Use `onChange(name, content)` to
  persist or render changes. Pass `{ file: "app.js" }` for one-file mode.
- JavaScript and JSON writes are syntax-checked by default. Override with
  `validate`, or disable with `validate: false`.
- Prefer domain tools over text edits for structured state.

### Costs and errors

Each model step is metered. Keep `maxSteps` and history small; never call the
model per frame or tick. Catch `sign_in_required`, `credits_required`, and
`rate_limited` errors so the app remains usable.