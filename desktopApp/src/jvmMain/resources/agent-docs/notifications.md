# Websim Notifications

Send notifications to your project's users in their websim notification
inbox — the bell where likes, comments, and follows arrive. Recipients get
them even when your project is closed, live anywhere on websim, and on
their next visit otherwise. This is how a chat app pings someone who was
mentioned, a game announces "your turn", an auction says "you were outbid".

Two halves, and both are required:

1. **Client (permission)** — `window.websim.notifications` asks the user to
   allow notifications from this project. Until they grant it, nothing is
   deliverable to them.
2. **Server (sending)** — `env.NOTIFICATIONS.send()` in your `server.js`
   backend delivers to user ids you choose. There is no client-side send:
   recipients are computed where visitors cannot forge them.

When you add notifications, also add a visible in-app control at the moment
the user would understand the benefit — for example **Notify me**, **Alert me
when…**, or a notification settings toggle. It must call
`requestPermission()` from the user's click. Do not add only the sending
logic and leave users with no way to subscribe.

## Client: asking permission

```js
// State: "granted" (subscribed) or "default" (not yet / logged out)
const { state } = await window.websim.notifications.getPermission();

// Ask. MUST be called from a click handler — it consumes the user gesture
// and shows a websim-owned confirmation dialog. Returns "granted",
// "denied" (user declined; a decline is remembered for a day — re-asks in
// that window show a small websim prompt instead of the dialog), or
// "default" (couldn't ask: no gesture, or the user isn't signed in — the
// login prompt is raised for you in that case).
button.onclick = async () => {
  const { state } = await window.websim.notifications.requestPermission();
  if (state === "granted") showEnabledBadge();
  // Always update your UI from the returned state — never assume the
  // dialog appeared. On "denied", reflect that notifications are off
  // (e.g. relabel the control) instead of leaving a button that looks
  // like it did nothing.
};

// Withdraw (for your own "turn off notifications" setting). If the revoke
// fails, state stays "granted" (with an error) — show notifications as
// still on rather than pretending they are off.
const { state } = await window.websim.notifications.revokePermission();
```

**Ask when you can name the payoff.** Websim paces the asking for you —
host-owned dialog, day-long decline cooldown, one-click mute on every
notification — so your goal is not to minimize asks, it's to make each one
specific:

- Ask right after the action that gives the user a stake: they posted
  something replyable, joined a room, placed a bid. Finish their action
  first, then offer **"Notify me when…"** as its own button — never spend
  the click that performs the action on the permission dialog, and never
  gate the app on granting.
- Label the control with the event, not the feature: "Ping me when I'm
  outbid", not "Enable notifications".
- Re-ask only on new evidence, and the best evidence is a missed event:
  "While you were away: 3 replies — want a ping next time?" A new room
  joined or a first reply received also qualifies; a timer doesn't.
- Gate every ask on `getPermission()` returning "default", and keep one
  permanent two-way toggle in your settings so on/off always has a
  findable home.
- Never send a "notifications enabled" notification — the grant's
  confirmation is your UI updating.

## Server: sending

In `server.js`, `env.NOTIFICATIONS.send()` queues delivery and reports what
happened per recipient:

```js
const result = await env.NOTIFICATIONS.send({
  recipients: [userId1, userId2],   // up to 100 websim user ids
  title: `${senderUsername}: ${subject}`,   // required, ≤200 chars, plain text
  body: preview,                    // optional, ≤500 chars, plain text
  path: `/?thread=${threadId}`,     // optional deep link into your project
  idempotencyKey: `msg:${messageId}:${userId1}`, // dedup key — always set one
});
// { delivered: 1, skipped: { not_subscribed: 1, duplicate: 0, rate_limited: 0, failed: 0 } }
```

Only users who granted permission are reachable — everyone else counts in
`skipped.not_subscribed`. That check is the platform's; you cannot bypass
it, so it is always safe to pass a candidate list and let websim filter.

Three mechanics to know:

- `path` deep links carry state as **query params** (`/?channel=x`): the
  notification opens your project with those params applied. Inner
  pathnames (`/settings`) land at the project root — design your routes as
  query params if notifications should restore them.
- Duplicate sends (same `idempotencyKey` per recipient) are skipped before
  any quota is charged, and a failed or rate-limited delivery releases its
  key so a retry actually delivers.
- **Notifications aren't available while building.** The user can test them
  at the end of the agent turn.

## The pattern: preferences in your DB, consent in websim's

Websim stores exactly one bit per user: "may this project notify me at
all". Everything finer belongs to your app, in `env.DB`:

```sql
CREATE TABLE IF NOT EXISTS notification_prefs (
  user_id TEXT NOT NULL,
  channel_id TEXT NOT NULL DEFAULT '',
  level TEXT NOT NULL DEFAULT 'all',   -- 'all' | 'mentions' | 'none'
  PRIMARY KEY (user_id, channel_id)
);
```

Then a message handler computes who the event concerns and sends once, with
an idempotency key per (event, recipient):

```js
// server.js — after storing a channel message
const members = await env.DB.prepare(
  `SELECT m.user_id FROM members m
   LEFT JOIN notification_prefs p ON p.user_id = m.user_id AND p.channel_id = ?1
   WHERE m.channel_id = ?1 AND m.user_id != ?2
     AND COALESCE(p.level, 'all') != 'none'`
).bind(channelId, senderId).all();

const mentioned = extractMentions(text); // your logic
const recipients = members.results
  .filter((m) => mentionsOnly(m) ? mentioned.includes(m.user_id) : true)
  .map((m) => m.user_id);

if (recipients.length > 0) {
  await env.NOTIFICATIONS.send({
    recipients,
    title: `${senderUsername} in #${channelName}`,
    body: text.slice(0, 200),
    path: `/?channel=${channelId}`,
    idempotencyKey: `msg:${messageId}`,
  });
}
```

## Etiquette and limits (enforced)

- Notify on durable, user-relevant events: mentions, DMs, replies, turns,
  outcomes. Not presence changes, not every message to a big room, not
  marketing.
- Don't build your own debouncing, dedup, or branding: bursts coalesce
  into one grouped bell entry per project (the first event after a quiet
  spell lands immediately), `idempotencyKey` dedups, and every
  notification already shows your project's name with a built-in mute
  action — don't repeat the name in the title.
- Coalescing is presentation-only — every `send()` still spends quota,
  and a recipient accepts about 20 sends per project per day (at the cap
  they get one final "more activity" notice). So economize by targeting,
  not batching: per-message sends are fine exactly when each message's
  recipients are the people it concerns. Project-cap overruns throw —
  catch and drop, don't retry-loop; recipient caps just fill
  `skipped.rate_limited`. If caps bind in normal operation, you are
  notifying too broadly.
- `getPermission()` is the only source of truth for consent: users
  subscribe and mute from websim surfaces (the project page's bell, their
  settings, any notification's mute action) without ever touching your
  UI, so never cache "subscribed" in your own DB.