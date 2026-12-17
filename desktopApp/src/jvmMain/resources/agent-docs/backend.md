<websim-backend-documentation>

Give the project a backend by creating a single file named `server.js` at the
project root. It runs server-side (Cloudflare Workers runtime) and receives
every request to the project's `/api/*` paths. Use it whenever the project
needs persistence or server-authoritative logic: saved data, leaderboards that
can't be forged, guestbooks, todo lists, game state that outlives the page,
server-side AI calls, or fetching external APIs.

## The contract

`server.js` is a standard Cloudflare Workers module:

```js
// server.js
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/api/hello") {
      return Response.json({ message: "hi" });
    }
    return new Response("Not found", { status: 404 });
  },
};
```

- Any request to a path under `/api/` on the project's origin is handled by
  `server.js`. Every other path serves the project's static files as usual.
- Client code calls it with plain same-origin fetch:
  `await fetch("/api/hello")` — no base URL, no auth setup.
- `request` and `Response` are the standard Fetch API objects. Return JSON
  with `Response.json(data)` (or `Response.json(data, { status: 400 })`).

## Hard constraints

- `server.js` must be **self-contained**: no imports, no npm packages, no
  references to other project files. One file.
- Supported methods: **GET, POST, PUT, PATCH and DELETE**.
- Never use paths under `/api/v1/` — that prefix is reserved for the
  platform's own API.
- CPU time per request is limited (about 1 second of actual compute).
  Awaiting `fetch`/`env.DB`/`env.AI` does not count against it, but do not
  loop or busy-wait.
- `server.js` source is served publicly like every other project file —
  never put secrets in it. `env.DB` contents are private.

## Outbound network

Global `fetch()` works — `server.js` can call external APIs directly. This
is the place for calls that need to happen server-side (webhooks, public data
APIs, anything the client shouldn't see the details of). There is no secret
storage, so only use services that work without private API keys — for AI and
file storage use `env.AI` and `env.BLOB` below instead of external
providers.

Only public `http`/`https` destinations are reachable: requests to
loopback, private, or link-local addresses are refused with a 403. Do not
build a generic "fetch any URL the client asks for" proxy route — forward only
to endpoints your own code chooses.

## Who is calling — trusted identity headers

The platform authenticates the visitor before your code runs and sets these
request headers. Client code cannot forge them, so they are safe to trust for
per-user data:

- `x-websim-user-id` — stable user id; **absent when the visitor is signed
  out** (treat that as anonymous/read-only).
- `x-websim-username` — username; absent for anonymous sessions.
- `x-websim-user-is-anonymous` — `"true"` for anonymous sessions.
- `x-websim-project-owner-id` / `x-websim-project-owner-username` — the
  project owner's identity. Compare with the visitor for owner-only admin
  routes.

```js
const userId = request.headers.get("x-websim-user-id");
if (!userId) return Response.json({ error: "Sign in required" }, { status: 401 });

// Owner-only route (e.g. moderation, resetting the leaderboard):
const isOwner =
  userId && userId === request.headers.get("x-websim-project-owner-id");
```

Every user's avatar is served at
`https://images.websim.com/avatar/${username}` — nothing to store or
generate. Wherever the UI shows a username (leaderboards, comment lists,
chat), render this avatar next to it; names with faces are the websim
convention and make user-generated lists feel alive.

## Attribute every row to its author — REQUIRED

Every table that stores visitor-created or visitor-submitted data (scores,
posts, comments, votes, saves, messages, uploads — anything a request wrote)
**must** include a `user_id TEXT` column holding the visitor's
`x-websim-user-id`, including when you also store `username` for display.
Do this even for tables where per-user lookup isn't needed.

This is a moderation contract, not a style preference: when a user is banned
from this project or from websim entirely, **the platform automatically
deletes every row whose `user_id` column matches theirs, in every table that
has one**. A table without `user_id` cannot be cleaned up, so a banned
user's spam or abuse would stay in the project forever. Consequences:

- Name the column exactly `user_id` (not `author_id`, `owner`, `uid`).
  Rows the platform should never delete (project config, aggregate counters,
  content created by `server.js` itself) belong in tables WITHOUT a
  `user_id` column.
- Store denormalized `username` only alongside `user_id` in the same row,
  so it disappears with the row.
- Don't write signed-out visitors' content into durable tables — there is no
  id to attribute it to, so it can never be scrubbed. Require sign-in for
  writes (as the example below does), or keep anonymous input ephemeral.
- Expect attributed rows to vanish: don't make other users' data reference a
  row in a way that breaks hard when it's deleted.

## env.DB — the project's private SQLite database

`env.DB` is a SQLite database that belongs to this project alone. It follows
the Cloudflare D1 API for the methods listed here — `prepare`, `bind`,
`all`, `first`, `run`, `raw`, `batch`, and `exec`. Other D1 methods
(`withSession`, `dump`) do not exist, and `meta.duration` is always 0.

```js
// Write: one row per player, created on first play
const { meta } = await env.DB
  .prepare(
    `INSERT INTO player_stats (user_id, plays, best) VALUES (?, 1, ?)
     ON CONFLICT (user_id) DO UPDATE SET plays = plays + 1, best = MAX(best, excluded.best)`
  )
  .bind(userId, points)
  .run();
// meta.changes, meta.last_row_id, meta.rows_read, meta.rows_written

// Read one row (or one column of it)
const stats = await env.DB.prepare("SELECT plays, best FROM player_stats WHERE user_id = ?").bind(userId).first();
const best = await env.DB.prepare("SELECT best FROM player_stats WHERE user_id = ?").bind(userId).first("best");

// Read many rows (the index on best makes this read about 10 rows)
const { results } = await env.DB
  .prepare("SELECT user_id, best FROM player_stats ORDER BY best DESC LIMIT 10")
  .all();

// Several statements in one transaction: all apply or none do
await env.DB.batch([
  env.DB.prepare(sqlA).bind(...paramsA),
  env.DB.prepare(sqlB).bind(...paramsB),
]);
```

Tables: export your schema and it is applied once, before the first request
or room event — no CREATE TABLE in handlers.

```js
export const schema = `
  CREATE TABLE IF NOT EXISTS player_stats (
    user_id TEXT PRIMARY KEY,
    plays INTEGER NOT NULL DEFAULT 0,
    best INTEGER NOT NULL DEFAULT 0
  );
  CREATE INDEX IF NOT EXISTS player_stats_best ON player_stats (best);
`;
```

- SQLite dialect (not Postgres): `INTEGER PRIMARY KEY` (assigned
  automatically on insert), `TEXT`, `REAL`, `BLOB`; `?` placeholders
  via `.bind()`. Always use `.bind()` for values — never interpolate
  strings into SQL. Add `AUTOINCREMENT` only when a deleted row's id must
  never be handed out again (an id in a shared link, say): it costs an extra
  row read and written on every insert.
- `schema` must be idempotent (`IF NOT EXISTS`): it runs on every cold
  start against a database that already has your tables.
- The database **persists across edits and new versions** of the project. A
  remix/fork of the project starts with its own empty database. No other
  project can ever read it.
- There is a size limit (512 MB). Writes past it fail while reads and deletes
  keep working, so store URLs and ids rather than large blobs — put the bytes
  in `env.BLOB`.
- File bytes cannot go in the database at all: each bound parameter is capped
  at 128 KB (blob bytes or string characters) and SQL text at 100 KB, so
  images/audio/video — raw or base64 — are refused. Store them with
  `env.BLOB.put()` and save the returned URL in the database.
- String values being written pass a profanity filter and are stored with any
  flagged words censored (`***`); don't rely on written text coming back
  byte-for-byte identical.

Keeping queries cheap (the database is metered in rows read and written):

- Rows read counts every row SQLite scans, not just the rows returned, and
  writes read too (an `UPDATE` or `DELETE` scans to find its rows). A
  statement that scans a whole table on every request is the usual cause of a
  high count; index the columns you filter or sort by. Each index also adds a
  row written on every insert or delete of its table, and on every update
  that sets the indexed column, even to the value it already had. `EXPLAIN QUERY PLAN <query>` shows
  `SCAN` (whole table) vs `SEARCH ... USING INDEX`, whatever the table's
  size today; `meta.rows_read` on a result is what one run cost.
- `db --stats` (or `tools.websim_db_stats`) ranks today's costliest
  statements by rows read and written. Each comes with its query plan's
  `flags` (`scan`, `nested_scan`: a scan inside a correlated subquery,
  run once per outer row; `temp_sort`: every row sorted to keep a LIMIT;
  `not_in`), `estRowsPerRun` at today's table sizes, and a `hint` with
  the `CREATE INDEX` that fixes it. Run it to find what to fix, and again
  after the fix to confirm (`lastRowsRead` and the flags update at once).
- Costly queries also show up in the backend logs as `db` entries
  (`tools.websim_backend_logs` with `kind: "db"`), with the same hint.
  Requests failing with "exceeded its CPU time limit and was reset" were
  waiting on a query that used up the database's CPU time: a `db` entry
  ("when this project's database was reset") names that query once the
  database restarts, and `resets` in the stats counts it. Fix that query;
  the failing requests were its victims. A query's first CPU-limit reset is
  a warning; a second within 24 hours is an error and counts toward the
  usage limit. A reset for running out of memory (which room state or other
  code can cause) or a platform restart is only a warning.
- Each project has a budget of rows read and written, by its owner's plan,
  refilled continuously. Past it, queries fail with "Database usage limit
  exceeded" until usage drops back under it, so failures can look
  intermittent; `db` (or `tools.websim_db_query`) still runs queries, so
  a fix can be tested.

## env.AI — websim-hosted inference (no API keys)

Server-side AI without any provider account or key:

```js
// Chat completion (fast general model). Returns { content: string }.
const { content } = await env.AI.chat({
  messages: [
    { role: "system", content: "You are a pirate. Answer in one sentence." },
    { role: "user", content: userQuestion },
  ],
});

// Ask for JSON and get a parseable string back
const { content: jsonText } = await env.AI.chat({
  messages: [{ role: "user", content: "List 3 fruits as a JSON array" }],
  json: true,
});
const fruits = JSON.parse(jsonText);

// Image generation. Returns { url } — a permanent public image URL.
const { url } = await env.AI.generateImage({
  prompt: "a watercolor fox, minimalist",
  aspectRatio: "1:1", // optional; also accepts width/height, seed, transparent
});
```

- Use `env.AI` for server-authoritative AI (NPC turns, judging submissions,
  content that must be generated once and shared). For purely client-side AI
  chat, the `window.websim` client API is still the simplest path.
- Prompts pass content moderation, and calls are rate limited per visitor, per
  project, and per project per day — image generation much more tightly than
  chat. Treat a rate-limit error as expected: catch it and return a useful
  message rather than letting the route 500. Never call `env.AI` in a loop
  over rows or on every request of a polling endpoint; generate once and store
  the result in `env.DB`.

## env.BLOB — store files, get public URLs

Persist generated or uploaded files (images, audio, JSON exports) and get a
permanent public URL back:

```js
const bytes = await (await fetch(generatedImageUrl)).arrayBuffer();
const { url } = await env.BLOB.put("winner.png", bytes, {
  contentType: "image/png",
});
// Store the url in env.DB, return it to clients, use it in <img src>.
```

- `data` may be a string, ArrayBuffer, or typed array. Size limit is a few
  MB. The URL is public and permanent — don't put private data in blobs.
- Uploads are rate limited per visitor and per project, and are stored as
  downloads rather than pages: this is for images, audio, and data files, not
  for serving HTML or scripts.

### Accepting file uploads from visitors

For a plain client-side upload with no server rules, `websim.upload(file)`
(core `window.websim` API) already returns a public URL — no backend needed.
Route uploads through your own `/api` route instead when the server should be
in charge: requiring sign-in, validating type and size, or recording who
uploaded what. POST the raw file bytes and store them with `env.BLOB.put`:

```js
// server.js. The user_id column is the moderation contract above; the index
// is what keeps "my uploads" cheap once the table holds everyone's.
export const schema = `
  CREATE TABLE IF NOT EXISTS uploads (id INTEGER PRIMARY KEY, user_id TEXT, url TEXT);
  CREATE INDEX IF NOT EXISTS uploads_user ON uploads (user_id, id);
`;

// Inside fetch():
if (request.method === "GET" && url.pathname === "/api/uploads") {
  const userId = request.headers.get("x-websim-user-id");
  if (!userId) return Response.json([]);
  // Reads about 50 rows however large the table grows
  const { results } = await env.DB
    .prepare("SELECT url FROM uploads WHERE user_id = ? ORDER BY id DESC LIMIT 50")
    .bind(userId)
    .all();
  return Response.json(results);
}

if (request.method === "POST" && url.pathname === "/api/upload") {
  const userId = request.headers.get("x-websim-user-id");
  if (!userId) return Response.json({ error: "Sign in to upload" }, { status: 401 });
  const contentType = request.headers.get("content-type") ?? "";
  if (!contentType.startsWith("image/")) {
    return Response.json({ error: "Images only" }, { status: 400 });
  }
  const bytes = await request.arrayBuffer();
  if (bytes.byteLength > 5 * 1024 * 1024) {
    return Response.json({ error: "5 MB max" }, { status: 400 });
  }
  const { url: blobUrl } = await env.BLOB.put("user-upload", bytes, { contentType });
  await env.DB
    .prepare("INSERT INTO uploads (user_id, url) VALUES (?, ?)")
    .bind(userId, blobUrl)
    .run();
  return Response.json({ url: blobUrl });
}
```

And on the client, send the File object directly — no FormData, no base64:

```js
const res = await fetch("/api/upload", {
  method: "POST",
  headers: { "content-type": file.type },
  body: file,
});
const { url } = await res.json();
```

## env.NOTIFICATIONS — notify users in their websim inbox

Deliver notifications to opted-in users' websim notification bell — the same
inbox as likes, comments, and follows — even when they are not on your
project. Use it for durable, user-relevant events: mentions, DMs, "your
turn", "someone beat your high score".

```js
await env.NOTIFICATIONS.send({ recipients, title, body, path, idempotencyKey });
// => { delivered, skipped: { not_subscribed, duplicate, rate_limited, failed } }
```

This is half of a two-part ability: a recipient is only reachable after they
grant permission via `websim.notifications.requestPermission()` in your
client UI, and that consent is the platform's to enforce — server-side
sending logic alone delivers to nobody. **Read the websim_docs topic "notifications"
before building with this**: it covers the required client permission
flow (a visible, user-initiated control), deep links, idempotency, and the
enforced rate limits.

## Worked example — leaderboard with per-user scores

```js
// server.js
export const schema = `
  CREATE TABLE IF NOT EXISTS scores (user_id TEXT PRIMARY KEY, username TEXT, points INTEGER NOT NULL DEFAULT 0);
  CREATE INDEX IF NOT EXISTS scores_points ON scores (points);
`;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/api/leaderboard") {
      const { results } = await env.DB
        .prepare("SELECT username, points FROM scores ORDER BY points DESC LIMIT 20")
        .all();
      return Response.json(results);
    }

    if (request.method === "POST" && url.pathname === "/api/score") {
      const userId = request.headers.get("x-websim-user-id");
      const username = request.headers.get("x-websim-username") ?? "anon";
      if (!userId) return Response.json({ error: "Sign in to save scores" }, { status: 401 });
      const { points } = await request.json();
      if (typeof points !== "number") return Response.json({ error: "Bad points" }, { status: 400 });
      await env.DB
        .prepare(
          "INSERT INTO scores (user_id, username, points) VALUES (?, ?, ?) " +
            "ON CONFLICT(user_id) DO UPDATE SET points = MAX(points, excluded.points), username = excluded.username"
        )
        .bind(userId, username, points)
        .run();
      return Response.json({ ok: true });
    }

    return new Response("Not found", { status: 404 });
  },
};
```

And the client side, in the project's normal page code:

```js
await fetch("/api/score", {
  method: "POST",
  headers: { "content-type": "application/json" },
  body: JSON.stringify({ points: 1200 }),
});
const top = await (await fetch("/api/leaderboard")).json();
```

## The realtime room — server-authoritative multiplayer

For live multiplayer (games, chat, shared cursors) export a `room` object
from `server.js` next to the default fetch handler. Every project has ONE
room shared by all its visitors; handlers run server-side with the same
`env`. Clients send **inputs**, your code validates them and broadcasts the
resulting **state** — nothing a cheater computes locally matters.

```js
// server.js — alongside the default fetch export

// Hot state lives in memory: every room event runs in one isolate, so a
// module-level Map is shared by all handlers and all players. It lives until
// the room restarts (see Room rules); env.DB is for what must outlive that.
const players = new Map(); // conn.id -> { id, username, x, y, hp, kills }: plain data, safe to send
const conns = new Map();   // conn.id -> conn, kept apart so records never carry it
const SPEED = 30;  // max distance per move input
const RANGE = 60;  // melee reach
const dist = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);

export const schema = "CREATE TABLE IF NOT EXISTS kills (user_id TEXT PRIMARY KEY, username TEXT, kills INTEGER NOT NULL DEFAULT 0)";

export const room = {
  tickMs: 100,
  async onConnect(conn, room, env) {
    const p = { id: conn.id, username: conn.username ?? "guest", x: 0, y: 0, hp: 100, kills: 0 };
    players.set(conn.id, p);
    conns.set(conn.id, conn);
    // Static identity goes out once, on join — never in the tick snapshot.
    conn.send({ type: "welcome", id: conn.id, players: [...players.values()] });
    room.broadcast({ type: "join", player: p }, { except: [conn.id] });
  },
  async onMessage(conn, message, room, env) {
    const me = players.get(conn.id);
    if (!me) return;
    let input;
    try { input = JSON.parse(message); } catch { return; } // strings on the wire
    if (input.type === "move") {
      if (dist(me, input) > SPEED) return;          // validate every input
      me.x = input.x; me.y = input.y;               // no DB — the tick broadcasts it
    } else if (input.type === "hit") {
      const target = players.get(input.id);
      if (!target || dist(me, target) > RANGE) return;
      target.hp -= 10;
      if (target.hp <= 0) {
        me.kills++;
        target.hp = 100;                             // respawn
        room.broadcast({ type: "kill", by: me.id, kills: me.kills, victim: target.id }); // the event carries the new value
        if (conn.identity === "user") {              // durable: outlives the session
          await env.DB.prepare("INSERT INTO kills (user_id, username, kills) VALUES (?, ?, 1) ON CONFLICT(user_id) DO UPDATE SET kills = kills + 1")
            .bind(conn.userId, conn.username).run();
        }
      }
    } else if (input.type === "chat") {
      // The wire is never rewritten by the platform, so censor human-typed
      // text yourself before relaying it to other players.
      const text = room.censor(String(input.text ?? "")).slice(0, 200);
      if (text.trim()) room.broadcast({ type: "chat", from: me.username, text });
    }
  },
  async onTick(room, env) {
    // Continuous fields only, quantized — username/kills already went out in
    // the join/kill messages. This is the message that scales with player count.
    const snap = [...players.values()].map((p) => ({ id: p.id, x: Math.round(p.x), y: Math.round(p.y), hp: p.hp }));
    room.broadcast({ type: "snapshot", t: Date.now(), players: snap }); // 10 Hz, from memory
  },
  async onClose(conn, room, env) {
    players.delete(conn.id);
    conns.delete(conn.id);
    room.broadcast({ type: "left", id: conn.id });
  },
};
```

Page code (`WebsimSocket` is a global on project pages):

```js
const room = await WebsimSocket.joinRoom();
room.send({ type: "move", x, y });      // objects are JSON-stringified for you

const snapshots = []; // recent few only — interpolation (below) reads the last two
room.onmessage = (event) => {
  const msg = JSON.parse(event.data);
  if (msg.type === "snapshot") {
    snapshots.push(msg);
    if (snapshots.length > 3) snapshots.shift();
  }
};
room.onreconnect = () => {
  // The transport dropped and recovered (or the room restarted): the server
  // ran onClose + onConnect for you again. Reset local state and re-send
  // anything the server needs to know (name, chosen team, ...).
};
room.onclose = (event) => {
  // A deliberate close — the join was refused (room full, banned, or your
  // server.js failed to load: event.reason carries the error) or your
  // handlers called conn.close(). No auto-retry: show event.reason.
};
```

**Make it feel fast.** The server is a round trip away (often 50–200 ms) and
snapshots arrive ~10 times a second, so a client that only renders the latest
snapshot feels laggy and stuttery no matter how fast the server is. Rules:

- **Predict yourself:** react to your own input locally the instant it
  happens (move, muzzle flash, sound), then send it. Trust-but-verify (the
  example: client sends its position, the server enforces max speed) gives
  this for free and is fine for casual/co-op. If the server simulates from inputs
  instead, tag each input with a `seq`, echo the last applied `seq` back in
  the snapshot, and on each snapshot reset to the server state, replay the
  unacked inputs with the same movement code, and ease out the residual error
  over ~100 ms rather than snapping.
- **Interpolate others:** render other players ~100 ms in the past, lerping
  between the two snapshots that bracket that time (`msg.t` above), instead
  of teleporting them each snapshot.
- **Discrete actions are events**, not held state: send `{type:"jump"}` /
  `{type:"shoot"}` on the press. If you sample a keys object per tick, a tap
  shorter than a tick is silently lost.
- **Projectiles and effects are deterministic:** broadcast a spawn event
  (origin, velocity, time) and let each client fly them locally; the server
  keeps its own copy only for hit detection.
- **Simulate with real elapsed time** in `onTick` (`dt = min(0.1, (now -
  last) / 1000)`), not a constant — a slow tick otherwise makes server time
  drift and everyone rubber-band. 20 Hz (`tickMs: 50`) for action games,
  10 Hz for everything else.

**Keep the snapshot small.** The wire is JSON strings only — no binary, no
protobuf, no typed arrays — so compact JSON is the whole toolbox, and the
snapshot is the one message that scales with player count on every tick:

- **Sort every field into one of three buckets.** Static identity (id,
  username, avatar, team): send once in the join/welcome messages. Event-driven
  values (kills, ammo, pickups): send in the event that changed them, carrying
  the resulting value, like the example's `kill` message. Continuous values
  (position, rotation, hp): only these belong in the tick snapshot.
- **Quantize numbers:** round positions to reasonable precision before broadcasting.
- **Skip the broadcast when nothing changed** since the last tick: a room of
  idle players should send almost nothing.
- Browser modules can import exports from server.js. That’s an important pattern for sharing deterministic simulation while keeping the backend import-free.

### The room API

- **One room per project.** Send with `room.broadcast` (everyone, minus
  `except`) and `conn.send` (one player); that covers most games.
  Option, when a game already has separate groups (lobbies, matches,
  separate servers) and a `broadcast` with a growing `except` list
  starts costing every player in the room: subscribe each player to a
  topic (`conn.subscribe("match:42")`) and `room.publish("match:42",
  message)`. A publish reaches only that topic's subscribers, the sender
  too when it holds the topic (add its id to `except` to skip it), and a
  publish to a topic nobody holds does nothing. These are server-side
  group membership in `server.js`, unrelated to the browser's legacy
  `room.collection(...).subscribe(callback)` /
  `room.query(...).subscribe(callback)` live queries and the old
  `subscribePresence` / `subscribeRoomState` API.
- **`conn`** — `conn.id`, `conn.userId` / `conn.username` (**null when
  signed out**), `conn.identity` (`"user"` = signed-in websim account,
  `"anonymous"` = anonymous session with a stable `userId`,
  `"signed_out"`), `conn.isAnonymous` (true for the latter two),
  `conn.isOwner`, `conn.send(message)`, `conn.close(code?, reason?)`,
  `conn.subscribe(topic)` / `conn.unsubscribe(topic)` (up to 32 topics
  of up to 64 characters each; a closed connection leaves its topics).
  Keep each `conn` in a `Map` of its own, as the example does
  (`conns`), and use it from any later handler, including `onTick`:
  `conns.get(id)?.send(msg)`. Keep it out of records you send: a `conn`
  serializes to its `userId`, `identity` and `isOwner`. A message meant for one player goes
  through their `conn.send`, not a broadcast with a "to" field.
- **`room`** — `room.broadcast(message, { except: [ids] }?)`,
  `room.publish(topic, message, { except: [ids] }?)`,
  `await room.connections()` (`{ id, userId, username, isAnonymous,
  identity }` records for counting and listing; they have no `send`, so
  send through the `conn` you kept from `onConnect`), and
  `room.censor(text)` (synchronous — masks slurs and strips invisible
  bidi/zero-width characters). Messages pass through the platform byte-for-byte — they may carry encoded bytes —
  so ALWAYS run human-typed text you relay to other players (chat messages,
  player-chosen names, ...) through `room.censor` first, as the example's
  chat branch does.
- **Who may play is your policy.** The platform enforces bans and the
  project's visibility; everyone else who can view the project can join,
  including visitors with no account. Decide in code — let everyone watch but
  only `"user"` connections chat or write scores, or refuse them:
  `if (conn.identity !== "user") return conn.close(4001, "Sign in to play");`
  (1000 or 4001–4999: deliberate, the client won't retry). Never persist
  content from `"anonymous"`/`"signed_out"` connections under a fake
  identity.
- **Hot state in memory, durable state in `env.DB`.** Every `env.DB` call
  is a round trip out of your handler; per movement or per tick it is what
  makes a game lag. Per-session state (positions, hp, cooldowns, membership,
  the current match) lives in module-level variables, mutated synchronously in
  the handler. `env.DB` — the same SQLite your `/api` routes read — is for
  what must outlive the room or be shown by a fetch route: leaderboards,
  saved worlds. Load it into memory once, write through on change.
- **Server tick.** `tickMs: 100` + `async onTick(room, env)` runs a
  fixed-rate simulation that broadcasts snapshots (minimum 50 ms; only while
  the room has players; ticks never overlap — a slow one delays the next).
  Broadcasting every player to every player is N² per tick: fine for a few
  dozen players; past that send only what changed, or only what's near each
  player via `conn.send`.
- Messages are strings on the wire (max 64 KB); `send`/`broadcast` accept
  objects and JSON-stringify them.

### Comments as input: `room.onComment`

`async onComment(comment, room, env)` on the `room` export runs in the
live room (same module state as your other handlers, even with nobody
connected) for each new comment on the published project. `comment` is the
same object as a comments-list item (see the websim-comments skill); a tip has
`comment.card_data?.type === "tip_comment"` and `card_data.credits_spent`.
The author's connection is the one with `conn.userId === comment.author.id`.

- Delivery is at most once. If missing one matters, also read the comments
  list (websim-comments skill) from `server.js` on the
  `https://api.websim.com` host about once a minute (it reads as signed
  out, so not for private projects), and claim each id with
  `INSERT OR IGNORE` in `env.DB` before paid work.
- It holds the room like any handler (10 s limit): don't await long AI calls in it.

### Room rules

- The live site runs the published `server.js`; a preview runs your
  workspace `server.js` in a separate draft room (editors only) — the same
  split as `/api`.
- **The room restarts** when you publish (the draft room: on the next preview
  reload after a save), and occasionally on its own (a redeploy of the
  platform, memory pressure).
  A restart means: in-memory state is gone, every client's socket closes and
  reconnects automatically, the client sees `onreconnect`, and your
  handlers get a fresh `onConnect` for each player. `env.DB` survives.
  Design for it: keep state that must survive in `env.DB`, and let clients
  re-send their setup on `onreconnect`. Do NOT respond by moving hot state
  into the database.
- **Await database writes, not each send, and do delayed work in
  `onTick`.** Nothing runs once its handler has returned, so an unawaited
  `env.DB` write at the end of a handler can be dropped: await database
  writes, and batch many rows into one `env.DB.batch`. Sends are
  different: `conn.send` and `room.broadcast` are delivered without being
  awaited, and awaiting each one in a loop costs a round trip apiece (about
  8 ms, so 100 players take 0.8 s of a tick). Send per-player messages
  without awaiting each one (or `await Promise.all(...)` them), and use one
  `room.broadcast` for state everyone gets. A `conn.send` or
  `room.broadcast` from a `setTimeout` (or a promise left running) after
  its handler returned throws. For anything delayed or periodic, store when
  it is due and check it each tick.
- Handlers interleave at `await`s (two players' messages, or a message and
  a tick), and two messages from the same player can complete out of order
  if the first awaits. Synchronous updates to in-memory state are safe; for
  `env.DB` read-modify-write use one atomic statement (`UPDATE score SET
  points = points + 1 WHERE ...`) rather than read, compute, write.
- Limits: 200 connections; above ~120 messages/second per connection extra
  frames are dropped. Each handler call can make at most 64 `env.DB`
  queries or `fetch()` calls (the 65th throws "Too many subrequests"), so
  when one handler writes several rows, put them in a single
  `env.DB.batch` rather than a query each. Sends and broadcasts don't count toward this. Every message is one dispatch into your `server.js`
  on a single-threaded room, which handles on the order of a thousand per
  second — so send inputs at 10–20 Hz and let `onTick` broadcast, rather
  than one message per mousemove pixel.

## Tips

- The server is the authority: validate every input and derive anything
  security-relevant (user identity, high scores, vote counts) on the server,
  never trust values computed on the client.
- Keep responses small and fast; do pagination with `LIMIT`/`OFFSET`.
- For live multiplayer, use the room (above). For slowly-changing shared data
  (leaderboards, feeds), plain `/api` routes + polling are simpler and fine.
- Errors thrown in `server.js` return a 500 with the error message in the
  JSON body — read it when debugging a failing route. Errors thrown in room
  handlers land in the same backend logs, as does a `server.js` that fails
  to load (every join is refused until it is fixed) and any `send` /
  `broadcast` the room refused to deliver (for example over the 64 KB
  limit): if players "can't connect" or a message never arrives, search the
  logs before changing game code.

</websim-backend-documentation>

# Working on the backend in this runtime

- Where `server.js` runs: the published site runs the PUBLISHED
  `server.js`; a preview that carries the injected runtime (your
  instructions' "The preview vs the published site" says whether this
  session's does) runs your WORKSPACE `server.js` for real on every
  `/api/*` request, in the SAME Cloudflare Workers runtime the published
  site uses, with the same capabilities — `env.DB` is the project's REAL
  database (rows you write while testing are live data), `env.AI` is real
  inference, `env.BLOB` really uploads. What works in the preview works
  published. Saving `server.js` takes effect on the next request; there
  is no restart step, and no need to publish first — the project exists
  from the start of the session.
- The realtime room follows the same rule: the preview runs your workspace
  `server.js` room handlers in a draft room (a save takes effect on the
  next preview reload; only the project's editors can join it); the live
  site runs the published ones. Publishing restarts the live room (players
  reconnect automatically; `env.DB` survives, in-memory handler state
  does not). Room handler errors and console output appear in
  `tools.websim_backend_logs` like any other backend code.
- `tools.websim_db_query` (inside `execute`) inspects and fixes the project's database
  directly — the same database `env.DB` reaches, so use it to check schema,
  seed rows, or debug what a route actually wrote. `mode: "query"` for
  reads with bound `params`; `mode: "exec"` for DDL. Remember it is LIVE
  project data, not a scratch copy.
- `tools.websim_db_stats` (inside `execute`) shows today's rows read and
  written and the most expensive statements: start there when the backend
  is slow or a database warning appears. Counts start when the database last
  woke up (`since`), so treat them as a ranking, not exact daily totals.
- `tools.websim_backend_logs` (inside `execute`) searches the server-side logs of
  `server.js` — console output, uncaught exceptions with stack traces, and
  one line per request. When a route 500s without a useful body, this is
  where the real error is. Entries appear a few seconds after the request,
  so make the failing request first, then read the logs.
- When the creator reports a broken `/api/*` route, reproduce it BEFORE
  changing code: send the same request with the real inputs through
  `tools.websim_api_request` (inside `execute`) and read the whole
  response body, then check `tools.websim_backend_logs`. The body names
  the actual failure; the page usually shows only a summary of it.

  ```js
  return await tools.websim_api_request({
    method: "POST",
    path: "/api/route",
    body: { the: "real input" },
  });
  ```

  Fix only the failure you observed, then rerun that same request and
  confirm the body is what the page expects. A mocked run, a syntax check,
  or a deliberately invalid request that returns some other error is not
  evidence that the creator's interaction works. If an outbound provider
  call is involved, one real call is worth more than any amount of reading.
  The request runs signed in as the user, like their Build tab; pass
  `signed_in: false` to see what an anonymous visitor gets.